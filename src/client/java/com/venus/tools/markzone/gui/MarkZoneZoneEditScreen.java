package com.venus.tools.markzone.gui;

import com.venus.tools.common.gui.NineSliceRenderer;
import com.venus.tools.common.gui.VanillaStyle;
import com.venus.tools.common.gui.component.ThemedButton;
import com.venus.tools.common.gui.component.ToastWidget;
import com.venus.tools.markzone.MarkZone;
import com.venus.tools.markzone.MarkZoneCoords;
import com.venus.tools.markzone.MarkZoneScopeMode;
import com.venus.tools.markzone.MarkZoneStore;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * 「单机」标记区的新建 / 编辑界面。
 *
 * <p>字段：名称、维度、RADIUS/BOX、pos1 / pos2 / radius、颜色、启用。
 * 保存走 {@link MarkZoneStore#createZone(MarkZone)} / {@link MarkZoneStore#updateZone(String, MarkZone)}。
 */
public final class MarkZoneZoneEditScreen extends Screen {

    private static final int PAD = 10;
    private static final int HEADER_H = 24;
    private static final int PANEL_W = 360;
    private static final int PANEL_H = 322;

    /** 预设颜色（0xAARRGGBB）。 */
    static final int[] PRESET_COLORS = {
            0xFFFFAA00, 0xFF34D399, 0xFF38BDF8, 0xFFA78BFA,
            0xFFF59E0B, 0xFFFB7185, 0xFF2DD4BF, 0xFF94A3B8
    };

    private final Screen parent;
    private final MarkZoneStore store;
    private final String editingId;

    private String draftName;
    private String draftDimension;
    private MarkZoneScopeMode draftMode;
    private String draftPos1;
    private String draftPos2;
    private String draftRadius;
    private int draftColor;
    private boolean draftEnabled;

    private EditBox nameBox;
    private EditBox dimensionBox;
    private EditBox pos1Box;
    private EditBox pos2Box;
    private EditBox radiusBox;
    private ThemedButton modeButton;
    private ThemedButton enabledButton;

    private int panelX;
    private int panelY;
    private int colorStartX;
    private int colorRowY;

    public MarkZoneZoneEditScreen(Screen parent, MarkZoneStore store, MarkZone editing) {
        super(Component.literal(editing == null ? "新建标记区" : "编辑标记区"));
        this.parent = parent;
        this.store = store;
        this.editingId = editing == null ? null : editing.getId();
        if (editing == null) {
            this.draftName = "";
            this.draftDimension = MarkZone.DEFAULT_DIMENSION;
            this.draftMode = MarkZoneScopeMode.BOX;
            this.draftPos1 = "0,64,0";
            this.draftPos2 = "0,66,0";
            this.draftRadius = String.valueOf(MarkZone.DEFAULT_RADIUS);
            this.draftColor = MarkZone.DEFAULT_COLOR;
            this.draftEnabled = true;
        } else {
            this.draftName = editing.getName();
            this.draftDimension = editing.getDimension();
            this.draftMode = editing.getScopeMode();
            this.draftPos1 = editing.pos1String();
            this.draftPos2 = editing.pos2String();
            this.draftRadius = String.valueOf(editing.getRadius());
            this.draftColor = editing.getColor();
            this.draftEnabled = editing.isEnabled();
        }
    }

    @Override
    protected void init() {
        this.clearWidgets();
        this.panelX = Math.max(4, (this.width - PANEL_W) / 2);
        this.panelY = Math.max(4, (this.height - PANEL_H) / 2);

        int labelX = panelX + PAD;
        int fieldX = panelX + PAD + 46;
        int fieldW = PANEL_W - PAD * 2 - 46;
        int y = panelY + HEADER_H + 8;

        this.nameBox = new EditBox(this.font, fieldX, y, fieldW, 18, Component.literal("名称"));
        this.nameBox.setMaxLength(64);
        this.nameBox.setValue(draftName);
        this.nameBox.setResponder(v -> draftName = v == null ? "" : v);
        this.addRenderableWidget(this.nameBox);
        y += 26;

        this.dimensionBox = new EditBox(this.font, fieldX, y, fieldW, 18, Component.literal("维度"));
        this.dimensionBox.setMaxLength(128);
        this.dimensionBox.setValue(draftDimension);
        this.dimensionBox.setResponder(v -> draftDimension = v == null ? "" : v);
        this.addRenderableWidget(this.dimensionBox);
        y += 26;

        this.modeButton = ThemedButton.create(
                Component.literal("范围模式：" + draftMode.displayName()),
                b -> {
                    draftMode = draftMode.next();
                    b.setMessage(Component.literal("范围模式：" + draftMode.displayName()));
                },
                fieldX, y, 160, 18).withAccented(true);
        this.addRenderableWidget(this.modeButton);
        y += 26;

        this.pos1Box = new EditBox(this.font, fieldX, y, fieldW, 18, Component.literal("pos1"));
        this.pos1Box.setMaxLength(64);
        this.pos1Box.setValue(draftPos1);
        this.pos1Box.setResponder(v -> draftPos1 = v == null ? "" : v);
        this.addRenderableWidget(this.pos1Box);
        y += 26;

        this.pos2Box = new EditBox(this.font, fieldX, y, fieldW, 18, Component.literal("pos2"));
        this.pos2Box.setMaxLength(64);
        this.pos2Box.setValue(draftPos2);
        this.pos2Box.setResponder(v -> draftPos2 = v == null ? "" : v);
        this.addRenderableWidget(this.pos2Box);
        y += 26;

        this.radiusBox = new EditBox(this.font, fieldX, y, 90, 18, Component.literal("半径"));
        this.radiusBox.setMaxLength(8);
        this.radiusBox.setValue(draftRadius);
        this.radiusBox.setResponder(v -> draftRadius = v == null ? "" : v);
        this.addRenderableWidget(this.radiusBox);
        y += 26;

        this.colorRowY = y;
        this.colorStartX = fieldX;
        y += 24;

        this.enabledButton = ThemedButton.create(
                Component.literal(draftEnabled ? "已启用" : "已停用"),
                b -> {
                    draftEnabled = !draftEnabled;
                    b.setMessage(Component.literal(draftEnabled ? "已启用" : "已停用"));
                    if (b instanceof ThemedButton tb) {
                        tb.withToggleState(draftEnabled);
                    }
                },
                fieldX, y, 90, 18).withToggleState(draftEnabled);
        this.addRenderableWidget(this.enabledButton);

        int btnY = panelY + PANEL_H - 28;
        this.addRenderableWidget(ThemedButton.create(Component.literal("保存"),
                b -> save(), panelX + PANEL_W / 2 - 84, btnY, 78, 20).withAccented(true));
        this.addRenderableWidget(ThemedButton.create(Component.literal("取消"),
                b -> onClose(), panelX + PANEL_W / 2 + 6, btnY, 78, 20));
    }

    private void save() {
        String name = draftName == null ? "" : draftName.trim();
        if (name.isEmpty()) {
            ToastWidget.showWarning("请填写标记区名称");
            return;
        }
        String dimension = draftDimension == null ? "" : draftDimension.trim();
        if (dimension.isEmpty()) {
            dimension = MarkZone.DEFAULT_DIMENSION;
        }
        int[] p1 = MarkZoneCoords.parse(draftPos1);
        if (p1 == null) {
            ToastWidget.showWarning("pos1 坐标格式应为 x,y,z（整数）");
            return;
        }
        int[] p2 = MarkZoneCoords.parse(draftPos2);
        if (draftMode == MarkZoneScopeMode.BOX && p2 == null) {
            ToastWidget.showWarning("BOX 模式的 pos2 坐标格式应为 x,y,z（整数）");
            return;
        }
        int radius = MarkZone.DEFAULT_RADIUS;
        try {
            radius = Integer.parseInt(draftRadius == null ? "" : draftRadius.trim());
        } catch (NumberFormatException e) {
            ToastWidget.showWarning("半径应为非负整数");
            return;
        }
        if (radius < 0 || radius > 1_000_000) {
            ToastWidget.showWarning("半径需在 0 ~ 1000000 之间");
            return;
        }

        MarkZone draft = new MarkZone(name);
        draft.setDimension(dimension);
        draft.setScopeMode(draftMode);
        draft.setPos1X(p1[0]);
        draft.setPos1Y(p1[1]);
        draft.setPos1Z(p1[2]);
        if (p2 != null) {
            draft.setPos2X(p2[0]);
            draft.setPos2Y(p2[1]);
            draft.setPos2Z(p2[2]);
        }
        draft.setRadius(radius);
        draft.setColor(draftColor);
        draft.setEnabled(draftEnabled);

        boolean ok;
        if (editingId == null) {
            ok = store.createZone(draft) != null;
        } else {
            ok = store.updateZone(editingId, draft);
        }
        if (ok) {
            ToastWidget.showSuccess(editingId == null ? "已新建标记区" : "已保存标记区");
            onClose();
        } else {
            ToastWidget.showError("保存标记区失败（标记区可能已被删除）");
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == 0) {
            double mx = event.x();
            double my = event.y();
            for (int i = 0; i < PRESET_COLORS.length; i++) {
                int cx = colorStartX + i * 20;
                if (mx >= cx && mx <= cx + 16 && my >= colorRowY && my <= colorRowY + 16) {
                    draftColor = PRESET_COLORS[i];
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
        return super.keyPressed(event);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        context.fill(0, 0, this.width, this.height, VanillaStyle.overlayColor());
        NineSliceRenderer.drawPanel(context, panelX, panelY, PANEL_W, PANEL_H, 1.0f);
        NineSliceRenderer.drawHeader(context, panelX, panelY, PANEL_W, HEADER_H, 1.0f);
        VanillaStyle.drawCenteredText(context, this.font, this.title, panelX + PANEL_W / 2,
                panelY + (HEADER_H - this.font.lineHeight) / 2, VanillaStyle.textColor());

        int labelX = panelX + PAD;
        int y = panelY + HEADER_H + 8;
        VanillaStyle.drawText(context, this.font, "名称", labelX, y + 5, VanillaStyle.textColor());
        y += 26;
        VanillaStyle.drawText(context, this.font, "维度", labelX, y + 5, VanillaStyle.textColor());
        y += 26;
        VanillaStyle.drawText(context, this.font, "范围", labelX, y + 5, VanillaStyle.textColor());
        y += 26;
        VanillaStyle.drawText(context, this.font, "pos1", labelX, y + 5, VanillaStyle.textColor());
        y += 26;
        VanillaStyle.drawText(context, this.font, "pos2", labelX, y + 5, VanillaStyle.textColor());
        y += 26;
        VanillaStyle.drawText(context, this.font, "半径", labelX, y + 5, VanillaStyle.textColor());
        VanillaStyle.drawText(context, this.font, "（RADIUS 用，pos1 为球心）", fieldX(0) + 96, y + 5,
                VanillaStyle.mutedTextColor());
        y += 26;
        VanillaStyle.drawText(context, this.font, "颜色", labelX, colorRowY + 4, VanillaStyle.textColor());
        for (int i = 0; i < PRESET_COLORS.length; i++) {
            int cx = colorStartX + i * 20;
            VanillaStyle.colorBadge(context, cx, colorRowY, 16, PRESET_COLORS[i], 1.0f);
            if ((draftColor & 0xFFFFFF) == (PRESET_COLORS[i] & 0xFFFFFF)) {
                VanillaStyle.cardOutline(context, cx - 1, colorRowY - 1, 18, 18, VanillaStyle.textColor());
            }
        }
        VanillaStyle.drawText(context, this.font, "启用", labelX, colorRowY + 24 + 5, VanillaStyle.textColor());

        super.extractRenderState(context, mouseX, mouseY, delta);
        ToastWidget.render(context, this.width, this.height);
    }

    private int fieldX(int add) {
        return panelX + PAD + 46 + add;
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
