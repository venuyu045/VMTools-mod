package com.venus.tools.warehouse;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class WarehouseSearchModelsTest {

    @Test
    void parsesValidAndMalformedEntriesDefensively() {
        String json = """
                {
                  "items": [
                    {
                      "item_id": "minecraft:diamond_block",
                      "display_name": "Block of Diamond",
                      "item_name_zh": "钻石块",
                      "total_count": 120,
                      "warehouses": [
                        {
                          "warehouse_id": "wh-1",
                          "warehouse_name": "主基地仓库",
                          "count": 120,
                          "containers": [
                            { "x": 10, "y": 64, "z": -20, "count": 64, "slot": -1 },
                            { "broken": true }
                          ]
                        }
                      ]
                    },
                    "invalid-entry",
                    { "item_id": "", "display_name": "", "item_name_zh": "" }
                  ],
                  "total": 1
                }
                """;
        List<WarehouseSearchModels.ItemResult> items =
                WarehouseSearchModels.parseItems(JsonParser.parseString(json).getAsJsonObject());
        assertEquals(1, items.size());
        WarehouseSearchModels.ItemResult item = items.get(0);
        assertEquals("钻石块", item.preferredName());
        assertEquals(120, item.totalCount());
        assertEquals(1, item.warehouses().size());
        assertEquals(1, item.warehouses().get(0).containers().size());
        assertEquals("10, 64, -20", item.warehouses().get(0).containers().get(0).coordText());
    }

    @Test
    void filterAndRankSupportsGappedFuzzyChineseQuery() {
        WarehouseSearchModels.ItemResult a = new WarehouseSearchModels.ItemResult(
                "minecraft:diamond_sword", "Diamond Sword", "钻石剑", 5, List.of());
        WarehouseSearchModels.ItemResult b = new WarehouseSearchModels.ItemResult(
                "minecraft:diamond_block", "Block of Diamond", "钻石块", 10, List.of());
        WarehouseSearchModels.ItemResult c = new WarehouseSearchModels.ItemResult(
                "minecraft:iron_block", "Block of Iron", "铁块", 500, List.of());

        List<WarehouseSearchModels.ItemResult> ranked =
                WarehouseSearchModels.filterAndRank(List.of(a, b, c), "钻块");
        assertEquals(1, ranked.size());
        assertEquals("minecraft:diamond_block", ranked.get(0).itemId());
    }

    @Test
    void highlightStoreTogglesAndClearsChests() {
        WarehouseHighlightStore store = new WarehouseHighlightStore();
        assertTrue(store.toggle(1, 64, 2, "钻石块", "主仓", 32));
        assertTrue(store.isHighlighted(1, 64, 2));
        assertEquals(1, store.count());
        assertFalse(store.toggle(1, 64, 2, "钻石块", "主仓", 32));
        assertEquals(0, store.count());

        store.toggle(5, 70, 6, "铁块", "副仓", 64);
        store.clear();
        assertEquals(0, store.count());
        assertEquals(0, store.snapshot().length);
    }

    @Test
    void freshnessLabelHandlesRecentAndMissingTimestamps() {
        WarehouseSearchModels.ContainerLoc none = new WarehouseSearchModels.ContainerLoc(1, 2, 3, 4);
        assertEquals("", none.freshnessLabel());

        String justNow = java.time.Instant.now().minusSeconds(5).toString();
        WarehouseSearchModels.ContainerLoc fresh =
                new WarehouseSearchModels.ContainerLoc(1, 2, 3, 4, justNow, "player");
        assertEquals("刚刚", fresh.freshnessLabel());

        String twoHoursAgo = java.time.Instant.now().minusSeconds(7200).toString();
        WarehouseSearchModels.ContainerLoc older =
                new WarehouseSearchModels.ContainerLoc(1, 2, 3, 4, twoHoursAgo, "scan");
        assertEquals("2h前", older.freshnessLabel());
    }
}
