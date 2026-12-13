package com.venus.tools.common.keybind;

import com.venus.tools.common.config.ConfigEntry;
import com.venus.tools.common.config.ConfigSession;
import com.venus.tools.common.config.KeybindSettings;
import com.venus.tools.common.config.ToolsConfig;
import com.venus.tools.common.config.ToolsConfigModel;
import com.venus.tools.escape.AutoEscapeConfig;
import com.venus.tools.escape.HealthMonitorConfig;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 模组内置快捷键与组合键（如 {@code V + M}）纯逻辑单元测试。
 */
class ModKeybindTest {

    @Test
    void parseNormalizeFormatAndValidateShouldWorkForCombosAndMouse() {
        assertEquals(List.of("key.keyboard.v", "key.keyboard.m"),
                ModKeybind.parseKeys("KEY.KEYBOARD.V + key.keyboard.m + key.keyboard.v"));
        assertEquals("key.keyboard.v+key.keyboard.m",
                ModKeybind.normalize("key.keyboard.v + key.keyboard.m"));
        assertEquals("V + M", ModKeybind.formatDisplay("key.keyboard.v+key.keyboard.m"));
        assertEquals("鼠标中键", ModKeybind.formatDisplay("key.mouse.middle"));
        assertEquals("未绑定", ModKeybind.formatDisplay(""));

        assertTrue(ModKeybind.isValid(""));
        assertTrue(ModKeybind.isValid("key.keyboard.v+key.keyboard.m"));
        assertTrue(ModKeybind.isValid("key.mouse.middle"));
        assertFalse(ModKeybind.isValid("invalid_key"));
    }

    @Test
    void comboMatchingShouldRequireAllOtherKeysHeld() {
        List<String> combo = ModKeybind.parseKeys("key.keyboard.v+key.keyboard.m");
        Set<String> heldVOnly = Set.of("key.keyboard.v");

        assertTrue(ModKeybind.matchesPress(combo, "key.keyboard.m", heldVOnly::contains));
        assertFalse(ModKeybind.matchesPress(combo, "key.keyboard.m", Set.of()::contains));
        assertFalse(ModKeybind.matchesPress(combo, "key.keyboard.v", Set.of()::contains));
        assertTrue(ModKeybind.isAllHeld(combo, Set.of("key.keyboard.v", "key.keyboard.m")::contains));
    }

    @Test
    void keybindSettingsDefaultsAndConfigEntriesShouldExposeOpenSettingsVM() {
        KeybindSettings kb = new KeybindSettings();
        assertEquals("key.keyboard.v+key.keyboard.m", kb.getOpenSettings());
        assertEquals("key.keyboard.m", kb.getOpenWaypoints());
        assertEquals("key.keyboard.k", kb.getOpenWardrobe());
        assertEquals("key.mouse.middle", kb.getPing());
        assertEquals("key.keyboard.g", kb.getEmoteWheel());
        assertEquals("", kb.getOpenKeymapMemory());

        ToolsConfig tools = new ToolsConfig();
        List<ConfigEntry<?>> entries = ToolsConfigModel.buildEntries(
                tools, new AutoEscapeConfig(), new HealthMonitorConfig(), null);
        ConfigSession session = new ConfigSession(entries);

        @SuppressWarnings("unchecked")
        ConfigEntry<String> settingsKey = (ConfigEntry<String>) entries.stream()
                .filter(e -> e.id().equals("keybind.open_settings"))
                .findFirst()
                .orElseThrow();

        assertEquals("V + M", settingsKey.formatValue(session.getDraft(settingsKey)));
        assertTrue(session.setDraft(settingsKey, "key.keyboard.left.alt+key.keyboard.s"));
        assertTrue(session.applyAll());
        assertEquals("key.keyboard.left.alt+key.keyboard.s", tools.getKeybinds().getOpenSettings());

        // 清空为未绑定也应合法并可保存
        assertTrue(session.setDraft(settingsKey, ""));
        assertTrue(session.applyAll());
        assertEquals("", tools.getKeybinds().getOpenSettings());
    }
}
