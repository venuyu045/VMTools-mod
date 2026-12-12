package com.venus.tools.mixin;

import com.venus.tools.tab.EnhancedTabOverlay;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.network.chat.Component;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.Scoreboard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 增强 Tab 列表注入点（#3）：启用时替换原版 Tab 渲染，关闭时零干扰回退原版。
 */
@Mixin(PlayerTabOverlay.class)
public class PlayerTabOverlayMixin {

    @Shadow
    private Component header;

    @Shadow
    private Component footer;

    @Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
    private void vmtools$renderEnhancedTab(GuiGraphicsExtractor graphics,
                                           int screenWidth,
                                           Scoreboard scoreboard,
                                           Objective objective,
                                           CallbackInfo ci) {
        if (EnhancedTabOverlay.render(
                (PlayerTabOverlay) (Object) this,
                graphics,
                screenWidth,
                scoreboard,
                objective,
                this.header,
                this.footer)) {
            ci.cancel();
        }
    }
}
