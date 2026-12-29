package com.venus.tools.markzone.gui;

import com.venus.tools.common.gui.NineSliceRenderer;
import com.venus.tools.common.gui.VanillaStyle;
import com.venus.tools.common.gui.component.ThemedButton;
import com.venus.tools.common.gui.component.ToastWidget;
import com.venus.tools.markzone.CoopRoomApi;
import com.venus.tools.markzone.CoopRoomModels;
import com.venus.tools.markzone.CoopRoomService;
import com.venus.tools.markzone.MarkZone;
import com.venus.tools.markzone.MarkZoneCoords;
import com.venus.tools.markzone.MarkZoneScopeMode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

/**
 * 「合作」模式下编辑「自己那一条」合作范围（每人每房只能 1 条）。
 *
 * <p>与单机编辑界面同构，但没有颜色 / 启用字段（合作范围颜色按 owner 归属自动分配）。
 * 保存：新建 → {@link CoopRoomService#createMyZone(CoopRoomModels.CoopZoneWrite)}；
 * 编辑 → {@link CoopRoomService#updateMyZone(String, CoopRoomModels.CoopZoneWrite)}。
 */
public final class MarkZoneCoopZoneEditScreen extends Screen {

    private static final int PAD = 10;
    private static final int HEADER_H = 24;
    private static final int PANEL_W = 360;
    private static final int PANEL_H = 296;

    private final Screen parent;
    private final CoopRoomService service;
    private final String editingZoneId;

    private String draftName;
    private String draftDimension;
    private MarkZoneScopeMode draftMode;
    private String draftPos1;
    private String draftPos2;
    private String draftRadius;

    private EditBox nameBox;
    private EditBox dimensionBox;
    private EditBox pos1Box;
    private EditBox pos2Box;
    private EditBox radiusBox;
    private ThemedButton modeButton;

    private int panelX;
    private int panelY;

    public MarkZoneCoopZoneEditScreen(Screen parent, CoopRoomService service,
                                      CoopRoomModels.CoopZone editing) {
        super(Component.literal(editing == null ? "新建合作范围" : "编辑合作范围"));
        this.parent = parent;
        this.service = service;
        this.editingZoneId = editing == null ? null : editing.getId();
        if (editing == null) {
            this.draftName = "";
            this.draftDimension = MarkZone.DEFAULT_DIMENSION;
            this.draftMode = MarkZoneScopeMode.BOX;
            this.draftPos1 = "0,64,0";
            this.draftPos2 = "0,66,0";
            this.draftRadius = String.valueOf(MarkZone.DEFAULT_RADIUS);
        } else {
            this.draftName = editing.getName();
            this.draftDimension = editing.getDimension();
            this.draftMode = editing.scopeModeEnum();
            this.draftPos1 = editing.getPos1() == null || editing.getPos1().isBlank() ? "0,64,0" : editing.getPos1();
            this.draftPos2 = editing.getPos2() == null || editing.getPos2().isBlank() ? "0,66,0" : editing.getPos2();
            this.draftRadius = String.valueOf(editing.getRadius() == null ? MarkZone.DEFAULT_RADIUS : editing.getRadius());
        }
    }

    @Override
    protected void init() {
        this.clearWidgets();
        this.panelX = Math.max(4, (this.width - PANEL_W) / 2);
        this.panelY = Math.max(4, (this.height - PANEL_H) / 2);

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

        this.modeButton = ThemedButton.create(Component.literal("范围模式：" + draftMode.displayName()),
                b -> {
                    draftMode = draftMode.next();
                    b.setMessage(Component.literal("范围模式：" + draftMode.displayName()));
                }, fieldX, y, 160, 18).withAccented(true);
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

        int btnY = panelY + PANEL_H - 28;
        this.addRenderableWidget(ThemedButton.create(Component.literal("保存"),
                b -> save(), panelX + PANEL_W / 2 - 84, btnY, 78, 20).withAccented(true));
        this.addRenderableWidget(ThemedButton.create(Component.literal("取消"),
                b -> onClose(), panelX + PANEL_W / 2 + 6, btnY, 78, 20));
    }

    private void save() {
        String name = draftName == null ? "" : draftName.trim();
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
        int radius;
        try {
            radius = Integer.parseInt(draftRadius == null ? "" : draftRadius.trim());
        } catch (NumberFormatException e) {
            ToastWidget.showWarning("半径应为非负整数");
            return;
        }

        CoopRoomModels.CoopZoneWrite write = new CoopRoomModels.CoopZoneWrite(
                dimension,
                name,
                draftMode,
                MarkZoneCoords.format(p1[0], p1[1], p1[2]),
                p2 == null ? null : MarkZoneCoords.format(p2[0], p2[1], p2[2]),
                radius);

        var future = editingZoneId == null
                ? service.createMyZone(write)
                : service.updateMyZone(editingZoneId, write);
        future.whenComplete((zone, throwable) -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc == null) {
                return;
            }
            mc.execute(() -> {
                if (throwable != null) {
                    ToastWidget.showError(CoopRoomApi.describeError(throwable));
                } else {
                    ToastWidget.showSuccess(editingZoneId == null ? "已创建合作范围" : "已保存合作范围");
                    onClose();
                }
            });
        });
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
        VanillaStyle.drawText(context, this.font, "（RADIUS 用，pos1 为球心）", panelX + PAD + 46 + 96, y + 5,
                VanillaStyle.mutedTextColor());

        super.extractRenderState(context, mouseX, mouseY, delta);
        ToastWidget.render(context, this.width, this.height);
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
