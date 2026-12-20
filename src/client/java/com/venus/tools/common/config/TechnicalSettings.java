package com.venus.tools.common.config;

import com.venus.tools.technical.CustomCommandBind;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 生电辅助配置区块。
 *
 * <p>序列化在主配置 {@code config/toolsmod/config.json} 的 {@code "technical"} 对象下，
 * 与路径点、时装、标点同级持久化管理。
 */
public final class TechnicalSettings {

    /** 掉落物 / 船 / 矿车透视渲染样式。 */
    public enum HighlightRenderMode {
        FILLED_AND_OUTLINE("填充+线框"),
        OUTLINE_ONLY("仅线框");

        private final String displayName;

        HighlightRenderMode(String displayName) {
            this.displayName = displayName;
        }

        public String displayName() {
            return displayName;
        }

        public HighlightRenderMode next() {
            HighlightRenderMode[] values = values();
            return values[(ordinal() + 1) % values.length];
        }
    }

    public static final String DEFAULT_DROPPED_ITEM_COLOR = "#FFAA00";
    public static final String DEFAULT_BOAT_COLOR = "#38BDF8";
    public static final String DEFAULT_MINECART_COLOR = "#4ADE80";
    public static final float DEFAULT_DROPPED_ITEM_ALPHA = 0.30f;
    public static final float DEFAULT_DROPPED_ITEM_BOX_SIZE = 0.38f;
    public static final int DEFAULT_DROPPED_ITEM_MAX_DISTANCE = 128;
    public static final int DEFAULT_DROPPED_ITEM_MAX_COUNT = 512;

    /** 物品 / 船 / 矿车透视渲染总开关。 */
    private boolean droppedItemHighlightEnabled = false;

    /** 总开关开启时是否渲染掉落物透视方块。 */
    private boolean highlightDroppedItems = true;

    /** 总开关开启时是否渲染船（含运输船 / 竹筏）透视方块。 */
    private boolean highlightBoats = true;

    /** 总开关开启时是否渲染全部类型矿车透视方块。 */
    private boolean highlightMinecarts = true;

    /** 掉落物透视方块十六进制颜色（{@code #RRGGBB}）。 */
    private String droppedItemColorHex = DEFAULT_DROPPED_ITEM_COLOR;

    /** 船透视方块十六进制颜色（{@code #RRGGBB}）。 */
    private String boatColorHex = DEFAULT_BOAT_COLOR;

    /** 矿车透视方块十六进制颜色（{@code #RRGGBB}）。 */
    private String minecartColorHex = DEFAULT_MINECART_COLOR;

    /** 掉落物透视方块填充透明度（0.05 ~ 0.90）。 */
    private float droppedItemFillAlpha = DEFAULT_DROPPED_ITEM_ALPHA;

    /** 掉落物透视方块边长（0.20 ~ 0.80 格）。 */
    private float droppedItemBoxSize = DEFAULT_DROPPED_ITEM_BOX_SIZE;

    /** 掉落物透视渲染最大距离上限（16 ~ 512 格；同时受客户端当前视距限制）。 */
    private int droppedItemMaxDistance = DEFAULT_DROPPED_ITEM_MAX_DISTANCE;

    /** 掉落物透视同时渲染的最大数量上限（64 ~ 2048，优先渲染离玩家最近的掉落物）。 */
    private int droppedItemMaxCount = DEFAULT_DROPPED_ITEM_MAX_COUNT;

    /** 掉落物透视渲染样式（默认填充+线框，可切换为仅线框）。 */
    private HighlightRenderMode highlightRenderMode = HighlightRenderMode.FILLED_AND_OUTLINE;

    /** 禁止被实体（动物、僵尸、玩家等）推动。 */
    private boolean noEntityPush = false;

    /** 禁止被流体（水流与岩浆流）推动。 */
    private boolean noFluidPush = false;

    /** 自定义快捷命令列表（支持聊天框消息与斜杠指令，独立快捷键触发）。 */
    private List<CustomCommandBind> customCommands = new ArrayList<>();

    /** 把从配置文件读入的越界/异常值收敛到安全范围。 */
    public void sanitize() {
        droppedItemColorHex = normalizeHexColor(droppedItemColorHex, DEFAULT_DROPPED_ITEM_COLOR);
        boatColorHex = normalizeHexColor(boatColorHex, DEFAULT_BOAT_COLOR);
        minecartColorHex = normalizeHexColor(minecartColorHex, DEFAULT_MINECART_COLOR);
        droppedItemFillAlpha = clampFloat(droppedItemFillAlpha, 0.05f, 0.90f, DEFAULT_DROPPED_ITEM_ALPHA);
        droppedItemBoxSize = clampFloat(droppedItemBoxSize, 0.20f, 0.80f, DEFAULT_DROPPED_ITEM_BOX_SIZE);
        droppedItemMaxDistance = Math.max(16, Math.min(512, droppedItemMaxDistance));
        droppedItemMaxCount = Math.max(64, Math.min(2048, droppedItemMaxCount));
        if (highlightRenderMode == null) {
            highlightRenderMode = HighlightRenderMode.FILLED_AND_OUTLINE;
        }
        if (customCommands == null) {
            customCommands = new ArrayList<>();
        } else {
            List<CustomCommandBind> cleaned = new ArrayList<>(customCommands.size());
            Set<String> seenIds = new HashSet<>();
            for (CustomCommandBind item : customCommands) {
                if (item == null) {
                    continue;
                }
                item.sanitize();
                if (!seenIds.add(item.getId())) {
                    item.setId(CustomCommandBind.generateId());
                    seenIds.add(item.getId());
                }
                cleaned.add(item);
            }
            customCommands = cleaned;
        }
    }

    /** 校验十六进制颜色字符串是否合法（支持带或不带前导 {@code #} 的 6 位 RGB）。 */
    public static boolean isValidHexColor(String raw) {
        if (raw == null) {
            return false;
        }
        String s = raw.trim();
        if (s.startsWith("#")) {
            s = s.substring(1);
        }
        if (s.length() != 6) {
            return false;
        }
        for (int i = 0; i < 6; i++) {
            char c = s.charAt(i);
            boolean hex = (c >= '0' && c <= '9')
                    || (c >= 'a' && c <= 'f')
                    || (c >= 'A' && c <= 'F');
            if (!hex) {
                return false;
            }
        }
        return true;
    }

    /** 规范化为大写 {@code #RRGGBB}；非法时回退默认值。 */
    public static String normalizeHexColor(String raw, String fallback) {
        if (!isValidHexColor(raw)) {
            return fallback;
        }
        String s = raw.trim();
        if (s.startsWith("#")) {
            s = s.substring(1);
        }
        return "#" + s.toUpperCase(Locale.ROOT);
    }

    /** 解析为不透明 RGB 整数（{@code 0x00RRGGBB}），非法时回退琥珀金。 */
    public int resolveDroppedItemRgb() {
        String normalized = normalizeHexColor(droppedItemColorHex, DEFAULT_DROPPED_ITEM_COLOR);
        return Integer.parseInt(normalized.substring(1), 16) & 0x00FFFFFF;
    }

    /** 解析船透视颜色 RGB，非法时回退天青蓝。 */
    public int resolveBoatRgb() {
        String normalized = normalizeHexColor(boatColorHex, DEFAULT_BOAT_COLOR);
        return Integer.parseInt(normalized.substring(1), 16) & 0x00FFFFFF;
    }

    /** 解析矿车透视颜色 RGB，非法时回退翠绿。 */
    public int resolveMinecartRgb() {
        String normalized = normalizeHexColor(minecartColorHex, DEFAULT_MINECART_COLOR);
        return Integer.parseInt(normalized.substring(1), 16) & 0x00FFFFFF;
    }

    private static float clampFloat(float value, float min, float max, float fallback) {
        if (!Float.isFinite(value)) {
            return fallback;
        }
        return Math.max(min, Math.min(max, value));
    }

    public boolean isDroppedItemHighlightEnabled() {
        return droppedItemHighlightEnabled;
    }

    public void setDroppedItemHighlightEnabled(boolean droppedItemHighlightEnabled) {
        this.droppedItemHighlightEnabled = droppedItemHighlightEnabled;
    }

    public String getDroppedItemColorHex() {
        return normalizeHexColor(droppedItemColorHex, DEFAULT_DROPPED_ITEM_COLOR);
    }

    public void setDroppedItemColorHex(String droppedItemColorHex) {
        this.droppedItemColorHex = normalizeHexColor(droppedItemColorHex, DEFAULT_DROPPED_ITEM_COLOR);
    }

    public boolean isHighlightDroppedItems() {
        return highlightDroppedItems;
    }

    public void setHighlightDroppedItems(boolean highlightDroppedItems) {
        this.highlightDroppedItems = highlightDroppedItems;
    }

    public boolean isHighlightBoats() {
        return highlightBoats;
    }

    public void setHighlightBoats(boolean highlightBoats) {
        this.highlightBoats = highlightBoats;
    }

    public boolean isHighlightMinecarts() {
        return highlightMinecarts;
    }

    public void setHighlightMinecarts(boolean highlightMinecarts) {
        this.highlightMinecarts = highlightMinecarts;
    }

    public String getBoatColorHex() {
        return normalizeHexColor(boatColorHex, DEFAULT_BOAT_COLOR);
    }

    public void setBoatColorHex(String boatColorHex) {
        this.boatColorHex = normalizeHexColor(boatColorHex, DEFAULT_BOAT_COLOR);
    }

    public String getMinecartColorHex() {
        return normalizeHexColor(minecartColorHex, DEFAULT_MINECART_COLOR);
    }

    public void setMinecartColorHex(String minecartColorHex) {
        this.minecartColorHex = normalizeHexColor(minecartColorHex, DEFAULT_MINECART_COLOR);
    }

    public float getDroppedItemFillAlpha() {
        return droppedItemFillAlpha;
    }

    public void setDroppedItemFillAlpha(float droppedItemFillAlpha) {
        this.droppedItemFillAlpha = clampFloat(droppedItemFillAlpha, 0.05f, 0.90f, DEFAULT_DROPPED_ITEM_ALPHA);
    }

    public float getDroppedItemBoxSize() {
        return droppedItemBoxSize;
    }

    public void setDroppedItemBoxSize(float droppedItemBoxSize) {
        this.droppedItemBoxSize = clampFloat(droppedItemBoxSize, 0.20f, 0.80f, DEFAULT_DROPPED_ITEM_BOX_SIZE);
    }

    public int getDroppedItemMaxDistance() {
        return droppedItemMaxDistance;
    }

    public void setDroppedItemMaxDistance(int droppedItemMaxDistance) {
        this.droppedItemMaxDistance = Math.max(16, Math.min(512, droppedItemMaxDistance));
    }

    public int getDroppedItemMaxCount() {
        return droppedItemMaxCount;
    }

    public void setDroppedItemMaxCount(int droppedItemMaxCount) {
        this.droppedItemMaxCount = Math.max(64, Math.min(2048, droppedItemMaxCount));
    }

    public HighlightRenderMode getHighlightRenderMode() {
        return highlightRenderMode == null ? HighlightRenderMode.FILLED_AND_OUTLINE : highlightRenderMode;
    }

    public void setHighlightRenderMode(HighlightRenderMode highlightRenderMode) {
        this.highlightRenderMode = highlightRenderMode == null
                ? HighlightRenderMode.FILLED_AND_OUTLINE : highlightRenderMode;
    }

    public boolean isNoEntityPush() {
        return noEntityPush;
    }

    public void setNoEntityPush(boolean noEntityPush) {
        this.noEntityPush = noEntityPush;
    }

    public boolean isNoFluidPush() {
        return noFluidPush;
    }

    public void setNoFluidPush(boolean noFluidPush) {
        this.noFluidPush = noFluidPush;
    }

    public List<CustomCommandBind> getCustomCommands() {
        if (customCommands == null) {
            customCommands = new ArrayList<>();
        }
        return customCommands;
    }

    public void setCustomCommands(List<CustomCommandBind> customCommands) {
        this.customCommands = customCommands == null ? new ArrayList<>() : new ArrayList<>(customCommands);
    }
}
