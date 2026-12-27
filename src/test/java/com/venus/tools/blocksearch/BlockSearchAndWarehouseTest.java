package com.venus.tools.blocksearch;

import com.venus.tools.common.config.TechnicalSettings;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BlockSearchAndWarehouseTest {

    @Test
    void blockSearchStateTogglesMultiSelectWithDistinctColors() {
        BlockSearchState state = new BlockSearchState();
        assertTrue(state.isEmpty());

        assertTrue(state.toggle("minecraft:diamond_ore"));
        assertTrue(state.toggle("minecraft:ancient_debris"));
        assertEquals(2, state.selectedCount());
        assertNotEquals(state.colorOf("minecraft:diamond_ore"), state.colorOf("minecraft:ancient_debris"));

        assertFalse(state.toggle("minecraft:diamond_ore"));
        assertFalse(state.isSelected("minecraft:diamond_ore"));
        assertTrue(state.isSelected("minecraft:ancient_debris"));

        state.clear();
        assertTrue(state.isEmpty());
    }

    @Test
    void technicalSettingsDerivesWarehouseApiAndSanitizesBlockSearchFields() {
        assertEquals("https://www.venusyu045.cn/api/warehouses",
                TechnicalSettings.deriveWarehouseApiBaseUrl("https://www.venusyu045.cn/api/fashion"));
        assertEquals("https://example.com/api/warehouses",
                TechnicalSettings.deriveWarehouseApiBaseUrl("https://example.com/"));
        assertEquals("", TechnicalSettings.deriveWarehouseApiBaseUrl("   "));

        TechnicalSettings cfg = new TechnicalSettings();
        cfg.setWarehouseApiBaseUrl("https://custom.local/api/warehouses///");
        assertEquals("https://custom.local/api/warehouses",
                cfg.resolveWarehouseApiBaseUrl("https://www.venusyu045.cn/api/fashion"));

        cfg.setBlockSearchRadius(999);
        assertEquals(TechnicalSettings.MAX_BLOCK_SEARCH_RADIUS, cfg.getBlockSearchRadius());
        cfg.setBlockSearchMaxResults(1);
        assertEquals(TechnicalSettings.MIN_BLOCK_SEARCH_MAX_RESULTS, cfg.getBlockSearchMaxResults());
        cfg.setBlockSearchFillAlpha(Float.NaN);
        assertEquals(TechnicalSettings.DEFAULT_BLOCK_SEARCH_ALPHA, cfg.getBlockSearchFillAlpha());
    }
}
