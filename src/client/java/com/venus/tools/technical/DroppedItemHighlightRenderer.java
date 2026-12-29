package com.venus.tools.technical;

import com.mojang.blaze3d.vertex.PoseStack;
import com.venus.tools.common.config.TechnicalSettings;
import com.venus.tools.fashion.ping.render.WorldHighlightRenderer;
import com.venus.tools.fashion.ping.render.WorldProjector;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 生电辅助：渲染距离内掉落物、船（含运输船 / 竹筏）与矿车（全类型）的可透视方块批量渲染器。
 *
 * <p>复用 {@link WorldHighlightRenderer} 已验证的 MC 26.3 无深度测试透视管线，
 * 并将全部半透明填充面与细轮廓线分别合并到单次 {@code submitCustomGeometry} 批次中提交：
 * <ul>
 *   <li>掉落物使用配置边长的居中立方体（默认 0.38 格），便于远距离观察；</li>
 *   <li>船与矿车使用实体自身实时包围盒并外扩 0.02 格，贴合模型且避免闪烁；</li>
 *   <li>载具候选与掉落物候选分开限流，防止高密度农场掉落物把船/矿车挤出渲染上限。</li>
 * </ul>
 *
 * <p><b>R11 颜色自定义</b>：掉落物 / 船 / 矿车透视色来自 {@link TechnicalSettings} 的
 * {@code droppedItemColorHex / boatColorHex / minecartColorHex}（三个键也已列入
 * {@code ColorSettings.SYNC_KEYS}，可随设置同步跨设备）；{@link #toArgb(int, float)}
 * 必须保留 {@code 0xFF000000} 补全 Alpha，防止透明回归（v5.12.2 已修过一次的 Bug）。
 */
public final class DroppedItemHighlightRenderer {

    private static final int MAX_VEHICLES = 256;
    private static final double VEHICLE_BOX_PAD = 0.02d;

    private static final PoseStack POSE_STACK = new PoseStack();
    private static final List<BoxCandidate> ITEM_CANDIDATES = new ArrayList<>(128);
    private static final List<BoxCandidate> VEHICLE_CANDIDATES = new ArrayList<>(32);

    private record BoxCandidate(
            double distSq,
            float minX, float minY, float minZ,
            float maxX, float maxY, float maxZ,
            int fillArgb,
            int lineArgb
    ) {
    }

    private DroppedItemHighlightRenderer() {
    }

    /** 由 {@link WorldHighlightRenderer#submit} 每帧调用（独立于标点系统总开关）。 */
    public static void submit(SubmitNodeCollector collector, LevelRenderState levelRenderState, Minecraft mc) {
        TechnicalSettings settings = TechnicalAssistService.settings();
        if (settings == null || !settings.isDroppedItemHighlightEnabled()) {
            return;
        }
        boolean showItems = settings.isHighlightDroppedItems();
        boolean showBoats = settings.isHighlightBoats();
        boolean showMinecarts = settings.isHighlightMinecarts();
        if (!showItems && !showBoats && !showMinecarts) {
            return;
        }

        CameraRenderState cameraState = levelRenderState.cameraRenderState;
        if (cameraState == null || !cameraState.initialized || cameraState.pos == null || mc.level == null) {
            return;
        }

        Vec3 camPos = cameraState.pos;
        float partialTick = levelRenderState.worldPartialTicks;
        double renderDistBlocks = Math.max(16.0d, mc.options.getEffectiveRenderDistance() * 16.0d);
        double maxDist = Math.min(renderDistBlocks, settings.getDroppedItemMaxDistance());
        double maxDistSq = maxDist * maxDist;
        int maxItemCount = settings.getDroppedItemMaxCount();

        float fillAlpha = settings.getDroppedItemFillAlpha();
        boolean renderFill = settings.getHighlightRenderMode() != TechnicalSettings.HighlightRenderMode.OUTLINE_ONLY;
        float lineAlpha = renderFill
                ? Math.min(1.0f, fillAlpha + 0.58f)
                : Math.min(1.0f, Math.max(0.88f, fillAlpha + 0.58f));
        float halfItemSize = settings.getDroppedItemBoxSize() * 0.5f;

        int itemFillArgb = toArgb(settings.resolveDroppedItemRgb(), fillAlpha);
        int itemLineArgb = toArgb(settings.resolveDroppedItemRgb(), lineAlpha);

        int boatFillArgb = toArgb(settings.resolveBoatRgb(), fillAlpha);
        int boatLineArgb = toArgb(settings.resolveBoatRgb(), lineAlpha);

        int minecartFillArgb = toArgb(settings.resolveMinecartRgb(), fillAlpha);
        int minecartLineArgb = toArgb(settings.resolveMinecartRgb(), lineAlpha);

        ITEM_CANDIDATES.clear();
        VEHICLE_CANDIDATES.clear();

        for (Entity entity : mc.level.entitiesForRendering()) {
            if (!entity.isAlive() || entity.isRemoved()) {
                continue;
            }
            if (showItems && entity instanceof ItemEntity item) {
                Vec3 interp = item.getPosition(partialTick);
                AABB box = item.getBoundingBox();
                double offX = interp.x - item.getX();
                double offY = interp.y - item.getY();
                double offZ = interp.z - item.getZ();
                double cx = (box.minX + box.maxX) * 0.5d + offX - camPos.x;
                double cy = (box.minY + box.maxY) * 0.5d + offY - camPos.y;
                double cz = (box.minZ + box.maxZ) * 0.5d + offZ - camPos.z;
                double distSq = cx * cx + cy * cy + cz * cz;
                if (distSq <= maxDistSq) {
                    float fcx = (float) cx;
                    float fcy = (float) cy;
                    float fcz = (float) cz;
                    ITEM_CANDIDATES.add(new BoxCandidate(
                            distSq,
                            fcx - halfItemSize, fcy - halfItemSize, fcz - halfItemSize,
                            fcx + halfItemSize, fcy + halfItemSize, fcz + halfItemSize,
                            itemFillArgb, itemLineArgb));
                }
            } else if (showBoats && entity instanceof AbstractBoat boat) {
                addVehicleCandidate(boat, partialTick, camPos, maxDistSq, boatFillArgb, boatLineArgb);
            } else if (showMinecarts && entity instanceof AbstractMinecart minecart) {
                addVehicleCandidate(minecart, partialTick, camPos, maxDistSq, minecartFillArgb, minecartLineArgb);
            }
        }

        if (ITEM_CANDIDATES.isEmpty() && VEHICLE_CANDIDATES.isEmpty()) {
            return;
        }

        int vehicleCount = VEHICLE_CANDIDATES.size();
        if (vehicleCount > MAX_VEHICLES) {
            VEHICLE_CANDIDATES.sort(Comparator.comparingDouble(BoxCandidate::distSq));
            vehicleCount = MAX_VEHICLES;
        }
        int itemCount = ITEM_CANDIDATES.size();
        if (itemCount > maxItemCount) {
            ITEM_CANDIDATES.sort(Comparator.comparingDouble(BoxCandidate::distSq));
            itemCount = maxItemCount;
        }

        // 复制本帧紧凑快照，避免提交回调延后执行时静态列表被复用覆盖
        final BoxCandidate[] batch = new BoxCandidate[vehicleCount + itemCount];
        int cursor = 0;
        for (int i = 0; i < vehicleCount; i++) {
            batch[cursor++] = VEHICLE_CANDIDATES.get(i);
        }
        for (int i = 0; i < itemCount; i++) {
            batch[cursor++] = ITEM_CANDIDATES.get(i);
        }
        VEHICLE_CANDIDATES.clear();
        ITEM_CANDIDATES.clear();

        final float lineWidth = Math.max(1.5f, WorldHighlightRenderer.resolveLineWidth(mc) * 0.85f);
        RenderType quadType = WorldHighlightRenderer.resolveSeeThroughQuads();
        RenderType lineType = WorldHighlightRenderer.resolveSeeThroughLines();

        POSE_STACK.pushPose();
        try {
            if (renderFill && (int) (fillAlpha * 255f) > 0) {
                collector.submitCustomGeometry(POSE_STACK, quadType, (pose, consumer) -> {
                    for (BoxCandidate c : batch) {
                        WorldHighlightRenderer.emitBoxQuads(pose, consumer,
                                c.minX(), c.minY(), c.minZ(),
                                c.maxX(), c.maxY(), c.maxZ(),
                                c.fillArgb());
                    }
                });
            }
            if ((int) (lineAlpha * 255f) > 0) {
                collector.submitCustomGeometry(POSE_STACK, lineType, (pose, consumer) -> {
                    for (BoxCandidate c : batch) {
                        WorldHighlightRenderer.emitBoxEdges(pose, consumer,
                                c.minX(), c.minY(), c.minZ(),
                                c.maxX(), c.maxY(), c.maxZ(),
                                c.lineArgb(), lineWidth);
                    }
                });
            }
        } finally {
            POSE_STACK.popPose();
        }
    }

    /**
     * 将不透明 {@code 0x00RRGGBB}（或任意带 Alpha 的颜色）合成指定透明度的 {@code 0xAARRGGBB}。
     *
     * <p>不可直接把 {@code 0x00RRGGBB} 传给 {@link WorldProjector#withAlpha(int, float)}，
     * 否则原高 8 位 Alpha 为 0，相乘后结果仍为完全透明（{@code 0x00RRGGBB}）。
     *
     * <p><b>R11 回归红线</b>：{@code 0xFF000000 | (rgb & 0x00FFFFFF)} 的补 Alpha 不能省，
     * 否则所有透视色会变全透明不可见。
     */
    public static int toArgb(int rgb, float alpha) {
        return WorldProjector.withAlpha(0xFF000000 | (rgb & 0x00FFFFFF), alpha);
    }

    private static void addVehicleCandidate(Entity entity, float partialTick, Vec3 camPos,
                                            double maxDistSq, int fillArgb, int lineArgb) {
        Vec3 interp = entity.getPosition(partialTick);
        AABB box = entity.getBoundingBox();
        double offX = interp.x - entity.getX();
        double offY = interp.y - entity.getY();
        double offZ = interp.z - entity.getZ();
        double cx = (box.minX + box.maxX) * 0.5d + offX - camPos.x;
        double cy = (box.minY + box.maxY) * 0.5d + offY - camPos.y;
        double cz = (box.minZ + box.maxZ) * 0.5d + offZ - camPos.z;
        double distSq = cx * cx + cy * cy + cz * cz;
        if (distSq > maxDistSq) {
            return;
        }
        VEHICLE_CANDIDATES.add(new BoxCandidate(
                distSq,
                (float) (box.minX + offX - VEHICLE_BOX_PAD - camPos.x),
                (float) (box.minY + offY - VEHICLE_BOX_PAD - camPos.y),
                (float) (box.minZ + offZ - VEHICLE_BOX_PAD - camPos.z),
                (float) (box.maxX + offX + VEHICLE_BOX_PAD - camPos.x),
                (float) (box.maxY + offY + VEHICLE_BOX_PAD - camPos.y),
                (float) (box.maxZ + offZ + VEHICLE_BOX_PAD - camPos.z),
                fillArgb, lineArgb));
    }
}
