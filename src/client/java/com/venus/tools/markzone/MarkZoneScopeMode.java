package com.venus.tools.markzone;

import java.util.Locale;

/**
 * 标记区范围模式。
 *
 * <p>与后端 {@code /api/coop-rooms} 契约的 {@code scopeMode} 取值逐字一致：
 * <ul>
 *   <li>{@link #RADIUS}：以 {@code pos1} 为球心、{@code radius} 为半径的球形范围；</li>
 *   <li>{@link #BOX}：由 {@code pos1} 与 {@code pos2} 两个对角点围成的轴对齐长方体。</li>
 * </ul>
 *
 * <p>纯枚举，不依赖任何 Minecraft 类，可被单测直接引用。
 */
public enum MarkZoneScopeMode {

    /** 半径球体（中心 pos1 + radius）。 */
    RADIUS("半径"),

    /** 两角点长方体（pos1 ~ pos2）。 */
    BOX("方盒");

    private final String displayName;

    MarkZoneScopeMode(String displayName) {
        this.displayName = displayName;
    }

    /** 界面上显示的中文名。 */
    public String displayName() {
        return displayName;
    }

    /** 发给后端的 scopeMode 字段值（就是枚举名）。 */
    public String apiValue() {
        return name();
    }

    /**
     * 容错解析后端 / 配置中的字符串。
     *
     * <p>空值、脏值一律退回 {@link #BOX}（单机新建默认值）；不抛异常。
     */
    public static MarkZoneScopeMode fromString(String raw) {
        if (raw == null) {
            return BOX;
        }
        String normalized = raw.trim().toUpperCase(Locale.ROOT);
        if ("RADIUS".equals(normalized)) {
            return RADIUS;
        }
        if ("BOX".equals(normalized)) {
            return BOX;
        }
        return BOX;
    }

    /** 在两种模式之间循环切换（编辑界面用）。 */
    public MarkZoneScopeMode next() {
        return this == BOX ? RADIUS : BOX;
    }
}
