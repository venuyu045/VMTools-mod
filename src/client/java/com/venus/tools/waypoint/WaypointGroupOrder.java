package com.venus.tools.waypoint;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 分组排序纯逻辑（R9）：按 {@link WaypointGroup#getSortOrder()} 稳定排序、
 * 上下移动、把 sortOrder 归一化为 0..n-1。
 */
public final class WaypointGroupOrder {

    private WaypointGroupOrder() {
    }

    /** 返回按 sortOrder 升序的副本；同值保持原列表顺序（List.sort 是稳定排序）。 */
    public static List<WaypointGroup> sortedCopy(List<WaypointGroup> groups) {
        List<WaypointGroup> copy = new ArrayList<>(groups == null ? List.of() : groups);
        copy.sort(Comparator.comparingInt(WaypointGroup::getSortOrder));
        return copy;
    }

    /** 原地按 sortOrder 升序排序（稳定）。 */
    public static void sortByOrder(List<WaypointGroup> groups) {
        if (groups == null) {
            return;
        }
        groups.sort(Comparator.comparingInt(WaypointGroup::getSortOrder));
    }

    /** 把 sortOrder 依次重写为 0..n-1（保存后不留下重复/空洞）。 */
    public static void normalize(List<WaypointGroup> groups) {
        if (groups == null) {
            return;
        }
        for (int i = 0; i < groups.size(); i++) {
            WaypointGroup group = groups.get(i);
            if (group != null) {
                group.setSortOrder(i);
            }
        }
    }

    /** 在 groups 中把指定分组上移一位（交换列表元素）；已到顶部返回 false。 */
    public static boolean moveUp(List<WaypointGroup> groups, String groupId) {
        int index = indexOf(groups, groupId);
        if (index <= 0) {
            return false;
        }
        WaypointGroup current = groups.get(index);
        groups.set(index, groups.get(index - 1));
        groups.set(index - 1, current);
        normalize(groups);
        return true;
    }

    /** 在 groups 中把指定分组下移一位；已到底部返回 false。 */
    public static boolean moveDown(List<WaypointGroup> groups, String groupId) {
        int index = indexOf(groups, groupId);
        if (index < 0 || index >= groups.size() - 1) {
            return false;
        }
        WaypointGroup current = groups.get(index);
        groups.set(index, groups.get(index + 1));
        groups.set(index + 1, current);
        normalize(groups);
        return true;
    }

    private static int indexOf(List<WaypointGroup> groups, String groupId) {
        if (groups == null || groupId == null) {
            return -1;
        }
        for (int i = 0; i < groups.size(); i++) {
            WaypointGroup group = groups.get(i);
            if (group != null && groupId.equals(group.getId())) {
                return i;
            }
        }
        return -1;
    }
}
