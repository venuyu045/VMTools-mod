package com.venus.tools.common.path;

import java.nio.file.Path;

/**
 * UI 预览器用的路径替身，指向系统临时目录以避免污染本机游戏配置。
 */
public final class ToolsPaths {

    private static final Path BASE = Path.of(System.getProperty("java.io.tmpdir"), "vmtools-uipreview");

    private ToolsPaths() {
    }

    public static Path configDir() {
        return BASE;
    }

    public static Path root() {
        return BASE.resolve("vmtools");
    }

    public static Path configFile() {
        return root().resolve("config.json");
    }

    public static Path waypoints() {
        return root().resolve("waypoints.json");
    }

    public static Path waypointsBackup() {
        return root().resolve("waypoints.json.bak");
    }

    public static Path autoEscapeConfig() {
        return root().resolve("auto_escape.json");
    }

    public static Path healthMonitorConfig() {
        return root().resolve("health_monitor.json");
    }

    public static Path toolWindows() {
        return root().resolve("tool_windows.json");
    }

    public static Path uiState() {
        return root().resolve("ui_state.json");
    }

    public static Path session() {
        return root().resolve("session.json");
    }

    public static Path loadout() {
        return root().resolve("loadout.json");
    }

    public static Path wardrobe() {
        return root().resolve("wardrobe.json");
    }

    public static Path trustedKeys() {
        return root().resolve("trusted_keys.json");
    }

    public static Path packs() {
        return root().resolve("packs");
    }

    public static Path serverPacks() {
        return root().resolve("server_packs");
    }

    public static Path cache() {
        return root().resolve("cache");
    }

    public static Path packCatalogCache() {
        return root().resolve("pack_catalog.json");
    }

    public static Path exports() {
        return root().resolve("exports");
    }

    public static Path backups() {
        return root().resolve("backups");
    }

    public static Path diag() {
        return root().resolve("diag");
    }
}
