package com.venus.tools.waypoint;

import java.util.List;

/**
 * 路径点 / 分组表单校验纯逻辑（R9）。
 *
 * <p>返回值为「错误提示文案」；{@code null} 表示通过。
 * 与 GUI 解耦，便于单测，也避免各界面各写一份不一致的校验。
 */
public final class WaypointValidator {

    /** 名称最大长度（与输入框长度上限一致）。 */
    public static final int MAX_NAME_LENGTH = 32;
    /** 传送命令最大长度（与 TeleportService.MAX_COMMAND_LENGTH 一致，避免依赖 Minecraft 类这里复制常量）。 */
    public static final int MAX_COMMAND_LENGTH = 50;

    private WaypointValidator() {
    }

    /** 路径点名称基础校验（非空 / 长度 / 控制字符）。 */
    public static String validateWaypointName(String name) {
        String error = validateNameBasics(name, "路径点名称");
        return error;
    }

    /** 路径点名称 + 同分组重名校验（{@code ignoreWaypointId} 为编辑中的自己）。 */
    public static String validateWaypointName(String name, WaypointGroup group, String ignoreWaypointId) {
        String error = validateWaypointName(name);
        if (error != null) {
            return error;
        }
        if (group != null) {
            String trimmed = name.trim();
            for (Waypoint wp : group.getWaypoints()) {
                if (wp == null || wp.getId() == null) {
                    continue;
                }
                if (ignoreWaypointId != null && ignoreWaypointId.equals(wp.getId())) {
                    continue;
                }
                if (trimmed.equals(wp.getName() == null ? "" : wp.getName().trim())) {
                    return "该分组中已存在同名路径点：" + trimmed;
                }
            }
        }
        return null;
    }

    /** 分组名称基础校验 + 全局重名校验（{@code ignoreGroupId} 为编辑中的自己）。 */
    public static String validateGroupName(String name, List<WaypointGroup> groups, String ignoreGroupId) {
        String error = validateNameBasics(name, "分组名称");
        if (error != null) {
            return error;
        }
        if (groups != null) {
            String trimmed = name.trim();
            for (WaypointGroup group : groups) {
                if (group == null) {
                    continue;
                }
                if (ignoreGroupId != null && ignoreGroupId.equals(group.getId())) {
                    continue;
                }
                if (trimmed.equals(group.getName() == null ? "" : group.getName().trim())) {
                    return "已存在同名分组：" + trimmed;
                }
            }
        }
        return null;
    }

    /** 传送命令校验：非空、无控制字符、长度不超过 50（除去前导 / 之后）。 */
    public static String validateCommand(String command) {
        if (command == null || command.trim().isEmpty()) {
            return "传送命令不能为空";
        }
        String trimmed = command.trim();
        if (trimmed.startsWith("/")) {
            trimmed = trimmed.substring(1);
        }
        if (trimmed.isEmpty()) {
            return "传送命令不能为空";
        }
        for (int i = 0; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            if (c < 0x20 || c == 0x7F) {
                return "传送命令不能包含换行或控制字符";
            }
        }
        if (trimmed.length() > MAX_COMMAND_LENGTH) {
            return "传送命令过长（最多 " + MAX_COMMAND_LENGTH + " 字符）";
        }
        return null;
    }

    private static String validateNameBasics(String name, String what) {
        if (name == null || name.trim().isEmpty()) {
            return what + "不能为空";
        }
        String trimmed = name.trim();
        if (trimmed.length() > MAX_NAME_LENGTH) {
            return what + "过长（最多 " + MAX_NAME_LENGTH + " 字符）";
        }
        for (int i = 0; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            if (c < 0x20 || c == 0x7F) {
                return what + "不能包含换行或控制字符";
            }
        }
        return null;
    }
}
