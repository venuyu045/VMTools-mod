package com.venus.tools.blocksearch;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 方块透视搜索的选中状态与配色管理（纯 Java，无 Minecraft 依赖，便于单测）。
 */
public final class BlockSearchState {

    /** 高对比度循环色板（避免全灰全暗，确保在洞穴/深板岩/下界均醒目）。 */
    public static final int[] PALETTE_RGB = {
            0x38BDF8, // 天青蓝
            0xF59E0B, // 琥珀金
            0x4ADE80, // 翠绿
            0xF43F5E, // 玫红
            0xA78BFA, // 紫罗兰
            0xFB923C, // 亮橙
            0x2DD4BF, // 青碧
            0xE879F9, // 亮洋红
            0xFACC15, // 明黄
            0x60A5FA  // 钴蓝
    };

    private final Map<String, Integer> selectedColors = new LinkedHashMap<>();
    private int nextColorIndex = 0;

    /** 切换指定方块 ID 的选中状态；返回切换后是否处于选中态。 */
    public synchronized boolean toggle(String blockId) {
        if (blockId == null || blockId.isBlank()) {
            return false;
        }
        String key = blockId.trim();
        if (selectedColors.containsKey(key)) {
            selectedColors.remove(key);
            return false;
        }
        selectedColors.put(key, assignNextColor());
        return true;
    }

    /** 显式加入选中列表（若已存在则保留原颜色）。 */
    public synchronized int select(String blockId) {
        if (blockId == null || blockId.isBlank()) {
            return PALETTE_RGB[0];
        }
        String key = blockId.trim();
        return selectedColors.computeIfAbsent(key, ignored -> assignNextColor());
    }

    /** 移除指定方块 ID。 */
    public synchronized boolean remove(String blockId) {
        if (blockId == null) {
            return false;
        }
        return selectedColors.remove(blockId.trim()) != null;
    }

    /** 清空全部选中方块并重置色板下标。 */
    public synchronized void clear() {
        selectedColors.clear();
        nextColorIndex = 0;
    }

    public synchronized boolean isSelected(String blockId) {
        return blockId != null && selectedColors.containsKey(blockId.trim());
    }

    public synchronized int colorOf(String blockId) {
        if (blockId == null) {
            return PALETTE_RGB[0];
        }
        return selectedColors.getOrDefault(blockId.trim(), PALETTE_RGB[0]);
    }

    public synchronized int selectedCount() {
        return selectedColors.size();
    }

    public synchronized boolean isEmpty() {
        return selectedColors.isEmpty();
    }

    public synchronized Set<String> selectedIds() {
        return Collections.unmodifiableSet(new LinkedHashMap<>(selectedColors).keySet());
    }

    public synchronized Map<String, Integer> snapshot() {
        return new LinkedHashMap<>(selectedColors);
    }

    public synchronized List<String> selectedIdList() {
        return new ArrayList<>(selectedColors.keySet());
    }

    /** 分配下一个未与当前高亮重复的高对比度颜色。 */
    private int assignNextColor() {
        for (int i = 0; i < PALETTE_RGB.length; i++) {
            int candidate = PALETTE_RGB[(nextColorIndex + i) % PALETTE_RGB.length];
            if (!selectedColors.containsValue(candidate)) {
                nextColorIndex = (nextColorIndex + i + 1) % PALETTE_RGB.length;
                return candidate;
            }
        }
        int color = PALETTE_RGB[nextColorIndex % PALETTE_RGB.length];
        nextColorIndex = (nextColorIndex + 1) % PALETTE_RGB.length;
        return color;
    }
}
