package com.venus.tools.fashion.render;

import com.venus.tools.fashion.cosmetic.CosmeticCategory;
import com.venus.tools.fashion.cosmetic.CosmeticDefinition;
import net.minecraft.resources.Identifier;
import uipreview.PreviewTextures;

import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.Map;

/**
 * UI 预览器用的 {@link CosmeticThumbnailRenderer} 替身。
 *
 * <p>在无显卡环境下用 Java2D 合成等距立体方块/羽毛/王冠造型注册到 {@link PreviewTextures}，
 * 让预览图可以直观检验 {@code WardrobeScreen} 卡片缩略图与右侧 3D 展示槽排版效果。
 */
public final class CosmeticThumbnailRenderer {

    private static final Map<String, Identifier> CARD_CACHE = new HashMap<>();

    private CosmeticThumbnailRenderer() {
    }

    public static Identifier getCardThumbnail(CosmeticDefinition def, CosmeticAssets.Entry assets) {
        if (def == null) {
            return null;
        }
        return CARD_CACHE.computeIfAbsent(def.id(), id -> {
            Identifier texId = Identifier.fromNamespaceAndPath("vmtools", "preview_card/" + Math.abs(id.hashCode()));
            PreviewTextures.register(texId, drawMock3D(def, 64, 30.0));
            return texId;
        });
    }

    public static Identifier renderPreview(CosmeticDefinition def, CosmeticAssets.Entry assets, double yawDeg, double pitchDeg) {
        if (def == null) {
            return null;
        }
        Identifier texId = Identifier.fromNamespaceAndPath("vmtools", "preview_detail/" + Math.abs(def.id().hashCode()));
        PreviewTextures.register(texId, drawMock3D(def, 128, yawDeg));
        return texId;
    }

    public static double defaultYawFor(CosmeticDefinition def) {
        if (def == null || def.category() == null) {
            return 28.0;
        }
        return switch (def.category()) {
            case CAPE, WINGS, BACK -> 145.0;
            default -> 28.0;
        };
    }

    private static BufferedImage drawMock3D(CosmeticDefinition def, int size, double yawDeg) {
        BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);

        Color base = baseColorFor(def);
        Color top = base.brighter();
        Color left = base;
        Color right = base.darker();

        int cx = size / 2;
        int cy = size / 2 + size / 10;
        int r = (int) (size * 0.28);
        int h = (int) (size * 0.30);

        // 立体等距体素（随分类稍微调整外观特征）
        if (def.category() == CosmeticCategory.WINGS) {
            int wingW = (int) (size * 0.32);
            int wingH = (int) (size * 0.42);
            g.setColor(right);
            g.fillPolygon(new Polygon(new int[]{cx - 2, cx - wingW, cx - wingW + 4, cx - 2},
                    new int[]{cy - wingH / 2, cy - wingH / 2 - 8, cy + wingH / 3, cy + 4}, 4));
            g.setColor(top);
            g.fillPolygon(new Polygon(new int[]{cx + 2, cx + wingW, cx + wingW - 4, cx + 2},
                    new int[]{cy - wingH / 2, cy - wingH / 2 - 8, cy + wingH / 3, cy + 4}, 4));
            g.setColor(left);
            g.fillRect(cx - 3, cy - wingH / 2, 6, wingH / 2 + 6);
        } else {
            double shift = Math.sin(Math.toRadians(yawDeg)) * (r * 0.18);
            int dx = (int) Math.round(shift);
            Polygon topFace = new Polygon(
                    new int[]{cx + dx, cx + r, cx - dx, cx - r},
                    new int[]{cy - h - r / 2, cy - h, cy - h + r / 2, cy - h}, 4);
            Polygon leftFace = new Polygon(
                    new int[]{cx - r, cx - dx, cx - dx, cx - r},
                    new int[]{cy - h, cy - h + r / 2, cy + r / 2, cy}, 4);
            Polygon rightFace = new Polygon(
                    new int[]{cx - dx, cx + r, cx + r, cx - dx},
                    new int[]{cy - h + r / 2, cy - h, cy, cy + r / 2}, 4);
            g.setPaint(new GradientPaint(cx - r, cy - h - r / 2, top, cx + r, cy - h, top.darker()));
            g.fillPolygon(topFace);
            g.setColor(left);
            g.fillPolygon(leftFace);
            g.setColor(right);
            g.fillPolygon(rightFace);

            if (def.category() == CosmeticCategory.PET) {
                g.setColor(Color.WHITE);
                g.fillRect(cx - r / 3, cy - h / 2, Math.max(2, size / 12), Math.max(2, size / 12));
                g.fillRect(cx + r / 6, cy - h / 2, Math.max(2, size / 12), Math.max(2, size / 12));
            }
        }
        g.dispose();
        return img;
    }

    private static Color baseColorFor(CosmeticDefinition def) {
        if (def.category() == null) {
            return new Color(0x5588CC);
        }
        return switch (def.category()) {
            case WINGS -> new Color(0x4FC3F7);
            case HAT -> new Color(0xC64458);
            case PET -> new Color(0x5B7699);
            case CAPE -> new Color(0x9C6B30);
            case BACK -> new Color(0x7B68EE);
            case AURA -> new Color(0xFFD54F);
            case OTHER -> new Color(0x8D99AE);
        };
    }
}
