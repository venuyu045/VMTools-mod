package com.venus.tools.mixin;

import com.venus.tools.common.keybind.ToolsKeyMappings;
import com.venus.tools.tab.TabInteractionState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Tab 交互模式鼠标拦截（#3）：
 * 按住 Tab 时右键解锁光标并拦截游戏内点击/滚轮，交由 {@link TabInteractionState} 分发。
 */
@Mixin(MouseHandler.class)
public class MouseHandlerMixin {

    @Shadow
    @Final
    private Minecraft minecraft;

    @Inject(method = "onButton", at = @At("HEAD"), cancellable = true)
    private void vmtools$onTabMouseButton(long window, MouseButtonInfo buttonInfo, int action, CallbackInfo ci) {
        if (buttonInfo == null || this.minecraft == null || window != this.minecraft.getWindow().handle()) {
            return;
        }
        boolean screenOpen = this.minecraft.gui == null || this.minecraft.gui.screen() != null;
        if (TabInteractionState.onMouseButton(this.minecraft, buttonInfo.button(), action)) {
            ToolsKeyMappings.onMouseButtonReleaseOnly(buttonInfo.button(), action);
            ci.cancel();
            return;
        }
        ToolsKeyMappings.onMouseInput(buttonInfo.button(), action, screenOpen);
    }

    @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
    private void vmtools$onTabMouseScroll(long window, double horizontal, double vertical, CallbackInfo ci) {
        if (this.minecraft == null || window != this.minecraft.getWindow().handle()) {
            return;
        }
        if (TabInteractionState.onMouseScroll(this.minecraft, vertical)) {
            ci.cancel();
        }
    }
}
