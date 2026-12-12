package com.venus.tools.emote;

import com.mojang.blaze3d.vertex.PoseStack;
import com.venus.tools.ToolsClient;
import com.venus.tools.common.config.ToolsConfig;
import com.venus.tools.fashion.render.FashionRenderState;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.ARGB;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.UUID;

/**
 * 玩家头顶 3D 朝向摄像机的表情气泡渲染器（#7）。
 *
 * <p>接入 {@code AvatarRenderer#submitNameDisplay} 尾部：
 * <ul>
 *   <li>正常参与世界深度测试（隔墙不乱透视）；</li>
 *   <li>位于玩家名牌上方并带有弹出弹性缩放、轻柔上下浮动与末尾淡出动画；</li>
 *   <li>支持精灵图序列帧自动播放。</li>
 * </ul>
 */
public final class EmoteBillboardRenderer {

    private static final float BASE_WORLD_SIZE = 0.62f;
    private static final ThreadLocal<Vector3f> SCRATCH_NORMAL = ThreadLocal.withInitial(Vector3f::new);
    private static final ThreadLocal<Vector4f> SCRATCH_VEC4 = ThreadLocal.withInitial(Vector4f::new);

    private EmoteBillboardRenderer() {
    }

    public static void submit(AvatarRenderState state,
                              PoseStack poseStack,
                              SubmitNodeCollector collector,
                              CameraRenderState camera) {
        if (state == null || poseStack == null || collector == null || camera == null || state.isInvisible) {
            return;
        }
        ToolsClient client = ToolsClient.getInstance();
        ToolsConfig cfg = client == null ? null : client.getConfig();
        if (cfg != null && !cfg.getCommon().isEmotesEnabled()) {
            return;
        }
        if (!(state instanceof FashionRenderState fashion)) {
            return;
        }
        UUID uuid = fashion.vmfashion$getUuid();
        if (uuid == null) {
            return;
        }

        long nowMs = System.currentTimeMillis();
        EmoteData.ActiveEmote active = EmoteStore.getInstance().getActive(uuid, nowMs);
        if (active == null) {
            return;
        }

        double maxDist = cfg == null ? 48.0 : cfg.getCommon().getEmoteMaxDistance();
        if (state.distanceToCameraSq > maxDist * maxDist) {
            return;
        }

        EmoteRegistry.ResolvedTexture tex = EmoteRegistry.getInstance().ensureTexture(active.emoteId());
        if (tex == null) {
            return;
        }

        float alpha = active.fadeAlpha(nowMs);
        if (alpha <= 0.02f) {
            return;
        }
        float pop = active.popScale(nowMs);
        float dist = (float) Math.sqrt(Math.max(0.0, state.distanceToCameraSq));
        // 远距离适度放大以保持可读性（最多 1.55 倍）
        float distBoost = 1.0f + Math.min(0.55f, Math.max(0f, dist - 8f) * 0.018f);
        float size = BASE_WORLD_SIZE * pop * distBoost;

        double attachX = 0.0;
        double attachY = state.boundingBoxHeight + 0.5;
        double attachZ = 0.0;
        if (state.nameTagAttachment != null) {
            attachX = state.nameTagAttachment.x;
            attachY = state.nameTagAttachment.y;
            attachZ = state.nameTagAttachment.z;
        }

        float stackOffset = 0.55f;
        if (state.nameTag != null) {
            stackOffset += 0.34f;
        }
        if (state.scoreText != null) {
            stackOffset += 0.28f;
        }
        if (state.showExtraEars) {
            stackOffset += 0.20f;
        }
        float bob = active.bobOffsetY(nowMs);

        long ageMs = active.ageMs(nowMs);
        int frameIdx = tex.frameIndex(ageMs);
        float u0 = tex.uMin(frameIdx);
        float u1 = tex.uMax(frameIdx);
        float v0 = tex.vMin(frameIdx);
        float v1 = tex.vMax(frameIdx);
        int argb = ARGB.color(Math.round(alpha * 255f), 255, 255, 255);

        poseStack.pushPose();
        try {
            poseStack.translate(attachX, attachY + stackOffset + bob, attachZ);
            poseStack.rotate(camera.orientation);
            poseStack.scale(size, size, size);

            collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(tex.textureId()),
                    (pose, consumer) -> {
                        Matrix4f mat = pose.pose();
                        Vector3f n = pose.normal().transform(SCRATCH_NORMAL.get().set(0f, 0f, 1f));
                        Vector4f v = SCRATCH_VEC4.get();

                        emitVertex(mat, v, consumer, -0.5f, 0.5f, 0f, argb, u0, v0, n);
                        emitVertex(mat, v, consumer, -0.5f, -0.5f, 0f, argb, u0, v1, n);
                        emitVertex(mat, v, consumer, 0.5f, -0.5f, 0f, argb, u1, v1, n);
                        emitVertex(mat, v, consumer, 0.5f, 0.5f, 0f, argb, u1, v0, n);
                    });
        } finally {
            poseStack.popPose();
        }
    }

    private static void emitVertex(Matrix4f mat,
                                   Vector4f scratch,
                                   com.mojang.blaze3d.vertex.VertexConsumer consumer,
                                   float x, float y, float z,
                                   int argb,
                                   float u, float v,
                                   Vector3f n) {
        scratch.set(x, y, z, 1.0f);
        mat.transform(scratch);
        consumer.addVertex(scratch.x, scratch.y, scratch.z, argb, u, v,
                OverlayTexture.NO_OVERLAY, LightCoordsUtil.FULL_BRIGHT, n.x, n.y, n.z);
    }
}
