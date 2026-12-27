package com.venus.tools.blocksearch;

import com.mojang.blaze3d.vertex.PoseStack;
import com.venus.tools.common.config.TechnicalSettings;
import com.venus.tools.fashion.ping.render.WorldHighlightRenderer;
import com.venus.tools.technical.DroppedItemHighlightRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.world.phys.Vec3;

/**
 * 方块搜索结果批量可透视渲染器。
 *
 * <p>复用 {@link WorldHighlightRenderer} 已验证的 MC 26.3 无深度测试透视管线，
 * 合并提交半透明填充面与轮廓线框，支持「填充+线框」与「仅线框」模式切换。
 */
public final class BlockSearchRenderer {

    private static final float BOX_PAD = 0.008f;
    private static final PoseStack POSE_STACK = new PoseStack();

    private BlockSearchRenderer() {
    }

    public static void submit(SubmitNodeCollector collector, LevelRenderState levelRenderState, Minecraft mc) {
        BlockSearchService.HighlightedBlock[] snapshot = BlockSearchService.snapshot();
        if (snapshot == null || snapshot.length == 0) {
            return;
        }
        CameraRenderState cameraState = levelRenderState.cameraRenderState;
        if (cameraState == null || !cameraState.initialized || cameraState.pos == null || mc.level == null) {
            return;
        }

        TechnicalSettings cfg = BlockSearchService.settings();
        float fillAlpha = cfg.getBlockSearchFillAlpha();
        boolean renderFill = cfg.getBlockSearchRenderMode() != TechnicalSettings.HighlightRenderMode.OUTLINE_ONLY;
        float lineAlpha = renderFill
                ? Math.min(1.0f, fillAlpha + 0.60f)
                : Math.min(1.0f, Math.max(0.90f, fillAlpha + 0.60f));
        float lineWidth = Math.max(1.6f, WorldHighlightRenderer.resolveLineWidth(mc) * 0.90f);
        Vec3 camPos = cameraState.pos;

        RenderType quadType = WorldHighlightRenderer.resolveSeeThroughQuads();
        RenderType lineType = WorldHighlightRenderer.resolveSeeThroughLines();

        POSE_STACK.pushPose();
        try {
            if (renderFill && (int) (fillAlpha * 255f) > 0) {
                collector.submitCustomGeometry(POSE_STACK, quadType, (pose, consumer) -> {
                    for (BlockSearchService.HighlightedBlock b : snapshot) {
                        float minX = (float) (b.x() - camPos.x) - BOX_PAD;
                        float minY = (float) (b.y() - camPos.y) - BOX_PAD;
                        float minZ = (float) (b.z() - camPos.z) - BOX_PAD;
                        int fillArgb = DroppedItemHighlightRenderer.toArgb(b.rgb(), fillAlpha);
                        WorldHighlightRenderer.emitBoxQuads(pose, consumer,
                                minX, minY, minZ,
                                minX + 1.0f + BOX_PAD * 2f,
                                minY + 1.0f + BOX_PAD * 2f,
                                minZ + 1.0f + BOX_PAD * 2f,
                                fillArgb);
                    }
                });
            }
            if ((int) (lineAlpha * 255f) > 0) {
                collector.submitCustomGeometry(POSE_STACK, lineType, (pose, consumer) -> {
                    for (BlockSearchService.HighlightedBlock b : snapshot) {
                        float minX = (float) (b.x() - camPos.x) - BOX_PAD;
                        float minY = (float) (b.y() - camPos.y) - BOX_PAD;
                        float minZ = (float) (b.z() - camPos.z) - BOX_PAD;
                        int lineArgb = DroppedItemHighlightRenderer.toArgb(b.rgb(), lineAlpha);
                        WorldHighlightRenderer.emitBoxEdges(pose, consumer,
                                minX, minY, minZ,
                                minX + 1.0f + BOX_PAD * 2f,
                                minY + 1.0f + BOX_PAD * 2f,
                                minZ + 1.0f + BOX_PAD * 2f,
                                lineArgb, lineWidth);
                    }
                });
            }
        } finally {
            POSE_STACK.popPose();
        }
    }
}
