package com.venus.tools.common.config;

import java.util.Locale;

/**
 * 模组全局界面外观主题（现阶段开放 2 套 100% 满配生图方块材质风格）。
 *
 * <ul>
 *   <li>{@link #OAK_WOOD}：橡木风格（默认）—— 主世界地表 · 友好生物（15/15）；</li>
 *   <li>{@link #DEEPSLATE}：深板岩风格 —— 主世界深层 · 敌对生物（15/15）。</li>
 * </ul>
 *
 * <p>地狱岩与末地石主题暂缓上线（设计与已迁入贴图保留，待后续补齐贴图后再开放）。
 */
public enum UiTheme {

    OAK_WOOD("oak_wood", "vmtools.ui.theme.oak_wood"),
    DEEPSLATE("deepslate", "vmtools.ui.theme.deepslate");

    private final String id;
    private final String translationKey;

    UiTheme(String id, String translationKey) {
        this.id = id;
        this.translationKey = translationKey;
    }

    public String id() {
        return id;
    }

    public String translationKey() {
        return translationKey;
    }

    /** 循环切换到下一个主题。 */
    public UiTheme next() {
        UiTheme[] all = values();
        return all[(ordinal() + 1) % all.length];
    }

    /** 按配置 ID 解析主题；未知值、已移除/暂缓主题 ID 或空值安全回退为橡木风格。 */
    public static UiTheme byId(String raw) {
        if (raw == null || raw.isBlank()) {
            return OAK_WOOD;
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        for (UiTheme theme : values()) {
            if (theme.id.equals(normalized)) {
                return theme;
            }
        }
        return OAK_WOOD;
    }
}
