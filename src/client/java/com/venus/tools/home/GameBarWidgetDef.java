package com.venus.tools.home;

import java.util.List;

/**
 * Xbox Game Bar 主页小组件定义表。
 *
 * <p>纯 Java 数据结构，不依赖 Minecraft 渲染或 Loader，便于单测验证布局与默认配置。
 */
public record GameBarWidgetDef(
        String id,
        String shortLabel,
        String title,
        String category,
        String description,
        int accentRgb,
        int defaultW,
        int defaultH,
        int minW,
        int minH,
        boolean defaultVisible,
        boolean defaultFavorite,
        boolean hasFullScreen
) {

    /** 单个路径点分组固定到主页时的窗口 ID 前缀。 */
    public static final String GROUP_PREFIX = "wp_group:";

    public static final String ID_QUICK_ACTIONS = "quick_actions";
    public static final String ID_WAYPOINTS = "waypoints";
    public static final String ID_FAV_WAYPOINTS = "fav_waypoints";
    public static final String ID_TECHNICAL = "technical";
    public static final String ID_ESCAPE = "escape";
    public static final String ID_CONTAINER_DEBUG = "container_debug";
    public static final String ID_BLOCK_SEARCH = "block_search";
    public static final String ID_WAREHOUSE = "warehouse";
    public static final String ID_MARKZONE = "markzone";
    public static final String ID_WARDROBE = "wardrobe";
    public static final String ID_PING = "ping";
    public static final String ID_EMOTE = "emote";
    public static final String ID_KEYMAP = "keymap";

    /** 全部内置小组件（顺序亦作为顶部栏与组件库的默认展示顺序）。 */
    public static final List<GameBarWidgetDef> ALL = List.of(
            new GameBarWidgetDef(
                    ID_WAYPOINTS, "路径", "路径点总览", "常用",
                    "收藏的分组会以独立小窗并行显示；此窗用于总览或跳转管理页。",
                    0x38BDF8, 208, 224, 146, 108, true, true, true),
            new GameBarWidgetDef(
                    ID_FAV_WAYPOINTS, "星标", "收藏路径点", "常用",
                    "集中展示你加星收藏的常用路径点，一键直达传送。",
                    0xFBBF24, 186, 134, 132, 82, false, true, true),
            new GameBarWidgetDef(
                    ID_QUICK_ACTIONS, "指令", "快捷指令", "常用",
                    "一键执行末影箱、Back 与已启用的自定义快捷命令。",
                    0xF59E0B, 176, 106, 126, 74, true, true, false),
            new GameBarWidgetDef(
                    ID_TECHNICAL, "生电", "生电辅助", "生电",
                    "实时开关掉落物/船/矿车透视、浮空放置、防推动与灵魂沙。",
                    0x10B981, 176, 146, 134, 86, true, true, true),
            new GameBarWidgetDef(
                    ID_CONTAINER_DEBUG, "容器", "容器调试", "生电",
                    "查看大型机器调试进度、一键开关透视与快捷设 Pos1/Pos2。",
                    0xF43F5E, 200, 112, 136, 86, true, true, true),
            new GameBarWidgetDef(
                    ID_ESCAPE, "逃逸", "自动逃逸", "生存",
                    "实时开关虚空逃逸与低血量监控并查看触发阈值。",
                    0xEF4444, 176, 98, 130, 74, true, true, true),
            new GameBarWidgetDef(
                    ID_BLOCK_SEARCH, "找块", "方块透视", "透视",
                    "查看方块模糊搜索高亮状态、清除高亮或进入搜索工作台。",
                    0xA78BFA, 172, 92, 128, 72, false, false, true),
            new GameBarWidgetDef(
                    ID_WAREHOUSE, "查仓", "仓库查物", "透视",
                    "查看仓库箱子高亮数量、清除高亮或打开查仓搜索。",
                    0xFBBF24, 172, 92, 128, 72, false, false, true),
            new GameBarWidgetDef(
                    ID_MARKZONE, "标记", "标记区", "协作",
                    "查看单机与合作房间标记区数量，快速跳转管理页面。",
                    0x22D3EE, 172, 94, 128, 72, false, false, true),
            new GameBarWidgetDef(
                    ID_WARDROBE, "衣柜", "时装衣柜", "外观",
                    "查看已穿戴时装数量、包状态与同步进度，直达 3D 衣柜。",
                    0xEC4899, 172, 92, 128, 72, false, false, true),
            new GameBarWidgetDef(
                    ID_PING, "标点", "快捷标点", "协作",
                    "实时开关团队快捷标点并查看当前快捷键。",
                    0xFB923C, 164, 86, 124, 68, false, false, false),
            new GameBarWidgetDef(
                    ID_EMOTE, "表情", "表情托盘", "外观",
                    "开关头顶表情展示，一键呼出径向表情托盘。",
                    0x34D399, 164, 84, 124, 68, false, false, true),
            new GameBarWidgetDef(
                    ID_KEYMAP, "键位", "键位速查", "工具",
                    "汇总当前 VMTools 已绑定的所有快捷键，随时对照。",
                    0x94A3B8, 196, 152, 136, 86, false, false, true)
    );

    public static GameBarWidgetDef byId(String id) {
        if (id == null) {
            return null;
        }
        for (GameBarWidgetDef def : ALL) {
            if (def.id.equals(id)) {
                return def;
            }
        }
        return null;
    }

    public static boolean isGroupWidget(String id) {
        return id != null && id.startsWith(GROUP_PREFIX) && id.length() > GROUP_PREFIX.length();
    }

    public static String groupWidgetId(String groupId) {
        return GROUP_PREFIX + groupId;
    }

    public static String extractGroupId(String widgetId) {
        return isGroupWidget(widgetId) ? widgetId.substring(GROUP_PREFIX.length()) : "";
    }

    /** 标题栏最小尺寸回退值（用于动态路径点分组小窗）。 */
    public static int minWidthFor(String id) {
        GameBarWidgetDef def = byId(id);
        return def != null ? def.minW : 110;
    }

    public static int minHeightFor(String id) {
        GameBarWidgetDef def = byId(id);
        return def != null ? def.minH : 68;
    }

    public static int defaultWidthFor(String id) {
        GameBarWidgetDef def = byId(id);
        return def != null ? def.defaultW : 146;
    }

    public static int defaultHeightFor(String id) {
        GameBarWidgetDef def = byId(id);
        return def != null ? def.defaultH : 132;
    }
}
