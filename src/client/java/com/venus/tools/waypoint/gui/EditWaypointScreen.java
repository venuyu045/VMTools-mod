package com.venus.tools.waypoint.gui;

import com.mojang.blaze3d.platform.InputConstants;
import com.venus.tools.ToolsClient;
import com.venus.tools.common.gui.VanillaStyle;
import com.venus.tools.common.gui.component.ThemedButton;
import com.venus.tools.common.gui.component.ToastWidget;
import com.venus.tools.waypoint.TeleportService;
import com.venus.tools.waypoint.Waypoint;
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

import java.util.ArrayList;
import java.util.List;

/**
 * 路径点编辑界面（添加 / 编辑）—— MC 原版容器弹窗风格，修复 SDL3 鼠标键位与绘制坐标越界。
 */
public class EditWaypointScreen extends Screen {

    /** 鼠标左键（MC 26.3 使用 SDL3 1-based 编号）。 */
    private static final int LEFT_BUTTON = 1;

    private static final int PANEL_WIDTH = 280;
    private static final int PANEL_HEIGHT = 246;
    private static final int HEADER_HEIGHT = 24;
    private static final int PADDING = 12;

    /** 命令输入框最大长度（与 TeleportService 保持一致）。 */
    private static final int COMMAND_MAX_LENGTH = TeleportService.MAX_COMMAND_LENGTH;

    private final Screen parentScreen;
    private final Waypoint editingWaypoint;
    private final WaypointGroup initialTargetGroup;
    private final boolean isEditMode;
    private final WaypointManager waypointManager;

    private EditBox nameField;
    private EditBox commandField;
    private WaypointColor selectedColor = WaypointColor.GREEN;

    // 分组选择器
    private List<WaypointGroup> allGroups = List.of();
    private int selectedGroupIndex = 0;
    private WaypointGroup selectedGroup;

    // 面板与控件位置
    private int panelX;
    private int panelY;
    private int cyclerX;
    private int cyclerY;
    private int cyclerWidth;
    private static final int CYCLER_HEIGHT = 20;
    private static final int CYCLER_BTN_W = 18;

    // 颜色选择器布局
    private int colorPickerX;
    private int colorPickerY;
    private static final int COLOR_SIZE = 20;
    private static final int COLOR_SPACING = 4;

    // 自动确认开关（三态：0=跟随全局, 1=开启, 2=关闭）
    private int autoConfirmState = 0;
    private int autoConfirmX;
    private int autoConfirmY;
    private static final int AUTO_CONFIRM_HEIGHT = 14;

    // 命令补全
    private static final String[] COMMAND_SUGGESTIONS = {
            "res tp ", "warp ", "home", "tpa ", "tpask ", "ehome"
    };
    private final List<String> suggestionList = new ArrayList<>();
    private int selectedSuggestionIndex = 0;
    private int suggestionPanelX;
    private int suggestionPanelY;
    private int suggestionPanelW;
    private static final int SUGGESTION_ITEM_HEIGHT = 16;

    /** 标记是否已完成首次状态初始化，避免窗口 resize 时覆盖正在编辑的值。 */
    private boolean stateInitialized = false;

    public EditWaypointScreen(Screen parentScreen, Waypoint editingWaypoint, WaypointGroup targetGroup) {
        super(Component.literal(editingWaypoint == null ? "添加路径点" : "编辑路径点"));
        this.parentScreen = parentScreen;
        this.editingWaypoint = editingWaypoint;
        this.initialTargetGroup = targetGroup;
        this.isEditMode = editingWaypoint != null;
        this.waypointManager = ToolsClient.getInstance().getWaypointManager();
    }

    @Override
    protected void init() {
        int centerX = this.width / 2;
        this.panelX = Math.max(4, centerX - PANEL_WIDTH / 2);
        this.panelY = Math.max(4, (this.height - PANEL_HEIGHT) / 2);

        this.allGroups = waypointManager.getGroups();
        if (!stateInitialized) {
            stateInitialized = true;
            if (isEditMode) {
                for (int i = 0; i < allGroups.size(); i++) {
                    if (allGroups.get(i).getId().equals(editingWaypoint.getGroupId())) {
                        selectedGroupIndex = i;
                        break;
                    }
                }
                if (editingWaypoint.getColor() != null) {
                    selectedColor = editingWaypoint.getColor();
                }
                Boolean wpAC = editingWaypoint.getAutoConfirm();
                autoConfirmState = wpAC == null ? 0 : (wpAC ? 1 : 2);
            } else if (initialTargetGroup != null) {
                for (int i = 0; i < allGroups.size(); i++) {
                    if (allGroups.get(i).getId().equals(initialTargetGroup.getId())) {
                        selectedGroupIndex = i;
                        break;
                    }
                }
            }
        } else if (selectedGroupIndex >= allGroups.size()) {
            selectedGroupIndex = 0;
        }
        selectedGroup = allGroups.isEmpty() ? null : allGroups.get(selectedGroupIndex);

        int fieldX = panelX + PADDING + 44;
        int fieldW = PANEL_WIDTH - PADDING * 2 - 44;

        String prevName = nameField != null ? nameField.getValue() : (isEditMode ? editingWaypoint.getName() : "");
        String prevCmd = commandField != null ? commandField.getValue() : (isEditMode ? editingWaypoint.getCommand() : "/");

        // 名称输入框
        nameField = new EditBox(this.font, fieldX, panelY + 34, fieldW, 18, Component.literal("路径点名称"));
        nameField.setHint(Component.literal("输入名称...").withStyle(s -> s.withColor(VanillaStyle.MUTED_COLOR)));
        nameField.setMaxLength(48);
        nameField.setValue(prevName);
        this.addRenderableWidget(nameField);
        this.setInitialFocus(nameField);

        // 命令输入框
        commandField = new EditBox(this.font, fieldX, panelY + 60, fieldW, 18, Component.literal("传送命令"));
        commandField.setHint(Component.literal("/res tp xxx").withStyle(s -> s.withColor(VanillaStyle.MUTED_COLOR)));
        commandField.setMaxLength(COMMAND_MAX_LENGTH);
        commandField.setValue(prevCmd);
        commandField.setResponder(this::updateSuggestion);
        this.addRenderableWidget(commandField);

        // 分组选择器
        cyclerX = fieldX;
        cyclerY = panelY + 86;
        cyclerWidth = fieldW;

        // 颜色选择器
        WaypointColor[] colors = WaypointColor.values();
        int totalColorsWidth = colors.length * (COLOR_SIZE + COLOR_SPACING) - COLOR_SPACING;
        colorPickerX = panelX + (PANEL_WIDTH - totalColorsWidth) / 2;
        colorPickerY = panelY + 130;

        // 自动确认开关
        autoConfirmX = fieldX;
        autoConfirmY = panelY + 158;

        // 命令补全面板位置
        suggestionPanelX = fieldX;
        suggestionPanelY = panelY + 79;
        suggestionPanelW = Math.max(120, fieldW);
        suggestionList.clear();
        selectedSuggestionIndex = 0;

        // 底部保存 / 取消按钮
        int buttonY = panelY + PANEL_HEIGHT - 30;
        int saveW = 104;
        int cancelW = 72;
        this.addRenderableWidget(ThemedButton.create(
                Component.literal(isEditMode ? "保存修改" : "添加路径点"),
                button -> saveWaypoint(),
                panelX + PADDING, buttonY, saveW, 20).withAccented(true));

        this.addRenderableWidget(ThemedButton.create(
                Component.literal("取消"),
                button -> onClose(),
                panelX + PANEL_WIDTH - PADDING - cancelW, buttonY, cancelW, 20));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        context.fill(0, 0, this.width, this.height, VanillaStyle.overlayColor());
        VanillaStyle.panel(context, panelX, panelY, PANEL_WIDTH, PANEL_HEIGHT);
        VanillaStyle.headerBanner(context, panelX, panelY, PANEL_WIDTH, HEADER_HEIGHT, 1.0f);

        int centerX = panelX + PANEL_WIDTH / 2;
        String title = isEditMode ? "编辑路径点" : "添加路径点";
        drawCenteredText(context, title, centerX, panelY + 8, VanillaStyle.textColor());

        // 左侧标签
        drawText(context, "名称：", panelX + PADDING, panelY + 39, VanillaStyle.textColor());
        drawText(context, "命令：", panelX + PADDING, panelY + 65, VanillaStyle.textColor());
        drawText(context, "分组：", panelX + PADDING, panelY + 92, VanillaStyle.textColor());
        drawText(context, "颜色：" + selectedColor.getDisplayName(), panelX + PADDING, panelY + 115, VanillaStyle.textColor());
        drawText(context, "确认：", panelX + PADDING, panelY + 161, VanillaStyle.textColor());

        // 分组选择器 / 颜色选择器 / 自动确认勾选框
        renderGroupCycler(context, mouseX, mouseY);
        renderColorPicker(context, mouseX, mouseY);
        renderAutoConfirmToggle(context, mouseX, mouseY);

        // 命令示例与确认状态说明
        drawCenteredText(context, "示例：/res tp xxx、/home、/warp xxx",
                centerX, panelY + PANEL_HEIGHT - 64, VanillaStyle.mutedTextColor());
        drawCenteredText(context, "当前确认模式：" + getAutoConfirmStateName(),
                centerX, panelY + PANEL_HEIGHT - 51, getAutoConfirmColor());

        // 底部分隔线
        VanillaStyle.separator(context, panelX + 6, panelX + PANEL_WIDTH - 6, panelY + PANEL_HEIGHT - 38);

        super.extractRenderState(context, mouseX, mouseY, delta);
        ToastWidget.render(context);

        // 命令补全面板在最上层
        renderSuggestionPanel(context, mouseX, mouseY);
    }

    /**
     * 渲染分组选择器（适配双主题的凹槽 + 左右小翻页按钮 + 像素颜色徽章）。
     */
    private void renderGroupCycler(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        VanillaStyle.slot(context, cyclerX, cyclerY, cyclerWidth, CYCLER_HEIGHT);

        if (allGroups.isEmpty()) {
            drawCenteredText(context, "暂无分组", cyclerX + cyclerWidth / 2, cyclerY + 6, VanillaStyle.mutedTextColor());
            return;
        }

        boolean leftHovered = mouseX >= cyclerX + 1 && mouseX < cyclerX + 1 + CYCLER_BTN_W
                && mouseY >= cyclerY + 1 && mouseY < cyclerY + CYCLER_HEIGHT - 1;
        VanillaStyle.bevel(context, cyclerX + 1, cyclerY + 1, CYCLER_BTN_W, CYCLER_HEIGHT - 2,
                leftHovered ? VanillaStyle.hoverColor() : VanillaStyle.panelColor(), false);
        drawCenteredText(context, "<", cyclerX + 1 + CYCLER_BTN_W / 2, cyclerY + 6, VanillaStyle.textColor());

        boolean rightHovered = mouseX >= cyclerX + cyclerWidth - 1 - CYCLER_BTN_W
                && mouseX < cyclerX + cyclerWidth - 1
                && mouseY >= cyclerY + 1 && mouseY < cyclerY + CYCLER_HEIGHT - 1;
        VanillaStyle.bevel(context, cyclerX + cyclerWidth - 1 - CYCLER_BTN_W, cyclerY + 1,
                CYCLER_BTN_W, CYCLER_HEIGHT - 2,
                rightHovered ? VanillaStyle.hoverColor() : VanillaStyle.panelColor(), false);
        drawCenteredText(context, ">", cyclerX + cyclerWidth - 1 - CYCLER_BTN_W / 2, cyclerY + 6,
                VanillaStyle.textColor());

        if (selectedGroup != null) {
            int innerLeft = cyclerX + CYCLER_BTN_W + 6;
            int innerRight = cyclerX + cyclerWidth - CYCLER_BTN_W - 6;
            int badgeSize = 8;
            String gName = trimToWidth(selectedGroup.getName(), Math.max(20, innerRight - innerLeft - badgeSize - 6));
            int totalW = badgeSize + 4 + this.font.width(gName);
            int startX = innerLeft + Math.max(0, (innerRight - innerLeft - totalW) / 2);
            com.venus.tools.waypoint.WaypointColor gc = selectedGroup.getColor() != null
                    ? selectedGroup.getColor() : com.venus.tools.waypoint.WaypointColor.WHITE;
            VanillaStyle.colorBadge(context, startX, cyclerY + 6, badgeSize,
                    gc.getARGB(), 1.0f);
            drawText(context, gName, startX + badgeSize + 4, cyclerY + 6, VanillaStyle.textColor());
        }
    }

    /**
     * 渲染颜色选择器（修复反向坐标导致的巨型灰框）。
     */
    private void renderColorPicker(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        WaypointColor[] colors = WaypointColor.values();
        for (int i = 0; i < colors.length; i++) {
            int x = colorPickerX + i * (COLOR_SIZE + COLOR_SPACING);
            int y = colorPickerY;
            boolean hovered = mouseX >= x && mouseX < x + COLOR_SIZE
                    && mouseY >= y && mouseY < y + COLOR_SIZE;
            boolean selected = colors[i] == selectedColor;

            VanillaStyle.slot(context, x, y, COLOR_SIZE, COLOR_SIZE);
            if (hovered && !selected) {
                VanillaStyle.cardFill(context, x, y, COLOR_SIZE, COLOR_SIZE, VanillaStyle.hoverColor());
            }
            VanillaStyle.colorBadge(context, x + 3, y + 3, COLOR_SIZE - 6, colors[i].getARGB(), 1.0f);
            if (selected) {
                VanillaStyle.cardOutline(context, x, y, COLOR_SIZE, COLOR_SIZE, VanillaStyle.accentColor());
            }
            if (hovered) {
                context.setTooltipForNextFrame(Component.literal(colors[i].getDisplayName()), mouseX, mouseY);
            }
        }
    }

    /**
     * 渲染三态自动确认勾选框（使用像素复选框，避免 Unicode 方框乱码）。
     */
    private void renderAutoConfirmToggle(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        int checkVisualState = autoConfirmState; // 0=跟随全局, 1=开启, 2=强制关闭
        String text = "自动确认传送（" + getAutoConfirmStateName() + "）";
        int totalW = 14 + this.font.width(text);
        boolean hovered = mouseX >= autoConfirmX && mouseX <= autoConfirmX + totalW
                && mouseY >= autoConfirmY && mouseY <= autoConfirmY + AUTO_CONFIRM_HEIGHT;

        VanillaStyle.checkbox(context, autoConfirmX, autoConfirmY + 2, checkVisualState, hovered);
        drawText(context, text, autoConfirmX + 14, autoConfirmY + 3, getAutoConfirmColor());

        if (hovered) {
            context.setTooltipForNextFrame(
                    Component.literal("点击切换：跟随全局 -> 开启 -> 关闭（请确保目的地安全）"),
                    mouseX, mouseY);
        }
    }

    /**
     * 渲染命令补全面板（MC Tooltip 深紫黑容器样式）。
     */
    private void renderSuggestionPanel(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        if (suggestionList.isEmpty() || commandField == null || !commandField.isFocused()) {
            return;
        }
        int sugX = suggestionPanelX;
        int sugY = suggestionPanelY;
        int sugW = suggestionPanelW;
        int sugH = suggestionList.size() * SUGGESTION_ITEM_HEIGHT + 4;

        VanillaStyle.panel(context, sugX, sugY, sugW, sugH);

        for (int i = 0; i < suggestionList.size(); i++) {
            int itemY = sugY + 2 + i * SUGGESTION_ITEM_HEIGHT;
            boolean isSelected = (i == selectedSuggestionIndex);
            boolean isHovered = mouseX >= sugX && mouseX < sugX + sugW
                    && mouseY >= itemY && mouseY < itemY + SUGGESTION_ITEM_HEIGHT;

            if (isSelected || isHovered) {
                VanillaStyle.listRow(context, sugX + 2, itemY, sugW - 4, SUGGESTION_ITEM_HEIGHT,
                        isHovered, isSelected, VanillaStyle.accentColor());
            }

            int textColor = isSelected ? VanillaStyle.successColor() : VanillaStyle.textColor();
            drawText(context, "/" + suggestionList.get(i), sugX + 6, itemY + 4, textColor);
            if (isSelected) {
                String hint = "[Tab]";
                drawText(context, hint, sugX + sugW - this.font.width(hint) - 5, itemY + 4, VanillaStyle.mutedTextColor());
            }
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x();
        double mouseY = event.y();
        int button = event.button();

        if (button == LEFT_BUTTON) {
            // 1) 命令补全面板在最上层，优先命中
            if (!suggestionList.isEmpty() && commandField != null && commandField.isFocused()) {
                for (int i = 0; i < suggestionList.size(); i++) {
                    int itemY = suggestionPanelY + 2 + i * SUGGESTION_ITEM_HEIGHT;
                    if (mouseX >= suggestionPanelX && mouseX < suggestionPanelX + suggestionPanelW
                            && mouseY >= itemY && mouseY < itemY + SUGGESTION_ITEM_HEIGHT) {
                        acceptSuggestion(suggestionList.get(i));
                        return true;
                    }
                }
            }

            // 2) 分组选择器左右按钮与主体点击（点中部也可向后切换）
            if (!allGroups.isEmpty() && mouseX >= cyclerX && mouseX < cyclerX + cyclerWidth
                    && mouseY >= cyclerY && mouseY < cyclerY + CYCLER_HEIGHT) {
                if (mouseX < cyclerX + 1 + CYCLER_BTN_W) {
                    selectedGroupIndex = (selectedGroupIndex - 1 + allGroups.size()) % allGroups.size();
                } else {
                    selectedGroupIndex = (selectedGroupIndex + 1) % allGroups.size();
                }
                selectedGroup = allGroups.get(selectedGroupIndex);
                return true;
            }

            // 3) 颜色选择器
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

            // 4) 自动确认三态开关
            int acW = 14 + this.font.width("自动确认传送（" + getAutoConfirmStateName() + "）");
            if (mouseX >= autoConfirmX && mouseX <= autoConfirmX + acW
                    && mouseY >= autoConfirmY && mouseY <= autoConfirmY + AUTO_CONFIRM_HEIGHT) {
                autoConfirmState = (autoConfirmState + 1) % 3;
                return true;
            }
        }

        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean keyPressed(KeyEvent input) {
        if (!suggestionList.isEmpty() && commandField != null && commandField.isFocused()) {
            int key = input.key();
            if (key == InputConstants.KEY_UP) {
                selectedSuggestionIndex = (selectedSuggestionIndex - 1 + suggestionList.size()) % suggestionList.size();
                return true;
            }
            if (key == InputConstants.KEY_DOWN) {
                selectedSuggestionIndex = (selectedSuggestionIndex + 1) % suggestionList.size();
                return true;
            }
            if (key == InputConstants.KEY_TAB || key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
                acceptSuggestion(suggestionList.get(selectedSuggestionIndex));
                return true;
            }
            if (input.isEscape()) {
                suggestionList.clear();
                return true;
            }
        }
        if (input.isEscape()) {
            onClose();
            return true;
        }
        if (input.key() == InputConstants.KEY_RETURN || input.key() == InputConstants.KEY_NUMPADENTER) {
            saveWaypoint();
            return true;
        }
        return super.keyPressed(input);
    }

    private void saveWaypoint() {
        String name = nameField.getValue().trim();
        String command = commandField.getValue().trim();

        if (name.isEmpty()) {
            ToastWidget.showError("路径点名称不能为空");
            return;
        }
        if (command.isEmpty()) {
            ToastWidget.showError("传送命令不能为空");
            return;
        }
        if (command.length() > TeleportService.MAX_COMMAND_LENGTH) {
            ToastWidget.showError("命令过长（最多 " + TeleportService.MAX_COMMAND_LENGTH + " 个字符）");
            return;
        }
        if (!TeleportService.isValidCommand(command)) {
            ToastWidget.showError("无效的命令格式或包含非法控制字符");
            return;
        }
        if (selectedGroup == null) {
            ToastWidget.showError("请先创建一个分组");
            return;
        }

        // 表单校验（R9 统一走 WaypointValidator：非空 / 长度 / 控制字符 / 同分组重名）
        String nameError = WaypointValidator.validateWaypointName(
                name, selectedGroup, isEditMode ? editingWaypoint.getId() : null);
        if (nameError != null) {
            ToastWidget.showError(nameError);
            return;
        }
        String commandError = WaypointValidator.validateCommand(command);
        if (commandError != null) {
            ToastWidget.showError(commandError);
            return;
        }
        // 复用的原命令格式校验
        if (!TeleportService.isValidCommand(command)) {
            ToastWidget.showError("无效的命令格式或包含非法控制字符");
            return;
        }

        Boolean autoConfirmValue = autoConfirmState == 0 ? null : (autoConfirmState == 1);

        if (isEditMode) {
            editingWaypoint.setName(name);
            editingWaypoint.setCommand(command);
            editingWaypoint.setColor(selectedColor);
            editingWaypoint.setAutoConfirm(autoConfirmValue);

            if (!selectedGroup.getId().equals(editingWaypoint.getGroupId())) {
                WaypointGroup oldGroup = waypointManager.findGroup(editingWaypoint.getGroupId());
                if (oldGroup != null) {
                    oldGroup.removeWaypoint(editingWaypoint.getId());
                }
                editingWaypoint.setGroupId(selectedGroup.getId());
                selectedGroup.addWaypoint(editingWaypoint);
            }

            waypointManager.save();
            ToastWidget.showSuccess("路径点已更新");
        } else {
            Waypoint newWaypoint = new Waypoint(name, command, selectedGroup.getId());
            newWaypoint.setColor(selectedColor);
            newWaypoint.setAutoConfirm(autoConfirmValue);
            selectedGroup.addWaypoint(newWaypoint);
            waypointManager.save();
            ToastWidget.showSuccess("路径点已创建");
        }

        onClose();
    }

    private int getAutoConfirmColor() {
        return switch (autoConfirmState) {
            case 1 -> VanillaStyle.successColor();
            case 2 -> VanillaStyle.dangerColor();
            default -> VanillaStyle.mutedTextColor();
        };
    }

    private String getAutoConfirmStateName() {
        return switch (autoConfirmState) {
            case 1 -> "开启";
            case 2 -> "关闭";
            default -> "跟随全局";
        };
    }

    private void updateSuggestion(String text) {
        suggestionList.clear();
        selectedSuggestionIndex = 0;
        if (text == null || text.isEmpty()) {
            return;
        }
        String input = text.startsWith("/") ? text.substring(1) : text;
        if (input.isEmpty()) {
            return;
        }
        String lowerInput = input.toLowerCase();
        for (String cmd : COMMAND_SUGGESTIONS) {
            if (cmd.toLowerCase().startsWith(lowerInput) && !cmd.equalsIgnoreCase(input)) {
                suggestionList.add(cmd);
            }
        }
    }

    private void acceptSuggestion(String suggestion) {
        if (suggestion != null && commandField != null) {
            String text = commandField.getValue();
            commandField.setValue(text.startsWith("/") ? "/" + suggestion : suggestion);
            suggestionList.clear();
            selectedSuggestionIndex = 0;
        }
    }

    private String trimToWidth(String text, int maxWidth) {
        if (text == null || maxWidth <= 0) {
            return "";
        }
        if (this.font.width(text) <= maxWidth) {
            return text;
        }
        String ellipsis = "...";
        int limit = Math.max(0, maxWidth - this.font.width(ellipsis));
        return this.font.plainSubstrByWidth(text, limit) + ellipsis;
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
