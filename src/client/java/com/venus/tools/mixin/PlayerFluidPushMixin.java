package com.venus.tools.mixin;

import com.venus.tools.technical.TechnicalAssistService;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 生电辅助 Mixin：禁止本地玩家被水流与岩浆流推动。
 *
 * <p>MC 26.3 中 {@link Player} 覆盖了 {@code Entity#isPushedByFluid()} 且未调用父类方法，
 * 因此必须直接注入 {@link Player} 类。只修改 {@code isPushedByFluid()} 而不改动 {@code isInWater()}，
 * 保留正常的游泳、浮力、氧气消耗、摔落免伤及气泡柱水电梯功能。
 */
@Mixin(Player.class)
public abstract class PlayerFluidPushMixin {

    @Inject(method = "isPushedByFluid", at = @At("HEAD"), cancellable = true)
    private void vmtools$disableFluidPushForLocalPlayer(CallbackInfoReturnable<Boolean> cir) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && (Object) this == mc.player && TechnicalAssistService.shouldBlockFluidPush()) {
            cir.setReturnValue(false);
        }
    }
}
