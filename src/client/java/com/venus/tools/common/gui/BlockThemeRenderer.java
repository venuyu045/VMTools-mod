package com.venus.tools.common.gui;

import com.venus.tools.common.config.UiTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * 数据驱动的方块材质主题统一渲染器（橡木 / 深板岩 / 地狱岩 / 末地石）。
 *
 * <p>优先使用 {@link BlockThemeAssets} 中配置的像素风无缝底纹和透明背景生物精灵；
 * 当贴图缺失、玩家关闭自定义皮肤或处于无资源管理器测试环境时，自动无感回退为对应配色的矢量绘制。
 */
public final class BlockThemeRenderer {

    private static final int PLANK_HEIGHT = 12;
    private static final Map<UiTheme, CachedDecor> DECOR_CACHE = new EnumMap<>(UiTheme.class);

    private record CachedDecor(
            List<ItemStack> settings,
            List<ItemStack> keymap,
            List<ItemStack> waypoint,
            List<ItemStack> wardrobe
    ) {
    }

    private BlockThemeRenderer() {
    }

    public static BlockThemeAssets assets() {
        return BlockThemeAssets.current();
    }

    public static BlockThemeAssets.BlockThemeStyle style() {
        return assets().style();
    }

    // ==================== 无缝底纹与矢量回退 ====================

    /** 绘制带真实纹理平铺（贴图可用时）或矢量砖缝/木缝（回退）的底纹。 */
    public static void drawSurface(GuiGraphicsExtractor context, int x, int y, int w, int h,
                                   int topColor, int botColor, float alpha) {
        drawSurface(context, assets(), x, y, w, h, topColor, botColor, alpha);
    }

    public static void drawSurface(GuiGraphicsExtractor context, BlockThemeAssets a,
                                   int x, int y, int w, int h,
                                   int topColor, int botColor, float alpha) {
        if (w <= 0 || h <= 0 || alpha <= 0.01f) {
            return;
        }
        BlockThemeAssets.BlockThemeStyle s = a.style();
        Identifier tex = pickSurfaceTexture(a, topColor);
        int tile = h <= 26 ? 64 : (h <= 64 ? 96 : 128);
        if (drawTiledTexture(context, tex, x, y, w, h, tile, tile,
                BlockThemeAssets.TILE_TEX_SIZE, BlockThemeAssets.TILE_TEX_SIZE,
                VanillaStyle.withAlpha(0xFFFFFFFF, alpha))) {
            context.fillGradient(x, y, x + w, y + h,
                    VanillaStyle.withAlpha(0x18FFFFFF, alpha),
                    VanillaStyle.withAlpha(0x28000000, alpha));
            return;
        }

        // 矢量回退：橡木画木板接缝，石/岩类画交错砖缝
        context.fillGradient(x, y, x + w, y + h,
                VanillaStyle.withAlpha(topColor, alpha),
                VanillaStyle.withAlpha(botColor, alpha));
        int seamDark = VanillaStyle.withAlpha(s.seamDark(), alpha);
        int seamLight = VanillaStyle.withAlpha(s.seamLight(), alpha);
        int rowH = s.plankMode() ? PLANK_HEIGHT : 14;
        int colStep = s.plankMode() ? 46 : 28;
        int rowIdx = 0;
        for (int py = y + rowH; py < y + h - 1; py += rowH) {
            context.fill(x, py, x + w, py + 1, seamDark);
            if (py + 1 < y + h) {
                context.fill(x, py + 1, x + w, py + 2, seamLight);
            }
            int offset = (rowIdx % 2 == 0) ? colStep / 2 - 3 : colStep - 4;
            int rowBottom = Math.min(y + h, py);
            int rowTop = Math.max(y, py - rowH + 1);
            for (int px = x + offset; px < x + w - 2; px += colStep) {
                context.fill(px, rowTop, px + 1, rowBottom, seamDark);
            }
            rowIdx++;
        }
    }

    private static Identifier pickSurfaceTexture(BlockThemeAssets a, int topColor) {
        BlockThemeAssets.TileSet tiles = a.tiles();
        BlockThemeAssets.BlockThemeStyle s = a.style();
        int r = (topColor >> 16) & 0xFF;
        if (r <= s.darkPickThreshold() && NineSliceRenderer.isTextureAvailable(tiles.dark())) {
            return tiles.dark();
        }
        if (r >= s.midPickThreshold() && NineSliceRenderer.isTextureAvailable(tiles.mid())) {
            return tiles.mid();
        }
        return tiles.primary();
    }

    /** 在面板四角绘制立体 RPG 角铁、高光棱边与铆钉。 */
    public static void drawCorners(GuiGraphicsExtractor context, int x, int y, int w, int h, float alpha) {
        drawCorners(context, style(), x, y, w, h, alpha);
    }

    public static void drawCorners(GuiGraphicsExtractor context, BlockThemeAssets.BlockThemeStyle s,
                                   int x, int y, int w, int h, float alpha) {
        if (w < 48 || h < 36) {
            return;
        }
        int rim = VanillaStyle.withAlpha(s.cornerRim(), alpha);
        int main = VanillaStyle.withAlpha(s.cornerMain(), alpha);
        int shade = VanillaStyle.withAlpha(s.cornerShade(), alpha);
        int bright = VanillaStyle.withAlpha(s.cornerBright(), alpha);
        int rivet = VanillaStyle.withAlpha(s.cornerRivet(), alpha);

        int arm = Math.min(12, Math.max(7, Math.min(w, h) / 14));
        int thick = 4;

        // 左上角
        context.fill(x - 1, y - 1, x + arm, y + thick, rim);
        context.fill(x - 1, y - 1, x + thick, y + arm, rim);
        context.fill(x, y, x + arm - 1, y + thick - 1, main);
        context.fill(x, y, x + thick - 1, y + arm - 1, main);
        context.fill(x, y, x + arm - 2, y + 1, bright);
        context.fill(x, y, x + 1, y + arm - 2, bright);
        context.fill(x + 1, y + thick - 2, x + arm - 1, y + thick - 1, shade);
        context.fill(x + 2, y + 2, x + 3, y + 3, rivet);
        context.fill(x + arm - 3, y + 1, x + arm - 2, y + 2, rivet);
        context.fill(x + 1, y + arm - 3, x + 2, y + arm - 2, rivet);

        // 右上角
        int rx = x + w;
        context.fill(rx - arm, y - 1, rx + 1, y + thick, rim);
        context.fill(rx - thick, y - 1, rx + 1, y + arm, rim);
        context.fill(rx - arm + 1, y, rx, y + thick - 1, main);
        context.fill(rx - thick + 1, y, rx, y + arm - 1, main);
        context.fill(rx - arm + 2, y, rx, y + 1, bright);
        context.fill(rx - 1, y, rx, y + arm - 2, shade);
        context.fill(rx - 3, y + 2, rx - 2, y + 3, rivet);
        context.fill(rx - arm + 2, y + 1, rx - arm + 3, y + 2, rivet);
        context.fill(rx - 2, y + arm - 3, rx - 1, y + arm - 2, rivet);

        // 左下角
        int by = y + h;
        context.fill(x - 1, by - thick, x + arm, by + 1, rim);
        context.fill(x - 1, by - arm, x + thick, by + 1, rim);
        context.fill(x, by - thick + 1, x + arm - 1, by, main);
        context.fill(x, by - arm + 1, x + thick - 1, by, main);
        context.fill(x, by - arm + 1, x + 1, by, bright);
        context.fill(x + 1, by - 1, x + arm - 1, by, shade);
        context.fill(x + 2, by - 3, x + 3, by - 2, rivet);
        context.fill(x + arm - 3, by - 2, x + arm - 2, by - 1, rivet);
        context.fill(x + 1, by - arm + 2, x + 2, by - arm + 3, rivet);

        // 右下角
        context.fill(rx - arm, by - thick, rx + 1, by + 1, rim);
        context.fill(rx - thick, by - arm, rx + 1, by + 1, rim);
        context.fill(rx - arm + 1, by - thick + 1, rx, by, main);
        context.fill(rx - thick + 1, by - arm + 1, rx, by, main);
        context.fill(rx - arm + 1, by - 1, rx, by, shade);
        context.fill(rx - 1, by - arm + 1, rx, by, shade);
        context.fill(rx - 3, by - 3, rx - 2, by - 2, rivet);
        context.fill(rx - arm + 2, by - 2, rx - arm + 3, by - 1, rivet);
        context.fill(rx - 2, by - arm + 2, rx - 1, by - arm + 3, rivet);
    }

    // ==================== 面板、头带、内页与槽位 ====================

    public static void drawPanel(GuiGraphicsExtractor context, int x, int y, int w, int h, float alpha) {
        if (w <= 4 || h <= 4) {
            return;
        }
        BlockThemeAssets a = assets();
        BlockThemeAssets.BlockThemeStyle s = a.style();
        ThemePalette p = ThemePalette.of(a.theme());
        context.fill(x + 3, y + 4, x + w + 3, y + h + 4, VanillaStyle.withAlpha(0x52000000, alpha));

        drawSurface(context, a, x + 1, y + 1, w - 2, h - 2, p.panelBgTop(), p.panelBgBottom(), alpha);

        int hi = VanillaStyle.withAlpha(s.frameHighlight(), alpha);
        int midRim = VanillaStyle.withAlpha(s.frameMidRim(), alpha);
        int sh = VanillaStyle.withAlpha(s.frameShade(), alpha);
        context.fill(x + 1, y + 1, x + w - 1, y + 2, hi);
        context.fill(x + 1, y + 1, x + 2, y + h - 1, hi);
        context.fill(x + 2, y + 2, x + w - 2, y + 3, midRim);
        context.fill(x + 2, y + 2, x + 3, y + h - 2, midRim);
        context.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, sh);
        context.fill(x + w - 2, y + 1, x + w - 1, y + h - 1, sh);

        context.outline(x, y, w, h, VanillaStyle.withAlpha(p.outerBorder(), alpha));
        drawCorners(context, s, x, y, w, h, alpha);
    }

    public static void drawHeader(GuiGraphicsExtractor context, int x, int y, int w, int h,
                                  float alpha, boolean showAccentBar) {
        if (w <= 8 || h <= 6) {
            return;
        }
        BlockThemeAssets a = assets();
        BlockThemeAssets.BlockThemeStyle s = a.style();
        ThemePalette p = ThemePalette.of(a.theme());
        drawSurface(context, a, x + 2, y + 2, w - 4, h - 2, p.headerBgTop(), p.headerBgBottom(), alpha);
        context.fill(x + 2, y + 1, x + w - 2, y + 2, VanillaStyle.withAlpha(s.btnHi(), alpha));

        if (showAccentBar) {
            int barH = Math.max(8, h - 10);
            int barY = y + (h - barH) / 2;
            context.fill(x + 6, barY, x + 8, barY + barH, VanillaStyle.withAlpha(s.headerAccentBar(), alpha));
        }

        context.fill(x + 2, y + h, x + w - 2, y + h + 1, VanillaStyle.withAlpha(s.headerDividerDark(), alpha));
        context.fill(x + 2, y + h + 1, x + w - 2, y + h + 2, VanillaStyle.withAlpha(s.headerDividerLight(), alpha));
        drawCorners(context, s, x, y, w, Math.max(h + 24, 48), alpha);
    }

    public static void drawWindowHeader(GuiGraphicsExtractor context, int x, int y, int w, int h,
                                        boolean hovered, boolean expanded) {
        if (w <= 2 || h <= 2) {
            return;
        }
        BlockThemeAssets a = assets();
        BlockThemeAssets.BlockThemeStyle s = a.style();
        ThemePalette p = ThemePalette.of(a.theme());
        context.fill(x + 1, y + 2, x + w + 1, y + h + 2, 0x3C000000);
        int top = hovered ? p.headerHoverTop() : p.headerBgTop();
        int bot = hovered ? p.headerHoverBottom() : p.headerBgBottom();
        drawSurface(context, a, x + 1, y + 1, w - 2, h - 2, top, bot, 1.0f);
        context.fill(x + 1, y + 1, x + w - 1, y + 2, hovered ? s.cornerMain() : s.btnHi());
        context.fill(x + 1, y + h - 1, x + w - 1, y + h, s.frameShade());
        context.outline(x, y, w, h, hovered ? p.btnHoverBorder() : p.outerBorder());
    }

    /** 内页容器（羊皮纸 / 暗石板 / 焦褐纸 / 浅紫米纸）。 */
    public static void drawSheetPanel(GuiGraphicsExtractor context, int x, int y, int w, int h, float alpha) {
        if (w <= 4 || h <= 4) {
            return;
        }
        BlockThemeAssets a = assets();
        BlockThemeAssets.BlockThemeStyle s = a.style();
        if (drawTiledTexture(context, a.tiles().sheet(), x + 1, y + 1, w - 2, h - 2,
                160, 160, BlockThemeAssets.TILE_TEX_SIZE, BlockThemeAssets.TILE_TEX_SIZE,
                VanillaStyle.withAlpha(0xFFFFFFFF, alpha))) {
            context.fillGradient(x + 1, y + 1, x + w - 1, y + h - 1,
                    VanillaStyle.withAlpha(0x0EFFFFFF, alpha),
                    VanillaStyle.withAlpha(0x16000000, alpha));
        } else {
            context.fillGradient(x + 1, y + 1, x + w - 1, y + h - 1,
                    VanillaStyle.withAlpha(s.sheetTop(), alpha),
                    VanillaStyle.withAlpha(s.sheetBot(), alpha));
        }
        context.fill(x + 1, y + 1, x + w - 1, y + 2, VanillaStyle.withAlpha(s.sheetHighlight(), alpha));
        context.fill(x + 1, y + 1, x + 2, y + h - 1, VanillaStyle.withAlpha(s.sheetHighlight(), alpha));
        context.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, VanillaStyle.withAlpha(s.sheetShade(), alpha));
        context.fill(x + w - 2, y + 1, x + w - 1, y + h - 1, VanillaStyle.withAlpha(s.sheetShade(), alpha));
        context.outline(x, y, w, h, VanillaStyle.withAlpha(s.sheetBorder(), alpha));
    }

    /** 内页输入槽（搜索框 / 文本编辑框）。 */
    public static void drawSheetField(GuiGraphicsExtractor context, int x, int y, int w, int h,
                                      boolean focused, float alpha) {
        if (w <= 4 || h <= 4) {
            return;
        }
        BlockThemeAssets a = assets();
        BlockThemeAssets.BlockThemeStyle s = a.style();
        if (!drawTiledTexture(context, a.tiles().sheet(), x + 1, y + 1, w - 2, h - 2,
                128, 128, BlockThemeAssets.TILE_TEX_SIZE, BlockThemeAssets.TILE_TEX_SIZE,
                VanillaStyle.withAlpha(s.sheetTextShadow() ? 0xFFE6ECF5 : 0xFFFFFCF2, alpha))) {
            context.fillGradient(x + 1, y + 1, x + w - 1, y + h - 1,
                    VanillaStyle.withAlpha(s.fieldTop(), alpha),
                    VanillaStyle.withAlpha(s.fieldBot(), alpha));
        }
        context.fill(x + 1, y + 1, x + w - 1, y + 2, VanillaStyle.withAlpha(s.sheetShade(), alpha * 0.7f));
        context.outline(x, y, w, h, VanillaStyle.withAlpha(focused ? s.fieldFocusBorder() : s.fieldBorder(), alpha));
    }

    /** 深色凹槽（衣柜卡片 / 键盘底槽 / 日志区）。 */
    public static void drawSlot(GuiGraphicsExtractor context, int x, int y, int w, int h, float alpha) {
        if (w <= 2 || h <= 2) {
            return;
        }
        BlockThemeAssets a = assets();
        BlockThemeAssets.BlockThemeStyle s = a.style();
        ThemePalette p = ThemePalette.of(a.theme());
        if (drawTiledTexture(context, a.tiles().dark(), x + 1, y + 1, w - 2, h - 2,
                96, 96, BlockThemeAssets.TILE_TEX_SIZE, BlockThemeAssets.TILE_TEX_SIZE,
                VanillaStyle.withAlpha(s.slotTint(), alpha))) {
            context.fill(x + 1, y + 1, x + w - 1, y + h - 1, VanillaStyle.withAlpha(0x38000000, alpha));
        } else {
            context.fillGradient(x + 1, y + 1, x + w - 1, y + h - 1,
                    VanillaStyle.withAlpha(p.slotBgTop(), alpha),
                    VanillaStyle.withAlpha(p.slotBgBottom(), alpha));
        }
        context.fill(x + 1, y + 1, x + w - 1, y + 2, VanillaStyle.withAlpha(p.outerBorder(), alpha));
        context.fill(x + 1, y + 1, x + 2, y + h - 1, VanillaStyle.withAlpha(p.outerBorder(), alpha));
        context.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, VanillaStyle.withAlpha(p.slotBorder(), alpha));
        context.fill(x + w - 2, y + 1, x + w - 1, y + h - 1, VanillaStyle.withAlpha(p.slotBorder(), alpha));
        context.outline(x, y, w, h, VanillaStyle.withAlpha(p.outerBorder(), alpha));
    }

    /** 3D 展示台凹槽（深底纹 + 底座 + 角铁 + 动态星芒）。 */
    public static void drawDisplayWell(GuiGraphicsExtractor context, int x, int y, int w, int h, float alpha) {
        if (w <= 4 || h <= 4) {
            return;
        }
        BlockThemeAssets a = assets();
        BlockThemeAssets.BlockThemeStyle s = a.style();
        ThemePalette p = ThemePalette.of(a.theme());
        if (drawTiledTexture(context, a.tiles().dark(), x + 1, y + 1, w - 2, h - 2,
                96, 96, BlockThemeAssets.TILE_TEX_SIZE, BlockThemeAssets.TILE_TEX_SIZE,
                VanillaStyle.withAlpha(s.wellTint(), alpha))) {
            context.fillGradient(x + 1, y + 1, x + w - 1, y + h - 1,
                    VanillaStyle.withAlpha(0x38000000, alpha),
                    VanillaStyle.withAlpha(0x64000000, alpha));
        } else {
            context.fillGradient(x + 1, y + 1, x + w - 1, y + h - 1,
                    VanillaStyle.withAlpha(p.wellBgTop(), alpha),
                    VanillaStyle.withAlpha(p.wellBgBottom(), alpha));
        }

        if (w >= 48 && h >= 64) {
            int pedW = Math.min(w - 20, 72);
            int pedX = x + (w - pedW) / 2;
            int pedY = y + h - 16;
            context.fillGradient(pedX, pedY, pedX + pedW, pedY + 7,
                    VanillaStyle.withAlpha(s.pedestalTop(), alpha),
                    VanillaStyle.withAlpha(s.pedestalBot(), alpha));
            context.fill(pedX, pedY, pedX + pedW, pedY + 1, VanillaStyle.withAlpha(s.pedestalHi(), alpha));
            context.outline(pedX, pedY, pedW, 7, VanillaStyle.withAlpha(s.pedestalBorder(), alpha));
        }

        context.outline(x, y, w, h, VanillaStyle.withAlpha(p.wellBorder(), alpha));
        if (w >= 28 && h >= 28) {
            drawCorners(context, s, x, y, w, h, alpha);
            if (w >= 48) {
                long t = System.currentTimeMillis();
                float p1 = 0.45f + 0.55f * (float) Math.abs(Math.sin(t / 700.0));
                float p2 = 0.45f + 0.55f * (float) Math.abs(Math.sin(t / 850.0 + 1.8));
                drawSparkleCross(context, x + 11, y + 14, VanillaStyle.withAlpha(s.sparkleA(), alpha * p1));
                drawSparkleCross(context, x + w - 13, y + 19, VanillaStyle.withAlpha(s.sparkleB(), alpha * p2));
                drawSparkleCross(context, x + 14, y + h - 22, VanillaStyle.withAlpha(s.sparkleC(), alpha * p1));
                drawSparkleCross(context, x + w - 15, y + h - 18, VanillaStyle.withAlpha(s.sparkleA(), alpha * p2));
            }
        }
    }

    // ==================== 按钮、页签与滑条 ====================

    public static void drawButton(GuiGraphicsExtractor context, int x, int y, int w, int h,
                                  boolean hovered, boolean accented, boolean active,
                                  Boolean toggleState, float alpha) {
        drawButton(context, x, y, w, h, hovered, accented, false, active, toggleState, alpha);
    }

    public static void drawButton(GuiGraphicsExtractor context, int x, int y, int w, int h,
                                  boolean hovered, boolean accented, boolean danger, boolean active,
                                  Boolean toggleState, float alpha) {
        if (w <= 2 || h <= 2) {
            return;
        }
        BlockThemeAssets a = assets();
        BlockThemeAssets.BlockThemeStyle s = a.style();
        ThemePalette p = ThemePalette.of(a.theme());

        if (active && h >= 14) {
            context.fill(x + 1, y + 1, x + w + 1, y + h + 1, VanillaStyle.withAlpha(0x30000000, alpha));
        }

        if (toggleState != null) {
            boolean on = toggleState;
            int top = on ? (hovered ? s.toggleOnHoverTop() : s.toggleOnTop())
                    : (hovered ? s.toggleOffHoverTop() : s.toggleOffTop());
            int bot = on ? (hovered ? s.toggleOnHoverBot() : s.toggleOnBot())
                    : (hovered ? s.toggleOffHoverBot() : s.toggleOffBot());
            int border = on ? s.toggleOnBorder() : s.toggleOffBorder();
            int hi = on ? s.toggleOnHi() : s.toggleOffHi();
            context.fillGradient(x + 1, y + 1, x + w - 1, y + h - 1,
                    VanillaStyle.withAlpha(top, alpha), VanillaStyle.withAlpha(bot, alpha));
            context.fill(x + 1, y + 1, x + w - 1, y + 2, VanillaStyle.withAlpha(hi, alpha * 0.78f));
            context.outline(x, y, w, h, VanillaStyle.withAlpha(hovered ? s.cornerMain() : border, alpha));

            if (w >= 44 && h >= 12) {
                int outer = VanillaStyle.withAlpha(on ? s.gemOnOuter() : s.gemOffOuter(), alpha);
                int mid = VanillaStyle.withAlpha(on ? s.gemOnMid() : s.gemOffMid(), alpha);
                int core = VanillaStyle.withAlpha(on ? s.gemOnCore() : s.gemOffCore(), alpha);
                int gy = y + (h - 6) / 2;
                drawGemIcon(context, x + 5, gy, outer, mid, core);
                drawGemIcon(context, x + w - 11, gy, outer, mid, core);
            }
            return;
        }

        if (!active) {
            context.fillGradient(x + 1, y + 1, x + w - 1, y + h - 1,
                    VanillaStyle.withAlpha(p.btnDisabledBg(), alpha),
                    VanillaStyle.withAlpha(p.btnDisabledBorder(), alpha));
            context.outline(x, y, w, h, VanillaStyle.withAlpha(p.outerBorder(), alpha));
            return;
        }

        if (danger) {
            int top = hovered ? s.dangerHoverTop() : s.dangerTop();
            int bot = hovered ? s.dangerHoverBot() : s.dangerBot();
            context.fillGradient(x + 1, y + 1, x + w - 1, y + h - 1,
                    VanillaStyle.withAlpha(top, alpha), VanillaStyle.withAlpha(bot, alpha));
            context.fill(x + 1, y + 1, x + w - 1, y + 2, VanillaStyle.withAlpha(s.dangerHi(), alpha * 0.7f));
            context.outline(x, y, w, h, VanillaStyle.withAlpha(hovered ? s.cornerMain() : s.dangerBorder(), alpha));
            return;
        }

        if (accented) {
            int top = hovered ? s.accentHoverTop() : s.accentTop();
            int bot = hovered ? s.accentHoverBot() : s.accentBot();
            context.fillGradient(x + 1, y + 1, x + w - 1, y + h - 1,
                    VanillaStyle.withAlpha(top, alpha), VanillaStyle.withAlpha(bot, alpha));
            context.fill(x + 1, y + 1, x + w - 1, y + 2, VanillaStyle.withAlpha(s.accentHi(), alpha));
            context.outline(x, y, w, h, VanillaStyle.withAlpha(hovered ? s.cornerMain() : s.accentBorder(), alpha));
            return;
        }

        int top = hovered ? p.btnHoverTop() : p.btnBgTop();
        int bot = hovered ? p.btnHoverBottom() : p.btnBgBottom();
        drawSurface(context, a, x + 1, y + 1, w - 2, h - 2, top, bot, alpha);
        context.fill(x + 1, y + 1, x + w - 1, y + 2, VanillaStyle.withAlpha(hovered ? s.cornerMain() : s.btnHi(), alpha));
        context.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, VanillaStyle.withAlpha(s.btnShade(), alpha));
        context.outline(x, y, w, h, VanillaStyle.withAlpha(hovered ? p.btnHoverBorder() : p.btnBorder(), alpha));
    }

    public static void drawTab(GuiGraphicsExtractor context, int x, int y, int w, int h,
                               boolean active, boolean hovered, float alpha) {
        if (w <= 4 || h <= 4) {
            return;
        }
        BlockThemeAssets a = assets();
        BlockThemeAssets.BlockThemeStyle s = a.style();
        ThemePalette p = ThemePalette.of(a.theme());
        if (active) {
            if (!drawTiledTexture(context, a.tiles().sheet(), x + 1, y + 1, w - 2, h - 2,
                    128, 128, BlockThemeAssets.TILE_TEX_SIZE, BlockThemeAssets.TILE_TEX_SIZE,
                    VanillaStyle.withAlpha(0xFFFFFFFF, alpha))) {
                context.fillGradient(x + 1, y + 1, x + w - 1, y + h - 1,
                        VanillaStyle.withAlpha(s.sheetTop(), alpha),
                        VanillaStyle.withAlpha(s.sheetBot(), alpha));
            }
            context.fill(x + 1, y + 1, x + w - 1, y + 2, VanillaStyle.withAlpha(s.sheetHighlight(), alpha));
            context.outline(x, y, w, h, VanillaStyle.withAlpha(s.tabActiveBorder(), alpha));
            if (w >= 24) {
                drawGemIcon(context, x + w - 7, y + 2,
                        VanillaStyle.withAlpha(s.gemOnOuter(), alpha),
                        VanillaStyle.withAlpha(s.gemOnMid(), alpha),
                        VanillaStyle.withAlpha(s.gemOnCore(), alpha));
            }
            return;
        }
        int top = hovered ? p.headerHoverTop() : p.btnBgTop();
        int bot = hovered ? p.headerHoverBottom() : p.btnBgBottom();
        drawSurface(context, a, x + 1, y + 1, w - 2, h - 2, top, bot, alpha);
        context.fill(x + 1, y + 1, x + w - 1, y + 2, VanillaStyle.withAlpha(hovered ? s.cornerMain() : s.btnHi(), alpha));
        context.outline(x, y, w, h, VanillaStyle.withAlpha(hovered ? p.btnHoverBorder() : p.btnBorder(), alpha));
    }

    public static void drawSlider(GuiGraphicsExtractor context, int x, int y, int w, int h,
                                  double normalizedValue, boolean hovered, boolean active, float alpha) {
        if (w <= 6 || h <= 6) {
            return;
        }
        BlockThemeAssets.BlockThemeStyle s = style();
        ThemePalette p = ThemePalette.of(assets().theme());
        context.fillGradient(x + 1, y + 1, x + w - 1, y + h - 1,
                VanillaStyle.withAlpha(s.sliderTrackTop(), alpha),
                VanillaStyle.withAlpha(s.sliderTrackBot(), alpha));
        context.outline(x, y, w, h, VanillaStyle.withAlpha(hovered ? p.btnHoverBorder() : p.outerBorder(), alpha));

        int innerW = Math.max(0, w - 4);
        int knobW = 7;
        int travelW = Math.max(0, innerW - knobW);
        double clamped = Math.max(0.0d, Math.min(1.0d, normalizedValue));
        int knobX = x + 2 + (int) Math.round(travelW * clamped);

        int fillRight = Math.min(x + w - 2, knobX + knobW / 2);
        if (active && fillRight > x + 2) {
            int fTop = hovered ? s.sliderFillHoverTop() : s.sliderFillTop();
            int fBot = hovered ? s.sliderFillHoverBot() : s.sliderFillBot();
            context.fillGradient(x + 2, y + 3, fillRight, y + h - 3,
                    VanillaStyle.withAlpha(fTop, alpha),
                    VanillaStyle.withAlpha(fBot, alpha));
            int spark = VanillaStyle.withAlpha(s.sliderSpark(), alpha);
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

    // ==================== 纹理平铺与精灵绘制 ====================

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

    /** 绘制指定槽位的透明背景 PNG 精灵图（按真实比例适配目标框，不失真）。 */
    public static void drawSlotSprite(GuiGraphicsExtractor context, BlockThemeAssets.SpriteSlot slot,
                                      int dstX, int dstY, int boxW, int boxH, float alpha) {
        if (context == null || boxW <= 0 || boxH <= 0 || alpha <= 0.01f) {
            return;
        }
        BlockThemeAssets.SpriteAsset sp = assets().sprite(slot);
        if (sp == null || !NineSliceRenderer.isTextureAvailable(sp.texture())) {
            return;
        }
        drawSprite(context, sp.texture(), sp.width(), sp.height(), dstX, dstY, boxW, boxH, alpha);
    }

    /** 绘制带轻盈悬浮呼吸动画与闪烁星光的精灵（衣柜右侧专用）。 */
    public static void drawFloatingSlotSprite(GuiGraphicsExtractor context, BlockThemeAssets.SpriteSlot slot,
                                              int x, int y, int w, int h, float alpha) {
        BlockThemeAssets a = assets();
        BlockThemeAssets.SpriteAsset sp = a.sprite(slot);
        if (sp == null || !NineSliceRenderer.isTextureAvailable(sp.texture())) {
            return;
        }
        long t = System.currentTimeMillis();
        int bob = (int) Math.round(Math.sin(t / 420.0) * 2.5);
        int ay = y + bob;
        drawSprite(context, sp.texture(), sp.width(), sp.height(), x, ay, w, h, alpha);
        if (alpha > 0.2f) {
            float p1 = 0.35f + 0.65f * (float) Math.abs(Math.sin(t / 520.0));
            float p2 = 0.35f + 0.65f * (float) Math.abs(Math.sin(t / 610.0 + 2.1));
            drawSparkleCross(context, x + 2, ay + 4, VanillaStyle.withAlpha(a.style().sparkleA(), alpha * p1));
            drawSparkleCross(context, x + w - 3, ay + h - 6, VanillaStyle.withAlpha(a.style().sparkleB(), alpha * p2));
        }
    }

    public static void drawSprite(GuiGraphicsExtractor context, Identifier tex,
                                  int texW, int texH,
                                  int dstX, int dstY, int dstW, int dstH, float alpha) {
        if (context == null || dstW <= 0 || dstH <= 0 || alpha <= 0.01f || texW <= 0 || texH <= 0) {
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

    private static int guiWidth() {
        try {
            Minecraft mc = Minecraft.getInstance();
            return mc != null && mc.getWindow() != null ? mc.getWindow().getGuiScaledWidth() : 1280;
        } catch (Throwable ignored) {
            return 1280;
        }
    }

    private static int guiHeight() {
        try {
            Minecraft mc = Minecraft.getInstance();
            return mc != null && mc.getWindow() != null ? mc.getWindow().getGuiScaledHeight() : 720;
        } catch (Throwable ignored) {
            return 720;
        }
    }

    // ==================== 5 大界面专属生物与道具装饰 ====================

    public static void drawSettingsDecor(GuiGraphicsExtractor context, int panelX, int panelY, int panelW, int panelH) {
        int sw = guiWidth();
        // 矮屏幕（panelY 贴近顶部）时隐藏顶角装饰精灵，防止遮挡标题栏与右上角按钮
        if (panelY >= 24) {
            drawSlotSprite(context, BlockThemeAssets.SpriteSlot.SETTINGS_TOP_LEFT,
                    Math.max(0, panelX - 18), Math.max(0, panelY - 31), 39, 39, 1.0f);
            if (panelW >= 220) {
                drawSlotSprite(context, BlockThemeAssets.SpriteSlot.SETTINGS_TOP_RIGHT,
                        Math.min(sw - 34, panelX + panelW - 50), Math.max(0, panelY - 29), 30, 32, 1.0f);
            }
        }
        if (panelW >= 220) {
            int gx = panelX + panelW - 4;
            int gy = panelY + panelH - 54;
            if (gx + 54 <= sw && gy >= 0) {
                drawSlotSprite(context, BlockThemeAssets.SpriteSlot.SETTINGS_BOTTOM_RIGHT,
                        gx, gy, 56, 50, 1.0f);
            }
        }
        if (panelH >= 160) {
            drawDecorStrip(context, decor().settings(), panelX - 4, panelY + panelH - 12);
        }
    }

    public static void drawKeymapDecor(GuiGraphicsExtractor context, int panelX, int panelY, int panelW, int panelH) {
        int sw = guiWidth();
        if (panelW >= 220 && panelY >= 24) {
            drawSlotSprite(context, BlockThemeAssets.SpriteSlot.KEYMAP_TOP_RIGHT,
                    Math.min(sw - 48, panelX + panelW - 56), Math.max(0, panelY - 27), 44, 33, 1.0f);
        }
        if (panelW >= 220) {
            int ex = panelX + panelW - 4;
            int ey = panelY + panelH - 64;
            if (ex + 44 <= sw && ey >= 0) {
                drawSlotSprite(context, BlockThemeAssets.SpriteSlot.KEYMAP_BOTTOM_RIGHT,
                        ex, ey, 44, 60, 1.0f);
            }
        }
        if (panelH >= 180) {
            drawDecorStrip(context, decor().keymap(), panelX - 2, panelY + panelH - 12);
        }
    }

    public static void drawWaypointGroupDecor(GuiGraphicsExtractor context,
                                              int firstX, int firstY,
                                              int secondX, int secondY, int secondW,
                                              int minY) {
        if (firstY >= minY) {
            drawSlotSprite(context, BlockThemeAssets.SpriteSlot.WAYPOINT_GROUP_1,
                    Math.max(0, firstX - 4), firstY - 29, 32, 33, 1.0f);
        }
        if (secondY >= minY && secondW >= 60) {
            drawSlotSprite(context, BlockThemeAssets.SpriteSlot.WAYPOINT_GROUP_2,
                    secondX + secondW - 42, secondY - 22, 40, 26, 1.0f);
        }
    }

    public static void drawWaypointDecor(GuiGraphicsExtractor context, int bottomBarY) {
        drawDecorStrip(context, decor().waypoint(), 10, bottomBarY - 2);
        drawSlotSprite(context, BlockThemeAssets.SpriteSlot.WAYPOINT_BOTTOM,
                76, Math.max(0, bottomBarY - 19), 44, 22, 1.0f);
    }

    public static void drawWardrobeDecor(GuiGraphicsExtractor context, int panelX, int panelY, int panelW, int panelH) {
        int sw = guiWidth();
        if (panelW >= 220) {
            int ax = panelX + panelW;
            if (ax + 44 <= sw) {
                drawFloatingSlotSprite(context, BlockThemeAssets.SpriteSlot.WARDROBE_RIGHT,
                        ax, panelY + 34, 44, 30, 1.0f);
            }
        }
        if (panelY + panelH + 6 <= guiHeight()) {
            drawDecorStrip(context, decor().wardrobe(), panelX + 8, panelY + panelH - 12);
        }
    }

    public static void drawTutorialDecor(GuiGraphicsExtractor context, int screenW,
                                         int bubbleX, int bubbleY, int bubbleW) {
        if (bubbleY < 24) {
            return;
        }
        drawSlotSprite(context, BlockThemeAssets.SpriteSlot.TUTORIAL_TOP_LEFT,
                Math.max(0, bubbleX - 20), Math.max(0, bubbleY - 31), 44, 38, 1.0f);
        drawSlotSprite(context, BlockThemeAssets.SpriteSlot.TUTORIAL_TOP_RIGHT,
                Math.min(screenW - 30, bubbleX + bubbleW - 44), Math.max(0, bubbleY - 31), 28, 33, 1.0f);
    }

    private static CachedDecor decor() {
        BlockThemeAssets a = assets();
        return DECOR_CACHE.computeIfAbsent(a.theme(), t -> {
            BlockThemeAssets.DecorItems d = a.decorItems();
            return new CachedDecor(
                    buildStacks(d.settings()),
                    buildStacks(d.keymap()),
                    buildStacks(d.waypoint()),
                    buildStacks(d.wardrobe())
            );
        });
    }

    private static List<ItemStack> buildStacks(Supplier<List<Item>> itemsSupplier) {
        try {
            List<Item> items = itemsSupplier.get();
            if (items == null || items.isEmpty()) {
                return List.of();
            }
            ItemStack[] arr = new ItemStack[items.size()];
            for (int i = 0; i < items.size(); i++) {
                arr[i] = new ItemStack(items.get(i));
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
