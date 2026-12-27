package com.venus.tools.common.gui;

import com.venus.tools.common.config.UiTheme;

/**
 * 模组核心视觉设计令牌（Design Tokens）：服务当前 2 套满配方块材质生图主题
 * （橡木 / 深板岩）。
 */
public record ThemePalette(
        UiTheme theme,
        boolean vanillaWidgets,
        boolean textShadow,
        int overlayBg,
        int panelBgTop,
        int panelBgBottom,
        int outerBorder,
        int innerBorder,
        int topCatchlight,
        int headerBgTop,
        int headerBgBottom,
        int headerHoverTop,
        int headerHoverBottom,
        int slotBgTop,
        int slotBgBottom,
        int slotBorder,
        int wellBgTop,
        int wellBgBottom,
        int wellBorder,
        int textPrimary,
        int textMuted,
        int textOnAccent,
        int accent,
        int accentSoft,
        int accentHover,
        int success,
        int successSoft,
        int danger,
        int dangerSoft,
        int btnBgTop,
        int btnBgBottom,
        int btnBorder,
        int btnHoverTop,
        int btnHoverBottom,
        int btnHoverBorder,
        int btnDisabledBg,
        int btnDisabledBorder,
        int btnDisabledText,
        int scrollbarTrack,
        int scrollbarThumb,
        int separatorDark,
        int separatorLight,
        int swatchPrimary,
        int swatchSecondary
) {

    /** 1. 橡木风格（温暖橡木木纹 + 金色角铁 + 羊皮纸内容页 + 红石绿宝石控件）。 */
    public static final ThemePalette OAK_WOOD = new ThemePalette(
            UiTheme.OAK_WOOD,
            false,
            true,
            0x78090604,
            0xFF663F1F, 0xFF4E2F15,
            0xFF1E1006, 0xFF8F5D33,
            0xFFA87544,
            0xFF734724, 0xFF553418,
            0xFF85552B, 0xFF68401E,
            0xFF4B2E17, 0xFF3A2210, 0xFF7A502B,
            0xFF402612, 0xFF2B180A, 0xFF946327,
            0xFFFBE9BE, 0xFFD6B98C, 0xFFFFFFFF,
            0xFFD99A26, 0x38D99A26, 0x24F3C447,
            0xFF2FA14A, 0x322FA14A,
            0xFFD93829, 0x30D93829,
            0xFF754A25, 0xFF593619, 0xFF2A1609,
            0xFF8D5A2E, 0xFF6D4320, 0xFFE6B84C,
            0xFF472E1A, 0xFF2A1A0E, 0xFFA68D6A,
            0xFF2E1A0C, 0xFFD99A26,
            0xFF381F0C, 0xFF8C5D33,
            0xFF663F1F, 0xFFF3C447
    );

    /** 2. 深板岩风格（深邃板岩砖 + 精铁幽匿角铁 + 暗石板内页 + 幽匿青能量控件）。 */
    public static final ThemePalette DEEPSLATE = new ThemePalette(
            UiTheme.DEEPSLATE,
            false,
            true,
            0x8004060A,
            0xFF323946, 0xFF252B36,
            0xFF0E1218, 0xFF556275,
            0xFF6E7F96,
            0xFF3C4656, 0xFF2B323F,
            0xFF495569, 0xFF363F4F,
            0xFF1F242D, 0xFF171B22, 0xFF465264,
            0xFF181D24, 0xFF101319, 0xFF38BDF8,
            0xFFEAF2FA, 0xFFA4B3C6, 0xFFFFFFFF,
            0xFF22B8CF, 0x3822B8CF, 0x2638BDF8,
            0xFF10B981, 0x3210B981,
            0xFFEF4444, 0x30EF4444,
            0xFF3E4858, 0xFF2C3442, 0xFF12161E,
            0xFF4D5A6E, 0xFF384252, 0xFF38BDF8,
            0xFF252B34, 0xFF161A20, 0xFF7B8798,
            0xFF14181F, 0xFF38BDF8,
            0xFF141922, 0xFF56657A,
            0xFF323946, 0xFF38BDF8
    );

    /** 根据枚举获取完整设计令牌；空值安全回退橡木风格。 */
    public static ThemePalette of(UiTheme theme) {
        if (theme == null) {
            return OAK_WOOD;
        }
        return switch (theme) {
            case OAK_WOOD -> OAK_WOOD;
            case DEEPSLATE -> DEEPSLATE;
        };
    }
}
