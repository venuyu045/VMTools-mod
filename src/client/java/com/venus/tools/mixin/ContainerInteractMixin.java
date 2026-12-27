package com.venus.tools.mixin;

import com.venus.tools.containerdebug.ContainerDebugService;
import com.venus.tools.warehouse.WarehouseContainerReporter;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 记录玩家右键交互的容器方块坐标（供仓库动态增量同步使用）。 */
@Mixin(MultiPlayerGameMode.class)
public abstract class ContainerInteractMixin {

    @Inject(method = "useItemOn", at = @At("RETURN"))
    private void vmtools$recordContainerInteract(
            LocalPlayer player,
            InteractionHand hand,
            BlockHitResult hitResult,
            CallbackInfoReturnable<InteractionResult> cir
    ) {
        InteractionResult result = cir.getReturnValue();
        if (result == null || !result.consumesAction()) {
            return;
        }
        if (player != null && hitResult != null && player.level() != null) {
            WarehouseContainerReporter.recordInteract(player.level(), hitResult.getBlockPos());
            ContainerDebugService.recordInteract(player.level(), hitResult.getBlockPos());
        }
    }
}
