package com.venus.tools.escape;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 自动逃脱管理器 - 核心逻辑类（MC 26.3 Mojang mappings）
 * 监控玩家Y坐标，当低于阈值时触发逃逸命令
 */
public class AutoEscapeManager {
    private static final Logger LOGGER = LoggerFactory.getLogger("VMTools/AutoEscape");
    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final int MAX_LOG_ENTRIES = 20;
    private static final double RESET_HYSTERESIS_Y = 2.0;
    private static final java.util.concurrent.ScheduledExecutorService CONFIRM_EXECUTOR =
            java.util.concurrent.Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "VMTools-AutoEscape-Confirm");
                t.setDaemon(true);
                return t;
            });

    private static AutoEscapeManager instance;

    private final AutoEscapeConfig config;
    private boolean triggered = false;
    private boolean invalidCommandWarned = false;
    private final List<String> logEntries = new ArrayList<>();

    private AutoEscapeManager() {
        this.config = AutoEscapeConfig.load();
    }

    /**
     * 获取单例实例
     */
    public static AutoEscapeManager getInstance() {
        if (instance == null) {
            instance = new AutoEscapeManager();
        }
        return instance;
    }

    /**
     * 规范化命令：去除首尾空白、剥离前导斜杠并拒绝控制字符与空命令。
     *
     * @return 可直接传入 {@code sendCommand} 的命令；非法或为空时返回 {@code null}
     */
    public static String normalizeCommand(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        String stripped = trimmed.startsWith("/") ? trimmed.substring(1).trim() : trimmed;
        if (stripped.isEmpty()) {
            return null;
        }
        for (int i = 0; i < stripped.length(); i++) {
            char c = stripped.charAt(i);
            if (c < 0x20 || c == 0x7F) {
                return null;
            }
        }
        return stripped;
    }

    /**
     * 将确认延迟钳制到合法范围 [0, 60000] 毫秒，避免负延迟导致线程异常。
     */
    public static int safeConfirmDelayMs(int delayMs) {
        return Math.max(0, Math.min(delayMs, AutoEscapeConfig.MAX_CONFIRM_DELAY_MS));
    }

    /**
     * 判断当前数值是否应当触发逃逸。
     */
    public static boolean shouldTrigger(double value, double threshold, boolean alreadyTriggered) {
        return Double.isFinite(value) && Double.isFinite(threshold)
                && value < threshold && !alreadyTriggered;
    }

    /**
     * 判断当前数值是否已恢复安全范围并可重置触发状态。
     */
    public static boolean shouldReset(double value, double threshold, boolean alreadyTriggered) {
        return Double.isFinite(value) && Double.isFinite(threshold)
                && value >= threshold && alreadyTriggered;
    }

    /**
     * 注册tick事件监听器
     */
    public void register() {
        LOGGER.info("注册自动逃脱管理器");

        ClientTickEvents.END_CLIENT_TICK.register(this::onClientTick);
    }

    /**
     * 客户端tick回调 - 每tick检查玩家位置
     */
    private void onClientTick(Minecraft client) {
        if (!config.isEnabled()) {
            return;
        }

        if (client.player == null || client.getConnection() == null) {
            return;
        }
        // 创造 / 旁观 / 死亡时不自动触发虚空逃逸，避免建造或观战误传送
        if (!client.player.isAlive() || client.player.isCreative() || client.player.isSpectator()) {
            return;
        }

        double playerY = client.player.getY();
        double threshold = config.getThreshold();

        // 检查是否需要触发逃逸（仅当命令实际发送成功才锁定 triggered）
        if (shouldTrigger(playerY, threshold, triggered)) {
            if (executeEscapeCommand(client, playerY)) {
                triggered = true;
            }
        }

        // 恢复安全范围（带 2 格回差，防止在阈值边缘震荡刷屏）
        if (shouldReset(playerY, threshold + RESET_HYSTERESIS_Y, triggered)) {
            triggered = false;
            invalidCommandWarned = false;
            LOGGER.debug("玩家Y坐标已恢复到安全值，重置触发状态");
        }
    }

    /**
     * 执行逃逸命令
     *
     * @return 是否成功发出命令
     */
    private boolean executeEscapeCommand(Minecraft client, double playerY) {
        String actualCommand = normalizeCommand(config.getCommand());
        if (actualCommand == null) {
            if (!invalidCommandWarned) {
                invalidCommandWarned = true;
                LOGGER.warn("逃逸命令为空或包含非法字符，跳过执行: '{}'", config.getCommand());
            }
            return false;
        }
        invalidCommandWarned = false;

        var connection = client.getConnection();
        if (connection == null) {
            LOGGER.warn("当前无网络连接，跳过自动逃逸命令发送");
            return false;
        }

        // 发送命令
        try {
            connection.sendCommand(actualCommand);
            LOGGER.info("执行逃逸命令: /{} (Y={})", actualCommand, String.format("%.1f", playerY));
        } catch (Exception e) {
            LOGGER.error("发送逃逸命令失败: /{}", actualCommand, e);
            return false;
        }

        // 显示action bar消息
        String message = String.format("[VMTools] 自动逃逸已触发: Y=%.1f", playerY);
        client.player.sendOverlayMessage(Component.literal(message));

        // 记录日志
        addLogEntry(playerY, actualCommand);

        // 如果启用自动确认，延迟发送确认命令
        if (config.isAutoConfirm()) {
            scheduleConfirmCommand(client, connection);
        }
        return true;
    }

    /**
     * 调度确认命令
     */
    private void scheduleConfirmCommand(Minecraft client, Object expectedConnection) {
        String actualConfirm = normalizeCommand(config.getConfirmCommand());
        if (actualConfirm == null) {
            LOGGER.warn("确认命令为空或包含非法字符，跳过自动确认: '{}'", config.getConfirmCommand());
            return;
        }

        int delay = safeConfirmDelayMs(config.getConfirmDelay());
        LOGGER.debug("调度确认命令: /{} (延迟{}ms)", actualConfirm, delay);

        Runnable sendConfirmTask = () -> {
            if (client.player == null || client.getConnection() == null
                    || client.getConnection() != expectedConnection) {
                LOGGER.debug("玩家连接已变化或断开，取消自动确认命令发送");
                return;
            }
            try {
                client.getConnection().sendCommand(actualConfirm);
                LOGGER.info("执行确认命令: /{}", actualConfirm);
            } catch (Exception e) {
                LOGGER.error("发送确认命令失败: /{}", actualConfirm, e);
            }
        };

        if (delay == 0) {
            client.execute(sendConfirmTask);
            return;
        }

        CONFIRM_EXECUTOR.schedule(() -> client.execute(sendConfirmTask),
                delay, java.util.concurrent.TimeUnit.MILLISECONDS);
    }

    public void clearLogs() {
        logEntries.clear();
    }

    /**
     * 添加日志条目
     */
    private void addLogEntry(double playerY, String command) {
        String timestamp = LocalTime.now().format(TIME_FORMATTER);
        String entry = String.format("[%s] Y=%.1f → 执行 %s", timestamp, playerY, command);

        logEntries.add(entry);

        // 保持日志条目数量在最大限制内
        while (logEntries.size() > MAX_LOG_ENTRIES) {
            logEntries.remove(0);
        }

        LOGGER.debug("添加日志条目: {}", entry);
    }

    /**
     * 切换启用状态
     */
    public void toggle() {
        boolean newState = !config.isEnabled();
        config.setEnabled(newState);
        invalidCommandWarned = false;
        saveConfig();
        LOGGER.info("自动逃脱功能已{}", newState ? "启用" : "禁用");

        // 如果禁用功能，重置触发状态
        if (!newState) {
            triggered = false;
        }
    }

    /**
     * 设置Y坐标阈值
     *
     * 注意：本方法由 EditBox 的 responder 驱动，每输入一个字符就会被调用一次。
     * 这里只更新内存，不写磁盘；持久化统一由 {@link #saveConfig()} 在界面关闭时完成，
     * 避免逐字符触发文件 IO。
     */
    public void setThreshold(double threshold) {
        config.setThreshold(threshold);
    }

    /**
     * 设置逃逸命令
     *
     * 同 {@link #setThreshold(double)}，逐字符调用，不在此处写磁盘。
     */
    public void setCommand(String command) {
        config.setCommand(command);
        invalidCommandWarned = false;
    }

    /**
     * 持久化当前配置到磁盘
     */
    public void saveConfig() {
        config.sanitize();
        invalidCommandWarned = false;
        config.save();
        LOGGER.info("自动逃脱配置已保存: enabled={}, threshold={}, command='{}', autoConfirm={}, confirmCommand='{}', confirmDelay={}ms",
                config.isEnabled(), config.getThreshold(), config.getCommand(),
                config.isAutoConfirm(), config.getConfirmCommand(), config.getConfirmDelay());
    }

    /**
     * 设置自动确认状态
     */
    public void setAutoConfirm(boolean autoConfirm) {
        config.setAutoConfirm(autoConfirm);
        saveConfig();
        LOGGER.info("自动确认已{}", autoConfirm ? "启用" : "禁用");
    }

    /**
     * 设置确认命令
     */
    public void setConfirmCommand(String confirmCommand) {
        config.setConfirmCommand(confirmCommand);
        saveConfig();
        LOGGER.info("设置确认命令: {}", confirmCommand);
    }

    /**
     * 设置确认延迟
     */
    public void setConfirmDelay(int confirmDelay) {
        config.setConfirmDelay(confirmDelay);
        saveConfig();
        LOGGER.info("设置确认延迟: {}ms", config.getConfirmDelay());
    }

    /**
     * 获取配置
     */
    public AutoEscapeConfig getConfig() {
        return config;
    }

    /**
     * 获取触发状态
     */
    public boolean isTriggered() {
        return triggered;
    }

    /**
     * 获取日志条目（不可修改视图）
     */
    public List<String> getLogEntries() {
        return Collections.unmodifiableList(logEntries);
    }

    /**
     * 重置触发状态（用于玩家断开连接或世界切换）
     */
    public void resetTriggerState() {
        triggered = false;
        invalidCommandWarned = false;
        LOGGER.debug("重置触发状态");
    }
}
