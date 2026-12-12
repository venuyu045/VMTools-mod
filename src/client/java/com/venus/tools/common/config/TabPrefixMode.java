package com.venus.tools.common.config;

/**
 * 增强 Tab 列表对服务器 / 组织前缀标签（如 {@code [main][理想乡]Venus_Yu}）的展示方式。
 */
public enum TabPrefixMode {

    /**
     * 方案一：默认列表仅显示干净玩家名；按右键进入详情交互后显示完整名称与详情面板。
     */
    RIGHT_CLICK_DETAIL("right_click_detail", "右键详情显示全部"),

    /**
     * 方案二：列表保持干净玩家名；交互模式下鼠标悬停在玩家行时提示所在服务器与组织。
     */
    HOVER_TOOLTIP("hover_tooltip", "悬停显示服务器与组织");

    private final String id;
    private final String displayName;

    TabPrefixMode(String id, String displayName) {
        this.id = id;
        this.displayName = displayName;
    }

    public String id() {
        return id;
    }

    public String displayName() {
        return displayName;
    }

    public TabPrefixMode next() {
        TabPrefixMode[] values = values();
        return values[(ordinal() + 1) % values.length];
    }

    public static TabPrefixMode byId(String raw) {
        if (raw != null) {
            String trimmed = raw.trim();
            for (TabPrefixMode mode : values()) {
                if (mode.id.equalsIgnoreCase(trimmed) || mode.name().equalsIgnoreCase(trimmed)) {
                    return mode;
                }
            }
        }
        return RIGHT_CLICK_DETAIL;
    }
}
