package com.venus.tools.common.config;

import com.venus.tools.common.keybind.ModKeybind;

/**
 * 模组内置快捷键绑定配置区块（脱离 MC 原版按键设置，直接在模组统一设置内管理并支持组合键）。
 */
public final class KeybindSettings {

    public static final String DEFAULT_OPEN_SETTINGS = "key.keyboard.v+key.keyboard.m";
    public static final String DEFAULT_OPEN_HOME = "key.keyboard.v+key.keyboard.h";
    public static final String DEFAULT_OPEN_WAYPOINTS = "key.keyboard.m";
    public static final String DEFAULT_OPEN_WARDROBE = "key.keyboard.k";
    public static final String DEFAULT_PING = "key.mouse.middle";
    public static final String DEFAULT_EMOTE_WHEEL = "key.keyboard.g";
    public static final String DEFAULT_OPEN_KEYMAP_MEMORY = "";
    public static final String DEFAULT_ENDERCHEST = "";
    public static final String DEFAULT_OPEN_TECHNICAL = "";
    public static final String DEFAULT_TOGGLE_AIR_PLACE = "";
    public static final String DEFAULT_OPEN_BLOCK_SEARCH = "";
    public static final String DEFAULT_OPEN_WAREHOUSE_SEARCH = "";
    public static final String DEFAULT_OPEN_CONTAINER_DEBUG = "";
    public static final String DEFAULT_TOGGLE_CONTAINER_DEBUG = "";
    public static final String DEFAULT_SET_CONTAINER_DEBUG_POS1 = "";
    public static final String DEFAULT_SET_CONTAINER_DEBUG_POS2 = "";
    public static final String DEFAULT_OPEN_MARKZONE = "";

    private String openSettings = DEFAULT_OPEN_SETTINGS;
    private String openHome = DEFAULT_OPEN_HOME;
    private String openWaypoints = DEFAULT_OPEN_WAYPOINTS;
    private String openWardrobe = DEFAULT_OPEN_WARDROBE;
    private String ping = DEFAULT_PING;
    private String emoteWheel = DEFAULT_EMOTE_WHEEL;
    private String openKeymapMemory = DEFAULT_OPEN_KEYMAP_MEMORY;
    private String enderchest = DEFAULT_ENDERCHEST;
    private String openTechnical = DEFAULT_OPEN_TECHNICAL;
    private String toggleAirPlace = DEFAULT_TOGGLE_AIR_PLACE;
    private String openBlockSearch = DEFAULT_OPEN_BLOCK_SEARCH;
    private String openWarehouseSearch = DEFAULT_OPEN_WAREHOUSE_SEARCH;
    private String openContainerDebug = DEFAULT_OPEN_CONTAINER_DEBUG;
    private String toggleContainerDebug = DEFAULT_TOGGLE_CONTAINER_DEBUG;
    private String setContainerDebugPos1 = DEFAULT_SET_CONTAINER_DEBUG_POS1;
    private String setContainerDebugPos2 = DEFAULT_SET_CONTAINER_DEBUG_POS2;
    private String openMarkZone = DEFAULT_OPEN_MARKZONE;

    public void sanitize() {
        openSettings = sanitizeOrDefault(openSettings, DEFAULT_OPEN_SETTINGS);
        openHome = sanitizeOrDefault(openHome, DEFAULT_OPEN_HOME);
        openWaypoints = sanitizeOrDefault(openWaypoints, DEFAULT_OPEN_WAYPOINTS);
        openWardrobe = sanitizeOrDefault(openWardrobe, DEFAULT_OPEN_WARDROBE);
        ping = sanitizeOrDefault(ping, DEFAULT_PING);
        emoteWheel = sanitizeOrDefault(emoteWheel, DEFAULT_EMOTE_WHEEL);
        openKeymapMemory = sanitizeOrDefault(openKeymapMemory, DEFAULT_OPEN_KEYMAP_MEMORY);
        enderchest = sanitizeOrDefault(enderchest, DEFAULT_ENDERCHEST);
        openTechnical = sanitizeOrDefault(openTechnical, DEFAULT_OPEN_TECHNICAL);
        toggleAirPlace = sanitizeOrDefault(toggleAirPlace, DEFAULT_TOGGLE_AIR_PLACE);
        openBlockSearch = sanitizeOrDefault(openBlockSearch, DEFAULT_OPEN_BLOCK_SEARCH);
        openWarehouseSearch = sanitizeOrDefault(openWarehouseSearch, DEFAULT_OPEN_WAREHOUSE_SEARCH);
        openContainerDebug = sanitizeOrDefault(openContainerDebug, DEFAULT_OPEN_CONTAINER_DEBUG);
        toggleContainerDebug = sanitizeOrDefault(toggleContainerDebug, DEFAULT_TOGGLE_CONTAINER_DEBUG);
        setContainerDebugPos1 = sanitizeOrDefault(setContainerDebugPos1, DEFAULT_SET_CONTAINER_DEBUG_POS1);
        setContainerDebugPos2 = sanitizeOrDefault(setContainerDebugPos2, DEFAULT_SET_CONTAINER_DEBUG_POS2);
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

    public String getOpenHome() {
        return openHome == null ? "" : openHome;
    }

    public void setOpenHome(String openHome) {
        this.openHome = ModKeybind.normalize(openHome);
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

    public String getToggleAirPlace() {
        return toggleAirPlace == null ? "" : toggleAirPlace;
    }

    public void setToggleAirPlace(String toggleAirPlace) {
        this.toggleAirPlace = ModKeybind.normalize(toggleAirPlace);
    }

    public String getOpenBlockSearch() {
        return openBlockSearch == null ? "" : openBlockSearch;
    }

    public void setOpenBlockSearch(String openBlockSearch) {
        this.openBlockSearch = ModKeybind.normalize(openBlockSearch);
    }

    public String getOpenWarehouseSearch() {
        return openWarehouseSearch == null ? "" : openWarehouseSearch;
    }

    public void setOpenWarehouseSearch(String openWarehouseSearch) {
        this.openWarehouseSearch = ModKeybind.normalize(openWarehouseSearch);
    }

    public String getOpenContainerDebug() {
        return openContainerDebug == null ? "" : openContainerDebug;
    }

    public void setOpenContainerDebug(String openContainerDebug) {
        this.openContainerDebug = ModKeybind.normalize(openContainerDebug);
    }

    public String getToggleContainerDebug() {
        return toggleContainerDebug == null ? "" : toggleContainerDebug;
    }

    public void setToggleContainerDebug(String toggleContainerDebug) {
        this.toggleContainerDebug = ModKeybind.normalize(toggleContainerDebug);
    }

    public String getSetContainerDebugPos1() {
        return setContainerDebugPos1 == null ? "" : setContainerDebugPos1;
    }

    public void setSetContainerDebugPos1(String setContainerDebugPos1) {
        this.setContainerDebugPos1 = ModKeybind.normalize(setContainerDebugPos1);
    }

    public String getSetContainerDebugPos2() {
        return setContainerDebugPos2 == null ? "" : setContainerDebugPos2;
    }

    public void setSetContainerDebugPos2(String setContainerDebugPos2) {
        this.setContainerDebugPos2 = ModKeybind.normalize(setContainerDebugPos2);
    }

    public String getOpenMarkZone() {
        return openMarkZone == null ? "" : openMarkZone;
    }

    public void setOpenMarkZone(String openMarkZone) {
        this.openMarkZone = ModKeybind.normalize(openMarkZone);
    }
}
