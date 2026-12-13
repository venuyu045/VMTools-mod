package com.venus.tools.common.gui.component;

import com.venus.tools.common.gui.OakThemeRenderer;
import com.venus.tools.common.gui.ThemePalette;
import com.venus.tools.common.gui.VanillaStyle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.network.chat.Component;

import java.util.Locale;
import java.util.function.DoubleConsumer;

/**
 * 通用数值滑条（支持跟随全局 {@link ThemePalette} 多主题样式自适应绘制）。
 *
 * <p>显示格式统一为「标签：数值 + 单位」（{@code vmfashion.gui.settings.slider}），
 * 例如「界面缩放：1.25×」「渲染距离：64 格」「音量：70%」。
 */
public final class ValueSlider extends AbstractSliderButton {

    private static final int RADIUS = 3;

    private final String labelKey;
    private final boolean valueOnly;
    private final double min;
    private final double max;
    private final double step;
    private final int decimals;
    /** 数值后缀（已经翻译好的组件，例如「×」「%」「 格」）；{@code null} 表示无单位。 */
    private final Component suffix;
    /** 数值变化回调（把值同步回界面字段，resize 重建控件时不丢内容）。 */
    private final DoubleConsumer onChange;

    public ValueSlider(int x, int y, int width, int height, String labelKey,
                       double min, double max, double initial, double step, int decimals,
                       Component suffix, DoubleConsumer onChange) {
        this(x, y, width, height, labelKey, false, min, max, initial, step, decimals, suffix, onChange);
    }

    /** 构造仅显示数值与后缀的滑条（用于双栏设置列表右侧控件列）。 */
    public static ValueSlider valueOnly(int x, int y, int width, int height,
                                        double min, double max, double initial, double step, int decimals,
                                        Component suffix, DoubleConsumer onChange) {
        return new ValueSlider(x, y, width, height, null, true, min, max, initial, step, decimals, suffix, onChange);
    }

    private ValueSlider(int x, int y, int width, int height, String labelKey, boolean valueOnly,
                        double min, double max, double initial, double step, int decimals,
                        Component suffix, DoubleConsumer onChange) {
        super(x, y, width, height, Component.empty(), toSliderValue(initial, min, max));
        this.labelKey = labelKey;
        this.valueOnly = valueOnly;
        this.min = min;
        this.max = max;
        this.step = step;
        this.decimals = Math.max(0, decimals);
        this.suffix = suffix;
        this.onChange = onChange;
        updateMessage();
    }

    /** 当前量化后的数值。 */
    public double currentValue() {
        double raw = min + value * (max - min);
        if (step > 0) {
            raw = Math.round(raw / step) * step;
        }
        raw = Math.max(min, Math.min(max, raw));
        if (decimals <= 0) {
            return Math.round(raw);
        }
        double factor = Math.pow(10, decimals);
        return Math.round(raw * factor) / factor;
    }

    @Override
    public void extractWidgetRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        ThemePalette p = VanillaStyle.palette();
        if (p.vanillaWidgets()) {
            super.extractWidgetRenderState(context, mouseX, mouseY, delta);
            return;
        }

        int bx = getX();
        int by = getY();
        int bw = getWidth();
        int bh = getHeight();
        boolean hovered = this.active && (this.isHovered() || this.isFocused());

        if (VanillaStyle.isOakTheme()) {
            OakThemeRenderer.drawOakSlider(context, bx, by, bw, bh, this.value, hovered, this.active, this.alpha);
            Font font = Minecraft.getInstance().font;
            String text = trimLabel(font, getMessage().getString(), Math.max(8, bw - 10));
            int textColor = this.active
                    ? VanillaStyle.withAlpha(0xFFFFFFFF, this.alpha)
                    : VanillaStyle.withAlpha(p.btnDisabledText(), this.alpha);
            int tx = bx + (bw - font.width(text)) / 2;
            int ty = by + (bh - font.lineHeight) / 2;
            context.text(font, text, tx, ty, textColor, true);
            this.handleCursor(context);
            return;
        }

        int bgTop = this.active
                ? VanillaStyle.withAlpha(p.slotBgTop(), this.alpha)
                : VanillaStyle.withAlpha(p.btnDisabledBg(), this.alpha);
        int bgBot = this.active
                ? VanillaStyle.withAlpha(p.slotBgBottom(), this.alpha)
                : bgTop;
        int border = !this.active
                ? VanillaStyle.withAlpha(p.btnDisabledBorder(), this.alpha)
                : hovered
                ? VanillaStyle.withAlpha(p.btnHoverBorder(), this.alpha)
                : VanillaStyle.withAlpha(p.btnBorder(), this.alpha);

        // 1. 滑轨底座
        VanillaStyle.roundedGradient(context, bx, by, bw, bh, RADIUS, bgTop, bgBot);

        // 2. 进度填充与滑动指示块
        int innerW = Math.max(0, bw - 4);
        int knobW = 6;
        int travelW = Math.max(0, innerW - knobW);
        int knobX = bx + 2 + (int) Math.round(travelW * Math.max(0.0d, Math.min(1.0d, this.value)));
        int fillW = (knobX - bx) + knobW / 2 - 1;
        if (fillW > 2 && bh > 4 && this.active) {
            int fillColor = hovered
                    ? VanillaStyle.withAlpha(p.accent(), this.alpha * 0.34f)
                    : VanillaStyle.withAlpha(p.accentSoft(), this.alpha * 0.95f);
            VanillaStyle.roundedFill(context, bx + 1, by + 1, Math.min(bw - 2, fillW), bh - 2, RADIUS - 1, fillColor);
        }
        if (bh > 6 && bw > 10) {
            int knobColor = !this.active
                    ? VanillaStyle.withAlpha(p.btnDisabledBorder(), this.alpha)
                    : hovered
                    ? VanillaStyle.withAlpha(p.accent(), this.alpha)
                    : VanillaStyle.withAlpha(p.accent(), this.alpha * 0.85f);
            VanillaStyle.roundedFill(context, knobX, by + 2, knobW, bh - 4, 2, knobColor);
        }

        // 3. 边框
        VanillaStyle.roundedOutline(context, bx, by, bw, bh, RADIUS, border, true, true);

        // 4. 居中文字
        Font font = Minecraft.getInstance().font;
        String text = trimLabel(font, getMessage().getString(), Math.max(8, bw - 10));
        int textColor = this.active
                ? VanillaStyle.withAlpha(p.textPrimary(), this.alpha)
                : VanillaStyle.withAlpha(p.btnDisabledText(), this.alpha);
        int tx = bx + (bw - font.width(text)) / 2;
        int ty = by + (bh - font.lineHeight) / 2;
        context.text(font, text, tx, ty, textColor, p.textShadow());

        this.handleCursor(context);
    }

    @Override
    protected void updateMessage() {
        Component valueText = Component.literal(format(currentValue()))
                .append(suffix == null ? Component.empty() : suffix);
        if (valueOnly) {
            setMessage(valueText);
            return;
        }
        if (labelKey == null) {
            setMessage(Component.empty());
            return;
        }
        setMessage(Component.translatable("vmfashion.gui.settings.slider",
                Component.translatable(labelKey), valueText));
    }

    @Override
    protected void applyValue() {
        updateMessage();
        if (onChange != null) {
            onChange.accept(currentValue());
        }
    }

    private String format(double value) {
        if (decimals <= 0) {
            return String.valueOf(Math.round(value));
        }
        return String.format(Locale.ROOT, "%." + decimals + "f", value);
    }

    private static double toSliderValue(double initial, double min, double max) {
        if (!(max > min) || !Double.isFinite(initial)) {
            return 0.0;
        }
        double clamped = Math.max(min, Math.min(max, initial));
        return (clamped - min) / (max - min);
    }

    private static String trimLabel(Font font, String raw, int maxW) {
        if (raw == null || raw.isEmpty() || font.width(raw) <= maxW) {
            return raw == null ? "" : raw;
        }
        String ell = "...";
        int ellW = font.width(ell);
        if (maxW <= ellW) {
            return font.plainSubstrByWidth(raw, maxW);
        }
        return font.plainSubstrByWidth(raw, maxW - ellW) + ell;
    }
}
