package com.venus.tools.mixin;

import com.venus.tools.fashion.ping.core.PingPreviewState;
import com.venus.tools.technical.AirPlaceService;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 生电辅助：浮空放置右键拦截。
 *
 * <p>当浮空放置开启且准星指向空气、手持可放置方块时，接管 {@code startUseItem}
 * 并在候选位置发起合成方块交互，避免影响正常对实体/方块的右键操作及标点预览取消。
 */
@Mixin(Minecraft.class)
public abstract class AirPlaceMixin {

    @Shadow
    private int rightClickDelay;

    @Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
    private void vmtools$handleAirPlace(CallbackInfo ci) {
        if (PingPreviewState.isPendingOrPreviewing()) {
            return;
        }
        if (AirPlaceService.tryAirPlace((Minecraft) (Object) this)) {
            this.rightClickDelay = 4;
            ci.cancel();
        }
    }
}
