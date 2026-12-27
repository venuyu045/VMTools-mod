package com.venus.tools.containerdebug;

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
 * 容器调试标记 3D 可透视渲染器。
 *
 * <p>未完成目标使用醒目玫红色透视高亮，已完成目标使用柔和翠绿色透视细框；
 * 处于「选区」模式时额外绘制天青蓝立方体边界框（或单点角标），便于精准确认调试范围。
 */
public final class ContainerDebugRenderer {

    private static final float BOX_PAD = 0.010f;
    private static final int SELECTION_RGB = 0x38BDF8;
    private static final PoseStack POSE_STACK = new PoseStack();

    private ContainerDebugRenderer() {
    }

    public static void submit(SubmitNodeCollector collector, LevelRenderState levelRenderState, Minecraft mc) {
        if (!ContainerDebugService.isEnabled()) {
            return;
        }
        CameraRenderState cameraState = levelRenderState.cameraRenderState;
        if (cameraState == null || !cameraState.initialized || cameraState.pos == null || mc.level == null) {
            return;
        }

        TechnicalSettings cfg = ContainerDebugService.settings();
        Vec3 camPos = cameraState.pos;
        RenderType quadType = WorldHighlightRenderer.resolveSeeThroughQuads();
        RenderType lineType = WorldHighlightRenderer.resolveSeeThroughLines();
        float lineWidth = Math.max(1.8f, WorldHighlightRenderer.resolveLineWidth(mc) * 0.95f);

        POSE_STACK.pushPose();
        try {
            // 1. 选区模式边界框 / 单点角标
            if (ContainerDebugService.currentScopeMode() == ContainerDebugState.ScopeMode.BOX) {
                ContainerDebugState.SelectionBox sel = ContainerDebugService.currentSelectionBox();
                if (sel.isComplete()) {
                    float minX = (float) (sel.minX() - camPos.x) - 0.02f;
                    float minY = (float) (sel.minY() - camPos.y) - 0.02f;
                    float minZ = (float) (sel.minZ() - camPos.z) - 0.02f;
                    float maxX = (float) (sel.maxX() + 1 - camPos.x) + 0.02f;
                    float maxY = (float) (sel.maxY() + 1 - camPos.y) + 0.02f;
                    float maxZ = (float) (sel.maxZ() + 1 - camPos.z) + 0.02f;
                    int selArgb = DroppedItemHighlightRenderer.toArgb(SELECTION_RGB, 0.85f);
                    collector.submitCustomGeometry(POSE_STACK, lineType, (pose, consumer) ->
                            WorldHighlightRenderer.emitBoxEdges(pose, consumer,
                                    minX, minY, minZ, maxX, maxY, maxZ, selArgb, Math.max(1.5f, lineWidth * 0.85f)));
                } else {
                    renderCornerMarker(collector, lineType, camPos, sel.pos1(), lineWidth);
                    renderCornerMarker(collector, lineType, camPos, sel.pos2(), lineWidth);
                }
            }

            // 2. 已追踪容器高亮
            ContainerDebugService.TrackedBlock[] snapshot = ContainerDebugService.snapshot();
            if (snapshot == null || snapshot.length == 0) {
                return;
            }

            ContainerDebugState.DisplayFilter filter = cfg.getContainerDebugFilter();
            boolean renderFill = cfg.getContainerDebugRenderMode() != TechnicalSettings.HighlightRenderMode.OUTLINE_ONLY;
            float fillAlpha = cfg.getContainerDebugFillAlpha();
            int incompleteRgb = cfg.resolveContainerDebugIncompleteRgb();
            int completedRgb = cfg.resolveContainerDebugCompletedRgb();
            float incompleteLineAlpha = renderFill
                    ? Math.min(1.0f, fillAlpha + 0.68f)
                    : 0.96f;
            float completedFillAlpha = Math.max(0.05f, fillAlpha * 0.45f);
            float completedLineAlpha = renderFill ? 0.72f : 0.85f;
            float completedLineWidth = Math.max(1.3f, lineWidth * 0.75f);

            if (renderFill && (int) (fillAlpha * 255f) > 0) {
                collector.submitCustomGeometry(POSE_STACK, quadType, (pose, consumer) -> {
                    for (ContainerDebugService.TrackedBlock b : snapshot) {
                        if (!shouldShow(b, filter)) {
                            continue;
                        }
                        int rgb = b.completed() ? completedRgb : incompleteRgb;
                        float alpha = b.completed() ? completedFillAlpha : fillAlpha;
                        int fillArgb = DroppedItemHighlightRenderer.toArgb(rgb, alpha);
                        float minX = (float) (b.x() - camPos.x) - BOX_PAD;
                        float minY = (float) (b.y() - camPos.y) - BOX_PAD;
                        float minZ = (float) (b.z() - camPos.z) - BOX_PAD;
                        WorldHighlightRenderer.emitBoxQuads(pose, consumer,
                                minX, minY, minZ,
                                minX + 1.0f + BOX_PAD * 2f,
                                minY + 1.0f + BOX_PAD * 2f,
                                minZ + 1.0f + BOX_PAD * 2f,
                                fillArgb);
                    }
                });
            }

            collector.submitCustomGeometry(POSE_STACK, lineType, (pose, consumer) -> {
                for (ContainerDebugService.TrackedBlock b : snapshot) {
                    if (!shouldShow(b, filter)) {
                        continue;
                    }
                    int rgb = b.completed() ? completedRgb : incompleteRgb;
                    float alpha = b.completed() ? completedLineAlpha : incompleteLineAlpha;
                    float lw = b.completed() ? completedLineWidth : lineWidth;
                    int lineArgb = DroppedItemHighlightRenderer.toArgb(rgb, alpha);
                    float minX = (float) (b.x() - camPos.x) - BOX_PAD;
                    float minY = (float) (b.y() - camPos.y) - BOX_PAD;
                    float minZ = (float) (b.z() - camPos.z) - BOX_PAD;
                    WorldHighlightRenderer.emitBoxEdges(pose, consumer,
                            minX, minY, minZ,
                            minX + 1.0f + BOX_PAD * 2f,
                            minY + 1.0f + BOX_PAD * 2f,
                            minZ + 1.0f + BOX_PAD * 2f,
                            lineArgb, lw);
                }
            });
        } finally {
            POSE_STACK.popPose();
        }
    }

    private static void renderCornerMarker(SubmitNodeCollector collector, RenderType lineType,
                                           Vec3 camPos, ContainerDebugState.BlockCoord corner, float lineWidth) {
        if (corner == null) {
            return;
        }
        int argb = DroppedItemHighlightRenderer.toArgb(SELECTION_RGB, 0.92f);
        float minX = (float) (corner.x() - camPos.x) - 0.02f;
        float minY = (float) (corner.y() - camPos.y) - 0.02f;
        float minZ = (float) (corner.z() - camPos.z) - 0.02f;
        collector.submitCustomGeometry(POSE_STACK, lineType, (pose, consumer) ->
                WorldHighlightRenderer.emitBoxEdges(pose, consumer,
                        minX, minY, minZ,
                        minX + 1.04f, minY + 1.04f, minZ + 1.04f,
                        argb, lineWidth));
    }

    private static boolean shouldShow(ContainerDebugService.TrackedBlock b,
                                      ContainerDebugState.DisplayFilter filter) {
        return switch (filter) {
            case ALL -> true;
            case INCOMPLETE_ONLY -> !b.completed();
            case COMPLETED_ONLY -> b.completed();
        };
    }
}
