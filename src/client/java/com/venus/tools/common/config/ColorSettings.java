package com.venus.tools.common.config;

import com.google.gson.annotations.SerializedName;
import com.venus.tools.fashion.ping.core.PingKind;
import com.venus.tools.waypoint.WaypointColor;

import java.util.List;

/**
 * R11：v5.13.1 全量渲染 / 标注模块的颜色配置（{@code config.json} 的 {@code colors} 区块）。
 *
 * <p><b>持久化格式</b>：所有字段都是 {@code String}（{@code #RRGGBB} 或 {@code #AARRGGBB}）。
 * 字段缺省 {@code null} = 使用内置默认色（默认值 = 改造前硬编码的 ARGB 值，逐项对照
 * v5.13.1 源码）。组结构：{@code colors.ping.*} / {@code colors.worldHighlight.*} /
 * {@code colors.redstone.*} / {@code colors.waypoint.*}。
 *
 * <p><b>热路径</b>：渲染每帧只读本类的 {@code static volatile int} 缓存
 * （{@code pingKindColor()} 等），绝不 parse 字符串。
 * {@link ToolsConfig#sanitize()} 在配置 load / 热重载后调用 {@link #refreshCache()} 刷新缓存；
 * 修改配置对象后调用 {@link #refreshCache()} 即可即时生效。
 *
 * <p><b>PingKind 子类颜色语义</b>：
 * 先看 {@code colors.ping.kind.<id>} 单独改色 → 再看 {@code colors.ping.default} 总色回退
 * → 最后用 {@link PingKind#color()} 原始硬编码默认色。
 *
 * <p><b>v5.13.1 适配说明（重要）</b>：
 * <ul>
 *   <li>v5.13.1 的 {@code PingRenderer} 已改成贴图定位针 / 实体徽章（不再有旧菱形与
 *       {@code marker.outline}），本类的默认值取 v5.13.1 源码里的真实硬编码色；</li>
 *   <li>v5.13.1 <b>没有 {@code PingWheelScreen}</b>（{@code PingAction} 是「按下即发」的
 *       纯标点触发器，{@code PingSettings.UI.WHEEL_*} 只是无调用方的旧常量）——
 *       因此不保留 {@code colors.ping.wheel.*} 的死键（不编造不存在的模块）；</li>
 *   <li>v5.13.1 新增 {@code WorldHighlightRenderer} 的方块标点透视色：用
 *       {@code colors.worldHighlight.line / fill} 覆盖；留空 = 跟随标点类型色（原行为）；</li>
 *   <li>v5.13.1 新增 {@code TechnicalSettings} 的掉落物 / 船 / 矿车透视色（*ColorHex）
 *       原样列入 {@link #SYNC_KEYS}（3 个 {@code technical.*} 路径），由 TechnicalSettings 持久化。</li>
 * </ul>
 */
public final class ColorSettings {

    // ==================== 默认值（= v5.13.1 改造前硬编码值） ====================

    /** PingRenderer 文字标签正文色（原 0xFFF4F6FA）。 */
    public static final int DEFAULT_PING_MARKER_TEXT = 0xFFF4F6FA;
    /** PingRenderer 文字胶囊底衬色（原 0x8C0D1017）。 */
    public static final int DEFAULT_PING_MARKER_BACKDROP = 0x8C0D1017;
    /** PingRenderer 标点者名字色（原 0xFFB8C0CC）。 */
    public static final int DEFAULT_PING_MARKER_NAME = 0xFFB8C0CC;
    /** PingRenderer 实体徽章磨砂底衬色（原 0xDC131720）。 */
    public static final int DEFAULT_PING_MARKER_BADGE_BG = 0xDC131720;
    /** PingRenderer 定位针中心亮芯色（原 0xFFFFFFFF）。 */
    public static final int DEFAULT_PING_MARKER_CORE = 0xFFFFFFFF;
    /** PingRenderer 预览提示次要文字色（原 0xFF9BA5B4）。 */
    public static final int DEFAULT_PING_MARKER_MUTED = 0xFF9BA5B4;
    /** PingRenderer 长按预览浮窗底衬色（原 0xB80D1017）。 */
    public static final int DEFAULT_PING_MARKER_PREVIEW_BACKDROP = 0xB80D1017;
    /** PingRenderer 长按预览提示文字色（原 0xFF8C96A6）。 */
    public static final int DEFAULT_PING_MARKER_PREVIEW_HINT = 0xFF8C96A6;

    /** EdgeIndicator 距离文字色（原 0xFFF4F6FA）。 */
    public static final int DEFAULT_PING_EDGE_TEXT = 0xFFF4F6FA;
    /** EdgeIndicator 距离文字底衬色（原 0x800D1017）。 */
    public static final int DEFAULT_PING_EDGE_BACKDROP = 0x800D1017;

    /** StatusOverlay 文字底衬色（原 0x66000000）。 */
    public static final int DEFAULT_PING_STATUS_BACKDROP = 0x66000000;
    /** StatusOverlay 认证中：琥珀色（原 0xFFFFD24D）。 */
    public static final int DEFAULT_PING_STATUS_PENDING = 0xFFFFD24D;
    /** StatusOverlay 降级/本地模式：警示红（原 0xFFFF8A65）。 */
    public static final int DEFAULT_PING_STATUS_WARNING = 0xFFFF8A65;
    /** StatusOverlay 未连接：灰（原 0xFFBBBBBB）。 */
    public static final int DEFAULT_PING_STATUS_MUTED = 0xFFBBBBBB;

    /** RedstoneBlockAnalyzer 激活态红石高亮色（原 0xFFFF4A3D）。 */
    public static final int DEFAULT_REDSTONE_ACTIVE = 0xFFFF4A3D;
    /** RedstoneBlockAnalyzer 未激活态红石高亮色（原 0xFFD97724）。 */
    public static final int DEFAULT_REDSTONE_INACTIVE = 0xFFD97724;

    /**
     * R11 颜色配置键全集 —— 与阶段4「设置同步白名单」逐项对应（键名 = config.json 的 JSON path）。
     *
     * <p>36 条 = colors.* 33 条（标点类型/标点标签/边缘箭头/状态角标/方块透视/红石/路径点）
     * + technical.* 3 条（v5.13.1 生电辅助的掉落物 / 船 / 矿车透视色）。
     */
    public static final List<String> SYNC_KEYS = List.of(
            // ---- 标点类型色（5 类 + 总色回退） ----
            "colors.ping.default",
            "colors.ping.kind.default", "colors.ping.kind.danger", "colors.ping.kind.item",
            "colors.ping.kind.go", "colors.ping.kind.help",
            // ---- PingRenderer 文字 / 底衬 / 徽章（v5.13.1 实际硬编码） ----
            "colors.ping.marker.text", "colors.ping.marker.backdrop",
            "colors.ping.marker.name", "colors.ping.marker.badgeBg",
            "colors.ping.marker.core", "colors.ping.marker.muted",
            "colors.ping.marker.previewBackdrop", "colors.ping.marker.previewHint",
            // ---- EdgeIndicator ----
            "colors.ping.edge.text", "colors.ping.edge.backdrop",
            // ---- StatusOverlay ----
            "colors.ping.status.backdrop", "colors.ping.status.pending",
            "colors.ping.status.warning", "colors.ping.status.muted",
            // ---- v5.13.1 新增：WorldHighlightRenderer 方块标点透视色（null=跟随类型色） ----
            "colors.worldHighlight.line", "colors.worldHighlight.fill",
            // ---- RedstoneBlockAnalyzer 红石高亮色 ----
            "colors.redstone.active", "colors.redstone.inactive",
            // ---- 路径点颜色（WaypointColor 枚举 9 色） ----
            "colors.waypoint.red", "colors.waypoint.orange", "colors.waypoint.yellow",
            "colors.waypoint.green", "colors.waypoint.cyan", "colors.waypoint.blue",
            "colors.waypoint.purple", "colors.waypoint.white", "colors.waypoint.gray",
            // ---- v5.13.1 新增：TechnicalSettings 掉落物 / 船 / 矿车透视色（colorHex 字段） ----
            "technical.droppedItemColorHex", "technical.boatColorHex", "technical.minecartColorHex"
    );

    // ==================== 持久化字段（Gson） ====================

    private PingColors ping = new PingColors();
    private WorldHighlightColors worldHighlight = new WorldHighlightColors();
    private RedstoneColors redstone = new RedstoneColors();
    private WaypointColors waypoint = new WaypointColors();

    public PingColors getPing() {
        if (ping == null) {
            ping = new PingColors();
        }
        return ping;
    }

    public WorldHighlightColors getWorldHighlight() {
        if (worldHighlight == null) {
            worldHighlight = new WorldHighlightColors();
        }
        return worldHighlight;
    }

    public RedstoneColors getRedstone() {
        if (redstone == null) {
            redstone = new RedstoneColors();
        }
        return redstone;
    }

    public WaypointColors getWaypoint() {
        if (waypoint == null) {
            waypoint = new WaypointColors();
        }
        return waypoint;
    }

    // ==================== 嵌套配置结构 ====================

    public static final class PingColors {
        /** 总色回退：任一 subtype 未单独设置时统一用它（null=用各 PingKind 原始默认色）。 */
        @SerializedName("default")
        public String defaultColor;
        public KindColors kind = new KindColors();
        public MarkerColors marker = new MarkerColors();
        public EdgeColors edge = new EdgeColors();
        public StatusColors status = new StatusColors();
    }

    public static final class KindColors {
        /** PingKind.DEFAULT（注意）的独立改色。 */
        @SerializedName("default")
        public String defaultColor;
        public String danger;
        public String item;
        public String go;
        public String help;
    }

    public static final class MarkerColors {
        /** 距离 / 类型名文字色（原 0xFFF4F6FA）。 */
        public String text;
        /** 文字胶囊底衬色（原 0x8C0D1017）。 */
        public String backdrop;
        /** 标点者名字文字色（原 0xFFB8C0CC）。 */
        public String name;
        /** 实体徽章磨砂底衬色（原 0xDC131720）。 */
        public String badgeBg;
        /** 定位针中心亮芯色（原 0xFFFFFFFF）。 */
        public String core;
        /** 预览提示次要文字色（原 0xFF9BA5B4）。 */
        public String muted;
        /** 长按预览浮窗底衬色（原 0xB80D1017）。 */
        public String previewBackdrop;
        /** 长按预览提示文字色（原 0xFF8C96A6）。 */
        public String previewHint;
    }

    public static final class EdgeColors {
        /** 距离文字色（原 0xFFF4F6FA）。 */
        public String text;
        /** 距离文字底衬色（原 0x800D1017）。 */
        public String backdrop;
    }

    public static final class StatusColors {
        public String backdrop;
        public String pending;
        public String warning;
        public String muted;
    }

    /**
     * v5.13.1 新增：WorldHighlightRenderer 方块标点透视色覆盖。
     *
     * <p>null / 非法 = 跟随原逻辑：方块标点用 {@code colors.ping.kind.*} 类型色，
     * 红石方块用 {@code colors.redstone.*} 高亮色（没改色时与 v5.13.1 原行为完全一致）。
     */
    public static final class WorldHighlightColors {
        /** 透视轮廓线颜色覆盖（null = 跟随标点类型色 / 红石高亮色）。 */
        public String line;
        /** 透视填充颜色覆盖（null = 跟随标点类型色 / 红石高亮色）。 */
        public String fill;
    }

    /** 红石元件高亮色（原 RedstoneBlockAnalyzer.COLOR_ACTIVE / COLOR_INACTIVE）。 */
    public static final class RedstoneColors {
        public String active;
        public String inactive;
    }

    public static final class WaypointColors {
        public String red;
        public String orange;
        public String yellow;
        public String green;
        public String cyan;
        public String blue;
        public String purple;
        public String white;
        public String gray;
    }

    // ==================== static volatile 缓存（渲染热路径只读这些） ====================

    private static volatile int sPingMarkerText = DEFAULT_PING_MARKER_TEXT;
    private static volatile int sPingMarkerBackdrop = DEFAULT_PING_MARKER_BACKDROP;
    private static volatile int sPingMarkerName = DEFAULT_PING_MARKER_NAME;
    private static volatile int sPingMarkerBadgeBg = DEFAULT_PING_MARKER_BADGE_BG;
    private static volatile int sPingMarkerCore = DEFAULT_PING_MARKER_CORE;
    private static volatile int sPingMarkerMuted = DEFAULT_PING_MARKER_MUTED;
    private static volatile int sPingMarkerPreviewBackdrop = DEFAULT_PING_MARKER_PREVIEW_BACKDROP;
    private static volatile int sPingMarkerPreviewHint = DEFAULT_PING_MARKER_PREVIEW_HINT;
    private static volatile int sPingEdgeText = DEFAULT_PING_EDGE_TEXT;
    private static volatile int sPingEdgeBackdrop = DEFAULT_PING_EDGE_BACKDROP;
    private static volatile int sPingStatusBackdrop = DEFAULT_PING_STATUS_BACKDROP;
    private static volatile int sPingStatusPending = DEFAULT_PING_STATUS_PENDING;
    private static volatile int sPingStatusWarning = DEFAULT_PING_STATUS_WARNING;
    private static volatile int sPingStatusMuted = DEFAULT_PING_STATUS_MUTED;
    private static volatile int sRedstoneActive = DEFAULT_REDSTONE_ACTIVE;
    private static volatile int sRedstoneInactive = DEFAULT_REDSTONE_INACTIVE;
    private static volatile boolean sWorldHighlightLineSet;
    private static volatile int sWorldHighlightLine;
    private static volatile boolean sWorldHighlightFillSet;
    private static volatile int sWorldHighlightFill;
    private static volatile int[] sPingKindColors = defaultPingKindColors();
    private static volatile int[] sWaypointColors = defaultWaypointColors();

    private static int[] defaultPingKindColors() {
        PingKind[] kinds = PingKind.values();
        int[] result = new int[kinds.length];
        for (PingKind kind : kinds) {
            result[kind.ordinal()] = kind.color();
        }
        return result;
    }

    private static int[] defaultWaypointColors() {
        WaypointColor[] colors = WaypointColor.values();
        int[] result = new int[colors.length];
        for (WaypointColor color : colors) {
            // 注意：这里只能读 getColorValue()（原始 RGB），不能调 getARGB()——
            // v5.13.1 的 WaypointColor.getARGB() 已经委托回 ColorSettings.waypointColor()。
            result[color.ordinal()] = 0xFF000000 | color.getColorValue();
        }
        return result;
    }

    // ==================== 缓存刷新 ====================

    /**
     * 把当前配置的字符串解析为 static volatile int 缓存。
     * 配置 load / 热重载 / 改完配置后调用；渲染每帧只调 getter，不 parse。
     */
    public void refreshCache() {
        PingColors p = getPing();
        ensureNested(p);

        int fallback = ColorValue.parse(p.defaultColor);
        PingKind[] kinds = PingKind.values();
        int[] kindColors = new int[kinds.length];
        for (PingKind kind : kinds) {
            String override = switch (kind) {
                case DEFAULT -> p.kind.defaultColor;
                case DANGER -> p.kind.danger;
                case ITEM -> p.kind.item;
                case GO -> p.kind.go;
                case HELP -> p.kind.help;
            };
            int c = ColorValue.parse(override);
            if (c == ColorValue.INVALID) {
                c = fallback;
            }
            if (c == ColorValue.INVALID) {
                c = kind.color();
            }
            kindColors[kind.ordinal()] = c;
        }
        sPingKindColors = kindColors;

        sPingMarkerText = resolve(p.marker.text, DEFAULT_PING_MARKER_TEXT);
        sPingMarkerBackdrop = resolve(p.marker.backdrop, DEFAULT_PING_MARKER_BACKDROP);
        sPingMarkerName = resolve(p.marker.name, DEFAULT_PING_MARKER_NAME);
        sPingMarkerBadgeBg = resolve(p.marker.badgeBg, DEFAULT_PING_MARKER_BADGE_BG);
        sPingMarkerCore = resolve(p.marker.core, DEFAULT_PING_MARKER_CORE);
        sPingMarkerMuted = resolve(p.marker.muted, DEFAULT_PING_MARKER_MUTED);
        sPingMarkerPreviewBackdrop = resolve(p.marker.previewBackdrop, DEFAULT_PING_MARKER_PREVIEW_BACKDROP);
        sPingMarkerPreviewHint = resolve(p.marker.previewHint, DEFAULT_PING_MARKER_PREVIEW_HINT);

        sPingEdgeText = resolve(p.edge.text, DEFAULT_PING_EDGE_TEXT);
        sPingEdgeBackdrop = resolve(p.edge.backdrop, DEFAULT_PING_EDGE_BACKDROP);

        sPingStatusBackdrop = resolve(p.status.backdrop, DEFAULT_PING_STATUS_BACKDROP);
        sPingStatusPending = resolve(p.status.pending, DEFAULT_PING_STATUS_PENDING);
        sPingStatusWarning = resolve(p.status.warning, DEFAULT_PING_STATUS_WARNING);
        sPingStatusMuted = resolve(p.status.muted, DEFAULT_PING_STATUS_MUTED);

        WorldHighlightColors wh = getWorldHighlight();
        int whLine = ColorValue.parse(wh.line);
        sWorldHighlightLineSet = whLine != ColorValue.INVALID;
        sWorldHighlightLine = whLine;
        int whFill = ColorValue.parse(wh.fill);
        sWorldHighlightFillSet = whFill != ColorValue.INVALID;
        sWorldHighlightFill = whFill;

        RedstoneColors r = getRedstone();
        sRedstoneActive = resolve(r.active, DEFAULT_REDSTONE_ACTIVE);
        sRedstoneInactive = resolve(r.inactive, DEFAULT_REDSTONE_INACTIVE);

        WaypointColors w = getWaypoint();
        WaypointColor[] wcs = WaypointColor.values();
        int[] waypointColors = new int[wcs.length];
        for (WaypointColor wc : wcs) {
            String override = switch (wc) {
                case RED -> w.red;
                case ORANGE -> w.orange;
                case YELLOW -> w.yellow;
                case GREEN -> w.green;
                case CYAN -> w.cyan;
                case BLUE -> w.blue;
                case PURPLE -> w.purple;
                case WHITE -> w.white;
                case GRAY -> w.gray;
            };
            int c = ColorValue.parse(override);
            waypointColors[wc.ordinal()] = c == ColorValue.INVALID ? (0xFF000000 | wc.getColorValue()) : c;
        }
        sWaypointColors = waypointColors;
    }

    private static void ensureNested(PingColors p) {
        if (p.kind == null) p.kind = new KindColors();
        if (p.marker == null) p.marker = new MarkerColors();
        if (p.edge == null) p.edge = new EdgeColors();
        if (p.status == null) p.status = new StatusColors();
    }

    private static int resolve(String value, int defaultValue) {
        int parsed = ColorValue.parse(value);
        return parsed == ColorValue.INVALID ? defaultValue : parsed;
    }

    // ==================== 恢复默认色 ====================

    /** 清空所有颜色 override（恢复默认色）。调用后立即刷新缓存。 */
    public void resetAllOverrides() {
        this.ping = new PingColors();
        this.worldHighlight = new WorldHighlightColors();
        this.redstone = new RedstoneColors();
        this.waypoint = new WaypointColors();
        refreshCache();
    }

    // ==================== 热路径 getter（只读 volatile，不 parse） ====================

    public static int pingKindColor(PingKind kind) {
        int[] colors = sPingKindColors;
        return colors[kind.ordinal()];
    }

    public static int waypointColor(WaypointColor color) {
        int[] colors = sWaypointColors;
        return colors[color.ordinal()];
    }

    public static int pingMarkerText() { return sPingMarkerText; }
    public static int pingMarkerBackdrop() { return sPingMarkerBackdrop; }
    public static int pingMarkerName() { return sPingMarkerName; }
    public static int pingMarkerBadgeBg() { return sPingMarkerBadgeBg; }
    public static int pingMarkerCore() { return sPingMarkerCore; }
    public static int pingMarkerMuted() { return sPingMarkerMuted; }
    public static int pingMarkerPreviewBackdrop() { return sPingMarkerPreviewBackdrop; }
    public static int pingMarkerPreviewHint() { return sPingMarkerPreviewHint; }
    public static int pingEdgeText() { return sPingEdgeText; }
    public static int pingEdgeBackdrop() { return sPingEdgeBackdrop; }
    public static int pingStatusBackdrop() { return sPingStatusBackdrop; }
    public static int pingStatusPending() { return sPingStatusPending; }
    public static int pingStatusWarning() { return sPingStatusWarning; }
    public static int pingStatusMuted() { return sPingStatusMuted; }
    public static int redstoneActive() { return sRedstoneActive; }
    public static int redstoneInactive() { return sRedstoneInactive; }

    /** 红石高亮色（按激活态取）。 */
    public static int redstoneColor(boolean active) {
        return active ? sRedstoneActive : sRedstoneInactive;
    }

    /**
     * 方块标点透视轮廓线颜色：有 {@code colors.worldHighlight.line} 覆盖就用覆盖色，
     * 否则跟随调用方给的类型色（= v5.13.1 原行为）。
     */
    public static int worldHighlightLine(int baseColor) {
        return sWorldHighlightLineSet ? sWorldHighlightLine : baseColor;
    }

    /** 方块标点透视填充颜色：有 {@code colors.worldHighlight.fill} 覆盖就用覆盖色，否则跟随类型色。 */
    public static int worldHighlightFill(int baseColor) {
        return sWorldHighlightFillSet ? sWorldHighlightFill : baseColor;
    }
}
