package com.venus.tools.warehouse;

import com.mojang.blaze3d.vertex.PoseStack;
import com.venus.tools.fashion.ping.render.WorldHighlightRenderer;
import com.venus.tools.technical.DroppedItemHighlightRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.world.phys.Vec3;

/**
 * 仓库搜索选定箱子的穿墙透视高亮渲染器。
 *
 * <p>使用呼吸脉冲透明度，让玩家进入大型仓库后能一眼锁定目标箱子所在位置。
 */
public final class WarehouseChestRenderer {

    private static final float BOX_PAD = 0.03f;
    private static final PoseStack POSE_STACK = new PoseStack();

    private WarehouseChestRenderer() {
    }

    public static void submit(SubmitNodeCollector collector, LevelRenderState levelRenderState, Minecraft mc) {
        WarehouseHighlightStore.HighlightedChest[] chests = WarehouseHighlightStore.getInstance().snapshot();
        if (chests == null || chests.length == 0) {
            return;
        }
        CameraRenderState cameraState = levelRenderState.cameraRenderState;
        if (cameraState == null || !cameraState.initialized || cameraState.pos == null || mc.level == null) {
            return;
        }

        Vec3 camPos = cameraState.pos;
        long wallNowMs = System.currentTimeMillis();
        float pulse = 0.65f + 0.35f * (0.5f + 0.5f * (float) Math.sin(wallNowMs * 0.007d));
        float fillAlpha = 0.28f * pulse;
        float lineAlpha = Math.min(1.0f, 0.78f + 0.22f * pulse);
        float lineWidth = Math.max(2.0f, WorldHighlightRenderer.resolveLineWidth(mc) * 1.15f);

        RenderType quadType = WorldHighlightRenderer.resolveSeeThroughQuads();
        RenderType lineType = WorldHighlightRenderer.resolveSeeThroughLines();

        POSE_STACK.pushPose();
        try {
            collector.submitCustomGeometry(POSE_STACK, quadType, (pose, consumer) -> {
                for (WarehouseHighlightStore.HighlightedChest c : chests) {
                    float minX = (float) (c.x() - camPos.x) - BOX_PAD;
                    float minY = (float) (c.y() - camPos.y) - BOX_PAD;
                    float minZ = (float) (c.z() - camPos.z) - BOX_PAD;
                    int fillArgb = DroppedItemHighlightRenderer.toArgb(c.rgb(), fillAlpha);
                    WorldHighlightRenderer.emitBoxQuads(pose, consumer,
                            minX, minY, minZ,
                            minX + 1.0f + BOX_PAD * 2f,
                            minY + 1.0f + BOX_PAD * 2f,
                            minZ + 1.0f + BOX_PAD * 2f,
                            fillArgb);
                }
            });
            collector.submitCustomGeometry(POSE_STACK, lineType, (pose, consumer) -> {
                for (WarehouseHighlightStore.HighlightedChest c : chests) {
                    float minX = (float) (c.x() - camPos.x) - BOX_PAD;
                    float minY = (float) (c.y() - camPos.y) - BOX_PAD;
                    float minZ = (float) (c.z() - camPos.z) - BOX_PAD;
                    int lineArgb = DroppedItemHighlightRenderer.toArgb(c.rgb(), lineAlpha);
                    WorldHighlightRenderer.emitBoxEdges(pose, consumer,
                            minX, minY, minZ,
                            minX + 1.0f + BOX_PAD * 2f,
                            minY + 1.0f + BOX_PAD * 2f,
                            minZ + 1.0f + BOX_PAD * 2f,
                            lineArgb, lineWidth);
                }
            });
        } finally {
            POSE_STACK.popPose();
        }
    }
}
