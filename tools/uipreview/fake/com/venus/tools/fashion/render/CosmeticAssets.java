package com.venus.tools.fashion.render;

import com.venus.tools.fashion.cosmetic.CosmeticDefinition;
import net.minecraft.resources.Identifier;

/**
 * UI 预览器用的 {@link CosmeticAssets} 替身，免除 GeckoLib 与 OpenGL 依赖。
 */
public final class CosmeticAssets {

    private CosmeticAssets() {
    }

    public static Entry get(CosmeticDefinition def) {
        return def == null ? null : new Entry(def.id(), null);
    }

    public static void invalidate() {
    }

    public static int failureCount() {
        return 0;
    }

    public record Entry(String id, Identifier texture) {
    }
}
