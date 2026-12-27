package com.venus.tools.escape;

import com.venus.tools.common.config.ConfigEntry;
import com.venus.tools.common.config.ConfigSession;
import com.venus.tools.common.config.ToolsConfig;
import com.venus.tools.common.config.ToolsConfigModel;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AutoEscapeLogicTest {

    @Test
    void normalizeCommandTrimsAndStripsLeadingSlash() {
        assertEquals("ehomes home", AutoEscapeManager.normalizeCommand("/ehomes home"));
        assertEquals("ehomes home", AutoEscapeManager.normalizeCommand("  /ehomes home  "));
        assertEquals("res tpconfirm", AutoEscapeManager.normalizeCommand("  / res tpconfirm "));
        assertEquals("home base", AutoEscapeManager.normalizeCommand("home base"));
    }

    @Test
    void normalizeCommandRejectsEmptyOrControlChars() {
        assertNull(AutoEscapeManager.normalizeCommand(null));
        assertNull(AutoEscapeManager.normalizeCommand(""));
        assertNull(AutoEscapeManager.normalizeCommand("   "));
        assertNull(AutoEscapeManager.normalizeCommand(" / "));
        assertNull(AutoEscapeManager.normalizeCommand("/home\n/kill"));
        assertNull(AutoEscapeManager.normalizeCommand("home\tbase"));
    }

    @Test
    void safeConfirmDelayClampsToValidRange() {
        assertEquals(0, AutoEscapeManager.safeConfirmDelayMs(-500));
        assertEquals(0, AutoEscapeManager.safeConfirmDelayMs(0));
        assertEquals(200, AutoEscapeManager.safeConfirmDelayMs(200));
        assertEquals(AutoEscapeConfig.MAX_CONFIRM_DELAY_MS,
                AutoEscapeManager.safeConfirmDelayMs(999_999));
    }

    @Test
    void shouldTriggerAndResetRespectThresholdAndFiniteValues() {
        assertTrue(AutoEscapeManager.shouldTrigger(-70.1, -70.0, false));
        assertFalse(AutoEscapeManager.shouldTrigger(-70.0, -70.0, false));
        assertFalse(AutoEscapeManager.shouldTrigger(-80.0, -70.0, true));
        assertFalse(AutoEscapeManager.shouldTrigger(Double.NaN, -70.0, false));
        assertFalse(AutoEscapeManager.shouldTrigger(-80.0, Double.POSITIVE_INFINITY, false));

        assertTrue(AutoEscapeManager.shouldReset(-70.0, -70.0, true));
        assertTrue(AutoEscapeManager.shouldReset(10.0, -70.0, true));
        assertFalse(AutoEscapeManager.shouldReset(-70.1, -70.0, true));
        assertFalse(AutoEscapeManager.shouldReset(10.0, -70.0, false));
    }

    @Test
    void configsLoadLegacyFallbackAndSaveAtomically(@TempDir Path tempDir) throws Exception {
        Path primary = tempDir.resolve("toolsmod/auto_escape.json");
        Path legacy = tempDir.resolve("vmtools/auto_escape.json");
        Files.createDirectories(legacy.getParent());
        Files.writeString(legacy, """
                {
                  "enabled": true,
                  "threshold": -55.0,
                  "command": " /home safe ",
                  "autoConfirm": false,
                  "confirmCommand": "res tpconfirm",
                  "confirmDelay": -100
                }
                """);

        AutoEscapeConfig loaded = AutoEscapeConfig.loadFrom(primary, legacy);
        assertTrue(loaded.isEnabled());
        assertEquals(-55.0, loaded.getThreshold());
        assertEquals(" /home safe ", loaded.getCommand());
        assertEquals(0, loaded.getConfirmDelay());

        loaded.setConfirmDelay(350);
        loaded.saveTo(primary);
        assertTrue(Files.exists(primary));

        AutoEscapeConfig reloaded = AutoEscapeConfig.loadFrom(primary, legacy);
        assertEquals(350, reloaded.getConfirmDelay());

        // 损坏的 JSON 文件不应抛异常，应回退到默认配置（enabled 默认开启）
        Files.writeString(primary, "{broken json");
        AutoEscapeConfig fallback = AutoEscapeConfig.loadFrom(primary, legacy);
        assertTrue(fallback.isEnabled());
        assertEquals(AutoEscapeConfig.DEFAULT_THRESHOLD, fallback.getThreshold());

        // HealthMonitorConfig 同理
        Path hpPrimary = tempDir.resolve("toolsmod/health_monitor.json");
        Path hpLegacy = tempDir.resolve("vmtools/health_monitor.json");
        Files.createDirectories(hpLegacy.getParent());
        Files.writeString(hpLegacy, "{\"enabled\":true,\"threshold\":-5.0,\"confirmDelay\":999999}");
        HealthMonitorConfig hp = HealthMonitorConfig.loadFrom(hpPrimary, hpLegacy);
        assertTrue(hp.isEnabled());
        assertEquals(HealthMonitorConfig.DEFAULT_THRESHOLD, hp.getThreshold());
        assertEquals(HealthMonitorConfig.MAX_CONFIRM_DELAY_MS, hp.getConfirmDelay());
    }

    @Test
    @SuppressWarnings("unchecked")
    void configSessionCategoryApplyAndReloadKeepOtherDraftsIntact() {
        ToolsConfig toolsCfg = new ToolsConfig();
        AutoEscapeConfig escapeCfg = new AutoEscapeConfig();
        HealthMonitorConfig healthCfg = new HealthMonitorConfig();
        List<ConfigEntry<?>> entries = ToolsConfigModel.buildEntries(toolsCfg, escapeCfg, healthCfg, null);
        ConfigSession session = new ConfigSession(entries);

        ConfigEntry<Boolean> voidEnabled = (ConfigEntry<Boolean>) entries.stream()
                .filter(e -> e.id().equals("escape.void.enabled")).findFirst().orElseThrow();
        ConfigEntry<Boolean> toastEnabled = (ConfigEntry<Boolean>) entries.stream()
                .filter(e -> e.id().equals("common.toast_enabled")).findFirst().orElseThrow();

        session.setDraft(voidEnabled, false);
        session.setDraft(toastEnabled, false);

        assertTrue(session.hasUnsavedChangesInCategory(ConfigEntry.TabCategory.ESCAPE));
        assertTrue(session.applyCategory(ConfigEntry.TabCategory.ESCAPE));
        assertFalse(escapeCfg.isEnabled());
        assertTrue(toolsCfg.getCommon().isToastEnabled(), "不应误写非 ESCAPE 分类");
        assertFalse(session.hasUnsavedChangesInCategory(ConfigEntry.TabCategory.ESCAPE));

        // 模拟子面板直接改写底层配置后返回，reloadCategory 应同步 ESCAPE 但保留其他分类草稿
        escapeCfg.setEnabled(true);
        session.reloadCategory(ConfigEntry.TabCategory.ESCAPE);
        assertTrue(session.getDraft(voidEnabled));
        assertFalse(session.getDraft(toastEnabled), "应保留 GENERAL 分类未保存草稿");
    }
}
