package com.venus.tools.warehouse;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 仓库箱子透视高亮状态（纯 Java，无 Minecraft 依赖，便于单测）。
 *
 * <p>玩家在仓库物品搜索界面点击某个箱子坐标后，将该箱子加入高亮集合，
 * 渲染器会在世界中穿墙呼吸高亮该位置，便于进入仓库后快速定位箱子。
 */
public final class WarehouseHighlightStore {

    public static final int DEFAULT_CHEST_RGB = 0x38BDF8;

    private static final int[] CHEST_PALETTE_RGB = {
            0xF59E0B, // 琥珀金
            0x38BDF8, // 天青蓝
            0x4ADE80, // 翠绿
            0xF43F5E, // 玫红
            0xA78BFA, // 紫罗兰
            0xFB923C  // 亮橙
    };

    public record ChestKey(int x, int y, int z) {
    }

    public record HighlightedChest(
            int x,
            int y,
            int z,
            String itemName,
            String warehouseName,
            int count,
            int rgb
    ) {
        public ChestKey key() {
            return new ChestKey(x, y, z);
        }
    }

    private static final WarehouseHighlightStore GLOBAL = new WarehouseHighlightStore();

    private final Map<ChestKey, HighlightedChest> chests = new LinkedHashMap<>();
    private volatile HighlightedChest[] snapshot = new HighlightedChest[0];
    private int nextColorIdx = 0;

    public static WarehouseHighlightStore getInstance() {
        return GLOBAL;
    }

    /** 切换某个箱子坐标的高亮状态；返回操作后是否处于高亮中。 */
    public synchronized boolean toggle(int x, int y, int z, String itemName, String warehouseName, int count) {
        ChestKey key = new ChestKey(x, y, z);
        if (chests.containsKey(key)) {
            chests.remove(key);
            rebuildSnapshot();
            return false;
        }
        int rgb = CHEST_PALETTE_RGB[nextColorIdx % CHEST_PALETTE_RGB.length];
        nextColorIdx = (nextColorIdx + 1) % CHEST_PALETTE_RGB.length;
        chests.put(key, new HighlightedChest(
                x, y, z,
                itemName == null ? "" : itemName,
                warehouseName == null ? "" : warehouseName,
                Math.max(0, count),
                rgb));
        rebuildSnapshot();
        return true;
    }

    public synchronized boolean isHighlighted(int x, int y, int z) {
        return chests.containsKey(new ChestKey(x, y, z));
    }

    public synchronized void remove(int x, int y, int z) {
        if (chests.remove(new ChestKey(x, y, z)) != null) {
            rebuildSnapshot();
        }
    }

    public synchronized void clear() {
        if (chests.isEmpty()) {
            return;
        }
        chests.clear();
        nextColorIdx = 0;
        rebuildSnapshot();
    }

    public synchronized int count() {
        return chests.size();
    }

    public synchronized List<HighlightedChest> list() {
        return new ArrayList<>(chests.values());
    }

    public HighlightedChest[] snapshot() {
        return snapshot;
    }

    private void rebuildSnapshot() {
        snapshot = chests.values().toArray(new HighlightedChest[0]);
    }
}
