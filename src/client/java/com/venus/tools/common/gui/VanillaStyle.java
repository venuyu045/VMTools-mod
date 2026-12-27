package com.venus.tools.common.gui;

import com.venus.tools.ToolsClient;
import com.venus.tools.common.config.ToolsConfig;
import com.venus.tools.common.config.UiTheme;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/**
 * 全模组多主题界面绘制引擎（支持像素级阶梯圆角、柔和阴影与三层 {@link ThemePalette} 设计令牌）。
 */
public final class VanillaStyle {

    // ---- 原版基准色板常量（保留供静态常量引用兼容） ----
    public static final int PANEL_COLOR = 0xFFC6C6C6;
    public static final int PANEL_BORDER = 0xFF000000;
    public static final int PANEL_HIGHLIGHT = 0xFFFFFFFF;
    public static final int PANEL_SHADOW = 0xFF555555;
    public static final int SLOT_COLOR = 0xFF8B8B8B;
    public static final int SLOT_BORDER = 0xFF373737;
    public static final int TEXT_COLOR = 0xFF2B2B2B;
    public static final int MUTED_COLOR = 0xFF565656;
    public static final int HOVER_COLOR = 0xFFDADADA;
    public static final int ACCENT_COLOR = 0xFF2E7D32;
    public static final int SUCCESS_COLOR = 0xFF2E7D32;
    public static final int DANGER_COLOR = 0xFFB71C1C;
    public static final int SCROLLBAR_COLOR = 0xFFC0C0C0;
    public static final int SCROLLBAR_BG_COLOR = 0xFF000000;
    public static final int DRAG_HANDLE_COLOR = 0xFF5A5A5A;
    public static final int OVERLAY_COLOR = 0xB0101010;
    public static final int BADGE_BG_COLOR = 0xF0100010;

    private static final int RADIUS_PANEL = 4;
    private static final int RADIUS_CARD = 3;
    private static final int RADIUS_PILL = 2;

    private VanillaStyle() {
    }

    // ==================== 当前主题与动态语义色板 ====================

    public static UiTheme currentTheme() {
        try {
            ToolsClient client = ToolsClient.getInstance();
            ToolsConfig cfg = client == null ? null : client.getConfig();
            return cfg == null ? UiTheme.OAK_WOOD : cfg.getUiTheme();
        } catch (Throwable ignored) {
            return UiTheme.OAK_WOOD;
        }
    }

    public static ThemePalette palette() {
        return ThemePalette.of(currentTheme());
    }

    public static boolean isCustomTheme() {
        return true;
    }

    public static boolean isOakTheme() {
        return true;
    }

    /** 兼容旧调用点：全部 4 套主题均走方块材质风格。 */
    public static boolean isDarkGreen() {
        return true;
    }

    public static int overlayColor() {
        return palette().overlayBg();
    }

    public static int panelColor() {
        return palette().panelBgTop();
    }

    public static int slotColor() {
        return palette().slotBgTop();
    }

    public static int textColor() {
        return palette().textPrimary();
    }

    public static int mutedTextColor() {
        return palette().textMuted();
    }

    public static int hoverColor() {
        return palette().accentHover();
    }

    public static int accentColor() {
        return palette().accent();
    }

    public static int accentSoftColor() {
        return palette().accentSoft();
    }

    public static int successColor() {
        return palette().success();
    }

    public static int successSoftColor() {
        return palette().successSoft();
    }

    public static int dangerColor() {
        return palette().danger();
    }

    public static int scrollbarColor() {
        return palette().scrollbarThumb();
    }

    public static int scrollbarBgColor() {
        return palette().scrollbarTrack();
    }

    public static boolean useTextShadow() {
        return palette().textShadow();
    }

    public static int slotTextColor() {
        return BlockThemeRenderer.style().sheetText();
    }

    public static int slotMutedTextColor() {
        return BlockThemeRenderer.style().sheetMuted();
    }

    public static int slotAccentColor() {
        return BlockThemeRenderer.style().sheetAccent();
    }

    public static int slotDangerColor() {
        return BlockThemeRenderer.style().sheetDanger();
    }

    public static void drawSlotText(GuiGraphicsExtractor context, Font font, String text, int x, int y, int color) {
        if (text == null || text.isEmpty()) {
            return;
        }
        context.text(font, text, x, y, color, BlockThemeRenderer.style().sheetTextShadow());
    }

    public static void drawSlotCenteredText(GuiGraphicsExtractor context, Font font, String text, int centerX, int y, int color) {
        if (text == null || text.isEmpty()) {
            return;
        }
        context.text(font, text, centerX - font.width(text) / 2, y, color, BlockThemeRenderer.style().sheetTextShadow());
    }

    public static void parchmentPanel(GuiGraphicsExtractor context, int x, int y, int w, int h, float alpha) {
        BlockThemeRenderer.drawSheetPanel(context, x, y, w, h, alpha);
    }

    // ==================== 文本工具 ====================

    public static void drawText(GuiGraphicsExtractor context, Font font, String text, int x, int y, int color) {
        if (text == null || text.isEmpty()) {
            return;
        }
        context.text(font, text, x, y, color, useTextShadow());
    }

    public static void drawText(GuiGraphicsExtractor context, Font font, Component text, int x, int y, int color) {
        if (text == null) {
            return;
        }
        context.text(font, text, x, y, color, useTextShadow());
    }

    public static void drawCenteredText(GuiGraphicsExtractor context, Font font, String text, int centerX, int y, int color) {
        if (text == null || text.isEmpty()) {
            return;
        }
        context.text(font, text, centerX - font.width(text) / 2, y, color, useTextShadow());
    }

    public static void drawCenteredText(GuiGraphicsExtractor context, Font font, Component text, int centerX, int y, int color) {
        if (text == null) {
            return;
        }
        context.text(font, text, centerX - font.width(text) / 2, y, color, useTextShadow());
    }

    public static int withAlpha(int color, float factor) {
        if (factor >= 1.0f) {
            return color;
        }
        if (factor <= 0.0f) {
            return color & 0x00FFFFFF;
        }
        int alpha = (int) (((color >>> 24) & 0xFF) * factor) & 0xFF;
        return (alpha << 24) | (color & 0x00FFFFFF);
    }

    public static int lerpColor(int top, int bottom, float t) {
        if (t <= 0.0f) return top;
        if (t >= 1.0f) return bottom;
        int a1 = (top >>> 24) & 0xFF, r1 = (top >>> 16) & 0xFF, g1 = (top >>> 8) & 0xFF, b1 = top & 0xFF;
        int a2 = (bottom >>> 24) & 0xFF, r2 = (bottom >>> 16) & 0xFF, g2 = (bottom >>> 8) & 0xFF, b2 = bottom & 0xFF;
        int a = Math.round(a1 + (a2 - a1) * t);
        int r = Math.round(r1 + (r2 - r1) * t);
        int g = Math.round(g1 + (g2 - g1) * t);
        int b = Math.round(b1 + (b2 - b1) * t);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    // ==================== 像素级平滑圆角渲染原语 ====================

    private static int cornerInset(int dy, int radius) {
        if (radius <= 1) return 0;
        if (radius == 2) {
            return dy == 0 ? 1 : 0;
        }
        if (radius == 3) {
            return dy == 0 ? 2 : (dy == 1 ? 1 : 0);
        }
        // r >= 4: 4px 平滑像素弧线（3 -> 2 -> 1 -> 0）
        return switch (dy) {
            case 0 -> 3;
            case 1 -> 1;
            case 2 -> 1;
            default -> 0;
        };
    }

    /** 实心全圆角矩形。 */
    public static void roundedFill(GuiGraphicsExtractor context, int x, int y, int w, int h, int radius, int color) {
        roundedGradient(context, x, y, w, h, radius, color, color, true, true);
    }

    /** 上下渐变全圆角矩形。 */
    public static void roundedGradient(GuiGraphicsExtractor context, int x, int y, int w, int h, int radius,
                                       int colorTop, int colorBottom) {
        roundedGradient(context, x, y, w, h, radius, colorTop, colorBottom, true, true);
    }

    /** 圆角渐变填充 + 圆角描边组合面板。 */
    public static void roundedPanel(GuiGraphicsExtractor context, int x, int y, int w, int h, int radius,
                                    int colorTop, int colorBottom, int borderColor) {
        if (w <= 0 || h <= 0) {
            return;
        }
        roundedGradient(context, x, y, w, h, radius, colorTop, colorBottom, true, true);
        if ((borderColor >>> 24) != 0) {
            roundedOutline(context, x, y, w, h, radius, borderColor, true, true);
        }
    }

    /** 可分别控制顶部/底部圆角的垂直渐变矩形（供连体浮窗头+体共用；连续同缩进条带合批以减少提交次数）。 */
    public static void roundedGradient(GuiGraphicsExtractor context, int x, int y, int w, int h, int radius,
                                       int colorTop, int colorBottom, boolean roundTop, boolean roundBottom) {
        if (w <= 0 || h <= 0) {
            return;
        }
        int r = Math.min(radius, Math.min(w / 2, h / 2));
        if (r <= 1 || (!roundTop && !roundBottom)) {
            if (colorTop == colorBottom) {
                context.fill(x, y, x + w, y + h, colorTop);
            } else {
                context.fillGradient(x, y, x + w, y + h, colorTop, colorBottom);
            }
            return;
        }

        // 最后一行圆角 (dy = r - 1) 缩进恒为 0，直接并入中间主矩形，减少零碎 fill 提交
        int topCap = roundTop ? Math.min(r - 1, h / 2) : 0;
        int botCap = roundBottom ? Math.min(r - 1, h - topCap) : 0;
        boolean solid = colorTop == colorBottom;
        float denom = Math.max(1, h - 1);

        // 顶部圆角条带（按相同缩进合批）
        int row = 0;
        while (row < topCap) {
            int inset = cornerInset(row, r);
            int runEnd = row + 1;
            while (runEnd < topCap && cornerInset(runEnd, r) == inset) {
                runEnd++;
            }
            if (solid) {
                context.fill(x + inset, y + row, x + w - inset, y + runEnd, colorTop);
            } else if (runEnd - row == 1) {
                int c = lerpColor(colorTop, colorBottom, row / denom);
                context.fill(x + inset, y + row, x + w - inset, y + runEnd, c);
            } else {
                int c0 = lerpColor(colorTop, colorBottom, row / denom);
                int c1 = lerpColor(colorTop, colorBottom, (runEnd - 1) / denom);
                context.fillGradient(x + inset, y + row, x + w - inset, y + runEnd, c0, c1);
            }
            row = runEnd;
        }

        int midStart = y + topCap;
        int midEnd = y + h - botCap;
        if (midEnd > midStart) {
            if (solid) {
                context.fill(x, midStart, x + w, midEnd, colorTop);
            } else {
                int midC0 = lerpColor(colorTop, colorBottom, topCap / denom);
                int midC1 = lerpColor(colorTop, colorBottom, (h - botCap) / denom);
                if (midC0 == midC1) {
                    context.fill(x, midStart, x + w, midEnd, midC0);
                } else {
                    context.fillGradient(x, midStart, x + w, midEnd, midC0, midC1);
                }
            }
        }

        // 底部圆角条带（按相同缩进合批）
        int botRow = 0;
        while (botRow < botCap) {
            int dyFromBottom = botCap - 1 - botRow;
            int inset = cornerInset(dyFromBottom, r);
            int runEnd = botRow + 1;
            while (runEnd < botCap && cornerInset(botCap - 1 - runEnd, r) == inset) {
                runEnd++;
            }
            int py0 = y + h - botCap + botRow;
            int py1 = y + h - botCap + runEnd;
            if (solid) {
                context.fill(x + inset, py0, x + w - inset, py1, colorTop);
            } else if (runEnd - botRow == 1) {
                int c = lerpColor(colorTop, colorBottom, (h - botCap + botRow) / denom);
                context.fill(x + inset, py0, x + w - inset, py1, c);
            } else {
                int c0 = lerpColor(colorTop, colorBottom, (h - botCap + botRow) / denom);
                int c1 = lerpColor(colorTop, colorBottom, (h - botCap + runEnd - 1) / denom);
                context.fillGradient(x + inset, py0, x + w - inset, py1, c0, c1);
            }
            botRow = runEnd;
        }
    }

    /** 细微平滑圆角描边（支持上下独立控制圆角；合并外侧垂直线段减少绘制提交）。 */
    public static void roundedOutline(GuiGraphicsExtractor context, int x, int y, int w, int h,
                                      int radius, int color, boolean roundTop, boolean roundBottom) {
        if (w <= 2 || h <= 2 || (color >>> 24) == 0) {
            return;
        }
        int r = Math.min(radius, Math.min(w / 2, h / 2));
        if (r <= 1) {
            context.outline(x, y, w, h, color);
            return;
        }
        // dy = r - 1 的角点缩进为 0，直接归入左右竖边一起画，省去 4 次小矩形提交
        int topCap = roundTop ? r - 1 : 0;
        int botCap = roundBottom ? r - 1 : 0;

        // 顶底横边
        int topInset = roundTop ? cornerInset(0, r) : 0;
        int botInset = roundBottom ? cornerInset(0, r) : 0;
        context.fill(x + topInset, y, x + w - topInset, y + 1, color);
        context.fill(x + botInset, y + h - 1, x + w - botInset, y + h, color);

        // 左右竖边
        context.fill(x, y + topCap, x + 1, y + h - botCap, color);
        context.fill(x + w - 1, y + topCap, x + w, y + h - botCap, color);

        // 上角斜接点
        for (int row = 1; row < topCap; row++) {
            int prev = cornerInset(row - 1, r);
            int curr = cornerInset(row, r);
            int span = Math.max(1, prev - curr);
            context.fill(x + curr, y + row, x + curr + span, y + row + 1, color);
            context.fill(x + w - curr - span, y + row, x + w - curr, y + row + 1, color);
        }
        // 下角斜接点
        for (int row = 1; row < botCap; row++) {
            int prev = cornerInset(row - 1, r);
            int curr = cornerInset(row, r);
            int span = Math.max(1, prev - curr);
            int py = y + h - 1 - row;
            context.fill(x + curr, py, x + curr + span, py + 1, color);
            context.fill(x + w - curr - span, py, x + w - curr, py + 1, color);
        }
    }

    /** 柔和多层圆角外阴影。 */
    public static void dropShadow(GuiGraphicsExtractor context, int x, int y, int w, int h, float alpha) {
        if (w <= 4 || h <= 4) {
            return;
        }
        if (palette().vanillaWidgets()) {
            context.fill(x + 2, y + h, x + w + 2, y + h + 2, withAlpha(0x36000000, alpha));
            context.fill(x + w, y + 2, x + w + 2, y + h, withAlpha(0x36000000, alpha));
            return;
        }
        roundedFill(context, x + 2, y + 3, w, h, RADIUS_PANEL, withAlpha(0x28000000, alpha));
        roundedFill(context, x + 1, y + 2, w, h, RADIUS_PANEL, withAlpha(0x24000000, alpha));
    }

    // ==================== 面板与标题头带 ====================

    public static void panel(GuiGraphicsExtractor context, int x, int y, int w, int h) {
        panel(context, x, y, w, h, 1.0f);
    }

    public static void panel(GuiGraphicsExtractor context, int x, int y, int w, int h, float alpha) {
        BlockThemeRenderer.drawPanel(context, x, y, w, h, alpha);
    }

    public static void headerBanner(GuiGraphicsExtractor context, int x, int y, int w, int h, float alpha) {
        headerBanner(context, x, y, w, h, alpha, true);
    }

    public static void headerBanner(GuiGraphicsExtractor context, int x, int y, int w, int h,
                                    float alpha, boolean showAccentBar) {
        BlockThemeRenderer.drawHeader(context, x, y, w, h, alpha, showAccentBar);
    }

    public static void sectionCard(GuiGraphicsExtractor context, int x, int y, int w, int h, float alpha) {
        if (w <= 4 || h <= 4) {
            return;
        }
        BlockThemeAssets.BlockThemeStyle s = BlockThemeRenderer.style();
        context.fill(x, y, x + w, y + h, withAlpha(s.sectionCardBg(), alpha));
        context.outline(x, y, w, h, withAlpha(s.sectionCardBorder(), alpha));
    }

    // ==================== 物品格 / 内容槽 ====================

    public static void slot(GuiGraphicsExtractor context, int x, int y, int w, int h) {
        slot(context, x, y, w, h, 1.0f);
    }

    public static void slot(GuiGraphicsExtractor context, int x, int y, int w, int h, float alpha) {
        BlockThemeRenderer.drawSlot(context, x, y, w, h, alpha);
    }

    // ==================== 左侧导航标签页与列表行 ====================

    public static void tabItem(GuiGraphicsExtractor context, int x, int y, int w, int h,
                               boolean active, boolean hovered, float alpha) {
        BlockThemeRenderer.drawTab(context, x, y, w, h, active, hovered, alpha);
    }

    public static void listRow(GuiGraphicsExtractor context, int x, int y, int w, int h,
                               boolean hovered, boolean highlighted, int indicatorColor) {
        if (w <= 4 || h <= 2) {
            return;
        }
        BlockThemeAssets.BlockThemeStyle s = BlockThemeRenderer.style();
        int px = x + 2;
        int pw = w - 4;
        int py = y + 1;
        int ph = Math.max(2, h - 2);
        if (highlighted) {
            context.fill(px, py, px + pw, py + ph, s.listHighlightBg());
        } else if (hovered) {
            context.fill(px, py, px + pw, py + ph, s.listHoverBg());
        }
        if (indicatorColor != 0) {
            context.fill(px + 1, py + 2, px + 3, py + ph - 2, indicatorColor);
        }
    }

    // ==================== 凸起 / 凹陷 ====================

    public static void bevel(GuiGraphicsExtractor context, int x, int y, int w, int h,
                             int fillColor, boolean sunken) {
        bevel(context, x, y, w, h, fillColor, sunken, 1.0f);
    }

    public static void bevel(GuiGraphicsExtractor context, int x, int y, int w, int h,
                             int fillColor, boolean sunken, float alpha) {
        if (w <= 1 || h <= 1) {
            return;
        }
        ThemePalette p = palette();
        if (!p.vanillaWidgets()) {
            int top = sunken ? p.headerBgTop() : p.btnBgTop();
            int bot = sunken ? p.headerBgBottom() : p.btnBgBottom();
            int border = sunken ? p.accent() : p.btnBorder();
            roundedGradient(context, x, y, w, h, RADIUS_CARD, withAlpha(top, alpha), withAlpha(bot, alpha));
            roundedOutline(context, x, y, w, h, RADIUS_CARD, withAlpha(border, alpha), true, true);
            return;
        }

        context.fill(x, y, x + w, y + h, withAlpha(fillColor, alpha));
        int light = withAlpha(PANEL_HIGHLIGHT, alpha);
        int dark = withAlpha(PANEL_SHADOW, alpha);
        if (sunken) {
            context.fill(x, y, x + w, y + 1, dark);
            context.fill(x, y, x + 1, y + h, dark);
            context.fill(x, y + h - 1, x + w, y + h, light);
            context.fill(x + w - 1, y, x + w, y + h, light);
        } else {
            context.fill(x, y, x + w, y + 1, light);
            context.fill(x, y, x + 1, y + h, light);
            context.fill(x, y + h - 1, x + w, y + h, dark);
            context.fill(x + w - 1, y, x + w, y + h, dark);
        }
    }

    // ==================== 分隔线 ====================

    public static void separator(GuiGraphicsExtractor context, int x0, int x1, int y) {
        separator(context, x0, x1, y, 1.0f);
    }

    public static void separator(GuiGraphicsExtractor context, int x0, int x1, int y, float alpha) {
        ThemePalette p = palette();
        context.fill(x0, y, x1, y + 1, withAlpha(p.separatorDark(), alpha));
        if ((p.separatorLight() >>> 24) > 0) {
            context.fill(x0, y + 1, x1, y + 2, withAlpha(p.separatorLight(), alpha));
        }
    }

    // ==================== ClickGUI 自由浮窗原语 ====================

    public static void windowHeader(GuiGraphicsExtractor context, int x, int y, int w, int h,
                                    boolean hovered, boolean expanded) {
        BlockThemeRenderer.drawWindowHeader(context, x, y, w, h, hovered, expanded);
    }

    public static void windowBody(GuiGraphicsExtractor context, int x, int y, int w, int h) {
        if (w <= 2 || h <= 2) {
            return;
        }
        context.fill(x + 2, y + 2, x + w + 2, y + h + 2, 0x32000000);
        BlockThemeRenderer.drawSheetPanel(context, x, y, w, h, 1.0f);
    }

    /** 纯像素绘制 5×3 展开/收起三角箭头（0 豆腐块风险）。 */
    public static void pixelArrow(GuiGraphicsExtractor context, int x, int y, boolean expanded, int color) {
        if (expanded) {
            context.fill(x, y, x + 5, y + 1, color);
            context.fill(x + 1, y + 1, x + 4, y + 2, color);
            context.fill(x + 2, y + 2, x + 3, y + 3, color);
        } else {
            context.fill(x + 1, y - 1, x + 2, y + 4, color);
            context.fill(x + 2, y, x + 3, y + 3, color);
            context.fill(x + 3, y + 1, x + 4, y + 2, color);
        }
    }

    // ==================== 像素控件与徽章 ====================

    /** 3D 展示台凹槽（深底纹 + 底座 + 角铁 + 动态星芒）。 */
    public static void displayWell(GuiGraphicsExtractor context, int x, int y, int w, int h, float alpha) {
        BlockThemeRenderer.drawDisplayWell(context, x, y, w, h, alpha);
    }

    /** 为卡片（支持圆角）叠加柔和色层。 */
    public static void cardFill(GuiGraphicsExtractor context, int x, int y, int w, int h, int color) {
        if (w <= 2 || h <= 2) {
            return;
        }
        if (palette().vanillaWidgets()) {
            context.fill(x + 1, y + 1, x + w - 1, y + h - 1, color);
        } else {
            roundedFill(context, x + 1, y + 1, w - 2, h - 2, Math.max(1, RADIUS_CARD - 1), color);
        }
    }

    /** 为卡片（支持圆角）画 1px 轮廓框。 */
    public static void cardOutline(GuiGraphicsExtractor context, int x, int y, int w, int h, int color) {
        if (w <= 2 || h <= 2) {
            return;
        }
        if (palette().vanillaWidgets()) {
            context.outline(x, y, w, h, color);
        } else {
            roundedOutline(context, x, y, w, h, RADIUS_CARD, color, true, true);
        }
    }

    /** 颜色徽章（带微圆角感与柔边，取代死硬黑边方砖）。 */
    public static void colorBadge(GuiGraphicsExtractor context, int x, int y, int size, int argb, float alpha) {
        if (size <= 2) {
            return;
        }
        ThemePalette p = palette();
        if (!p.vanillaWidgets() && size >= 5) {
            roundedFill(context, x, y, size, size, 1, withAlpha(argb, alpha));
            roundedOutline(context, x, y, size, size, 1, withAlpha(0x66000000, alpha), true, true);
            context.fill(x + 1, y, x + size - 1, y + 1, withAlpha(0x38FFFFFF, alpha));
            return;
        }
        int border = p.vanillaWidgets() ? SLOT_BORDER : 0x55000000;
        context.fill(x, y, x + size, y + size, withAlpha(border, alpha));
        context.fill(x + 1, y + 1, x + size - 1, y + size - 1, withAlpha(argb, alpha));
    }

    /** 像素复选框（圆角槽 + 清晰勾选标志）。 */
    public static void checkbox(GuiGraphicsExtractor context, int x, int y, int state, boolean hovered) {
        final int size = 10;
        ThemePalette p = palette();
        slot(context, x, y, size, size);
        if (hovered) {
            roundedFill(context, x + 1, y + 1, size - 2, size - 2, 1, p.accentHover());
        }
        if (state == 1) {
            int c = successColor();
            context.fill(x + 2, y + 5, x + 3, y + 7, c);
            context.fill(x + 3, y + 6, x + 5, y + 8, c);
            context.fill(x + 5, y + 5, x + 6, y + 7, c);
            context.fill(x + 6, y + 3, x + 7, y + 5, c);
            context.fill(x + 7, y + 2, x + 8, y + 4, c);
        } else if (state == 2) {
            context.fill(x + 2, y + 4, x + 8, y + 6, dangerColor());
        }
    }
}
