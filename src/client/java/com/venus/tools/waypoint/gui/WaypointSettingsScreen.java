package com.venus.tools.waypoint.gui;

import com.venus.tools.ToolsClient;
import com.venus.tools.common.config.ToolsConfig;
import com.venus.tools.common.config.UiTheme;
import com.venus.tools.common.gui.ThemePalette;
import com.venus.tools.common.gui.VanillaStyle;
import com.venus.tools.common.gui.component.ThemedButton;
import com.venus.tools.common.gui.component.ToastWidget;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * 路径点设置界面 —— MC 原版容器布局（根据开关动态折叠确认设置区域，避免留白）。
 */
public class WaypointSettingsScreen extends Screen {

    private static final int PANEL_WIDTH = 296;
    private static final int HEADER_HEIGHT = 24;
    private static final int PADDING = 12;

    private final Screen parent;
    private final ToolsConfig config;

    private EditBox confirmCommandField;
    private EditBox confirmDelayField;

    private int panelX;
    private int panelY;
    private int panelHeight;
    private boolean delayInvalid = false;

    public WaypointSettingsScreen(Screen parent) {
        super(Component.literal("路径点设置"));
        this.parent = parent;
        this.config = ToolsClient.getInstance().getConfig();
    }

    @Override
    protected void init() {
        boolean showConfirmDetails = config.isAutoConfirmTeleport();
        this.panelHeight = showConfirmDetails ? 230 : 158;
        this.panelX = Math.max(4, (this.width - PANEL_WIDTH) / 2);
        this.panelY = Math.max(4, (this.height - panelHeight) / 2);

        int y = panelY + HEADER_HEIGHT + 10;
        int controlX = panelX + PADDING + 62;
        int controlW = PANEL_WIDTH - PADDING * 2 - 62;

        // 1) 自动确认传送开关（开关切换时 rebuildWidgets 以紧凑展开/收起详细输入）
        this.addRenderableWidget(ThemedButton.create(
                getToggleText("自动确认", config.isAutoConfirmTeleport()),
                button -> {
                    config.setAutoConfirmTeleport(!config.isAutoConfirmTeleport());
                    rebuildWidgets();
                },
                panelX + PADDING, y, PANEL_WIDTH - PADDING * 2, 20));
        y += 26;

        if (showConfirmDetails) {
            // 2) 确认命令
            String curCmd = confirmCommandField != null ? confirmCommandField.getValue() : config.getConfirmCommand();
            confirmCommandField = new EditBox(this.font, controlX, y, controlW, 18, Component.literal("确认命令"));
            confirmCommandField.setHint(Component.literal("例: res tpconfirm").withStyle(s -> s.withColor(VanillaStyle.MUTED_COLOR)));
            confirmCommandField.setMaxLength(50);
            confirmCommandField.setValue(curCmd);
            confirmCommandField.setResponder(config::setConfirmCommand);
            this.addRenderableWidget(confirmCommandField);
            y += 24;

            // 3) 确认延迟
            String curDelay = confirmDelayField != null ? confirmDelayField.getValue() : String.valueOf(config.getConfirmDelay());
            confirmDelayField = new EditBox(this.font, controlX, y, controlW, 18, Component.literal("延迟(ms)"));
            confirmDelayField.setHint(Component.literal("100~2000 毫秒").withStyle(s -> s.withColor(VanillaStyle.MUTED_COLOR)));
            confirmDelayField.setMaxLength(6);
            confirmDelayField.setValue(curDelay);
            confirmDelayField.setResponder(text -> {
                try {
                    int val = Integer.parseInt(text.trim());
                    delayInvalid = val < 100 || val > 2000;
                    config.setConfirmDelay(val);
                } catch (NumberFormatException e) {
                    delayInvalid = !text.isBlank();
                }
            });
            this.addRenderableWidget(confirmDelayField);
            y += 26;
        } else {
            confirmCommandField = null;
            confirmDelayField = null;
            delayInvalid = false;
        }

        // 4) 绕过移动检测开关
        this.addRenderableWidget(ThemedButton.create(
                getToggleText("绕过传送移动检测（冻结位置）", config.isFreezeEnabled()),
                button -> {
                    config.setFreezeEnabled(!config.isFreezeEnabled());
                    button.setMessage(getToggleText("绕过传送移动检测（冻结位置）", config.isFreezeEnabled()));
                },
                panelX + PADDING, y, PANEL_WIDTH - PADDING * 2, 20));
        y += 26;

        // 5) 界面外观风格切换（6 套主题实时预览，左侧带双色预览标）
        UiTheme currentTheme = config.getUiTheme();
        ThemePalette currentPalette = ThemePalette.of(currentTheme);
        this.addRenderableWidget(ThemedButton.create(
                Component.translatable("vmtools.ui.theme", Component.translatable(currentTheme.translationKey())),
                button -> {
                    config.setUiTheme(config.getUiTheme().next());
                    config.save();
                    rebuildWidgets();
                },
                panelX + PADDING, y, PANEL_WIDTH - PADDING * 2, 20)
                .withSwatch(currentPalette.swatchPrimary(), currentPalette.swatchSecondary()));

        // 底部返回保存按钮
        int btnW = 100;
        this.addRenderableWidget(ThemedButton.create(
                Component.literal("保存并返回"),
                button -> saveAndClose(),
                panelX + (PANEL_WIDTH - btnW) / 2, panelY + panelHeight - 28, btnW, 20)
                .withAccented(true));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        context.fill(0, 0, this.width, this.height, VanillaStyle.overlayColor());
        VanillaStyle.panel(context, panelX, panelY, PANEL_WIDTH, panelHeight);

        VanillaStyle.headerBanner(context, panelX, panelY, PANEL_WIDTH, HEADER_HEIGHT, 1.0f);
        int centerX = panelX + PANEL_WIDTH / 2;
        String title = "路径点与传送设置";
        VanillaStyle.drawCenteredText(context, this.font, title, centerX, panelY + 8, VanillaStyle.textColor());

        if (config.isAutoConfirmTeleport()) {
            int rowY = panelY + HEADER_HEIGHT + 36;
            VanillaStyle.drawText(context, this.font, "确认命令：", panelX + PADDING, rowY + 5, VanillaStyle.textColor());
            VanillaStyle.drawText(context, this.font, "确认延迟：", panelX + PADDING, rowY + 29, VanillaStyle.textColor());

            String note = delayInvalid
                    ? "延迟范围为 100~2000 毫秒（已自动钳制）"
                    : "传送后等待对应延迟自动执行确认命令（无需 /）";
            int noteColor = delayInvalid ? VanillaStyle.dangerColor() : VanillaStyle.mutedTextColor();
            VanillaStyle.drawCenteredText(context, this.font, note, centerX,
                    panelY + panelHeight - 48, noteColor);
        }

        VanillaStyle.separator(context, panelX + 6, panelX + PANEL_WIDTH - 6, panelY + panelHeight - 36);

        super.extractRenderState(context, mouseX, mouseY, delta);
        ToastWidget.render(context);
    }

    private void saveAndClose() {
        config.save();
        ToastWidget.showSuccess("路径点设置已保存");
        if (this.minecraft != null) {
            this.minecraft.gui.setScreen(parent);
        }
    }

    @Override
    public void onClose() {
        config.save();
        if (this.minecraft != null) {
            this.minecraft.gui.setScreen(parent);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean isInGameUi() {
        return this.minecraft != null && this.minecraft.level != null;
    }

    private Component getToggleText(String label, boolean enabled) {
        boolean darkBtnBg = VanillaStyle.currentTheme() != UiTheme.IVORY_LIGHT;
        String color = enabled ? (darkBtnBg ? "§a" : "§2") : (darkBtnBg ? "§c" : "§4");
        return Component.literal(label + "：" + color + (enabled ? "开启" : "关闭"));
    }
}
