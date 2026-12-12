package com.venus.tools.waypoint;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * UI 预览器用的 {@link WaypointManager} 内存替身。
 */
public class WaypointManager {

    private final List<WaypointGroup> groups = new ArrayList<>();

    public void load() {
    }

    public void save() {
    }

    public void addGroup(WaypointGroup group) {
        if (group != null) {
            groups.add(group);
        }
    }

    public boolean removeGroup(String groupId) {
        return groups.removeIf(g -> g.getId().equals(groupId));
    }

    public WaypointGroup findGroup(String groupId) {
        return groups.stream().filter(g -> g.getId().equals(groupId)).findFirst().orElse(null);
    }

    public List<WaypointGroup> getGroups() {
        return groups;
    }

    public List<WaypointGroup> getNonEmptyGroups() {
        return groups.stream().filter(g -> g.getWaypointCount() > 0).toList();
    }

    public boolean addWaypoint(String groupId, Waypoint waypoint) {
        WaypointGroup g = findGroup(groupId);
        if (g == null || waypoint == null) {
            return false;
        }
        waypoint.setGroupId(groupId);
        g.addWaypoint(waypoint);
        return true;
    }

    public boolean removeWaypoint(String groupId, String waypointId) {
        WaypointGroup g = findGroup(groupId);
        return g != null && g.removeWaypoint(waypointId);
    }

    public Waypoint findWaypoint(String waypointId) {
        for (WaypointGroup g : groups) {
            Waypoint wp = g.findWaypoint(waypointId);
            if (wp != null) {
                return wp;
            }
        }
        return null;
    }

    public WaypointGroup findWaypointGroup(String waypointId) {
        for (WaypointGroup g : groups) {
            if (g.findWaypoint(waypointId) != null) {
                return g;
            }
        }
        return null;
    }

    public boolean executeTeleport(Waypoint waypoint) {
        return waypoint != null;
    }

    public List<Waypoint> searchWaypoints(String query) {
        if (query == null || query.isBlank()) {
            return List.of();
        }
        String q = query.trim().toLowerCase(Locale.ROOT);
        List<Waypoint> out = new ArrayList<>();
        for (WaypointGroup g : groups) {
            for (Waypoint wp : g.getWaypoints()) {
                if ((wp.getName() != null && wp.getName().toLowerCase(Locale.ROOT).contains(q))
                        || (wp.getCommand() != null && wp.getCommand().toLowerCase(Locale.ROOT).contains(q))) {
                    out.add(wp);
                }
            }
        }
        return out;
    }

    public int importWaypoints(List<WaypointGroup> imported) {
        if (imported == null) {
            return 0;
        }
        int count = 0;
        for (WaypointGroup g : imported) {
            groups.add(g);
            count += g.getWaypointCount();
        }
        return count;
    }

    public int getTotalWaypointCount() {
        int sum = 0;
        for (WaypointGroup g : groups) {
            sum += g.getWaypointCount();
        }
        return sum;
    }
}
