package com.venus.tools.common.gui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;

/**
 * 橡木风格（{@code OAK_WOOD}）专属像素绘制器：
 * 提供温暖橡木木板纹理、金色角铁镶边、羊皮纸文档底槽、绿宝石/红石开关、红石滑条与装饰性物品角标。
 */
public final class OakThemeRenderer {

    public static final int PARCHMENT_TOP = 0xFFF4E8CA;
    public static final int PARCHMENT_BOT = 0xFFE8D6AE;
    public static final int PARCHMENT_BORDER = 0xFF3E2411;
    public static final int PARCHMENT_HIGHLIGHT = 0xFFFFF8E6;
    public static final int PARCHMENT_SHADE = 0xFFCBB488;
    public static final int PARCHMENT_DIVIDER = 0xFFD4BE94;

    public static final int PARCHMENT_TEXT = 0xFF3B2210;
    public static final int PARCHMENT_MUTED = 0xFF785A3A;
    public static final int PARCHMENT_ACCENT = 0xFF1F7A34;
    public static final int PARCHMENT_DANGER = 0xFFB91C1C;

    private static final int PLANK_HEIGHT = 12;

    /** 延迟构造装饰物品堆栈，避免在类加载或无 MC 注册表环境下静态初始化失败。 */
    private static List<ItemStack> settingsDecorItems;
    private static List<ItemStack> keymapDecorItems;
    private static List<ItemStack> waypointDecorItems;
    private static List<ItemStack> wardrobeDecorItems;

    private OakThemeRenderer() {
    }

    /** 绘制带横向木板接缝与交错竖缝的橡木木板底纹。 */
    public static void drawWoodPlanks(GuiGraphicsExtractor context, int x, int y, int w, int h,
                                      int topColor, int botColor, float alpha) {
        if (w <= 0 || h <= 0) {
            return;
        }
        int cTop = VanillaStyle.withAlpha(topColor, alpha);
        int cBot = VanillaStyle.withAlpha(botColor, alpha);
        context.fillGradient(x, y, x + w, y + h, cTop, cBot);

        int seamDark = VanillaStyle.withAlpha(0x3E261309, alpha);
        int seamLight = VanillaStyle.withAlpha(0x28A87544, alpha);
        int rowIdx = 0;
        for (int py = y + PLANK_HEIGHT; py < y + h - 1; py += PLANK_HEIGHT) {
            context.fill(x, py, x + w, py + 1, seamDark);
            if (py + 1 < y + h) {
                context.fill(x, py + 1, x + w, py + 2, seamLight);
            }
            int offset = (rowIdx % 2 == 0) ? 20 : 42;
            int rowBottom = Math.min(y + h, py);
            int rowTop = Math.max(y, py - PLANK_HEIGHT + 1);
            for (int px = x + offset; px < x + w - 2; px += 46) {
                context.fill(px, rowTop, px + 1, rowBottom, seamDark);
            }
            rowIdx++;
        }
    }

    /** 在面板四角绘制经典 RPG 金色角铁与铆钉。 */
    public static void drawGoldCorners(GuiGraphicsExtractor context, int x, int y, int w, int h, float alpha) {
        if (w < 48 || h < 36) {
            return;
        }
        int rim = VanillaStyle.withAlpha(0xFF7D4D0F, alpha);
        int gold = VanillaStyle.withAlpha(0xFFF3C447, alpha);
        int bright = VanillaStyle.withAlpha(0xFFFFF099, alpha);
        int rivet = VanillaStyle.withAlpha(0xFF8C5312, alpha);

        int arm = Math.min(9, Math.max(6, Math.min(w, h) / 14));
        int thick = 3;

        // 左上角
        context.fill(x - 1, y - 1, x + arm, y + thick, rim);
        context.fill(x - 1, y - 1, x + thick, y + arm, rim);
        context.fill(x, y, x + arm - 1, y + thick - 1, gold);
        context.fill(x, y, x + thick - 1, y + arm - 1, gold);
        context.fill(x, y, x + arm - 2, y + 1, bright);
        context.fill(x, y, x + 1, y + arm - 2, bright);
        context.fill(x + 1, y + 1, x + 2, y + 2, rivet);

        // 右上角
        int rx = x + w;
        context.fill(rx - arm, y - 1, rx + 1, y + thick, rim);
        context.fill(rx - thick, y - 1, rx + 1, y + arm, rim);
        context.fill(rx - arm + 1, y, rx, y + thick - 1, gold);
        context.fill(rx - thick + 1, y, rx, y + arm - 1, gold);
        context.fill(rx - arm + 2, y, rx, y + 1, bright);
        context.fill(rx - 2, y + 1, rx - 1, y + 2, rivet);

        // 左下角
        int by = y + h;
        context.fill(x - 1, by - thick, x + arm, by + 1, rim);
        context.fill(x - 1, by - arm, x + thick, by + 1, rim);
        context.fill(x, by - thick + 1, x + arm - 1, by, gold);
        context.fill(x, by - arm + 1, x + thick - 1, by, gold);
        context.fill(x + 1, by - 2, x + 2, by - 1, rivet);

        // 右下角
        context.fill(rx - arm, by - thick, rx + 1, by + 1, rim);
        context.fill(rx - thick, by - arm, rx + 1, by + 1, rim);
        context.fill(rx - arm + 1, by - thick + 1, rx, by, gold);
        context.fill(rx - thick + 1, by - arm + 1, rx, by, gold);
        context.fill(rx - 2, by - 2, rx - 1, by - 1, rivet);
    }

    /** 橡木主面板（外阴影 + 木板底纹 + 立体木框 + 金色角铁）。 */
    public static void drawOakPanel(GuiGraphicsExtractor context, int x, int y, int w, int h, float alpha) {
        if (w <= 4 || h <= 4) {
            return;
        }
        ThemePalette p = ThemePalette.OAK_WOOD;
        context.fill(x + 2, y + 3, x + w + 2, y + h + 3, VanillaStyle.withAlpha(0x48000000, alpha));

        drawWoodPlanks(context, x + 1, y + 1, w - 2, h - 2, p.panelBgTop(), p.panelBgBottom(), alpha);

        int hi = VanillaStyle.withAlpha(0xFF9C6B3B, alpha);
        int sh = VanillaStyle.withAlpha(0xFF381F0C, alpha);
        context.fill(x + 1, y + 1, x + w - 1, y + 2, hi);
        context.fill(x + 1, y + 1, x + 2, y + h - 1, hi);
        context.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, sh);
        context.fill(x + w - 2, y + 1, x + w - 1, y + h - 1, sh);

        context.outline(x, y, w, h, VanillaStyle.withAlpha(p.outerBorder(), alpha));
        drawGoldCorners(context, x, y, w, h, alpha);
    }

    /** 橡木标题头带（深木纹横条 + 金边分隔）。 */
    public static void drawOakHeader(GuiGraphicsExtractor context, int x, int y, int w, int h,
                                     float alpha, boolean showAccentBar) {
        if (w <= 8 || h <= 6) {
            return;
        }
        ThemePalette p = ThemePalette.OAK_WOOD;
        drawWoodPlanks(context, x + 2, y + 2, w - 4, h - 2, p.headerBgTop(), p.headerBgBottom(), alpha);
        context.fill(x + 2, y + 1, x + w - 2, y + 2, VanillaStyle.withAlpha(0xFF9C6B3B, alpha));

        if (showAccentBar) {
            int barH = Math.max(8, h - 10);
            int barY = y + (h - barH) / 2;
            context.fill(x + 6, barY, x + 8, barY + barH, VanillaStyle.withAlpha(0xFFF3C447, alpha));
        }

        context.fill(x + 2, y + h, x + w - 2, y + h + 1, VanillaStyle.withAlpha(0xFF261407, alpha));
        context.fill(x + 2, y + h + 1, x + w - 2, y + h + 2, VanillaStyle.withAlpha(0xFF8C5D33, alpha));
        drawGoldCorners(context, x, y, w, Math.max(h + 24, 48), alpha);
    }

    /** 橡木风顶部小标题条（用于路径点分组浮窗头）。 */
    public static void drawOakWindowHeader(GuiGraphicsExtractor context, int x, int y, int w, int h,
                                           boolean hovered, boolean expanded) {
        if (w <= 2 || h <= 2) {
            return;
        }
        context.fill(x + 1, y + 2, x + w + 1, y + h + 2, 0x36000000);
        int top = hovered ? 0xFF8B582C : 0xFF774923;
        int bot = hovered ? 0xFF6E431F : 0xFF5A3619;
        drawWoodPlanks(context, x + 1, y + 1, w - 2, h - 2, top, bot, 1.0f);
        context.fill(x + 1, y + 1, x + w - 1, y + 2, hovered ? 0xFFF3C447 : 0xFFA87544);
        context.fill(x + 1, y + h - 1, x + w - 1, y + h, 0xFF381F0C);
        context.outline(x, y, w, h, hovered ? 0xFFE6B84C : 0xFF241307);
    }

    /** 羊皮纸内容容器（用于设置列表、键位详情、路径点组内容、Tab 玩家列表）。 */
    public static void drawParchmentPanel(GuiGraphicsExtractor context, int x, int y, int w, int h, float alpha) {
        if (w <= 4 || h <= 4) {
            return;
        }
        context.fillGradient(x + 1, y + 1, x + w - 1, y + h - 1,
                VanillaStyle.withAlpha(PARCHMENT_TOP, alpha),
                VanillaStyle.withAlpha(PARCHMENT_BOT, alpha));
        context.fill(x + 1, y + 1, x + w - 1, y + 2, VanillaStyle.withAlpha(PARCHMENT_HIGHLIGHT, alpha));
        context.fill(x + 1, y + 1, x + 2, y + h - 1, VanillaStyle.withAlpha(PARCHMENT_HIGHLIGHT, alpha));
        context.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, VanillaStyle.withAlpha(PARCHMENT_SHADE, alpha));
        context.fill(x + w - 2, y + 1, x + w - 1, y + h - 1, VanillaStyle.withAlpha(PARCHMENT_SHADE, alpha));
        context.outline(x, y, w, h, VanillaStyle.withAlpha(PARCHMENT_BORDER, alpha));
    }

    /** 羊皮纸输入槽（用于搜索框、文本编辑框）。 */
    public static void drawParchmentField(GuiGraphicsExtractor context, int x, int y, int w, int h,
                                          boolean focused, float alpha) {
        if (w <= 4 || h <= 4) {
            return;
        }
        context.fillGradient(x + 1, y + 1, x + w - 1, y + h - 1,
                VanillaStyle.withAlpha(0xFFF8EED6, alpha),
                VanillaStyle.withAlpha(0xFFEBDCBA, alpha));
        context.fill(x + 1, y + 1, x + w - 1, y + 2, VanillaStyle.withAlpha(0xFFD2BD92, alpha));
        context.outline(x, y, w, h, VanillaStyle.withAlpha(focused ? 0xFFD99A26 : 0xFF6B4824, alpha));
    }

    /** 深橡木凹槽（用于衣柜卡片、键盘区底槽与日志区）。 */
    public static void drawWoodSlot(GuiGraphicsExtractor context, int x, int y, int w, int h, float alpha) {
        if (w <= 2 || h <= 2) {
            return;
        }
        context.fillGradient(x + 1, y + 1, x + w - 1, y + h - 1,
                VanillaStyle.withAlpha(0xFF4D3018, alpha),
                VanillaStyle.withAlpha(0xFF3A2210, alpha));
        context.fill(x + 1, y + 1, x + w - 1, y + 2, VanillaStyle.withAlpha(0xFF281609, alpha));
        context.fill(x + 1, y + 1, x + 2, y + h - 1, VanillaStyle.withAlpha(0xFF281609, alpha));
        context.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, VanillaStyle.withAlpha(0xFF704623, alpha));
        context.fill(x + w - 2, y + 1, x + w - 1, y + h - 1, VanillaStyle.withAlpha(0xFF704623, alpha));
        context.outline(x, y, w, h, VanillaStyle.withAlpha(0xFF241307, alpha));
    }

    /** 橡木 3D 展示台凹槽（深胡桃木底座 + 金色边角 + 轻微星芒点缀）。 */
    public static void drawOakDisplayWell(GuiGraphicsExtractor context, int x, int y, int w, int h, float alpha) {
        if (w <= 4 || h <= 4) {
            return;
        }
        context.fillGradient(x + 1, y + 1, x + w - 1, y + h - 1,
                VanillaStyle.withAlpha(0xFF432813, alpha),
                VanillaStyle.withAlpha(0xFF291608, alpha));
        context.outline(x, y, w, h, VanillaStyle.withAlpha(0xFF946327, alpha));
        if (w >= 28 && h >= 28) {
            int gold = VanillaStyle.withAlpha(0xFFF3C447, alpha);
            context.fill(x, y, x + 4, y + 1, gold);
            context.fill(x, y, x + 1, y + 4, gold);
            context.fill(x + w - 4, y, x + w, y + 1, gold);
            context.fill(x + w - 1, y, x + w, y + 4, gold);
            context.fill(x, y + h - 1, x + 4, y + h, gold);
            context.fill(x, y + h - 4, x + 1, y + h, gold);
            context.fill(x + w - 4, y + h - 1, x + w, y + h, gold);
            context.fill(x + w - 1, y + h - 4, x + w, y + h, gold);

            if (w >= 48) {
                int s1 = VanillaStyle.withAlpha(0x66FDE68A, alpha);
                int s2 = VanillaStyle.withAlpha(0x6693C5FD, alpha);
                context.fill(x + 7, y + 9, x + 8, y + 10, s1);
                context.fill(x + w - 9, y + 12, x + w - 8, y + 13, s2);
                context.fill(x + 10, y + h - 14, x + 11, y + h - 13, s2);
                context.fill(x + w - 12, y + h - 10, x + w - 11, y + h - 9, s1);
            }
        }
    }

    /** 橡木风按钮绘制（支持普通木纹、翠绿强调、深红危险、开启/关闭宝石条、禁用灰木）。 */
    public static void drawOakButton(GuiGraphicsExtractor context, int x, int y, int w, int h,
                                     boolean hovered, boolean accented, boolean active,
                                     Boolean toggleState, float alpha) {
        drawOakButton(context, x, y, w, h, hovered, accented, false, active, toggleState, alpha);
    }

    public static void drawOakButton(GuiGraphicsExtractor context, int x, int y, int w, int h,
                                     boolean hovered, boolean accented, boolean danger, boolean active,
                                     Boolean toggleState, float alpha) {
        if (w <= 2 || h <= 2) {
            return;
        }
        if (active && h >= 14) {
            context.fill(x + 1, y + 1, x + w + 1, y + h + 1, VanillaStyle.withAlpha(0x2E000000, alpha));
        }

        if (toggleState != null) {
            boolean on = toggleState;
            int top = on ? (hovered ? 0xFF39B859 : 0xFF2FA14A) : (hovered ? 0xFFC23636 : 0xFFA62B2B);
            int bot = on ? (hovered ? 0xFF248A3D : 0xFF1E7533) : (hovered ? 0xFF912222 : 0xFF781C1C);
            int border = on ? 0xFF134A20 : 0xFF4A0E0E;
            int hi = on ? 0xFF74E08C : 0xFFE36E6E;
            context.fillGradient(x + 1, y + 1, x + w - 1, y + h - 1,
                    VanillaStyle.withAlpha(top, alpha), VanillaStyle.withAlpha(bot, alpha));
            context.fill(x + 1, y + 1, x + w - 1, y + 2, VanillaStyle.withAlpha(hi, alpha * 0.7f));
            context.outline(x, y, w, h, VanillaStyle.withAlpha(hovered ? 0xFFF3C447 : border, alpha));

            if (w >= 44 && h >= 12) {
                int gemOuter = VanillaStyle.withAlpha(on ? 0xFF14532D : 0xFF450A0A, alpha);
                int gemMid = VanillaStyle.withAlpha(on ? 0xFF4ADE80 : 0xFFFB7185, alpha);
                int gemCore = VanillaStyle.withAlpha(on ? 0xFFBBF7D0 : 0xFFFECDD3, alpha);
                int gy = y + (h - 6) / 2;
                drawGemIcon(context, x + 5, gy, gemOuter, gemMid, gemCore);
                drawGemIcon(context, x + w - 11, gy, gemOuter, gemMid, gemCore);
            }
            return;
        }

        if (!active) {
            context.fillGradient(x + 1, y + 1, x + w - 1, y + h - 1,
                    VanillaStyle.withAlpha(0xFF4E3824, alpha), VanillaStyle.withAlpha(0xFF3D2B1B, alpha));
            context.outline(x, y, w, h, VanillaStyle.withAlpha(0xFF2A1A0E, alpha));
            return;
        }

        if (danger) {
            int top = hovered ? 0xFFB83529 : 0xFF962D22;
            int bot = hovered ? 0xFF8C241B : 0xFF6E1E16;
            context.fillGradient(x + 1, y + 1, x + w - 1, y + h - 1,
                    VanillaStyle.withAlpha(top, alpha), VanillaStyle.withAlpha(bot, alpha));
            context.fill(x + 1, y + 1, x + w - 1, y + 2, VanillaStyle.withAlpha(0xFFE06D62, alpha * 0.7f));
            context.outline(x, y, w, h, VanillaStyle.withAlpha(hovered ? 0xFFF3C447 : 0xFF47120C, alpha));
            return;
        }

        if (accented) {
            int top = hovered ? 0xFF48BD58 : 0xFF3CA84B;
            int bot = hovered ? 0xFF2E8B3B : 0xFF24732E;
            context.fillGradient(x + 1, y + 1, x + w - 1, y + h - 1,
                    VanillaStyle.withAlpha(top, alpha), VanillaStyle.withAlpha(bot, alpha));
            context.fill(x + 1, y + 1, x + w - 1, y + 2, VanillaStyle.withAlpha(0xFF82EC8E, alpha));
            context.outline(x, y, w, h, VanillaStyle.withAlpha(hovered ? 0xFFF3C447 : 0xFF17471D, alpha));
            return;
        }

        int top = hovered ? 0xFF8D5A2E : 0xFF754A25;
        int bot = hovered ? 0xFF6D4320 : 0xFF593619;
        drawWoodPlanks(context, x + 1, y + 1, w - 2, h - 2, top, bot, alpha);
        context.fill(x + 1, y + 1, x + w - 1, y + 2, VanillaStyle.withAlpha(hovered ? 0xFFF3C447 : 0xFFA87544, alpha));
        context.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, VanillaStyle.withAlpha(0xFF3B220E, alpha));
        context.outline(x, y, w, h, VanillaStyle.withAlpha(hovered ? 0xFFE6B84C : 0xFF2A1609, alpha));
    }

    /** 橡木侧栏/顶栏页签（选中态为羊皮纸高光 + 绿宝石角点）。 */
    public static void drawOakTab(GuiGraphicsExtractor context, int x, int y, int w, int h,
                                  boolean active, boolean hovered, float alpha) {
        if (w <= 4 || h <= 4) {
            return;
        }
        if (active) {
            context.fillGradient(x + 1, y + 1, x + w - 1, y + h - 1,
                    VanillaStyle.withAlpha(0xFFF3E4C0, alpha),
                    VanillaStyle.withAlpha(0xFFE2CFA3, alpha));
            context.fill(x + 1, y + 1, x + w - 1, y + 2, VanillaStyle.withAlpha(0xFFFFF8E8, alpha));
            context.outline(x, y, w, h, VanillaStyle.withAlpha(0xFFA67638, alpha));
            // 右上角绿宝石指示菱形
            if (w >= 24) {
                drawGemIcon(context, x + w - 7, y + 2,
                        VanillaStyle.withAlpha(0xFF14532D, alpha),
                        VanillaStyle.withAlpha(0xFF22C55E, alpha),
                        VanillaStyle.withAlpha(0xFFBBF7D0, alpha));
            }
            return;
        }
        int top = hovered ? 0xFF85552B : 0xFF6D4422;
        int bot = hovered ? 0xFF68401E : 0xFF533217;
        drawWoodPlanks(context, x + 1, y + 1, w - 2, h - 2, top, bot, alpha);
        context.fill(x + 1, y + 1, x + w - 1, y + 2, VanillaStyle.withAlpha(hovered ? 0xFFF3C447 : 0xFF9C6B3B, alpha));
        context.outline(x, y, w, h, VanillaStyle.withAlpha(hovered ? 0xFFE6B84C : 0xFF291609, alpha));
    }

    /** 红石能量滑条（深木凹槽 + 发光红石填充条 + 立体石块滑块）。 */
    public static void drawOakSlider(GuiGraphicsExtractor context, int x, int y, int w, int h,
                                     double normalizedValue, boolean hovered, boolean active, float alpha) {
        if (w <= 6 || h <= 6) {
            return;
        }
        // 深木凹槽
        context.fillGradient(x + 1, y + 1, x + w - 1, y + h - 1,
                VanillaStyle.withAlpha(0xFF331D0C, alpha),
                VanillaStyle.withAlpha(0xFF241407, alpha));
        context.outline(x, y, w, h, VanillaStyle.withAlpha(hovered ? 0xFFE6B84C : 0xFF1A0E05, alpha));

        int innerW = Math.max(0, w - 4);
        int knobW = 7;
        int travelW = Math.max(0, innerW - knobW);
        double clamped = Math.max(0.0d, Math.min(1.0d, normalizedValue));
        int knobX = x + 2 + (int) Math.round(travelW * clamped);

        // 红石能量条填充
        int fillRight = Math.min(x + w - 2, knobX + knobW / 2);
        if (active && fillRight > x + 2) {
            int redTop = hovered ? 0xFFE63E32 : 0xFFD42C24;
            int redBot = hovered ? 0xFFB0221C : 0xFF991B16;
            context.fillGradient(x + 2, y + 3, fillRight, y + h - 3,
                    VanillaStyle.withAlpha(redTop, alpha),
                    VanillaStyle.withAlpha(redBot, alpha));
            // 红石微粒亮斑
            int spark = VanillaStyle.withAlpha(0xFFFF8A75, alpha);
            for (int sx = x + 6; sx < fillRight - 3; sx += 11) {
                int sy = y + 4 + ((sx / 11) % Math.max(1, h - 9));
                context.fill(sx, sy, sx + 2, sy + 1, spark);
            }
        }

        // 石质立体滑块
        int ky = y + 1;
        int kh = h - 2;
        int knobFace = active ? (hovered ? 0xFFC9C4BC : 0xFFB8B3AC) : 0xFF7D7872;
        context.fill(knobX, ky, knobX + knobW, ky + kh, VanillaStyle.withAlpha(knobFace, alpha));
        context.fill(knobX, ky, knobX + knobW, ky + 1, VanillaStyle.withAlpha(0xFFEBE7E0, alpha));
        context.fill(knobX, ky, knobX + 1, ky + kh, VanillaStyle.withAlpha(0xFFEBE7E0, alpha));
        context.fill(knobX, ky + kh - 1, knobX + knobW, ky + kh, VanillaStyle.withAlpha(0xFF6A655E, alpha));
        context.fill(knobX + knobW - 1, ky, knobX + knobW, ky + kh, VanillaStyle.withAlpha(0xFF6A655E, alpha));
        context.outline(knobX, ky, knobW, kh, VanillaStyle.withAlpha(0xFF26231F, alpha));
    }

    private static void drawGemIcon(GuiGraphicsExtractor context, int x, int y, int outer, int mid, int core) {
        context.fill(x + 1, y, x + 5, y + 6, outer);
        context.fill(x, y + 1, x + 6, y + 5, outer);
        context.fill(x + 1, y + 1, x + 5, y + 5, mid);
        context.fill(x + 2, y + 2, x + 4, y + 4, core);
    }

    // ==================== 装饰性 MC 物品角标 ====================

    public static void drawSettingsDecor(GuiGraphicsExtractor context, int panelX, int panelY, int panelH) {
        if (settingsDecorItems == null) {
            settingsDecorItems = buildStacks(Items.ANVIL, Items.CRAFTING_TABLE, Items.REPEATER, Items.REDSTONE_TORCH);
        }
        drawDecorStrip(context, settingsDecorItems, panelX - 4, panelY + panelH - 12);
    }

    public static void drawKeymapDecor(GuiGraphicsExtractor context, int panelX, int panelY, int panelH) {
        if (keymapDecorItems == null) {
            keymapDecorItems = buildStacks(Items.WRITABLE_BOOK, Items.ENCHANTED_BOOK, Items.REDSTONE);
        }
        drawDecorStrip(context, keymapDecorItems, panelX - 2, panelY + panelH - 12);
    }

    public static void drawWaypointDecor(GuiGraphicsExtractor context, int leftX, int bottomBarY) {
        if (waypointDecorItems == null) {
            waypointDecorItems = buildStacks(Items.COMPASS, Items.SPYGLASS, Items.FILLED_MAP, Items.SWEET_BERRIES);
        }
        drawDecorStrip(context, waypointDecorItems, leftX, bottomBarY - 2);
    }

    public static void drawWardrobeDecor(GuiGraphicsExtractor context, int panelX, int panelY, int panelH) {
        if (wardrobeDecorItems == null) {
            wardrobeDecorItems = buildStacks(Items.SHEARS, Items.POTION, Items.POPPY);
        }
        drawDecorStrip(context, wardrobeDecorItems, panelX + 8, panelY + panelH - 56);
    }

    private static List<ItemStack> buildStacks(Item... items) {
        try {
            ItemStack[] arr = new ItemStack[items.length];
            for (int i = 0; i < items.length; i++) {
                arr[i] = new ItemStack(items[i]);
            }
            return List.of(arr);
        } catch (Throwable ignored) {
            return List.of();
        }
    }

    private static void drawDecorStrip(GuiGraphicsExtractor context, List<ItemStack> stacks, int startX, int y) {
        if (context == null || stacks == null || stacks.isEmpty() || startX < 0 || y < 0) {
            return;
        }
        try {
            for (int i = 0; i < stacks.size(); i++) {
                context.fakeItem(stacks.get(i), startX + i * 16, y);
            }
        } catch (Throwable ignored) {
        }
    }
}
