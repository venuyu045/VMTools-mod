package com.venus.tools.fashion.ping.render;

import com.venus.tools.common.config.PingSettings;
import com.venus.tools.common.config.ColorSettings;
import com.venus.tools.fashion.ping.PingService;
import com.venus.tools.fashion.ping.core.ClientContext;
import com.venus.tools.fashion.ping.core.PingData;
import com.venus.tools.fashion.ping.core.PingPreviewState;
import com.venus.tools.fashion.ping.core.PingRaycast;
import com.venus.tools.fashion.ping.core.PingStore;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * 标点目标 3D 高亮追踪器（#5 / #6）。
 *
 * <p>为实体描边 Mixin 提供 O(1) 的每帧高亮颜色查询，并收集当前维度中存活的方块标点供 3D 轮廓渲染。
 */
public final class PingHighlightTracker {

    public record ActiveBlockPing(PingData ping, BlockPos pos) {
    }

    private static final long FRAME_REFRESH_WINDOW_NS = 4_000_000L;
    private static final int MAX_RESOLVED_BLOCK_CACHE = 128;

    private static final Map<UUID, Integer> ACTIVE_ENTITY_COLORS = new HashMap<>();
    private static final List<ActiveBlockPing> ACTIVE_BLOCK_PINGS = new ArrayList<>();
    private static final Map<String, BlockPos> RESOLVED_BLOCK_POS_CACHE = new HashMap<>();

    private static long lastStoreVersion = -1L;
    private static String lastDimension = "";
    private static long lastRefreshMs;
    private static long lastFrameCheckNs;
    private static UUID lastPreviewEntityUuid;
    private static int lastPreviewEntityColor;
    private static boolean lastHighlightEnabled;
    private static volatile boolean anyEntityHighlight;
    private static volatile double maxHighlightDistSq = 128.0d * 128.0d;
    private static ClientLevel lastResolvedLevel;

    private PingHighlightTracker() {
    }

    /** 每帧在世界渲染阶段同步一次追踪缓存（仅当数据版本/预览目标变化或每 100ms 刷新）。 */
    public static void refreshFrame(Minecraft mc) {
        lastFrameCheckNs = System.nanoTime();
        if (mc == null || mc.level == null || mc.player == null) {
            clearState();
            return;
        }
        PingPreviewState.refreshInRenderFrame(mc);

        PingSettings config = PingService.getInstance().settings();
        if (config == null || !config.isEnabled() || !config.isHighlightTargets()) {
            if (lastHighlightEnabled || !ACTIVE_ENTITY_COLORS.isEmpty() || !ACTIVE_BLOCK_PINGS.isEmpty()) {
                clearState();
            }
            return;
        }
        lastHighlightEnabled = true;
        double maxDist = Math.max(16.0d, config.getMaxIconDistance());
        maxHighlightDistSq = maxDist * maxDist;

        String dimension = ClientContext.dimensionId();
        PingStore store = PingService.getInstance().relay().store();
        long storeVer = store.version();
        long nowWallMs = System.currentTimeMillis();

        PingRaycast.Target preview = PingPreviewState.currentTarget();
        UUID previewEntityUuid = preview != null ? preview.entityUuid() : null;
        int previewEntityColor = (previewEntityUuid != null && preview.kind() != null)
                ? ColorSettings.pingKindColor(preview.kind())
                : 0;

        boolean needRebuild = storeVer != lastStoreVersion
                || !Objects.equals(dimension, lastDimension)
                || !Objects.equals(previewEntityUuid, lastPreviewEntityUuid)
                || previewEntityColor != lastPreviewEntityColor
                || (nowWallMs - lastRefreshMs >= 100L);

        if (!needRebuild) {
            return;
        }

        lastStoreVersion = storeVer;
        lastDimension = dimension;
        lastPreviewEntityUuid = previewEntityUuid;
        lastPreviewEntityColor = previewEntityColor;
        lastRefreshMs = nowWallMs;

        ACTIVE_ENTITY_COLORS.clear();
        ACTIVE_BLOCK_PINGS.clear();

        UUID self = ClientContext.selfUuid();
        long storeNow = store.now();
        List<PingData> pings = dimension.isBlank() ? List.of() : store.snapshot(dimension, storeNow);
        for (int i = 0; i < pings.size(); i++) {
            PingData ping = pings.get(i);
            boolean own = self != null && ping.isOwn(self);
            if (own && !config.isShowOwnPings()) {
                continue;
            }
            if (!own && !config.isShowOthersPings()) {
                continue;
            }
            if (config.isPlayerMuted(ping.playerUuid(), ping.playerName())) {
                continue;
            }
            if (ping.targetUuid() != null) {
                ACTIVE_ENTITY_COLORS.put(ping.targetUuid(), ColorSettings.pingKindColor(ping.kind()));
            } else if (!ping.hasEntityTarget()) {
                BlockPos bpos = resolvePingBlockPos(mc.level, ping);
                if (bpos != null) {
                    ACTIVE_BLOCK_PINGS.add(new ActiveBlockPing(ping, bpos));
                }
            }
        }

        if (previewEntityUuid != null && previewEntityColor != 0) {
            ACTIVE_ENTITY_COLORS.put(previewEntityUuid, previewEntityColor);
        }
        anyEntityHighlight = !ACTIVE_ENTITY_COLORS.isEmpty();
        if (RESOLVED_BLOCK_POS_CACHE.size() > MAX_RESOLVED_BLOCK_CACHE) {
            RESOLVED_BLOCK_POS_CACHE.clear();
        }
    }

    private static void refreshIfFrameStale(Minecraft mc) {
        long nowNs = System.nanoTime();
        if (nowNs - lastFrameCheckNs >= FRAME_REFRESH_WINDOW_NS) {
            refreshFrame(mc);
        }
    }

    /**
     * O(1) 查询指定实体当前是否应显示标点高亮描边（0 表示不高亮；按最远标点距离裁剪）。
     */
    public static int highlightColorFor(Entity entity) {
        if (entity == null || !entity.isAlive() || entity.isRemoved()) {
            return 0;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null || mc.player == null) {
            return 0;
        }
        refreshIfFrameStale(mc);
        if (!anyEntityHighlight) {
            return 0;
        }
        if (entity.equals(mc.player)
                && mc.options != null && mc.options.getCameraType() == CameraType.FIRST_PERSON) {
            return 0;
        }
        if (mc.player.distanceToSqr(entity) > maxHighlightDistSq) {
            return 0;
        }
        Integer color = ACTIVE_ENTITY_COLORS.get(entity.getUUID());
        return color == null ? 0 : color;
    }

    public static boolean hasEntityHighlights() {
        return anyEntityHighlight;
    }

    public static Map<UUID, Integer> activeEntityColors() {
        return ACTIVE_ENTITY_COLORS;
    }

    public static List<ActiveBlockPing> activeBlockPings() {
        return ACTIVE_BLOCK_PINGS;
    }

    /**
     * 解析一条方块标点对应的世界方块坐标：
     * <ul>
     *   <li>若本地已记录精确 {@link PingData#blockPos()}，优先校验并返回它；</li>
     *   <li>否则（如队友发来的远程标点），从命中点 {@code (x, y, z)} 按 6 个法向微偏探测最近的非空气/非流体方块。</li>
     * </ul>
     */
    public static BlockPos resolvePingBlockPos(ClientLevel level, PingData ping) {
        if (level == null || ping == null) {
            return null;
        }
        if (level != lastResolvedLevel) {
            RESOLVED_BLOCK_POS_CACHE.clear();
            lastResolvedLevel = level;
        }
        BlockPos explicit = ping.blockPos();
        if (explicit != null) {
            int cx = explicit.getX() >> 4;
            int cz = explicit.getZ() >> 4;
            if (!level.getChunkSource().hasChunk(cx, cz) || level.getBlockState(explicit).isAir()) {
                return null;
            }
            return explicit;
        }
        String pingId = ping.id();
        if (pingId != null && !pingId.isEmpty()) {
            BlockPos cached = RESOLVED_BLOCK_POS_CACHE.get(pingId);
            if (cached != null) {
                int cx = cached.getX() >> 4;
                int cz = cached.getZ() >> 4;
                if (level.getChunkSource().hasChunk(cx, cz) && !level.getBlockState(cached).isAir()) {
                    return cached;
                }
                RESOLVED_BLOCK_POS_CACHE.remove(pingId);
            }
        }
        double x = ping.x();
        double y = ping.y();
        double z = ping.z();
        BlockPos resolved = null;
        BlockPos center = BlockPos.containing(x, y, z);
        if (isValidSolidOrOutlineBlock(level, center)) {
            resolved = center;
        } else {
            final double eps = 0.05d;
            double[] probes = {
                    x - eps, y, z,
                    x + eps, y, z,
                    x, y - eps, z,
                    x, y + eps, z,
                    x, y, z - eps,
                    x, y, z + eps
            };
            for (int i = 0; i < probes.length; i += 3) {
                BlockPos candidate = BlockPos.containing(probes[i], probes[i + 1], probes[i + 2]);
                if (isValidSolidOrOutlineBlock(level, candidate)) {
                    resolved = candidate;
                    break;
                }
            }
        }
        if (resolved != null && pingId != null && !pingId.isEmpty()) {
            if (RESOLVED_BLOCK_POS_CACHE.size() >= MAX_RESOLVED_BLOCK_CACHE) {
                RESOLVED_BLOCK_POS_CACHE.clear();
            }
            RESOLVED_BLOCK_POS_CACHE.put(pingId, resolved);
        }
        return resolved;
    }

    private static boolean isValidSolidOrOutlineBlock(ClientLevel level, BlockPos pos) {
        int cx = pos.getX() >> 4;
        int cz = pos.getZ() >> 4;
        if (!level.getChunkSource().hasChunk(cx, cz)) {
            return false;
        }
        BlockState state = level.getBlockState(pos);
        if (state.isAir()) {
            return false;
        }
        VoxelShape shape = state.getShape(level, pos);
        return !shape.isEmpty() || !state.getFluidState().isEmpty();
    }

    public static void invalidate() {
        clearState();
    }

    private static void clearState() {
        ACTIVE_ENTITY_COLORS.clear();
        ACTIVE_BLOCK_PINGS.clear();
        RESOLVED_BLOCK_POS_CACHE.clear();
        lastResolvedLevel = null;
        lastStoreVersion = -1L;
        lastDimension = "";
        lastRefreshMs = 0L;
        lastFrameCheckNs = 0L;
        lastPreviewEntityUuid = null;
        lastPreviewEntityColor = 0;
        lastHighlightEnabled = false;
        anyEntityHighlight = false;
    }
}
