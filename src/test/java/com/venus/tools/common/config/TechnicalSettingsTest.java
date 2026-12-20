package com.venus.tools.common.config;

import com.venus.tools.escape.AutoEscapeConfig;
import com.venus.tools.escape.HealthMonitorConfig;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 生电辅助配置区块、新增默认未绑定快捷键及模型条目单元测试。
 */
class TechnicalSettingsTest {

    @Test
    void defaultsAndSanitizeWorkSafely() {
        TechnicalSettings s = new TechnicalSettings();
        assertFalse(s.isDroppedItemHighlightEnabled());
        assertTrue(s.isHighlightDroppedItems());
        assertTrue(s.isHighlightBoats());
        assertTrue(s.isHighlightMinecarts());
        assertFalse(s.isNoEntityPush());
        assertFalse(s.isNoFluidPush());
        assertEquals("#FFAA00", s.getDroppedItemColorHex());
        assertEquals(0x00FFAA00, s.resolveDroppedItemRgb());
        assertEquals("#38BDF8", s.getBoatColorHex());
        assertEquals(0x0038BDF8, s.resolveBoatRgb());
        assertEquals("#4ADE80", s.getMinecartColorHex());
        assertEquals(0x004ADE80, s.resolveMinecartRgb());
        assertEquals(0.38f, s.getDroppedItemBoxSize(), 1e-5f);

        s.setBoatColorHex("bad");
        assertEquals(TechnicalSettings.DEFAULT_BOAT_COLOR, s.getBoatColorHex());
        s.setMinecartColorHex("12ab34");
        assertEquals("#12AB34", s.getMinecartColorHex());

        // 回归保护：resolve*Rgb() 返回 0x00RRGGBB，合成 ARGB 时必须补全高 8 位 Alpha
        int fillArgb = com.venus.tools.technical.DroppedItemHighlightRenderer.toArgb(s.resolveDroppedItemRgb(), 0.30f);
        int lineArgb = com.venus.tools.technical.DroppedItemHighlightRenderer.toArgb(s.resolveBoatRgb(), 0.88f);
        assertEquals(76, (fillArgb >>> 24) & 0xFF);
        assertEquals(0x00FFAA00, fillArgb & 0x00FFFFFF);
        assertEquals(224, (lineArgb >>> 24) & 0xFF);
        assertEquals(0x0038BDF8, lineArgb & 0x00FFFFFF);

        s.setDroppedItemColorHex("not-a-hex");
        assertEquals(TechnicalSettings.DEFAULT_DROPPED_ITEM_COLOR, s.getDroppedItemColorHex());

        s.setDroppedItemColorHex("55ffaa");
        assertEquals("#55FFAA", s.getDroppedItemColorHex());
        assertEquals(0x0055FFAA, s.resolveDroppedItemRgb());

        s.setDroppedItemFillAlpha(9.9f);
        assertEquals(0.90f, s.getDroppedItemFillAlpha(), 1e-5f);
        s.setDroppedItemBoxSize(0.01f);
        assertEquals(0.20f, s.getDroppedItemBoxSize(), 1e-5f);
        s.setDroppedItemMaxDistance(9999);
        assertEquals(512, s.getDroppedItemMaxDistance());
        s.setDroppedItemMaxCount(1);
        assertEquals(64, s.getDroppedItemMaxCount());
    }

    @Test
    void newKeybindsDefaultToUnboundAndWaypointEnderchestHasDefault() {
        KeybindSettings kb = new KeybindSettings();
        assertEquals("", kb.getEnderchest());
        assertEquals("", kb.getOpenTechnical());

        kb.setEnderchest("key.keyboard.e");
        kb.setOpenTechnical("key.keyboard.u");
        kb.sanitize();
        assertEquals("key.keyboard.e", kb.getEnderchest());
        assertEquals("key.keyboard.u", kb.getOpenTechnical());

        WaypointSettings wp = new WaypointSettings();
        assertEquals("enderchest", wp.getEnderchestCommand());
        wp.setEnderchestCommand("   ");
        assertEquals("enderchest", wp.getEnderchestCommand());
    }

    @Test
    void configModelIncludesTechnicalTabAndNewBindings() {
        ToolsConfig tools = new ToolsConfig();
        List<ConfigEntry<?>> entries = ToolsConfigModel.buildEntries(
                tools, new AutoEscapeConfig(), new HealthMonitorConfig(), null);

        assertTrue(entries.stream().anyMatch(e -> e.id().equals("keybind.enderchest")));
        assertTrue(entries.stream().anyMatch(e -> e.id().equals("keybind.open_technical")));
        assertTrue(entries.stream().anyMatch(e -> e.id().equals("waypoint.enderchest_command")));
        assertTrue(entries.stream().anyMatch(e ->
                e.category() == ConfigEntry.TabCategory.TECHNICAL && e.id().equals("technical.dropped_item_highlight")));
        assertTrue(entries.stream().anyMatch(e ->
                e.category() == ConfigEntry.TabCategory.TECHNICAL && e.id().equals("technical.highlight_render_mode")));
        assertTrue(entries.stream().anyMatch(e ->
                e.category() == ConfigEntry.TabCategory.TECHNICAL && e.id().equals("technical.custom_commands")));
        assertTrue(entries.stream().anyMatch(e ->
                e.category() == ConfigEntry.TabCategory.TECHNICAL && e.id().equals("technical.highlight_boats")));
        assertTrue(entries.stream().anyMatch(e ->
                e.category() == ConfigEntry.TabCategory.TECHNICAL && e.id().equals("technical.highlight_minecarts")));
        assertTrue(entries.stream().anyMatch(e ->
                e.category() == ConfigEntry.TabCategory.TECHNICAL && e.id().equals("technical.no_entity_push")));
        assertTrue(entries.stream().anyMatch(e ->
                e.category() == ConfigEntry.TabCategory.TECHNICAL && e.id().equals("technical.no_fluid_push")));
    }

    @Test
    void highlightRenderModeAndCustomCommandBindBehaveSafely() {
        TechnicalSettings s = new TechnicalSettings();
        assertEquals(TechnicalSettings.HighlightRenderMode.FILLED_AND_OUTLINE, s.getHighlightRenderMode());
        assertEquals(TechnicalSettings.HighlightRenderMode.OUTLINE_ONLY, s.getHighlightRenderMode().next());
        assertEquals(TechnicalSettings.HighlightRenderMode.FILLED_AND_OUTLINE,
                s.getHighlightRenderMode().next().next());

        s.setHighlightRenderMode(null);
        assertEquals(TechnicalSettings.HighlightRenderMode.FILLED_AND_OUTLINE, s.getHighlightRenderMode());

        com.venus.tools.technical.CustomCommandBind slash = new com.venus.tools.technical.CustomCommandBind(
                "c1", "调刻速", "/tick rate 20", "key.keyboard.f6", true);
        assertTrue(slash.isSlashCommand());
        assertEquals("tick rate 20", slash.normalizedPayload());
        assertEquals("调刻速", slash.displayName());

        com.venus.tools.technical.CustomCommandBind chat = new com.venus.tools.technical.CustomCommandBind(
                "c2", "", "!!here", "key.keyboard.h", true);
        assertFalse(chat.isSlashCommand());
        assertEquals("!!here", chat.normalizedPayload());
        assertEquals("!!here", chat.displayName());

        assertFalse(com.venus.tools.technical.CustomCommandBind.isValidCommandText("   "));
        assertFalse(com.venus.tools.technical.CustomCommandBind.isValidCommandText("hello\n/op"));

        // 重复 ID 应在 sanitize 时自动重生成以防快捷键槽位冲突
        com.venus.tools.technical.CustomCommandBind dup = new com.venus.tools.technical.CustomCommandBind(
                "c1", "重复", "!!qb", "", true);
        s.getCustomCommands().add(slash);
        s.getCustomCommands().add(dup);
        s.sanitize();
        assertEquals(2, s.getCustomCommands().size());
        assertNotEquals(s.getCustomCommands().get(0).getId(), s.getCustomCommands().get(1).getId());
    }
}
