package com.venus.tools.common.keybind;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Predicate;

/**
 * 模组内置快捷键解析、格式化与组合键匹配器（纯 Java，可独立单测）。
 *
 * <p>支持单键（如 {@code key.keyboard.m}、{@code key.mouse.middle}）与多键组合
 * （如 {@code key.keyboard.v+key.keyboard.m}，最多 4 键）。空串表示未绑定。
 */
public final class ModKeybind {

    public static final int MAX_COMBO_KEYS = 4;

    private ModKeybind() {
    }

    /** 将配置字符串解析为规范化的有序去重键名列表；未绑定或无效返回空列表。 */
    public static List<String> parseKeys(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        String[] parts = raw.split("\\+");
        Set<String> unique = new LinkedHashSet<>();
        for (String part : parts) {
            String keyId = KeyBindingNote.normalizeKeyId(part);
            if (keyId.isEmpty()
                    || "none".equals(keyId)
                    || "unbound".equals(keyId)
                    || "key.keyboard.unknown".equals(keyId)) {
                continue;
            }
            if (isSupportedKeyId(keyId)) {
                unique.add(keyId);
                if (unique.size() >= MAX_COMBO_KEYS) {
                    break;
                }
            }
        }
        return List.copyOf(unique);
    }

    /** 规范化为 {@code +} 连接的标准键名串，空绑定返回空串。 */
    public static String normalize(String raw) {
        List<String> keys = parseKeys(raw);
        return keys.isEmpty() ? "" : String.join("+", keys);
    }

    /** 校验键位配置字符串是否合法（空串表示未绑定，同样合法）。 */
    public static boolean isValid(String raw) {
        if (raw == null || raw.isBlank()) {
            return true;
        }
        String[] parts = raw.split("\\+");
        int count = 0;
        for (String part : parts) {
            String keyId = KeyBindingNote.normalizeKeyId(part);
            if (keyId.isEmpty() || "none".equals(keyId) || "unbound".equals(keyId) || "key.keyboard.unknown".equals(keyId)) {
                return false;
            }
            if (!isSupportedKeyId(keyId)) {
                return false;
            }
            count++;
        }
        return count >= 1 && count <= MAX_COMBO_KEYS;
    }

    public static boolean isSupportedKeyId(String keyId) {
        return keyId != null && (keyId.startsWith("key.keyboard.") || keyId.startsWith("key.mouse."));
    }

    /** 格式化为面向玩家的展示文案（如 {@code V + M}、{@code 鼠标中键}、{@code 未绑定}）。 */
    public static String formatDisplay(String raw) {
        List<String> keys = parseKeys(raw);
        if (keys.isEmpty()) {
            return "未绑定";
        }
        List<String> labels = new ArrayList<>(keys.size());
        for (String keyId : keys) {
            labels.add(formatSingleKey(keyId));
        }
        return String.join(" + ", labels);
    }

    public static String formatSingleKey(String keyId) {
        String norm = KeyBindingNote.normalizeKeyId(keyId);
        return switch (norm) {
            case "key.mouse.left" -> "鼠标左键";
            case "key.mouse.middle" -> "鼠标中键";
            case "key.mouse.right" -> "鼠标右键";
            case "key.mouse.4" -> "鼠标侧键4";
            case "key.mouse.5" -> "鼠标侧键5";
            default -> {
                KeyboardLayout.KeyDef def = KeyboardLayout.findById(norm);
                if (def != null) {
                    yield def.label();
                }
                if (norm.startsWith("key.keyboard.")) {
                    yield norm.substring("key.keyboard.".length()).replace('.', ' ').toUpperCase(Locale.ROOT);
                }
                if (norm.startsWith("key.mouse.")) {
                    yield "鼠标" + norm.substring("key.mouse.".length());
                }
                yield norm;
            }
        };
    }

    /** 判断某绑定在按下 {@code pressedKeyId} 时是否全部键位均处于按下状态。 */
    public static boolean matchesPress(List<String> bindingKeys, String pressedKeyId, Predicate<String> isKeyHeld) {
        if (bindingKeys == null || bindingKeys.isEmpty() || pressedKeyId == null || pressedKeyId.isEmpty()) {
            return false;
        }
        if (!bindingKeys.contains(pressedKeyId)) {
            return false;
        }
        for (String key : bindingKeys) {
            if (!key.equals(pressedKeyId) && (isKeyHeld == null || !isKeyHeld.test(key))) {
                return false;
            }
        }
        return true;
    }

    /** 判断某绑定的全部键位当前是否都按住。 */
    public static boolean isAllHeld(List<String> bindingKeys, Predicate<String> isKeyHeld) {
        if (bindingKeys == null || bindingKeys.isEmpty() || isKeyHeld == null) {
            return false;
        }
        for (String key : bindingKeys) {
            if (!isKeyHeld.test(key)) {
                return false;
            }
        }
        return true;
    }
}
