package com.venus.tools.containerdebug;

import com.venus.tools.ToolsClient;
import com.venus.tools.common.config.TechnicalSettings;
import com.venus.tools.common.gui.component.ToastWidget;
import com.venus.tools.fashion.ping.render.CameraCapture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AirBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 容器调试标记运行时服务。
 *
 * <p>核心职责：
 * <ul>
 *   <li>管理 {@link ContainerDebugState} 与 {@link ContainerDebugStore} 的按世界/维度加载与自动保存；</li>
 *   <li>支持「半径」与「Pos1 / Pos2 两点选区」两种扫描模式，主线程每 tick ≤ 2.5 ms 分片推进；</li>
 *   <li>双模式完成状态切换：关闭容器界面自动标记完成（可开关）+ 准星对准目标按快捷键手动切换；</li>
 *   <li>大箱子双半格自动联动标记，避免同一大箱子显示一红一绿。</li>
 * </ul>
 */
public final class ContainerDebugService {

    /** 单个已追踪的世界目标方块快照。 */
    public record TrackedBlock(int x, int y, int z, boolean completed) {
    }

    /** 待处理的右键容器交互。 */
    private record PendingInteract(
            ContainerDebugState.BlockCoord anchor,
            ContainerDebugState.BlockCoord partner,
            String dimension,
            String scopeKey,
            long interactAtMs
    ) {
    }

    private static final long TICK_BUDGET_NANOS = 2_500_000L;
    private static final long RESCAN_INTERVAL_MS = 2500L;
    private static final double MOVE_RESCAN_DIST_SQ = 8.0d * 8.0d;
    private static final int MAX_PENDING_MATCHES_BEFORE_TRIM = 4096;
    private static final long INTERACT_TTL_MS = 120_000L;
    private static final long SAVE_DEBOUNCE_MS = 1200L;

    private static final ContainerDebugState STATE = new ContainerDebugState();
    private static volatile boolean loaded = false;
    private static volatile boolean saveDirty = false;
    private static volatile long lastMutationMs = 0L;

    private static volatile TrackedBlock[] activeSnapshot = new TrackedBlock[0];
    private static volatile int totalMatched = 0;
    private static volatile int completedMatched = 0;
    private static volatile int incompleteMatched = 0;
    private static volatile boolean scanning = false;
    private static volatile String activeScopeKey = "";
    private static volatile PendingInteract pendingInteract;

    // 增量扫描状态（仅主线程读写）
    private static ClientLevel scanLevel;
    private static String scanScopeKey = "";
    private static Set<Block> scanTargetBlocks = Set.of();
    private static ContainerDebugState.ScopeMode scanMode = ContainerDebugState.ScopeMode.RADIUS;
    private static ContainerDebugState.SelectionBox scanBox = new ContainerDebugState.SelectionBox(null, null);
    private static int scanBlockRadiusSq;
    private static double scanOriginX;
    private static double scanOriginY;
    private static double scanOriginZ;
    private static int nextChunkIndex;
    private static List<long[]> pendingChunks = List.of();
    private static final List<TrackedBlock> inProgressResults = new ArrayList<>(256);
    private static boolean dirty = false;
    private static long lastScanStartMs = 0L;
    private static double lastCompletedOriginX = Double.NaN;
    private static double lastCompletedOriginY = Double.NaN;
    private static double lastCompletedOriginZ = Double.NaN;

    private ContainerDebugService() {
    }

    public static ContainerDebugState state() {
        ensureLoaded();
        return STATE;
    }

    public static TechnicalSettings settings() {
        ToolsClient client = ToolsClient.getInstance();
        return (client != null && client.getConfig() != null)
                ? client.getConfig().getTechnical()
                : new TechnicalSettings();
    }

    public static void ensureLoaded() {
        if (!loaded) {
            synchronized (ContainerDebugService.class) {
                if (!loaded) {
                    ContainerDebugStore.loadInto(STATE);
                    loaded = true;
                }
            }
        }
    }

    public static void saveNow() {
        if (!loaded) {
            return;
        }
        saveDirty = false;
        ContainerDebugStore.save(STATE);
    }

    private static void markPersistDirty() {
        saveDirty = true;
        lastMutationMs = System.currentTimeMillis();
    }

    public static TrackedBlock[] snapshot() {
        return activeSnapshot;
    }

    public static int totalMatched() {
        return totalMatched;
    }

    public static int completedMatched() {
        return completedMatched;
    }

    public static int incompleteMatched() {
        return incompleteMatched;
    }

    public static boolean isScanning() {
        return scanning;
    }

    public static boolean isEnabled() {
        return settings().isContainerDebugEnabled();
    }

    public static void setEnabled(boolean enabled) {
        TechnicalSettings cfg = settings();
        cfg.setContainerDebugEnabled(enabled);
        com.venus.tools.technical.TechnicalAssistService.saveConfig();
        if (enabled) {
            markDirty();
        } else {
            resetScanState();
            clearSnapshot();
        }
    }

    public static boolean toggleEnabled() {
        boolean next = !isEnabled();
        setEnabled(next);
        return next;
    }

    /** 打开容器调试工作台界面。 */
    public static void openScreen() {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.gui != null) {
            mc.gui.setScreen(new com.venus.tools.containerdebug.gui.ContainerDebugScreen(mc.gui.screen()));
        }
    }

    /** 获取当前世界+维度的隔离 key。 */
    public static String currentScopeKey() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null) {
            return activeScopeKey.isEmpty() ? "default::minecraft:overworld" : activeScopeKey;
        }
        return scopeKeyFor(mc, mc.level);
    }

    private static String scopeKeyFor(Minecraft mc, Level level) {
        String dim = level.dimension().identifier().toString();
        String worldKey = resolveWorldKey(mc);
        return ContainerDebugState.makeScopeKey(worldKey, dim);
    }

    private static String resolveWorldKey(Minecraft mc) {
        if (mc == null) {
            return "default";
        }
        try {
            IntegratedServer single = mc.getSingleplayerServer();
            if (single != null) {
                Path root = single.getWorldPath(LevelResource.ROOT);
                if (root != null) {
                    Path normalized = root.toAbsolutePath().normalize();
                    Path name = normalized.getFileName();
                    if (name != null) {
                        return "sp:" + name;
                    }
                }
                String levelName = single.getWorldData().getLevelName();
                if (levelName != null && !levelName.isBlank()) {
                    return "sp:" + levelName.trim();
                }
            }
            ServerData server = mc.getCurrentServer();
            if (server != null && server.ip != null && !server.ip.isBlank()) {
                return "mp:" + server.ip.trim().toLowerCase();
            }
        } catch (Throwable ignored) {
        }
        return "default";
    }

    // ==================== 目标方块配置 ====================

    public static boolean isTargetSelected(String blockId) {
        if (blockId == null || blockId.isBlank()) {
            return false;
        }
        String norm = normalizeBlockId(blockId);
        return settings().getContainerDebugTargetIds().contains(norm);
    }

    public static boolean toggleTarget(String blockId) {
        String norm = normalizeBlockId(blockId);
        if (norm.isEmpty()) {
            return false;
        }
        TechnicalSettings cfg = settings();
        List<String> list = new ArrayList<>(cfg.getContainerDebugTargetIds());
        boolean added;
        if (list.contains(norm)) {
            list.remove(norm);
            added = false;
        } else {
            list.add(norm);
            added = true;
        }
        cfg.setContainerDebugTargetIds(list);
        com.venus.tools.technical.TechnicalAssistService.saveConfig();
        markDirty();
        return added;
    }

    public static void setTargetIds(List<String> ids) {
        settings().setContainerDebugTargetIds(ids);
        com.venus.tools.technical.TechnicalAssistService.saveConfig();
        markDirty();
    }

    private static String normalizeBlockId(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String s = raw.trim();
        return s.contains(":") ? s : "minecraft:" + s;
    }

    // ==================== 范围与选区 ====================

    public static ContainerDebugState.ScopeMode currentScopeMode() {
        return state().getScopeMode(currentScopeKey());
    }

    public static void setScopeMode(ContainerDebugState.ScopeMode mode) {
        String key = currentScopeKey();
        state().setScopeMode(key, mode);
        markPersistDirty();
        markDirty();
        ContainerDebugSyncClient.getInstance().pushScopeMode(key, mode);
    }

    public static ContainerDebugState.SelectionBox currentSelectionBox() {
        return state().getSelectionBox(currentScopeKey());
    }

    /** 基于渲染摄像机当前位置选取坐标（原生支持灵魂出窍 / Freecam），相机快照未就绪时回退玩家脚下坐标。 */
    public static ContainerDebugState.BlockCoord pickPosForSelection(Minecraft mc) {
        CameraCapture.Snapshot cam = CameraCapture.current();
        if (cam != null && cam.valid) {
            ContainerDebugState.BlockCoord fromCam = ContainerDebugState.floorCameraCoord(
                    cam.cameraX, cam.cameraY, cam.cameraZ);
            if (fromCam != null) {
                return fromCam;
            }
        }
        if (mc == null || mc.player == null) {
            return null;
        }
        BlockPos feet = mc.player.blockPosition();
        return new ContainerDebugState.BlockCoord(feet.getX(), feet.getY(), feet.getZ());
    }

    public static ContainerDebugState.BlockCoord setPos1FromPlayer() {
        Minecraft mc = Minecraft.getInstance();
        ContainerDebugState.BlockCoord coord = pickPosForSelection(mc);
        if (coord == null) {
            return null;
        }
        String key = currentScopeKey();
        state().setPos1(key, coord);
        state().setScopeMode(key, ContainerDebugState.ScopeMode.BOX);
        markPersistDirty();
        markDirty();
        ContainerDebugSyncClient.getInstance().pushBox(key, ContainerDebugState.ScopeMode.BOX,
                coord, state().getPos2(key));
        return coord;
    }

    public static ContainerDebugState.BlockCoord setPos2FromPlayer() {
        Minecraft mc = Minecraft.getInstance();
        ContainerDebugState.BlockCoord coord = pickPosForSelection(mc);
        if (coord == null) {
            return null;
        }
        String key = currentScopeKey();
        state().setPos2(key, coord);
        state().setScopeMode(key, ContainerDebugState.ScopeMode.BOX);
        markPersistDirty();
        markDirty();
        ContainerDebugSyncClient.getInstance().pushBox(key, ContainerDebugState.ScopeMode.BOX,
                state().getPos1(key), coord);
        return coord;
    }

    /** 快捷键：按当前摄像机位置设 Pos1（支持灵魂出窍）。 */
    public static void setPos1Shortcut() {
        Minecraft mc = Minecraft.getInstance();
        ContainerDebugState.BlockCoord coord = setPos1FromPlayer();
        if (coord == null) {
            ToastWidget.showError("未进入游戏世界");
            return;
        }
        String msg = "已按摄像机位置设 Pos1: " + coord.formatShort();
        if (mc != null && mc.player != null) {
            mc.player.sendOverlayMessage(Component.literal("[VMTools] " + msg));
        }
        ToastWidget.showSuccess(msg);
    }

    /** 快捷键：按当前摄像机位置设 Pos2（支持灵魂出窍）。 */
    public static void setPos2Shortcut() {
        Minecraft mc = Minecraft.getInstance();
        ContainerDebugState.BlockCoord coord = setPos2FromPlayer();
        if (coord == null) {
            ToastWidget.showError("未进入游戏世界");
            return;
        }
        String msg = "已按摄像机位置设 Pos2: " + coord.formatShort();
        if (mc != null && mc.player != null) {
            mc.player.sendOverlayMessage(Component.literal("[VMTools] " + msg));
        }
        ToastWidget.showSuccess(msg);
    }

    public static void clearBox() {
        String key = currentScopeKey();
        ContainerDebugState.ScopeMode mode = state().getScopeMode(key);
        state().clearBox(key);
        markPersistDirty();
        markDirty();
        ContainerDebugSyncClient.getInstance().pushBox(key, mode, null, null);
    }

    /** 由同步客户端在主线程应用远端最新快照。 */
    public static void applyRemoteState(String scopeKey, ContainerDebugState.ScopeMode mode,
                                        ContainerDebugState.BlockCoord pos1,
                                        ContainerDebugState.BlockCoord pos2,
                                        List<String> completedKeys) {
        if (scopeKey == null || scopeKey.isBlank()) {
            return;
        }
        ensureLoaded();
        STATE.applyRemoteSnapshot(scopeKey, mode, pos1, pos2, completedKeys);
        markPersistDirty();
        if (scopeKey.equals(currentScopeKey())) {
            refreshSnapshotCompletionStates();
            if (isEnabled()) {
                markDirty();
            }
        }
    }

    // ==================== 完成状态切换（双模式） ====================

    /** 由 {@code ContainerInteractMixin} 在玩家右键方块时调用。 */
    public static void recordInteract(Level level, BlockPos pos) {
        if (level == null || pos == null) {
            return;
        }
        TechnicalSettings cfg = settings();
        if (!cfg.isContainerDebugEnabled() || !cfg.isContainerDebugAutoCompleteOnClose()) {
            pendingInteract = null;
            return;
        }
        BlockState blockState = level.getBlockState(pos);
        String blockId = blockIdOf(blockState.getBlock());
        if (blockId == null || !cfg.getContainerDebugTargetIds().contains(blockId)) {
            pendingInteract = null;
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        String scopeKey = scopeKeyFor(mc, level);
        if (!isInsideCurrentScope(scopeKey, pos.getX(), pos.getY(), pos.getZ(), mc, cfg)) {
            pendingInteract = null;
            return;
        }
        BlockPos partnerPos = findChestPartner(level, pos, blockState);
        pendingInteract = new PendingInteract(
                new ContainerDebugState.BlockCoord(pos.getX(), pos.getY(), pos.getZ()),
                partnerPos == null ? null : new ContainerDebugState.BlockCoord(
                        partnerPos.getX(), partnerPos.getY(), partnerPos.getZ()),
                level.dimension().identifier().toString(),
                scopeKey,
                System.currentTimeMillis());
    }

    /** 由 {@code ContainerScreenCloseMixin} 在容器界面关闭时调用。 */
    public static void onContainerClosed(AbstractContainerScreen<?> screen) {
        PendingInteract target = pendingInteract;
        pendingInteract = null;
        if (target == null) {
            return;
        }
        TechnicalSettings cfg = settings();
        if (!cfg.isContainerDebugEnabled() || !cfg.isContainerDebugAutoCompleteOnClose()) {
            return;
        }
        if (screen == null || screen instanceof InventoryScreen || screen instanceof CreativeModeInventoryScreen) {
            return;
        }
        if (System.currentTimeMillis() - target.interactAtMs() > INTERACT_TTL_MS) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null || mc.player == null) {
            return;
        }
        String currentDim = mc.level.dimension().identifier().toString();
        if (!target.dimension().equals(currentDim)) {
            return;
        }
        String scopeKey = currentScopeKey();
        if (!target.scopeKey().equals(scopeKey)) {
            return;
        }
        boolean changed = state().setCompletedWithPartner(scopeKey, target.anchor(), target.partner(), true);
        if (changed) {
            markPersistDirty();
            refreshSnapshotCompletionStates();
            List<ContainerDebugState.BlockCoord> delta = new ArrayList<>(2);
            delta.add(target.anchor());
            if (target.partner() != null) {
                delta.add(target.partner());
            }
            ContainerDebugSyncClient.getInstance().pushCompletedDelta(scopeKey, delta, true);
            String progress = progressText();
            mc.player.sendOverlayMessage(Component.literal("[VMTools] 容器已自动标为完成 (" + progress + ")"));
            ToastWidget.showSuccess("已自动标为完成 · " + progress);
        }
    }

    /** 准星对准目标方块按快捷键切换「未完成 ↔ 已完成」。 */
    public static void toggleAtCrosshair() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null || mc.player == null) {
            ToastWidget.showError("未进入游戏世界");
            return;
        }
        if (!(mc.hitResult instanceof BlockHitResult bhr) || bhr.getType() != HitResult.Type.BLOCK) {
            mc.player.sendOverlayMessage(Component.literal("[VMTools] 请将准星对准目标容器方块"));
            return;
        }
        BlockPos pos = bhr.getBlockPos();
        BlockState blockState = mc.level.getBlockState(pos);
        String blockId = blockIdOf(blockState.getBlock());
        TechnicalSettings cfg = settings();
        String scopeKey = currentScopeKey();
        ContainerDebugState.BlockCoord anchor = new ContainerDebugState.BlockCoord(pos.getX(), pos.getY(), pos.getZ());
        BlockPos partnerBp = findChestPartner(mc.level, pos, blockState);
        ContainerDebugState.BlockCoord partner = partnerBp == null ? null
                : new ContainerDebugState.BlockCoord(partnerBp.getX(), partnerBp.getY(), partnerBp.getZ());

        boolean isTarget = blockId != null && cfg.getContainerDebugTargetIds().contains(blockId);
        boolean alreadyCompleted = state().isAnyCompleted(scopeKey, anchor, partner);
        if (!isTarget && !alreadyCompleted) {
            mc.player.sendOverlayMessage(Component.literal(
                    "[VMTools] 该方块不在容器调试目标列表中（请在调试面板添加）"));
            return;
        }

        boolean nextCompleted = !alreadyCompleted;
        state().setCompletedWithPartner(scopeKey, anchor, partner, nextCompleted);
        markPersistDirty();
        refreshSnapshotCompletionStates();
        List<ContainerDebugState.BlockCoord> delta = new ArrayList<>(2);
        delta.add(anchor);
        if (partner != null) {
            delta.add(partner);
        }
        ContainerDebugSyncClient.getInstance().pushCompletedDelta(scopeKey, delta, nextCompleted);
        String progress = progressText();
        String label = nextCompleted ? "已完成" : "未完成";
        mc.player.sendOverlayMessage(Component.literal("[VMTools] 已标记为" + label + " (" + progress + ")"));
        if (nextCompleted) {
            ToastWidget.showSuccess("已标记为完成 · " + progress);
        } else {
            ToastWidget.showInfo("已恢复为未完成 · " + progress);
        }
    }

    /** 将当前已扫描范围内全部目标标记为已完成。 */
    public static int markAllInScopeCompleted() {
        TrackedBlock[] snap = activeSnapshot;
        if (snap.length == 0) {
            return 0;
        }
        List<ContainerDebugState.BlockCoord> coords = new ArrayList<>(snap.length);
        for (TrackedBlock b : snap) {
            coords.add(new ContainerDebugState.BlockCoord(b.x(), b.y(), b.z()));
        }
        String key = currentScopeKey();
        int changed = state().markAllCompleted(key, coords);
        if (changed > 0) {
            markPersistDirty();
            refreshSnapshotCompletionStates();
            ContainerDebugSyncClient.getInstance().pushCompletedDelta(key, coords, true);
        }
        return changed;
    }

    /** 将当前已扫描范围内全部目标重置为未完成。 */
    public static int markAllInScopeIncomplete() {
        TrackedBlock[] snap = activeSnapshot;
        if (snap.length == 0) {
            return 0;
        }
        List<ContainerDebugState.BlockCoord> coords = new ArrayList<>(snap.length);
        for (TrackedBlock b : snap) {
            coords.add(new ContainerDebugState.BlockCoord(b.x(), b.y(), b.z()));
        }
        String key = currentScopeKey();
        int changed = state().markAllIncomplete(key, coords);
        if (changed > 0) {
            markPersistDirty();
            refreshSnapshotCompletionStates();
            ContainerDebugSyncClient.getInstance().pushCompletedDelta(key, coords, false);
        }
        return changed;
    }

    /** 清空当前维度的全部已完成记录（含当前范围外）。 */
    public static int clearDimensionCompleted() {
        String key = currentScopeKey();
        int cleared = state().clearCompleted(key);
        if (cleared > 0) {
            markPersistDirty();
            refreshSnapshotCompletionStates();
            ContainerDebugSyncClient.getInstance().pushClearCompleted(key);
        }
        return cleared;
    }

    public static String progressText() {
        return completedMatched + "/" + totalMatched;
    }

    // ==================== 扫描生命周期 ====================

    public static void markDirty() {
        dirty = true;
        resetScanState();
        if (!isEnabled() || settings().getContainerDebugTargetIds().isEmpty()) {
            clearSnapshot();
        }
    }

    public static void onDisconnect() {
        ContainerDebugSyncClient.getInstance().onDisconnect();
        if (saveDirty) {
            saveNow();
        }
        pendingInteract = null;
        resetScanState();
        clearSnapshot();
        scanLevel = null;
        activeScopeKey = "";
        dirty = isEnabled();
    }

    public static void tick(Minecraft mc) {
        if (saveDirty && (System.currentTimeMillis() - lastMutationMs) >= SAVE_DEBOUNCE_MS) {
            saveNow();
        }
        if (mc == null || mc.level == null || mc.player == null) {
            if (activeSnapshot.length > 0 || scanning) {
                resetScanState();
                clearSnapshot();
            }
            return;
        }
        ensureLoaded();
        TechnicalSettings cfg = settings();
        String scopeKey = scopeKeyFor(mc, mc.level);
        activeScopeKey = scopeKey;

        boolean screenOpen = mc.gui != null
                && mc.gui.screen() instanceof com.venus.tools.containerdebug.gui.ContainerDebugScreen;
        ContainerDebugSyncClient.getInstance().tick(mc, cfg.isContainerDebugEnabled() || screenOpen);

        if (!cfg.isContainerDebugEnabled() || cfg.getContainerDebugTargetIds().isEmpty()) {
            if (activeSnapshot.length > 0 || scanning) {
                resetScanState();
                clearSnapshot();
            }
            return;
        }

        if (mc.level != scanLevel || !scopeKey.equals(scanScopeKey)) {
            resetScanState();
            scanLevel = mc.level;
            scanScopeKey = scopeKey;
            clearSnapshot();
            dirty = true;
        }

        double px = mc.player.getX();
        double py = mc.player.getY();
        double pz = mc.player.getZ();
        long nowMs = System.currentTimeMillis();

        ContainerDebugState.ScopeMode mode = STATE.getScopeMode(scopeKey);
        boolean movedFar = mode == ContainerDebugState.ScopeMode.RADIUS
                && (Double.isNaN(lastCompletedOriginX)
                || distSq(px, py, pz, lastCompletedOriginX, lastCompletedOriginY, lastCompletedOriginZ) >= MOVE_RESCAN_DIST_SQ);

        if (!scanning && (dirty || movedFar || (nowMs - lastScanStartMs) >= RESCAN_INTERVAL_MS)) {
            beginScan(mc, scopeKey, cfg, px, py, pz, nowMs);
        }
        if (scanning) {
            continueScan(mc.level);
        }
    }

    private static void beginScan(Minecraft mc, String scopeKey, TechnicalSettings cfg,
                                  double px, double py, double pz, long nowMs) {
        dirty = false;
        lastScanStartMs = nowMs;
        inProgressResults.clear();

        Set<Block> targetBlocks = new HashSet<>();
        for (String rawId : cfg.getContainerDebugTargetIds()) {
            Identifier id = Identifier.tryParse(rawId);
            if (id == null) {
                continue;
            }
            Block block = BuiltInRegistries.BLOCK.getValue(id);
            if (block != null && !(block instanceof AirBlock)) {
                targetBlocks.add(block);
            }
        }
        if (targetBlocks.isEmpty()) {
            resetScanState();
            clearSnapshot();
            return;
        }

        ContainerDebugState.ScopeMode mode = STATE.getScopeMode(scopeKey);
        ContainerDebugState.SelectionBox box = STATE.getSelectionBox(scopeKey);
        if (mode == ContainerDebugState.ScopeMode.BOX && !box.isComplete()) {
            resetScanState();
            clearSnapshot();
            return;
        }

        scanTargetBlocks = targetBlocks;
        scanMode = mode;
        scanBox = box;
        scanScopeKey = scopeKey;
        scanOriginX = px;
        scanOriginY = py;
        scanOriginZ = pz;

        List<long[]> chunks = new ArrayList<>();
        if (mode == ContainerDebugState.ScopeMode.BOX) {
            int minCx = box.minX() >> 4;
            int maxCx = box.maxX() >> 4;
            int minCz = box.minZ() >> 4;
            int maxCz = box.maxZ() >> 4;
            int centerCx = ((int) Math.floor(box.centerX())) >> 4;
            int centerCz = ((int) Math.floor(box.centerZ())) >> 4;
            for (int cx = minCx; cx <= maxCx; cx++) {
                for (int cz = minCz; cz <= maxCz; cz++) {
                    long dx = cx - centerCx;
                    long dz = cz - centerCz;
                    chunks.add(new long[]{cx, cz, dx * dx + dz * dz});
                }
            }
            scanBlockRadiusSq = Integer.MAX_VALUE;
        } else {
            int renderDistBlocks = Math.max(16, mc.options.getEffectiveRenderDistance() * 16);
            int radiusBlocks = Math.min(renderDistBlocks, cfg.getContainerDebugRadius());
            int chunkRadius = Math.max(1, (radiusBlocks + 15) >> 4);
            int centerCx = ((int) Math.floor(px)) >> 4;
            int centerCz = ((int) Math.floor(pz)) >> 4;
            scanBlockRadiusSq = radiusBlocks * radiusBlocks;
            for (int dx = -chunkRadius; dx <= chunkRadius; dx++) {
                for (int dz = -chunkRadius; dz <= chunkRadius; dz++) {
                    if (dx * dx + dz * dz <= (chunkRadius + 1) * (chunkRadius + 1)) {
                        chunks.add(new long[]{centerCx + dx, centerCz + dz, dx * dx + dz * dz});
                    }
                }
            }
        }
        chunks.sort(Comparator.comparingLong(a -> a[2]));
        pendingChunks = chunks;
        nextChunkIndex = 0;
        scanning = true;
    }

    private static void continueScan(ClientLevel level) {
        long start = System.nanoTime();
        Set<Block> targets = scanTargetBlocks;
        int maxResults = settings().getContainerDebugMaxResults();
        int ox = (int) Math.floor(scanOriginX);
        int oy = (int) Math.floor(scanOriginY);
        int oz = (int) Math.floor(scanOriginZ);
        int rSq = scanBlockRadiusSq;
        boolean boxMode = scanMode == ContainerDebugState.ScopeMode.BOX;
        ContainerDebugState.SelectionBox box = scanBox;
        Set<String> completedKeys = STATE.completedKeysSnapshot(scanScopeKey);

        while (nextChunkIndex < pendingChunks.size()) {
            long[] coord = pendingChunks.get(nextChunkIndex++);
            int cx = (int) coord[0];
            int cz = (int) coord[1];
            LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
            if (chunk == null) {
                continue;
            }
            LevelChunkSection[] sections = chunk.getSections();
            int minSectionY = chunk.getMinSectionY();
            int baseX = cx << 4;
            int baseZ = cz << 4;

            for (int si = 0; si < sections.length; si++) {
                LevelChunkSection section = sections[si];
                if (section == null || section.hasOnlyAir()) {
                    continue;
                }
                int secBaseY = (minSectionY + si) << 4;
                if (boxMode) {
                    if (!box.intersectsChunkSection(baseX, secBaseY, baseZ)) {
                        continue;
                    }
                } else {
                    int dyMin = Math.max(0, Math.max(secBaseY - oy, oy - (secBaseY + 15)));
                    if (dyMin * dyMin > rSq) {
                        continue;
                    }
                }
                if (!section.maybeHas(state -> targets.contains(state.getBlock()))) {
                    continue;
                }

                int lyStart = boxMode ? Math.max(0, box.minY() - secBaseY) : 0;
                int lyEnd = boxMode ? Math.min(15, box.maxY() - secBaseY) : 15;
                int lzStart = boxMode ? Math.max(0, box.minZ() - baseZ) : 0;
                int lzEnd = boxMode ? Math.min(15, box.maxZ() - baseZ) : 15;
                int lxStart = boxMode ? Math.max(0, box.minX() - baseX) : 0;
                int lxEnd = boxMode ? Math.min(15, box.maxX() - baseX) : 15;

                for (int ly = lyStart; ly <= lyEnd; ly++) {
                    int wy = secBaseY + ly;
                    int dySq = (wy - oy) * (wy - oy);
                    if (!boxMode && dySq > rSq) {
                        continue;
                    }
                    for (int lz = lzStart; lz <= lzEnd; lz++) {
                        int wz = baseZ + lz;
                        int dyzSq = dySq + (wz - oz) * (wz - oz);
                        if (!boxMode && dyzSq > rSq) {
                            continue;
                        }
                        for (int lx = lxStart; lx <= lxEnd; lx++) {
                            int wx = baseX + lx;
                            if (!boxMode && dyzSq + (wx - ox) * (wx - ox) > rSq) {
                                continue;
                            }
                            Block b = section.getBlockState(lx, ly, lz).getBlock();
                            if (targets.contains(b)) {
                                boolean done = completedKeys.contains(wx + "," + wy + "," + wz);
                                inProgressResults.add(new TrackedBlock(wx, wy, wz, done));
                            }
                        }
                    }
                }
            }

            if (inProgressResults.size() > MAX_PENDING_MATCHES_BEFORE_TRIM) {
                trimInProgress(maxResults);
            }
            if ((System.nanoTime() - start) >= TICK_BUDGET_NANOS) {
                return;
            }
        }

        finalizeScan(maxResults);
    }

    private static void trimInProgress(int maxResults) {
        int keep = Math.max(maxResults * 2, 512);
        if (inProgressResults.size() <= keep) {
            return;
        }
        inProgressResults.sort(Comparator.comparingDouble(
                b -> distSq(b.x() + 0.5d, b.y() + 0.5d, b.z() + 0.5d, scanOriginX, scanOriginY, scanOriginZ)));
        inProgressResults.subList(keep, inProgressResults.size()).clear();
    }

    private static void finalizeScan(int maxResults) {
        // 优先保留未完成的方块（防止大机器超上限时漏掉未完成目标），再按距玩家距离排序
        inProgressResults.sort((a, b) -> {
            if (a.completed() != b.completed()) {
                return a.completed() ? 1 : -1;
            }
            return Double.compare(
                    distSq(a.x() + 0.5d, a.y() + 0.5d, a.z() + 0.5d, scanOriginX, scanOriginY, scanOriginZ),
                    distSq(b.x() + 0.5d, b.y() + 0.5d, b.z() + 0.5d, scanOriginX, scanOriginY, scanOriginZ));
        });
        int count = Math.min(inProgressResults.size(), maxResults);
        TrackedBlock[] snap = new TrackedBlock[count];
        int done = 0;
        for (int i = 0; i < count; i++) {
            TrackedBlock item = inProgressResults.get(i);
            snap[i] = item;
            if (item.completed()) {
                done++;
            }
        }
        activeSnapshot = snap;
        totalMatched = count;
        completedMatched = done;
        incompleteMatched = count - done;
        lastCompletedOriginX = scanOriginX;
        lastCompletedOriginY = scanOriginY;
        lastCompletedOriginZ = scanOriginZ;
        inProgressResults.clear();
        pendingChunks = List.of();
        nextChunkIndex = 0;
        scanning = false;
    }

    private static void refreshSnapshotCompletionStates() {
        TrackedBlock[] old = activeSnapshot;
        if (old.length == 0) {
            return;
        }
        Set<String> completedKeys = STATE.completedKeysSnapshot(currentScopeKey());
        TrackedBlock[] updated = new TrackedBlock[old.length];
        int done = 0;
        for (int i = 0; i < old.length; i++) {
            TrackedBlock b = old[i];
            boolean c = completedKeys.contains(b.x() + "," + b.y() + "," + b.z());
            updated[i] = new TrackedBlock(b.x(), b.y(), b.z(), c);
            if (c) {
                done++;
            }
        }
        activeSnapshot = updated;
        totalMatched = updated.length;
        completedMatched = done;
        incompleteMatched = updated.length - done;
    }

    private static void clearSnapshot() {
        activeSnapshot = new TrackedBlock[0];
        totalMatched = 0;
        completedMatched = 0;
        incompleteMatched = 0;
    }

    private static void resetScanState() {
        scanning = false;
        dirty = false;
        nextChunkIndex = 0;
        pendingChunks = List.of();
        inProgressResults.clear();
        scanTargetBlocks = Set.of();
        lastCompletedOriginX = Double.NaN;
        lastCompletedOriginY = Double.NaN;
        lastCompletedOriginZ = Double.NaN;
    }

    private static boolean isInsideCurrentScope(String scopeKey, int x, int y, int z,
                                                Minecraft mc, TechnicalSettings cfg) {
        ContainerDebugState.ScopeMode mode = STATE.getScopeMode(scopeKey);
        if (mode == ContainerDebugState.ScopeMode.BOX) {
            ContainerDebugState.SelectionBox box = STATE.getSelectionBox(scopeKey);
            return box.isComplete() && box.contains(x, y, z);
        }
        if (mc == null || mc.player == null) {
            return true;
        }
        int r = cfg.getContainerDebugRadius();
        int ox = (int) Math.floor(mc.player.getX());
        int oy = (int) Math.floor(mc.player.getY());
        int oz = (int) Math.floor(mc.player.getZ());
        return ContainerDebugState.matchesRadius(x, y, z, ox, oy, oz, r * r);
    }

    private static BlockPos findChestPartner(Level level, BlockPos pos, BlockState state) {
        if (state.getBlock() instanceof ChestBlock
                && state.hasProperty(ChestBlock.TYPE)
                && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
            Direction dir = ChestBlock.getConnectedDirection(state);
            BlockPos other = pos.relative(dir);
            if (level.getBlockState(other).getBlock() == state.getBlock()) {
                return other.immutable();
            }
        }
        return null;
    }

    private static String blockIdOf(Block block) {
        if (block == null || block instanceof AirBlock) {
            return null;
        }
        Identifier id = BuiltInRegistries.BLOCK.getKey(block);
        return id == null ? null : id.toString();
    }

    private static double distSq(double x1, double y1, double z1, double x2, double y2, double z2) {
        double dx = x1 - x2;
        double dy = y1 - y2;
        double dz = z1 - z2;
        return dx * dx + dy * dy + dz * dz;
    }

    /** 返回距玩家最近的未完成目标坐标（无未完成返回 {@code null}）。 */
    public static BlockPos nearestIncomplete() {
        TrackedBlock[] snap = activeSnapshot;
        for (TrackedBlock b : snap) {
            if (!b.completed()) {
                return new BlockPos(b.x(), b.y(), b.z());
            }
        }
        return null;
    }
}
