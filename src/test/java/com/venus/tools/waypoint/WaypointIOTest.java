package com.venus.tools.waypoint;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * R9 路径点导入导出纯逻辑单测：单分组导出 JSON 往返、非法文件名字符清洗、
 * 旧全量文件兼容、空分组、排序字段。
 */
class WaypointIOTest {

    private static WaypointGroup sampleGroup() {
        WaypointGroup group = new WaypointGroup("矿洞 <1>");
        group.setColor(WaypointColor.CYAN);
        group.setSortOrder(7);
        group.setExpanded(false);
        Waypoint wp = new Waypoint("入口", "/res tp mine", group.getId());
        wp.setColor(WaypointColor.RED);
        wp.setAutoConfirm(true);
        wp.setUseCount(3);
        wp.setCreatedAt(LocalDateTime.of(2026, 1, 2, 3, 4, 5));
        group.addWaypoint(wp);
        return group;
    }

    @Test
    void singleGroupExport_jsonRoundTrip() {
        WaypointGroup group = sampleGroup();
        String json = WaypointIO.exportGroupToJson(group);
        assertNotNull(json);

        JsonObject root = JsonParser.parseString(json).getAsJsonObject();
        assertEquals(WaypointIO.FORMAT_ID, root.get("format").getAsString());
        assertEquals(WaypointIO.FORMAT_VERSION, root.get("formatVersion").getAsInt());
        assertEquals(WaypointIO.EXPORT_TYPE_GROUP, root.get("exportType").getAsString());

        JsonObject groupObj = root.getAsJsonObject("group");
        assertNotNull(groupObj, "单分组导出应带 group 元信息块");
        assertEquals("矿洞 <1>", groupObj.get("name").getAsString());
        assertEquals("CYAN", groupObj.get("color").getAsString());
        assertEquals(7, groupObj.get("sortOrder").getAsInt());
        assertFalse(groupObj.get("expanded").getAsBoolean());
        assertEquals(1, groupObj.getAsJsonArray("waypoints").size());

        List<WaypointGroup> back = WaypointIO.importFromJson(json);
        assertNotNull(back);
        assertEquals(1, back.size());
        WaypointGroup got = back.get(0);
        assertEquals("矿洞 <1>", got.getName());
        assertEquals(WaypointColor.CYAN, got.getColor());
        assertEquals(7, got.getSortOrder());
        assertFalse(got.isExpanded());
        assertEquals(1, got.getWaypointCount());
        Waypoint wp = got.getWaypoints().get(0);
        assertEquals("入口", wp.getName());
        assertEquals("/res tp mine", wp.getCommand());
        assertEquals(WaypointColor.RED, wp.getColor());
        assertEquals(Boolean.TRUE, wp.getAutoConfirm());
        assertEquals(3, wp.getUseCount());
        assertEquals(LocalDateTime.of(2026, 1, 2, 3, 4, 5), wp.getCreatedAt());
    }

    @Test
    void sanitizeFileName_illegalChars() {
        String raw = "a\\b/c:d*e?f\"g<h>i|j";
        assertEquals("a_b_c_d_e_f_g_h_i_j", WaypointIO.sanitizeFileName(raw));
        assertEquals("未命名分组", WaypointIO.sanitizeFileName("   "));
        assertEquals("未命名分组", WaypointIO.sanitizeFileName(null));
        assertEquals("_CON", WaypointIO.sanitizeFileName("CON"));
        assertEquals("名字", WaypointIO.sanitizeFileName(" 名字. "));

        String fileName = WaypointIO.buildSingleGroupFileName("a/b:c",
                LocalDateTime.of(2026, 12, 28, 15, 30, 0));
        assertEquals("vmtools-waypoint-a_b_c-20261228-153000.json", fileName);
        for (char c : new char[]{'\\', '/', ':', '*', '?', '"', '<', '>', '|'}) {
            assertFalse(fileName.indexOf(c) >= 0, "文件名不应包含非法字符: " + c);
        }
    }

    @Test
    void legacyFullFile_compatible() {
        String oldJson = """
                {
                  "version": "1.0",
                  "exportDate": "2025-01-01T12:00:00",
                  "modVersion": "1.0.0",
                  "groups": [
                    {
                      "name": "常用地点",
                      "color": "BLUE",
                      "waypoints": [
                        {"name": "家", "command": "/home", "color": "GREEN", "createdAt": "2025-01-01T12:00:00"}
                      ]
                    }
                  ]
                }
                """;
        List<WaypointGroup> groups = WaypointIO.importFromJson(oldJson);
        assertNotNull(groups);
        assertEquals(1, groups.size());
        assertEquals("常用地点", groups.get(0).getName());
        assertEquals(WaypointColor.BLUE, groups.get(0).getColor());
        assertEquals(1, groups.get(0).getWaypointCount());
        assertEquals("家", groups.get(0).getWaypoints().get(0).getName());
        assertEquals("/home", groups.get(0).getWaypoints().get(0).getCommand());
        assertEquals(0, groups.get(0).getSortOrder(), "旧文件缺 sortOrder 应回退 0");
    }

    @Test
    void exportAll_should_be_importable_new_format() {
        WaypointGroup group = sampleGroup();
        String json = WaypointIO.exportAllToJson(List.of(group));
        JsonObject root = JsonParser.parseString(json).getAsJsonObject();
        assertEquals("all", root.get("exportType").getAsString());
        assertEquals(1, root.getAsJsonArray("groups").size());
        List<WaypointGroup> back = WaypointIO.importFromJson(json);
        assertNotNull(back);
        assertEquals(1, back.size());
        assertEquals(7, back.get(0).getSortOrder());
    }

    @Test
    void emptyGroup_exportReturnsNoFile(@TempDir Path dir) throws Exception {
        WaypointGroup empty = new WaypointGroup("空分组");
        assertTrue(WaypointIO.isEmptyGroup(empty));
        assertNull(WaypointIO.exportGroupToJson(empty));

        Path file = dir.resolve("empty.json");
        assertFalse(WaypointIO.exportGroupToFile(file, empty));
        assertFalse(Files.exists(file), "空分组不应生成导出文件");
    }

    @Test
    void singleGroupExport_fileRoundTrip(@TempDir Path dir) throws Exception {
        WaypointGroup group = sampleGroup();
        Path file = dir.resolve("group.json");
        assertTrue(WaypointIO.exportGroupToFile(file, group));
        assertTrue(Files.exists(file));
        List<WaypointGroup> back = WaypointIO.importFromFile(file);
        assertNotNull(back);
        assertEquals(1, back.size());
        assertEquals("矿洞 <1>", back.get(0).getName());
    }

    @Test
    void brokenJson_returnsNull() {
        assertNull(WaypointIO.importFromJson("{not json"));
        assertNull(WaypointIO.importFromJson(""));
        assertNull(WaypointIO.importFromJson(null));
    }

    @Test
    void sortOrder_stableSort() {
        WaypointGroup a = new WaypointGroup("a");
        a.setSortOrder(2);
        WaypointGroup b = new WaypointGroup("b");
        b.setSortOrder(1);
        WaypointGroup c = new WaypointGroup("c");
        c.setSortOrder(2);
        List<WaypointGroup> sorted = WaypointGroupOrder.sortedCopy(List.of(a, b, c));
        assertEquals(List.of("b", "a", "c"), sorted.stream().map(WaypointGroup::getName).toList());
    }
}
