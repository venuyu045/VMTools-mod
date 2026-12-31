package com.venus.tools.fashion.ping.render;

import com.venus.tools.ToolsClient;
import com.venus.tools.common.config.PingSettings;
import com.venus.tools.common.config.ColorSettings;
import com.venus.tools.common.config.ColorValue;
import com.venus.tools.fashion.ping.PingService;
import com.venus.tools.fashion.ping.core.ClientContext;
import com.venus.tools.fashion.ping.core.PingData;
import com.venus.tools.fashion.ping.core.PingPreviewState;
import com.venus.tools.fashion.ping.core.PingRaycast;
import com.venus.tools.fashion.ping.core.PingStore;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.Nameable;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * 世界标点渲染器 —— 把 {@link PingStore} 里的标点绘制成抗锯齿平滑定位徽章与实体小图标。
 *
 * <p>特性：
 * <ul>
 *   <li><b>纯标点极简视觉</b>：移除冗余的类型文字，普通点位仅展示定位锚 + 距离；</li>
 *   <li><b>实体实时追踪</b>：标中生物/玩家/掉落物时，每帧按实体插值位置贴合头顶移动，目标死亡/消失则自动隐去；</li>
 *   <li><b>实体小图标</b>：支持玩家真皮肤头像、掉落物真实物品图标、生物头颅/专属造型刷怪蛋与载具图标；</li>
 *   <li><b>脉冲弹出动画</b>：新建标点附带 0.28s 弹性缩放与 0.50s 扩散脉冲光环。</li>
 * </ul>
 */
public final class PingRenderer {

    /** 最后多少毫秒开始淡出。 */
    public static final long FADE_OUT_MS = 3_000L;
    /** 弹出弹性动画时长（毫秒）。 */
    private static final long POP_IN_MS = 260L;
    /** 脉冲波纹扩散时长（毫秒）。 */
    private static final long PULSE_MS = 520L;
    /** 自己的标点透明度系数（稍微柔和，少挡准星视线）。 */
    public static final float OWN_ALPHA = 0.85f;
    /** 一帧最多画多少个图标（超出时只画最近的）。 */
    public static final int MAX_MARKERS = 64;
    /** 纯点位标点基础尺寸（逻辑像素）。 */
    private static final float BASE_DOT_SIZE = 15.0f;
    /** 实体徽章标点基础尺寸（逻辑像素）。 */
    private static final float BASE_BADGE_SIZE = 22.0f;
    /** 标记的最小/最大距离缩放。 */
    private static final float MIN_SCALE = 0.55f;
    private static final float MAX_SCALE = 1.15f;
    private static final Identifier TEX_PIN_DOT = Identifier.fromNamespaceAndPath(
            ToolsClient.MOD_ID, "textures/gui/ping/pin_dot.png");
    private static final Identifier TEX_PIN_CORE = Identifier.fromNamespaceAndPath(
            ToolsClient.MOD_ID, "textures/gui/ping/pin_core.png");
    private static final Identifier TEX_PIN_RING = Identifier.fromNamespaceAndPath(
            ToolsClient.MOD_ID, "textures/gui/ping/pin_ring.png");
    private static final Identifier TEX_BADGE_BG = Identifier.fromNamespaceAndPath(
            ToolsClient.MOD_ID, "textures/gui/ping/pin_badge_bg.png");
    private static final Identifier TEX_BADGE_BORDER = Identifier.fromNamespaceAndPath(
            ToolsClient.MOD_ID, "textures/gui/ping/pin_badge_border.png");

    /** 复用的投影器（渲染线程独占）。 */
    private static final WorldProjector PROJECTOR = new WorldProjector();
    /** 标记对象池（复用，避免每帧给每个标点 new 对象）。 */
    private static final List<Marker> MARKER_POOL = new ArrayList<>();
    /** 边缘指示器对象池。 */
    private static final List<EdgeItem> EDGE_POOL = new ArrayList<>();
    /** 距离文字缓存：ping id → 上一次算好的文字。 */
    private static final Map<String, DistanceLabel> LABEL_CACHE = new HashMap<>();
    /** 客户端本地曾经亲眼见过的存活实体位置（用于判定掉落物被捡起/怪物死亡被服务端移除）。 */
    private static final Map<UUID, Vec3> SEEN_LIVE_POS = new HashMap<>();
    /** 实体在“曾见过”状态下突然被移除时，判定为真实销毁的最大玩家距离（格，小于常规追踪视距）。 */
    private static final double ENTITY_DISAPPEAR_RANGE_SQ = 48.0d * 48.0d;
    /** 上一次渲染所属的世界对象（切服/换维度时清掉实体可见记录）。 */
    private static ClientLevel lastRenderedLevel;
    /** 距离单位（"格"/"m"），首次渲染时按语言确定。 */
    private static String distanceUnit;
    /** 诊断信息：HUD 渲染回调累计执行次数与最近跳过原因。 */
    private static volatile long diagFrames;
    private static volatile String diagLastState = "INIT";
    private static volatile int diagLastSnapshotCount;
    private static volatile int diagLastDrawnMarkers;
    private static volatile int diagLastDrawnEdges;

    private PingRenderer() {
    }

    /** 一个待绘制的屏幕标记（可变，池化复用）。 */
    private static final class Marker {
        String pingId;
        float screenX;
        float screenY;
        double distance;
        float scale;
        float alpha;
        long ageMs;
        int color;
        String targetName;
        String playerName;
        boolean own;
        EntityIconResolver.ResolvedIcon icon;

        // 帧内分组渲染预计算缓存字段（避免 4 个渲染阶段重复计算）
        float anchorX;
        float anchorY;
        float centerX;
        float centerY;
        float iconDrawSize;
        boolean hasEntityIcon;
        String primaryLine;
        String detailLine;
        boolean hasNameLine;
    }

    /** 一个待绘制的边缘指示（可变，池化复用）。 */
    private static final class EdgeItem {
        String pingId;
        float directionX;
        float directionY;
        float angle;
        int side;
        float coordinate;
        int color;
        float alpha;
        double distance;
        EntityIconResolver.ResolvedIcon icon;
    }

    /** 距离文字缓存项。 */
    private static final class DistanceLabel {
        int bucket = Integer.MIN_VALUE;
        String text = "";
    }

    public static String diagnosticsSummary() {
        return "frames=" + diagFrames
                + " state=" + diagLastState
                + " snap=" + diagLastSnapshotCount
                + " drawn=" + diagLastDrawnMarkers + "/" + diagLastDrawnEdges;
    }

    /**
     * 渲染入口：由 HUD 元素（{@code HudElementRegistry}）每帧调用一次。
     */
    public static void render(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker) {
        diagFrames++;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft == null || minecraft.level == null || minecraft.player == null) {
            diagLastState = "NO_WORLD";
            return;
        }
        if (minecraft.gui == null || minecraft.gui.hud.isHidden()) {
            diagLastState = "HUD_HIDDEN";
            return;
        }
        PingSettings config = PingService.getInstance().settings();
        if (config == null || !config.isEnabled()) {
            diagLastState = "DISABLED";
            return;
        }
        CameraCapture.Snapshot snapshot = CameraCapture.current();
        if (snapshot == null || !snapshot.valid) {
            diagLastState = snapshot == null ? "NO_CAMERA_SNAPSHOT" : "INVALID_CAMERA_SNAPSHOT";
            return;
        }
        String dimension = ClientContext.dimensionId();
        if (dimension.isBlank()) {
            diagLastState = "NO_DIMENSION";
            return;
        }
        if (minecraft.level != lastRenderedLevel) {
            SEEN_LIVE_POS.clear();
            lastRenderedLevel = minecraft.level;
        }

        int width = graphics.guiWidth();
        int height = graphics.guiHeight();
        if (width <= 0 || height <= 0) {
            diagLastState = "ZERO_VIEWPORT";
            return;
        }
        PROJECTOR.setView(snapshot.modelView, snapshot.projection,
                snapshot.cameraX, snapshot.cameraY, snapshot.cameraZ, width, height);

        if (distanceUnit == null) {
            distanceUnit = Component.translatable("vmfashion.ping.hud.distance.unit").getString();
        }
        int guiScale = Math.max(1, minecraft.getWindow().getGuiScale());

        PingStore store = PingService.getInstance().relay().store();
        long now = store.now();
        List<PingData> pings = store.snapshot(dimension, now);
        diagLastSnapshotCount = pings.size();
        if (pings.isEmpty()) {
            diagLastDrawnMarkers = 0;
            diagLastDrawnEdges = 0;
            diagLastState = "EMPTY_STORE";
            drawPreviewHud(graphics, minecraft, width, height, guiScale);
            return;
        }

        float normalPartialTick = deltaTracker == null ? 1.0f : deltaTracker.getGameTimeDeltaPartialTick(true);
        float userScale = Math.max(0.6f, Math.min(1.6f, config.getMarkerScalePercent() / 100.0f));
        UUID self = ClientContext.selfUuid();
        boolean showNames = config.isShowPlayerNames() || ClientContext.isPlayerListKeyDown();
        boolean showEntityIcons = config.isShowEntityIcons();
        boolean trackEntities = config.isTrackEntities();
        double maxIconDistance = Math.max(8, config.getMaxIconDistance());
        double distanceFadeBand = Math.min(8.0d, maxIconDistance * 0.12d);

        EdgeIndicator.prepare(width, height, guiScale);

        int markerCount = 0;
        int edgeCount = 0;

        for (PingData ping : pings) {
            boolean own = self != null && ping.isOwn(self);
            if (own && !config.isShowOwnPings()) {
                continue;
            }
            if (!own && !config.isShowOthersPings()) {
                continue;
            }
            if (config.isPlayerMuted(ping.playerUuid(), ping.playerName())) {
                continue;
            }

            // 查找本地实时实体（用于实时追踪位置 + 提取真实图标 + 物品拾取/死亡即时消失）
            Entity liveEntity = null;
            UUID targetUuid = ping.targetUuid();
            if (targetUuid != null) {
                liveEntity = minecraft.level.getEntity(targetUuid);
                if (liveEntity != null) {
                    if (!liveEntity.isAlive() || liveEntity.isRemoved()) {
                        SEEN_LIVE_POS.remove(targetUuid);
                        store.remove(ping.id());
                        continue;
                    }
                    SEEN_LIVE_POS.put(targetUuid, liveEntity.position());
                } else {
                    Vec3 lastSeen = SEEN_LIVE_POS.get(targetUuid);
                    if (lastSeen != null) {
                        int chunkX = ((int) Math.floor(lastSeen.x)) >> 4;
                        int chunkZ = ((int) Math.floor(lastSeen.z)) >> 4;
                        boolean chunkLoaded = minecraft.level.getChunkSource().hasChunk(chunkX, chunkZ);
                        double playerDistSq = minecraft.player.distanceToSqr(lastSeen.x, lastSeen.y, lastSeen.z);
                        // 客户端亲眼见过该实体，且玩家仍在附近已加载区块内 → 实体已被捡走或死亡销毁
                        if (chunkLoaded && playerDistSq < ENTITY_DISAPPEAR_RANGE_SQ) {
                            SEEN_LIVE_POS.remove(targetUuid);
                            store.remove(ping.id());
                            continue;
                        }
                    }
                }
            }

            double worldX = ping.x();
            double worldY = ping.y();
            double worldZ = ping.z();
            if (trackEntities && liveEntity != null) {
                boolean entityFrozen = minecraft.level.tickRateManager().isEntityFrozen(liveEntity);
                float entityPartialTick = entityFrozen ? 1.0f : normalPartialTick;
                Vec3 interpolated = liveEntity.getPosition(entityPartialTick);
                worldX = interpolated.x;
                worldY = interpolated.y + Math.max(0.35d, liveEntity.getBbHeight()) + 0.32d;
                worldZ = interpolated.z;
            }

            WorldProjector.Projected projected = PROJECTOR.project(worldX, worldY, worldZ);
            if (!projected.projected) {
                continue;
            }
            double distance = projected.distance;
            float fadeAlpha = ping.fadeAlpha(now, FADE_OUT_MS);
            float alpha = fadeAlpha
                    * WorldProjector.distanceAlpha(distance, maxIconDistance)
                    * (own ? OWN_ALPHA : 1f);
            alpha = WorldProjector.clamp01(alpha);
            if (alpha <= 0.02f) {
                continue;
            }

            EntityIconResolver.ResolvedIcon resolvedIcon = showEntityIcons
                    ? EntityIconResolver.resolve(minecraft, ping, liveEntity)
                    : EntityIconResolver.ResolvedIcon.NONE;

            int markerColor = ColorSettings.pingKindColor(ping.kind());
            String blockName = "";
            String redstoneSummary = "";
            if (targetUuid == null && !ping.hasEntityTarget()) {
                BlockPos blockPos = PingHighlightTracker.resolvePingBlockPos(minecraft.level, ping);
                if (blockPos != null) {
                    BlockState state = minecraft.level.getBlockState(blockPos);
                    blockName = resolveBlockDisplayName(minecraft.level, blockPos, state);
                    RedstoneBlockAnalyzer.RedstoneInfo redstone =
                            RedstoneBlockAnalyzer.analyze(state);
                    if (redstone.redstone()) {
                        markerColor = ColorSettings.redstoneColor(redstone.active());
                        redstoneSummary = redstone.summary();
                    }
                }
            }

            boolean onScreen = !projected.behindCamera
                    && projected.x >= 0f && projected.x <= width
                    && projected.y >= 0f && projected.y <= height;

            if (onScreen) {
                // 屏幕内超距标点做平滑淡出后隐藏，绝不误降级为屏幕边缘箭头引发临界距离跳闪
                if (distance > maxIconDistance + distanceFadeBand) {
                    continue;
                }
                float markerAlpha = alpha;
                if (distance > maxIconDistance) {
                    float rangeFade = 1.0f - (float) ((distance - maxIconDistance) / Math.max(0.5d, distanceFadeBand));
                    markerAlpha = WorldProjector.clamp01(markerAlpha * rangeFade);
                }
                if (markerAlpha <= 0.02f) {
                    continue;
                }
                Marker marker = marker(markerCount++);
                marker.pingId = ping.id();
                marker.screenX = projected.x;
                marker.screenY = projected.y;
                marker.distance = distance;
                marker.scale = clampScale(WorldProjector.scaleForDistance(distance, 100f)) * userScale;
                marker.alpha = markerAlpha;
                marker.ageMs = ping.ageMs(now);
                marker.color = markerColor;
                String rawTargetName = ping.targetName();
                marker.targetName = (rawTargetName != null && !rawTargetName.isBlank()) ? rawTargetName : blockName;
                marker.detailLine = redstoneSummary;
                marker.playerName = ping.playerName();
                marker.own = own;
                marker.icon = resolvedIcon;
            } else if (config.isShowEdgeIndicator() && distance <= maxIconDistance + distanceFadeBand) {
                float directionX = projected.edgeDirectionX(width);
                float directionY = projected.edgeDirectionY(height);
                EdgeItem item = edge(edgeCount++);
                item.pingId = ping.id();
                item.directionX = directionX;
                item.directionY = directionY;
                item.angle = EdgeIndicatorMath.angleOf(directionX, directionY);
                item.side = EdgeIndicatorMath.sideOf(item.angle);
                item.color = markerColor;
                item.alpha = Math.max(alpha, 0.42f);
                item.distance = distance;
                item.coordinate = edgeCoordinate(item.angle, width, height);
                item.icon = resolvedIcon;
            }
        }

        Font font = minecraft.font;
        diagLastDrawnMarkers = markerCount;
        diagLastDrawnEdges = config.isShowEdgeIndicator() ? edgeCount : 0;
        diagLastState = "OK";
        if (markerCount > 0 || (config.isShowEdgeIndicator() && edgeCount > 0)) {
            // 与前置原版 HUD 隔离图层，防止自动节点合批排序导致透明标点穿插闪烁
            graphics.nextStratum();
        }
        drawMarkers(graphics, font, markerCount, config, showNames, guiScale);
        if (config.isShowEdgeIndicator() && edgeCount > 0) {
            graphics.nextStratum();
            drawEdgeIndicators(graphics, font, edgeCount, config, guiScale);
        }
        drawPreviewHud(graphics, minecraft, width, height, guiScale);
        trimLabelCache(pings.size());
    }

    // ==================== 屏幕内标记 ====================

    /**
     * 按 4 个渲染层级分组绘制屏幕内标点：
     * 脉冲底纹层 → 徽章底框层 → 实体内图标层 → 文字标签层。
     *
     * <p>相比每个标点切换 2~3 次 {@code nextStratum()}，固定 4 个层级可大幅降低 {@code GuiRenderState} 重排开销。
     */
    private static void drawMarkers(GuiGraphicsExtractor graphics, Font font, int count,
                                    PingSettings config, boolean showNames, int guiScale) {
        if (count <= 0) {
            return;
        }
        for (int i = 1; i < count; i++) {
            Marker current = MARKER_POOL.get(i);
            int j = i - 1;
            while (j >= 0 && MARKER_POOL.get(j).distance > current.distance) {
                MARKER_POOL.set(j + 1, MARKER_POOL.get(j));
                j--;
            }
            MARKER_POOL.set(j + 1, current);
        }
        int end = Math.min(count, MAX_MARKERS);
        boolean showDistance = config.isShowDistance();
        boolean anyPulse = false;
        boolean anyEntityIcon = false;
        boolean anyLabel = false;

        for (int i = end - 1; i >= 0; i--) {
            Marker m = MARKER_POOL.get(i);
            float popScale = popInScale(m.ageMs);
            float totalScale = m.scale * popScale;
            m.hasEntityIcon = m.icon != null && !m.icon.isEmpty();
            float baseSize = m.hasEntityIcon ? BASE_BADGE_SIZE : BASE_DOT_SIZE;
            m.iconDrawSize = baseSize * totalScale;
            // 直接保留亚像素浮点坐标，由 GPU 矩阵平移完成平滑插值，避免离散像素取整导致的视角移动卡顿感
            m.anchorX = m.screenX;
            m.anchorY = m.screenY;
            m.centerX = m.anchorX;
            m.centerY = m.anchorY - m.iconDrawSize * 0.42f;
            m.primaryLine = buildPrimaryLabel(m, showDistance);
            m.hasNameLine = showNames && !m.own && m.playerName != null && !m.playerName.isEmpty();

            if (m.ageMs >= 0 && m.ageMs < PULSE_MS) {
                anyPulse = true;
            }
            if (m.hasEntityIcon) {
                anyEntityIcon = true;
            }
            if ((m.primaryLine != null && !m.primaryLine.isEmpty())
                    || (m.detailLine != null && !m.detailLine.isEmpty())
                    || m.hasNameLine) {
                anyLabel = true;
            }
        }

        // 第 1 层：脉冲底纹层
        if (anyPulse) {
            for (int i = end - 1; i >= 0; i--) {
                Marker m = MARKER_POOL.get(i);
                if (m.ageMs >= 0 && m.ageMs < PULSE_MS) {
                    float progress = m.ageMs / (float) PULSE_MS;
                    float easeOut = 1.0f - (1.0f - progress) * (1.0f - progress);
                    float pulseSize = m.iconDrawSize * (0.95f + easeOut * 1.45f);
                    float pulseAlpha = m.alpha * (1.0f - easeOut) * 0.85f;
                    if (pulseAlpha > 0.02f) {
                        drawTexturedCentered(graphics, TEX_PIN_RING, m.centerX, m.centerY, pulseSize,
                                WorldProjector.withAlpha(m.color, pulseAlpha));
                    }
                }
            }
            graphics.nextStratum();
        }

        // 第 2 层：徽章底框 / 定位针主体层
        for (int i = end - 1; i >= 0; i--) {
            Marker m = MARKER_POOL.get(i);
            if (m.hasEntityIcon) {
                int bgTint = ColorValue.multiplyAlpha(ColorSettings.pingMarkerBadgeBg(), m.alpha);
                int borderTint = WorldProjector.withAlpha(m.color, m.alpha);
                drawTexturedCentered(graphics, TEX_BADGE_BG, m.centerX, m.centerY, m.iconDrawSize, bgTint);
                drawTexturedCentered(graphics, TEX_BADGE_BORDER, m.centerX, m.centerY, m.iconDrawSize, borderTint);
            } else {
                int dotTint = WorldProjector.withAlpha(m.color, m.alpha);
                int coreTint = ColorValue.multiplyAlpha(ColorSettings.pingMarkerCore(), m.alpha * 0.92f);
                drawTexturedCentered(graphics, TEX_PIN_DOT, m.centerX, m.centerY, m.iconDrawSize, dotTint);
                drawTexturedCentered(graphics, TEX_PIN_CORE, m.centerX, m.centerY, m.iconDrawSize, coreTint);
            }
        }

        // 第 3 层：实体内图标层
        if (anyEntityIcon) {
            graphics.nextStratum();
            for (int i = end - 1; i >= 0; i--) {
                Marker m = MARKER_POOL.get(i);
                if (m.hasEntityIcon) {
                    float innerCenterY = m.centerY - m.iconDrawSize * 0.07f;
                    float innerIconSize = m.iconDrawSize * 0.56f;
                    EntityIconResolver.draw(graphics, m.icon, m.centerX, innerCenterY, innerIconSize, m.alpha);
                }
            }
        }

        // 第 4 层：文字标签层
        if (anyLabel) {
            graphics.nextStratum();
            for (int i = end - 1; i >= 0; i--) {
                Marker m = MARKER_POOL.get(i);
                boolean hasPrimary = m.primaryLine != null && !m.primaryLine.isEmpty();
                boolean hasDetail = m.detailLine != null && !m.detailLine.isEmpty();
                if (!hasPrimary && !hasDetail && !m.hasNameLine) {
                    continue;
                }
                float labelTopY = m.anchorY + 3.0f;
                int textColor = ColorValue.multiplyAlpha(ColorSettings.pingMarkerText(), m.alpha);
                int backdrop = ColorValue.multiplyAlpha(ColorSettings.pingMarkerBackdrop(), m.alpha);

                if (hasPrimary) {
                    drawCompactPillLabel(graphics, font, m.primaryLine, m.centerX, labelTopY, guiScale, textColor, backdrop);
                    labelTopY += font.lineHeight + 3.0f;
                }
                if (hasDetail) {
                    int detailColor = WorldProjector.withAlpha(m.color, m.alpha);
                    drawCompactPillLabel(graphics, font, m.detailLine, m.centerX, labelTopY, guiScale, detailColor, backdrop);
                    labelTopY += font.lineHeight + 3.0f;
                }
                if (m.hasNameLine) {
                    drawCompactPillLabel(graphics, font, m.playerName, m.centerX, labelTopY, guiScale,
                            ColorValue.multiplyAlpha(ColorSettings.pingMarkerName(), m.alpha), backdrop);
                }
            }
        }
    }

    /** 长按标点预览准星信息浮窗（显示方块/实体名称、红石实时参数与取消提示）。 */
    private static void drawPreviewHud(GuiGraphicsExtractor graphics, Minecraft minecraft,
                                       int width, int height, int guiScale) {
        if (!PingPreviewState.isPreviewing()) {
            return;
        }
        PingPreviewState.refreshInRenderFrame(minecraft);
        PingRaycast.Target target = PingPreviewState.currentTarget();
        Font font = minecraft.font;
        float centerX = width * 0.5f;
        float topY = height * 0.5f + 16.0f;
        int backdrop = ColorSettings.pingMarkerPreviewBackdrop();

        graphics.nextStratum();

        if (target == null) {
            drawCompactPillLabel(graphics, font, "无有效目标（对准方块或实体）", centerX, topY,
                    guiScale, ColorSettings.pingMarkerName(), backdrop);
            drawCompactPillLabel(graphics, font, "松开标点 · 右键 / Esc 取消", centerX,
                    topY + font.lineHeight + 4.0f, guiScale, ColorSettings.pingMarkerPreviewHint(), backdrop);
            return;
        }

        double dist = 0.0d;
        if (minecraft.getCameraEntity() != null) {
            Vec3 eye = minecraft.getCameraEntity().getEyePosition(1.0f);
            dist = eye.distanceTo(new Vec3(target.x(), target.y(), target.z()));
        }
        String distText = dist < 10.0d
                ? String.format(Locale.ROOT, "%.1f %s", dist, distanceUnit)
                : Math.round(dist) + " " + distanceUnit;

        String titleLine;
        String extraLine = "";
        int accentColor = ColorSettings.pingKindColor(target.kind());

        if (target.isBlock()) {
            BlockState state = minecraft.level.getBlockState(target.blockPos());
            String blockName = state.getBlock().getName().getString();
            MultiBlockResolver.ResolvedBlock resolved = MultiBlockResolver.resolve(
                    minecraft.level, target.blockPos(), state);
            if (resolved != null && resolved.multiBlock()) {
                blockName = blockName + " (复合)";
            }
            RedstoneBlockAnalyzer.RedstoneInfo redstone = RedstoneBlockAnalyzer.analyze(state);
            if (redstone.redstone()) {
                accentColor = ColorSettings.redstoneColor(redstone.active());
                extraLine = redstone.summary();
            }
            titleLine = blockName + " · " + distText;
        } else {
            String entityName = target.entityName() == null || target.entityName().isBlank()
                    ? "实体"
                    : target.entityName();
            titleLine = entityName + " · " + distText;
        }

        drawCompactPillLabel(graphics, font, titleLine, centerX, topY, guiScale, accentColor, backdrop);
        topY += font.lineHeight + 4.0f;
        if (!extraLine.isEmpty()) {
            drawCompactPillLabel(graphics, font, extraLine, centerX, topY, guiScale,
                    ColorSettings.pingMarkerText(), backdrop);
            topY += font.lineHeight + 4.0f;
        }
        drawCompactPillLabel(graphics, font, "松开确认 · 右键 / Esc 取消", centerX, topY,
                guiScale, ColorSettings.pingMarkerMuted(), backdrop);
    }

    private static String buildPrimaryLabel(Marker marker, boolean showDistance) {
        String distanceText = showDistance ? labelFor(marker.pingId, marker.distance).text : "";
        String entityName = marker.targetName == null ? "" : marker.targetName.trim();
        if (!entityName.isEmpty()) {
            String shortName = entityName.length() > 22 ? entityName.substring(0, 21) + "…" : entityName;
            return distanceText.isEmpty() ? shortName : shortName + " · " + distanceText;
        }
        return distanceText;
    }

    /** 使用 Matrix3x2f 缩放平滑绘制 64x64 抗锯齿贴图（保持纹理自身的高采样清晰度）。 */
    private static void drawTexturedCentered(GuiGraphicsExtractor graphics, Identifier texture,
                                             float centerX, float centerY, float size, int argbColor) {
        if (size <= 0.5f || (argbColor >>> 24) == 0) {
            return;
        }
        var pose = graphics.pose();
        pose.pushMatrix();
        try {
            pose.translate(centerX - size * 0.5f, centerY - size * 0.5f);
            float factor = size / 64.0f;
            pose.scale(factor, factor);
            graphics.blit(RenderPipelines.GUI_TEXTURED, texture,
                    0, 0, 0.0f, 0.0f,
                    64, 64, 64, 64, 64, 64,
                    argbColor);
        } finally {
            pose.popMatrix();
        }
    }

    private static void drawCompactPillLabel(GuiGraphicsExtractor graphics, Font font, String text,
                                             float centerX, float topY, int guiScale,
                                             int color, int backdrop) {
        if (text == null || text.isEmpty()) {
            return;
        }
        int textWidth = font.width(text);
        float alignedX = centerX - textWidth * 0.5f;
        float alignedY = topY;
        var pose = graphics.pose();
        pose.pushMatrix();
        try {
            pose.translate(alignedX, alignedY);
            int right = textWidth + 3;
            int bottom = font.lineHeight;
            // 像素微圆角胶囊底衬（上下收 1px），与文本同处局部坐标系确保同步平移不抖动
            graphics.fill(-2, -1, right - 1, 0, backdrop);
            graphics.fill(-3, 0, right, bottom, backdrop);
            graphics.fill(-2, bottom, right - 1, bottom + 1, backdrop);
            graphics.text(font, text, 0, 0, color, false);
        } finally {
            pose.popMatrix();
        }
    }

    /** 前 260ms 弹性弹出曲线（0.45 → 1.12 → 1.0）。 */
    private static float popInScale(long ageMs) {
        if (ageMs <= 0L) {
            return 0.45f;
        }
        if (ageMs >= POP_IN_MS) {
            return 1.0f;
        }
        float t = ageMs / (float) POP_IN_MS;
        // 简化的 easeOutBack
        float s = 1.70158f;
        float u = t - 1.0f;
        float back = 1.0f + (s + 1.0f) * u * u * u + s * u * u;
        return 0.45f + 0.55f * back;
    }

    // ==================== 屏幕外边缘指示 ====================

    private static void drawEdgeIndicators(GuiGraphicsExtractor graphics, Font font, int count,
                                           PingSettings config, int guiScale) {
        EdgeIndicator.prepare(graphics.guiWidth(), graphics.guiHeight(), guiScale);
        float[] coordinates = new float[count];
        int[] sides = new int[count];
        for (int i = 0; i < count; i++) {
            EdgeItem item = EDGE_POOL.get(i);
            coordinates[i] = item.coordinate;
            sides[i] = item.side;
        }
        int[] slots = EdgeIndicatorMath.assignSlots(coordinates, sides,
                PingSettings.UI.EDGE_INDICATOR_SIZE + 12f);

        for (int i = 0; i < count; i++) {
            EdgeItem item = EDGE_POOL.get(i);
            int color = WorldProjector.withAlpha(item.color, item.alpha);
            int textColor = ColorValue.multiplyAlpha(ColorSettings.pingEdgeText(), item.alpha);
            String distance = config.isShowDistance()
                    ? labelFor(item.pingId, item.distance).text
                    : null;
            EdgeIndicator.draw(graphics, font, item.directionX, item.directionY,
                    color, distance, textColor, slots[i], item.icon, item.alpha);
        }
    }

    private static float edgeCoordinate(float angle, int width, int height) {
        float margin = EdgeIndicator.marginFor(width, height);
        float[] edge = EdgeIndicatorMath.rectIntersection(angle, margin, margin,
                Math.max(margin + 1, width - margin), Math.max(margin + 1, height - margin));
        int side = EdgeIndicatorMath.sideOf(angle);
        return (side == EdgeIndicatorMath.SIDE_LEFT || side == EdgeIndicatorMath.SIDE_RIGHT)
                ? edge[1]
                : edge[0];
    }

    // ==================== 工具 ====================

    private static Marker marker(int index) {
        while (MARKER_POOL.size() <= index) {
            MARKER_POOL.add(new Marker());
        }
        return MARKER_POOL.get(index);
    }

    private static EdgeItem edge(int index) {
        while (EDGE_POOL.size() <= index) {
            EDGE_POOL.add(new EdgeItem());
        }
        return EDGE_POOL.get(index);
    }

    private static String resolveBlockDisplayName(ClientLevel level, BlockPos pos, BlockState state) {
        if (state == null || state.isAir()) {
            return "";
        }
        String blockName = state.getBlock().getName().getString();
        String base = blockName == null ? "" : blockName.trim();
        if (level != null && pos != null && level.getBlockEntity(pos) instanceof Nameable nameable
                && nameable.hasCustomName() && nameable.getCustomName() != null) {
            String custom = nameable.getCustomName().getString();
            if (custom != null && !custom.isBlank() && !custom.trim().equals(base)) {
                return base.isEmpty() ? custom.trim() : base + " (" + custom.trim() + ")";
            }
        }
        return base;
    }

    private static float clampScale(float scale) {
        return Math.max(MIN_SCALE, Math.min(MAX_SCALE, scale));
    }

    /** 距离文字（<10 格保留 1 位小数，>=10 格取整，更干净不冗长；避免 10.0 临界缓存键碰撞）。 */
    private static DistanceLabel labelFor(String pingId, double distance) {
        DistanceLabel label = LABEL_CACHE.get(pingId);
        if (label == null) {
            label = new DistanceLabel();
            LABEL_CACHE.put(pingId, label);
        }
        long roundedTenths = Math.round(Math.max(0.0d, distance) * 10.0d);
        int bucket;
        if (roundedTenths < 100L) {
            bucket = (int) roundedTenths;
        } else {
            long roundedWhole = Math.round(distance);
            bucket = 10_000 + (int) Math.min(Integer.MAX_VALUE - 10_000L, roundedWhole);
        }
        if (bucket != label.bucket) {
            label.bucket = bucket;
            String value = roundedTenths < 100L
                    ? String.format(Locale.ROOT, "%.1f", roundedTenths / 10.0d)
                    : String.valueOf(bucket - 10_000);
            label.text = value + " " + distanceUnit;
        }
        return label;
    }

    private static void trimLabelCache(int aliveCount) {
        if (LABEL_CACHE.size() > Math.max(64, aliveCount * 2)) {
            LABEL_CACHE.clear();
        }
        if (SEEN_LIVE_POS.size() > Math.max(128, aliveCount * 3)) {
            SEEN_LIVE_POS.clear();
        }
    }

    /** 资源或语言重载时清空文字与单位缓存。 */
    public static void invalidateCaches() {
        distanceUnit = null;
        LABEL_CACHE.clear();
        SEEN_LIVE_POS.clear();
        lastRenderedLevel = null;
        PingHighlightTracker.invalidate();
        WorldHighlightRenderer.invalidate();
    }
}
