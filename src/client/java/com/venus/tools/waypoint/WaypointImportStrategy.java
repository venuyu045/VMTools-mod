package com.venus.tools.waypoint;

/**
 * 路径点导入遇到重名分组 / 重名路径点时的策略（R9）。
 *
 * <ul>
 *   <li>{@link #SKIP}：保留现有数据，跳过冲突项，不冲突的路径点仍追加；</li>
 *   <li>{@link #OVERWRITE}：同名分组整体替换为导入数据（同名路径点被覆盖）；</li>
 *   <li>{@link #NEW_COPY}：不改现有分组，新建一个“原名 (副本)”的分组装导入数据。</li>
 * </ul>
 */
public enum WaypointImportStrategy {

    SKIP("跳过重名"),
    OVERWRITE("覆盖同名"),
    NEW_COPY("新建副本");

    private final String displayName;

    WaypointImportStrategy(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }

    /** 循环切换到下一个策略（GUI 选择按钮用）。 */
    public WaypointImportStrategy next() {
        WaypointImportStrategy[] values = values();
        return values[(ordinal() + 1) % values.length];
    }
}
