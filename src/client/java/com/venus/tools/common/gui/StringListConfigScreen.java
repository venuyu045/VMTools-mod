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
        this.panelX = Math.max(4, (this.width - PANEL_W) / 2);
        this.panelY = Math.max(4, (this.height - PANEL_H) / 2);

        this.listX = panelX + PADDING;
        this.listY = panelY + HEADER_H + 34;
        this.listW = PANEL_W - PADDING * 2;
        this.listH = PANEL_H - HEADER_H - 76;

        // 顶部新增行
        int addBtnW = 54;
        int boxW = listW - addBtnW - 4;
        String prevInput = addBox != null ? addBox.getValue() : "";
        this.addBox = new EditBox(this.font, listX, panelY + HEADER_H + 8, boxW, 20, Component.literal("新增项"));
        this.addBox.setMaxLength(128);
        this.addBox.setHint(Component.literal("输入新条目后点击添加…").withStyle(s -> s.withColor(VanillaStyle.MUTED_COLOR)));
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
                }, listX + listW - 48, ry + 1, 44, 18));
            }
        }

        // 底部保存 / 取消
        int btnY = panelY + PANEL_H - 28;
        int btnW = 90;
        this.addRenderableWidget(ThemedButton.create(Component.literal("确定"), b -> {
            if (onConfirm != null) {
                onConfirm.accept(new ArrayList<>(items));
            }
            onClose();
        }, panelX + PANEL_W / 2 - btnW - 6, btnY, btnW, 20).withAccented(true));

        this.addRenderableWidget(ThemedButton.create(Component.literal("取消"), b -> onClose(),
                panelX + PANEL_W / 2 + 6, btnY, btnW, 20));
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
        if (!items.contains(text)) {
            items.add(text);
        }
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
        if (max <= 0) {
            return false;
        }
        int next = Math.max(0, Math.min(max, scroll - (int) Math.round(scrollY) * ROW_H));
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
        return super.keyPressed(event);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        context.fill(0, 0, this.width, this.height, VanillaStyle.overlayColor());
        NineSliceRenderer.drawPanel(context, panelX, panelY, PANEL_W, PANEL_H, 1.0f);
        NineSliceRenderer.drawHeader(context, panelX, panelY, PANEL_W, HEADER_H, 1.0f);
        VanillaStyle.drawCenteredText(context, this.font, entryTitle, panelX + PANEL_W / 2,
                panelY + (HEADER_H - this.font.lineHeight) / 2, VanillaStyle.textColor());

        NineSliceRenderer.drawSlot(context, listX, listY, listW, listH, 1.0f);
        context.enableScissor(listX + 2, listY + 2, listX + listW - 2, listY + listH - 2);
        try {
            if (items.isEmpty()) {
                VanillaStyle.drawCenteredText(context, this.font, "暂无列表条目",
                        listX + listW / 2, listY + listH / 2 - 4, VanillaStyle.mutedTextColor());
            } else {
                int visibleTop = listY + 3;
                for (int i = 0; i < items.size(); i++) {
                    int ry = visibleTop + i * ROW_H - scroll;
                    if (ry + ROW_H < listY || ry > listY + listH) {
                        continue;
                    }
                    boolean hovered = mouseX >= listX + 4 && mouseX <= listX + listW - 52
                            && mouseY >= ry && mouseY <= ry + 20;
                    VanillaStyle.listRow(context, listX + 2, ry, listW - 52, 20, hovered, false, 0);
                    String text = items.get(i);
                    int maxTextW = listW - 64;
                    if (this.font.width(text) > maxTextW) {
                        text = this.font.plainSubstrByWidth(text, Math.max(8, maxTextW - this.font.width("..."))) + "...";
                    }
                    VanillaStyle.drawText(context, this.font, text, listX + 8, ry + 6, VanillaStyle.textColor());
                }
            }
        } finally {
            context.disableScissor();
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
