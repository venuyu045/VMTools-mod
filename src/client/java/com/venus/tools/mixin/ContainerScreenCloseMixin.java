package com.venus.tools.mixin;

import com.venus.tools.containerdebug.ContainerDebugService;
import com.venus.tools.warehouse.WarehouseContainerReporter;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 在容器界面关闭时上报单箱内容快照（供仓库动态增量同步使用）。 */
@Mixin(AbstractContainerScreen.class)
public abstract class ContainerScreenCloseMixin {

    @Inject(method = "removed", at = @At("HEAD"))
    private void vmtools$reportContainerOnClose(CallbackInfo ci) {
        AbstractContainerScreen<?> screen = (AbstractContainerScreen<?>) (Object) this;
        WarehouseContainerReporter.onContainerClosed(screen);
        ContainerDebugService.onContainerClosed(screen);
    }
}
