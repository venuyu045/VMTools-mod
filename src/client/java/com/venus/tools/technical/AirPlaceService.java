package com.venus.tools.technical;

import com.mojang.blaze3d.vertex.PoseStack;
import com.venus.tools.common.config.TechnicalSettings;
import com.venus.tools.fashion.ping.render.WorldHighlightRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * 生电辅助：浮空放置（Air Place）。
 *
 * <p>开启后，当准星指向空气且距离内无实体/方块命中时：
 * <ul>
 *   <li>在视线前方配置距离（默认 3.0 格）处渲染 1×1×1 候选方框；</li>
 *   <li>右键且手持方块时，构造合成的 {@link BlockHitResult} 调用 {@code gameMode.useItemOn} 实现凭空放置。</li>
 * </ul>
 */
public final class AirPlaceService {

    private static final float BOX_PAD = 0.002f;
    private static final int BLOCKED_COLOR_RGB = 0x00EF4444;
    private static final PoseStack POSE_STACK = new PoseStack();

    private AirPlaceService() {
    }

    /** 将距离钳制到安全范围 [1.0, 6.0]。 */
    public static double clampDistance(double distance) {
        if (!Double.isFinite(distance)) {
            return TechnicalSettings.DEFAULT_AIR_PLACE_DISTANCE;
        }
        return Math.max(TechnicalSettings.MIN_AIR_PLACE_DISTANCE,
                Math.min(TechnicalSettings.MAX_AIR_PLACE_DISTANCE, distance));
    }

    /** 根据视线起点、方向向量和距离计算候选目标方块坐标。 */
    public static BlockPos computeTargetPos(double eyeX, double eyeY, double eyeZ,
                                            double dirX, double dirY, double dirZ,
                                            double distance) {
        double d = clampDistance(distance);
        return BlockPos.containing(
                eyeX + dirX * d,
                eyeY + dirY * d,
                eyeZ + dirZ * d);
    }

    /** 根据视线方向选取朝向玩家的主轴面（用于构造合成 {@link BlockHitResult}）。 */
    public static Direction pickHitFace(double dirX, double dirY, double dirZ) {
        double ax = Math.abs(dirX);
        double ay = Math.abs(dirY);
        double az = Math.abs(dirZ);
        if (ay >= ax && ay >= az) {
            return dirY > 0 ? Direction.DOWN : Direction.UP;
        }
        if (ax >= az) {
            return dirX > 0 ? Direction.WEST : Direction.EAST;
        }
        return dirZ > 0 ? Direction.NORTH : Direction.SOUTH;
    }

    /** 计算候选方块指定面的中心世界坐标。 */
    public static Vec3 computeFaceHitPoint(BlockPos pos, Direction face) {
        return new Vec3(
                pos.getX() + 0.5d + face.getStepX() * 0.5d,
                pos.getY() + 0.5d + face.getStepY() * 0.5d,
                pos.getZ() + 0.5d + face.getStepZ() * 0.5d);
    }

    /** 返回可用于浮空放置的 {@link InteractionHand}；主手手持可用非方块物品（食物/弓/药水/烟花/盾牌等）时不劫持副手。 */
    public static InteractionHand findBlockHand(LocalPlayer player) {
        if (player == null) {
            return null;
        }
        ItemStack main = player.getMainHandItem();
        if (!main.isEmpty() && main.getItem() instanceof BlockItem) {
            return InteractionHand.MAIN_HAND;
        }
        // 主手若手持非方块且具有交互/使用动画的物品，保留原版右键行为，避免误放副手方块
        if (!main.isEmpty() && (main.getUseAnimation() != net.minecraft.world.item.ItemUseAnimation.NONE
                || main.getItem() instanceof net.minecraft.world.item.FireworkRocketItem
                || main.getItem() instanceof net.minecraft.world.item.EnderpearlItem
                || main.getItem() instanceof net.minecraft.world.item.SnowballItem
                || main.getItem() instanceof net.minecraft.world.item.EggItem
                || main.getItem() instanceof net.minecraft.world.item.FishingRodItem
                || main.getItem() instanceof net.minecraft.world.item.BucketItem)) {
            return null;
        }
        ItemStack off = player.getOffhandItem();
        if (!off.isEmpty() && off.getItem() instanceof BlockItem) {
            return InteractionHand.OFF_HAND;
        }
        return null;
    }

    private static double effectiveDistance(LocalPlayer player, double configured) {
        double d = clampDistance(configured);
        if (player != null && !player.isCreative()) {
            double reach = player.blockInteractionRange();
            if (Double.isFinite(reach) && reach > 0.0) {
                d = Math.min(d, reach);
            }
        }
        return d;
    }

    private static boolean isChunkLoaded(Minecraft mc, BlockPos pos) {
        return mc.level.getChunkSource().hasChunk(pos.getX() >> 4, pos.getZ() >> 4);
    }

    private static boolean isBlockedByPlayer(LocalPlayer player, BlockPos pos) {
        net.minecraft.world.phys.AABB blockBox = new net.minecraft.world.phys.AABB(pos);
        return player.getBoundingBox().intersects(blockBox);
    }

    /**
     * 在 {@code Minecraft#startUseItem} 头部尝试执行浮空放置。
     *
     * @return 若已接管本次右键交互则返回 {@code true}（调用方应取消原版逻辑并设置 {@code rightClickDelay = 4}）
     */
    public static boolean tryAirPlace(Minecraft mc) {
        TechnicalSettings settings = TechnicalAssistService.settings();
        if (settings == null || !settings.isAirPlaceEnabled()) {
            return false;
        }
        if (mc == null || mc.player == null || mc.level == null || mc.gameMode == null) {
            return false;
        }
        if (mc.gui.screen() != null || mc.player.isSpectator() || !mc.player.getAbilities().mayBuild) {
            return false;
        }
        if (mc.gameMode.isDestroying() || mc.player.isHandsBusy()) {
            return false;
        }
        // 仅当准星指向空气时接管，避免影响正常对实体/方块右键交互
        if (mc.hitResult == null || mc.hitResult.getType() != HitResult.Type.MISS) {
            return false;
        }
        InteractionHand hand = findBlockHand(mc.player);
        if (hand == null) {
            return false;
        }

        Vec3 eye = mc.player.getEyePosition();
        Vec3 look = mc.player.getLookAngle();
        BlockPos targetPos = computeTargetPos(eye.x, eye.y, eye.z,
                look.x, look.y, look.z, effectiveDistance(mc.player, settings.getAirPlaceDistance()));

        if (!mc.level.isInsideBuildHeight(targetPos) || !isChunkLoaded(mc, targetPos)) {
            return false;
        }
        if (!mc.level.getBlockState(targetPos).canBeReplaced()) {
            return false;
        }
        if (isBlockedByPlayer(mc.player, targetPos)) {
            return false;
        }

        Direction face = pickHitFace(look.x, look.y, look.z);
        Vec3 hitPoint = computeFaceHitPoint(targetPos, face);
        BlockHitResult fakeHit = new BlockHitResult(hitPoint, face, targetPos, false);

        SwingAnimation interactAnim = mc.player.getItemInHand(hand).getInteractAnimation();
        InteractionResult result = mc.gameMode.useItemOn(mc.player, hand, fakeHit);
        if (result.consumesAction()) {
            if (result instanceof InteractionResult.Success success
                    && success.swingSource() == InteractionResult.SwingSource.PREDICTED) {
                mc.player.swing(hand, interactAnim, false);
            }
            return true;
        }
        return false;
    }

    /**
     * 每帧由 {@link WorldHighlightRenderer#submit} 调用，渲染浮空放置候选框预览。
     */
    public static void submitPreview(SubmitNodeCollector collector, LevelRenderState levelRenderState, Minecraft mc) {
        TechnicalSettings settings = TechnicalAssistService.settings();
        if (settings == null || !settings.isAirPlaceEnabled()) {
            return;
        }
        if (mc == null || mc.player == null || mc.level == null || mc.gui.screen() != null
                || mc.player.isSpectator() || !mc.player.getAbilities().mayBuild
                || (mc.gameMode != null && mc.gameMode.isDestroying())
                || mc.player.isHandsBusy()) {
            return;
        }
        if (mc.hitResult == null || mc.hitResult.getType() != HitResult.Type.MISS) {
            return;
        }
        CameraRenderState cameraState = levelRenderState.cameraRenderState;
        if (cameraState == null || !cameraState.initialized || cameraState.pos == null) {
            return;
        }

        float partialTick = levelRenderState.worldPartialTicks;
        Vec3 eye = mc.player.getEyePosition(partialTick);
        Vec3 look = mc.player.getViewVector(partialTick);
        BlockPos targetPos = computeTargetPos(eye.x, eye.y, eye.z,
                look.x, look.y, look.z, effectiveDistance(mc.player, settings.getAirPlaceDistance()));

        if (!mc.level.isInsideBuildHeight(targetPos) || !isChunkLoaded(mc, targetPos)) {
            return;
        }

        boolean replaceable = mc.level.getBlockState(targetPos).canBeReplaced()
                && !isBlockedByPlayer(mc.player, targetPos);
        boolean holdingBlock = findBlockHand(mc.player) != null;

        int baseRgb = replaceable ? settings.resolveAirPlaceRgb() : BLOCKED_COLOR_RGB;
        float fillAlpha = holdingBlock ? 0.18f : 0.06f;
        float lineAlpha = holdingBlock ? 0.92f : 0.50f;
        int fillArgb = DroppedItemHighlightRenderer.toArgb(baseRgb, fillAlpha);
        int lineArgb = DroppedItemHighlightRenderer.toArgb(baseRgb, lineAlpha);

        Vec3 camPos = cameraState.pos;
        float minX = (float) (targetPos.getX() - BOX_PAD - camPos.x);
        float minY = (float) (targetPos.getY() - BOX_PAD - camPos.y);
        float minZ = (float) (targetPos.getZ() - BOX_PAD - camPos.z);
        float maxX = (float) (targetPos.getX() + 1.0d + BOX_PAD - camPos.x);
        float maxY = (float) (targetPos.getY() + 1.0d + BOX_PAD - camPos.y);
        float maxZ = (float) (targetPos.getZ() + 1.0d + BOX_PAD - camPos.z);

        float lineWidth = Math.max(2.0f, WorldHighlightRenderer.resolveLineWidth(mc));
        RenderType quadType = WorldHighlightRenderer.resolveSeeThroughQuads();
        RenderType lineType = WorldHighlightRenderer.resolveSeeThroughLines();

        POSE_STACK.pushPose();
        try {
            collector.submitCustomGeometry(POSE_STACK, quadType, (pose, consumer) ->
                    WorldHighlightRenderer.emitBoxQuads(pose, consumer,
                            minX, minY, minZ, maxX, maxY, maxZ, fillArgb));
            collector.submitCustomGeometry(POSE_STACK, lineType, (pose, consumer) ->
                    WorldHighlightRenderer.emitBoxEdges(pose, consumer,
                            minX, minY, minZ, maxX, maxY, maxZ, lineArgb, lineWidth));
        } finally {
            POSE_STACK.popPose();
        }
    }
}
