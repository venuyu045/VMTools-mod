package com.venus.tools.common.gui;

import com.venus.tools.common.gui.component.ThemedButton;
import com.venus.tools.common.gui.component.ToastWidget;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.List;

/**
 * 通用确认对话框
 */
public class ConfirmScreen extends Screen {

    private static final int PANEL_WIDTH = 220;
    private static final int PANEL_HEIGHT = 100;

    // 配色统一走 ToolsConfig.UI 的原版色板（与衣柜界面同一套，避免两块界面风格漂移）
    private static final int HEADER_HEIGHT = 26;

    private final Screen parent;
    private final Component title;
    private final Component message;
    private final Component confirmText;
    private final Runnable onConfirm;
    private final Runnable onCancel;

    public ConfirmScreen(Screen parent, Component title, Component message, Component confirmText,
                         Runnable onConfirm, Runnable onCancel) {
        super(title);
        this.parent = parent;
        this.title = title;
        this.message = message;
        this.confirmText = confirmText;
        this.onConfirm = onConfirm;
        this.onCancel = onCancel;
    }

    /**
     * 创建删除确认对话框（文案走语言文件 {@code vmtools.gui.*}）。
     */
    public static ConfirmScreen createDeleteConfirm(Screen parent, Component itemName, Runnable onConfirm) {
        return new ConfirmScreen(
                parent,
                Component.translatable("vmtools.gui.confirm_delete_title"),
                Component.translatable("vmtools.gui.confirm_delete_message", itemName),
                Component.translatable("vmtools.gui.delete"),
                onConfirm,
                () -> {}
        );
    }

    private int panelWidth() {
        return Math.min(280, Math.max(160, this.width - 16));
    }

    private int panelHeight(List<FormattedCharSequence> lines) {
        int lineCount = Math.max(1, lines == null ? 1 : lines.size());
        int needed = HEADER_HEIGHT + 16 + lineCount * (this.font.lineHeight + 2) + 36;
        return Math.min(this.height - 12, Math.max(PANEL_HEIGHT, needed));
    }

    @Override
    protected void init() {
        int pw = panelWidth();
        List<FormattedCharSequence> lines = this.font.split(message, Math.max(80, pw - 24));
        int ph = panelHeight(lines);
        int panelX = Math.max(4, (this.width - pw) / 2);
        int panelY = Math.max(4, (this.height - ph) / 2);

        int buttonY = panelY + ph - 28;
        int buttonWidth = Math.min(82, (pw - 28) / 2);

        // 确认按钮
        this.addRenderableWidget(ThemedButton.create(
                confirmText,
                button -> {
                    if (onConfirm != null) onConfirm.run();
                    returnToParent();
                },
                panelX + pw / 2 - buttonWidth - 6, buttonY, buttonWidth, 20).withAccented(true));

        // 取消按钮
        this.addRenderableWidget(ThemedButton.create(
                Component.translatable("vmtools.gui.cancel"),
                button -> onClose(),
                panelX + pw / 2 + 6, buttonY, buttonWidth, 20));
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.isEscape()) {
            onClose();
            return true;
        }
        if (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER) {
            if (onConfirm != null) onConfirm.run();
            returnToParent();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        context.fill(0, 0, this.width, this.height, VanillaStyle.overlayColor());

        int pw = panelWidth();
        List<FormattedCharSequence> lines = this.font.split(message, Math.max(80, pw - 24));
        int ph = panelHeight(lines);
        int panelX = Math.max(4, (this.width - pw) / 2);
        int panelY = Math.max(4, (this.height - ph) / 2);
        int panelCenterX = panelX + pw / 2;

        // 容器面板 + 渐变头带
        VanillaStyle.panel(context, panelX, panelY, pw, ph, 1.0f);
        VanillaStyle.headerBanner(context, panelX, panelY, pw, HEADER_HEIGHT, 1.0f);
        VanillaStyle.drawCenteredText(context, this.font, title, panelCenterX,
                panelY + (HEADER_HEIGHT - this.font.lineHeight) / 2, VanillaStyle.textColor());

        // 自动换行消息
        int msgY = panelY + HEADER_HEIGHT + 12;
        int lineStep = this.font.lineHeight + 2;
        int msgColor = VanillaStyle.textColor();
        for (FormattedCharSequence line : lines) {
            int lw = this.font.width(line);
            context.text(this.font, line, panelCenterX - lw / 2, msgY, msgColor, VanillaStyle.palette().textShadow());
            msgY += lineStep;
        }

        super.extractRenderState(context, mouseX, mouseY, delta);

        // 全局 Toast 提示（保存/删除/校验失败的反馈）
        ToastWidget.render(context);
    }

    private void returnToParent() {
        if (this.minecraft != null) {
            this.minecraft.gui.setScreen(parent);
        }
    }

    @Override
    public void onClose() {
        if (onCancel != null) onCancel.run();
        returnToParent();
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean isInGameUi() {
        return this.minecraft != null && this.minecraft.level != null;
    }
}
