package com.venus.tools.markzone;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.venus.tools.fashion.ping.render.WorldHighlightRenderer;
import com.venus.tools.fashion.ping.render.WorldProjector;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 「标记区」3D 渲染器。
 *
 * <p>照 {@code technical/DroppedItemHighlightRenderer.java}（v5.13.1）的写法：复用
 * {@link WorldHighlightRenderer} 已验证的 MC 26.3 无深度测试透视管线
 * （{@link WorldHighlightRenderer#resolveSeeThroughQuads()} /
 * {@link WorldHighlightRenderer#resolveSeeThroughLines()}），所有几何合并到
 * {@code submitCustomGeometry} 的少数几个批次里提交。
 *
 * <p>画什么：
 * <ul>
 *   <li>当前维度、已启用的标记区（单机 + 当前合作房间）的 BOX 线框 + 淡填充；</li>
 *   <li>RADIUS 模式的三向圆环（水平 + 两个垂直）+ 淡填充（范围指示）；</li>
 *   <li>已完成坐标：亮绿色小方块（可用 {@link #setShowCompletedMarkers(boolean)} 隐藏）。</li>
 * </ul>
 *
 * <p>保护：视距裁剪（水平取 min(实际渲染距离, {@link #getMaxDistance()})）、
 * 每帧最多 {@link #MAX_ZONES} 个区域（按距离排序取最近的）、最多
 * {@link #MAX_COMPLETED_MARKERS} 个已完成点。颜色一律经 {@link #toArgb} 显式补
 * {@code 0xFF000000}，避免把 0x00RRGGBB 直接交给 withAlpha 变成全透明。
 *
 * <p>仅渲染 {@code level.dimension().identifier().toString()} 与 zone.dimension 完全相等的区域。
 */
public final class MarkZoneRenderer {

    /** 每帧最多绘制的标记区数量（按距离排序后取最近的）。 */
    private static final int MAX_ZONES = 64;
    /** 每帧最多绘制的已完成坐标小方块数量。 */
    private static final int MAX_COMPLETED_MARKERS = 256;
    /** 默认视距上限（格）。 */
    private static final double DEFAULT_MAX_DISTANCE = 256.0d;
    /** 圆环分割段数。 */
    private static final int CIRCLE_SEGMENTS = 48;
    /** 已完成坐标小方块半边长（格）。 */
    private static final float COMPLETED_HALF = 0.12f;
    /** 已完成坐标颜色（绿）。 */
    private static final int COMPLETED_RGB = 0x34D399;

    private static final PoseStack POSE_STACK = new PoseStack();

    private static volatile boolean showCompletedMarkers = true;
    private static volatile double maxDistance = DEFAULT_MAX_DISTANCE;

    private MarkZoneRenderer() {
    }

    /** 是否绘制已完成坐标（默认 true）。 */
    public static void setShowCompletedMarkers(boolean show) {
        showCompletedMarkers = show;
    }

    public static boolean isShowCompletedMarkers() {
        return showCompletedMarkers;
    }

    /** 视距上限（格），会被实际游戏渲染距离再夹一次。 */
    public static void setMaxDistance(double distance) {
        if (Double.isFinite(distance) && distance > 0) {
            maxDistance = Math.max(32.0d, Math.min(1024.0d, distance));
        }
    }

    public static double getMaxDistance() {
        return maxDistance;
    }

    /**
     * 由 {@code LevelRendererMixin} 每帧调用（与 {@code WorldHighlightRenderer.submit} 同一个
     * {@code submitFeatures} 注入点即可）。
     */
    public static void submit(SubmitNodeCollector collector, LevelRenderState levelRenderState) {
        if (collector == null || levelRenderState == null) {
            return;
        }
        CameraRenderState cameraState = levelRenderState.cameraRenderState;
        if (cameraState == null || !cameraState.initialized || cameraState.pos == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null) {
            return;
        }
        String dimension;
        try {
            dimension = mc.level.dimension().identifier().toString();
        } catch (Throwable t) {
            return;
        }
        if (dimension == null || dimension.isBlank()) {
            return;
        }

        List<MarkZone> zones = collectRenderZones(dimension);
        if (zones.isEmpty()) {
            return;
        }

        Vec3 camPos = cameraState.pos;
        double renderDistBlocks = Math.max(16.0d, mc.options.getEffectiveRenderDistance() * 16.0d);
        double maxDist = Math.min(renderDistBlocks, getMaxDistance());
        double maxDistSq = maxDist * maxDist;

        List<ZoneDraw> candidates = new ArrayList<>(zones.size());
        for (MarkZone zone : zones) {
            ZoneDraw draw = buildZoneDraw(zone, camPos);
            if (draw != null && draw.distSq <= maxDistSq) {
                candidates.add(draw);
            }
        }
        if (candidates.isEmpty()) {
            return;
        }
        if (candidates.size() > MAX_ZONES) {
            candidates.sort(Comparator.comparingDouble(ZoneDraw::distSq));
            candidates = new ArrayList<>(candidates.subList(0, MAX_ZONES));
        }

        // 已完成坐标：只对进入视野的候选区收集，且最多 MAX_COMPLETED_MARKERS 个
        List<PointDraw> points = new ArrayList<>();
        if (showCompletedMarkers) {
            collectCompletedPoints(candidates, camPos, maxDistSq, points);
        }

        final ZoneDraw[] zoneBatch = candidates.toArray(new ZoneDraw[0]);
        final PointDraw[] pointBatch = points.toArray(new PointDraw[0]);
        final float lineWidth = Math.max(1.5f, WorldHighlightRenderer.resolveLineWidth(mc) * 0.85f);
        final RenderType quadType = WorldHighlightRenderer.resolveSeeThroughQuads();
        final RenderType lineType = WorldHighlightRenderer.resolveSeeThroughLines();

        POSE_STACK.pushPose();
        try {
            collector.submitCustomGeometry(POSE_STACK, quadType, (pose, consumer) -> {
                for (ZoneDraw draw : zoneBatch) {
                    if (draw.fillArgb != 0) {
                        WorldHighlightRenderer.emitBoxQuads(pose, consumer,
                                draw.minX, draw.minY, draw.minZ,
                                draw.maxX, draw.maxY, draw.maxZ, draw.fillArgb);
                    }
                }
                for (PointDraw point : pointBatch) {
                    WorldHighlightRenderer.emitBoxQuads(pose, consumer,
                            point.x - COMPLETED_HALF, point.y - COMPLETED_HALF, point.z - COMPLETED_HALF,
                            point.x + COMPLETED_HALF, point.y + COMPLETED_HALF, point.z + COMPLETED_HALF,
                            point.fillArgb);
                }
            });
            collector.submitCustomGeometry(POSE_STACK, lineType, (pose, consumer) -> {
                for (ZoneDraw draw : zoneBatch) {
                    if (draw.radiusMode) {
                        float cx = (draw.minX + draw.maxX) * 0.5f;
                        float cy = (draw.minY + draw.maxY) * 0.5f;
                        float cz = (draw.minZ + draw.maxZ) * 0.5f;
                        float r = (draw.maxX - draw.minX) * 0.5f;
                        emitCircle(pose, consumer, cx, cy, cz, r, draw.lineArgb, lineWidth, 0);
                        emitCircle(pose, consumer, cx, cy, cz, r, draw.lineArgb, lineWidth, 1);
                        emitCircle(pose, consumer, cx, cy, cz, r, draw.lineArgb, lineWidth, 2);
                    } else {
                        WorldHighlightRenderer.emitBoxEdges(pose, consumer,
                                draw.minX, draw.minY, draw.minZ,
                                draw.maxX, draw.maxY, draw.maxZ, draw.lineArgb, lineWidth);
                    }
                }
                for (PointDraw point : pointBatch) {
                    WorldHighlightRenderer.emitBoxEdges(pose, consumer,
                            point.x - COMPLETED_HALF, point.y - COMPLETED_HALF, point.z - COMPLETED_HALF,
                            point.x + COMPLETED_HALF, point.y + COMPLETED_HALF, point.z + COMPLETED_HALF,
                            point.lineArgb, lineWidth);
                }
            });
        } finally {
            POSE_STACK.popPose();
        }
    }

    // ==================== 数据收集 ====================

    private static List<MarkZone> collectRenderZones(String dimension) {
        List<MarkZone> out = new ArrayList<>();

        // 1) 单机：只取「当前维度 + 已启用」
        try {
            MarkZoneStore store = MarkZoneRuntime.singleStore();
            if (store != null) {
                for (MarkZone zone : store.getZones()) {
                    if (zone.isEnabled() && dimension.equals(zone.getDimension())) {
                        out.add(zone);
                    }
                }
            }
        } catch (Throwable ignored) {
            // 渲染层不能因为某个数据源异常整帧崩掉
        }

        // 2) 合作：当前活动房间的缓存（CoopZone -> MarkZone）
        try {
            CoopRoomService service = MarkZoneRuntime.coopOrNull();
            if (service != null) {
                CoopRoomModels.CoopRoomState state = service.state();
                for (CoopRoomModels.CoopZone zone : state.zones()) {
                    if (dimension.equals(zone.getDimension())) {
                        out.add(zone.toMarkZone());
                    }
                }
            }
        } catch (Throwable ignored) {
            // 同上
        }
        return out;
    }

    private static ZoneDraw buildZoneDraw(MarkZone zone, Vec3 camPos) {
        float minX;
        float minY;
        float minZ;
        float maxX;
        float maxY;
        float maxZ;
        boolean radiusMode = zone.getScopeMode() == MarkZoneScopeMode.RADIUS;

        if (radiusMode) {
            float cx = (float) (zone.getPos1X() + 0.5d - camPos.x);
            float cy = (float) (zone.getPos1Y() + 0.5d - camPos.y);
            float cz = (float) (zone.getPos1Z() + 0.5d - camPos.z);
            float r = Math.max(0.5f, zone.getRadius());
            minX = cx - r;
            minY = cy - r;
            minZ = cz - r;
            maxX = cx + r;
            maxY = cy + r;
            maxZ = cz + r;
        } else {
            minX = (float) (zone.minX() - camPos.x);
            minY = (float) (zone.minY() - camPos.y);
            minZ = (float) (zone.minZ() - camPos.z);
            maxX = (float) (zone.maxX() + 1 - camPos.x);
            maxY = (float) (zone.maxY() + 1 - camPos.y);
            maxZ = (float) (zone.maxZ() + 1 - camPos.z);
        }

        double distSq = distanceSqToBox(minX, minY, minZ, maxX, maxY, maxZ);
        int rgb = zone.getColor() & 0x00FFFFFF;
        int lineArgb = toArgb(rgb, 0.82f);
        int fillArgb = toArgb(rgb, radiusMode ? 0.05f : 0.11f);
        return new ZoneDraw(minX, minY, minZ, maxX, maxY, maxZ, lineArgb, fillArgb,
                radiusMode, distSq, zone);
    }

    private static void collectCompletedPoints(List<ZoneDraw> candidates, Vec3 camPos,
                                               double maxDistSq, List<PointDraw> out) {
        // 单机 Completed：通过 zone.id 去 store 查；合作 Completed：state.completedInZone
        MarkZoneStore store = null;
        try {
            store = MarkZoneRuntime.singleStore();
        } catch (Throwable ignored) {
        }
        CoopRoomService service = MarkZoneRuntime.coopOrNull();

        for (ZoneDraw draw : candidates) {
            if (out.size() >= MAX_COMPLETED_MARKERS) {
                return;
            }
            MarkZone zone = draw.zone;
            if (zone == null) {
                continue;
            }
            String zoneId = zone.getId();
            if (zone.getRoomId().isEmpty()) {
                // 单机
                if (store == null) {
                    continue;
                }
                for (String coord : store.getCompleted(zoneId)) {
                    if (out.size() >= MAX_COMPLETED_MARKERS) {
                        return;
                    }
                    int[] p = MarkZoneCoords.parse(coord);
                    if (p == null) {
                        continue;
                    }
                    addPoint(out, p[0], p[1], p[2], camPos, maxDistSq);
                }
            } else if (service != null) {
                // 合作
                for (CoopRoomModels.CoopCompletedEntry entry : service.state().completedInZone(zoneId)) {
                    if (out.size() >= MAX_COMPLETED_MARKERS) {
                        return;
                    }
                    addPoint(out, entry.getX(), entry.getY(), entry.getZ(), camPos, maxDistSq);
                }
            }
        }
    }

    private static void addPoint(List<PointDraw> out, int x, int y, int z, Vec3 camPos, double maxDistSq) {
        float px = (float) (x + 0.5d - camPos.x);
        float py = (float) (y + 0.5d - camPos.y);
        float pz = (float) (z + 0.5d - camPos.z);
        double dsq = (double) px * px + (double) py * py + (double) pz * pz;
        if (dsq > maxDistSq) {
            return;
        }
        out.add(new PointDraw(px, py, pz, toArgb(COMPLETED_RGB, 0.22f), toArgb(COMPLETED_RGB, 0.95f)));
    }

    private static double distanceSqToBox(float minX, float minY, float minZ,
                                          float maxX, float maxY, float maxZ) {
        double dx = minX > 0 ? minX : (maxX < 0 ? maxX : 0);
        double dy = minY > 0 ? minY : (maxY < 0 ? maxY : 0);
        double dz = minZ > 0 ? minZ : (maxZ < 0 ? maxZ : 0);
        return dx * dx + dy * dy + dz * dz;
    }

    // ==================== 颜色 / 线 ====================

    /**
     * 将不透明 {@code 0x00RRGGBB}（或任意 alpha 的颜色）合成指定透明度的 {@code 0xAARRGGBB}。
     *
     * <p>关键：必须先 {@code 0xFF000000 | (rgb & 0x00FFFFFF)} 再交给
     * {@link WorldProjector#withAlpha}，否则原高 8 位 Alpha=0 相乘后仍完全透明。
     */
    public static int toArgb(int rgb, float alpha) {
        return WorldProjector.withAlpha(0xFF000000 | (rgb & 0x00FFFFFF), alpha);
    }

    private static void emitCircle(PoseStack.Pose pose, VertexConsumer consumer,
                                   float cx, float cy, float cz, float radius,
                                   int argb, float lineWidth, int axis) {
        if (radius <= 0.01f) {
            return;
        }
        float prevX = 0f;
        float prevY = 0f;
        float prevZ = 0f;
        for (int i = 0; i <= CIRCLE_SEGMENTS; i++) {
            double angle = i * (Math.PI * 2.0d) / CIRCLE_SEGMENTS;
            float u = (float) (Math.cos(angle) * radius);
            float v = (float) (Math.sin(angle) * radius);
            float x;
            float y;
            float z;
            if (axis == 0) {           // 水平圆环 XZ
                x = cx + u;
                y = cy;
                z = cz + v;
            } else if (axis == 1) {    // 垂直圆环 XY
                x = cx + u;
                y = cy + v;
                z = cz;
            } else {                   // 垂直圆环 YZ
                x = cx;
                y = cy + v;
                z = cz + u;
            }
            if (i > 0) {
                emitLine(pose, consumer, prevX, prevY, prevZ, x, y, z, argb, lineWidth);
            }
            prevX = x;
            prevY = y;
            prevZ = z;
        }
    }

    /** 与 WorldHighlightRenderer 的私有 emitLine 同一套顶点格式（带法线 + 线宽）。 */
    private static void emitLine(PoseStack.Pose pose, VertexConsumer consumer,
                                 float x1, float y1, float z1,
                                 float x2, float y2, float z2,
                                 int argb, float lineWidth) {
        float dx = x2 - x1;
        float dy = y2 - y1;
        float dz = z2 - z1;
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1.0e-5f) {
            return;
        }
        float nx = dx / len;
        float ny = dy / len;
        float nz = dz / len;
        consumer.addVertex(pose, x1, y1, z1).setColor(argb).setNormal(pose, nx, ny, nz).setLineWidth(lineWidth);
        consumer.addVertex(pose, x2, y2, z2).setColor(argb).setNormal(pose, nx, ny, nz).setLineWidth(lineWidth);
    }

    // ==================== 内部数据 ====================

    private record ZoneDraw(
            float minX, float minY, float minZ,
            float maxX, float maxY, float maxZ,
            int lineArgb, int fillArgb,
            boolean radiusMode,
            double distSq,
            MarkZone zone
    ) {
        private ZoneDraw(float minX, float minY, float minZ, float maxX, float maxY, float maxZ,
                         int lineArgb, int fillArgb, boolean radiusMode, double distSq) {
            this(minX, minY, minZ, maxX, maxY, maxZ, lineArgb, fillArgb, radiusMode, distSq, null);
        }
    }

    private record PointDraw(float x, float y, float z, int fillArgb, int lineArgb) {
    }
}
