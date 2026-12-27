package com.venus.tools.technical;

import com.venus.tools.common.keybind.ModKeybind;

import java.util.UUID;

/**
 * 生电辅助：自定义快捷命令绑定项（可发送到服务器聊天框或作为斜杠指令执行）。
 *
 * <p>纯 Java 数据模型（脱离 Minecraft GUI 可独立单测）：
 * <ul>
 *   <li>以 {@code /} 开头的内容自动走 {@code sendCommand} 发送指令（不含前导斜杠）；</li>
 *   <li>不以 {@code /} 开头的内容（例如 MCDR 的 {@code !!here} / {@code !!qb} 或普通消息）走 {@code sendChat} 发送到聊天框。</li>
 * </ul>
 */
public final class CustomCommandBind {

    public static final int MAX_NAME_LENGTH = 32;
    public static final int MAX_COMMAND_LENGTH = 256;

    private String id;
    private String name;
    private String command;
    private String keybind;
    private boolean enabled = true;

    public CustomCommandBind() {
        this.id = generateId();
        this.name = "";
        this.command = "";
        this.keybind = "";
        this.enabled = true;
    }

    public CustomCommandBind(String id, String name, String command, String keybind, boolean enabled) {
        this.id = (id == null || id.isBlank()) ? generateId() : id.trim();
        this.name = name == null ? "" : name.trim();
        this.command = command == null ? "" : command.trim();
        this.keybind = ModKeybind.normalize(keybind);
        this.enabled = enabled;
    }

    public static String generateId() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }

    /** 清洗异常字段值，确保 Gson 反序列化后安全可用。 */
    public void sanitize() {
        if (id == null || id.isBlank()) {
            id = generateId();
        } else {
            id = id.trim();
        }
        name = sanitizeText(name, MAX_NAME_LENGTH);
        command = sanitizeText(command, MAX_COMMAND_LENGTH);
        keybind = ModKeybind.normalize(keybind);
    }

    /** 校验命令文本是否合法（非空、非裸斜杠、不含控制字符且不超长）。 */
    public static boolean isValidCommandText(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return false;
        }
        String trimmed = raw.trim();
        if (trimmed.length() > MAX_COMMAND_LENGTH) {
            return false;
        }
        if (trimmed.startsWith("/") && trimmed.substring(1).trim().isEmpty()) {
            return false;
        }
        return !hasControlChars(trimmed);
    }

    /** 判断是否应按斜杠命令（{@code sendCommand}）发送；否则按聊天消息（{@code sendChat}）发送。 */
    public boolean isSlashCommand() {
        String c = getCommand();
        return c.startsWith("/");
    }

    /** 获取实际要传给 {@code sendCommand} 或 {@code sendChat} 的负载字符串。 */
    public String normalizedPayload() {
        String c = getCommand();
        if (c.startsWith("/")) {
            return c.substring(1).trim();
        }
        return c;
    }

    /** 展示名称（备注为空时回退命令本身）。 */
    public String displayName() {
        String n = getName();
        return n.isEmpty() ? getCommand() : n;
    }

    private static String sanitizeText(String raw, int maxLen) {
        if (raw == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(Math.min(raw.length(), maxLen));
        String trimmed = raw.trim();
        for (int i = 0; i < trimmed.length() && sb.length() < maxLen; i++) {
            char c = trimmed.charAt(i);
            if (c >= 0x20 && c != 0x7F) {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    private static boolean hasControlChars(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < 0x20 || c == 0x7F) {
                return true;
            }
        }
        return false;
    }

    public String getId() {
        if (id == null || id.isBlank()) {
            id = generateId();
        }
        return id;
    }

    public void setId(String id) {
        this.id = (id == null || id.isBlank()) ? generateId() : id.trim();
    }

    public String getName() {
        return name == null ? "" : name;
    }

    public void setName(String name) {
        this.name = sanitizeText(name, MAX_NAME_LENGTH);
    }

    public String getCommand() {
        return command == null ? "" : command;
    }

    public void setCommand(String command) {
        this.command = sanitizeText(command, MAX_COMMAND_LENGTH);
    }

    public String getKeybind() {
        return keybind == null ? "" : keybind;
    }

    public void setKeybind(String keybind) {
        this.keybind = ModKeybind.normalize(keybind);
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }
}
