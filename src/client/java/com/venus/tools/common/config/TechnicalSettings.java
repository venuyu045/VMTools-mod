package com.venus.tools.common.config;

import com.venus.tools.containerdebug.ContainerDebugState;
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
    public static final float DEFAULT_AIR_PLACE_DISTANCE = 3.0f;
    public static final float MIN_AIR_PLACE_DISTANCE = 1.0f;
    public static final float MAX_AIR_PLACE_DISTANCE = 6.0f;
    public static final String DEFAULT_AIR_PLACE_COLOR = "#38BDF8";
    public static final int DEFAULT_BLOCK_SEARCH_RADIUS = 64;
    public static final int MIN_BLOCK_SEARCH_RADIUS = 16;
    public static final int MAX_BLOCK_SEARCH_RADIUS = 160;
    public static final int DEFAULT_BLOCK_SEARCH_MAX_RESULTS = 256;
    public static final int MIN_BLOCK_SEARCH_MAX_RESULTS = 32;
    public static final int MAX_BLOCK_SEARCH_MAX_RESULTS = 1024;
    public static final float DEFAULT_BLOCK_SEARCH_ALPHA = 0.28f;
    public static final int DEFAULT_CONTAINER_DEBUG_RADIUS = 32;
    public static final int MIN_CONTAINER_DEBUG_RADIUS = 8;
    public static final int MAX_CONTAINER_DEBUG_RADIUS = 128;
    public static final int DEFAULT_CONTAINER_DEBUG_MAX_RESULTS = 512;
    public static final int MIN_CONTAINER_DEBUG_MAX_RESULTS = 64;
    public static final int MAX_CONTAINER_DEBUG_MAX_RESULTS = 2048;
    public static final float DEFAULT_CONTAINER_DEBUG_ALPHA = 0.24f;
    public static final String DEFAULT_CONTAINER_DEBUG_INCOMPLETE_COLOR = "#F43F5E";
    public static final String DEFAULT_CONTAINER_DEBUG_COMPLETED_COLOR = "#4ADE80";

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

    /** 禁用灵魂沙减速（保留灵魂疾行附魔加速与气泡柱，不改动碰撞箱高度）。 */
    private boolean noSoulSandSlow = false;

    /** 是否启用浮空放置（凭空在空中放置方块）。 */
    private boolean airPlaceEnabled = false;

    /** 浮空放置候选框距离（1.0 ~ 6.0 格，默认 3.0 格）。 */
    private float airPlaceDistance = DEFAULT_AIR_PLACE_DISTANCE;

    /** 浮空放置候选框颜色（{@code #RRGGBB}，默认天青蓝）。 */
    private String airPlaceColorHex = DEFAULT_AIR_PLACE_COLOR;

    /** 方块搜索透视扫描半径（16 ~ 160 格，默认 64 格）。 */
    private int blockSearchRadius = DEFAULT_BLOCK_SEARCH_RADIUS;

    /** 方块搜索透视同时渲染最大数量上限（32 ~ 1024，默认 256）。 */
    private int blockSearchMaxResults = DEFAULT_BLOCK_SEARCH_MAX_RESULTS;

    /** 方块搜索透视填充不透明度（0.05 ~ 0.90，默认 0.28）。 */
    private float blockSearchFillAlpha = DEFAULT_BLOCK_SEARCH_ALPHA;

    /** 方块搜索透视渲染样式（默认填充+线框，可切换仅线框）。 */
    private HighlightRenderMode blockSearchRenderMode = HighlightRenderMode.FILLED_AND_OUTLINE;

    /** 仓库物品搜索后端地址覆盖；留空时自动从时装后端地址推导 {@code /api/warehouses}。 */
    private String warehouseApiBaseUrl = "";

    /** 是否启用开/关箱子自动向 VMTools 网站增量上报库存快照（仅主世界已登记仓库范围内生效）。 */
    private boolean warehouseAutoReportEnabled = true;

    /** 是否启用容器调试标记透视渲染。 */
    private boolean containerDebugEnabled = false;

    /** 容器调试标记半径模式扫描半径（8 ~ 128 格，默认 32 格）。 */
    private int containerDebugRadius = DEFAULT_CONTAINER_DEBUG_RADIUS;

    /** 容器调试标记同时渲染与统计的最大数量上限（64 ~ 2048，默认 512）。 */
    private int containerDebugMaxResults = DEFAULT_CONTAINER_DEBUG_MAX_RESULTS;

    /** 容器调试标记填充不透明度（0.05 ~ 0.90，默认 0.24）。 */
    private float containerDebugFillAlpha = DEFAULT_CONTAINER_DEBUG_ALPHA;

    /** 容器调试标记渲染样式（填充+线框 / 仅线框）。 */
    private HighlightRenderMode containerDebugRenderMode = HighlightRenderMode.FILLED_AND_OUTLINE;

    /** 容器调试标记显示过滤（全部 / 仅未完成 / 仅已完成）。 */
    private ContainerDebugState.DisplayFilter containerDebugFilter = ContainerDebugState.DisplayFilter.ALL;

    /** 关闭目标容器界面时是否自动标记为已完成（默认开启）。 */
    private boolean containerDebugAutoCompleteOnClose = true;

    /** 是否启用容器调试范围与进度的多端云同步（同服房间共享，单机自动回退本地）。 */
    private boolean containerDebugSyncEnabled = true;

    /** 未完成容器高亮颜色（{@code #RRGGBB}，默认玫红）。 */
    private String containerDebugIncompleteColorHex = DEFAULT_CONTAINER_DEBUG_INCOMPLETE_COLOR;

    /** 已完成容器高亮颜色（{@code #RRGGBB}，默认翠绿）。 */
    private String containerDebugCompletedColorHex = DEFAULT_CONTAINER_DEBUG_COMPLETED_COLOR;

    /** 当前启用调试标记的目标方块注册 ID 列表（默认勾选合成器）。 */
    private List<String> containerDebugTargetIds = new ArrayList<>(List.of(ContainerDebugState.DEFAULT_TARGET_ID));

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
        airPlaceDistance = clampFloat(airPlaceDistance, MIN_AIR_PLACE_DISTANCE, MAX_AIR_PLACE_DISTANCE,
                DEFAULT_AIR_PLACE_DISTANCE);
        airPlaceColorHex = normalizeHexColor(airPlaceColorHex, DEFAULT_AIR_PLACE_COLOR);
        blockSearchRadius = Math.max(MIN_BLOCK_SEARCH_RADIUS, Math.min(MAX_BLOCK_SEARCH_RADIUS, blockSearchRadius));
        blockSearchMaxResults = Math.max(MIN_BLOCK_SEARCH_MAX_RESULTS,
                Math.min(MAX_BLOCK_SEARCH_MAX_RESULTS, blockSearchMaxResults));
        blockSearchFillAlpha = clampFloat(blockSearchFillAlpha, 0.05f, 0.90f, DEFAULT_BLOCK_SEARCH_ALPHA);
        if (blockSearchRenderMode == null) {
            blockSearchRenderMode = HighlightRenderMode.FILLED_AND_OUTLINE;
        }
        warehouseApiBaseUrl = trimTrailingSlashes(warehouseApiBaseUrl);
        containerDebugRadius = Math.max(MIN_CONTAINER_DEBUG_RADIUS,
                Math.min(MAX_CONTAINER_DEBUG_RADIUS, containerDebugRadius));
        containerDebugMaxResults = Math.max(MIN_CONTAINER_DEBUG_MAX_RESULTS,
                Math.min(MAX_CONTAINER_DEBUG_MAX_RESULTS, containerDebugMaxResults));
        containerDebugFillAlpha = clampFloat(containerDebugFillAlpha, 0.05f, 0.90f, DEFAULT_CONTAINER_DEBUG_ALPHA);
        if (containerDebugRenderMode == null) {
            containerDebugRenderMode = HighlightRenderMode.FILLED_AND_OUTLINE;
        }
        if (containerDebugFilter == null) {
            containerDebugFilter = ContainerDebugState.DisplayFilter.ALL;
        }
        containerDebugIncompleteColorHex = normalizeHexColor(
                containerDebugIncompleteColorHex, DEFAULT_CONTAINER_DEBUG_INCOMPLETE_COLOR);
        containerDebugCompletedColorHex = normalizeHexColor(
                containerDebugCompletedColorHex, DEFAULT_CONTAINER_DEBUG_COMPLETED_COLOR);
        if (containerDebugTargetIds == null) {
            containerDebugTargetIds = new ArrayList<>(List.of(ContainerDebugState.DEFAULT_TARGET_ID));
        } else {
            containerDebugTargetIds = ContainerDebugState.sanitizeTargetIds(containerDebugTargetIds, false);
        }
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

    /** 解析浮空放置候选框颜色 RGB，非法时回退天青蓝。 */
    public int resolveAirPlaceRgb() {
        String normalized = normalizeHexColor(airPlaceColorHex, DEFAULT_AIR_PLACE_COLOR);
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

    public boolean isNoSoulSandSlow() {
        return noSoulSandSlow;
    }

    public void setNoSoulSandSlow(boolean noSoulSandSlow) {
        this.noSoulSandSlow = noSoulSandSlow;
    }

    public boolean isAirPlaceEnabled() {
        return airPlaceEnabled;
    }

    public void setAirPlaceEnabled(boolean airPlaceEnabled) {
        this.airPlaceEnabled = airPlaceEnabled;
    }

    public float getAirPlaceDistance() {
        return clampFloat(airPlaceDistance, MIN_AIR_PLACE_DISTANCE, MAX_AIR_PLACE_DISTANCE,
                DEFAULT_AIR_PLACE_DISTANCE);
    }

    public void setAirPlaceDistance(float airPlaceDistance) {
        this.airPlaceDistance = clampFloat(airPlaceDistance, MIN_AIR_PLACE_DISTANCE, MAX_AIR_PLACE_DISTANCE,
                DEFAULT_AIR_PLACE_DISTANCE);
    }

    public String getAirPlaceColorHex() {
        return normalizeHexColor(airPlaceColorHex, DEFAULT_AIR_PLACE_COLOR);
    }

    public void setAirPlaceColorHex(String airPlaceColorHex) {
        this.airPlaceColorHex = normalizeHexColor(airPlaceColorHex, DEFAULT_AIR_PLACE_COLOR);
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

    public int getBlockSearchRadius() {
        return Math.max(MIN_BLOCK_SEARCH_RADIUS, Math.min(MAX_BLOCK_SEARCH_RADIUS, blockSearchRadius));
    }

    public void setBlockSearchRadius(int blockSearchRadius) {
        this.blockSearchRadius = Math.max(MIN_BLOCK_SEARCH_RADIUS,
                Math.min(MAX_BLOCK_SEARCH_RADIUS, blockSearchRadius));
    }

    public int getBlockSearchMaxResults() {
        return Math.max(MIN_BLOCK_SEARCH_MAX_RESULTS,
                Math.min(MAX_BLOCK_SEARCH_MAX_RESULTS, blockSearchMaxResults));
    }

    public void setBlockSearchMaxResults(int blockSearchMaxResults) {
        this.blockSearchMaxResults = Math.max(MIN_BLOCK_SEARCH_MAX_RESULTS,
                Math.min(MAX_BLOCK_SEARCH_MAX_RESULTS, blockSearchMaxResults));
    }

    public float getBlockSearchFillAlpha() {
        return clampFloat(blockSearchFillAlpha, 0.05f, 0.90f, DEFAULT_BLOCK_SEARCH_ALPHA);
    }

    public void setBlockSearchFillAlpha(float blockSearchFillAlpha) {
        this.blockSearchFillAlpha = clampFloat(blockSearchFillAlpha, 0.05f, 0.90f, DEFAULT_BLOCK_SEARCH_ALPHA);
    }

    public HighlightRenderMode getBlockSearchRenderMode() {
        return blockSearchRenderMode == null ? HighlightRenderMode.FILLED_AND_OUTLINE : blockSearchRenderMode;
    }

    public void setBlockSearchRenderMode(HighlightRenderMode blockSearchRenderMode) {
        this.blockSearchRenderMode = blockSearchRenderMode == null
                ? HighlightRenderMode.FILLED_AND_OUTLINE : blockSearchRenderMode;
    }

    public String getWarehouseApiBaseUrl() {
        return trimTrailingSlashes(warehouseApiBaseUrl);
    }

    public void setWarehouseApiBaseUrl(String warehouseApiBaseUrl) {
        this.warehouseApiBaseUrl = trimTrailingSlashes(warehouseApiBaseUrl);
    }

    public boolean isWarehouseAutoReportEnabled() {
        return warehouseAutoReportEnabled;
    }

    public void setWarehouseAutoReportEnabled(boolean warehouseAutoReportEnabled) {
        this.warehouseAutoReportEnabled = warehouseAutoReportEnabled;
    }

    public boolean isContainerDebugEnabled() {
        return containerDebugEnabled;
    }

    public void setContainerDebugEnabled(boolean containerDebugEnabled) {
        this.containerDebugEnabled = containerDebugEnabled;
    }

    public int getContainerDebugRadius() {
        return Math.max(MIN_CONTAINER_DEBUG_RADIUS,
                Math.min(MAX_CONTAINER_DEBUG_RADIUS, containerDebugRadius));
    }

    public void setContainerDebugRadius(int containerDebugRadius) {
        this.containerDebugRadius = Math.max(MIN_CONTAINER_DEBUG_RADIUS,
                Math.min(MAX_CONTAINER_DEBUG_RADIUS, containerDebugRadius));
    }

    public int getContainerDebugMaxResults() {
        return Math.max(MIN_CONTAINER_DEBUG_MAX_RESULTS,
                Math.min(MAX_CONTAINER_DEBUG_MAX_RESULTS, containerDebugMaxResults));
    }

    public void setContainerDebugMaxResults(int containerDebugMaxResults) {
        this.containerDebugMaxResults = Math.max(MIN_CONTAINER_DEBUG_MAX_RESULTS,
                Math.min(MAX_CONTAINER_DEBUG_MAX_RESULTS, containerDebugMaxResults));
    }

    public float getContainerDebugFillAlpha() {
        return clampFloat(containerDebugFillAlpha, 0.05f, 0.90f, DEFAULT_CONTAINER_DEBUG_ALPHA);
    }

    public void setContainerDebugFillAlpha(float containerDebugFillAlpha) {
        this.containerDebugFillAlpha = clampFloat(containerDebugFillAlpha, 0.05f, 0.90f, DEFAULT_CONTAINER_DEBUG_ALPHA);
    }

    public HighlightRenderMode getContainerDebugRenderMode() {
        return containerDebugRenderMode == null ? HighlightRenderMode.FILLED_AND_OUTLINE : containerDebugRenderMode;
    }

    public void setContainerDebugRenderMode(HighlightRenderMode containerDebugRenderMode) {
        this.containerDebugRenderMode = containerDebugRenderMode == null
                ? HighlightRenderMode.FILLED_AND_OUTLINE : containerDebugRenderMode;
    }

    public ContainerDebugState.DisplayFilter getContainerDebugFilter() {
        return containerDebugFilter == null ? ContainerDebugState.DisplayFilter.ALL : containerDebugFilter;
    }

    public void setContainerDebugFilter(ContainerDebugState.DisplayFilter containerDebugFilter) {
        this.containerDebugFilter = containerDebugFilter == null
                ? ContainerDebugState.DisplayFilter.ALL : containerDebugFilter;
    }

    public boolean isContainerDebugAutoCompleteOnClose() {
        return containerDebugAutoCompleteOnClose;
    }

    public void setContainerDebugAutoCompleteOnClose(boolean containerDebugAutoCompleteOnClose) {
        this.containerDebugAutoCompleteOnClose = containerDebugAutoCompleteOnClose;
    }

    public boolean isContainerDebugSyncEnabled() {
        return containerDebugSyncEnabled;
    }

    public void setContainerDebugSyncEnabled(boolean containerDebugSyncEnabled) {
        this.containerDebugSyncEnabled = containerDebugSyncEnabled;
    }

    public String getContainerDebugIncompleteColorHex() {
        return normalizeHexColor(containerDebugIncompleteColorHex, DEFAULT_CONTAINER_DEBUG_INCOMPLETE_COLOR);
    }

    public void setContainerDebugIncompleteColorHex(String containerDebugIncompleteColorHex) {
        this.containerDebugIncompleteColorHex = normalizeHexColor(
                containerDebugIncompleteColorHex, DEFAULT_CONTAINER_DEBUG_INCOMPLETE_COLOR);
    }

    public int resolveContainerDebugIncompleteRgb() {
        String normalized = getContainerDebugIncompleteColorHex();
        return Integer.parseInt(normalized.substring(1), 16) & 0x00FFFFFF;
    }

    public String getContainerDebugCompletedColorHex() {
        return normalizeHexColor(containerDebugCompletedColorHex, DEFAULT_CONTAINER_DEBUG_COMPLETED_COLOR);
    }

    public void setContainerDebugCompletedColorHex(String containerDebugCompletedColorHex) {
        this.containerDebugCompletedColorHex = normalizeHexColor(
                containerDebugCompletedColorHex, DEFAULT_CONTAINER_DEBUG_COMPLETED_COLOR);
    }

    public int resolveContainerDebugCompletedRgb() {
        String normalized = getContainerDebugCompletedColorHex();
        return Integer.parseInt(normalized.substring(1), 16) & 0x00FFFFFF;
    }

    public List<String> getContainerDebugTargetIds() {
        if (containerDebugTargetIds == null) {
            containerDebugTargetIds = new ArrayList<>(List.of(ContainerDebugState.DEFAULT_TARGET_ID));
        }
        return containerDebugTargetIds;
    }

    public void setContainerDebugTargetIds(List<String> containerDebugTargetIds) {
        this.containerDebugTargetIds = ContainerDebugState.sanitizeTargetIds(containerDebugTargetIds, false);
    }

    /** 解析实际使用的仓库搜索 API base（例如 {@code https://www.venusyu045.cn/api/warehouses}）。 */
    public String resolveWarehouseApiBaseUrl(String fashionApiBaseUrl) {
        String override = trimTrailingSlashes(warehouseApiBaseUrl);
        if (!override.isEmpty()) {
            return override;
        }
        return deriveWarehouseApiBaseUrl(fashionApiBaseUrl);
    }

    /** 从时装后端地址推导仓库 API 地址（纯函数，便于单测）。 */
    public static String deriveWarehouseApiBaseUrl(String fashionApiBaseUrl) {
        String base = trimTrailingSlashes(fashionApiBaseUrl);
        if (base.isEmpty()) {
            return "";
        }
        if (base.endsWith("/fashion")) {
            return base.substring(0, base.length() - "/fashion".length()) + "/warehouses";
        }
        if (base.endsWith("/api/warehouses") || base.endsWith("/warehouses")) {
            return base;
        }
        if (base.endsWith("/api")) {
            return base + "/warehouses";
        }
        return base + "/api/warehouses";
    }

    private static String trimTrailingSlashes(String raw) {
        String s = raw == null ? "" : raw.trim();
        while (s.endsWith("/")) {
            s = s.substring(0, s.length() - 1);
        }
        return s;
    }
}
