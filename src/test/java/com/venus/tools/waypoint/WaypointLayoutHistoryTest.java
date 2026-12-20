package com.venus.tools.waypoint;

import com.venus.tools.waypoint.gui.WaypointLayoutHistory;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 路径点布局多级撤回历史与新建分组防重叠算法单元测试。
 */
class WaypointLayoutHistoryTest {

    @Test
    void multiStepUndoRespectsOrderDedupAndCap() {
        WaypointLayoutHistory history = new WaypointLayoutHistory(3);
        assertFalse(history.canUndo());
        assertNull(history.undo());

        WaypointLayoutHistory.LayoutSnapshot s1 = snap("g1", 10, 40);
        WaypointLayoutHistory.LayoutSnapshot s2 = snap("g1", 20, 40);
        WaypointLayoutHistory.LayoutSnapshot s3 = snap("g1", 30, 40);
        WaypointLayoutHistory.LayoutSnapshot s4 = snap("g1", 40, 40);

        assertTrue(history.push(s1));
        assertFalse(history.push(snap("g1", 10, 40)), "与栈顶完全相同的快照不应重复压栈");
        assertTrue(history.push(s2));
        assertTrue(history.push(s3));
        assertEquals(3, history.size());

        // 超出上限时应淘汰最早的 s1
        assertTrue(history.push(s4));
        assertEquals(3, history.size());
        assertEquals(s4, history.undo());
        assertEquals(s3, history.undo());
        assertEquals(s2, history.undo());
        assertFalse(history.canUndo());
        assertNull(history.undo());
    }

    @Test
    void newGroupAvoidsExistingWindowAtTopLeft() {
        List<WaypointLayoutHistory.Bounds> existing = List.of(
                new WaypointLayoutHistory.Bounds(12, 38, 124, 96)
        );
        int[] pos = WaypointLayoutHistory.findNonOverlappingPosition(
                existing, 124, 34, 12,
                4, 38, 500, 300, 340,
                6, 8);

        assertFalse(existing.get(0).intersects(pos[0], pos[1], 124, 34, 6, 8),
                "新分组位置不应与左上角已有分组重叠: (" + pos[0] + ", " + pos[1] + ")");
    }

    @Test
    void newGroupAvoidsDiagonallyDraggedWindows() {
        List<WaypointLayoutHistory.Bounds> existing = List.of(
                new WaypointLayoutHistory.Bounds(12, 38, 124, 100),
                new WaypointLayoutHistory.Bounds(100, 80, 124, 100),
                new WaypointLayoutHistory.Bounds(142, 38, 124, 60)
        );
        int[] pos = WaypointLayoutHistory.findNonOverlappingPosition(
                existing, 124, 34, 12,
                4, 38, 500, 300, 340,
                6, 8);

        for (WaypointLayoutHistory.Bounds b : existing) {
            assertFalse(b.intersects(pos[0], pos[1], 124, 34, 6, 8),
                    "新分组应避开任意自由拖放的已有窗口 " + b + "，但落在 (" + pos[0] + ", " + pos[1] + ")");
        }
    }

    @Test
    void fullViewportFallsBackToCascadedClampedPosition() {
        List<WaypointLayoutHistory.Bounds> existing = List.of(
                new WaypointLayoutHistory.Bounds(12, 38, 124, 120)
        );
        int[] pos = WaypointLayoutHistory.findNonOverlappingPosition(
                existing, 124, 60, 12,
                4, 38, 140, 120, 130,
                6, 8);

        assertTrue(pos[0] >= 4 && pos[0] <= 140);
        assertTrue(pos[1] >= 38 && pos[1] <= 120);
        assertTrue(pos[0] != 12 || pos[1] != 38, "视口塞满时应阶梯错开而非原位死叠");
    }

    private static WaypointLayoutHistory.LayoutSnapshot snap(String id, int x, int y) {
        return new WaypointLayoutHistory.LayoutSnapshot(
                Map.of("wp_" + id, new WaypointLayoutHistory.WindowRect(x, y, true, 124, 176)),
                List.of("wp_" + id)
        );
    }
}
