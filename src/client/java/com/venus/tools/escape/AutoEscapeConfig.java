package com.venus.tools.escape;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.venus.tools.common.path.ToolsPaths;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * 自动逃脱功能配置
 */
public class AutoEscapeConfig {

    private static final Logger LOGGER = LoggerFactory.getLogger("VMTools/AutoEscape");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    public static final double DEFAULT_THRESHOLD = -70.0;
    public static final int MAX_CONFIRM_DELAY_MS = 60_000;

    private static Path configPath() {
        return ToolsPaths.autoEscapeConfig();
    }

    private static Path legacyConfigPath() {
        return ToolsPaths.legacyVMToolsDir().resolve("auto_escape.json");
    }

    // ==================== 配置项 ====================

    // 是否启用自动逃脱功能（默认开启，防止新装用户因未手动打开而漏触发）
    private boolean enabled = true;

    // Y 坐标阈值
    private double threshold = DEFAULT_THRESHOLD;

    // 触发后执行的命令
    private String command = "/ehomes home";

    // 是否自动确认（发送命令后自动执行确认命令）
    private boolean autoConfirm = true;

    // 确认命令
    private String confirmCommand = "res tpconfirm";

    // 确认命令延迟（毫秒）
    private int confirmDelay = 200;

    /**
     * 从文件加载配置（优先读取 config/toolsmod/，不存在时回退旧目录 config/vmtools/）
     */
    public static AutoEscapeConfig load() {
        return loadFrom(configPath(), legacyConfigPath());
    }

    static AutoEscapeConfig loadFrom(Path primaryPath, Path legacyPath) {
        Path target = Files.exists(primaryPath) ? primaryPath
                : (legacyPath != null && Files.exists(legacyPath) ? legacyPath : null);
        if (target != null) {
            try {
                String json = Files.readString(target);
                AutoEscapeConfig config = GSON.fromJson(json, AutoEscapeConfig.class);
                // Gson 对空文件或 "null" 内容会返回 null，必须回退到默认配置
                if (config == null) {
                    LOGGER.warn("自动逃脱配置文件内容为空（{}），使用默认配置", target);
                    return new AutoEscapeConfig();
                }
                config.sanitize();
                LOGGER.info("自动逃脱配置文件已加载（{}）: enabled={}, threshold={}, command={}",
                        target, config.enabled, config.threshold, config.command);
                return config;
            } catch (Exception e) {
                LOGGER.warn("加载自动逃脱配置文件失败（{}），使用默认配置", target, e);
            }
        }
        return new AutoEscapeConfig();
    }

    /**
     * 保存配置到文件（原子写入 config/toolsmod/auto_escape.json）
     */
    public void save() {
        saveTo(configPath());
    }

    void saveTo(Path path) {
        sanitize();
        Path tmp = path.resolveSibling(path.getFileName() + ".tmp");
        try {
            if (path.getParent() != null) {
                Files.createDirectories(path.getParent());
            }
            Files.writeString(tmp, GSON.toJson(this));
            try {
                Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            LOGGER.warn("保存自动逃脱配置文件失败（{}）", path, e);
            try {
                Files.deleteIfExists(tmp);
            } catch (IOException ignored) {
            }
        }
    }

    /**
     * 规范化并收敛越界配置值
     */
    public void sanitize() {
        if (!Double.isFinite(threshold)) {
            threshold = DEFAULT_THRESHOLD;
        }
        if (command == null) {
            command = "";
        }
        if (confirmCommand == null) {
            confirmCommand = "";
        }
        confirmDelay = Math.max(0, Math.min(confirmDelay, MAX_CONFIRM_DELAY_MS));
    }

    // Getters and Setters

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public double getThreshold() {
        return threshold;
    }

    public void setThreshold(double threshold) {
        this.threshold = Double.isFinite(threshold) ? threshold : DEFAULT_THRESHOLD;
    }

    public String getCommand() {
        return command;
    }

    public void setCommand(String command) {
        this.command = command == null ? "" : command;
    }

    public boolean isAutoConfirm() {
        return autoConfirm;
    }

    public void setAutoConfirm(boolean autoConfirm) {
        this.autoConfirm = autoConfirm;
    }

    public String getConfirmCommand() {
        return confirmCommand;
    }

    public void setConfirmCommand(String confirmCommand) {
        this.confirmCommand = confirmCommand == null ? "" : confirmCommand;
    }

    public int getConfirmDelay() {
        return confirmDelay;
    }

    public void setConfirmDelay(int confirmDelay) {
        this.confirmDelay = Math.max(0, Math.min(confirmDelay, MAX_CONFIRM_DELAY_MS));
    }
}
