package com.venus.tools.fashion.ping.render;

import com.venus.tools.ToolsClient;
import com.venus.tools.common.config.PingSettings;
import com.venus.tools.common.config.ColorSettings;
import com.venus.tools.common.config.ColorValue;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

/**
 * 屏幕边缘方向指示器：标点在屏幕外（或跑到相机背后）时，在屏幕边缘画一个平滑流线箭头 + 距离/实体迷你图标。
 *
 * <p>几何计算全部在纯逻辑类 {@link EdgeIndicatorMath} 里（可单测），这里只负责绘制。
 */
public final class EdgeIndicator {

    private static final Identifier TEX_EDGE_ARROW = Identifier.fromNamespaceAndPath(
            ToolsClient.MOD_ID, "textures/gui/ping/edge_arrow.png");

    /** 箭头逻辑尺寸（像素）。 */
    private static final float ARROW_SIZE = 13.0f;
    /** 相邻堆叠箭头之间的间距（像素）。 */
    private static final float STACK_SPACING = PingSettings.UI.EDGE_INDICATOR_SIZE + 12f;
    /** 箭头往屏幕中心方向的偏移。 */
    private static final float INWARD_OFFSET = 12f;
    /** 距离文字/迷你图标相对箭头的内缩（像素）。 */
    private static final float LABEL_INWARD = 26f;
    private static float safeLeft;
    private static float safeTop;
    private static float safeRight;
    private static float safeBottom;
    private static int currentGuiScale = 1;

    private EdgeIndicator() {
    }

    public static int marginFor(int width, int height) {
        int margin = PingSettings.UI.EDGE_INDICATOR_MARGIN;
        return Math.min(margin, Math.max(2, Math.min(width, height) / 8));
    }

    public static void prepare(int width, int height) {
        prepare(width, height, 1);
    }

    public static void prepare(int width, int height, int guiScale) {
        float margin = marginFor(width, height);
        safeLeft = margin;
        safeTop = margin;
        safeRight = Math.max(safeLeft + 1, width - margin);
        safeBottom = Math.max(safeTop + 1, height - margin);
        currentGuiScale = Math.max(1, guiScale);
    }

    public static float safeLeft() {
        return safeLeft;
    }

    public static float safeTop() {
        return safeTop;
    }

    public static float safeRight() {
        return safeRight;
    }

    public static float safeBottom() {
        return safeBottom;
    }

    public static float centerX() {
        return (safeLeft + safeRight) * 0.5f;
    }

    public static float centerY() {
        return (safeTop + safeBottom) * 0.5f;
    }

    /** 兼容旧签名的绘制入口（无实体图标）。 */
    public static void draw(GuiGraphicsExtractor graphics, Font font,
                            float directionX, float directionY,
                            int color, String distance, int textColor, int slot) {
        draw(graphics, font, directionX, directionY, color, distance, textColor, slot,
                EntityIconResolver.ResolvedIcon.NONE, 1.0f);
    }

    /**
     * 画一个边缘箭头 + 可选实体迷你图标 + 距离。
     */
    public static void draw(GuiGraphicsExtractor graphics, Font font,
                            float directionX, float directionY,
                            int color, String distance, int textColor, int slot,
                            EntityIconResolver.ResolvedIcon icon, float alpha) {
        float angle = EdgeIndicatorMath.angleOf(directionX, directionY);
        int side = EdgeIndicatorMath.sideOf(angle);
        float[] edge = EdgeIndicatorMath.rectIntersection(angle, safeLeft, safeTop, safeRight, safeBottom);

        float offset = EdgeIndicatorMath.slotOffset(slot, STACK_SPACING);
        // 沿屏幕真实边框轴堆叠（上下边水平错开、左右边垂直错开），避免 45° 角落被推入屏幕内或夹回原位
        float x = edge[0];
        float y = edge[1];
        if (side == EdgeIndicatorMath.SIDE_TOP || side == EdgeIndicatorMath.SIDE_BOTTOM) {
            x += offset;
        } else {
            y += offset;
        }
        x -= (float) Math.cos(angle) * INWARD_OFFSET * 0.5f;
        y -= (float) Math.sin(angle) * INWARD_OFFSET * 0.5f;
        x = clampRange(x, safeLeft, safeRight);
        y = clampRange(y, safeTop, safeBottom);

        drawArrow(graphics, x, y, angle, color);

        boolean hasIcon = icon != null && !icon.isEmpty();
        float infoX = clampRange(x - (float) Math.cos(angle) * LABEL_INWARD, safeLeft + 8f, safeRight - 8f);
        float infoY = clampRange(y - (float) Math.sin(angle) * LABEL_INWARD, safeTop + 6f, safeBottom - 6f);

        if (hasIcon) {
            EntityIconResolver.draw(graphics, icon, infoX, infoY - (distance != null ? 5f : 0f), 11f, alpha);
        }

        if (distance != null && !distance.isEmpty()) {
            int textWidth = font.width(distance);
            float drawX = infoX - textWidth * 0.5f;
            float drawY = infoY + (hasIcon ? 4f : -font.lineHeight * 0.5f);
            var pose = graphics.pose();
            pose.pushMatrix();
            try {
                pose.translate(drawX, drawY);
                int backdrop = ColorValue.multiplyAlpha(ColorSettings.pingEdgeBackdrop(),
                        ColorValue.alphaOf(textColor) / 255f);
                graphics.fill(-2, -1, textWidth + 2, font.lineHeight, backdrop);
                graphics.text(font, distance, 0, 0, textColor, false);
            } finally {
                pose.popMatrix();
            }
        }
    }

    private static float clampRange(float value, float min, float max) {
        if (min >= max || !Float.isFinite(value)) {
            return (min + max) * 0.5f;
        }
        return Math.max(min, Math.min(max, value));
    }

    /** 使用平滑纹理绘制旋转后的导航箭头。 */
    private static void drawArrow(GuiGraphicsExtractor graphics, float x, float y, float angle, int color) {
        var pose = graphics.pose();
        pose.pushMatrix();
        try {
            pose.translate(x, y);
            pose.rotate(angle);
            float half = ARROW_SIZE * 0.5f;
            pose.translate(-half, -half);
            float scale = ARROW_SIZE / 64.0f;
            pose.scale(scale, scale);
            graphics.blit(RenderPipelines.GUI_TEXTURED, TEX_EDGE_ARROW,
                    0, 0, 0.0f, 0.0f,
                    64, 64, 64, 64, 64, 64,
                    color);
        } finally {
            pose.popMatrix();
        }
    }
}
