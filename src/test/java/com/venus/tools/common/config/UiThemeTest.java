package com.venus.tools.common.config;

import com.venus.tools.common.gui.BlockThemeAssets;
import com.venus.tools.common.gui.ThemePalette;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * {@link UiTheme}、{@link ThemePalette}、{@link BlockThemeAssets} 与 {@link CommonSettings}
 * 双方块材质主题（橡木 / 深板岩）纯逻辑单测。
 */
class UiThemeTest {

    @Test
    void byIdAndCycleShouldFallbackToOakAndCoverBothActiveThemes() {
        assertEquals(2, UiTheme.values().length);
        assertEquals(UiTheme.OAK_WOOD, UiTheme.byId(null));
        assertEquals(UiTheme.OAK_WOOD, UiTheme.byId(""));
        assertEquals(UiTheme.OAK_WOOD, UiTheme.byId("unknown_theme"));

        // 已删除或暂缓的旧主题 ID 必须平滑回退为橡木风格
        assertEquals(UiTheme.OAK_WOOD, UiTheme.byId("mc_vanilla"));
        assertEquals(UiTheme.OAK_WOOD, UiTheme.byId("dark_green"));
        assertEquals(UiTheme.OAK_WOOD, UiTheme.byId("frost_blue"));
        assertEquals(UiTheme.OAK_WOOD, UiTheme.byId("amethyst"));
        assertEquals(UiTheme.OAK_WOOD, UiTheme.byId("gold_obsidian"));
        assertEquals(UiTheme.OAK_WOOD, UiTheme.byId("ivory_light"));
        assertEquals(UiTheme.OAK_WOOD, UiTheme.byId("netherrack"));
        assertEquals(UiTheme.OAK_WOOD, UiTheme.byId("end_stone"));

        // 现行 2 套满配主题解析
        assertEquals(UiTheme.OAK_WOOD, UiTheme.byId("oak_wood"));
        assertEquals(UiTheme.DEEPSLATE, UiTheme.byId("  DEEPSLATE "));

        UiTheme cursor = UiTheme.OAK_WOOD;
        for (int i = 0; i < UiTheme.values().length; i++) {
            assertNotNull(ThemePalette.of(cursor));
            assertEquals(cursor, ThemePalette.of(cursor).theme());
            assertNotNull(BlockThemeAssets.forTheme(cursor));
            assertEquals(cursor, BlockThemeAssets.forTheme(cursor).theme());
            cursor = cursor.next();
        }
        assertEquals(UiTheme.OAK_WOOD, cursor);
    }

    @Test
    void commonSettingsShouldSanitizeThemeAndDefaultToOak() {
        CommonSettings settings = new CommonSettings();
        assertEquals(UiTheme.OAK_WOOD, settings.getUiTheme());

        settings.setUiTheme(UiTheme.DEEPSLATE);
        assertEquals(UiTheme.DEEPSLATE, settings.getUiTheme());

        settings.setUiTheme(null);
        assertEquals(UiTheme.OAK_WOOD, settings.getUiTheme());

        settings.sanitize();
        assertEquals(UiTheme.OAK_WOOD, settings.getUiTheme());
    }
}
