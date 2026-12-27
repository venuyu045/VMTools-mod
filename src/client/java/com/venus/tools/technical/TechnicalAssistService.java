package com.venus.tools.technical;

import com.venus.tools.ToolsClient;
import com.venus.tools.common.config.TechnicalSettings;
import com.venus.tools.common.config.ToolsConfig;
import com.venus.tools.common.gui.component.ToastWidget;
import com.venus.tools.common.keybind.ToolsKeyMappings;
import com.venus.tools.technical.gui.CustomCommandsScreen;
import com.venus.tools.technical.gui.TechnicalAssistScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 生电辅助运行时服务 —— 提供零分配快速开关查询与快捷面板入口。
 */
public final class TechnicalAssistService {

    private static final long CUSTOM_CMD_COOLDOWN_MS = 300L;
    private static final Map<String, Long> LAST_CUSTOM_CMD_MS = new ConcurrentHashMap<>();

    private TechnicalAssistService() {
    }

    /** 获取当前生电辅助配置区块（极端早期未初始化时返回 {@code null}）。 */
    public static TechnicalSettings settings() {
        ToolsClient client = ToolsClient.getInstance();
        if (client == null) {
            return null;
        }
        ToolsConfig config = client.getConfig();
        return config == null ? null : config.getTechnical();
    }

    /** 是否开启掉落物可透视方块渲染。 */
    public static boolean shouldRenderDroppedItems() {
        TechnicalSettings s = settings();
        return s != null && s.isDroppedItemHighlightEnabled();
    }

    /** 是否禁止本地玩家被其他实体推动。 */
    public static boolean shouldBlockEntityPush() {
        TechnicalSettings s = settings();
        return s != null && s.isNoEntityPush();
    }

    /** 是否禁止本地玩家被流体（水流与岩浆流）推动。 */
    public static boolean shouldBlockFluidPush() {
        TechnicalSettings s = settings();
        return s != null && s.isNoFluidPush();
    }

    /** 是否禁用本地玩家的灵魂沙减速（不影响灵魂疾行附魔加速）。 */
    public static boolean shouldDisableSoulSandSlowdown() {
        TechnicalSettings s = settings();
        return s != null && s.isNoSoulSandSlow();
    }

    /** 是否启用浮空放置。 */
    public static boolean isAirPlaceEnabled() {
        TechnicalSettings s = settings();
        return s != null && s.isAirPlaceEnabled();
    }

    /** 快捷切换浮空放置开关（供快捷键调用：保存配置并在屏幕显示提示）。 */
    public static void toggleAirPlace() {
        TechnicalSettings s = settings();
        if (s == null) {
            return;
        }
        boolean next = !s.isAirPlaceEnabled();
        s.setAirPlaceEnabled(next);
        saveConfig();
        String msg = String.format("[VMTools] 浮空放置已%s（距离 %.1f 格）",
                next ? "开启" : "关闭", s.getAirPlaceDistance());
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.player != null) {
            mc.player.sendOverlayMessage(Component.literal(msg));
        }
        ToastWidget.showInfo("浮空放置已" + (next ? "开启" : "关闭"));
        ToolsClient.LOGGER.info("浮空放置已{}（距离 {} 格）", next ? "开启" : "关闭", s.getAirPlaceDistance());
    }

    /** 保存配置到磁盘（供快捷面板切换开关后即时落盘）。 */
    public static void saveConfig() {
        ToolsClient client = ToolsClient.getInstance();
        if (client != null && client.getConfig() != null) {
            client.getConfig().save();
        }
    }

    /** 保存配置并立即热同步快捷键（供自定义快捷命令管理页即时生效）。 */
    public static void saveAndSyncKeybinds() {
        ToolsClient client = ToolsClient.getInstance();
        if (client != null && client.getConfig() != null) {
            ToolsConfig cfg = client.getConfig();
            cfg.save();
            ToolsKeyMappings.syncFromConfig(cfg);
        }
    }

    /**
     * 执行一条自定义快捷命令。
     * 以 {@code /} 开头自动走 {@code sendCommand}；其余（如 MCDR {@code !!here} 或普通聊天）走 {@code sendChat}。
     */
    public static boolean executeCustomCommand(CustomCommandBind cmd) {
        if (cmd == null || !cmd.isEnabled()) {
            return false;
        }
        String raw = cmd.getCommand();
        if (!CustomCommandBind.isValidCommandText(raw)) {
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.getConnection() == null) {
            ToastWidget.showError("未进入游戏世界");
            return false;
        }
        long nowNs = System.nanoTime();
        Long lastNs = LAST_CUSTOM_CMD_MS.get(cmd.getId());
        if (lastNs != null && (nowNs - lastNs) / 1_000_000L < CUSTOM_CMD_COOLDOWN_MS) {
            return false;
        }
        String payload = cmd.normalizedPayload();
        if (payload.isEmpty()) {
            return false;
        }
        if (LAST_CUSTOM_CMD_MS.size() > 128) {
            LAST_CUSTOM_CMD_MS.entrySet().removeIf(e -> (nowNs - e.getValue()) / 1_000_000L > 60_000L);
        }
        LAST_CUSTOM_CMD_MS.put(cmd.getId(), nowNs);
        boolean isSlash = cmd.isSlashCommand();
        mc.execute(() -> {
            try {
                if (mc.player != null && mc.getConnection() != null) {
                    if (isSlash) {
                        mc.getConnection().sendCommand(payload);
                        ToolsClient.LOGGER.info("已执行自定义命令 [{}]: /{}", cmd.displayName(), payload);
                    } else {
                        mc.getConnection().sendChat(payload);
                        ToolsClient.LOGGER.info("已发送自定义聊天命令 [{}]: {}", cmd.displayName(), payload);
                    }
                    mc.player.sendOverlayMessage(Component.literal("[VMTools] 已发送: " + cmd.displayName()));
                }
            } catch (Throwable t) {
                ToolsClient.LOGGER.error("发送自定义快捷命令失败: {}", cmd.displayName(), t);
            }
        });
        return true;
    }

    /** 打开独立的生电辅助快捷开关面板。 */
    public static void openScreen() {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.gui.screen() == null) {
            mc.gui.setScreen(new TechnicalAssistScreen(null));
        }
    }

    /** 打开自定义快捷命令管理页面。 */
    public static void openCustomCommandsScreen() {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null) {
            mc.gui.setScreen(new CustomCommandsScreen(mc.gui.screen()));
        }
    }
}
