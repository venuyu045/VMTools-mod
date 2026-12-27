package com.venus.tools.common.gui;

import com.venus.tools.common.gui.component.ThemedButton;
import com.venus.tools.common.gui.component.ToastWidget;
import com.venus.tools.common.keybind.KeyBindingNote;
import com.venus.tools.common.keybind.KeymapNoteStore;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * 键位自定义备忘新增 / 编辑弹窗（支持修饰键组合、分类标签与颜色标记）。
 */
public final class KeymapNoteEditScreen extends Screen {

    private static final int LEFT_BUTTON = 1;
    private static final int PANEL_W = 320;
    private static final int PANEL_H = 236;
    private static final int HEADER_H = 24;
    private static final int PAD = 12;

    private static final int[] PRESET_COLORS = {
            0xFF34D399, // 翡翠绿
            0xFF38BDF8, // 冰川蓝
            0xFFA78BFA, // 紫晶紫
            0xFFF59E0B, // 琥珀金
            0xFFFB7185, // 珊瑚红
            0xFF2DD4BF, // 青碧
            0xFFFACC15, // 亮黄
            0xFF94A3B8  // 石板灰
    };

    private final Screen parent;
    private final String keyId;
    private final String keyDisplayName;
    private final KeyBindingNote editingNote;
    private final Runnable onSaved;

    private boolean modCtrl;
    private boolean modAlt;
    private boolean modShift;
    private int selectedColor;

    private String draftTitle = "";
    private String draftTag = "";
    private String draftDesc = "";

    private EditBox titleBox;
    private EditBox tagBox;
    private EditBox descBox;

    private int panelW = PANEL_W;
    private int panelH = PANEL_H;
    private int panelX;
    private int panelY;
    private int colorRowY;
    private int colorStartX;

    public KeymapNoteEditScreen(Screen parent, String keyId, String keyDisplayName,
                                KeyBindingNote editingNote, Runnable onSaved) {
        super(Component.literal(editingNote == null ? "新增键位备忘" : "编辑键位备忘"));
        this.parent = parent;
        this.keyId = keyId;
        this.keyDisplayName = keyDisplayName == null ? keyId : keyDisplayName;
        this.editingNote = editingNote;
        this.onSaved = onSaved;

        if (editingNote != null) {
            this.modCtrl = editingNote.hasCtrl();
            this.modAlt = editingNote.hasAlt();
            this.modShift = editingNote.hasShift();
            this.selectedColor = editingNote.colorHex();
            this.draftTitle = editingNote.customTitle();
            this.draftTag = editingNote.categoryTag();
            this.draftDesc = editingNote.description();
        } else {
            this.selectedColor = PRESET_COLORS[0];
        }
    }

    @Override
    protected void init() {
        int focusedField = (titleBox != null && titleBox.isFocused()) ? 1
                : (tagBox != null && tagBox.isFocused()) ? 2
                : (descBox != null && descBox.isFocused()) ? 3 : 0;
        this.clearWidgets();
        this.panelW = Math.min(PANEL_W, Math.max(180, this.width - 12));
        this.panelH = Math.min(PANEL_H, Math.max(160, this.height - 12));
        this.panelX = Math.max(2, (this.width - panelW) / 2);
        this.panelY = Math.max(2, (this.height - panelH) / 2);

        int innerW = panelW - PAD * 2;
        int y = panelY + HEADER_H + 24;

        // 1) 修饰键多选切换按钮
        int modW = (innerW - 8) / 3;
        this.addRenderableWidget(ThemedButton.create(
                Component.literal((modCtrl ? "✓ " : "") + "Ctrl"),
                b -> {
                    modCtrl = !modCtrl;
                    rebuildWidgets();
                },
                panelX + PAD, y, modW, 18).withAccented(modCtrl));
        this.addRenderableWidget(ThemedButton.create(
                Component.literal((modAlt ? "✓ " : "") + "Alt"),
                b -> {
                    modAlt = !modAlt;
                    rebuildWidgets();
                },
                panelX + PAD + modW + 4, y, modW, 18).withAccented(modAlt));
        this.addRenderableWidget(ThemedButton.create(
                Component.literal((modShift ? "✓ " : "") + "Shift"),
                b -> {
                    modShift = !modShift;
                    rebuildWidgets();
                },
                panelX + PAD + (modW + 4) * 2, y, modW, 18).withAccented(modShift));
        y += 28;

        // 2) 标题输入
        int labelColW = 54;
        int fieldX = panelX + PAD + labelColW;
        int fieldW = Math.max(60, innerW - labelColW);

        this.titleBox = new EditBox(this.font, fieldX, y, fieldW, 18, Component.literal("标题"));
        this.titleBox.setMaxLength(48);
        this.titleBox.setHint(Component.literal("如：灵魂出窍 / 一键整理")
                .withStyle(s -> s.withColor(0xFF9E9E9E)));
        this.titleBox.setValue(draftTitle);
        this.titleBox.setResponder(v -> draftTitle = v == null ? "" : v);
        this.addRenderableWidget(this.titleBox);
        y += 24;

        // 3) 分类标签输入
        this.tagBox = new EditBox(this.font, fieldX, y, fieldW, 18, Component.literal("标签"));
        this.tagBox.setMaxLength(24);
        this.tagBox.setHint(Component.literal("如：Tweakeroo / 建筑 / 常用")
                .withStyle(s -> s.withColor(0xFF9E9E9E)));
        this.tagBox.setValue(draftTag);
        this.tagBox.setResponder(v -> draftTag = v == null ? "" : v);
        this.addRenderableWidget(this.tagBox);
        y += 24;

        // 4) 描述输入
        this.descBox = new EditBox(this.font, fieldX, y, fieldW, 18, Component.literal("描述"));
        this.descBox.setMaxLength(160);
        this.descBox.setHint(Component.literal("详细用途说明（可选）")
                .withStyle(s -> s.withColor(0xFF9E9E9E)));
        this.descBox.setValue(draftDesc);
        this.descBox.setResponder(v -> draftDesc = v == null ? "" : v);
        this.addRenderableWidget(this.descBox);
        y += 28;

        // 5) 颜色选择行位置
        this.colorRowY = y;
        this.colorStartX = fieldX;

        if (focusedField == 1) {
            this.setFocused(titleBox);
            titleBox.setFocused(true);
        } else if (focusedField == 2) {
            this.setFocused(tagBox);
            tagBox.setFocused(true);
        } else if (focusedField == 3) {
            this.setFocused(descBox);
            descBox.setFocused(true);
        }

        // 6) 底部按钮
        int btnY = panelY + panelH - 28;
        int btnW = Math.min(90, (panelW - 28) / 2);
        this.addRenderableWidget(ThemedButton.create(Component.literal("保存备忘"), b -> save(),
                panelX + panelW / 2 - btnW - 6, btnY, btnW, 20).withAccented(true));
        this.addRenderableWidget(ThemedButton.create(Component.literal("取消"), b -> onClose(),
                panelX + panelW / 2 + 6, btnY, btnW, 20));
    }

    private void save() {
        String title = draftTitle == null ? "" : draftTitle.trim();
        if (title.isEmpty()) {
            ToastWidget.showWarning("请填写备忘标题");
            return;
        }
        String modifiers = KeyBindingNote.buildModifiers(modCtrl, modAlt, modShift);
        KeyBindingNote note = new KeyBindingNote(keyId, modifiers, title, draftDesc, draftTag, selectedColor);
        KeymapNoteStore store = KeymapNoteStore.getInstance();
        boolean ok = editingNote == null
                ? store.addNote(note)
                : store.updateNote(editingNote, note);
        if (ok) {
            ToastWidget.showSuccess("已保存键位备忘");
            if (onSaved != null) {
                onSaved.run();
            }
            onClose();
        } else {
            ToastWidget.showError("保存键位备忘失败");
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == LEFT_BUTTON) {
            double mx = event.x();
            double my = event.y();
            for (int i = 0; i < PRESET_COLORS.length; i++) {
                int cx = colorStartX + i * 20;
                int cy = colorRowY;
                if (mx >= cx && mx <= cx + 16 && my >= cy && my <= cy + 16) {
                    selectedColor = PRESET_COLORS[i];
                    return true;
                }
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.isEscape()) {
            onClose();
            return true;
        }
        if (event.key() == com.mojang.blaze3d.platform.InputConstants.KEY_RETURN
                || event.key() == com.mojang.blaze3d.platform.InputConstants.KEY_NUMPADENTER) {
            save();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        context.fill(0, 0, this.width, this.height, VanillaStyle.overlayColor());
        NineSliceRenderer.drawPanel(context, panelX, panelY, panelW, panelH, 1.0f);
        NineSliceRenderer.drawHeader(context, panelX, panelY, panelW, HEADER_H, 1.0f);

        VanillaStyle.drawCenteredText(context, this.font, this.title, panelX + panelW / 2,
                panelY + (HEADER_H - this.font.lineHeight) / 2, VanillaStyle.textColor());

        String combo = new KeyBindingNote(keyId, KeyBindingNote.buildModifiers(modCtrl, modAlt, modShift),
                "", "", "", selectedColor).formatCombo(keyDisplayName);
        VanillaStyle.drawText(context, this.font, "组合键：" + combo,
                panelX + PAD, panelY + HEADER_H + 8, VanillaStyle.accentColor());

        int labelX = panelX + PAD;
        int rowStartY = panelY + HEADER_H + 52;
        VanillaStyle.drawText(context, this.font, "功能标题：", labelX, rowStartY + 5, VanillaStyle.textColor());
        VanillaStyle.drawText(context, this.font, "来源标签：", labelX, rowStartY + 29, VanillaStyle.textColor());
        VanillaStyle.drawText(context, this.font, "详细备注：", labelX, rowStartY + 53, VanillaStyle.textColor());
        VanillaStyle.drawText(context, this.font, "标记颜色：", labelX, colorRowY + 4, VanillaStyle.textColor());

        for (int i = 0; i < PRESET_COLORS.length; i++) {
            int cx = colorStartX + i * 20;
            int cy = colorRowY;
            VanillaStyle.colorBadge(context, cx, cy, 16, PRESET_COLORS[i], 1.0f);
            if ((selectedColor & 0xFFFFFF) == (PRESET_COLORS[i] & 0xFFFFFF)) {
                VanillaStyle.cardOutline(context, cx - 1, cy - 1, 18, 18, VanillaStyle.textColor());
            }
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
