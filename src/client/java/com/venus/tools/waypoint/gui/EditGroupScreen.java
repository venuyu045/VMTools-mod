package com.venus.tools.waypoint.gui;

import com.mojang.blaze3d.platform.InputConstants;
import com.venus.tools.ToolsClient;
import com.venus.tools.common.gui.VanillaStyle;
import com.venus.tools.common.gui.component.ThemedButton;
import com.venus.tools.common.gui.component.ToastWidget;
import com.venus.tools.waypoint.WaypointColor;
import com.venus.tools.waypoint.WaypointGroup;
import com.venus.tools.waypoint.WaypointManager;
import com.venus.tools.waypoint.WaypointValidator;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * 分组编辑界面（添加 / 编辑）—— MC 原版容器弹窗风格。
 */
public class EditGroupScreen extends Screen {

    /** 鼠标左键（MC 26.3 使用 SDL3 1-based 编号）。 */
    private static final int LEFT_BUTTON = 1;

    private static final int PANEL_WIDTH = 264;
    private static final int PANEL_HEIGHT = 154;
    private static final int HEADER_HEIGHT = 24;
    private static final int PADDING = 12;
    private static final int COLOR_SIZE = 20;
    private static final int COLOR_SPACING = 4;

    private final Screen parentScreen;
    private final WaypointGroup editingGroup;
    private final boolean isEditMode;
    private final WaypointManager waypointManager;

    private EditBox nameField;
    private WaypointColor selectedColor = WaypointColor.BLUE;

    private int panelX;
    private int panelY;
    private int colorPickerX;
    private int colorPickerY;

    public EditGroupScreen(Screen parentScreen, WaypointGroup editingGroup) {
        super(Component.literal(editingGroup == null ? "添加分组" : "编辑分组"));
        this.parentScreen = parentScreen;
        this.editingGroup = editingGroup;
        this.isEditMode = editingGroup != null;
        this.waypointManager = ToolsClient.getInstance().getWaypointManager();
        if (isEditMode && editingGroup.getColor() != null) {
            this.selectedColor = editingGroup.getColor();
        }
    }

    @Override
    protected void init() {
        int centerX = this.width / 2;
        this.panelX = Math.max(4, centerX - PANEL_WIDTH / 2);
        this.panelY = Math.max(4, (this.height - PANEL_HEIGHT) / 2);

        String currentName = nameField != null
                ? nameField.getValue()
                : (isEditMode ? editingGroup.getName() : "");

        // 名称输入框
        int fieldX = panelX + PADDING + 44;
        int fieldW = PANEL_WIDTH - PADDING * 2 - 44;
        nameField = new EditBox(this.font, fieldX, panelY + 36, fieldW, 18, Component.literal("分组名称"));
        nameField.setHint(Component.literal("输入分组名称...").withStyle(s -> s.withColor(VanillaStyle.MUTED_COLOR)));
        nameField.setMaxLength(32);
        nameField.setValue(currentName);
        this.addRenderableWidget(nameField);
        this.setInitialFocus(nameField);

        // 颜色选择器坐标
        WaypointColor[] colors = WaypointColor.values();
        int totalColorsWidth = colors.length * (COLOR_SIZE + COLOR_SPACING) - COLOR_SPACING;
        colorPickerX = panelX + (PANEL_WIDTH - totalColorsWidth) / 2;
        colorPickerY = panelY + 78;

        // 底部保存 / 取消按钮
        int buttonY = panelY + PANEL_HEIGHT - 30;
        int saveW = 92;
        int cancelW = 68;
        this.addRenderableWidget(ThemedButton.create(
                Component.literal(isEditMode ? "保存修改" : "添加分组"),
                button -> saveGroup(),
                panelX + PADDING, buttonY, saveW, 20).withAccented(true));

        this.addRenderableWidget(ThemedButton.create(
                Component.literal("取消"),
                button -> onClose(),
                panelX + PANEL_WIDTH - PADDING - cancelW, buttonY, cancelW, 20));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        // 半透明遮罩 + 容器面板
        context.fill(0, 0, this.width, this.height, VanillaStyle.overlayColor());
        VanillaStyle.panel(context, panelX, panelY, PANEL_WIDTH, PANEL_HEIGHT);
        VanillaStyle.headerBanner(context, panelX, panelY, PANEL_WIDTH, HEADER_HEIGHT, 1.0f);

        // 标题
        String title = isEditMode ? "编辑分组" : "添加分组";
        drawCenteredText(context, title, panelX + PANEL_WIDTH / 2, panelY + 8, VanillaStyle.textColor());

        // 标签
        drawText(context, "名称：", panelX + PADDING, panelY + 41, VanillaStyle.textColor());
        drawText(context, "颜色：" + selectedColor.getDisplayName(), panelX + PADDING, panelY + 63, VanillaStyle.textColor());

        // 颜色选择器
        renderColorPicker(context, mouseX, mouseY);

        // 底部分隔线
        VanillaStyle.separator(context, panelX + 6, panelX + PANEL_WIDTH - 6, panelY + PANEL_HEIGHT - 38);

        super.extractRenderState(context, mouseX, mouseY, delta);
        ToastWidget.render(context);
    }

    /**
     * 渲染原版物品槽风颜色选择器（使用合法右下角坐标，修复旧版反向全屏灰框 Bug）。
     */
    private void renderColorPicker(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        WaypointColor[] colors = WaypointColor.values();
        for (int i = 0; i < colors.length; i++) {
            int x = colorPickerX + i * (COLOR_SIZE + COLOR_SPACING);
            int y = colorPickerY;
            boolean hovered = mouseX >= x && mouseX < x + COLOR_SIZE
                    && mouseY >= y && mouseY < y + COLOR_SIZE;
            boolean selected = colors[i] == selectedColor;

            // 底座
            VanillaStyle.slot(context, x, y, COLOR_SIZE, COLOR_SIZE);
            if (hovered && !selected) {
                VanillaStyle.cardFill(context, x, y, COLOR_SIZE, COLOR_SIZE, VanillaStyle.hoverColor());
            }

            // 颜色方块
            VanillaStyle.colorBadge(context, x + 3, y + 3, COLOR_SIZE - 6, colors[i].getARGB(), 1.0f);

            // 选中态亮边框
            if (selected) {
                VanillaStyle.cardOutline(context, x, y, COLOR_SIZE, COLOR_SIZE, VanillaStyle.accentColor());
            }

            if (hovered) {
                context.setTooltipForNextFrame(Component.literal(colors[i].getDisplayName()), mouseX, mouseY);
            }
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == LEFT_BUTTON) {
            double mouseX = event.x();
            double mouseY = event.y();
            WaypointColor[] colors = WaypointColor.values();
            for (int i = 0; i < colors.length; i++) {
                int x = colorPickerX + i * (COLOR_SIZE + COLOR_SPACING);
                int y = colorPickerY;
                if (mouseX >= x && mouseX < x + COLOR_SIZE
                        && mouseY >= y && mouseY < y + COLOR_SIZE) {
                    selectedColor = colors[i];
                    return true;
                }
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean keyPressed(KeyEvent input) {
        if (input.isEscape()) {
            onClose();
            return true;
        }
        if (input.key() == InputConstants.KEY_RETURN || input.key() == InputConstants.KEY_NUMPADENTER) {
            saveGroup();
            return true;
        }
        return super.keyPressed(input);
    }

    private void saveGroup() {
        String name = nameField.getValue().trim();

        // 表单校验（R9：非空 / 长度 / 控制字符 / 同名分组）
        String nameError = WaypointValidator.validateGroupName(
                name, waypointManager.getGroups(), isEditMode ? editingGroup.getId() : null);
        if (nameError != null) {
            ToastWidget.showError(nameError);
            return;
        }

        if (isEditMode) {
            editingGroup.setName(name);
            editingGroup.setColor(selectedColor);
            waypointManager.save();
            ToastWidget.showSuccess("分组已更新");
        } else {
            WaypointGroup newGroup = new WaypointGroup(name);
            newGroup.setColor(selectedColor);
            waypointManager.addGroup(newGroup);
            ToastWidget.showSuccess("分组已创建");
        }
        onClose();
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) {
            this.minecraft.gui.setScreen(parentScreen);
        }
    }

    private void drawText(GuiGraphicsExtractor context, String text, int x, int y, int color) {
        VanillaStyle.drawText(context, this.font, text, x, y, color);
    }

    private void drawCenteredText(GuiGraphicsExtractor context, String text, int centerX, int y, int color) {
        VanillaStyle.drawCenteredText(context, this.font, text, centerX, y, color);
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
