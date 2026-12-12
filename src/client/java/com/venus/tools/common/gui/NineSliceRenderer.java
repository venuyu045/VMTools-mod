package com.venus.tools.common.gui;

import com.venus.tools.ToolsClient;
import com.venus.tools.common.config.ToolsConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 9-Slice（九宫格）贴图渲染底座 —— 为 Phase 4 全页面生图换装提供渲染基础设施。
 *
 * <p>核心能力：
 * <ul>
 *   <li>把一张源纹理按 {@code left / top / right / bottom} 切分为 9 个区域：四角保持原始像素不拉伸，
 *       四边单轴拉伸，中心双轴拉伸，确保任意尺寸面板与按钮都不产生边框变形；</li>
 *   <li>当目标尺寸小于四角边框之和时，自动按比例收缩边角切分（避免负尺寸或重叠溢出）；</li>
 *   <li>贴图资源不存在、未开启自定义皮肤、或运行在无资源管理器环境时，自动无感回退到
 *       {@link VanillaStyle} 矢量绘制。</li>
 * </ul>
 */
public final class NineSliceRenderer {

    /** Phase 4 皮肤贴图约定路径（缺失时自动回退矢量绘制）。 */
    public static final Identifier TEX_PANEL = skinTex("panel.png");
    public static final Identifier TEX_HEADER = skinTex("header.png");
    public static final Identifier TEX_SLOT = skinTex("slot.png");
    public static final Identifier TEX_BUTTON_NORMAL = skinTex("button_normal.png");
    public static final Identifier TEX_BUTTON_HOVER = skinTex("button_hover.png");
    public static final Identifier TEX_BUTTON_DISABLED = skinTex("button_disabled.png");
    public static final Identifier TEX_BUTTON_ACCENT = skinTex("button_accent.png");
    public static final Identifier TEX_TAB_ACTIVE = skinTex("tab_active.png");
    public static final Identifier TEX_TAB_INACTIVE = skinTex("tab_inactive.png");

    public static final SliceSpec DEFAULT_PANEL_SPEC = new SliceSpec(64, 64, 10, 10, 10, 10);
    public static final SliceSpec DEFAULT_BUTTON_SPEC = new SliceSpec(64, 32, 6, 6, 6, 6);
    public static final SliceSpec DEFAULT_SLOT_SPEC = new SliceSpec(32, 32, 4, 4, 4, 4);

    /** 贴图存在性缓存（资源重载时通过 {@link #invalidateCache()} 清空）。 */
    private static final Map<Identifier, Boolean> TEXTURE_EXISTS_CACHE = new ConcurrentHashMap<>();

    private NineSliceRenderer() {
    }

    private static Identifier skinTex(String fileName) {
        return Identifier.fromNamespaceAndPath(ToolsClient.MOD_ID, "textures/gui/skin/" + fileName);
    }

    /** 按钮皮肤状态枚举。 */
    public enum ButtonSkinState {
        NORMAL,
        HOVER,
        DISABLED,
        ACCENT
    }

    /**
     * 9 宫格源纹理切分定义（像素单位）。
     *
     * @param texWidth  源贴图总宽
     * @param texHeight 源贴图总高
     * @param left      左边距（不拉伸宽度）
     * @param top       上边距（不拉伸高度）
     * @param right     右边距（不拉伸宽度）
     * @param bottom    下边距（不拉伸高度）
     */
    public record SliceSpec(int texWidth, int texHeight, int left, int top, int right, int bottom) {
        public SliceSpec {
            texWidth = Math.max(1, texWidth);
            texHeight = Math.max(1, texHeight);
            left = Math.max(0, Math.min(left, texWidth));
            right = Math.max(0, Math.min(right, texWidth - left));
            top = Math.max(0, Math.min(top, texHeight));
            bottom = Math.max(0, Math.min(bottom, texHeight - top));
        }
    }

    /** 单个九宫格绘制切片（纯数据，便于单测验证几何切分）。 */
    public record SliceQuad(int dstX, int dstY, int dstW, int dstH, int srcU, int srcV, int srcW, int srcH) {
    }

    /**
     * 计算目标矩形的 9-Slice 切分切片列表（纯数学，脱离 Minecraft 可直接单测）。
     *
     * <p>宽高为 0 的边或中心块会被跳过；当目标宽高小于 {@code left + right} 或 {@code top + bottom}
     * 时，按比例缩小边角分配以确保各切片不越界、不产生负尺寸。
     */
    public static List<SliceQuad> computeQuads(int x, int y, int width, int height, SliceSpec spec) {
        if (width <= 0 || height <= 0 || spec == null) {
            return List.of();
        }
        int srcLeft = spec.left();
        int srcRight = spec.right();
        int srcCenterW = Math.max(0, spec.texWidth() - srcLeft - srcRight);
        int srcTop = spec.top();
        int srcBottom = spec.bottom();
        int srcCenterH = Math.max(0, spec.texHeight() - srcTop - srcBottom);

        int dstLeft = srcLeft;
        int dstRight = srcRight;
        if (dstLeft + dstRight > width && (dstLeft + dstRight) > 0) {
            dstLeft = (width * srcLeft) / (srcLeft + srcRight);
            dstRight = width - dstLeft;
        }
        int dstCenterW = Math.max(0, width - dstLeft - dstRight);

        int dstTop = srcTop;
        int dstBottom = srcBottom;
        if (dstTop + dstBottom > height && (dstTop + dstBottom) > 0) {
            dstTop = (height * srcTop) / (srcTop + srcBottom);
            dstBottom = height - dstTop;
        }
        int dstCenterH = Math.max(0, height - dstTop - dstBottom);

        int[] dstXs = {x, x + dstLeft, x + dstLeft + dstCenterW};
        int[] dstWs = {dstLeft, dstCenterW, dstRight};
        int[] srcUs = {0, srcLeft, srcLeft + srcCenterW};
        int[] srcWs = {srcLeft, srcCenterW, srcRight};

        int[] dstYs = {y, y + dstTop, y + dstTop + dstCenterH};
        int[] dstHs = {dstTop, dstCenterH, dstBottom};
        int[] srcVs = {0, srcTop, srcTop + srcCenterH};
        int[] srcHs = {srcTop, srcCenterH, srcBottom};

        List<SliceQuad> quads = new ArrayList<>(9);
        for (int row = 0; row < 3; row++) {
            if (dstHs[row] <= 0 || srcHs[row] <= 0) {
                continue;
            }
            for (int col = 0; col < 3; col++) {
                if (dstWs[col] <= 0 || srcWs[col] <= 0) {
                    continue;
                }
                quads.add(new SliceQuad(
                        dstXs[col], dstYs[row], dstWs[col], dstHs[row],
                        srcUs[col], srcVs[row], srcWs[col], srcHs[row]
                ));
            }
        }
        return quads;
    }

    /** 清空贴图可用性缓存（资源包重载后调用）。 */
    public static void invalidateCache() {
        TEXTURE_EXISTS_CACHE.clear();
    }

    /** 当前配置是否允许使用 9-Slice 自定义皮肤贴图。 */
    public static boolean isSkinEnabled() {
        try {
            ToolsClient client = ToolsClient.getInstance();
            ToolsConfig cfg = client == null ? null : client.getConfig();
            return cfg == null || cfg.getCommon().isCustomSkinEnabled();
        } catch (Throwable ignored) {
            return true;
        }
    }

    /** 判断指定贴图是否存在于当前资源包内（结果缓存）。 */
    public static boolean isTextureAvailable(Identifier texture) {
        if (texture == null || !isSkinEnabled()) {
            return false;
        }
        return TEXTURE_EXISTS_CACHE.computeIfAbsent(texture, id -> {
            try {
                Minecraft mc = Minecraft.getInstance();
                if (mc == null || mc.getResourceManager() == null) {
                    return false;
                }
                return mc.getResourceManager().getResource(id).isPresent();
            } catch (Throwable ignored) {
                return false;
            }
        });
    }

    /**
     * 按 9-Slice 绘制指定贴图；若贴图不存在或尺寸非法则返回 {@code false}，由调用方无感回退。
     */
    public static boolean drawNineSlice(GuiGraphicsExtractor context, Identifier texture,
                                        int x, int y, int width, int height,
                                        SliceSpec spec, int tintArgb) {
        if (context == null || width <= 0 || height <= 0 || (tintArgb >>> 24) == 0) {
            return false;
        }
        if (!isTextureAvailable(texture)) {
            return false;
        }
        List<SliceQuad> quads = computeQuads(x, y, width, height, spec);
        if (quads.isEmpty()) {
            return false;
        }
        for (int i = 0; i < quads.size(); i++) {
            SliceQuad q = quads.get(i);
            context.blit(RenderPipelines.GUI_TEXTURED, texture,
                    q.dstX(), q.dstY(),
                    (float) q.srcU(), (float) q.srcV(),
                    q.dstW(), q.dstH(),
                    q.srcW(), q.srcH(),
                    spec.texWidth(), spec.texHeight(),
                    tintArgb);
        }
        return true;
    }

    /** 绘制面板底图；贴图不存在时无感回退 {@link VanillaStyle#panel}。 */
    public static void drawPanel(GuiGraphicsExtractor context, int x, int y, int width, int height, float alpha) {
        int tint = VanillaStyle.withAlpha(0xFFFFFFFF, alpha);
        if (drawNineSlice(context, TEX_PANEL, x, y, width, height, DEFAULT_PANEL_SPEC, tint)) {
            return;
        }
        VanillaStyle.panel(context, x, y, width, height, alpha);
    }

    /** 绘制标题头带；贴图不存在时无感回退 {@link VanillaStyle#headerBanner}。 */
    public static void drawHeader(GuiGraphicsExtractor context, int x, int y, int width, int height, float alpha) {
        int tint = VanillaStyle.withAlpha(0xFFFFFFFF, alpha);
        if (drawNineSlice(context, TEX_HEADER, x, y, width, height, DEFAULT_SLOT_SPEC, tint)) {
            return;
        }
        VanillaStyle.headerBanner(context, x, y, width, height, alpha);
    }

    /** 绘制内容槽位；贴图不存在时无感回退 {@link VanillaStyle#slot}。 */
    public static void drawSlot(GuiGraphicsExtractor context, int x, int y, int width, int height, float alpha) {
        int tint = VanillaStyle.withAlpha(0xFFFFFFFF, alpha);
        if (drawNineSlice(context, TEX_SLOT, x, y, width, height, DEFAULT_SLOT_SPEC, tint)) {
            return;
        }
        VanillaStyle.slot(context, x, y, width, height, alpha);
    }

    /** 绘制按钮底图；贴图不存在时执行 {@code fallback} 矢量绘制。 */
    public static void drawButton(GuiGraphicsExtractor context, int x, int y, int width, int height,
                                  ButtonSkinState state, float alpha, Runnable fallback) {
        Identifier tex = switch (state) {
            case HOVER -> TEX_BUTTON_HOVER;
            case DISABLED -> TEX_BUTTON_DISABLED;
            case ACCENT -> TEX_BUTTON_ACCENT;
            case NORMAL -> TEX_BUTTON_NORMAL;
        };
        int tint = VanillaStyle.withAlpha(0xFFFFFFFF, alpha);
        if (drawNineSlice(context, tex, x, y, width, height, DEFAULT_BUTTON_SPEC, tint)) {
            return;
        }
        if (fallback != null) {
            fallback.run();
        }
    }
}
