package com.venus.tools.mixin;

import com.venus.tools.technical.TechnicalAssistService;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * 生电辅助 Mixin：禁用本地玩家踩在灵魂沙（{@link Blocks#SOUL_SAND}）上的减速效果。
 *
 * <p>MC 26.3 中灵魂沙减速仅来自其方块属性 {@code speedFactor(0.4f)}，在
 * {@link Entity#getBlockSpeedFactor()} 内有两处 {@link Block#getSpeedFactor()} 调用
 * （分别检查脚部 {@code blockPosition()} 与下方影响移动的方块）。
 * 这里仅对本地玩家且目标方块为 {@link Blocks#SOUL_SAND} 时返回 {@code 1.0f}：
 * <ul>
 *   <li>保留灵魂疾行附魔（基于真实 {@code SOUL_SAND} 方块状态在服务端下发的
 *       {@code Attributes.MOVEMENT_SPEED} 加速与粒子/音效）；</li>
 *   <li>不修改方块碰撞箱高度（14/16），避免与服务端 Y 坐标失步或影响气泡柱；</li>
 *   <li>不影响蜂蜜块、蜘蛛网、甜浆果丛、水流与气泡柱，也不影响其他实体。</li>
 * </ul>
 */
@Mixin(Entity.class)
public abstract class EntitySoulSandMixin {

    @Redirect(
            method = "getBlockSpeedFactor",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/block/Block;getSpeedFactor()F"
            )
    )
    private float vmtools$disableSoulSandSlowdown(Block block) {
        if (block == Blocks.SOUL_SAND) {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && (Object) this == mc.player && TechnicalAssistService.shouldDisableSoulSandSlowdown()) {
                return 1.0f;
            }
        }
        return block.getSpeedFactor();
    }
}
