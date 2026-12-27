package com.venus.tools.common.config;

import com.venus.tools.escape.AutoEscapeConfig;
import com.venus.tools.escape.HealthMonitorConfig;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 统一配置模型（{@link ConfigEntry} / {@link ConfigSession} / {@link ToolsConfigModel}）单元测试。
 */
class ConfigEntryAndSessionTest {

    @Test
    void toolsConfigModelShouldCoverAllSixTabsAndBindFields() {
        ToolsConfig tools = new ToolsConfig();
        AutoEscapeConfig escape = new AutoEscapeConfig();
        HealthMonitorConfig health = new HealthMonitorConfig();

        List<ConfigEntry<?>> entries = ToolsConfigModel.buildEntries(tools, escape, health, null);
        assertTrue(entries.size() >= 45);

        for (ConfigEntry.TabCategory tab : ConfigEntry.TabCategory.values()) {
            boolean hasTab = entries.stream().anyMatch(e -> e.category() == tab);
            assertTrue(hasTab, "缺失分类页条目: " + tab);
        }

        ConfigSession session = new ConfigSession(entries);
        assertEquals(0, session.modifiedCount());

        @SuppressWarnings("unchecked")
        ConfigEntry<UiTheme> themeEntry = (ConfigEntry<UiTheme>) find(entries, "common.ui_theme");
        @SuppressWarnings("unchecked")
        ConfigEntry<String> tpEntry = (ConfigEntry<String>) find(entries, "waypoint.quick_tp_command");
        @SuppressWarnings("unchecked")
        ConfigEntry<Boolean> voidEntry = (ConfigEntry<Boolean>) find(entries, "escape.void.enabled");
        @SuppressWarnings("unchecked")
        ConfigEntry<List<String>> mutedEntry = (ConfigEntry<List<String>>) find(entries, "ping.muted_players");

        assertTrue(session.setDraft(themeEntry, UiTheme.DEEPSLATE));
        assertTrue(session.setDraft(tpEntry, "/tp {player}"));
        assertTrue(session.setDraft(voidEntry, false));
        assertTrue(session.setDraft(mutedEntry, List.of("uuid-1=BadPlayer")));

        assertEquals(4, session.modifiedCount());
        assertTrue(session.isModifiedFromDefault(themeEntry));
        assertTrue(session.isModifiedFromDefault(tpEntry));

        // 写回前原对象不应受影响
        assertEquals(UiTheme.OAK_WOOD, tools.getCommon().getUiTheme());
        assertTrue(escape.isEnabled());

        assertTrue(session.applyAll());
        assertEquals(UiTheme.DEEPSLATE, tools.getCommon().getUiTheme());
        assertEquals("/tp {player}", tools.getWaypoint().getQuickTeleportCommand());
        assertFalse(escape.isEnabled());
        assertEquals("BadPlayer", tools.getPing().getMutedPlayers().get("uuid-1"));
    }

    @Test
    void sessionShouldSupportValidationCrossTabSearchModifiedFilterAndReset() {
        ToolsConfig tools = new ToolsConfig();
        AutoEscapeConfig escape = new AutoEscapeConfig();
        HealthMonitorConfig health = new HealthMonitorConfig();

        List<ConfigEntry<?>> entries = ToolsConfigModel.buildEntries(tools, escape, health, null);
        ConfigSession session = new ConfigSession(entries);

        @SuppressWarnings("unchecked")
        ConfigEntry<String> voidThreshold = (ConfigEntry<String>) find(entries, "escape.void.threshold");

        // 无效数字输入应被拦截，阻止保存
        assertFalse(session.setDraft(voidThreshold, "not-a-number"));
        assertTrue(session.hasInvalidEntries());
        assertFalse(session.applyAll());

        // 恢复合法输入后可保存
        assertTrue(session.setDraft(voidThreshold, "-120.5"));
        assertFalse(session.hasInvalidEntries());
        assertTrue(session.applyAll());
        assertEquals(-120.5, escape.getThreshold(), 1e-6);

        // null 分类（全部设置标签页）应返回全部分类下的全部设置项
        List<ConfigEntry<?>> allTabEntries = session.filter(null, "", false);
        assertEquals(entries.size(), allTabEntries.size());

        // 仅显示已修改过滤
        List<ConfigEntry<?>> modOnly = session.filter(ConfigEntry.TabCategory.GENERAL, "", true);
        assertTrue(modOnly.isEmpty());

        // 非空搜索应跨全标签页匹配
        List<ConfigEntry<?>> searchCrossTab = session.filter(ConfigEntry.TabCategory.GENERAL, "虚空", false);
        assertTrue(searchCrossTab.stream().anyMatch(e -> e.id().equals("escape.void.enabled")));

        // 单行 Reset 与全部恢复默认
        session.resetEntry(voidThreshold);
        assertFalse(session.isModifiedFromDefault(voidThreshold));
        assertEquals("-70.0", session.getDraft(voidThreshold));

        @SuppressWarnings("unchecked")
        ConfigEntry<Integer> pingDist = (ConfigEntry<Integer>) find(entries, "ping.max_distance");
        session.setDraft(pingDist, 256);
        assertEquals(1, session.modifiedCount());
        session.resetAllToDefaults();
        assertEquals(0, session.modifiedCount());
    }

    private static ConfigEntry<?> find(List<ConfigEntry<?>> entries, String id) {
        return entries.stream()
                .filter(e -> e.id().equals(id))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Missing entry: " + id));
    }
}
