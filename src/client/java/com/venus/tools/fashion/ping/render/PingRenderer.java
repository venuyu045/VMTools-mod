package com.venus.tools.fashion.ping.render;

import com.venus.tools.ToolsClient;
import com.venus.tools.common.config.PingSettings;
import com.venus.tools.fashion.ping.PingService;
import com.venus.tools.fashion.ping.core.ClientContext;
import com.venus.tools.fashion.ping.core.PingData;
import com.venus.tools.fashion.ping.core.PingStore;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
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
    /** 文字胶囊底衬色（深半透明）。 */
    private static final int LABEL_BACKDROP = 0x8C0D1017;
    /** 实体徽章磨砂底衬色。 */
    private static final int BADGE_BG_COLOR = 0xDC131720;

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

        PingStore store = PingService.getInstance().relay().store();
        long now = store.now();
        List<PingData> pings = store.snapshot(dimension, now);
        diagLastSnapshotCount = pings.size();
        if (pings.isEmpty()) {
            diagLastDrawnMarkers = 0;
            diagLastDrawnEdges = 0;
            diagLastState = "EMPTY_STORE";
            return;
        }

        if (distanceUnit == null) {
            distanceUnit = Component.translatable("vmfashion.ping.hud.distance.unit").getString();
        }

        int guiScale = Math.max(1, minecraft.getWindow().getGuiScale());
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
                marker.color = ping.kind().color();
                marker.targetName = ping.targetName();
                marker.playerName = ping.playerName();
                marker.own = own;
                marker.icon = resolvedIcon;
            } else if (config.isShowEdgeIndicator()) {
                float directionX = projected.edgeDirectionX(width);
                float directionY = projected.edgeDirectionY(height);
                EdgeItem item = edge(edgeCount++);
                item.pingId = ping.id();
                item.directionX = directionX;
                item.directionY = directionY;
                item.angle = EdgeIndicatorMath.angleOf(directionX, directionY);
                item.side = EdgeIndicatorMath.sideOf(item.angle);
                item.color = ping.kind().color();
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
            drawEdgeIndicators(graphics, font, edgeCount, config, guiScale);
        }
        trimLabelCache(pings.size());
    }

    // ==================== 屏幕内标记 ====================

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
        for (int i = end - 1; i >= 0; i--) {
            drawMarker(graphics, font, MARKER_POOL.get(i), config, showNames, guiScale);
            graphics.nextStratum();
        }
    }

    private static void drawMarker(GuiGraphicsExtractor graphics, Font font, Marker marker,
                                   PingSettings config, boolean showNames, int guiScale) {
        float popScale = popInScale(marker.ageMs);
        float totalScale = marker.scale * popScale;
        boolean hasEntityIcon = marker.icon != null && !marker.icon.isEmpty();

        float baseSize = hasEntityIcon ? BASE_BADGE_SIZE : BASE_DOT_SIZE;
        float iconDrawSize = baseSize * totalScale;
        // 统一把标点基准锚点对齐到物理像素网格，图标、头像与文字胶囊共享同源位置，避免相对跳动撕裂
        float anchorX = snapToPhysicalPixel(marker.screenX, guiScale);
        float anchorY = snapToPhysicalPixel(marker.screenY, guiScale);
        // 锚尖在 64x64 贴图的底部（~56/64），把锚点对齐在目标坐标正上方
        float centerX = anchorX;
        float anchorOffsetY = iconDrawSize * 0.42f;
        float centerY = anchorY - anchorOffsetY;

        // 1. 脉冲波纹（新建前 520ms）
        if (marker.ageMs >= 0 && marker.ageMs < PULSE_MS) {
            float progress = marker.ageMs / (float) PULSE_MS;
            float easeOut = 1.0f - (1.0f - progress) * (1.0f - progress);
            float pulseSize = iconDrawSize * (0.95f + easeOut * 1.45f);
            float pulseAlpha = marker.alpha * (1.0f - easeOut) * 0.85f;
            if (pulseAlpha > 0.02f) {
                drawTexturedCentered(graphics, TEX_PIN_RING, centerX, centerY, pulseSize,
                        WorldProjector.withAlpha(marker.color, pulseAlpha));
            }
        }

        // 2. 标点主体：实体徽章 vs 纯位置定位针
        if (hasEntityIcon) {
            int bgTint = WorldProjector.withAlpha(BADGE_BG_COLOR, marker.alpha);
            int borderTint = WorldProjector.withAlpha(marker.color, marker.alpha);
            drawTexturedCentered(graphics, TEX_BADGE_BG, centerX, centerY, iconDrawSize, bgTint);
            drawTexturedCentered(graphics, TEX_BADGE_BORDER, centerX, centerY, iconDrawSize, borderTint);
            // 隔离物品/头像与边框层，避免 GuiRenderState 在微移时重排遮挡顺序
            graphics.nextStratum();
            // 贴图里的方框中心略偏上（y = 27.5/64 ≈ -0.07h），使实体图标居中于框内
            float innerCenterY = centerY - iconDrawSize * 0.07f;
            float innerIconSize = iconDrawSize * 0.56f;
            EntityIconResolver.draw(graphics, marker.icon, centerX, innerCenterY, innerIconSize, marker.alpha);
        } else {
            int dotTint = WorldProjector.withAlpha(marker.color, marker.alpha);
            int coreTint = WorldProjector.withAlpha(0xFFFFFFFF, marker.alpha * 0.92f);
            drawTexturedCentered(graphics, TEX_PIN_DOT, centerX, centerY, iconDrawSize, dotTint);
            drawTexturedCentered(graphics, TEX_PIN_CORE, centerX, centerY, iconDrawSize, coreTint);
        }

        // 3. 下方紧凑文字标签：实体名 + 距离（物理像素对齐平移，消除整数像素跳变闪烁）
        String primaryLine = buildPrimaryLabel(marker, config.isShowDistance());
        boolean hasNameLine = showNames && !marker.own && marker.playerName != null && !marker.playerName.isEmpty();
        if ((primaryLine != null && !primaryLine.isEmpty()) || hasNameLine) {
            graphics.nextStratum();
            float labelTopY = anchorY + 3.0f;
            int textColor = WorldProjector.withAlpha(0xFFF4F6FA, marker.alpha);
            int backdrop = WorldProjector.withAlpha(LABEL_BACKDROP, marker.alpha);

            if (primaryLine != null && !primaryLine.isEmpty()) {
                drawCompactPillLabel(graphics, font, primaryLine, centerX, labelTopY, guiScale, textColor, backdrop);
                labelTopY += font.lineHeight + 3.0f;
            }
            if (hasNameLine) {
                drawCompactPillLabel(graphics, font, marker.playerName, centerX, labelTopY, guiScale,
                        WorldProjector.withAlpha(0xFFB8C0CC, marker.alpha), backdrop);
            }
        }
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
        float alignedX = snapToPhysicalPixel(centerX - textWidth * 0.5f, guiScale);
        float alignedY = snapToPhysicalPixel(topY, guiScale);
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
            int textColor = WorldProjector.withAlpha(0xFFF4F6FA, item.alpha);
            String distance = config.isShowDistance()
                    ? labelFor(item.pingId, item.distance).text
                    : null;
            EdgeIndicator.draw(graphics, font, item.directionX, item.directionY,
                    color, distance, textColor, slots[i], item.icon, item.alpha);
            graphics.nextStratum();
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

    private static float clampScale(float scale) {
        return Math.max(MIN_SCALE, Math.min(MAX_SCALE, scale));
    }

    private static float snapToPhysicalPixel(float value, int guiScale) {
        int safeScale = Math.max(1, guiScale);
        return Math.round(value * safeScale) / (float) safeScale;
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
        String value;
        if (roundedTenths < 100L) {
            bucket = (int) roundedTenths;
            value = String.format(Locale.ROOT, "%.1f", roundedTenths / 10.0d);
        } else {
            long roundedWhole = Math.round(distance);
            bucket = 10_000 + (int) Math.min(Integer.MAX_VALUE - 10_000L, roundedWhole);
            value = String.valueOf(roundedWhole);
        }
        if (bucket != label.bucket) {
            label.bucket = bucket;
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
    }
}
