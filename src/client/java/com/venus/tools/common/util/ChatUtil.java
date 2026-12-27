package com.venus.tools.common.util;

import com.venus.tools.ToolsClient;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * 聊天栏 / 动作栏 / 命令发送工具。
 *
 * <p><b>合并说明</b>：合并前三份实现各有取舍，这里取并集：
 * <ul>
 *   <li>VMFashion 版提供 {@link #prefixed(Component)} 与 Component 重载（i18n 规范）；</li>
 *   <li>VMTools 版提供 {@code sendCommand} / {@code sendMessage}（合并后 {@code TeleportService}
 *       会改用它们，消掉自己手写的一份）；</li>
 *   <li>VMPing 版的 {@code showMessage} / {@code showRaw} 保留为别名，
 *       避免改标点侧迁移过来的调用点。</li>
 * </ul>
 *
 * <p>玩家可见文案一律用 {@link Component#translatable} 传进来；
 * {@link String} 重载只留给"内容本身不是文案"的场景（例如拼接了第三方异常文本），
 * 新代码不要再用它写中文。
 */
public final class ChatUtil {

    /** 聊天栏前缀。合并后统一成 {@code [VMTools]}，与模组名一致。 */
    private static final String PREFIX = "[VMTools] ";

    private ChatUtil() {
    }

    // ==================== 命令与聊天 ====================

    /**
     * 发送命令到服务器（不显示在聊天栏）。
     *
     * @param command 可以带前导 {@code /}，内部会去掉
     */
    public static void sendCommand(String command) {
        if (command == null || command.isBlank()) {
            return;
        }
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || client.getConnection() == null) {
            return;
        }
        // 去掉前后空白与开头的 /
        String trimmed = command.trim();
        String normalized = trimmed.startsWith("/") ? trimmed.substring(1).trim() : trimmed;
        if (normalized.isEmpty()) {
            return;
        }
        client.execute(() -> {
            if (client.player != null && client.getConnection() != null) {
                client.getConnection().sendCommand(normalized);
            }
        });
    }

    /** 发送聊天消息（显示在聊天栏）。 */
    public static void sendMessage(String message) {
        if (message == null) {
            return;
        }
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || client.getConnection() == null) {
            return;
        }
        client.execute(() -> {
            if (client.player != null && client.getConnection() != null) {
                client.getConnection().sendChat(message);
            }
        });
    }

    // ==================== 本地提示 ====================

    /**
     * 给一条消息加上 {@code [VMTools] } 前缀。
     *
     * <p>命令反馈走 {@code source.sendFeedback(...)} 而不是聊天栏，但也必须带同一个前缀，
     * 所以前缀的拼装放在这里统一实现，避免两处各写一遍。
     */
    public static Component prefixed(Component message) {
        Component body = message == null ? Component.empty() : message;
        return Component.literal(PREFIX).append(body);
    }

    /** 显示本地提示消息（纯文本重载；内容不是文案时用）。 */
    public static void showLocalMessage(String message) {
        showLocalMessage(Component.literal(message == null ? "" : message));
    }

    /**
     * 显示本地提示消息（可翻译文案，推荐）。
     *
     * @param message 已经构造好的 {@link Component}，例如
     *                {@code Component.translatable("vmtools.chat.login_failed", detail)}
     */
    public static void showLocalMessage(Component message) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null) {
            return;
        }
        Component line = prefixed(message);
        client.execute(() -> {
            if (client.player != null) {
                client.player.sendSystemMessage(line);
            }
        });
    }

    /** 显示动作栏消息（纯文本重载）。 */
    public static void showActionBar(String message) {
        showActionBar(Component.literal(message == null ? "" : message));
    }

    /** 显示动作栏消息（可翻译文案，推荐）。 */
    public static void showActionBar(Component message) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null) {
            return;
        }
        Component line = message == null ? Component.empty() : message;
        client.execute(() -> {
            if (client.player != null) {
                client.player.sendOverlayMessage(line);
            }
        });
    }

    // ==================== 旧名别名（VMPing 侧调用点兼容） ====================

    /** {@link #showLocalMessage(Component)} 的旧名（VMPing 侧沿用）。 */
    public static void showMessage(Component message) {
        showLocalMessage(message);
    }

    /** {@link #showLocalMessage(Component)} 的旧名（VMPing 侧沿用）。 */
    public static void showMessage(String message) {
        showLocalMessage(message);
    }

    /** {@link #showActionBar(Component)} 的旧名（VMPing 侧沿用）。 */
    public static void showRaw(Component message) {
        showActionBar(message);
    }

    /** 记一条 warn 级日志并同时在聊天栏提示（排查问题时常用）。 */
    public static void warn(String message, Object... args) {
        ToolsClient.LOGGER.warn(message, args);
    }
}
