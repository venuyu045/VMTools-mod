package com.venus.tools.fashion.gui;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * 时装界面的绘制原语 —— <b>薄封装</b>，全部委托到 {@link com.venus.tools.common.gui.VanillaStyle}。
 *
 * <p>为什么保留这个类而不是让时装代码直接 import common 版本：
 * 时装界面（衣柜 1842 行、设置 473 行、标点设置等）在<b>同包内</b>直接写
 * {@code VanillaStyle.panel(...)}，没有 import。删掉本类要改上百处调用点。
 *
 * <p>为什么是"委托"而不是复制一份实现：复制会让配色与画法在两处漂移 ——
 * 改了一处忘了另一处，界面就会"一块像原版、一块不像"。委托保证只有一处真实实现。
 *
 * <p>色板常量同样委托（{@code static final int} 无法委托，只能重新声明为同一数值；
 * 但它们指向 common 版本，改 common 即可）。
 */
final class VanillaStyle {

    private VanillaStyle() {
    }

    // ---- 色板常量：与 common 版本保持同一数值 ----
    static final int PANEL_COLOR = com.venus.tools.common.gui.VanillaStyle.PANEL_COLOR;
    static final int PANEL_BORDER = com.venus.tools.common.gui.VanillaStyle.PANEL_BORDER;
    static final int PANEL_HIGHLIGHT = com.venus.tools.common.gui.VanillaStyle.PANEL_HIGHLIGHT;
    static final int PANEL_SHADOW = com.venus.tools.common.gui.VanillaStyle.PANEL_SHADOW;
    static final int SLOT_COLOR = com.venus.tools.common.gui.VanillaStyle.SLOT_COLOR;
    static final int SLOT_BORDER = com.venus.tools.common.gui.VanillaStyle.SLOT_BORDER;
    static final int TEXT_COLOR = com.venus.tools.common.gui.VanillaStyle.TEXT_COLOR;
    static final int MUTED_COLOR = com.venus.tools.common.gui.VanillaStyle.MUTED_COLOR;
    static final int HOVER_COLOR = com.venus.tools.common.gui.VanillaStyle.HOVER_COLOR;
    static final int ACCENT_COLOR = com.venus.tools.common.gui.VanillaStyle.ACCENT_COLOR;
    static final int SUCCESS_COLOR = com.venus.tools.common.gui.VanillaStyle.SUCCESS_COLOR;
    static final int DANGER_COLOR = com.venus.tools.common.gui.VanillaStyle.DANGER_COLOR;
    static final int OVERLAY_COLOR = com.venus.tools.common.gui.VanillaStyle.OVERLAY_COLOR;
    static final int BADGE_BG_COLOR = com.venus.tools.common.gui.VanillaStyle.BADGE_BG_COLOR;

    // ---- 绘制方法：全部委托 ----

    static int withAlpha(int color, float factor) {
        return com.venus.tools.common.gui.VanillaStyle.withAlpha(color, factor);
    }

    static void panel(GuiGraphicsExtractor context, int x, int y, int w, int h) {
        com.venus.tools.common.gui.VanillaStyle.panel(context, x, y, w, h);
    }

    static void panel(GuiGraphicsExtractor context, int x, int y, int w, int h, float alpha) {
        com.venus.tools.common.gui.VanillaStyle.panel(context, x, y, w, h, alpha);
    }

    static void slot(GuiGraphicsExtractor context, int x, int y, int w, int h) {
        com.venus.tools.common.gui.VanillaStyle.slot(context, x, y, w, h);
    }

    static void slot(GuiGraphicsExtractor context, int x, int y, int w, int h, float alpha) {
        com.venus.tools.common.gui.VanillaStyle.slot(context, x, y, w, h, alpha);
    }

    static void bevel(GuiGraphicsExtractor context, int x, int y, int w, int h,
                      int fillColor, boolean sunken) {
        com.venus.tools.common.gui.VanillaStyle.bevel(context, x, y, w, h, fillColor, sunken);
    }

    static void bevel(GuiGraphicsExtractor context, int x, int y, int w, int h,
                      int fillColor, boolean sunken, float alpha) {
        com.venus.tools.common.gui.VanillaStyle.bevel(context, x, y, w, h, fillColor, sunken, alpha);
    }

    static void separator(GuiGraphicsExtractor context, int x0, int x1, int y) {
        com.venus.tools.common.gui.VanillaStyle.separator(context, x0, x1, y);
    }

    static void separator(GuiGraphicsExtractor context, int x0, int x1, int y, float alpha) {
        com.venus.tools.common.gui.VanillaStyle.separator(context, x0, x1, y, alpha);
    }
}
