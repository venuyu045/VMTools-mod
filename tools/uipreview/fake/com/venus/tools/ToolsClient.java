package com.venus.tools;

import com.venus.tools.common.config.ToolsConfig;
import com.venus.tools.escape.AutoEscapeManager;
import com.venus.tools.escape.HealthMonitorManager;
import com.venus.tools.waypoint.WaypointManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * UI 预览器用的 {@link ToolsClient} 无头替身。
 */
public class ToolsClient {

    public static final String MOD_ID = "vmtools";
    public static final String MOD_NAME = "VMTools";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_NAME);

    private static final ToolsClient INSTANCE = new ToolsClient();

    private ToolsConfig config = new ToolsConfig();
    private WaypointManager waypointManager = new WaypointManager();

    public static ToolsClient getInstance() {
        return INSTANCE;
    }

    public static String version() {
        return "5.2.1-preview";
    }

    public ToolsConfig getConfig() {
        return config;
    }

    public void replaceConfig(ToolsConfig newConfig) {
        this.config = newConfig == null ? new ToolsConfig() : newConfig;
    }

    public WaypointManager getWaypointManager() {
        return waypointManager;
    }

    public void setWaypointManager(WaypointManager manager) {
        this.waypointManager = manager == null ? new WaypointManager() : manager;
    }

    public AutoEscapeManager getAutoEscapeManager() {
        return AutoEscapeManager.getInstance();
    }

    public HealthMonitorManager getHealthMonitorManager() {
        return HealthMonitorManager.getInstance();
    }

    public void saveAll() {
    }
}
