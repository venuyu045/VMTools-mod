package com.venus.tools.containerdebug;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 容器调试标记核心状态与范围计算（纯 Java，无 Minecraft 依赖，便于单测）。
 *
 * <p>按 {@code worldKey + dimension} 隔离保存各世界/维度的已完成坐标与 Pos1/Pos2 两点选区；
 * 单维度最多保留 {@link #MAX_COMPLETED_PER_DIM} 条已完成坐标（超出时淘汰最早记录，防止文件无限膨胀）。
 */
public final class ContainerDebugState {

    public static final int MAX_COMPLETED_PER_DIM = 4096;
    public static final int MAX_TOTAL_DIMENSIONS = 64;
    public static final String DEFAULT_TARGET_ID = "minecraft:crafter";

    /** 范围扫描模式。 */
    public enum ScopeMode {
        RADIUS("半径"),
        BOX("选区");

        private final String displayName;

        ScopeMode(String displayName) {
            this.displayName = displayName;
        }

        public String displayName() {
            return displayName;
        }

        public ScopeMode next() {
            ScopeMode[] values = values();
            return values[(ordinal() + 1) % values.length];
        }
    }

    /** 3D 透视显示过滤模式。 */
    public enum DisplayFilter {
        ALL("全部"),
        INCOMPLETE_ONLY("仅未完成"),
        COMPLETED_ONLY("仅已完成");

        private final String displayName;

        DisplayFilter(String displayName) {
            this.displayName = displayName;
        }

        public String displayName() {
            return displayName;
        }

        public DisplayFilter next() {
            DisplayFilter[] values = values();
            return values[(ordinal() + 1) % values.length];
        }
    }

    /** 常用生电调试容器预设。 */
    public record PresetTarget(String id, String label) {
    }

    public static final List<PresetTarget> PRESETS = List.of(
            new PresetTarget("minecraft:crafter", "合成器"),
            new PresetTarget("minecraft:hopper", "漏斗"),
            new PresetTarget("minecraft:dispenser", "发射器"),
            new PresetTarget("minecraft:dropper", "投掷器"),
            new PresetTarget("minecraft:chest", "箱子"),
            new PresetTarget("minecraft:trapped_chest", "陷阱箱"),
            new PresetTarget("minecraft:barrel", "木桶"),
            new PresetTarget("minecraft:furnace", "熔炉"),
            new PresetTarget("minecraft:blast_furnace", "高炉"),
            new PresetTarget("minecraft:smoker", "烟熏炉")
    );

    /** 紧凑整数方块坐标。 */
    public record BlockCoord(int x, int y, int z) {
        public String toKey() {
            return x + "," + y + "," + z;
        }

        public static BlockCoord parseKey(String raw) {
            if (raw == null || raw.isBlank()) {
                return null;
            }
            String[] parts = raw.trim().split(",");
            if (parts.length != 3) {
                return null;
            }
            try {
                int x = Integer.parseInt(parts[0].trim());
                int y = Integer.parseInt(parts[1].trim());
                int z = Integer.parseInt(parts[2].trim());
                return new BlockCoord(x, y, z);
            } catch (NumberFormatException ignored) {
                return null;
            }
        }

        public String formatShort() {
            return x + ", " + y + ", " + z;
        }
    }

    /** 两点盒状选区。 */
    public record SelectionBox(BlockCoord pos1, BlockCoord pos2) {
        public boolean isComplete() {
            return pos1 != null && pos2 != null;
        }

        public int minX() {
            return Math.min(pos1.x(), pos2.x());
        }

        public int maxX() {
            return Math.max(pos1.x(), pos2.x());
        }

        public int minY() {
            return Math.min(pos1.y(), pos2.y());
        }

        public int maxY() {
            return Math.max(pos1.y(), pos2.y());
        }

        public int minZ() {
            return Math.min(pos1.z(), pos2.z());
        }

        public int maxZ() {
            return Math.max(pos1.z(), pos2.z());
        }

        public int sizeX() {
            return isComplete() ? (maxX() - minX() + 1) : 0;
        }

        public int sizeY() {
            return isComplete() ? (maxY() - minY() + 1) : 0;
        }

        public int sizeZ() {
            return isComplete() ? (maxZ() - minZ() + 1) : 0;
        }

        public long volume() {
            return isComplete() ? (long) sizeX() * sizeY() * sizeZ() : 0L;
        }

        public boolean contains(int x, int y, int z) {
            return isComplete()
                    && x >= minX() && x <= maxX()
                    && y >= minY() && y <= maxY()
                    && z >= minZ() && z <= maxZ();
        }

        public boolean intersectsChunkSection(int baseX, int baseY, int baseZ) {
            if (!isComplete()) {
                return false;
            }
            return baseX + 15 >= minX() && baseX <= maxX()
                    && baseY + 15 >= minY() && baseY <= maxY()
                    && baseZ + 15 >= minZ() && baseZ <= maxZ();
        }

        public boolean intersectsChunk(int chunkX, int chunkZ) {
            if (!isComplete()) {
                return false;
            }
            int baseX = chunkX << 4;
            int baseZ = chunkZ << 4;
            return baseX + 15 >= minX() && baseX <= maxX()
                    && baseZ + 15 >= minZ() && baseZ <= maxZ();
        }

        public double centerX() {
            return (minX() + maxX() + 1) * 0.5d;
        }

        public double centerY() {
            return (minY() + maxY() + 1) * 0.5d;
        }

        public double centerZ() {
            return (minZ() + maxZ() + 1) * 0.5d;
        }
    }

    /** 可序列化的单维度数据快照。 */
    public static final class DimensionData {
        public ScopeMode scopeMode = ScopeMode.RADIUS;
        public String pos1;
        public String pos2;
        public List<String> completed = new ArrayList<>();

        public DimensionData() {
        }

        public DimensionData copy() {
            DimensionData c = new DimensionData();
            c.scopeMode = scopeMode == null ? ScopeMode.RADIUS : scopeMode;
            c.pos1 = pos1;
            c.pos2 = pos2;
            c.completed = completed == null ? new ArrayList<>() : new ArrayList<>(completed);
            return c;
        }
    }

    /** 内存中的单维度状态。 */
    private static final class DimEntry {
        ScopeMode scopeMode = ScopeMode.RADIUS;
        BlockCoord pos1;
        BlockCoord pos2;
        final LinkedHashSet<String> completed = new LinkedHashSet<>();

        void addCompleted(String key) {
            if (key == null || key.isEmpty()) {
                return;
            }
            if (completed.contains(key)) {
                return;
            }
            while (completed.size() >= MAX_COMPLETED_PER_DIM) {
                var it = completed.iterator();
                if (!it.hasNext()) {
                    break;
                }
                it.next();
                it.remove();
            }
            completed.add(key);
        }

        DimensionData toData() {
            DimensionData d = new DimensionData();
            d.scopeMode = scopeMode == null ? ScopeMode.RADIUS : scopeMode;
            d.pos1 = pos1 == null ? null : pos1.toKey();
            d.pos2 = pos2 == null ? null : pos2.toKey();
            d.completed = new ArrayList<>(completed);
            return d;
        }

        static DimEntry fromData(DimensionData d) {
            DimEntry e = new DimEntry();
            if (d == null) {
                return e;
            }
            e.scopeMode = d.scopeMode == null ? ScopeMode.RADIUS : d.scopeMode;
            e.pos1 = BlockCoord.parseKey(d.pos1);
            e.pos2 = BlockCoord.parseKey(d.pos2);
            if (d.completed != null) {
                for (String raw : d.completed) {
                    BlockCoord parsed = BlockCoord.parseKey(raw);
                    if (parsed != null) {
                        e.addCompleted(parsed.toKey());
                    }
                }
            }
            return e;
        }
    }

    private final Map<String, DimEntry> dimensions = new LinkedHashMap<>();

    public static String makeScopeKey(String worldKey, String dimensionId) {
        String w = (worldKey == null || worldKey.isBlank()) ? "default" : worldKey.trim();
        String d = (dimensionId == null || dimensionId.isBlank()) ? "minecraft:overworld" : dimensionId.trim();
        return w + "::" + d;
    }

    public static boolean isPresetId(String blockId) {
        if (blockId == null) {
            return false;
        }
        String norm = blockId.trim();
        for (PresetTarget preset : PRESETS) {
            if (preset.id().equals(norm)) {
                return true;
            }
        }
        return false;
    }

    private DimEntry getOrCreate(String scopeKey) {
        String key = (scopeKey == null || scopeKey.isBlank()) ? "default::minecraft:overworld" : scopeKey;
        DimEntry entry = dimensions.get(key);
        if (entry != null) {
            return entry;
        }
        while (dimensions.size() >= MAX_TOTAL_DIMENSIONS) {
            var it = dimensions.entrySet().iterator();
            if (!it.hasNext()) {
                break;
            }
            it.next();
            it.remove();
        }
        entry = new DimEntry();
        dimensions.put(key, entry);
        return entry;
    }

    public synchronized ScopeMode getScopeMode(String scopeKey) {
        DimEntry entry = dimensions.get(scopeKey);
        return entry == null ? ScopeMode.RADIUS : entry.scopeMode;
    }

    public synchronized void setScopeMode(String scopeKey, ScopeMode mode) {
        DimEntry entry = getOrCreate(scopeKey);
        entry.scopeMode = mode == null ? ScopeMode.RADIUS : mode;
    }

    public synchronized BlockCoord getPos1(String scopeKey) {
        DimEntry entry = dimensions.get(scopeKey);
        return entry == null ? null : entry.pos1;
    }

    public synchronized BlockCoord getPos2(String scopeKey) {
        DimEntry entry = dimensions.get(scopeKey);
        return entry == null ? null : entry.pos2;
    }

    public synchronized SelectionBox getSelectionBox(String scopeKey) {
        DimEntry entry = dimensions.get(scopeKey);
        if (entry == null) {
            return new SelectionBox(null, null);
        }
        return new SelectionBox(entry.pos1, entry.pos2);
    }

    public synchronized void setPos1(String scopeKey, BlockCoord coord) {
        getOrCreate(scopeKey).pos1 = coord;
    }

    public synchronized void setPos2(String scopeKey, BlockCoord coord) {
        getOrCreate(scopeKey).pos2 = coord;
    }

    public synchronized void clearBox(String scopeKey) {
        DimEntry entry = dimensions.get(scopeKey);
        if (entry != null) {
            entry.pos1 = null;
            entry.pos2 = null;
        }
    }

    public synchronized boolean isCompleted(String scopeKey, int x, int y, int z) {
        DimEntry entry = dimensions.get(scopeKey);
        return entry != null && entry.completed.contains(x + "," + y + "," + z);
    }

    public synchronized boolean markCompleted(String scopeKey, int x, int y, int z) {
        DimEntry entry = getOrCreate(scopeKey);
        String key = x + "," + y + "," + z;
        if (entry.completed.contains(key)) {
            return false;
        }
        entry.addCompleted(key);
        return true;
    }

    public synchronized boolean markIncomplete(String scopeKey, int x, int y, int z) {
        DimEntry entry = dimensions.get(scopeKey);
        if (entry == null) {
            return false;
        }
        return entry.completed.remove(x + "," + y + "," + z);
    }

    /** 切换完成状态；返回切换后的状态（{@code true} = 已完成，{@code false} = 未完成）。 */
    public synchronized boolean toggleCompleted(String scopeKey, int x, int y, int z) {
        DimEntry entry = getOrCreate(scopeKey);
        String key = x + "," + y + "," + z;
        if (entry.completed.remove(key)) {
            return false;
        }
        entry.addCompleted(key);
        return true;
    }

    /** 将指定坐标列表全部标记为已完成；返回变更数量。 */
    public synchronized int markAllCompleted(String scopeKey, Collection<BlockCoord> coords) {
        if (coords == null || coords.isEmpty()) {
            return 0;
        }
        DimEntry entry = getOrCreate(scopeKey);
        int changed = 0;
        for (BlockCoord c : coords) {
            if (c == null) {
                continue;
            }
            String key = c.toKey();
            if (!entry.completed.contains(key)) {
                entry.addCompleted(key);
                changed++;
            }
        }
        return changed;
    }

    /** 将指定坐标列表全部标记为未完成；返回变更数量。 */
    public synchronized int markAllIncomplete(String scopeKey, Collection<BlockCoord> coords) {
        if (coords == null || coords.isEmpty()) {
            return 0;
        }
        DimEntry entry = dimensions.get(scopeKey);
        if (entry == null) {
            return 0;
        }
        int changed = 0;
        for (BlockCoord c : coords) {
            if (c != null && entry.completed.remove(c.toKey())) {
                changed++;
            }
        }
        return changed;
    }

    /** 清空指定维度的全部已完成记录；返回清除数量。 */
    public synchronized int clearCompleted(String scopeKey) {
        DimEntry entry = dimensions.get(scopeKey);
        if (entry == null) {
            return 0;
        }
        int n = entry.completed.size();
        entry.completed.clear();
        return n;
    }

    public synchronized int completedCount(String scopeKey) {
        DimEntry entry = dimensions.get(scopeKey);
        return entry == null ? 0 : entry.completed.size();
    }

    public synchronized Set<String> completedKeysSnapshot(String scopeKey) {
        DimEntry entry = dimensions.get(scopeKey);
        if (entry == null || entry.completed.isEmpty()) {
            return Collections.emptySet();
        }
        return new LinkedHashSet<>(entry.completed);
    }

    public synchronized Map<String, DimensionData> toSnapshot() {
        Map<String, DimensionData> out = new LinkedHashMap<>();
        for (Map.Entry<String, DimEntry> e : dimensions.entrySet()) {
            DimEntry d = e.getValue();
            if (d.pos1 != null || d.pos2 != null || d.scopeMode != ScopeMode.RADIUS || !d.completed.isEmpty()) {
                out.put(e.getKey(), d.toData());
            }
        }
        return out;
    }

    public synchronized void loadSnapshot(Map<String, DimensionData> data) {
        dimensions.clear();
        if (data == null || data.isEmpty()) {
            return;
        }
        int count = 0;
        for (Map.Entry<String, DimensionData> e : data.entrySet()) {
            if (count >= MAX_TOTAL_DIMENSIONS) {
                break;
            }
            if (e.getKey() == null || e.getKey().isBlank() || e.getValue() == null) {
                continue;
            }
            dimensions.put(e.getKey(), DimEntry.fromData(e.getValue()));
            count++;
        }
    }

    /** 归一化目标方块 ID 列表：去空、去重、保序；为空时可按需回退默认合成器。 */
    public static List<String> sanitizeTargetIds(List<String> raw, boolean fallbackToDefault) {
        LinkedHashSet<String> out = new LinkedHashSet<>();
        if (raw != null) {
            for (String item : raw) {
                if (item == null) {
                    continue;
                }
                String trimmed = item.trim();
                if (!trimmed.isEmpty()) {
                    if (!trimmed.contains(":")) {
                        trimmed = "minecraft:" + trimmed;
                    }
                    out.add(trimmed);
                }
            }
        }
        if (out.isEmpty() && fallbackToDefault) {
            out.add(DEFAULT_TARGET_ID);
        }
        return new ArrayList<>(out);
    }

    /** 判断某个坐标是否处于当前半径范围内。 */
    public static boolean matchesRadius(int x, int y, int z, int ox, int oy, int oz, int radiusSq) {
        long dx = x - ox;
        long dy = y - oy;
        long dz = z - oz;
        return dx * dx + dy * dy + dz * dz <= radiusSq;
    }

    /** 将摄像机浮点世界坐标向下取整为方块坐标（支持灵魂出窍 / Freecam 定位）。 */
    public static BlockCoord floorCameraCoord(double camX, double camY, double camZ) {
        if (!Double.isFinite(camX) || !Double.isFinite(camY) || !Double.isFinite(camZ)) {
            return null;
        }
        return new BlockCoord((int) Math.floor(camX), (int) Math.floor(camY), (int) Math.floor(camZ));
    }

    /** 使用远端同步快照整体覆盖指定维度的范围与已完成集合。 */
    public synchronized void applyRemoteSnapshot(String scopeKey, ScopeMode mode,
                                                 BlockCoord pos1, BlockCoord pos2,
                                                 Collection<String> completedKeys) {
        DimEntry entry = getOrCreate(scopeKey);
        entry.scopeMode = mode == null ? ScopeMode.RADIUS : mode;
        entry.pos1 = pos1;
        entry.pos2 = pos2;
        entry.completed.clear();
        if (completedKeys != null) {
            for (String raw : completedKeys) {
                BlockCoord parsed = BlockCoord.parseKey(raw);
                if (parsed != null) {
                    entry.addCompleted(parsed.toKey());
                }
            }
        }
    }

    /** 检查一对大箱子坐标是否有任一处于完成状态。 */
    public synchronized boolean isAnyCompleted(String scopeKey, BlockCoord anchor, BlockCoord partner) {
        if (anchor != null && isCompleted(scopeKey, anchor.x(), anchor.y(), anchor.z())) {
            return true;
        }
        return partner != null && isCompleted(scopeKey, partner.x(), partner.y(), partner.z());
    }

    /** 联动更新一对大箱子坐标（或单个方块）。 */
    public synchronized boolean setCompletedWithPartner(String scopeKey, BlockCoord anchor, BlockCoord partner, boolean completed) {
        boolean changed = false;
        if (anchor != null) {
            changed |= completed
                    ? markCompleted(scopeKey, anchor.x(), anchor.y(), anchor.z())
                    : markIncomplete(scopeKey, anchor.x(), anchor.y(), anchor.z());
        }
        if (partner != null && !Objects.equals(anchor, partner)) {
            changed |= completed
                    ? markCompleted(scopeKey, partner.x(), partner.y(), partner.z())
                    : markIncomplete(scopeKey, partner.x(), partner.y(), partner.z());
        }
        return changed;
    }
}
