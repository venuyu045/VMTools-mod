package com.venus.tools.waypoint;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * R9 重名三种策略（跳过 / 覆盖 / 新建副本）的纯逻辑单测。
 */
class WaypointImportMergerTest {

    private static WaypointGroup group(String name, String... waypointNames) {
        WaypointGroup g = new WaypointGroup(name);
        for (String wpName : waypointNames) {
            g.addWaypoint(new Waypoint(wpName, "/cmd " + wpName, g.getId()));
        }
        return g;
    }

    @Test
    void skip_duplicateWaypoint() {
        List<WaypointGroup> existing = new ArrayList<>();
        WaypointGroup old = group("常用", "入口");
        old.getWaypoints().get(0).setCommand("/old");
        existing.add(old);

        WaypointGroup incoming = group("常用", "入口", "新点");
        incoming.getWaypoints().get(0).setCommand("/new");

        WaypointImportMerger.Result r = WaypointImportMerger.merge(
                existing, List.of(incoming), WaypointImportStrategy.SKIP);

        assertEquals(1, existing.size());
        assertEquals(2, existing.get(0).getWaypointCount());
        assertEquals("/old", find(existing.get(0), "入口").getCommand(), "跳过策略不能改原数据");
        assertNotNull(find(existing.get(0), "新点"));
        assertEquals(1, r.skippedWaypoints);
        assertEquals(1, r.addedWaypoints);
    }

    @Test
    void overwrite_sameNameGroup() {
        List<WaypointGroup> existing = new ArrayList<>();
        WaypointGroup old = group("常用", "入口", "旧点");
        old.setColor(WaypointColor.BLUE);
        existing.add(old);

        WaypointGroup incoming = group("常用", "入口");
        incoming.setColor(WaypointColor.RED);
        incoming.setSortOrder(9);
        incoming.getWaypoints().get(0).setCommand("/new");

        WaypointImportMerger.Result r = WaypointImportMerger.merge(
                existing, List.of(incoming), WaypointImportStrategy.OVERWRITE);

        assertEquals(1, existing.size());
        assertEquals(WaypointColor.RED, existing.get(0).getColor());
        assertEquals(9, existing.get(0).getSortOrder());
        assertEquals(1, existing.get(0).getWaypointCount());
        assertEquals("/new", existing.get(0).getWaypoints().get(0).getCommand());
        assertEquals(1, r.overwrittenGroups);
        assertEquals(1, r.overwrittenWaypoints);
    }

    @Test
    void newCopy_sameNameGroup() {
        List<WaypointGroup> existing = new ArrayList<>();
        WaypointGroup old = group("常用", "入口");
        old.setColor(WaypointColor.BLUE);
        existing.add(old);

        WaypointGroup incoming = group("常用", "入口");
        incoming.setColor(WaypointColor.RED);

        WaypointImportMerger.Result r = WaypointImportMerger.merge(
                existing, List.of(incoming), WaypointImportStrategy.NEW_COPY);

        assertEquals(2, existing.size());
        assertEquals("常用", existing.get(0).getName());
        assertEquals(WaypointColor.BLUE, existing.get(0).getColor());
        assertEquals("常用 (副本)", existing.get(1).getName());
        assertEquals(WaypointColor.RED, existing.get(1).getColor());
        assertEquals(1, existing.get(1).getWaypointCount());
        assertEquals(1, r.copiedGroups);

        // 再来一次副本 → 名字继续避让，不能撞名
        WaypointImportMerger.merge(existing, List.of(incoming), WaypointImportStrategy.NEW_COPY);
        assertEquals(3, existing.size());
        assertEquals("常用 (副本2)", existing.get(2).getName());
    }

    @Test
    void noConflict_addGroup() {
        List<WaypointGroup> existing = new ArrayList<>();
        existing.add(group("已有", "a"));
        WaypointImportMerger.Result r = WaypointImportMerger.merge(
                existing, List.of(group("新分组", "b")), WaypointImportStrategy.SKIP);
        assertEquals(2, existing.size());
        assertEquals(1, r.addedGroups);
        assertEquals(1, r.addedWaypoints);
        assertTrue(existing.stream().anyMatch(g -> "新分组".equals(g.getName())));
    }

    private static Waypoint find(WaypointGroup group, String name) {
        return group.getWaypoints().stream()
                .filter(wp -> name.equals(wp.getName()))
                .findFirst().orElse(null);
    }
}
