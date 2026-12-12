package com.venus.tools.waypoint;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 路径点领域模型与 {@link WaypointIO} 导入导出纯逻辑测试。
 */
class WaypointModelAndIOTest {

    @Test
    void shouldAutoConfirmShouldRespectPerWaypointOverrideOrFallbackToGlobal() {
        Waypoint wp = new Waypoint("家园", "/home", "g1");
        assertNull(wp.getAutoConfirm());
        assertTrue(wp.shouldAutoConfirm(true));
        assertFalse(wp.shouldAutoConfirm(false));

        wp.setAutoConfirm(Boolean.FALSE);
        assertFalse(wp.shouldAutoConfirm(true));

        wp.setAutoConfirm(Boolean.TRUE);
        assertTrue(wp.shouldAutoConfirm(false));
    }

    @Test
    void groupMoveWaypointAndUsageTrackingShouldWork() {
        WaypointGroup group = new WaypointGroup("常用");
        Waypoint a = new Waypoint("A", "/home a", group.getId());
        Waypoint b = new Waypoint("B", "/home b", group.getId());
        Waypoint c = new Waypoint("C", "/home c", group.getId());
        group.addWaypoint(a);
        group.addWaypoint(b);
        group.addWaypoint(c);

        // toIndex 表示插入目标位置索引（3 表示移动到末尾）
        group.moveWaypoint(0, 3);
        assertEquals(List.of(b, c, a), group.getWaypoints());
        group.moveWaypoint(2, 0);
        assertEquals(List.of(a, b, c), group.getWaypoints());

        a.recordUse();
        assertEquals(1, a.getUseCount());
        assertNotNull(a.getLastUsedAt());
    }

    @Test
    void exportAndImportShouldRoundTripGroupsAndWaypoints(@TempDir Path tempDir) {
        WaypointGroup g = new WaypointGroup("矿洞");
        g.setColor(WaypointColor.CYAN);
        Waypoint w1 = new Waypoint("主矿", "/res tp mine1", g.getId());
        w1.setColor(WaypointColor.YELLOW);
        g.addWaypoint(w1);

        Path exportFile = tempDir.resolve("waypoints_export.json");
        assertTrue(WaypointIO.exportToFile(exportFile, List.of(g)));
        assertTrue(Files.exists(exportFile));

        List<WaypointGroup> imported = WaypointIO.importFromFile(exportFile);
        assertNotNull(imported);
        assertEquals(1, imported.size());
        assertEquals("矿洞", imported.get(0).getName());
        assertEquals(WaypointColor.CYAN, imported.get(0).getColor());
        assertEquals(1, imported.get(0).getWaypointCount());
        assertEquals("主矿", imported.get(0).getWaypoints().get(0).getName());
        assertEquals("/res tp mine1", imported.get(0).getWaypoints().get(0).getCommand());
        assertEquals(WaypointColor.YELLOW, imported.get(0).getWaypoints().get(0).getColor());
    }
}
