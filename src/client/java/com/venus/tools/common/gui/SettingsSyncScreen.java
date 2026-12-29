package com.venus.tools.common.gui;

import com.venus.tools.ToolsClient;
import com.venus.tools.common.config.ToolsConfig;
import com.venus.tools.common.gui.component.ThemedButton;
import com.venus.tools.common.sync.SettingsSyncService;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.text.SimpleDateFormat;
import java.util.Date;

/**
 * R10「设置同步」界面 —— 从 {@link UnifiedConfigScreen} 的「设置同步」入口进入。
 *
 * <p>只做最必要的交互：显示状态 + 立即上传 / 立即拉取 / 恢复上次备份 / 自动同步开关 +
 * 409 冲突三选一（采用云端 / 保留本地 / 字段合并）。
 *
 * <p>v5.13.1：所有按钮都是 {@link ThemedButton}，面板走 {@link VanillaStyle} 的当前主题色板
 * （7 套主题含橡木 OAK_WOOD 自动适配）。
 */
public final class SettingsSyncScreen extends Screen {

    private static final int PANEL_W = 360;
    private static final int PANEL_H = 244;
    private static final int BTN_W = 110;
    private static final int BTN_H = 20;

    private final Screen parent;
    private final ToolsConfig config;

    private int panelX;
    private int panelY;
    private int autoX;
    private int autoY;
    private int autoW;
    private int autoH;

    public SettingsSyncScreen(Screen parent) {
        super(Component.literal("设置同步（R10）"));
        this.parent = parent;
        this.config = ToolsClient.getInstance() == null
                ? new ToolsConfig() : ToolsClient.getInstance().getConfig();
    }

    /** 统一设置页的简洁入口（见 docs/INTEGRATION_MOD_B.md）。 */
    public static void open(Screen parent) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft != null) {
            minecraft.gui.setScreen(new SettingsSyncScreen(parent));
        }
    }

    @Override
    protected void init() {
        panelX = Math.max(4, (this.width - PANEL_W) / 2);
        panelY = Math.max(4, (this.height - PANEL_H) / 2);
        SettingsSyncService service = SettingsSyncService.getInstance();

        int x = panelX + 14;
        int y = panelY + 30;

        addRenderableWidget(ThemedButton.create(Component.literal("立即上传"),
                b -> SettingsSyncService.getInstance().uploadNow(),
                x, y, BTN_W, BTN_H));
        addRenderableWidget(ThemedButton.create(Component.literal("立即拉取"),
                b -> SettingsSyncService.getInstance().pullNow(),
                x + BTN_W + 8, y, BTN_W, BTN_H));
        y += BTN_H + 6;

        addRenderableWidget(ThemedButton.create(Component.literal("恢复上次备份"),
                b -> SettingsSyncService.getInstance().restoreLastBackup(),
                x, y, BTN_W, BTN_H));
        autoX = x + BTN_W + 8;
        autoY = y;
        autoW = BTN_W;
        autoH = BTN_H;
        ThemedButton autoButton = ThemedButton.create(autoLabel(), b -> {
            SettingsSyncService s = SettingsSyncService.getInstance();
            s.setAutoSync(!s.isAutoSync());
            b.setMessage(autoLabel());
        }, autoX, autoY, autoW, autoH).withToggleState(service.isAutoSync());
        addRenderableWidget(autoButton);
        y += BTN_H + 12;

        if (service.isConflictPending()) {
            addRenderableWidget(ThemedButton.create(Component.literal("拉取云端"), b ->
                    SettingsSyncService.getInstance().resolveConflict(
                            SettingsSyncService.ConflictChoice.ACCEPT_CLOUD),
                    x, y, BTN_W, BTN_H));
            addRenderableWidget(ThemedButton.create(Component.literal("上传本地"), b ->
                    SettingsSyncService.getInstance().resolveConflict(
                            SettingsSyncService.ConflictChoice.KEEP_LOCAL),
                    x + BTN_W + 8, y, BTN_W, BTN_H));
            addRenderableWidget(ThemedButton.create(Component.literal("字段合并"), b ->
                    SettingsSyncService.getInstance().resolveConflict(
                            SettingsSyncService.ConflictChoice.MERGE_FIELDS),
                    x + (BTN_W + 8) * 2, y, BTN_W, BTN_H));
            y += BTN_H + 6;
        }

        addRenderableWidget(ThemedButton.create(Component.translatable("gui.done"), b -> this.onClose(),
                panelX + PANEL_W - 80, panelY + PANEL_H - 26, 66, 20).withAccented(true));
    }

    private static Component autoLabel() {
        return Component.literal("自动同步：" + (SettingsSyncService.getInstance().isAutoSync() ? "开" : "关"));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        context.fill(0, 0, this.width, this.height, VanillaStyle.overlayColor());
        VanillaStyle.panel(context, panelX, panelY, PANEL_W, PANEL_H, 1.0f);

        Component title = Component.literal("设置同步（多设备）");
        VanillaStyle.drawCenteredText(context, this.font, title, panelX + PANEL_W / 2,
                panelY + 8, VanillaStyle.textColor());
        VanillaStyle.separator(context, panelX + 8, panelX + PANEL_W - 8, panelY + 20);

        SettingsSyncService service = SettingsSyncService.getInstance();
        int y = panelY + 126;
        VanillaStyle.drawText(context, this.font, "已同步版本：v" + service.state().lastSyncedVersion,
                panelX + 14, y, VanillaStyle.textColor());
        y += 12;
        String at = service.state().lastSyncedAtMillis <= 0 ? "从未"
                : new SimpleDateFormat("MM-dd HH:mm:ss").format(new Date(service.state().lastSyncedAtMillis));
        VanillaStyle.drawText(context, this.font, "上次成功：" + at,
                panelX + 14, y, VanillaStyle.mutedTextColor());
        y += 16;
        String msg = service.lastMessage();
        VanillaStyle.drawText(context, this.font, msg == null || msg.isBlank() ? "状态：未同步" : "状态：" + msg,
                panelX + 14, y, VanillaStyle.textColor());

        VanillaStyle.drawText(context, this.font,
                "提示：先把设置改成你要的，再点「立即上传」；新设备点「立即拉取」。",
                panelX + 14, panelY + PANEL_H - 24, VanillaStyle.mutedTextColor());

        super.extractRenderState(context, mouseX, mouseY, delta);

        // 自动同步按钮的 Tooltip（界面内关键页的简洁帮助提示）
        if (mouseX >= autoX && mouseX < autoX + autoW && mouseY >= autoY && mouseY < autoY + autoH) {
            context.setTooltipForNextFrame(Component.literal(
                    "自动同步：本地设置改动后约 3 秒自动上传（防抖合并）。关掉后只能手动上传/拉取。"), mouseX, mouseY);
        }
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
