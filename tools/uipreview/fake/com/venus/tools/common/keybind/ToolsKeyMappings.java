package com.venus.tools.common.keybind;

/**
 * UI 预览器用的快捷键名称替身。
 */
public final class ToolsKeyMappings {

    public static final String KEY_NAME_WAYPOINT = "V";
    public static final String KEY_NAME_WARDROBE = "K";
    public static final String KEY_NAME_PING = "G";

    private ToolsKeyMappings() {
    }

    public static String waypointKeyName() {
        return KEY_NAME_WAYPOINT;
    }

    public static String wardrobeKeyName() {
        return KEY_NAME_WARDROBE;
    }

    public static String pingKeyName() {
        return KEY_NAME_PING;
    }
}
