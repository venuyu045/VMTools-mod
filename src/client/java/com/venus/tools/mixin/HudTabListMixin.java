package com.venus.tools.mixin;

import com.venus.tools.tab.TabInteractionState;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.Hud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * 保持右键展开后的增强 Tab 列表开启，无需玩家继续长按 Tab 键。
 */
@Mixin(Hud.class)
public class HudTabListMixin {

    @Redirect(
            method = "extractTabList",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/KeyMapping;isDown()Z")
    )
    private boolean vmtools$keepTabListOpenWhenInteractive(KeyMapping keyMapping) {
        return keyMapping.isDown() || TabInteractionState.shouldKeepTabOpen();
    }
}
