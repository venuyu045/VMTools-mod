package com.venus.tools.common.config;

/**
 * 全模组共用的界面色板与尺寸常量。
 *
 * <p><b>全部取自 Minecraft 原版容器界面的色板</b>，不是"看着像"：
 * 从客户端 jar 的 {@code assets/minecraft/textures/gui/container/inventory.png}
 * 逐像素量出来的。
 * <ul>
 *   <li>面板底 {@code #C6C6C6}（198）—— 原版物品栏/箱子界面的主色；</li>
 *   <li>槽位内底 {@code #8B8B8B}（139）、槽位边框 {@code #373737}（55）—— 原版物品格；</li>
 *   <li>面板外框 {@code #000000}、内侧高光 {@code #FFFFFF}、右下阴影 {@code #555555}（85）。</li>
 * </ul>
 *
 * <p>文字色遵循原版规则：<b>浅底用深灰</b>（{@code #404040}），不要用白字 ——
 * 白字在 {@code #C6C6C6} 上对比度只有 1.6:1，游戏里几乎看不清。
 *
 * <p>强调色沿用原版的"凸起/凹陷"语言而不是彩色描边：选中用凹陷 + 深色文字，
 * 悬停用略亮的底色。只有"已穿"（绿）和"已下架"（红）保留颜色，因为那是状态而不是装饰。
 *
 * <p><b>合并说明</b>：合并前 VMTools 与 VMFashion 各有一份同名的 {@code ToolsConfig.UI}，
 * 数值高度重合但结构不同（VMFashion 版多了 {@code OVERLAY_COLOR} / {@code BADGE_BG_COLOR}）。
 * 这里取并集，保留两边的全部常量名，让两套界面代码都能零改动编译。
 */
public final class UiStyle {

    private UiStyle() {
    }

    // ==================== 面板尺寸 ====================

    /** 面板默认宽度。 */
    public static final int PANEL_WIDTH = 220;
    /** 面板默认高度。 */
    public static final int PANEL_HEIGHT = 180;
    /** 按钮默认高度。 */
    public static final int BUTTON_HEIGHT = 20;
    /** 通用内边距。 */
    public static final int PADDING = 8;

    // ==================== 原版色板 ====================

    /** 面板主底色：原版物品栏的 {@code #C6C6C6}。 */
    public static final int PANEL_COLOR = 0xFFC6C6C6;
    /** 面板外框（1px 纯黑）。 */
    public static final int PANEL_BORDER = 0xFF000000;
    /** 面板内侧高光（左/上 2px 白）。 */
    public static final int PANEL_HIGHLIGHT = 0xFFFFFFFF;
    /** 面板右下阴影（2px {@code #555555}）。 */
    public static final int PANEL_SHADOW = 0xFF555555;
    /** 槽位内底：原版物品格的 {@code #8B8B8B}。 */
    public static final int SLOT_COLOR = 0xFF8B8B8B;
    /** 槽位边框：原版物品格的 {@code #373737}。 */
    public static final int SLOT_BORDER = 0xFF373737;

    /** 全屏遮罩：原版打开容器界面时的半透明黑（不遮死，能看见背后的世界）。 */
    public static final int OVERLAY_COLOR = 0xB0101010;
    /** 浅底上的正文色（原版 {@code #404040}）。 */
    public static final int TEXT_COLOR = 0xFF404040;
    /**
     * 浅底上的次要文字。
     *
     * <p>原版提示色是 {@code #6B6B6B}，但那个值只在 {@code #C6C6C6} 面板上够用；
     * 槽位底是更深的 {@code #8B8B8B}，压 {@code #6B6B6B} 对比度只剩 1.35:1（几乎看不见）。
     * 所以统一压到 {@code #5A5A5A}：在面板上 3.5:1、在槽位上 2.3:1，两处都清楚。
     */
    public static final int MUTED_COLOR = 0xFF5A5A5A;
    /** 悬停时略亮的底色（原版 hover 就是整体提亮一档）。 */
    public static final int HOVER_COLOR = 0xFFD6D6D6;
    /** 选中/强调：原版没有彩色描边，用"更深一档"表示选中。 */
    public static final int ACCENT_COLOR = 0xFF373737;
    /** 已穿/成功：深绿（浅底上要够暗才看得清）。 */
    public static final int SUCCESS_COLOR = 0xFF2E7D32;
    /** 已下架/失败：深红。 */
    public static final int DANGER_COLOR = 0xFFB71C1C;
    /** 角标底色：原版 tooltip 的深紫黑 {@code #100010}。 */
    public static final int BADGE_BG_COLOR = 0xF0100010;

    // ==================== 滚动条 / 拖拽 ====================

    /** 滚动条滑块色。 */
    public static final int SCROLLBAR_COLOR = 0xFFC0C0C0;
    /** 滚动条槽底色。 */
    public static final int SCROLLBAR_BG_COLOR = 0xFF000000;
    /** 拖拽把手色。 */
    public static final int DRAG_HANDLE_COLOR = 0xFF5A5A5A;

    // ==================== Toast 通知 ====================

    /** Toast 宽度。 */
    public static final int TOAST_WIDTH = 200;
    /** Toast 高度。 */
    public static final int TOAST_HEIGHT = 30;
    /** Toast 与屏幕边缘的间距。 */
    public static final int TOAST_MARGIN = 10;
    /** Toast 停留时长（毫秒）。 */
    public static final long TOAST_DURATION = 3000;
    /** Toast 淡入淡出时长（毫秒）。 */
    public static final int TOAST_FADE_DURATION = 500;
}
