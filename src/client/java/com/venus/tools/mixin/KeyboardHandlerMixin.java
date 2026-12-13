package com.venus.tools.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import com.venus.tools.common.keybind.KeyBindingNote;
import com.venus.tools.common.keybind.ToolsKeyMappings;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 模组内置键盘快捷键采集点：支持单键与多键组合（如 {@code V + M}），脱离 MC 原版控制设置管理。
 */
@Mixin(KeyboardHandler.class)
public class KeyboardHandlerMixin {

    @Shadow
    @Final
    private Minecraft minecraft;

    @Inject(method = "keyPress", at = @At("HEAD"))
    private void vmtools$onKeyPress(long window, int action, KeyEvent event, CallbackInfo ci) {
        if (event == null || this.minecraft == null || window != this.minecraft.getWindow().handle()) {
            return;
        }
        InputConstants.Key key = InputConstants.getKey(event);
        String keyId = KeyBindingNote.normalizeKeyId(key.getName());
        boolean screenOpen = this.minecraft.gui == null || this.minecraft.gui.screen() != null;
        ToolsKeyMappings.onKeyInput(keyId, action, screenOpen);
    }
}
