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
 * 血量监控管理器 - 核心逻辑类（MC 26.3 Mojang mappings）
 * 监控玩家血量，当低于阈值时触发逃逸命令
 */
public class HealthMonitorManager {
    private static final Logger LOGGER = LoggerFactory.getLogger("VMTools/HealthMonitor");
    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final int MAX_LOG_ENTRIES = 20;
    private static final double RESET_HYSTERESIS_HP = 1.0;
    private static final java.util.concurrent.ScheduledExecutorService CONFIRM_EXECUTOR =
            java.util.concurrent.Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "VMTools-HealthMonitor-Confirm");
                t.setDaemon(true);
                return t;
            });

    private static HealthMonitorManager instance;

    private final HealthMonitorConfig config;
    private boolean triggered = false;
    private boolean invalidCommandWarned = false;
    private final List<String> logEntries = new ArrayList<>();

    private HealthMonitorManager() {
        this.config = HealthMonitorConfig.load();
    }

    /**
     * 获取单例实例
     */
    public static HealthMonitorManager getInstance() {
        if (instance == null) {
            instance = new HealthMonitorManager();
        }
        return instance;
    }

    /**
     * 注册tick事件监听器
     */
    public void register() {
        LOGGER.info("注册血量监控管理器");

        ClientTickEvents.END_CLIENT_TICK.register(this::onClientTick);
    }

    /**
     * 客户端tick回调 - 每tick检查玩家血量
     */
    private void onClientTick(Minecraft client) {
        if (!config.isEnabled()) {
            return;
        }

        if (client.player == null || client.getConnection() == null) {
            return;
        }
        // 死亡 / 创造 / 旁观时不触发低血量逃逸，避免在死亡界面误发逃逸命令
        if (!client.player.isAlive() || client.player.getHealth() <= 0f
                || client.player.isCreative() || client.player.isSpectator()) {
            return;
        }

        float playerHealth = client.player.getHealth();
        double threshold = config.getThreshold();

        // 检查是否需要触发逃逸（仅当命令实际发送成功才锁定 triggered）
        if (AutoEscapeManager.shouldTrigger(playerHealth, threshold, triggered)) {
            if (executeEscapeCommand(client, playerHealth)) {
                triggered = true;
            }
        }

        // 恢复安全范围（带 1 点血量回差，防止在阈值边缘反复触发）
        if (AutoEscapeManager.shouldReset(playerHealth, threshold + RESET_HYSTERESIS_HP, triggered)) {
            triggered = false;
            invalidCommandWarned = false;
            LOGGER.debug("玩家血量已恢复到安全值，重置触发状态");
        }
    }

    /**
     * 执行逃逸命令
     *
     * @return 是否成功发出命令
     */
    private boolean executeEscapeCommand(Minecraft client, float playerHealth) {
        String actualCommand = AutoEscapeManager.normalizeCommand(config.getCommand());
        if (actualCommand == null) {
            if (!invalidCommandWarned) {
                invalidCommandWarned = true;
                LOGGER.warn("血量逃逸命令为空或包含非法字符，跳过执行: '{}'", config.getCommand());
            }
            return false;
        }
        invalidCommandWarned = false;

        var connection = client.getConnection();
        if (connection == null) {
            LOGGER.warn("当前无网络连接，跳过低血量逃逸命令发送");
            return false;
        }

        // 发送命令
        try {
            connection.sendCommand(actualCommand);
            LOGGER.info("执行逃逸命令: /{} (血量={})", actualCommand, String.format("%.1f", playerHealth));
        } catch (Exception e) {
            LOGGER.error("发送逃逸命令失败: /{}", actualCommand, e);
            return false;
        }

        // 显示action bar消息
        String message = String.format("[VMTools] 血量监控已触发: 血量=%.1f", playerHealth);
        client.player.sendOverlayMessage(Component.literal(message));

        // 记录日志
        addLogEntry(playerHealth, actualCommand);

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
        String actualConfirm = AutoEscapeManager.normalizeCommand(config.getConfirmCommand());
        if (actualConfirm == null) {
            LOGGER.warn("确认命令为空或包含非法字符，跳过自动确认: '{}'", config.getConfirmCommand());
            return;
        }

        int delay = AutoEscapeManager.safeConfirmDelayMs(config.getConfirmDelay());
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
    private void addLogEntry(float playerHealth, String command) {
        String timestamp = LocalTime.now().format(TIME_FORMATTER);
        String entry = String.format("[%s] 血量=%.1f → 执行 %s", timestamp, playerHealth, command);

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
        LOGGER.info("血量监控功能已{}", newState ? "启用" : "禁用");

        // 如果禁用功能，重置触发状态
        if (!newState) {
            triggered = false;
        }
    }

    /**
     * 设置血量阈值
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
        LOGGER.info("血量监控配置已保存: enabled={}, threshold={}, command='{}', autoConfirm={}, confirmCommand='{}', confirmDelay={}ms",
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
    public HealthMonitorConfig getConfig() {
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
