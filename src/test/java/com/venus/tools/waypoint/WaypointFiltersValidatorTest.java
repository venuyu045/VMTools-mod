package com.venus.tools.waypoint;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** R9 辅助纯逻辑单测：筛选、表单校验、分组排序操作。 */
class WaypointFiltersValidatorTest {

    @Test
    void filter_matchesWaypointAndGroup() {
        WaypointGroup group = new WaypointGroup("矿洞");
        Waypoint wp = new Waypoint("入口", "/res tp mine", group.getId());
        group.addWaypoint(wp);

        assertTrue(WaypointFilters.matchesWaypoint(wp, "入口"));
        assertTrue(WaypointFilters.matchesWaypoint(wp, "MINE"));
        assertFalse(WaypointFilters.matchesWaypoint(wp, "村庄"));
        assertTrue(WaypointFilters.groupMatches(group, "矿洞"));
        assertTrue(WaypointFilters.groupMatches(group, "mine"));
        assertFalse(WaypointFilters.groupMatches(group, "村庄"));
        assertEquals(1, WaypointFilters.filterGroups(List.of(group), "矿洞").size());
        assertEquals(1, WaypointFilters.filterWaypoints(group, "入口").size());
        assertTrue(WaypointFilters.matchesWaypoint(wp, "   "));
    }

    @Test
    void validator_waypointForm() {
        WaypointGroup group = new WaypointGroup("组");
        Waypoint wp = new Waypoint("同名", "/home", group.getId());
        group.addWaypoint(wp);

        assertNotNull(WaypointValidator.validateWaypointName("   "));
        assertNotNull(WaypointValidator.validateWaypointName("x".repeat(WaypointValidator.MAX_NAME_LENGTH + 1)));
        assertNotNull(WaypointValidator.validateWaypointName("同名", group, null));
        assertNull(WaypointValidator.validateWaypointName("同名", group, wp.getId()), "编辑自己不算重名");
        assertNotNull(WaypointValidator.validateCommand(""));
        assertNotNull(WaypointValidator.validateCommand("a\nb"));
        assertNotNull(WaypointValidator.validateCommand("x".repeat(WaypointValidator.MAX_COMMAND_LENGTH + 1)));
        assertNull(WaypointValidator.validateCommand("/res tp home"));
    }

    @Test
    void validator_groupForm() {
        WaypointGroup a = new WaypointGroup("常用");
        assertNotNull(WaypointValidator.validateGroupName("常用", List.of(a), null));
        assertNull(WaypointValidator.validateGroupName("常用", List.of(a), a.getId()));
        assertNull(WaypointValidator.validateGroupName("新名字", List.of(a), null));
        assertNotNull(WaypointValidator.validateGroupName("", List.of(a), null));
    }

    @Test
    void groupOrder_moveUpDown_rewritesList() {
        WaypointGroup a = new WaypointGroup("a");
        WaypointGroup b = new WaypointGroup("b");
        WaypointGroup c = new WaypointGroup("c");
        List<WaypointGroup> groups = new java.util.ArrayList<>(List.of(a, b, c));

        assertTrue(WaypointGroupOrder.moveDown(groups, a.getId()));
        assertEquals(List.of("b", "a", "c"), groups.stream().map(WaypointGroup::getName).toList());
        assertEquals(0, groups.get(0).getSortOrder());
        assertEquals(1, groups.get(1).getSortOrder());
        assertTrue(WaypointGroupOrder.moveUp(groups, a.getId()));
        assertEquals("a", groups.get(0).getName());
        assertFalse(WaypointGroupOrder.moveUp(groups, groups.get(0).getId()));
    }
}
