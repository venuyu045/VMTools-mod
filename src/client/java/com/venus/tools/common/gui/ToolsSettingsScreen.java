package com.venus.tools.common.gui;

import com.venus.tools.ToolsClient;
import com.venus.tools.common.config.ToolsConfig;
import com.venus.tools.common.config.UiStyle;
import com.venus.tools.common.config.UiTheme;
import com.venus.tools.common.gui.component.ThemedButton;
import com.venus.tools.common.keybind.ToolsKeyMappings;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * 统一设置入口 —— Mod Menu 的「配置」按钮指向这里。
 *
 * <p>5.0 之前三个 mod 各自有设置界面：VMTools 的 {@code SettingsScreen}（传送/冻结）、
 * VMFashion 的 {@code SettingsScreen}（时装/同步/标点）、VMPing 的 {@code SettingsScreen}
 * （标点 15 项）。合并后玩家只装一个 mod，不该看到三个并列的设置入口。
 *
 * <p>本类只做<b>导航</b>：列出各子系统的设置入口，点击进入对应的详细界面。
 * 真正的设置项仍然留在各自子系统的界面里（那边有完整的分组与即时预览），
 * 避免把几百个配置项平铺进一个屏幕。
 *
 * <p>为什么单独一个类而不是复用某个子系统的 SettingsScreen：
 * 复用任何一个都会让另外两个子系统的设置"看起来不存在"。导航页是唯一不偏袒任何一方的位置。
 */
public final class ToolsSettingsScreen extends Screen {

    /** 面板宽高（与其它界面保持一致；留足顶部标题、6 个功能按钮、界面风格切换及底部快捷键提示）。 */
    private static final int PANEL_W = 260;
    private static final int PANEL_H = 222;
    /** 按钮宽高。 */
    private static final int BTN_W = 200;
    private static final int BTN_H = 20;
    /** 按钮间距。 */
    private static final int BTN_GAP = 4;

    private final Screen parent;
    private final ToolsConfig config;

    private int panelX;
    private int panelY;

    public ToolsSettingsScreen(Screen parent) {
        super(Component.translatable("vmtools.settings.title"));
        this.parent = parent;
        this.config = ToolsClient.getInstance() == null
                ? new ToolsConfig()
                : ToolsClient.getInstance().getConfig();
    }

    /** Mod Menu 的入口工厂。 */
    public static Screen createScreen(Screen parent) {
        return new ToolsSettingsScreen(parent);
    }

    @Override
    protected void init() {
        panelX = (this.width - PANEL_W) / 2;
        panelY = (this.height - PANEL_H) / 2;

        int x = panelX + (PANEL_W - BTN_W) / 2;
        int y = panelY + 28;

        // 1) 路径点设置（原 VMTools 的 SettingsScreen，已改名 WaypointSettingsScreen）
        addRenderableWidget(ThemedButton.create(
                Component.translatable("vmtools.settings.waypoint"),
                b -> openWaypointSettings(),
                x, y, BTN_W, BTN_H));
        y += BTN_H + BTN_GAP;

        // 2) 时装设置（原 VMFashion 的 SettingsScreen）
        addRenderableWidget(ThemedButton.create(
                Component.translatable("vmtools.settings.fashion"),
                b -> openFashionSettings(),
                x, y, BTN_W, BTN_H));
        y += BTN_H + BTN_GAP;

        // 3) 衣柜（原 VMFashion 的 WardrobeScreen）
        addRenderableWidget(ThemedButton.create(
                Component.translatable("vmtools.settings.wardrobe"),
                b -> openWardrobe(),
                x, y, BTN_W, BTN_H));
        y += BTN_H + BTN_GAP;

        // 4) 标点设置（原 VMFashion 的 PingSettingsScreen）
        addRenderableWidget(ThemedButton.create(
                Component.translatable("vmtools.settings.ping"),
                b -> openPingSettings(),
                x, y, BTN_W, BTN_H));
        y += BTN_H + BTN_GAP;

        // 5) 自动逃逸（原 VMTools 的 AutoEscapeScreen）
        addRenderableWidget(ThemedButton.create(
                Component.translatable("vmtools.settings.escape"),
                b -> openEscapeScreen(),
                x, y, BTN_W, BTN_H));
        y += BTN_H + BTN_GAP;

        // 6) 全局界面风格（6 套主题即时切换并保存，按钮左侧带双色预览标）
        UiTheme currentTheme = config.getUiTheme();
        ThemePalette currentPalette = ThemePalette.of(currentTheme);
        addRenderableWidget(ThemedButton.create(
                Component.translatable("vmtools.ui.theme", Component.translatable(currentTheme.translationKey())),
                b -> {
                    UiTheme next = config.getUiTheme().next();
                    config.setUiTheme(next);
                    config.save();
                    rebuildWidgets();
                },
                x, y, BTN_W, BTN_H).withSwatch(currentPalette.swatchPrimary(), currentPalette.swatchSecondary()));
        y += BTN_H + BTN_GAP + 6;

        // 完成
        addRenderableWidget(ThemedButton.create(
                Component.translatable("vmtools.gui.done"),
                b -> onClose(),
                x, y, BTN_W, BTN_H).withAccented(true));
    }

    // ==================== 各子系统导航 ====================

    private void openWaypointSettings() {
        try {
            com.venus.tools.waypoint.gui.WaypointSettingsScreen screen =
                    new com.venus.tools.waypoint.gui.WaypointSettingsScreen(this);
            setScreenSafely(screen);
        } catch (Throwable t) {
            ToolsClient.LOGGER.error("打开路径点设置失败", t);
        }
    }

    private void openFashionSettings() {
        try {
            setScreenSafely(com.venus.tools.fashion.gui.SettingsScreen.createScreen(this));
        } catch (Throwable t) {
            ToolsClient.LOGGER.error("打开时装设置失败", t);
        }
    }

    private void openWardrobe() {
        try {
            setScreenSafely(com.venus.tools.fashion.gui.WardrobeScreen.createScreen(this));
        } catch (Throwable t) {
            ToolsClient.LOGGER.error("打开衣柜失败", t);
        }
    }

    private void openPingSettings() {
        try {
            setScreenSafely(new com.venus.tools.fashion.gui.PingSettingsScreen(this));
        } catch (Throwable t) {
            ToolsClient.LOGGER.error("打开标点设置失败", t);
        }
    }

    private void openEscapeScreen() {
        try {
            setScreenSafely(new com.venus.tools.escape.gui.AutoEscapeScreen(this));
        } catch (Throwable t) {
            ToolsClient.LOGGER.error("打开自动逃逸设置失败", t);
        }
    }

    /** 切界面统一走这里，避免每个调用点各写一遍空判断。 */
    private void setScreenSafely(Screen screen) {
        if (this.minecraft != null && screen != null) {
            this.minecraft.gui.setScreen(screen);
        }
    }

    // ==================== 渲染 ====================

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        // 先画全屏半透明遮罩与容器面板，再调用父类绘制子控件；
        context.fill(0, 0, this.width, this.height, VanillaStyle.overlayColor());
        VanillaStyle.panel(context, panelX, panelY, PANEL_W, PANEL_H);

        // 标题头带与左右留白
        VanillaStyle.headerBanner(context, panelX, panelY, PANEL_W, 22, 1.0f);
        Component title = Component.translatable("vmtools.settings.title");
        VanillaStyle.drawCenteredText(context, this.font, title, panelX + PANEL_W / 2,
                panelY + 8, VanillaStyle.textColor());

        // 先画底部分隔线与快捷键提示，避免与底部按钮重叠
        VanillaStyle.separator(context, panelX + 6, panelX + PANEL_W - 6, panelY + PANEL_H - 20);
        Component hint = Component.translatable("vmtools.settings.hint",
                ToolsKeyMappings.waypointKeyName(),
                ToolsKeyMappings.wardrobeKeyName(),
                ToolsKeyMappings.pingKeyName());
        int hintW = this.font.width(hint);
        VanillaStyle.drawText(context, this.font, hint, panelX + Math.max(8, (PANEL_W - hintW) / 2),
                panelY + PANEL_H - 14, VanillaStyle.mutedTextColor());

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
