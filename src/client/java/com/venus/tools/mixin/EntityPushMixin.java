package com.venus.tools.mixin;

import com.venus.tools.technical.TechnicalAssistService;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * 生电辅助 Mixin：拦截 {@link Entity#push(Entity)} 中施加给本地玩家的实体挤压推力。
 *
 * <p>为什么不拦截 {@code push(double, double, double)}：
 * 那会把爆炸击退、受击击退、黏液块弹射等正常冲量一并屏蔽。
 * 在 {@code Entity.push(Entity)} 内部精确拦截两处 {@code push(DDD)} 调用，
 * 无论 {@code player.push(mob)} 还是 {@code mob.push(player)}，都能只跳过施加给本地玩家的分量，
 * 同时保留玩家主动推挤村民、动物与矿车的能力。
 */
@Mixin(Entity.class)
public abstract class EntityPushMixin {

    @Redirect(
            method = "push(Lnet/minecraft/world/entity/Entity;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/Entity;push(DDD)V"
            )
    )
    private void vmtools$skipEntityPushForLocalPlayer(Entity target, double x, double y, double z) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && target == mc.player && TechnicalAssistService.shouldBlockEntityPush()) {
            return;
        }
        target.push(x, y, z);
    }
}
