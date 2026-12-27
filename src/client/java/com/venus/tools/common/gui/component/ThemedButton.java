package com.venus.tools.common.gui.component;

import com.venus.tools.common.gui.BlockThemeAssets;
import com.venus.tools.common.gui.BlockThemeRenderer;
import com.venus.tools.common.gui.ThemePalette;
import com.venus.tools.common.gui.VanillaStyle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/**
 * 全模组方块材质主题自适应按钮（橡木 / 深板岩 / 地狱岩 / 末地石）。
 */
public class ThemedButton extends Button.Plain {

    private boolean hasSwatch = false;
    private int swatchPrimary;
    private int swatchSecondary;
    private boolean accented = false;
    private boolean danger = false;
    private boolean tabStyle = false;
    private Boolean toggleState = null;

    public ThemedButton(int x, int y, int width, int height, Component message, OnPress onPress) {
        super(x, y, width, height, message, onPress, DEFAULT_NARRATION);
    }

    public static ThemedButton create(Component message, OnPress onPress, int x, int y, int width, int height) {
        return new ThemedButton(x, y, width, height, message, onPress);
    }

    /** 给按钮左侧加上双色主题徽标。 */
    public ThemedButton withSwatch(int primary, int secondary) {
        this.hasSwatch = true;
        this.swatchPrimary = primary;
        this.swatchSecondary = secondary;
        return this;
    }

    /** 标记为主强调按钮。 */
    public ThemedButton withAccented(boolean accented) {
        this.accented = accented;
        return this;
    }

    /** 标记为危险/解绑按钮。 */
    public ThemedButton withDanger(boolean danger) {
        this.danger = danger;
        return this;
    }

    /** 标记为顶部/侧栏分类页签按钮（选中态为内页材质 + 宝石角标）。 */
    public ThemedButton withTabStyle(boolean tabStyle) {
        this.tabStyle = tabStyle;
        return this;
    }

    /** 标记为布尔开关按钮（渲染为宝石双态条）。 */
    public ThemedButton withToggleState(Boolean toggleState) {
        this.toggleState = toggleState;
        return this;
    }

    @Override
    protected void extractContents(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        ThemePalette p = VanillaStyle.palette();
        BlockThemeAssets.BlockThemeStyle s = BlockThemeRenderer.style();
        int bx = getX();
        int by = getY();
        int bw = getWidth();
        int bh = getHeight();
        boolean hovered = this.active && isMouseOver(mouseX, mouseY);

        if (tabStyle) {
            BlockThemeRenderer.drawTab(context, bx, by, bw, bh, accented, hovered, this.alpha);
        } else {
            BlockThemeRenderer.drawButton(context, bx, by, bw, bh, hovered, accented, danger, this.active, toggleState, this.alpha);
        }

        int swatchOffset = drawOptionalSwatch(context, bx, by, bh);
        Font font = Minecraft.getInstance().font;
        int labelAvail = Math.max(8, bw - 10 - swatchOffset);
        String label = trimLabel(font, getMessage().getString(), labelAvail);
        int textAreaX = bx + swatchOffset;
        int textAreaW = bw - swatchOffset;
        int tx = textAreaX + (textAreaW - font.width(label)) / 2;
        int ty = by + (bh - font.lineHeight) / 2;

        int textColor;
        boolean shadow;
        if (!this.active) {
            textColor = VanillaStyle.withAlpha(p.btnDisabledText(), this.alpha);
            shadow = true;
        } else if (tabStyle && accented) {
            textColor = VanillaStyle.withAlpha(s.tabActiveText(), this.alpha);
            shadow = s.sheetTextShadow();
        } else if (toggleState != null || accented || danger) {
            textColor = VanillaStyle.withAlpha(0xFFFFFFFF, this.alpha);
            shadow = true;
        } else {
            textColor = VanillaStyle.withAlpha(p.textPrimary(), this.alpha);
            shadow = true;
        }
        context.text(font, label, tx, ty, textColor, shadow);
    }

    private int drawOptionalSwatch(GuiGraphicsExtractor context, int bx, int by, int bh) {
        if (!hasSwatch || bh < 12) {
            return 0;
        }
        int box = Math.min(10, Math.max(6, bh - 8));
        int sx = bx + 6;
        int sy = by + (bh - box) / 2;
        VanillaStyle.roundedFill(context, sx, sy, box, box, 1, VanillaStyle.withAlpha(0x55000000, this.alpha));
        int half = Math.max(1, (box - 2) / 2);
        context.fill(sx + 1, sy + 1, sx + 1 + half, sy + box - 1, VanillaStyle.withAlpha(swatchPrimary, this.alpha));
        context.fill(sx + 1 + half, sy + 1, sx + box - 1, sy + box - 1, VanillaStyle.withAlpha(swatchSecondary, this.alpha));
        return box + 4;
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
