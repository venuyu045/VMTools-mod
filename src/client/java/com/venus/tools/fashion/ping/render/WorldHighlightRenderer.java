package com.venus.tools.fashion.ping.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import com.venus.tools.ToolsClient;
import com.venus.tools.common.config.ColorSettings;
import com.venus.tools.common.config.PingSettings;
import com.venus.tools.fashion.mixin.ping.RenderTypeInvoker;
import com.venus.tools.fashion.ping.PingService;
import com.venus.tools.fashion.ping.core.PingData;
import com.venus.tools.fashion.ping.core.PingPreviewState;
import com.venus.tools.fashion.ping.core.PingRaycast;
import com.venus.tools.fashion.ping.core.PingStore;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.ShaderDefines;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.oit.OitPipelineSet;
import net.minecraft.client.renderer.rendertype.LayeringTransform;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * MC 26.3 世界 3D 高亮描边提交器（#5 / #6 兜底）。
 *
 * <p>在 {@code LevelRenderer#submitFeatures} 阶段提交：
 * <ol>
 *   <li>长按预览指向方块的精准 {@link VoxelShape}（含大箱子/床/门/活塞等多方块无缝合并与红石高亮色）+ 柔和半透填充；</li>
 *   <li>{@link PingStore} 中存活的方块标点呼吸高亮轮廓；</li>
 *   <li>可选开启的 3D 实体包围盒描边线框（针对 Iris 等光影覆盖原版轮廓缓冲的兼容兜底）。</li>
 * </ol>
 */
public final class WorldHighlightRenderer {

    private static final int MAX_CACHED_SHAPES = 128;
    private static final PoseStack POSE_STACK = new PoseStack();
    private static final Map<BlockPos, CachedBlockHighlight> SHAPE_CACHE =
            new LinkedHashMap<>(MAX_CACHED_SHAPES + 16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<BlockPos, CachedBlockHighlight> eldest) {
                    return size() > MAX_CACHED_SHAPES;
                }
            };
    private static float[] edgeScratch = new float[144];
    private static int edgeScratchSize = 0;
    private static ClientLevel lastCachedLevel;

    private static volatile boolean seeThroughInitAttempted = false;
    private static volatile RenderType seeThroughQuadsType;
    private static volatile RenderType seeThroughLinesType;

    private record CachedBlockHighlight(
            BlockPos anchorPos,
            BlockState anchorState,
            BlockPos partnerPos,
            BlockState partnerState,
            float[] edgeCoords,
            float[] boxCoords,
            RedstoneBlockAnalyzer.RedstoneInfo redstoneInfo
    ) {
    }

    private WorldHighlightRenderer() {
    }

    /** 清空几何缓存（切世界 / 退服时调用）。 */
    public static void invalidate() {
        SHAPE_CACHE.clear();
        lastCachedLevel = null;
    }

    /** 由 {@code LevelRendererMixin} 每帧在 {@code submitBlockOutline} 后调用。 */
    public static void submit(SubmitNodeCollector collector, LevelRenderState levelRenderState) {
        if (collector == null || levelRenderState == null) {
            return;
        }
        CameraRenderState cameraState = levelRenderState.cameraRenderState;
        if (cameraState == null || !cameraState.initialized || cameraState.pos == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null || mc.player == null) {
            return;
        }
        if (mc.level != lastCachedLevel) {
            SHAPE_CACHE.clear();
            lastCachedLevel = mc.level;
        }

        PingHighlightTracker.refreshFrame(mc);
        // 生电辅助：掉落物可透视方块批量渲染、浮空放置候选框预览、方块搜索透视与仓库箱子高亮（独立于标点系统开关）
        com.venus.tools.technical.DroppedItemHighlightRenderer.submit(collector, levelRenderState, mc);
        com.venus.tools.technical.AirPlaceService.submitPreview(collector, levelRenderState, mc);
        com.venus.tools.blocksearch.BlockSearchRenderer.submit(collector, levelRenderState, mc);
        com.venus.tools.containerdebug.ContainerDebugRenderer.submit(collector, levelRenderState, mc);
        com.venus.tools.warehouse.WarehouseChestRenderer.submit(collector, levelRenderState, mc);

        PingSettings config = PingService.getInstance().settings();
        if (config == null || !config.isEnabled() || !config.isHighlightTargets()) {
            return;
        }

        Vec3 camPos = cameraState.pos;
        float lineWidth = resolveLineWidth(mc);
        long wallNowMs = System.currentTimeMillis();

        // 1. 长按预览当前目标方块
        BlockPos previewRenderedPos = null;
        BlockPos previewPartnerPos = null;
        PingRaycast.Target preview = PingPreviewState.currentTarget();
        if (preview != null && preview.isBlock()) {
            CachedBlockHighlight cached = getOrBuild(mc.level, preview.blockPos());
            if (cached != null) {
                previewRenderedPos = cached.anchorPos();
                previewPartnerPos = cached.partnerPos();
                int baseColor = cached.redstoneInfo().redstone()
                        ? ColorSettings.redstoneColor(cached.redstoneInfo().active())
                        : ColorSettings.pingKindColor(preview.kind());
                float pulse = 0.84f + 0.16f * (float) Math.sin(wallNowMs * 0.008d);
                int lineArgb = WorldProjector.withAlpha(ColorSettings.worldHighlightLine(baseColor), pulse);
                int fillArgb = WorldProjector.withAlpha(ColorSettings.worldHighlightFill(baseColor), 0.22f * pulse);
                submitBlockGeometry(collector, camPos, cached, lineArgb, fillArgb, lineWidth, true);
            }
        }

        // 2. PingStore 中存活的方块标点（可透视呼吸高亮直到过期，与标记实体一致穿墙可见）
        PingStore store = PingService.getInstance().relay().store();
        long storeNow = store.now();
        double maxDist = Math.max(16.0d, config.getMaxIconDistance());
        double maxDistSq = maxDist * maxDist;
        float breathe = 0.68f + 0.32f * (0.5f + 0.5f * (float) Math.sin(wallNowMs * 0.0055d));

        List<PingHighlightTracker.ActiveBlockPing> blockPings = PingHighlightTracker.activeBlockPings();
        for (int i = 0; i < blockPings.size(); i++) {
            PingHighlightTracker.ActiveBlockPing entry = blockPings.get(i);
            BlockPos pos = entry.pos();
            if (pos.equals(previewRenderedPos) || pos.equals(previewPartnerPos)) {
                continue;
            }
            if (camPos.distanceToSqr(pos.getX() + 0.5d, pos.getY() + 0.5d, pos.getZ() + 0.5d) > maxDistSq) {
                continue;
            }
            PingData ping = entry.ping();
            float fade = ping.fadeAlpha(storeNow, PingRenderer.FADE_OUT_MS);
            if (fade <= 0.02f) {
                continue;
            }
            CachedBlockHighlight cached = getOrBuild(mc.level, pos);
            if (cached == null) {
                continue;
            }
            int baseColor = cached.redstoneInfo().redstone()
                    ? ColorSettings.redstoneColor(cached.redstoneInfo().active())
                    : ColorSettings.pingKindColor(ping.kind());
            float alpha = fade * breathe;
            int lineArgb = WorldProjector.withAlpha(ColorSettings.worldHighlightLine(baseColor), 0.92f * alpha);
            int fillArgb = WorldProjector.withAlpha(ColorSettings.worldHighlightFill(baseColor), 0.18f * alpha);
            submitBlockGeometry(collector, camPos, cached, lineArgb, fillArgb, lineWidth, true);
        }

        // 3. 可选：实体 3D 包围盒线框光影兜底（#6）
        if (config.isEntityBoxFallback() && PingHighlightTracker.hasEntityHighlights()) {
            float partialTick = levelRenderState.worldPartialTicks;
            for (Map.Entry<UUID, Integer> entry : PingHighlightTracker.activeEntityColors().entrySet()) {
                Entity entity = mc.level.getEntity(entry.getKey());
                if (entity == null || !entity.isAlive() || entity.isRemoved()) {
                    continue;
                }
                if (entity.equals(mc.player) && mc.options != null
                        && mc.options.getCameraType() == net.minecraft.client.CameraType.FIRST_PERSON) {
                    continue;
                }
                if (camPos.distanceToSqr(entity.getX(), entity.getY(), entity.getZ()) > maxDistSq) {
                    continue;
                }
                submitEntityFallbackBox(collector, camPos, entity, partialTick,
                        WorldProjector.withAlpha(ColorSettings.worldHighlightLine(entry.getValue()), 0.92f), lineWidth);
            }
        }
    }

    private static void submitBlockGeometry(SubmitNodeCollector collector, Vec3 camPos,
                                            CachedBlockHighlight cached,
                                            int lineArgb, int fillArgb, float lineWidth,
                                            boolean seeThrough) {
        BlockPos pos = cached.anchorPos();
        RenderType quadType = seeThrough ? resolveSeeThroughQuads() : RenderTypes.debugQuads();
        RenderType lineType = seeThrough ? resolveSeeThroughLines() : RenderTypes.linesTranslucent();
        POSE_STACK.pushPose();
        try {
            POSE_STACK.translate(
                    pos.getX() - camPos.x,
                    pos.getY() - camPos.y,
                    pos.getZ() - camPos.z);

            float[] boxes = cached.boxCoords();
            if (boxes.length > 0 && (fillArgb >>> 24) > 0) {
                collector.submitCustomGeometry(POSE_STACK, quadType, (pose, consumer) -> {
                    for (int i = 0; i < boxes.length; i += 6) {
                        emitBoxQuads(pose, consumer,
                                boxes[i], boxes[i + 1], boxes[i + 2],
                                boxes[i + 3], boxes[i + 4], boxes[i + 5],
                                fillArgb);
                    }
                });
            }

            float[] edges = cached.edgeCoords();
            if (edges.length > 0 && (lineArgb >>> 24) > 0) {
                collector.submitCustomGeometry(POSE_STACK, lineType, (pose, consumer) -> {
                    for (int i = 0; i < edges.length; i += 6) {
                        emitLine(pose, consumer,
                                edges[i], edges[i + 1], edges[i + 2],
                                edges[i + 3], edges[i + 4], edges[i + 5],
                                lineArgb, lineWidth);
                    }
                });
            }
        } finally {
            POSE_STACK.popPose();
        }
    }

    private static void submitEntityFallbackBox(SubmitNodeCollector collector, Vec3 camPos,
                                                Entity entity, float partialTick,
                                                int lineArgb, float lineWidth) {
        Vec3 interp = entity.getPosition(partialTick);
        AABB box = entity.getBoundingBox();
        final double pad = 0.03d;
        double offX = interp.x - entity.getX();
        double offY = interp.y - entity.getY();
        double offZ = interp.z - entity.getZ();
        float minX = (float) (box.minX + offX - pad - camPos.x);
        float minY = (float) (box.minY + offY - pad - camPos.y);
        float minZ = (float) (box.minZ + offZ - pad - camPos.z);
        float dx = (float) (box.maxX - box.minX + pad * 2.0d);
        float dy = (float) (box.maxY - box.minY + pad * 2.0d);
        float dz = (float) (box.maxZ - box.minZ + pad * 2.0d);
        if (dx <= 0f || dy <= 0f || dz <= 0f) {
            return;
        }
        POSE_STACK.pushPose();
        try {
            POSE_STACK.translate(minX, minY, minZ);
            collector.submitCustomGeometry(POSE_STACK, resolveSeeThroughLines(), (pose, consumer) -> {
                emitBoxEdges(pose, consumer, 0f, 0f, 0f, dx, dy, dz, lineArgb, lineWidth);
            });
        } finally {
            POSE_STACK.popPose();
        }
    }

    public static RenderType resolveSeeThroughQuads() {
        ensureSeeThroughRenderTypes();
        return seeThroughQuadsType != null ? seeThroughQuadsType : RenderTypes.debugQuads();
    }

    public static RenderType resolveSeeThroughLines() {
        ensureSeeThroughRenderTypes();
        return seeThroughLinesType != null ? seeThroughLinesType : RenderTypes.linesTranslucent();
    }

    private static void ensureSeeThroughRenderTypes() {
        if (seeThroughInitAttempted) {
            return;
        }
        seeThroughInitAttempted = true;
        try {
            RenderPipeline quadPipe = cloneWithoutDepthTest(
                    RenderPipelines.DEBUG_QUADS, "pipeline/ping_see_through_quads");
            OitPipelineSet quadOit = cloneOitWithoutDepthTest(
                    RenderPipelines.OIT_DEBUG_QUADS, "ping_see_through_quads");
            seeThroughQuadsType = RenderTypeInvoker.vmtools$create(
                    "vmtools_ping_see_through_quads",
                    RenderSetup.builder(quadPipe)
                            .setOitPipelines(quadOit)
                            .sortOnUpload()
                            .createRenderSetup());

            RenderPipeline linePipe = cloneWithoutDepthTest(
                    RenderPipelines.LINES_TRANSLUCENT, "pipeline/ping_see_through_lines");
            OitPipelineSet lineOit = cloneOitWithoutDepthTest(
                    RenderPipelines.OIT_LINES_TRANSLUCENT, "ping_see_through_lines");
            seeThroughLinesType = RenderTypeInvoker.vmtools$create(
                    "vmtools_ping_see_through_lines",
                    RenderSetup.builder(linePipe)
                            .setOitPipelines(lineOit)
                            .setLayeringTransform(LayeringTransform.VIEW_OFFSET_Z_LAYERING)
                            .createRenderSetup());
        } catch (Throwable t) {
            ToolsClient.LOGGER.warn("构建可透视方块标点 RenderType 失败，回退普通深度测试渲染: {}", t.toString());
            seeThroughQuadsType = null;
            seeThroughLinesType = null;
        }
    }

    private static OitPipelineSet cloneOitWithoutDepthTest(OitPipelineSet src, String suffix) {
        return new OitPipelineSet(
                cloneWithoutDepthTest(src.depthBoundsPipeline(), "pipeline/" + suffix + "_oit_depth_bounds"),
                cloneWithoutDepthTest(src.transmittancePipeline(), "pipeline/" + suffix + "_oit_transmittance"),
                cloneWithoutDepthTest(src.accumulatePipeline(), "pipeline/" + suffix + "_oit_accumulate"));
    }

    private static RenderPipeline cloneWithoutDepthTest(RenderPipeline src, String path) {
        RenderPipeline.Builder b = RenderPipeline.builder()
                .withLocation(Identifier.fromNamespaceAndPath(ToolsClient.MOD_ID, path))
                .withPrimitiveTopology(src.getPrimitiveTopology())
                .withPolygonMode(src.getPolygonMode())
                .withCull(src.isCull())
                .withPushConstantSize(src.pushConstantSize())
                .withDepthStencilState(new DepthStencilState(CompareOp.ALWAYS_PASS, false));

        for (Map.Entry<ShaderType, Identifier> shader : src.getShaders().entrySet()) {
            if (shader.getKey() == ShaderType.VERTEX) {
                b.withVertexShader(shader.getValue());
            } else if (shader.getKey() == ShaderType.FRAGMENT) {
                b.withFragmentShader(shader.getValue());
            }
        }
        ShaderDefines defines = src.getShaderDefines();
        if (defines != null && !defines.isEmpty()) {
            for (String flag : defines.flags()) {
                b.withShaderDefine(flag);
            }
            for (Map.Entry<String, String> def : defines.values().entrySet()) {
                String v = def.getValue();
                try {
                    b.withShaderDefine(def.getKey(), Integer.parseInt(v));
                } catch (NumberFormatException ignored) {
                    try {
                        b.withShaderDefine(def.getKey(), Float.parseFloat(v));
                    } catch (NumberFormatException ignored2) {
                        b.withShaderDefine(def.getKey());
                    }
                }
            }
        }
        for (BindGroupLayout layout : src.getBindGroupLayouts()) {
            b.withBindGroupLayout(layout);
        }
        List<ColorTargetState> colorStates = src.getColorTargetStates();
        for (int i = 0; i < colorStates.size(); i++) {
            ColorTargetState cts = colorStates.get(i);
            if (cts != null) {
                b.withColorTargetState(i, cts);
            } else {
                b.withUnusedColorTargetState(i);
            }
        }
        List<VertexFormat> formats = src.getVertexFormatBindings();
        for (int i = 0; i < formats.size(); i++) {
            VertexFormat fmt = formats.get(i);
            if (fmt != null) {
                b.withVertexBinding(i, fmt);
            }
        }
        return b.build();
    }

    /** 查询或构建并缓存指定方块的合并轮廓几何。 */
    private static CachedBlockHighlight getOrBuild(ClientLevel level, BlockPos pos) {
        if (pos == null) {
            return null;
        }
        int cx = pos.getX() >> 4;
        int cz = pos.getZ() >> 4;
        if (!level.getChunkSource().hasChunk(cx, cz)) {
            return null;
        }
        BlockState state = level.getBlockState(pos);
        if (state.isAir()) {
            SHAPE_CACHE.remove(pos);
            return null;
        }
        CachedBlockHighlight cached = SHAPE_CACHE.get(pos);
        if (cached != null && cached.anchorState() == state) {
            if (cached.partnerPos() == null
                    || level.getBlockState(cached.partnerPos()) == cached.partnerState()) {
                return cached;
            }
        }

        MultiBlockResolver.ResolvedBlock resolved = MultiBlockResolver.resolve(level, pos, state);
        if (resolved == null) {
            return null;
        }
        VoxelShape shape = resolved.shape();
        float[] edges = extractEdges(shape);
        float[] boxes = extractBoxes(shape);
        RedstoneBlockAnalyzer.RedstoneInfo redstone = RedstoneBlockAnalyzer.analyze(state);

        CachedBlockHighlight built = new CachedBlockHighlight(
                resolved.anchorPos(),
                resolved.anchorState(),
                resolved.partnerPos(),
                resolved.partnerState(),
                edges,
                boxes,
                redstone);
        SHAPE_CACHE.put(resolved.anchorPos(), built);
        return built;
    }

    private static float[] extractEdges(VoxelShape shape) {
        if (shape.isEmpty()) {
            return new float[0];
        }
        AABB bounds = shape.bounds();
        edgeScratchSize = 0;
        final double pad = 0.002d;
        shape.forAllEdges((x1, y1, z1, x2, y2, z2) -> {
            appendEdgeCoord((float) expandAxis(x1, bounds.minX, bounds.maxX, pad, false));
            appendEdgeCoord((float) expandAxis(y1, bounds.minY, bounds.maxY, pad, true));
            appendEdgeCoord((float) expandAxis(z1, bounds.minZ, bounds.maxZ, pad, false));
            appendEdgeCoord((float) expandAxis(x2, bounds.minX, bounds.maxX, pad, false));
            appendEdgeCoord((float) expandAxis(y2, bounds.minY, bounds.maxY, pad, true));
            appendEdgeCoord((float) expandAxis(z2, bounds.minZ, bounds.maxZ, pad, false));
        });
        return Arrays.copyOf(edgeScratch, edgeScratchSize);
    }

    private static void appendEdgeCoord(float val) {
        if (edgeScratchSize >= edgeScratch.length) {
            edgeScratch = Arrays.copyOf(edgeScratch, edgeScratch.length * 2);
        }
        edgeScratch[edgeScratchSize++] = val;
    }

    private static float[] extractBoxes(VoxelShape shape) {
        if (shape.isEmpty()) {
            return new float[0];
        }
        List<AABB> aabbs = shape.toAabbs();
        float[] arr = new float[aabbs.size() * 6];
        final double pad = 0.0016d;
        int idx = 0;
        for (AABB box : aabbs) {
            arr[idx++] = (float) (box.minX - pad);
            arr[idx++] = (float) (Math.abs(box.minY) < 1.0e-4d ? 0.0015d : box.minY - pad);
            arr[idx++] = (float) (box.minZ - pad);
            arr[idx++] = (float) (box.maxX + pad);
            arr[idx++] = (float) (box.maxY + pad);
            arr[idx++] = (float) (box.maxZ + pad);
        }
        return arr;
    }

    private static double expandAxis(double v, double min, double max, double pad, boolean liftFloor) {
        if (v <= min + 1.0e-4d) {
            if (liftFloor && Math.abs(min) < 1.0e-4d) {
                return 0.002d;
            }
            return v - pad;
        }
        if (v >= max - 1.0e-4d) {
            return v + pad;
        }
        return v;
    }

    public static void emitBoxQuads(PoseStack.Pose pose, VertexConsumer consumer,
                                     float minX, float minY, float minZ,
                                     float maxX, float maxY, float maxZ, int argb) {
        // -Y (bottom)
        consumer.addVertex(pose, minX, minY, minZ).setColor(argb);
        consumer.addVertex(pose, maxX, minY, minZ).setColor(argb);
        consumer.addVertex(pose, maxX, minY, maxZ).setColor(argb);
        consumer.addVertex(pose, minX, minY, maxZ).setColor(argb);
        // +Y (top)
        consumer.addVertex(pose, minX, maxY, minZ).setColor(argb);
        consumer.addVertex(pose, minX, maxY, maxZ).setColor(argb);
        consumer.addVertex(pose, maxX, maxY, maxZ).setColor(argb);
        consumer.addVertex(pose, maxX, maxY, minZ).setColor(argb);
        // -Z (north)
        consumer.addVertex(pose, minX, minY, minZ).setColor(argb);
        consumer.addVertex(pose, minX, maxY, minZ).setColor(argb);
        consumer.addVertex(pose, maxX, maxY, minZ).setColor(argb);
        consumer.addVertex(pose, maxX, minY, minZ).setColor(argb);
        // +Z (south)
        consumer.addVertex(pose, minX, minY, maxZ).setColor(argb);
        consumer.addVertex(pose, maxX, minY, maxZ).setColor(argb);
        consumer.addVertex(pose, maxX, maxY, maxZ).setColor(argb);
        consumer.addVertex(pose, minX, maxY, maxZ).setColor(argb);
        // -X (west)
        consumer.addVertex(pose, minX, minY, minZ).setColor(argb);
        consumer.addVertex(pose, minX, minY, maxZ).setColor(argb);
        consumer.addVertex(pose, minX, maxY, maxZ).setColor(argb);
        consumer.addVertex(pose, minX, maxY, minZ).setColor(argb);
        // +X (east)
        consumer.addVertex(pose, maxX, minY, minZ).setColor(argb);
        consumer.addVertex(pose, maxX, maxY, minZ).setColor(argb);
        consumer.addVertex(pose, maxX, maxY, maxZ).setColor(argb);
        consumer.addVertex(pose, maxX, minY, maxZ).setColor(argb);
    }

    public static void emitBoxEdges(PoseStack.Pose pose, VertexConsumer consumer,
                                     float minX, float minY, float minZ,
                                     float maxX, float maxY, float maxZ,
                                     int argb, float lineWidth) {
        // Bottom rectangle
        emitLine(pose, consumer, minX, minY, minZ, maxX, minY, minZ, argb, lineWidth);
        emitLine(pose, consumer, maxX, minY, minZ, maxX, minY, maxZ, argb, lineWidth);
        emitLine(pose, consumer, maxX, minY, maxZ, minX, minY, maxZ, argb, lineWidth);
        emitLine(pose, consumer, minX, minY, maxZ, minX, minY, minZ, argb, lineWidth);
        // Top rectangle
        emitLine(pose, consumer, minX, maxY, minZ, maxX, maxY, minZ, argb, lineWidth);
        emitLine(pose, consumer, maxX, maxY, minZ, maxX, maxY, maxZ, argb, lineWidth);
        emitLine(pose, consumer, maxX, maxY, maxZ, minX, maxY, maxZ, argb, lineWidth);
        emitLine(pose, consumer, minX, maxY, maxZ, minX, maxY, minZ, argb, lineWidth);
        // Vertical pillars
        emitLine(pose, consumer, minX, minY, minZ, minX, maxY, minZ, argb, lineWidth);
        emitLine(pose, consumer, maxX, minY, minZ, maxX, maxY, minZ, argb, lineWidth);
        emitLine(pose, consumer, maxX, minY, maxZ, maxX, maxY, maxZ, argb, lineWidth);
        emitLine(pose, consumer, minX, minY, maxZ, minX, maxY, maxZ, argb, lineWidth);
    }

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

    public static float resolveLineWidth(Minecraft mc) {
        try {
            float w = mc.gameRenderer.gameRenderState().windowRenderState.appropriateLineWidth;
            return Math.max(2.0f, w);
        } catch (Throwable t) {
            return 2.5f;
        }
    }
}
