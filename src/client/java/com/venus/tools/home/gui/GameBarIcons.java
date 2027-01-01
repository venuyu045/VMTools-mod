package com.venus.tools.home.gui;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * 纯像素绘制的 Game Bar 迷你图标库（避免任何 Unicode 特殊符号在 MC 字体里变成方框豆腐块）。
 */
public final class GameBarIcons {

    private GameBarIcons() {
    }

    /** 7×7 小房子图标（主页）。 */
    public static void drawHome(GuiGraphicsExtractor ctx, int x, int y, int color) {
        ctx.fill(x + 3, y, x + 4, y + 1, color);
        ctx.fill(x + 2, y + 1, x + 5, y + 2, color);
        ctx.fill(x + 1, y + 2, x + 6, y + 3, color);
        ctx.fill(x, y + 3, x + 7, y + 4, color);
        ctx.fill(x + 1, y + 4, x + 6, y + 7, color);
        // 门洞留空（用半透暗色增强对比）
        ctx.fill(x + 3, y + 5, x + 4, y + 7, 0x80000000);
    }

    /** 7×7 收藏星标。 */
    public static void drawStar(GuiGraphicsExtractor ctx, int x, int y, boolean filled, int color) {
        if (filled) {
            ctx.fill(x + 3, y, x + 4, y + 2, color);
            ctx.fill(x, y + 2, x + 7, y + 4, color);
            ctx.fill(x + 1, y + 4, x + 6, y + 5, color);
            ctx.fill(x + 1, y + 5, x + 3, y + 7, color);
            ctx.fill(x + 4, y + 5, x + 6, y + 7, color);
        } else {
            ctx.fill(x + 3, y, x + 4, y + 2, color);
            ctx.fill(x, y + 2, x + 3, y + 3, color);
            ctx.fill(x + 4, y + 2, x + 7, y + 3, color);
            ctx.fill(x + 1, y + 3, x + 2, y + 5, color);
            ctx.fill(x + 5, y + 3, x + 6, y + 5, color);
            ctx.fill(x + 1, y + 5, x + 3, y + 6, color);
            ctx.fill(x + 4, y + 5, x + 6, y + 6, color);
        }
    }

    /** 5×5 关闭叉号。 */
    public static void drawClose(GuiGraphicsExtractor ctx, int x, int y, int color) {
        for (int i = 0; i < 5; i++) {
            ctx.fill(x + i, y + i, x + i + 1, y + i + 1, color);
            ctx.fill(x + (4 - i), y + i, x + (5 - i), y + i + 1, color);
        }
    }

    /** 5×5 折叠/展开图标。 */
    public static void drawMinimize(GuiGraphicsExtractor ctx, int x, int y, boolean collapsed, int color) {
        if (collapsed) {
            ctx.outline(x, y, 5, 5, color);
        } else {
            ctx.fill(x, y + 2, x + 5, y + 3, color);
        }
    }

    /** 6×6 右上打开完整版箭头 ↗。 */
    public static void drawExpand(GuiGraphicsExtractor ctx, int x, int y, int color) {
        ctx.fill(x + 2, y, x + 6, y + 1, color);
        ctx.fill(x + 5, y, x + 6, y + 4, color);
        for (int i = 0; i < 5; i++) {
            ctx.fill(x + i, y + (4 - i), x + i + 1, y + (5 - i), color);
        }
    }

    /** 7×7 四宫格组件库图标。 */
    public static void drawGrid(GuiGraphicsExtractor ctx, int x, int y, int color) {
        ctx.fill(x, y, x + 3, y + 3, color);
        ctx.fill(x + 4, y, x + 7, y + 3, color);
        ctx.fill(x, y + 4, x + 3, y + 7, color);
        ctx.fill(x + 4, y + 4, x + 7, y + 7, color);
    }

    /** 6×7 锁图标。 */
    public static void drawLock(GuiGraphicsExtractor ctx, int x, int y, boolean locked, int color) {
        // 锁梁
        if (locked) {
            ctx.fill(x + 1, y, x + 5, y + 1, color);
            ctx.fill(x + 1, y + 1, x + 2, y + 3, color);
            ctx.fill(x + 4, y + 1, x + 5, y + 3, color);
        } else {
            ctx.fill(x + 1, y, x + 5, y + 1, color);
            ctx.fill(x + 1, y + 1, x + 2, y + 2, color);
            ctx.fill(x + 4, y + 1, x + 5, y + 3, color);
        }
        // 锁体
        ctx.fill(x, y + 3, x + 6, y + 7, color);
        ctx.fill(x + 2, y + 4, x + 4, y + 6, 0x99000000);
    }

    /** 7×7 齿轮图标。 */
    public static void drawGear(GuiGraphicsExtractor ctx, int x, int y, int color) {
        ctx.fill(x + 2, y, x + 5, y + 7, color);
        ctx.fill(x, y + 2, x + 7, y + 5, color);
        ctx.fill(x + 1, y + 1, x + 6, y + 6, color);
        ctx.fill(x + 2, y + 2, x + 5, y + 5, 0x99000000);
        ctx.fill(x + 3, y + 3, x + 4, y + 4, color);
    }

    /** 右下角三道斜线缩放手柄。 */
    public static void drawResizeGrip(GuiGraphicsExtractor ctx, int rightX, int bottomY, int color) {
        for (int i = 0; i < 3; i++) {
            int offset = i * 3 + 2;
            for (int p = 0; p < offset; p++) {
                ctx.fill(rightX - 1 - p, bottomY - 1 - (offset - 1 - p),
                        rightX - p, bottomY - (offset - 1 - p), color);
            }
        }
    }

    /** 5×5 加号。 */
    public static void drawPlus(GuiGraphicsExtractor ctx, int x, int y, int color) {
        ctx.fill(x + 2, y, x + 3, y + 5, color);
        ctx.fill(x, y + 2, x + 5, y + 3, color);
    }

    /** 7×7 编辑滑条图标。 */
    public static void drawSliders(GuiGraphicsExtractor ctx, int x, int y, int color) {
        ctx.fill(x, y + 1, x + 7, y + 2, color);
        ctx.fill(x + 2, y, x + 4, y + 3, color);
        ctx.fill(x, y + 5, x + 7, y + 6, color);
        ctx.fill(x + 4, y + 4, x + 6, y + 7, color);
    }
}
