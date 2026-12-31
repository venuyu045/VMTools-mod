package com.venus.tools.waypoint;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 路径点 / 分组筛选的纯逻辑（R9）。
 *
 * <p>旧 GUI 每个绘制循环里复制粘贴同一段 {@code name.contains || command.contains}，
 * 既难维护又漏了“按分组名搜索”。统一收在这里，GUI 只调一行。
 */
public final class WaypointFilters {

    private WaypointFilters() {
    }

    /** 关键字是否匹配单个路径点（名称或命令，忽略大小写）。空关键字视为匹配。 */
    public static boolean matchesWaypoint(Waypoint waypoint, String keyword) {
        if (waypoint == null) {
            return false;
        }
        if (isBlank(keyword)) {
            return true;
        }
        String lower = keyword.trim().toLowerCase(Locale.ROOT);
        return contains(waypoint.getName(), lower) || contains(waypoint.getCommand(), lower);
    }

    /** 分组是否可见：空关键字全可见；否则分组名或任一途径点匹配即可见。 */
    public static boolean groupMatches(WaypointGroup group, String keyword) {
        if (group == null) {
            return false;
        }
        if (isBlank(keyword)) {
            return true;
        }
        String lower = keyword.trim().toLowerCase(Locale.ROOT);
        if (contains(group.getName(), lower)) {
            return true;
        }
        for (Waypoint wp : group.getWaypoints()) {
            if (matchesWaypoint(wp, keyword)) {
                return true;
            }
        }
        return false;
    }

    /** 返回分组内匹配的路径点（不修改原列表）。 */
    public static List<Waypoint> filterWaypoints(WaypointGroup group, String keyword) {
        List<Waypoint> result = new ArrayList<>();
        if (group == null) {
            return result;
        }
        for (Waypoint wp : group.getWaypoints()) {
            if (matchesWaypoint(wp, keyword)) {
                result.add(wp);
            }
        }
        return result;
    }

    /** 返回匹配的分组（不修改原列表）。 */
    public static List<WaypointGroup> filterGroups(List<WaypointGroup> groups, String keyword) {
        List<WaypointGroup> result = new ArrayList<>();
        if (groups == null) {
            return result;
        }
        for (WaypointGroup group : groups) {
            if (groupMatches(group, keyword)) {
                result.add(group);
            }
        }
        return result;
    }

    /** 按分组颜色筛选。{@code color == null} 表示不筛。 */
    public static List<WaypointGroup> filterByColor(List<WaypointGroup> groups, WaypointColor color) {
        List<WaypointGroup> result = new ArrayList<>();
        if (groups == null) {
            return result;
        }
        for (WaypointGroup group : groups) {
            if (color == null || group.getColor() == color) {
                result.add(group);
            }
        }
        return result;
    }

    private static boolean isBlank(String keyword) {
        return keyword == null || keyword.trim().isEmpty();
    }

    private static boolean contains(String value, String lowerKeyword) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(lowerKeyword);
    }
}
