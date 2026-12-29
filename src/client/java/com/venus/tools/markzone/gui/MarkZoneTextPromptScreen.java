package com.venus.tools.markzone.gui;

import com.venus.tools.common.gui.NineSliceRenderer;
import com.venus.tools.common.gui.VanillaStyle;
import com.venus.tools.common.gui.component.ThemedButton;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

import java.util.function.Consumer;

/**
 * 「标记区」模块用的通用单行文本输入弹窗（改房间密码等）。
 *
 * <p>不读密码回显（EditBox 是明文，与 Minecraft 原版命令输入一致），只用于房间改密。
 */
public final class MarkZoneTextPromptScreen extends Screen {

    private static final int PAD = 10;
    private static final int HEADER_H = 24;
    private static final int PANEL_W = 320;
    private static final int PANEL_H = 116;

    private final Screen parent;
    private final String hintText;
    private final int maxLength;
    private final Consumer<String> onConfirm;
    private final String initial;

    private EditBox box;
    private String draft;
    private int panelX;
    private int panelY;

    public MarkZoneTextPromptScreen(Screen parent, String title, String hintText,
                                    String initial, int maxLength, Consumer<String> onConfirm) {
        super(Component.literal(title == null ? "输入" : title));
        this.parent = parent;
        this.hintText = hintText == null ? "" : hintText;
        this.initial = initial == null ? "" : initial;
        this.maxLength = Math.max(1, maxLength);
        this.onConfirm = onConfirm;
        this.draft = this.initial;
    }

    @Override
    protected void init() {
        this.clearWidgets();
        this.panelX = Math.max(4, (this.width - PANEL_W) / 2);
        this.panelY = Math.max(4, (this.height - PANEL_H) / 2);

        int fieldX = panelX + PAD;
        int fieldW = PANEL_W - PAD * 2;
        int fieldY = panelY + HEADER_H + 10;
        this.box = new EditBox(this.font, fieldX, fieldY, fieldW, 18, Component.literal(this.hintText));
        this.box.setMaxLength(this.maxLength);
        this.box.setValue(this.draft == null ? "" : this.draft);
        this.box.setResponder(v -> this.draft = v == null ? "" : v);
        this.addRenderableWidget(this.box);

        int btnY = panelY + PANEL_H - 28;
        this.addRenderableWidget(ThemedButton.create(Component.literal("确定"),
                b -> confirm(), panelX + PANEL_W / 2 - 84, btnY, 78, 20).withAccented(true));
        this.addRenderableWidget(ThemedButton.create(Component.literal("取消"),
                b -> onClose(), panelX + PANEL_W / 2 + 6, btnY, 78, 20));
    }

    private void confirm() {
        if (onConfirm != null) {
            onConfirm.accept(draft == null ? "" : draft.trim());
        }
        onClose();
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.isEscape()) {
            onClose();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        context.fill(0, 0, this.width, this.height, VanillaStyle.overlayColor());
        NineSliceRenderer.drawPanel(context, panelX, panelY, PANEL_W, PANEL_H, 1.0f);
        NineSliceRenderer.drawHeader(context, panelX, panelY, PANEL_W, HEADER_H, 1.0f);
        VanillaStyle.drawCenteredText(context, this.font, this.title, panelX + PANEL_W / 2,
                panelY + (HEADER_H - this.font.lineHeight) / 2, VanillaStyle.textColor());
        if (!hintText.isEmpty()) {
            VanillaStyle.drawText(context, this.font, hintText, panelX + PAD,
                    panelY + HEADER_H + 2, VanillaStyle.mutedTextColor());
        }
        super.extractRenderState(context, mouseX, mouseY, delta);
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) {
            this.minecraft.gui.setScreen(parent);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
