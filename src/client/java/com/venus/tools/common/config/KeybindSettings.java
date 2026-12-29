package com.venus.tools.common.config;

import com.venus.tools.common.keybind.ModKeybind;

/**
 * 模组内置快捷键绑定配置区块（脱离 MC 原版按键设置，直接在模组统一设置内管理并支持组合键）。
 */
public final class KeybindSettings {

    public static final String DEFAULT_OPEN_SETTINGS = "key.keyboard.v+key.keyboard.m";
    public static final String DEFAULT_OPEN_WAYPOINTS = "key.keyboard.m";
    public static final String DEFAULT_OPEN_WARDROBE = "key.keyboard.k";
    public static final String DEFAULT_PING = "key.mouse.middle";
    public static final String DEFAULT_EMOTE_WHEEL = "key.keyboard.g";
    public static final String DEFAULT_OPEN_KEYMAP_MEMORY = "";
    public static final String DEFAULT_ENDERCHEST = "";
    public static final String DEFAULT_OPEN_TECHNICAL = "";
    public static final String DEFAULT_OPEN_MARKZONE = "";

    private String openSettings = DEFAULT_OPEN_SETTINGS;
    private String openWaypoints = DEFAULT_OPEN_WAYPOINTS;
    private String openWardrobe = DEFAULT_OPEN_WARDROBE;
    private String ping = DEFAULT_PING;
    private String emoteWheel = DEFAULT_EMOTE_WHEEL;
    private String openKeymapMemory = DEFAULT_OPEN_KEYMAP_MEMORY;
    private String enderchest = DEFAULT_ENDERCHEST;
    private String openTechnical = DEFAULT_OPEN_TECHNICAL;
    private String openMarkZone = DEFAULT_OPEN_MARKZONE;

    public void sanitize() {
        openSettings = sanitizeOrDefault(openSettings, DEFAULT_OPEN_SETTINGS);
        openWaypoints = sanitizeOrDefault(openWaypoints, DEFAULT_OPEN_WAYPOINTS);
        openWardrobe = sanitizeOrDefault(openWardrobe, DEFAULT_OPEN_WARDROBE);
        ping = sanitizeOrDefault(ping, DEFAULT_PING);
        emoteWheel = sanitizeOrDefault(emoteWheel, DEFAULT_EMOTE_WHEEL);
        openKeymapMemory = sanitizeOrDefault(openKeymapMemory, DEFAULT_OPEN_KEYMAP_MEMORY);
        enderchest = sanitizeOrDefault(enderchest, DEFAULT_ENDERCHEST);
        openTechnical = sanitizeOrDefault(openTechnical, DEFAULT_OPEN_TECHNICAL);
        openMarkZone = sanitizeOrDefault(openMarkZone, DEFAULT_OPEN_MARKZONE);
    }

    private static String sanitizeOrDefault(String raw, String fallback) {
        if (raw == null) {
            return fallback;
        }
        if (raw.isBlank()) {
            return "";
        }
        String norm = ModKeybind.normalize(raw);
        return norm.isEmpty() ? fallback : norm;
    }

    public String getOpenSettings() {
        return openSettings == null ? "" : openSettings;
    }

    public void setOpenSettings(String openSettings) {
        this.openSettings = ModKeybind.normalize(openSettings);
    }

    public String getOpenWaypoints() {
        return openWaypoints == null ? "" : openWaypoints;
    }

    public void setOpenWaypoints(String openWaypoints) {
        this.openWaypoints = ModKeybind.normalize(openWaypoints);
    }

    public String getOpenWardrobe() {
        return openWardrobe == null ? "" : openWardrobe;
    }

    public void setOpenWardrobe(String openWardrobe) {
        this.openWardrobe = ModKeybind.normalize(openWardrobe);
    }

    public String getPing() {
        return ping == null ? "" : ping;
    }

    public void setPing(String ping) {
        this.ping = ModKeybind.normalize(ping);
    }

    public String getEmoteWheel() {
        return emoteWheel == null ? "" : emoteWheel;
    }

    public void setEmoteWheel(String emoteWheel) {
        this.emoteWheel = ModKeybind.normalize(emoteWheel);
    }

    public String getOpenKeymapMemory() {
        return openKeymapMemory == null ? "" : openKeymapMemory;
    }

    public void setOpenKeymapMemory(String openKeymapMemory) {
        this.openKeymapMemory = ModKeybind.normalize(openKeymapMemory);
    }

    public String getEnderchest() {
        return enderchest == null ? "" : enderchest;
    }

    public void setEnderchest(String enderchest) {
        this.enderchest = ModKeybind.normalize(enderchest);
    }

    public String getOpenTechnical() {
        return openTechnical == null ? "" : openTechnical;
    }

    public void setOpenTechnical(String openTechnical) {
        this.openTechnical = ModKeybind.normalize(openTechnical);
    }

    public String getOpenMarkZone() {
        return openMarkZone == null ? "" : openMarkZone;
    }

    public void setOpenMarkZone(String openMarkZone) {
        this.openMarkZone = ModKeybind.normalize(openMarkZone);
    }
}
