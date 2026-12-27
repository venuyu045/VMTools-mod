package com.venus.tools.blocksearch;

import com.venus.tools.ToolsClient;
import com.venus.tools.common.config.TechnicalSettings;
import com.venus.tools.common.util.FuzzyMatcher;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.AirBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 方块搜索与分片透视扫描服务。
 *
 * <p>核心性能策略：
 * <ul>
 *   <li>全部扫描均在客户端主线程以 <b>每 tick ≤ 2.5 ms</b> 的时间预算分片推进，零线程竞争、零卡帧；</li>
 *   <li>利用 {@link LevelChunkSection#maybeHas} 在调色板级 O(1) 跳过不包含目标方块的 16×16×16 区块段；</li>
 *   <li>扫描结果汇总后按距玩家距离排序并按 {@code blockSearchMaxResults} 限流，生成紧凑只读快照供渲染器消费。</li>
 * </ul>
 */
public final class BlockSearchService {

    /** 单个已匹配的世界方块快照。 */
    public record HighlightedBlock(int x, int y, int z, int rgb) {
    }

    /** 方块检索目录条目。 */
    public record BlockCatalogEntry(String id, String path, String normalizedPath, String displayName, Block block) {
    }

    private static final long TICK_BUDGET_NANOS = 2_500_000L;
    private static final long RESCAN_INTERVAL_MS = 2500L;
    private static final double MOVE_RESCAN_DIST_SQ = 10.0d * 10.0d;
    private static final int MAX_PENDING_MATCHES_BEFORE_TRIM = 4096;

    private static final BlockSearchState STATE = new BlockSearchState();
    private static volatile HighlightedBlock[] activeSnapshot = new HighlightedBlock[0];
    private static volatile boolean scanning = false;
    private static volatile int lastTotalMatched = 0;

    private static List<BlockCatalogEntry> catalogCache;
    private static String catalogLocaleTag = "";

    // 增量扫描状态（仅主线程读写）
    private static ClientLevel scanLevel;
    private static Map<Block, Integer> scanTargetColors = Map.of();
    private static int centerChunkX;
    private static int centerChunkZ;
    private static int scanChunkRadius;
    private static int scanBlockRadiusSq;
    private static double scanOriginX;
    private static double scanOriginY;
    private static double scanOriginZ;
    private static int nextChunkIndex;
    private static List<long[]> pendingChunks = List.of();
    private static final List<HighlightedBlock> inProgressResults = new ArrayList<>(256);
    private static boolean dirty = false;
    private static long lastScanStartMs = 0L;
    private static double lastCompletedOriginX = Double.NaN;
    private static double lastCompletedOriginY = Double.NaN;
    private static double lastCompletedOriginZ = Double.NaN;

    private BlockSearchService() {
    }

    public static BlockSearchState state() {
        return STATE;
    }

    public static TechnicalSettings settings() {
        ToolsClient client = ToolsClient.getInstance();
        return (client != null && client.getConfig() != null)
                ? client.getConfig().getTechnical()
                : new TechnicalSettings();
    }

    public static HighlightedBlock[] snapshot() {
        return activeSnapshot;
    }

    public static boolean isScanning() {
        return scanning;
    }

    public static int lastTotalMatched() {
        return lastTotalMatched;
    }

    /** 打开方块搜索界面（可预填初始查询词）。 */
    public static void openScreen() {
        openScreen(null);
    }

    public static void openScreen(String initialQuery) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.gui != null) {
            mc.gui.setScreen(new com.venus.tools.blocksearch.gui.BlockSearchScreen(mc.gui.screen(), initialQuery));
        }
    }

    /** 切换某个方块的选中状态并立即触发重新扫描。 */
    public static boolean toggleBlock(String blockId) {
        boolean selected = STATE.toggle(blockId);
        markDirty();
        return selected;
    }

    /** 清空全部选中方块及透视结果。 */
    public static void clearAll() {
        STATE.clear();
        resetScanState();
        activeSnapshot = new HighlightedBlock[0];
        lastTotalMatched = 0;
    }

    /** 请求重新扫描周围区块（配置变更 / 选区变更 / 手动点击扫描时调用）。 */
    public static void markDirty() {
        dirty = true;
        // 立即中止进行中的旧扫描，避免取消勾选或改半径后旧结果覆盖新快照
        resetScanState();
        if (STATE.isEmpty()) {
            activeSnapshot = new HighlightedBlock[0];
            lastTotalMatched = 0;
        }
    }

    /** 退服 / 切世界时清空全部扫描缓存（保留选区？为了避免切服脏坐标，仅清空结果并触发重扫）。 */
    public static void onDisconnect() {
        resetScanState();
        activeSnapshot = new HighlightedBlock[0];
        lastTotalMatched = 0;
        scanLevel = null;
        dirty = !STATE.isEmpty();
    }

    /** 构建/缓存方块目录（语言切换时自动重建）。 */
    public static List<BlockCatalogEntry> catalog() {
        Minecraft mc = Minecraft.getInstance();
        String locale = (mc != null && mc.options != null && mc.options.languageCode != null)
                ? mc.options.languageCode
                : "";
        if (catalogCache != null && locale.equals(catalogLocaleTag)) {
            return catalogCache;
        }
        List<BlockCatalogEntry> list = new ArrayList<>(1200);
        for (Block block : BuiltInRegistries.BLOCK) {
            if (block instanceof AirBlock) {
                continue;
            }
            Identifier id = BuiltInRegistries.BLOCK.getKey(block);
            if (id == null) {
                continue;
            }
            String fullId = id.toString();
            String path = id.getPath();
            String normPath = path.replace('_', ' ');
            String displayName;
            try {
                displayName = block.getName().getString();
            } catch (Throwable ignored) {
                displayName = normPath;
            }
            list.add(new BlockCatalogEntry(fullId, path, normPath, displayName, block));
        }
        list.sort(Comparator.comparing(BlockCatalogEntry::displayName, String::compareToIgnoreCase));
        catalogCache = list;
        catalogLocaleTag = locale;
        return list;
    }

    /** 使用 {@link FuzzyMatcher} 对方块目录执行模糊搜索并按匹配度 + 选中态排序。 */
    public static List<BlockCatalogEntry> search(String query, boolean selectedOnly) {
        List<BlockCatalogEntry> all = catalog();
        String q = FuzzyMatcher.normalize(query);
        record Scored(BlockCatalogEntry entry, int score, boolean selected) {
        }
        List<Scored> scored = new ArrayList<>();
        for (BlockCatalogEntry entry : all) {
            boolean selected = STATE.isSelected(entry.id());
            if (selectedOnly && !selected) {
                continue;
            }
            if (q.isEmpty()) {
                scored.add(new Scored(entry, selected ? 1 : 0, selected));
            } else {
                int s = FuzzyMatcher.matchAny(q, entry.displayName(), entry.normalizedPath(), entry.path(), entry.id());
                if (s >= 0) {
                    scored.add(new Scored(entry, s, selected));
                }
            }
        }
        scored.sort((a, b) -> {
            if (a.selected() != b.selected()) {
                return a.selected() ? -1 : 1;
            }
            int cmp = Integer.compare(b.score(), a.score());
            if (cmp != 0) {
                return cmp;
            }
            return a.entry().displayName().compareToIgnoreCase(b.entry().displayName());
        });
        List<BlockCatalogEntry> out = new ArrayList<>(scored.size());
        for (Scored item : scored) {
            out.add(item.entry());
        }
        return out;
    }

    /** 每 tick 驱动增量扫描（在 {@code ClientTickEvents.END_CLIENT_TICK} 中调用）。 */
    public static void tick(Minecraft mc) {
        if (mc == null || mc.level == null || mc.player == null) {
            if (activeSnapshot.length > 0 || scanning) {
                resetScanState();
                activeSnapshot = new HighlightedBlock[0];
                lastTotalMatched = 0;
            }
            return;
        }
        if (STATE.isEmpty()) {
            if (activeSnapshot.length > 0 || scanning) {
                resetScanState();
                activeSnapshot = new HighlightedBlock[0];
                lastTotalMatched = 0;
            }
            return;
        }

        if (mc.level != scanLevel) {
            resetScanState();
            scanLevel = mc.level;
            activeSnapshot = new HighlightedBlock[0];
            lastTotalMatched = 0;
            dirty = true;
        }

        double px = mc.player.getX();
        double py = mc.player.getY();
        double pz = mc.player.getZ();
        long nowMs = System.currentTimeMillis();

        boolean movedFar = Double.isNaN(lastCompletedOriginX)
                || distSq(px, py, pz, lastCompletedOriginX, lastCompletedOriginY, lastCompletedOriginZ) >= MOVE_RESCAN_DIST_SQ;

        if (!scanning && (dirty || movedFar || (nowMs - lastScanStartMs) >= RESCAN_INTERVAL_MS)) {
            beginScan(mc, px, py, pz, nowMs);
        }
        if (scanning) {
            continueScan(mc.level);
        }
    }

    private static void beginScan(Minecraft mc, double px, double py, double pz, long nowMs) {
        dirty = false;
        lastScanStartMs = nowMs;
        inProgressResults.clear();

        Map<String, Integer> selected = STATE.snapshot();
        Map<Block, Integer> targetMap = new HashMap<>(selected.size() * 2);
        for (Map.Entry<String, Integer> entry : selected.entrySet()) {
            Identifier id = Identifier.tryParse(entry.getKey());
            if (id == null) {
                continue;
            }
            Block block = BuiltInRegistries.BLOCK.getValue(id);
            if (block != null && !(block instanceof AirBlock)) {
                targetMap.put(block, entry.getValue());
            }
        }
        if (targetMap.isEmpty()) {
            resetScanState();
            activeSnapshot = new HighlightedBlock[0];
            lastTotalMatched = 0;
            return;
        }

        TechnicalSettings cfg = settings();
        int renderDistBlocks = Math.max(16, mc.options.getEffectiveRenderDistance() * 16);
        int radiusBlocks = Math.min(renderDistBlocks, cfg.getBlockSearchRadius());
        int chunkRadius = Math.max(1, (radiusBlocks + 15) >> 4);

        scanTargetColors = targetMap;
        scanOriginX = px;
        scanOriginY = py;
        scanOriginZ = pz;
        centerChunkX = ((int) Math.floor(px)) >> 4;
        centerChunkZ = ((int) Math.floor(pz)) >> 4;
        scanChunkRadius = chunkRadius;
        scanBlockRadiusSq = radiusBlocks * radiusBlocks;

        // 按区块距中心距离排序，近处最先扫描
        List<long[]> chunks = new ArrayList<>((chunkRadius * 2 + 1) * (chunkRadius * 2 + 1));
        for (int dx = -chunkRadius; dx <= chunkRadius; dx++) {
            for (int dz = -chunkRadius; dz <= chunkRadius; dz++) {
                if (dx * dx + dz * dz <= (chunkRadius + 1) * (chunkRadius + 1)) {
                    chunks.add(new long[]{centerChunkX + dx, centerChunkZ + dz, dx * dx + dz * dz});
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
        Map<Block, Integer> targets = scanTargetColors;
        int maxResults = settings().getBlockSearchMaxResults();
        int ox = (int) Math.floor(scanOriginX);
        int oy = (int) Math.floor(scanOriginY);
        int oz = (int) Math.floor(scanOriginZ);
        int rSq = scanBlockRadiusSq;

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
                // 垂直距离剪枝：整段超出球半径直接跳过
                int secBaseY = (minSectionY + si) << 4;
                int dyMin = Math.max(0, Math.max(secBaseY - oy, oy - (secBaseY + 15)));
                if (dyMin * dyMin > rSq) {
                    continue;
                }
                if (!section.maybeHas(state -> targets.containsKey(state.getBlock()))) {
                    continue;
                }
                for (int ly = 0; ly < 16; ly++) {
                    int wy = secBaseY + ly;
                    int dy = wy - oy;
                    int dySq = dy * dy;
                    if (dySq > rSq) {
                        continue;
                    }
                    for (int lz = 0; lz < 16; lz++) {
                        int wz = baseZ + lz;
                        int dz = wz - oz;
                        int dyzSq = dySq + dz * dz;
                        if (dyzSq > rSq) {
                            continue;
                        }
                        for (int lx = 0; lx < 16; lx++) {
                            int wx = baseX + lx;
                            int dx = wx - ox;
                            if (dyzSq + dx * dx > rSq) {
                                continue;
                            }
                            Block b = section.getBlockState(lx, ly, lz).getBlock();
                            Integer rgb = targets.get(b);
                            if (rgb != null) {
                                inProgressResults.add(new HighlightedBlock(wx, wy, wz, rgb));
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

        // 本轮扫描完成：按距离排序并更新渲染快照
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
        int total = inProgressResults.size();
        inProgressResults.sort(Comparator.comparingDouble(
                b -> distSq(b.x() + 0.5d, b.y() + 0.5d, b.z() + 0.5d, scanOriginX, scanOriginY, scanOriginZ)));
        int count = Math.min(total, maxResults);
        HighlightedBlock[] snap = new HighlightedBlock[count];
        for (int i = 0; i < count; i++) {
            snap[i] = inProgressResults.get(i);
        }
        activeSnapshot = snap;
        lastTotalMatched = total;
        lastCompletedOriginX = scanOriginX;
        lastCompletedOriginY = scanOriginY;
        lastCompletedOriginZ = scanOriginZ;
        inProgressResults.clear();
        pendingChunks = List.of();
        nextChunkIndex = 0;
        scanning = false;
    }

    private static void resetScanState() {
        scanning = false;
        dirty = false;
        nextChunkIndex = 0;
        pendingChunks = List.of();
        inProgressResults.clear();
        scanTargetColors = Map.of();
        lastCompletedOriginX = Double.NaN;
        lastCompletedOriginY = Double.NaN;
        lastCompletedOriginZ = Double.NaN;
    }

    private static double distSq(double x1, double y1, double z1, double x2, double y2, double z2) {
        double dx = x1 - x2;
        double dy = y1 - y2;
        double dz = z1 - z2;
        return dx * dx + dy * dy + dz * dz;
    }

    /** 调试/摘要 helper：返回距玩家最近的一块已匹配坐标（无结果返回 {@code null}）。 */
    public static BlockPos nearestMatch() {
        HighlightedBlock[] snap = activeSnapshot;
        if (snap.length == 0) {
            return null;
        }
        return new BlockPos(snap[0].x(), snap[0].y(), snap[0].z());
    }

    /** 返回已选中方块的简要调试字符串。 */
    public static String summary() {
        return Arrays.toString(STATE.selectedIdList().toArray());
    }
}
