package com.venus.tools.common.config;

import java.util.Locale;

/**
 * 模组全局界面外观主题（包含 7 套精心调校的配色与材质质感）。
 */
public enum UiTheme {

    MC_VANILLA("mc_vanilla", "vmtools.ui.theme.mc_vanilla"),
    OAK_WOOD("oak_wood", "vmtools.ui.theme.oak_wood"),
    DARK_GREEN("dark_green", "vmtools.ui.theme.dark_green"),
    FROST_BLUE("frost_blue", "vmtools.ui.theme.frost_blue"),
    AMETHYST("amethyst", "vmtools.ui.theme.amethyst"),
    GOLD_OBSIDIAN("gold_obsidian", "vmtools.ui.theme.gold_obsidian"),
    IVORY_LIGHT("ivory_light", "vmtools.ui.theme.ivory_light");

    private final String id;
    private final String translationKey;

    UiTheme(String id, String translationKey) {
        this.id = id;
        this.translationKey = translationKey;
    }

    public String id() {
        return id;
    }

    public String translationKey() {
        return translationKey;
    }

    /** 循环切换到下一个主题。 */
    public UiTheme next() {
        UiTheme[] all = values();
        return all[(ordinal() + 1) % all.length];
    }

    /** 按配置 ID 解析主题；未知值或空值安全回退为原版风格。 */
    public static UiTheme byId(String raw) {
        if (raw == null || raw.isBlank()) {
            return MC_VANILLA;
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        for (UiTheme theme : values()) {
            if (theme.id.equals(normalized)) {
                return theme;
            }
        }
        return MC_VANILLA;
    }
}
