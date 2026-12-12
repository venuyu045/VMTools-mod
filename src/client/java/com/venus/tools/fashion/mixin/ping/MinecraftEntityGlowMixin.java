package com.venus.tools.fashion.mixin.ping;

import com.venus.tools.fashion.ping.render.PingHighlightTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 主路径实体高亮触发（#6）：当实体被长按预览指向或存在有效标点时，
 * 通过 {@link Minecraft#shouldEntityAppearGlowing} 让其启用原版贴身轮廓光。
 */
@Mixin(Minecraft.class)
public class MinecraftEntityGlowMixin {

    @Inject(method = "shouldEntityAppearGlowing", at = @At("HEAD"), cancellable = true)
    private void vmfashion$glowPingedEntity(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (PingHighlightTracker.highlightColorFor(entity) != 0) {
            cir.setReturnValue(true);
        }
    }
}
