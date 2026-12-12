package com.venus.tools.fashion.mixin.ping;

import com.venus.tools.fashion.ping.render.PingHighlightTracker;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.util.ARGB;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 实体轮廓色注入（#6）：为被标中或预览指向的实体赋予对应 {@code PingKind} 颜色。
 */
@Mixin(EntityRenderer.class)
public abstract class EntityRendererMixin<T extends Entity, S extends EntityRenderState> {

    @Inject(method = "extractRenderState", at = @At("RETURN"))
    private void vmfashion$applyPingOutlineColor(T entity, S state, float partialTick, CallbackInfo ci) {
        if (state == null) {
            return;
        }
        int color = PingHighlightTracker.highlightColorFor(entity);
        if (color != 0) {
            state.outlineColor = ARGB.opaque(color);
        }
    }
}
