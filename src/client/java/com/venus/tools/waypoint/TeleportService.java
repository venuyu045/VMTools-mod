package com.venus.tools.waypoint;

import com.venus.tools.ToolsClient;
import com.venus.tools.common.config.ToolsConfig;
import com.venus.tools.waypoint.freeze.FreezeManager;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * 传送服务 - 专门处理传送命令发送
 */
public class TeleportService {

    private static final Minecraft client = Minecraft.getInstance();

    /** 命令最大长度，与统一设置页的命令输入上限保持一致 */
    public static final int MAX_COMMAND_LENGTH = 64;

    /** 快捷末影箱命令防连发冷却（毫秒）。 */
    private static final long ENDERCHEST_COOLDOWN_MS = 300L;
    private static volatile long lastEnderchestTriggerMs = 0L;

    /**
     * 发送快捷打开末影箱命令（路径点顶栏按钮与独立快捷键共用）。
     *
     * <p>内置 300ms 防抖冷却，避免长按/键轴抖动连续发送命令刷屏。
     *
     * @return 若已提交命令返回 {@code true}；未进世界、命令非法或处于冷却中返回 {@code false}
     */
    public static boolean sendEnderchestCommand() {
        if (client == null || client.player == null || client.getConnection() == null) {
            ToolsClient.LOGGER.warn("无法打开末影箱：玩家未进入游戏世界");
            return false;
        }
        long now = System.currentTimeMillis();
        if (now - lastEnderchestTriggerMs < ENDERCHEST_COOLDOWN_MS) {
            return false;
        }
        ToolsClient instance = ToolsClient.getInstance();
        String configured = (instance != null && instance.getConfig() != null)
                ? instance.getConfig().getWaypoint().getEnderchestCommand()
                : "enderchest";
        String normalized = normalizeCommand(configured);
        if (normalized == null) {
            normalized = "enderchest";
        }
        lastEnderchestTriggerMs = now;
        final String finalCommand = normalized;
        client.execute(() -> {
            try {
                if (client.player != null && client.getConnection() != null) {
                    client.getConnection().sendCommand(finalCommand);
                    ToolsClient.LOGGER.info("已发送末影箱命令: /{}", finalCommand);
                }
            } catch (Exception e) {
                ToolsClient.LOGGER.error("发送末影箱命令失败", e);
            }
        });
        return true;
    }

    /**
     * 发送传送命令
     *
     * @param command 传送命令（如 /res tp main_city）
     * @return 是否成功发送
     */
    public static boolean sendCommand(String command) {
        if (client == null || client.player == null || client.getConnection() == null) {
            ToolsClient.LOGGER.warn("无法传送：玩家未连接到服务器");
            return false;
        }

        // 确保命令格式正确
        String normalizedCommand = normalizeCommand(command);
        if (normalizedCommand == null) {
            ToolsClient.LOGGER.error("无效的命令格式: {}", command);
            return false;
        }

        // 对延迟传送类命令启用移动冻结（绕过移动检测），时长取设置页配置并支持传送回包提前解除
        if (shouldFreeze(normalizedCommand)) {
            FreezeManager freeze = FreezeManager.getInstance();
            freeze.activate(freeze.resolveConfiguredDurationMs());
        }

        // 发送命令到服务器
        final String finalCommand = normalizedCommand;
        client.execute(() -> {
            if (client.player == null || client.getConnection() == null) {
                ToolsClient.LOGGER.warn("取消发送传送命令：已断开连接");
                return;
            }
            try {
                // 使用 connection.sendCommand 发送命令（不显示在聊天栏）
                client.getConnection().sendCommand(finalCommand);
                ToolsClient.LOGGER.info("已发送传送命令: /{}", finalCommand);

                // 显示成功提示
                client.player.sendOverlayMessage(
                        Component.literal("[VMTools] 已发送传送命令")
                );
            } catch (Exception e) {
                ToolsClient.LOGGER.error("发送命令失败", e);
                if (client.player != null) {
                    client.player.sendOverlayMessage(
                            Component.literal("[VMTools] 传送失败: " + e.getMessage())
                    );
                }
            }
        });

        // 说明：本方法只保证「已提交到客户端主线程执行」，
        // 实际发送结果在异步块内，调用方不应把 true 当作「服务器已收到」。
        return true;
    }

    /**
     * 判断是否应该对该命令启用移动冻结
     * 条件：功能开启 && 命令属于立即开始倒计时的传送命令
     */
    private static boolean shouldFreeze(String normalizedCommand) {
        ToolsClient instance = ToolsClient.getInstance();
        ToolsConfig config = instance == null ? null : instance.getConfig();
        if (config == null || !config.isFreezeEnabled()) {
            return false;
        }
        return shouldFreezeCommand(normalizedCommand);
    }

    /** 纯函数判定命令是否属于立即开始倒计时的传送命令（便于单测）。 */
    public static boolean shouldFreezeCommand(String normalizedCommand) {
        if (normalizedCommand == null || normalizedCommand.isBlank()) {
            return false;
        }
        String lower = normalizedCommand.trim().toLowerCase();
        return lower.equals("res tp") || lower.startsWith("res tp ")
                || lower.equals("res tpconfirm") || lower.startsWith("res tpconfirm ")
                || lower.equals("residence tp") || lower.startsWith("residence tp ")
                || lower.equals("home") || lower.startsWith("home ")
                || lower.equals("back") || lower.startsWith("back ")
                || lower.equals("warp") || lower.startsWith("warp ")
                || lower.equals("spawn") || lower.startsWith("spawn ");
    }

    /**
     * 规范化命令格式
     * 去掉开头的 /，确保命令有效
     */
    public static String normalizeCommand(String command) {
        if (command == null || command.trim().isEmpty()) {
            return null;
        }

        command = command.trim();

        // 去掉开头的 /
        if (command.startsWith("/")) {
            command = command.substring(1).trim();
        }

        // 检查命令是否为空
        if (command.isEmpty()) {
            return null;
        }

        // 拒绝控制字符（换行、回车、制表、NUL 等）。
        // 命令来自路径点数据/导入 JSON，可能被写入 \n 尝试拆分成多条命令，
        // 这里在发送前统一拦截，避免协议层出现意外行为。
        for (int i = 0; i < command.length(); i++) {
            char c = command.charAt(i);
            if (c < 0x20 || c == 0x7F) {
                ToolsClient.LOGGER.warn("命令包含非法控制字符，已拒绝: U+{}", (int) c);
                return null;
            }
        }

        // 命令长度上限（与输入框限制保持一致，防止导入的超长命令）
        if (command.length() > MAX_COMMAND_LENGTH) {
            ToolsClient.LOGGER.warn("命令超长，已拒绝（{} 字符）", command.length());
            return null;
        }

        return command;
    }

    /**
     * 验证命令格式是否有效
     *
     * @param command 命令字符串
     * @return 是否有效
     */
    public static boolean isValidCommand(String command) {
        return normalizeCommand(command) != null;
    }

    /**
     * 获取命令的显示格式（带 / 前缀）
     *
     * @param command 原始命令
     * @return 显示格式
     */
    public static String getDisplayCommand(String command) {
        String normalized = normalizeCommand(command);
        if (normalized == null) {
            return "";
        }
        return "/" + normalized;
    }
}
