package com.venus.tools.waypoint;

import java.util.List;

/**
 * 路径点导入合并的纯逻辑实现（不依赖 Minecraft 类，可 JUnit 单测）。
 *
 * <p>与 {@link WaypointManager#importWaypoints(List, WaypointImportStrategy)} 分开：
 * 这里只操作传入的列表/对象，不做文件 IO，也不调用管理器，便于把三种重名策略的
 * 行为钉死在单测里。
 */
public final class WaypointImportMerger {

    private WaypointImportMerger() {
    }

    /** 合并统计。 */
    public static final class Result {
        /** 新加入的分组数（无冲突）。 */
        public int addedGroups;
        /** 被覆盖的分组数。 */
        public int overwrittenGroups;
        /** 以“副本”形式新建的分组数。 */
        public int copiedGroups;
        /** 冲突而跳过的分组数。 */
        public int skippedGroups;
        public int addedWaypoints;
        public int overwrittenWaypoints;
        public int copiedWaypoints;
        public int skippedWaypoints;

        /** 本次实际写入的路径点数（新增 + 覆盖 + 副本）。 */
        public int totalImported() {
            return addedWaypoints + overwrittenWaypoints + copiedWaypoints;
        }
    }

    /**
     * 把 {@code imported} 合并进 {@code existing}（原地修改 existing）。
     *
     * @param existing 当前分组列表
     * @param imported 导入分组
     * @param strategy 重名策略；null 视作 {@link WaypointImportStrategy#SKIP}
     */
    public static Result merge(List<WaypointGroup> existing, List<WaypointGroup> imported,
                               WaypointImportStrategy strategy) {
        Result result = new Result();
        if (existing == null || imported == null) {
            return result;
        }
        WaypointImportStrategy effective = strategy == null ? WaypointImportStrategy.SKIP : strategy;

        for (WaypointGroup source : imported) {
            if (source == null) {
                continue;
            }
            String name = source.getName() == null ? "" : source.getName().trim();
            WaypointGroup target = findGroupByName(existing, name);

            if (target == null) {
                existing.add(copyGroup(source, name));
                result.addedGroups++;
                result.addedWaypoints += source.getWaypointCount();
                continue;
            }

            switch (effective) {
                case SKIP -> {
                    result.skippedGroups++;
                    for (Waypoint wp : source.getWaypoints()) {
                        if (findWaypointByName(target, wp.getName()) == null) {
                            target.addWaypoint(copyWaypoint(wp, target.getId()));
                            result.addedWaypoints++;
                        } else {
                            result.skippedWaypoints++;
                        }
                    }
                }
                case OVERWRITE -> {
                    target.setColor(source.getColor());
                    target.setSortOrder(source.getSortOrder());
                    target.setExpanded(source.isExpanded());
                    target.getWaypoints().clear();
                    for (Waypoint wp : source.getWaypoints()) {
                        target.addWaypoint(copyWaypoint(wp, target.getId()));
                    }
                    result.overwrittenGroups++;
                    result.overwrittenWaypoints += source.getWaypointCount();
                }
                case NEW_COPY -> {
                    WaypointGroup copy = copyGroup(source, uniqueCopyName(existing, name));
                    existing.add(copy);
                    result.copiedGroups++;
                    result.copiedWaypoints += copy.getWaypointCount();
                }
                default -> {
                    // 未来枚举扩展：保守跳过，不动现有数据
                    result.skippedGroups++;
                }
            }
        }
        return result;
    }

    private static WaypointGroup findGroupByName(List<WaypointGroup> groups, String name) {
        for (WaypointGroup group : groups) {
            if (group != null && equalsName(group.getName(), name)) {
                return group;
            }
        }
        return null;
    }

    private static Waypoint findWaypointByName(WaypointGroup group, String name) {
        for (Waypoint wp : group.getWaypoints()) {
            if (wp != null && equalsName(wp.getName(), name)) {
                return wp;
            }
        }
        return null;
    }

    private static boolean equalsName(String a, String b) {
        String left = a == null ? "" : a.trim();
        String right = b == null ? "" : b.trim();
        return left.equals(right);
    }

    /** 给副本起一个不与现有分组重名的名字：原名 (副本)、原名 (副本2)… */
    static String uniqueCopyName(List<WaypointGroup> existing, String baseName) {
        String candidate = baseName + " (副本)";
        int n = 2;
        while (findGroupByName(existing, candidate) != null) {
            candidate = baseName + " (副本" + n + ")";
            n++;
        }
        return candidate;
    }

    private static WaypointGroup copyGroup(WaypointGroup source, String name) {
        WaypointGroup copy = new WaypointGroup(name);
        copy.setColor(source.getColor());
        copy.setSortOrder(source.getSortOrder());
        copy.setExpanded(source.isExpanded());
        for (Waypoint wp : source.getWaypoints()) {
            copy.addWaypoint(copyWaypoint(wp, copy.getId()));
        }
        return copy;
    }

    private static Waypoint copyWaypoint(Waypoint source, String groupId) {
        Waypoint copy = new Waypoint(source.getName(), source.getCommand(), groupId);
        copy.setColor(source.getColor());
        copy.setAutoConfirm(source.getAutoConfirm());
        copy.setCreatedAt(source.getCreatedAt());
        copy.setLastUsedAt(source.getLastUsedAt());
        copy.setUseCount(source.getUseCount());
        return copy;
    }
}
