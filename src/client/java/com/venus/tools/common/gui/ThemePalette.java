package com.venus.tools.common.gui;

import com.venus.tools.common.config.UiTheme;

/**
 * 模组三层视觉设计令牌（Design Tokens）：遵循 60-30-10 配色法则与高对比度规范。
 *
 * <p>核心美学升级：
 * <ul>
 *   <li>大面积表面（60%~85%）采用低饱和哑光中性炭灰/深邃石板或温润纯白，告别高纯度荧光色轰炸；</li>
 *   <li>边框全部弱化为极细半透“发丝微边（Hairline Border）”，用层阶色差和圆角轮廓取代厚重框线；</li>
 *   <li>所有现代自定义风格关闭粗硬的像素文字黑阴影（{@code textShadow = false}），字体清透锐利；</li>
 *   <li>强调色仅作为 10% 的焦点亮标（激活胶囊指示条、主按钮、主题晶石点缀）。</li>
 * </ul>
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

    /** 1. MC 原版风格（经典立体容器与原版石头按钮质感）。 */
    public static final ThemePalette MC_VANILLA = new ThemePalette(
            UiTheme.MC_VANILLA,
            true,
            false,
            0xA80E0E12,
            0xFFC6C6C6, 0xFFBCBCBC,
            0xFF000000, 0xFF9E9E9E,
            0xFFFFFFFF,
            0xFFD2D2D2, 0xFFB8B8B8,
            0xFFE0E5E0, 0xFFC5CCC5,
            0xFF8B8B8B, 0xFF828282, 0xFF373737,
            0xFF1F2227, 0xFF131519, 0xFF373737,
            0xFF2B2B2B, 0xFF565656, 0xFFFFFFFF,
            0xFF2E7D32, 0x3C2E7D32, 0xFFD9E6DA,
            0xFF2E7D32, 0x34388E3C,
            0xFFB71C1C, 0x2EC62828,
            0xFFC6C6C6, 0xFFB0B0B0, 0xFF373737,
            0xFFDADADA, 0xFFC2C2C2, 0xFF1F1F1F,
            0xFFA0A0A0, 0xFF6E6E6E, 0xFF666666,
            0xFF2A2A2A, 0xFFC0C0C0,
            0xFF555555, 0xFFFFFFFF,
            0xFFC6C6C6, 0xFF2E7D32
    );

    /** 2. 深绿风格（松石暗曜玻璃 · 克制低饱和墨炭配翡翠薄荷点缀）。 */
    public static final ThemePalette DARK_GREEN = new ThemePalette(
            UiTheme.DARK_GREEN,
            false,
            false,
            0x44060A08,
            0xE6131815, 0xE60F1311,
            0xCC060907, 0x2E34D399,
            0x446EE7B7,
            0xEE182E22, 0xEE13241B,
            0xF21F3B2B, 0xF2182E22,
            0xD4181E1B, 0xD4141916, 0x26FFFFFF,
            0xEB101613, 0xEB0A0E0C, 0x3834D399,
            0xFFF1F5F3, 0xFF94A69C, 0xFFFFFFFF,
            0xFF34D399, 0x3034D399, 0x1EFFFFFF,
            0xFF4ADE80, 0x2B22C55E,
            0xFFFB7185, 0x2BE11D48,
            0xDE1D2520, 0xDE171E1A, 0x28FFFFFF,
            0xEC214431, 0xEC1A3727, 0x7A34D399,
            0x96141916, 0x18FFFFFF, 0xFF64756B,
            0x400A0D0B, 0x9934D399,
            0x1EFFFFFF, 0x00000000,
            0xFF16271E, 0xFF34D399
    );

    /** 3. 冰川极光（莫兰迪石板深蓝灰 · 现代竞技客户端感）。 */
    public static final ThemePalette FROST_BLUE = new ThemePalette(
            UiTheme.FROST_BLUE,
            false,
            false,
            0x44070B12,
            0xE611161F, 0xE60D1119,
            0xCC05080D, 0x2E38BDF8,
            0x4A7DD3FC,
            0xEE162638, 0xEE111E2D,
            0xF21D324A, 0xF216273A,
            0xD4161D28, 0xD4121822, 0x26FFFFFF,
            0xEB0E141D, 0xEB080C12, 0x3A38BDF8,
            0xFFF1F5F9, 0xFF94A3B8, 0xFFFFFFFF,
            0xFF38BDF8, 0x300EA5E9, 0x1EFFFFFF,
            0xFF2DD4BF, 0x2B14B8A6,
            0xFFFB7185, 0x2BE11D48,
            0xDE1B2331, 0xDE161C28, 0x28FFFFFF,
            0xEC1B3D5C, 0xEC142E47, 0x7E38BDF8,
            0x96121721, 0x18FFFFFF, 0xFF64748B,
            0x40090C12, 0x9938BDF8,
            0x1EFFFFFF, 0x00000000,
            0xFF142234, 0xFF38BDF8
    );

    /** 4. 紫晶幻夜（深空灰紫 · 低饱和天鹅绒紫晶点缀）。 */
    public static final ThemePalette AMETHYST = new ThemePalette(
            UiTheme.AMETHYST,
            false,
            false,
            0x44090710,
            0xE614121C, 0xE6100E16,
            0xCC06050A, 0x2EA78BFA,
            0x4AC4B5FD,
            0xEE221C36, 0xEE1A152A,
            0xF22D2547, 0xF2231C38,
            0xD41B1826, 0xD4161420, 0x26FFFFFF,
            0xEB120F1B, 0xEB0B0912, 0x3CA78BFA,
            0xFFF4F3FA, 0xFFA19AB8, 0xFFFFFFFF,
            0xFFA78BFA, 0x348B5CF6, 0x1EFFFFFF,
            0xFF34D399, 0x2B10B981,
            0xFFF472B6, 0x2BDB2777,
            0xDE221E2E, 0xDE1B1826, 0x28FFFFFF,
            0xEC382B5E, 0xEC2B214A, 0x7EA78BFA,
            0x9616141E, 0x18FFFFFF, 0xFF6F6885,
            0x400A090F, 0x99A78BFA,
            0x1EFFFFFF, 0x00000000,
            0xFF211B33, 0xFFA78BFA
    );

    /** 5. 鎏金黑曜（暖炭哑光黑曜石 · 香槟琥珀轻奢点缀）。 */
    public static final ThemePalette GOLD_OBSIDIAN = new ThemePalette(
            UiTheme.GOLD_OBSIDIAN,
            false,
            false,
            0x440B0906,
            0xE6161411, 0xE6110F0D,
            0xCC070605, 0x2EF59E0B,
            0x4CFCD34D,
            0xEE292014, 0xEE1F180F,
            0xF2362A1B, 0xF2292014,
            0xD41F1B17, 0xD4191612, 0x26FFFFFF,
            0xEB14110E, 0xEB0B0907, 0x3CF59E0B,
            0xFFFAF6EE, 0xFFABA08E, 0xFFFFFFFF,
            0xFFF59E0B, 0x32D97706, 0x1EFFFFFF,
            0xFF4ADE80, 0x2B22C55E,
            0xFFFB7185, 0x2BE11D48,
            0xDE25211C, 0xDE1D1A16, 0x28FFFFFF,
            0xEC4F3818, 0xEC3C2A12, 0x84FBBF24,
            0x96191613, 0x18FFFFFF, 0xFF787064,
            0x400C0A08, 0x99F59E0B,
            0x1EFFFFFF, 0x00000000,
            0xFF261E14, 0xFFF59E0B
    );

    /** 6. 极简云白（通透干净苹果浅色卡片 · 细微冷灰描边配钴蓝）。 */
    public static final ThemePalette IVORY_LIGHT = new ThemePalette(
            UiTheme.IVORY_LIGHT,
            false,
            false,
            0x5E0F172A,
            0xFFF3F5F8, 0xFFEAEEF4,
            0xFFC8D1DE, 0xFFFFFFFF,
            0xFFFFFFFF,
            0xFFFFFFFF, 0xFFF1F5F9,
            0xFFEFF6FF, 0xFFE2EEFC,
            0xFFFFFFFF, 0xFFF8FAFC, 0xFFE2E8F0,
            0xFF1E293B, 0xFF111827, 0xFFCBD5E1,
            0xFF0F172A, 0xFF64748B, 0xFFFFFFFF,
            0xFF2563EB, 0x202563EB, 0x140F172A,
            0xFF16A34A, 0x2016A34A,
            0xFFDC2626, 0x1EDC2626,
            0xFFFFFFFF, 0xFFF8FAFC, 0xFFD5DCE6,
            0xFFEFF6FF, 0xFFE2EEFC, 0xFF60A5FA,
            0xFFE2E8F0, 0xFFE2E8F0, 0xFF94A3B8,
            0xFFE2E8F0, 0xFF94A3B8,
            0xFFE2E8F0, 0x00000000,
            0xFFF1F5F9, 0xFF2563EB
    );

    /** 7. 橡木风格（温暖橡木木纹 + 金色角铁 + 羊皮纸内容页 + 红石绿宝石控件）。 */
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
            0xFF3CA84B, 0x383CA84B, 0x24F3C447,
            0xFF2FA14A, 0x322FA14A,
            0xFFD93829, 0x30D93829,
            0xFF754A25, 0xFF593619, 0xFF2A1609,
            0xFF8D5A2E, 0xFF6D4320, 0xFFE6B84C,
            0xFF472E1A, 0xFF2A1A0E, 0xFFA68D6A,
            0xFF2E1A0C, 0xFFD99A26,
            0xFF381F0C, 0xFF8C5D33,
            0xFF663F1F, 0xFFF3C447
    );

    /** 根据枚举获取完整设计令牌。 */
    public static ThemePalette of(UiTheme theme) {
        if (theme == null) {
            return MC_VANILLA;
        }
        return switch (theme) {
            case MC_VANILLA -> MC_VANILLA;
            case OAK_WOOD -> OAK_WOOD;
            case DARK_GREEN -> DARK_GREEN;
            case FROST_BLUE -> FROST_BLUE;
            case AMETHYST -> AMETHYST;
            case GOLD_OBSIDIAN -> GOLD_OBSIDIAN;
            case IVORY_LIGHT -> IVORY_LIGHT;
        };
    }
}
