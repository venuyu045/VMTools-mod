package com.venus.tools.fashion.mixin.ping;

import com.venus.tools.ToolsClient;
import com.venus.tools.common.config.ToolsConfig;
import com.venus.tools.common.keybind.ToolsKeyMappings;
import com.venus.tools.fashion.ping.core.PingPreviewState;
import com.venus.tools.tab.TabInteractionState;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 抑制"选取方块"与长按标点预览时的误交互（右键使用物品 / Esc 暂停）。
 *
 * <p>26.3 的 {@code Minecraft#tick()} 在 {@code gui.screen() == null} 时先调 {@code handleKeybinds()}，
 * 而标点状态机在 tick 末尾消费按键；因此：
 * <ul>
 *   <li>标点键按下期间取消原版 {@code pickBlockOrEntity}，避免复制准星方块/刷怪蛋；</li>
 *   <li>长按标点预览期间按右键或 {@code Esc} 时，取消本次标点并阻止触发右键使用物品或弹出暂停菜单。</li>
 * </ul>
 */
@Mixin(value = Minecraft.class, priority = 900)
public class MinecraftPickBlockMixin {

    @Inject(method = "pickBlockOrEntity", at = @At("HEAD"), cancellable = true)
    private void vmfashion$skipPickBlockWhilePinging(CallbackInfo ci) {
        ToolsClient tools = ToolsClient.getInstance();
        ToolsConfig config = tools == null ? null : tools.getConfig();
        if (config != null && !config.getPing().isEnabled()) {
            return;
        }
        if (ToolsKeyMappings.isPingDown()) {
            ci.cancel();
        }
    }

    @Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
    private void vmfashion$cancelPreviewOnRightClick(CallbackInfo ci) {
        Minecraft mc = (Minecraft) (Object) this;
        if (PingPreviewState.isPingBoundToUseKey(mc)) {
            return;
        }
        if (PingPreviewState.cancelFromInput()) {
            ci.cancel();
        }
    }

    @Inject(method = "pauseGame", at = @At("HEAD"), cancellable = true)
    private void vmfashion$cancelPreviewOnPause(boolean pauseOnly, CallbackInfo ci) {
        if (TabInteractionState.isInteractive()) {
            TabInteractionState.deactivate((Minecraft) (Object) this);
            ci.cancel();
            return;
        }
        if (PingPreviewState.isPendingOrPreviewing() && PingPreviewState.cancelFromInput()) {
            ci.cancel();
        }
    }
}
