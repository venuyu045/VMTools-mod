package com.venus.tools.common.gui;

import com.venus.tools.common.config.UiTheme;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 校验现行两套满配方块材质主题（橡木 / 深板岩）的全部 30 张贴图均真实存在、路径唯一且 PNG 宽高精确匹配。
 */
class BlockThemeAssetsTest {

    private static final Path RESOURCES_ROOT = Path.of("src", "main", "resources");

    @Test
    void allActiveThemesShouldHaveCompleteUniquePngAssetsMatchingDimensions() throws Exception {
        Set<String> allPaths = new HashSet<>();
        int verifiedCount = 0;

        for (UiTheme theme : UiTheme.values()) {
            BlockThemeAssets assets = BlockThemeAssets.forTheme(theme);
            assertNotNull(assets);
            assertNotNull(assets.style());
            assertNotNull(assets.decorItems());
            assertEquals(4, assets.tiles().all().size(), theme + " 应定义 4 张底纹");

            for (Identifier tile : assets.tiles().all()) {
                String rel = "assets/" + tile.getNamespace() + "/" + tile.getPath();
                assertTrue(allPaths.add(rel), "底纹路径重复: " + rel);
                Path file = RESOURCES_ROOT.resolve(rel);
                assertTrue(Files.exists(file), "缺失底纹 PNG: " + file);
                BufferedImage img = ImageIO.read(file.toFile());
                assertNotNull(img, "无法读取底纹 PNG: " + file);
                assertEquals(BlockThemeAssets.TILE_TEX_SIZE, img.getWidth(), "底纹宽不匹配: " + file);
                assertEquals(BlockThemeAssets.TILE_TEX_SIZE, img.getHeight(), "底纹高不匹配: " + file);
                verifiedCount++;
            }

            assertEquals(BlockThemeAssets.SpriteSlot.values().length, assets.sprites().size(),
                    theme + " 应定义全部 11 个生物槽位");
            for (BlockThemeAssets.SpriteSlot slot : BlockThemeAssets.SpriteSlot.values()) {
                BlockThemeAssets.SpriteAsset sp = assets.sprite(slot);
                assertNotNull(sp, theme + " 缺失槽位: " + slot);
                assertTrue(sp.width() > 0 && sp.height() > 0, theme + " 非法尺寸: " + slot);
                assertTrue(allPaths.add(sp.resourcePath()), "精灵路径重复: " + sp.resourcePath());
                Path file = RESOURCES_ROOT.resolve(sp.resourcePath());
                assertTrue(Files.exists(file), "缺失精灵 PNG: " + file);
                BufferedImage img = ImageIO.read(file.toFile());
                assertNotNull(img, "无法读取精灵 PNG: " + file);
                assertEquals(sp.width(), img.getWidth(), "精灵宽不匹配: " + file);
                assertEquals(sp.height(), img.getHeight(), "精灵高不匹配: " + file);
                verifiedCount++;
            }
        }

        assertEquals(30, allPaths.size(), "2 套满配主题应共声明 8 底纹 + 22 精灵 = 30 张独立贴图");
        assertEquals(30, verifiedCount, "全部 30 张贴图必须真实存在且尺寸精确一致");
    }
}
