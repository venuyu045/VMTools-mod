package com.venus.tools.common.config;

import com.venus.tools.common.gui.ThemePalette;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * {@link UiTheme}、{@link ThemePalette} 与 {@link CommonSettings} 多主题配置纯逻辑单测。
 */
class UiThemeTest {

    @Test
    void byIdAndCycleShouldBeSafeAndDeterministic() {
        assertEquals(UiTheme.MC_VANILLA, UiTheme.byId(null));
        assertEquals(UiTheme.MC_VANILLA, UiTheme.byId(""));
        assertEquals(UiTheme.MC_VANILLA, UiTheme.byId("unknown_theme"));
        assertEquals(UiTheme.OAK_WOOD, UiTheme.byId("oak_wood"));
        assertEquals(UiTheme.DARK_GREEN, UiTheme.byId("  DARK_GREEN "));
        assertEquals(UiTheme.FROST_BLUE, UiTheme.byId("frost_blue"));
        assertEquals(UiTheme.AMETHYST, UiTheme.byId("amethyst"));
        assertEquals(UiTheme.GOLD_OBSIDIAN, UiTheme.byId("gold_obsidian"));
        assertEquals(UiTheme.IVORY_LIGHT, UiTheme.byId("ivory_light"));

        UiTheme cursor = UiTheme.MC_VANILLA;
        for (int i = 0; i < UiTheme.values().length; i++) {
            assertNotNull(ThemePalette.of(cursor));
            assertEquals(cursor, ThemePalette.of(cursor).theme());
            cursor = cursor.next();
        }
        assertEquals(UiTheme.MC_VANILLA, cursor);
    }

    @Test
    void commonSettingsShouldSanitizeThemeAndDefaultToMcVanilla() {
        CommonSettings settings = new CommonSettings();
        assertEquals(UiTheme.MC_VANILLA, settings.getUiTheme());

        settings.setUiTheme(UiTheme.FROST_BLUE);
        assertEquals(UiTheme.FROST_BLUE, settings.getUiTheme());

        settings.setUiTheme(null);
        assertEquals(UiTheme.MC_VANILLA, settings.getUiTheme());

        settings.sanitize();
        assertEquals(UiTheme.MC_VANILLA, settings.getUiTheme());
    }
}
