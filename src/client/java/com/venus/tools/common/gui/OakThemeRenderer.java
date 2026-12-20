package com.venus.tools.common.gui;

import com.venus.tools.ToolsClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;

/**
 * 橡木风格（{@code OAK_WOOD}）专属贴图与精灵绘制器：
 *
 * <p>优先使用 {@code assets/vmtools/textures/gui/oak/} 下的像素风橡木木板、羊皮纸底纹
 * 以及独立透明角色插图精灵（僵尸、睡着的狐狸、悦灵、铁傀儡、鹦鹉）；
 * 当贴图缺失、玩家关闭自定义皮肤贴图或处于无资源管理器测试环境时，自动无感回退为矢量绘制。
 */
public final class OakThemeRenderer {

    // ==================== 羊皮纸配色常量（供各界面引用） ====================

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

    // ==================== 贴图与精灵资源 ====================

    public static final Identifier TEX_PLANKS = oakTex("oak_planks.png");
    public static final Identifier TEX_PLANKS_DARK = oakTex("oak_planks_dark.png");
    public static final Identifier TEX_PLANKS_MID = oakTex("oak_planks_mid.png");
    public static final Identifier TEX_PARCHMENT = oakTex("oak_parchment.png");

    public static final Identifier TEX_ZOMBIE = oakTex("oak_zombie.png");
    public static final Identifier TEX_FOX = oakTex("oak_fox.png");
    public static final Identifier TEX_ALLAY = oakTex("oak_allay.png");
    public static final Identifier TEX_IRON_GOLEM = oakTex("oak_iron_golem.png");
    public static final Identifier TEX_PARROT = oakTex("oak_parrot.png");
    public static final Identifier TEX_VILLAGER = oakTex("oak_villager.png");
    public static final Identifier TEX_CHICKEN = oakTex("oak_chicken.png");
    public static final Identifier TEX_CREEPER = oakTex("oak_creeper.png");
    public static final Identifier TEX_CAT = oakTex("oak_cat.png");
    public static final Identifier TEX_ENDERMAN = oakTex("oak_enderman.png");
    public static final Identifier TEX_AXOLOTL = oakTex("oak_axolotl.png");

    private static final int PLANK_TEX_SIZE = 256;
    private static final int PARCHMENT_TEX_SIZE = 256;
    private static final int PLANK_HEIGHT = 12;

    // 精灵原始像素尺寸（与 Python 处理脚本输出严格一致）
    private static final int ZOMBIE_TEX_W = 160;
    private static final int ZOMBIE_TEX_H = 137;
    private static final int FOX_TEX_W = 160;
    private static final int FOX_TEX_H = 103;
    private static final int ALLAY_TEX_W = 144;
    private static final int ALLAY_TEX_H = 97;
    private static final int GOLEM_TEX_W = 176;
    private static final int GOLEM_TEX_H = 156;
    private static final int PARROT_TEX_W = 104;
    private static final int PARROT_TEX_H = 144;
    private static final int VILLAGER_TEX_W = 158;
    private static final int VILLAGER_TEX_H = 160;
    private static final int CHICKEN_TEX_W = 120;
    private static final int CHICKEN_TEX_H = 128;
    private static final int CREEPER_TEX_W = 142;
    private static final int CREEPER_TEX_H = 148;
    private static final int CAT_TEX_W = 156;
    private static final int CAT_TEX_H = 117;
    private static final int ENDERMAN_TEX_W = 130;
    private static final int ENDERMAN_TEX_H = 176;
    private static final int AXOLOTL_TEX_W = 152;
    private static final int AXOLOTL_TEX_H = 77;

    /** 延迟构造装饰物品堆栈，避免在类加载或无 MC 注册表环境下静态初始化失败。 */
    private static List<ItemStack> settingsDecorItems;
    private static List<ItemStack> keymapDecorItems;
    private static List<ItemStack> waypointDecorItems;
    private static List<ItemStack> wardrobeDecorItems;

    private OakThemeRenderer() {
    }

    private static Identifier oakTex(String fileName) {
        return Identifier.fromNamespaceAndPath(ToolsClient.MOD_ID, "textures/gui/oak/" + fileName);
    }

    /** 绘制带真实木纹平铺（贴图可用时）或矢量横竖接缝（回退）的橡木木板底纹。 */
    public static void drawWoodPlanks(GuiGraphicsExtractor context, int x, int y, int w, int h,
                                      int topColor, int botColor, float alpha) {
        if (w <= 0 || h <= 0 || alpha <= 0.01f) {
            return;
        }
        Identifier tex = pickWoodTexture(topColor);
        int tile = h <= 26 ? 64 : (h <= 64 ? 96 : 128);
        if (drawTiledTexture(context, tex, x, y, w, h, tile, tile,
                PLANK_TEX_SIZE, PLANK_TEX_SIZE, VanillaStyle.withAlpha(0xFFFFFFFF, alpha))) {
            // 叠加极轻的纵向明暗过渡增强立体感
            context.fillGradient(x, y, x + w, y + h,
                    VanillaStyle.withAlpha(0x18FFFFFF, alpha),
                    VanillaStyle.withAlpha(0x28000000, alpha));
            return;
        }

        // 矢量回退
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

    private static Identifier pickWoodTexture(int topColor) {
        int r = (topColor >> 16) & 0xFF;
        if (r <= 0x62 && NineSliceRenderer.isTextureAvailable(TEX_PLANKS_DARK)) {
            return TEX_PLANKS_DARK;
        }
        if (r >= 0x7E && NineSliceRenderer.isTextureAvailable(TEX_PLANKS_MID)) {
            return TEX_PLANKS_MID;
        }
        return TEX_PLANKS;
    }

    /** 在面板四角绘制立体 RPG 金色角铁、高光棱边与铆钉。 */
    public static void drawGoldCorners(GuiGraphicsExtractor context, int x, int y, int w, int h, float alpha) {
        if (w < 48 || h < 36) {
            return;
        }
        int rim = VanillaStyle.withAlpha(0xFF623809, alpha);
        int gold = VanillaStyle.withAlpha(0xFFF3C447, alpha);
        int goldShade = VanillaStyle.withAlpha(0xFFC98B20, alpha);
        int bright = VanillaStyle.withAlpha(0xFFFFF3B0, alpha);
        int rivet = VanillaStyle.withAlpha(0xFF70400E, alpha);

        int arm = Math.min(12, Math.max(7, Math.min(w, h) / 14));
        int thick = 4;

        // 左上角
        context.fill(x - 1, y - 1, x + arm, y + thick, rim);
        context.fill(x - 1, y - 1, x + thick, y + arm, rim);
        context.fill(x, y, x + arm - 1, y + thick - 1, gold);
        context.fill(x, y, x + thick - 1, y + arm - 1, gold);
        context.fill(x, y, x + arm - 2, y + 1, bright);
        context.fill(x, y, x + 1, y + arm - 2, bright);
        context.fill(x + 1, y + thick - 2, x + arm - 1, y + thick - 1, goldShade);
        context.fill(x + 2, y + 2, x + 3, y + 3, rivet);
        context.fill(x + arm - 3, y + 1, x + arm - 2, y + 2, rivet);
        context.fill(x + 1, y + arm - 3, x + 2, y + arm - 2, rivet);

        // 右上角
        int rx = x + w;
        context.fill(rx - arm, y - 1, rx + 1, y + thick, rim);
        context.fill(rx - thick, y - 1, rx + 1, y + arm, rim);
        context.fill(rx - arm + 1, y, rx, y + thick - 1, gold);
        context.fill(rx - thick + 1, y, rx, y + arm - 1, gold);
        context.fill(rx - arm + 2, y, rx, y + 1, bright);
        context.fill(rx - 1, y, rx, y + arm - 2, goldShade);
        context.fill(rx - 3, y + 2, rx - 2, y + 3, rivet);
        context.fill(rx - arm + 2, y + 1, rx - arm + 3, y + 2, rivet);
        context.fill(rx - 2, y + arm - 3, rx - 1, y + arm - 2, rivet);

        // 左下角
        int by = y + h;
        context.fill(x - 1, by - thick, x + arm, by + 1, rim);
        context.fill(x - 1, by - arm, x + thick, by + 1, rim);
        context.fill(x, by - thick + 1, x + arm - 1, by, gold);
        context.fill(x, by - arm + 1, x + thick - 1, by, gold);
        context.fill(x, by - arm + 1, x + 1, by, bright);
        context.fill(x + 1, by - 1, x + arm - 1, by, goldShade);
        context.fill(x + 2, by - 3, x + 3, by - 2, rivet);
        context.fill(x + arm - 3, by - 2, x + arm - 2, by - 1, rivet);
        context.fill(x + 1, by - arm + 2, x + 2, by - arm + 3, rivet);

        // 右下角
        context.fill(rx - arm, by - thick, rx + 1, by + 1, rim);
        context.fill(rx - thick, by - arm, rx + 1, by + 1, rim);
        context.fill(rx - arm + 1, by - thick + 1, rx, by, gold);
        context.fill(rx - thick + 1, by - arm + 1, rx, by, gold);
        context.fill(rx - arm + 1, by - 1, rx, by, goldShade);
        context.fill(rx - 1, by - arm + 1, rx, by, goldShade);
        context.fill(rx - 3, by - 3, rx - 2, by - 2, rivet);
        context.fill(rx - arm + 2, by - 2, rx - arm + 3, by - 1, rivet);
        context.fill(rx - 2, by - arm + 2, rx - 1, by - arm + 3, rivet);
    }

    /** 橡木主面板（外阴影 + 实木木板纹理 + 双层立体木框 + 金色角铁）。 */
    public static void drawOakPanel(GuiGraphicsExtractor context, int x, int y, int w, int h, float alpha) {
        if (w <= 4 || h <= 4) {
            return;
        }
        ThemePalette p = ThemePalette.OAK_WOOD;
        context.fill(x + 3, y + 4, x + w + 3, y + h + 4, VanillaStyle.withAlpha(0x52000000, alpha));

        drawWoodPlanks(context, x + 1, y + 1, w - 2, h - 2, p.panelBgTop(), p.panelBgBottom(), alpha);

        int hi = VanillaStyle.withAlpha(0xFFB37D46, alpha);
        int midRim = VanillaStyle.withAlpha(0xFF6B3E1C, alpha);
        int sh = VanillaStyle.withAlpha(0xFF331A09, alpha);
        // 外木棱立体感
        context.fill(x + 1, y + 1, x + w - 1, y + 2, hi);
        context.fill(x + 1, y + 1, x + 2, y + h - 1, hi);
        context.fill(x + 2, y + 2, x + w - 2, y + 3, midRim);
        context.fill(x + 2, y + 2, x + 3, y + h - 2, midRim);
        context.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, sh);
        context.fill(x + w - 2, y + 1, x + w - 1, y + h - 1, sh);

        context.outline(x, y, w, h, VanillaStyle.withAlpha(p.outerBorder(), alpha));
        drawGoldCorners(context, x, y, w, h, alpha);
    }

    /** 橡木标题头带（深胡桃木纹横条 + 金边分隔）。 */
    public static void drawOakHeader(GuiGraphicsExtractor context, int x, int y, int w, int h,
                                     float alpha, boolean showAccentBar) {
        if (w <= 8 || h <= 6) {
            return;
        }
        ThemePalette p = ThemePalette.OAK_WOOD;
        drawWoodPlanks(context, x + 2, y + 2, w - 4, h - 2, p.headerBgTop(), p.headerBgBottom(), alpha);
        context.fill(x + 2, y + 1, x + w - 2, y + 2, VanillaStyle.withAlpha(0xFFB07B45, alpha));

        if (showAccentBar) {
            int barH = Math.max(8, h - 10);
            int barY = y + (h - barH) / 2;
            context.fill(x + 6, barY, x + 8, barY + barH, VanillaStyle.withAlpha(0xFFF3C447, alpha));
        }

        context.fill(x + 2, y + h, x + w - 2, y + h + 1, VanillaStyle.withAlpha(0xFF221106, alpha));
        context.fill(x + 2, y + h + 1, x + w - 2, y + h + 2, VanillaStyle.withAlpha(0xFF9C6B3B, alpha));
        drawGoldCorners(context, x, y, w, Math.max(h + 24, 48), alpha);
    }

    /** 橡木风顶部小标题条（用于路径点分组浮窗头）。 */
    public static void drawOakWindowHeader(GuiGraphicsExtractor context, int x, int y, int w, int h,
                                           boolean hovered, boolean expanded) {
        if (w <= 2 || h <= 2) {
            return;
        }
        context.fill(x + 1, y + 2, x + w + 1, y + h + 2, 0x3C000000);
        int top = hovered ? 0xFF8B582C : 0xFF774923;
        int bot = hovered ? 0xFF6E431F : 0xFF5A3619;
        drawWoodPlanks(context, x + 1, y + 1, w - 2, h - 2, top, bot, 1.0f);
        context.fill(x + 1, y + 1, x + w - 1, y + 2, hovered ? 0xFFF3C447 : 0xFFB07B45);
        context.fill(x + 1, y + h - 1, x + w - 1, y + h, 0xFF331A09);
        context.outline(x, y, w, h, hovered ? 0xFFE6B84C : 0xFF241307);
    }

    /** 羊皮纸内容容器（优先平铺真实手绘羊皮纸贴图 + 内阴影与深木框）。 */
    public static void drawParchmentPanel(GuiGraphicsExtractor context, int x, int y, int w, int h, float alpha) {
        if (w <= 4 || h <= 4) {
            return;
        }
        if (drawTiledTexture(context, TEX_PARCHMENT, x + 1, y + 1, w - 2, h - 2,
                160, 160, PARCHMENT_TEX_SIZE, PARCHMENT_TEX_SIZE,
                VanillaStyle.withAlpha(0xFFFFFFFF, alpha))) {
            context.fillGradient(x + 1, y + 1, x + w - 1, y + h - 1,
                    VanillaStyle.withAlpha(0x0EFFF8E6, alpha),
                    VanillaStyle.withAlpha(0x16806030, alpha));
        } else {
            context.fillGradient(x + 1, y + 1, x + w - 1, y + h - 1,
                    VanillaStyle.withAlpha(PARCHMENT_TOP, alpha),
                    VanillaStyle.withAlpha(PARCHMENT_BOT, alpha));
        }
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
        if (!drawTiledTexture(context, TEX_PARCHMENT, x + 1, y + 1, w - 2, h - 2,
                128, 128, PARCHMENT_TEX_SIZE, PARCHMENT_TEX_SIZE,
                VanillaStyle.withAlpha(0xFFFFFCF2, alpha))) {
            context.fillGradient(x + 1, y + 1, x + w - 1, y + h - 1,
                    VanillaStyle.withAlpha(0xFFF8EED6, alpha),
                    VanillaStyle.withAlpha(0xFFEBDCBA, alpha));
        }
        context.fill(x + 1, y + 1, x + w - 1, y + 2, VanillaStyle.withAlpha(0xFFD2BD92, alpha));
        context.outline(x, y, w, h, VanillaStyle.withAlpha(focused ? 0xFFD99A26 : 0xFF6B4824, alpha));
    }

    /** 深橡木凹槽（用于衣柜卡片、键盘区底槽与日志区）。 */
    public static void drawWoodSlot(GuiGraphicsExtractor context, int x, int y, int w, int h, float alpha) {
        if (w <= 2 || h <= 2) {
            return;
        }
        if (drawTiledTexture(context, TEX_PLANKS_DARK, x + 1, y + 1, w - 2, h - 2,
                96, 96, PLANK_TEX_SIZE, PLANK_TEX_SIZE,
                VanillaStyle.withAlpha(0xFFCCA88A, alpha))) {
            context.fill(x + 1, y + 1, x + w - 1, y + h - 1, VanillaStyle.withAlpha(0x38000000, alpha));
        } else {
            context.fillGradient(x + 1, y + 1, x + w - 1, y + h - 1,
                    VanillaStyle.withAlpha(0xFF4D3018, alpha),
                    VanillaStyle.withAlpha(0xFF3A2210, alpha));
        }
        context.fill(x + 1, y + 1, x + w - 1, y + 2, VanillaStyle.withAlpha(0xFF281609, alpha));
        context.fill(x + 1, y + 1, x + 2, y + h - 1, VanillaStyle.withAlpha(0xFF281609, alpha));
        context.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, VanillaStyle.withAlpha(0xFF704623, alpha));
        context.fill(x + w - 2, y + 1, x + w - 1, y + h - 1, VanillaStyle.withAlpha(0xFF704623, alpha));
        context.outline(x, y, w, h, VanillaStyle.withAlpha(0xFF241307, alpha));
    }

    /** 橡木 3D 展示台凹槽（深胡桃木底座 + 金色角铁 + 动态魔法星芒）。 */
    public static void drawOakDisplayWell(GuiGraphicsExtractor context, int x, int y, int w, int h, float alpha) {
        if (w <= 4 || h <= 4) {
            return;
        }
        if (drawTiledTexture(context, TEX_PLANKS_DARK, x + 1, y + 1, w - 2, h - 2,
                96, 96, PLANK_TEX_SIZE, PLANK_TEX_SIZE,
                VanillaStyle.withAlpha(0xFFA88363, alpha))) {
            context.fillGradient(x + 1, y + 1, x + w - 1, y + h - 1,
                    VanillaStyle.withAlpha(0x38000000, alpha),
                    VanillaStyle.withAlpha(0x64000000, alpha));
        } else {
            context.fillGradient(x + 1, y + 1, x + w - 1, y + h - 1,
                    VanillaStyle.withAlpha(0xFF432813, alpha),
                    VanillaStyle.withAlpha(0xFF291608, alpha));
        }
        // 底部木质站台
        if (w >= 48 && h >= 64) {
            int pedW = Math.min(w - 20, 72);
            int pedX = x + (w - pedW) / 2;
            int pedY = y + h - 16;
            context.fillGradient(pedX, pedY, pedX + pedW, pedY + 7,
                    VanillaStyle.withAlpha(0xFF8C5B30, alpha),
                    VanillaStyle.withAlpha(0xFF593518, alpha));
            context.fill(pedX, pedY, pedX + pedW, pedY + 1, VanillaStyle.withAlpha(0xFFC4925A, alpha));
            context.outline(pedX, pedY, pedW, 7, VanillaStyle.withAlpha(0xFF261306, alpha));
        }

        context.outline(x, y, w, h, VanillaStyle.withAlpha(0xFF946327, alpha));
        if (w >= 28 && h >= 28) {
            drawGoldCorners(context, x, y, w, h, alpha);
            if (w >= 48) {
                long t = System.currentTimeMillis();
                float p1 = 0.45f + 0.55f * (float) Math.abs(Math.sin(t / 700.0));
                float p2 = 0.45f + 0.55f * (float) Math.abs(Math.sin(t / 850.0 + 1.8));
                int sGold = VanillaStyle.withAlpha(0xCCFDE68A, alpha * p1);
                int sBlue = VanillaStyle.withAlpha(0xCCA5D8FF, alpha * p2);
                int sPurple = VanillaStyle.withAlpha(0xCCD8B4FE, alpha * p1);
                drawSparkleCross(context, x + 11, y + 14, sBlue);
                drawSparkleCross(context, x + w - 13, y + 19, sGold);
                drawSparkleCross(context, x + 14, y + h - 22, sPurple);
                drawSparkleCross(context, x + w - 15, y + h - 18, sBlue);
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
            context.fill(x + 1, y + 1, x + w + 1, y + h + 1, VanillaStyle.withAlpha(0x30000000, alpha));
        }

        if (toggleState != null) {
            boolean on = toggleState;
            int top = on ? (hovered ? 0xFF39B859 : 0xFF2FA14A) : (hovered ? 0xFFC23636 : 0xFFA62B2B);
            int bot = on ? (hovered ? 0xFF248A3D : 0xFF1E7533) : (hovered ? 0xFF912222 : 0xFF781C1C);
            int border = on ? 0xFF134A20 : 0xFF4A0E0E;
            int hi = on ? 0xFF74E08C : 0xFFE36E6E;
            context.fillGradient(x + 1, y + 1, x + w - 1, y + h - 1,
                    VanillaStyle.withAlpha(top, alpha), VanillaStyle.withAlpha(bot, alpha));
            context.fill(x + 1, y + 1, x + w - 1, y + 2, VanillaStyle.withAlpha(hi, alpha * 0.78f));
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
        context.fill(x + 1, y + 1, x + w - 1, y + 2, VanillaStyle.withAlpha(hovered ? 0xFFF3C447 : 0xFFB07B45, alpha));
        context.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, VanillaStyle.withAlpha(0xFF3B220E, alpha));
        context.outline(x, y, w, h, VanillaStyle.withAlpha(hovered ? 0xFFE6B84C : 0xFF2A1609, alpha));
    }

    /** 橡木侧栏/顶栏页签（选中态为真实羊皮纸高光 + 绿宝石角点）。 */
    public static void drawOakTab(GuiGraphicsExtractor context, int x, int y, int w, int h,
                                  boolean active, boolean hovered, float alpha) {
        if (w <= 4 || h <= 4) {
            return;
        }
        if (active) {
            if (!drawTiledTexture(context, TEX_PARCHMENT, x + 1, y + 1, w - 2, h - 2,
                    128, 128, PARCHMENT_TEX_SIZE, PARCHMENT_TEX_SIZE,
                    VanillaStyle.withAlpha(0xFFFFFFFF, alpha))) {
                context.fillGradient(x + 1, y + 1, x + w - 1, y + h - 1,
                        VanillaStyle.withAlpha(0xFFF3E4C0, alpha),
                        VanillaStyle.withAlpha(0xFFE2CFA3, alpha));
            }
            context.fill(x + 1, y + 1, x + w - 1, y + 2, VanillaStyle.withAlpha(0xFFFFF8E8, alpha));
            context.outline(x, y, w, h, VanillaStyle.withAlpha(0xFFA67638, alpha));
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
        context.fillGradient(x + 1, y + 1, x + w - 1, y + h - 1,
                VanillaStyle.withAlpha(0xFF331D0C, alpha),
                VanillaStyle.withAlpha(0xFF241407, alpha));
        context.outline(x, y, w, h, VanillaStyle.withAlpha(hovered ? 0xFFE6B84C : 0xFF1A0E05, alpha));

        int innerW = Math.max(0, w - 4);
        int knobW = 7;
        int travelW = Math.max(0, innerW - knobW);
        double clamped = Math.max(0.0d, Math.min(1.0d, normalizedValue));
        int knobX = x + 2 + (int) Math.round(travelW * clamped);

        int fillRight = Math.min(x + w - 2, knobX + knobW / 2);
        if (active && fillRight > x + 2) {
            int redTop = hovered ? 0xFFE63E32 : 0xFFD42C24;
            int redBot = hovered ? 0xFFB0221C : 0xFF991B16;
            context.fillGradient(x + 2, y + 3, fillRight, y + h - 3,
                    VanillaStyle.withAlpha(redTop, alpha),
                    VanillaStyle.withAlpha(redBot, alpha));
            int spark = VanillaStyle.withAlpha(0xFFFF8A75, alpha);
            for (int sx = x + 6; sx < fillRight - 3; sx += 11) {
                int sy = y + 4 + ((sx / 11) % Math.max(1, h - 9));
                context.fill(sx, sy, sx + 2, sy + 1, spark);
            }
        }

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

    private static void drawSparkleCross(GuiGraphicsExtractor context, int cx, int cy, int color) {
        context.fill(cx, cy - 2, cx + 1, cy + 3, color);
        context.fill(cx - 2, cy, cx + 3, cy + 1, color);
    }

    // ==================== 纹理平铺与角色精灵绘制底层 ====================

    private static boolean drawTiledTexture(GuiGraphicsExtractor context, Identifier tex,
                                            int x, int y, int w, int h,
                                            int tileW, int tileH, int texW, int texH,
                                            int tintArgb) {
        if (context == null || w <= 0 || h <= 0 || (tintArgb >>> 24) == 0) {
            return false;
        }
        if (!NineSliceRenderer.isTextureAvailable(tex)) {
            return false;
        }
        try {
            float uPerPx = texW / (float) tileW;
            float vPerPx = texH / (float) tileH;
            for (int dy = 0; dy < h; dy += tileH) {
                int dh = Math.min(tileH, h - dy);
                int srcH = Math.max(1, Math.round(dh * vPerPx));
                for (int dx = 0; dx < w; dx += tileW) {
                    int dw = Math.min(tileW, w - dx);
                    int srcW = Math.max(1, Math.round(dw * uPerPx));
                    context.blit(RenderPipelines.GUI_TEXTURED, tex,
                            x + dx, y + dy,
                            0.0f, 0.0f,
                            dw, dh,
                            srcW, srcH,
                            texW, texH,
                            tintArgb);
                }
            }
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** 绘制独立透明背景 PNG 精灵图（等比不失真）。 */
    public static void drawSprite(GuiGraphicsExtractor context, Identifier tex,
                                  int texW, int texH,
                                  int dstX, int dstY, int dstW, int dstH, float alpha) {
        if (context == null || dstW <= 0 || dstH <= 0 || alpha <= 0.01f) {
            return;
        }
        if (!NineSliceRenderer.isTextureAvailable(tex)) {
            return;
        }
        try {
            int tint = VanillaStyle.withAlpha(0xFFFFFFFF, alpha);
            context.blit(RenderPipelines.GUI_TEXTURED, tex,
                    dstX, dstY,
                    0.0f, 0.0f,
                    dstW, dstH,
                    texW, texH,
                    texW, texH,
                    tint);
        } catch (Throwable ignored) {
        }
    }

    /** 绘制带轻盈悬浮呼吸动画与闪烁星光的悦灵（Allay）。 */
    public static void drawAllay(GuiGraphicsExtractor context, int x, int y, int w, int h, float alpha) {
        long t = System.currentTimeMillis();
        int bob = (int) Math.round(Math.sin(t / 420.0) * 2.5);
        int ay = y + bob;
        drawSprite(context, TEX_ALLAY, ALLAY_TEX_W, ALLAY_TEX_H, x, ay, w, h, alpha);
        if (alpha > 0.2f && NineSliceRenderer.isTextureAvailable(TEX_ALLAY)) {
            float p1 = 0.35f + 0.65f * (float) Math.abs(Math.sin(t / 520.0));
            float p2 = 0.35f + 0.65f * (float) Math.abs(Math.sin(t / 610.0 + 2.1));
            drawSparkleCross(context, x + 2, ay + 4, VanillaStyle.withAlpha(0xFF9BF6FF, alpha * p1));
            drawSparkleCross(context, x + w - 3, ay + h - 6, VanillaStyle.withAlpha(0xFFFDE68A, alpha * p2));
        }
    }

    public static void drawZombie(GuiGraphicsExtractor context, int x, int y, int w, int h, float alpha) {
        drawSprite(context, TEX_ZOMBIE, ZOMBIE_TEX_W, ZOMBIE_TEX_H, x, y, w, h, alpha);
    }

    public static void drawFox(GuiGraphicsExtractor context, int x, int y, int w, int h, float alpha) {
        drawSprite(context, TEX_FOX, FOX_TEX_W, FOX_TEX_H, x, y, w, h, alpha);
    }

    public static void drawParrot(GuiGraphicsExtractor context, int x, int y, int w, int h, float alpha) {
        drawSprite(context, TEX_PARROT, PARROT_TEX_W, PARROT_TEX_H, x, y, w, h, alpha);
    }

    public static void drawIronGolem(GuiGraphicsExtractor context, int x, int y, int w, int h, float alpha) {
        drawSprite(context, TEX_IRON_GOLEM, GOLEM_TEX_W, GOLEM_TEX_H, x, y, w, h, alpha);
    }

    public static void drawVillager(GuiGraphicsExtractor context, int x, int y, int w, int h, float alpha) {
        drawSprite(context, TEX_VILLAGER, VILLAGER_TEX_W, VILLAGER_TEX_H, x, y, w, h, alpha);
    }

    public static void drawChicken(GuiGraphicsExtractor context, int x, int y, int w, int h, float alpha) {
        drawSprite(context, TEX_CHICKEN, CHICKEN_TEX_W, CHICKEN_TEX_H, x, y, w, h, alpha);
    }

    public static void drawCreeper(GuiGraphicsExtractor context, int x, int y, int w, int h, float alpha) {
        drawSprite(context, TEX_CREEPER, CREEPER_TEX_W, CREEPER_TEX_H, x, y, w, h, alpha);
    }

    public static void drawCat(GuiGraphicsExtractor context, int x, int y, int w, int h, float alpha) {
        drawSprite(context, TEX_CAT, CAT_TEX_W, CAT_TEX_H, x, y, w, h, alpha);
    }

    public static void drawEnderman(GuiGraphicsExtractor context, int x, int y, int w, int h, float alpha) {
        drawSprite(context, TEX_ENDERMAN, ENDERMAN_TEX_W, ENDERMAN_TEX_H, x, y, w, h, alpha);
    }

    public static void drawAxolotl(GuiGraphicsExtractor context, int x, int y, int w, int h, float alpha) {
        drawSprite(context, TEX_AXOLOTL, AXOLOTL_TEX_W, AXOLOTL_TEX_H, x, y, w, h, alpha);
    }

    private static int guiWidth() {
        try {
            Minecraft mc = Minecraft.getInstance();
            return mc != null && mc.getWindow() != null ? mc.getWindow().getGuiScaledWidth() : 1280;
        } catch (Throwable ignored) {
            return 1280;
        }
    }

    // ==================== 各界面专属生物插图（5 大界面零重复！） ====================

    /** 统一设置页（村庄/工匠主题）：村民工匠 + 小白鸡 + 铁傀儡（举虞美人） + 底部工匠道具角标。 */
    public static void drawSettingsDecor(GuiGraphicsExtractor context, int panelX, int panelY, int panelH) {
        drawSettingsDecor(context, panelX, panelY, 0, panelH);
    }

    public static void drawSettingsDecor(GuiGraphicsExtractor context, int panelX, int panelY, int panelW, int panelH) {
        int sw = guiWidth();
        // 左上角村民工匠抱臂探头
        drawVillager(context, Math.max(0, panelX - 18), Math.max(0, panelY - 31), 39, 39, 1.0f);

        if (panelW >= 220) {
            // 顶框右部站立小白鸡（避开右侧功能按钮）
            drawChicken(context, Math.min(sw - 34, panelX + panelW - 50), Math.max(0, panelY - 29), 30, 32, 1.0f);

            // 右下角铁傀儡举虞美人（贴着外右边缘站立，绝不遮挡保存/取消按钮）
            int gx = panelX + panelW - 4;
            int gy = panelY + panelH - 54;
            if (gx + 54 <= sw && gy >= 0) {
                drawIronGolem(context, gx, gy, 56, 50, 1.0f);
            }
        }

        if (settingsDecorItems == null) {
            settingsDecorItems = buildStacks(Items.ANVIL, Items.CRAFTING_TABLE, Items.REPEATER, Items.REDSTONE_TORCH);
        }
        drawDecorStrip(context, settingsDecorItems, panelX - 4, panelY + panelH - 12);
    }

    /** 键位记忆本（书卷/夜间主题）：橘白小猫 + 末影人（抱书） + 书本红石角标。 */
    public static void drawKeymapDecor(GuiGraphicsExtractor context, int panelX, int panelY, int panelH) {
        drawKeymapDecor(context, panelX, panelY, 0, panelH);
    }

    public static void drawKeymapDecor(GuiGraphicsExtractor context, int panelX, int panelY, int panelW, int panelH) {
        int sw = guiWidth();
        if (panelW >= 220) {
            // 顶框右上角橘白小猫乖巧蜷坐
            drawCat(context, Math.min(sw - 48, panelX + panelW - 56), Math.max(0, panelY - 27), 44, 33, 1.0f);

            // 右下外边缘末影人抱书守护备忘录
            int ex = panelX + panelW - 4;
            int ey = panelY + panelH - 64;
            if (ex + 44 <= sw && ey >= 0) {
                drawEnderman(context, ex, ey, 44, 60, 1.0f);
            }
        }

        if (keymapDecorItems == null) {
            keymapDecorItems = buildStacks(Items.WRITABLE_BOOK, Items.ENCHANTED_BOOK, Items.REDSTONE);
        }
        drawDecorStrip(context, keymapDecorItems, panelX - 2, panelY + panelH - 12);
    }

    /** 路径点工作台（野外探索主题）：苦力怕 + 睡着狐狸（见 WaypointScreen 分组浮窗）+ 粉色美西螈 + 探索道具角标。 */
    public static void drawWaypointDecor(GuiGraphicsExtractor context, int leftX, int bottomBarY) {
        drawWaypointDecor(context, guiWidth(), leftX, 0, 0, bottomBarY);
    }

    public static void drawWaypointDecor(GuiGraphicsExtractor context, int screenW,
                                         int topBarX, int topBarY, int topBarW, int bottomBarY) {
        int decorX = 10;
        if (waypointDecorItems == null) {
            waypointDecorItems = buildStacks(Items.COMPASS, Items.SPYGLASS, Items.FILLED_MAP, Items.SWEET_BERRIES);
        }
        drawDecorStrip(context, waypointDecorItems, decorX, bottomBarY - 2);
        // 底栏探索道具旁趴一只微笑粉色美西螈
        drawAxolotl(context, 76, Math.max(0, bottomBarY - 19), 44, 22, 1.0f);
    }

    /** 时装衣柜（梦幻闪光主题）：悦灵 Allay（悬浮呼吸 + 闪烁星光） + 剪刀/药水/花朵角标。 */
    public static void drawWardrobeDecor(GuiGraphicsExtractor context, int panelX, int panelY, int panelH) {
        drawWardrobeDecor(context, panelX, panelY, 0, panelH);
    }

    public static void drawWardrobeDecor(GuiGraphicsExtractor context, int panelX, int panelY, int panelW, int panelH) {
        int sw = guiWidth();
        if (panelW >= 220) {
            int ax = panelX + panelW - 6;
            if (ax + 44 <= sw) {
                drawAllay(context, ax, panelY + 34, 44, 30, 1.0f);
            }
        }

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
