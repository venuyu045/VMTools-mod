package com.venus.tools.common.config;

import java.util.List;
import java.util.Locale;

/**
 * 颜色值纯逻辑工具（R11）—— 与 Minecraft 类完全无关，可 JUnit 直接覆盖。
 *
 * <p>支持的输入格式：
 * <ul>
 *   <li>{@code #RRGGBB}：RGB，自动补全不透明 alpha ({@code FF})；</li>
 *   <li>{@code #AARRGGBB}：带 alpha 的 ARGB（前两位是 alpha）；</li>
 *   <li>可省略 {@code #}（方便玩家在配置里手写）；大小写不敏感。</li>
 * </ul>
 * 非法输入不抛异常，返回 {@link #INVALID}（{@code Integer.MIN_VALUE}）——
 * 配置解析用它做「缺省/非法=默认值」的回退。
 */
public final class ColorValue {

    /** 非法颜色哨兵值（不会是合法 ARGB 的可区分值）。 */
    public static final int INVALID = Integer.MIN_VALUE;

    private ColorValue() {
    }

    /**
     * 解析颜色字符串为 0xAARRGGBB。
     *
     * @return ARGB；null / 空串 / 非法格式返回 {@link #INVALID}
     */
    public static int parse(String text) {
        if (text == null) {
            return INVALID;
        }
        String s = text.trim();
        if (s.startsWith("#")) {
            s = s.substring(1);
        } else if (s.startsWith("0x") || s.startsWith("0X")) {
            s = s.substring(2);
        }
        if (s.length() != 6 && s.length() != 8) {
            return INVALID;
        }
        for (int i = 0; i < s.length(); i++) {
            if (Character.digit(s.charAt(i), 16) < 0) {
                return INVALID;
            }
        }
        try {
            long value = Long.parseLong(s, 16);
            if (s.length() == 6) {
                return (int) (0xFF000000L | value);
            }
            return (int) value;
        } catch (NumberFormatException e) {
            return INVALID;
        }
    }

    public static boolean isValid(String text) {
        return parse(text) != INVALID;
    }

    /** 解析，非法/缺失时返回调用方给的默认色。 */
    public static int parseOrDefault(String text, int defaultArgb) {
        int parsed = parse(text);
        return parsed == INVALID ? defaultArgb : parsed;
    }

    /** 规范化成 {@code #AARRGGBB} 大写形式；非法返回 null。 */
    public static String normalize(String text) {
        int parsed = parse(text);
        return parsed == INVALID ? null : toHex(parsed);
    }

    public static String toHex(int argb) {
        return String.format(Locale.ROOT, "#%08X", argb);
    }

    public static int alphaOf(int argb) {
        return (argb >>> 24) & 0xFF;
    }

    /** 设置绝对 alpha（保留 RGB）。 */
    public static int withAlpha(int argb, int alpha) {
        return ((alpha & 0xFF) << 24) | (argb & 0x00FFFFFF);
    }

    /** 设置 alpha 为 0..1 的比例（保留 RGB）。 */
    public static int withAlpha(int argb, float factor) {
        return withAlpha(argb, Math.round(clamp01(factor) * 255f));
    }

    /**
     * 在原 alpha 基础上再乘一个透明度系数（淡出动画用）。
     * 与 {@link #withAlpha(int, float)} 的区别：后者会把 alpha 覆写为指定值。
     */
    public static int multiplyAlpha(int argb, float factor) {
        int alpha = (int) (alphaOf(argb) * clamp01(factor));
        return withAlpha(argb, Math.max(0, Math.min(255, alpha)));
    }

    private static float clamp01(float value) {
        if (Float.isNaN(value)) {
            return 0f;
        }
        return Math.max(0f, Math.min(1f, value));
    }

    /** 常用预设色（名字 + ARGB）。UI 取色板 / 单测用。 */
    public static List<Preset> presetColors() {
        return PRESETS;
    }

    /** 预设色条目。 */
    public record Preset(String name, int argb, String hex) {
    }

    private static final List<Preset> PRESETS = List.of(
            new Preset("白色", 0xFFFFFFFF, "#FFFFFF"),
            new Preset("黑色", 0xFF000000, "#000000"),
            new Preset("红色", 0xFFFF5555, "#FF5555"),
            new Preset("橙色", 0xFFFFAA00, "#FFAA00"),
            new Preset("黄色", 0xFFFFFF55, "#FFFF55"),
            new Preset("绿色", 0xFF55FF55, "#55FF55"),
            new Preset("青色", 0xFF55FFFF, "#55FFFF"),
            new Preset("蓝色", 0xFF5555FF, "#5555FF"),
            new Preset("紫色", 0xFFFF55FF, "#FF55FF"),
            new Preset("灰色", 0xFFAAAAAA, "#AAAAAA"),
            new Preset("透明", 0x00000000, "#00000000")
    );
}
