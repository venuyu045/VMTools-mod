package com.venus.tools.mixin;

import com.venus.tools.waypoint.freeze.FreezeManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 监听服务端传送完成 / 维度切换回包，第一时间解除 {@link FreezeManager} 移动冻结。
 *
 * <p>配合更宽裕的默认冻结安全时长（4000ms + confirmDelay），既杜绝在传送前一瞬间提前解冻，
 * 又能保证落地瞬间立刻恢复正常移动发包。
 */
@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerTeleportMixin {

    @Inject(method = "handleMovePlayer", at = @At("RETURN"))
    private void vmtools$onHandleMovePlayer(ClientboundPlayerPositionPacket packet, CallbackInfo ci) {
        if (!FreezeManager.isActive()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.player != null) {
            FreezeManager.onServerTeleport(mc.player.getX(), mc.player.getY(), mc.player.getZ());
        }
    }

    @Inject(method = "handleRespawn", at = @At("RETURN"))
    private void vmtools$onHandleRespawn(ClientboundRespawnPacket packet, CallbackInfo ci) {
        if (FreezeManager.isActive()) {
            FreezeManager.onServerRespawn();
        }
    }
}
