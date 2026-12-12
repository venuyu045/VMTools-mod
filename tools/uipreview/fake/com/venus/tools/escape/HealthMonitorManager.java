package com.venus.tools.escape;

import java.util.ArrayList;
import java.util.List;

/**
 * UI 预览器用的 {@link HealthMonitorManager} 内存替身。
 */
public class HealthMonitorManager {

    private static final HealthMonitorManager INSTANCE = new HealthMonitorManager();

    private final HealthMonitorConfig config = new HealthMonitorConfig();
    private final List<String> logs = new ArrayList<>();

    public static HealthMonitorManager getInstance() {
        return INSTANCE;
    }

    public void toggle() {
        config.setEnabled(!config.isEnabled());
    }

    public void setThreshold(double v) {
        config.setThreshold(v);
    }

    public void setCommand(String cmd) {
        config.setCommand(cmd);
    }

    public void saveConfig() {
    }

    public void setAutoConfirm(boolean v) {
        config.setAutoConfirm(v);
    }

    public void setConfirmCommand(String cmd) {
        config.setConfirmCommand(cmd);
    }

    public void setConfirmDelay(int delay) {
        config.setConfirmDelay(delay);
    }

    public HealthMonitorConfig getConfig() {
        return config;
    }

    public List<String> getLogEntries() {
        return logs;
    }

    public void setLogEntries(List<String> entries) {
        logs.clear();
        if (entries != null) {
            logs.addAll(entries);
        }
    }
}
