package com.venus.tools.fashion.mixin.ping;

import com.venus.tools.ToolsClient;
import com.venus.tools.common.config.ToolsConfig;
import com.venus.tools.common.keybind.ToolsKeyMappings;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 抑制"选取方块" —— 按下标点键时，鼠标中键不应该顺便触发原版的 {@code pickBlockOrEntity}。
 *
 * <p>26.3 的 {@code Minecraft#tick()} 在 {@code gui.screen() == null} 时先调 {@code handleKeybinds()}，
 * 而标点动作在 tick 末尾（Fabric {@code END_CLIENT_TICK}）消费按键；因此在标点键按下期间
 * （{@code pingKey.isDown()}）取消原版 {@code pickBlockOrEntity}，避免把准星指着的方块/刷怪蛋复制到手上。
 */
@Mixin(Minecraft.class)
public class MinecraftPickBlockMixin {

    @Inject(method = "pickBlockOrEntity", at = @At("HEAD"), cancellable = true)
    private void vmfashion$skipPickBlockWhilePinging(CallbackInfo ci) {
        ToolsClient tools = ToolsClient.getInstance();
        ToolsConfig config = tools == null ? null : tools.getConfig();
        if (config != null && !config.getPing().isEnabled()) {
            return;
        }
        KeyMapping ping = ToolsKeyMappings.pingKey();
        if (ping != null && ping.isDown()) {
            ci.cancel();
        }
    }
}
