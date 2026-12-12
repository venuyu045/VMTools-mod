package com.venus.tools.fashion.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.venus.tools.emote.EmoteBillboardRenderer;
import com.venus.tools.fashion.render.FashionRenderState;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.entity.Avatar;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 在提取渲染状态时把实体 UUID 写进 {@link AvatarRenderState}，
 * 并在名牌提交阶段叠加玩家头顶 3D 表情气泡（#7）。
 */
@Mixin(AvatarRenderer.class)
public class AvatarRendererMixin {

    @Inject(
            method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V",
            at = @At("RETURN")
    )
    private void vmfashion$captureUuid(Avatar entity, AvatarRenderState state, float partialTick, CallbackInfo ci) {
        if (entity != null && state instanceof FashionRenderState fashion) {
            fashion.vmfashion$setUuid(entity.getUUID());
        }
    }

    @Inject(
            method = "submitNameDisplay(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
            at = @At("RETURN")
    )
    private void vmtools$submitEmoteBillboard(AvatarRenderState state,
                                              PoseStack poseStack,
                                              SubmitNodeCollector collector,
                                              CameraRenderState camera,
                                              CallbackInfo ci) {
        EmoteBillboardRenderer.submit(state, poseStack, collector, camera);
    }
}
