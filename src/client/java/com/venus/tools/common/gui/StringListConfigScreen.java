package com.venus.tools.common.gui;

import com.venus.tools.common.gui.component.ThemedButton;
import com.venus.tools.common.gui.component.ToastWidget;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * 通用字符串列表配置编辑弹窗（供 {@link UnifiedConfigScreen} 的 {@code STRING_LIST} 条目使用）。
 */
public final class StringListConfigScreen extends Screen {

    private static final int PANEL_W = 340;
    private static final int PANEL_H = 246;
    private static final int HEADER_H = 24;
    private static final int PADDING = 10;
    private static final int ROW_H = 22;

    private final Screen parent;
    private final String entryTitle;
    private final List<String> items;
    private final Consumer<List<String>> onConfirm;

    private int panelW = PANEL_W;
    private int panelH = PANEL_H;
    private int panelX;
    private int panelY;
    private int listX;
    private int listY;
    private int listW;
    private int listH;
    private int scroll;
    private EditBox addBox;

    public StringListConfigScreen(Screen parent, String entryTitle, List<String> initial, Consumer<List<String>> onConfirm) {
        super(Component.literal(entryTitle == null ? "列表编辑" : entryTitle));
        this.parent = parent;
        this.entryTitle = entryTitle == null ? "列表编辑" : entryTitle;
        this.items = initial == null ? new ArrayList<>() : new ArrayList<>(initial);
        this.onConfirm = onConfirm;
    }

    @Override
    protected void init() {
        this.clearWidgets();
        this.panelW = Math.min(PANEL_W, Math.max(160, this.width - 12));
        this.panelH = Math.min(PANEL_H, Math.max(120, this.height - 12));
        this.panelX = Math.max(2, (this.width - panelW) / 2);
        this.panelY = Math.max(2, (this.height - panelH) / 2);

        this.listX = panelX + PADDING;
        this.listY = panelY + HEADER_H + 34;
        this.listW = panelW - PADDING * 2;
        this.listH = Math.max(24, panelH - HEADER_H - 72);

        // 顶部新增行
        int addBtnW = 54;
        int boxW = Math.max(60, listW - addBtnW - 4);
        String prevInput = addBox != null ? addBox.getValue() : "";
        this.addBox = new EditBox(this.font, listX, panelY + HEADER_H + 8, boxW, 20, Component.literal("新增项"));
        this.addBox.setMaxLength(128);
        this.addBox.setHint(Component.literal("输入新条目后按回车或点击添加…").withStyle(s -> s.withColor(0xFF9E9E9E)));
        this.addBox.setValue(prevInput);
        this.addRenderableWidget(this.addBox);

        this.addRenderableWidget(ThemedButton.create(Component.literal("添加"), b -> addCurrentInput(),
                listX + boxW + 4, panelY + HEADER_H + 8, addBtnW, 20).withAccented(true));

        // 列表可见删除按钮
        int maxScroll = maxScroll();
        this.scroll = Math.max(0, Math.min(this.scroll, maxScroll));
        int visibleTop = listY + 3;
        int visibleBottom = listY + listH - 3;
        for (int i = 0; i < items.size(); i++) {
            int ry = visibleTop + i * ROW_H - scroll;
            if (ry >= visibleTop && ry + 18 <= visibleBottom) {
                final int idx = i;
                this.addRenderableWidget(ThemedButton.create(Component.literal("移除"), b -> {
                    if (idx >= 0 && idx < items.size()) {
                        items.remove(idx);
                        rebuildWidgets();
                    }
                }, listX + listW - 52, ry + 1, 44, 18));
            }
        }

        // 底部保存 / 取消
        int btnY = panelY + panelH - 28;
        int btnW = Math.min(90, (panelW - 28) / 2);
        this.addRenderableWidget(ThemedButton.create(Component.literal("确定"), b -> {
            if (onConfirm != null) {
                onConfirm.accept(new ArrayList<>(items));
            }
            onClose();
        }, panelX + panelW / 2 - btnW - 6, btnY, btnW, 20).withAccented(true));

        this.addRenderableWidget(ThemedButton.create(Component.literal("取消"), b -> onClose(),
                panelX + panelW / 2 + 6, btnY, btnW, 20));
    }

    private void addCurrentInput() {
        if (addBox == null) {
            return;
        }
        String text = addBox.getValue().trim();
        if (text.isEmpty()) {
            ToastWidget.showWarning("条目内容不能为空");
            return;
        }
        if (items.contains(text)) {
            ToastWidget.showWarning("该条目已存在");
            return;
        }
        items.add(text);
        addBox.setValue("");
        this.scroll = maxScroll();
        rebuildWidgets();
    }

    private int maxScroll() {
        int contentH = items.size() * ROW_H;
        return Math.max(0, contentH - (listH - 6));
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (super.mouseScrolled(mouseX, mouseY, scrollX, scrollY)) {
            return true;
        }
        int max = maxScroll();
        if (max <= 0 || mouseX < listX || mouseX > listX + listW || mouseY < listY || mouseY > listY + listH) {
            return false;
        }
        int step = scrollY == 0 ? 0 : (int) Math.copySign(Math.max(1, Math.round(Math.abs(scrollY))), scrollY) * ROW_H;
        int next = Math.max(0, Math.min(max, scroll - step));
        if (next != scroll) {
            scroll = next;
            rebuildWidgets();
            return true;
        }
        return false;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.isEscape()) {
            onClose();
            return true;
        }
        if (addBox != null && addBox.isFocused()
                && (event.key() == com.mojang.blaze3d.platform.InputConstants.KEY_RETURN
                    || event.key() == com.mojang.blaze3d.platform.InputConstants.KEY_NUMPADENTER)) {
            addCurrentInput();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        context.fill(0, 0, this.width, this.height, VanillaStyle.overlayColor());
        NineSliceRenderer.drawPanel(context, panelX, panelY, panelW, panelH, 1.0f);
        NineSliceRenderer.drawHeader(context, panelX, panelY, panelW, HEADER_H, 1.0f);
        VanillaStyle.drawCenteredText(context, this.font, entryTitle, panelX + panelW / 2,
                panelY + (HEADER_H - this.font.lineHeight) / 2, VanillaStyle.textColor());

        NineSliceRenderer.drawSlot(context, listX, listY, listW, listH, 1.0f);
        context.enableScissor(listX + 2, listY + 2, listX + listW - 2, listY + listH - 2);
        try {
            if (items.isEmpty()) {
                VanillaStyle.drawCenteredText(context, this.font, "暂无列表条目",
                        listX + listW / 2, listY + listH / 2 - 4, VanillaStyle.mutedTextColor());
            } else {
                int visibleTop = listY + 3;
                int visibleBottom = listY + listH - 3;
                boolean inViewport = mouseX >= listX + 4 && mouseX <= listX + listW - 56
                        && mouseY >= visibleTop && mouseY <= visibleBottom;
                for (int i = 0; i < items.size(); i++) {
                    int ry = visibleTop + i * ROW_H - scroll;
                    if (ry + ROW_H < listY || ry > listY + listH) {
                        continue;
                    }
                    boolean hovered = inViewport && mouseY >= ry && mouseY <= ry + 20;
                    VanillaStyle.listRow(context, listX + 2, ry, listW - 56, 20, hovered, false, 0);
                    String text = items.get(i);
                    int maxTextW = listW - 68;
                    if (this.font.width(text) > maxTextW) {
                        text = this.font.plainSubstrByWidth(text, Math.max(8, maxTextW - this.font.width("..."))) + "...";
                    }
                    VanillaStyle.drawText(context, this.font, text, listX + 8, ry + 6, VanillaStyle.textColor());
                }
            }
        } finally {
            context.disableScissor();
        }
        int max = maxScroll();
        if (max > 0 && listH > 12) {
            int barX = listX + listW - 5;
            int trackY = listY + 3;
            int trackH = listH - 6;
            int thumbH = Math.min(trackH, Math.max(10, trackH * trackH / (trackH + max)));
            int thumbY = trackY + (trackH - thumbH) * scroll / max;
            VanillaStyle.roundedFill(context, barX, thumbY, 3, thumbH, 1, VanillaStyle.scrollbarColor());
        }

        super.extractRenderState(context, mouseX, mouseY, delta);
        ToastWidget.render(context);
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
