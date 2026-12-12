package com.venus.tools.common.keybind;

import java.util.Locale;

/**
 * 单条全键盘键位自定义备忘记录。
 *
 * <p>支持同一个物理按键对应单键与不同修饰键组合（{@code CTRL} / {@code ALT} / {@code SHIFT}）的多条备忘。
 *
 * @param keyId       Minecraft 规范键名（如 {@code key.keyboard.m}、{@code key.mouse.middle}）
 * @param modifiers   修饰键组合（空串表示单键，否则为规范序 {@code CTRL+ALT+SHIFT} 子集）
 * @param customTitle 自定义标题（如「灵魂出窍」「一键存箱」）
 * @param description 详细用途说明
 * @param categoryTag 分类/来源标签（如 {@code Tweakeroo}、{@code 建筑}、{@code 常用}）
 * @param colorHex    标签颜色（RGB 或 ARGB，展示时强制不透明）
 */
public record KeyBindingNote(
        String keyId,
        String modifiers,
        String customTitle,
        String description,
        String categoryTag,
        int colorHex
) {

    /** 默认高亮标记色（翡翠薄荷）。 */
    public static final int DEFAULT_COLOR = 0x34D399;

    public KeyBindingNote {
        keyId = normalizeKeyId(keyId);
        modifiers = normalizeModifiers(modifiers);
        customTitle = customTitle == null ? "" : customTitle.trim();
        description = description == null ? "" : description.trim();
        categoryTag = categoryTag == null ? "" : categoryTag.trim();
        colorHex = 0xFF000000 | (colorHex & 0x00FFFFFF);
    }

    /** 规范化键位 ID。 */
    public static String normalizeKeyId(String raw) {
        return raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
    }

    /**
     * 规范化修饰键组合，固定按 {@code CTRL+ALT+SHIFT} 顺序输出，无修饰键返回空串。
     */
    public static String normalizeModifiers(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String upper = raw.toUpperCase(Locale.ROOT);
        boolean ctrl = upper.contains("CTRL") || upper.contains("CONTROL");
        boolean alt = upper.contains("ALT");
        boolean shift = upper.contains("SHIFT");
        return buildModifiers(ctrl, alt, shift);
    }

    /** 根据布尔开关构建规范修饰键串。 */
    public static String buildModifiers(boolean ctrl, boolean alt, boolean shift) {
        StringBuilder sb = new StringBuilder();
        if (ctrl) {
            sb.append("CTRL");
        }
        if (alt) {
            if (sb.length() > 0) sb.append('+');
            sb.append("ALT");
        }
        if (shift) {
            if (sb.length() > 0) sb.append('+');
            sb.append("SHIFT");
        }
        return sb.toString();
    }

    public boolean hasCtrl() {
        return modifiers.contains("CTRL");
    }

    public boolean hasAlt() {
        return modifiers.contains("ALT");
    }

    public boolean hasShift() {
        return modifiers.contains("SHIFT");
    }

    /** 返回组合键可读展示文案（如 {@code Ctrl + Shift + M}）。 */
    public String formatCombo(String keyDisplayName) {
        String base = keyDisplayName == null || keyDisplayName.isBlank() ? keyId : keyDisplayName;
        return formatModifiersPrefix() + base;
    }

    /** 返回修饰键前缀（如 {@code Ctrl + Shift + }，无修饰键时为空串）。 */
    public String formatModifiersPrefix() {
        if (modifiers.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        if (hasCtrl()) sb.append("Ctrl + ");
        if (hasAlt()) sb.append("Alt + ");
        if (hasShift()) sb.append("Shift + ");
        return sb.toString();
    }

    /** 判断备忘是否匹配搜索关键词（按标题、描述、标签、组合键、键名匹配）。 */
    public boolean matchesQuery(String lowerQuery) {
        if (lowerQuery == null || lowerQuery.isEmpty()) {
            return true;
        }
        return customTitle.toLowerCase(Locale.ROOT).contains(lowerQuery)
                || description.toLowerCase(Locale.ROOT).contains(lowerQuery)
                || categoryTag.toLowerCase(Locale.ROOT).contains(lowerQuery)
                || modifiers.toLowerCase(Locale.ROOT).contains(lowerQuery)
                || keyId.contains(lowerQuery);
    }
}
