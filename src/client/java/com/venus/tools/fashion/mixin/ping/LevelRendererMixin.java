package com.venus.tools.fashion.mixin.ping;

import com.venus.tools.fashion.ping.render.WorldHighlightRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 接入 MC 26.3 {@link LevelRenderer#submitFeatures} 管线，在方块轮廓提交后绘制：
 * <ul>
 *   <li>长按标点预览的精准方块/多方块 3D 高亮描边与柔和半透填充；</li>
 *   <li>存活方块标点的世界空间呼吸轮廓；</li>
 *   <li>可选的实体 3D 包围盒线框兜底。</li>
 * </ul>
 */
@Mixin(LevelRenderer.class)
public abstract class LevelRendererMixin {

    @Inject(
            method = "submitFeatures",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/LevelRenderer;submitBlockOutline(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/LevelRenderState;)V",
                    shift = At.Shift.AFTER
            )
    )
    private void vmfashion$submitPingHighlights(LevelRenderState levelRenderState,
                                                SubmitNodeCollector submitNodeCollector,
                                                boolean renderOutline,
                                                CallbackInfo ci) {
        WorldHighlightRenderer.submit(submitNodeCollector, levelRenderState);
        // 标记区（单机 + 当前合作房间）的 3D 线框 / 半径环 / 已完成点渲染
        com.venus.tools.markzone.MarkZoneRenderer.submit(submitNodeCollector, levelRenderState);
    }
}
