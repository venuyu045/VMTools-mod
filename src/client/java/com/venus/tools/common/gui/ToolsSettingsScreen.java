package com.venus.tools.common.gui;

import com.venus.tools.ToolsClient;
import com.venus.tools.common.config.ToolsConfig;
import com.venus.tools.common.config.UiStyle;
import com.venus.tools.common.keybind.ToolsKeyMappings;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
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

    /** 面板宽高（与其它界面保持一致）。 */
    private static final int PANEL_W = 260;
    private static final int PANEL_H = 176;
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
        addRenderableWidget(Button.builder(
                Component.translatable("vmtools.settings.waypoint"),
                b -> openWaypointSettings()
        ).bounds(x, y, BTN_W, BTN_H).build());
        y += BTN_H + BTN_GAP;

        // 2) 时装设置（原 VMFashion 的 SettingsScreen）
        addRenderableWidget(Button.builder(
                Component.translatable("vmtools.settings.fashion"),
                b -> openFashionSettings()
        ).bounds(x, y, BTN_W, BTN_H).build());
        y += BTN_H + BTN_GAP;

        // 3) 衣柜（原 VMFashion 的 WardrobeScreen）
        addRenderableWidget(Button.builder(
                Component.translatable("vmtools.settings.wardrobe"),
                b -> openWardrobe()
        ).bounds(x, y, BTN_W, BTN_H).build());
        y += BTN_H + BTN_GAP;

        // 4) 标点设置（原 VMFashion 的 PingSettingsScreen）
        addRenderableWidget(Button.builder(
                Component.translatable("vmtools.settings.ping"),
                b -> openPingSettings()
        ).bounds(x, y, BTN_W, BTN_H).build());
        y += BTN_H + BTN_GAP;

        // 5) 自动逃逸（原 VMTools 的 AutoEscapeScreen）
        addRenderableWidget(Button.builder(
                Component.translatable("vmtools.settings.escape"),
                b -> openEscapeScreen()
        ).bounds(x, y, BTN_W, BTN_H).build());
        y += BTN_H + BTN_GAP + 6;

        // 完成
        addRenderableWidget(Button.builder(
                Component.translatable("gui.done"),
                b -> onClose()
        ).bounds(x, y, BTN_W, BTN_H).build());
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
            setScreenSafely(new com.venus.tools.escape.gui.AutoEscapeScreen());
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
        // 注意：只调一次父类，否则会触发 "Can only blur once per frame" 崩溃
        super.extractRenderState(context, mouseX, mouseY, delta);

        VanillaStyle.panel(context, panelX, panelY, PANEL_W, PANEL_H);

        // 标题
        Component title = Component.translatable("vmtools.settings.title");
        context.text(this.font, title, panelX + (PANEL_W - this.font.width(title)) / 2,
                panelY + 10, UiStyle.TEXT_COLOR);

        // 分隔线
        VanillaStyle.separator(context, panelX + 8, panelX + PANEL_W - 8, panelY + 21);

        // 底部提示：快捷键一览
        Component hint = Component.translatable("vmtools.settings.hint",
                ToolsKeyMappings.waypointKeyName(),
                ToolsKeyMappings.wardrobeKeyName(),
                ToolsKeyMappings.pingKeyName());
        context.text(this.font, hint, panelX + 8, panelY + PANEL_H - 14, UiStyle.MUTED_COLOR);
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
