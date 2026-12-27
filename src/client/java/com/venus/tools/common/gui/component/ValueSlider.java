package com.venus.tools.common.gui.component;

import com.venus.tools.common.gui.BlockThemeRenderer;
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
 * 通用数值滑条（跟随当前方块材质主题渲染能量进度条与石块滑块）。
 */
public final class ValueSlider extends AbstractSliderButton {

    private final String labelKey;
    private final boolean valueOnly;
    private final double min;
    private final double max;
    private final double step;
    private final int decimals;
    private final Component suffix;
    private final DoubleConsumer onChange;

    public ValueSlider(int x, int y, int width, int height, String labelKey,
                       double min, double max, double initial, double step, int decimals,
                       Component suffix, DoubleConsumer onChange) {
        this(x, y, width, height, labelKey, false, min, max, initial, step, decimals, suffix, onChange);
    }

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
        int bx = getX();
        int by = getY();
        int bw = getWidth();
        int bh = getHeight();
        boolean hovered = this.active && (this.isHovered() || this.isFocused());

        BlockThemeRenderer.drawSlider(context, bx, by, bw, bh, this.value, hovered, this.active, this.alpha);
        Font font = Minecraft.getInstance().font;
        String text = trimLabel(font, getMessage().getString(), Math.max(8, bw - 10));
        int textColor = this.active
                ? VanillaStyle.withAlpha(0xFFFFFFFF, this.alpha)
                : VanillaStyle.withAlpha(p.btnDisabledText(), this.alpha);
        int tx = bx + (bw - font.width(text)) / 2;
        int ty = by + (bh - font.lineHeight) / 2;
        context.text(font, text, tx, ty, textColor, true);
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
