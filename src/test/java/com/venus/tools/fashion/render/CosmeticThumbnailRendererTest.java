package com.venus.tools.fashion.render;

import com.venus.tools.fashion.cosmetic.CosmeticCategory;
import com.venus.tools.fashion.cosmetic.CosmeticDefinition;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * {@link CosmeticThumbnailRenderer} 观测视角与空安全边界测试。
 */
class CosmeticThumbnailRendererTest {

    @Test
    void defaultYawShouldFaceBackForWingsCapesAndBackCosmetics() {
        assertEquals(145.0, CosmeticThumbnailRenderer.defaultYawFor(dummy(CosmeticCategory.WINGS)));
        assertEquals(145.0, CosmeticThumbnailRenderer.defaultYawFor(dummy(CosmeticCategory.CAPE)));
        assertEquals(145.0, CosmeticThumbnailRenderer.defaultYawFor(dummy(CosmeticCategory.BACK)));
        assertEquals(35.0, CosmeticThumbnailRenderer.defaultYawFor(dummy(CosmeticCategory.HAT)));
        assertEquals(35.0, CosmeticThumbnailRenderer.defaultYawFor(dummy(CosmeticCategory.PET)));
        assertEquals(35.0, CosmeticThumbnailRenderer.defaultYawFor(null));
    }

    @Test
    void nullInputsShouldSafelyReturnNullInsteadOfThrowing() {
        assertNull(CosmeticThumbnailRenderer.getCardThumbnail(null, null));
        assertNull(CosmeticThumbnailRenderer.renderPreview(null, null, 35.0, 18.0));
        assertNull(CosmeticThumbnailRenderer.renderImage(null, null, 72, 35.0, 18.0));
    }

    private static CosmeticDefinition dummy(CosmeticCategory category) {
        return new CosmeticDefinition(
                "pack", "item", "Item", category,
                null, null, null, null,
                "body", Set.of(), 1.0f);
    }
}
