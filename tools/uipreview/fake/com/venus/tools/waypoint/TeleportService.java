package com.venus.tools.waypoint;

/**
 * UI 预览器用的 {@link TeleportService} 替身（只保留命令校验，不触发真机发包）。
 */
public final class TeleportService {

    public static final int MAX_COMMAND_LENGTH = 256;

    private TeleportService() {
    }

    public static boolean isValidCommand(String command) {
        if (command == null || command.isBlank()) {
            return false;
        }
        String trimmed = command.trim();
        return trimmed.length() <= MAX_COMMAND_LENGTH && !trimmed.contains("\n") && !trimmed.contains("\r");
    }
}
