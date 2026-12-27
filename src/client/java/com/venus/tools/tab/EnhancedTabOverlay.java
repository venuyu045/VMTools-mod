package com.venus.tools.tab;

import com.mojang.blaze3d.platform.InputConstants;
import com.venus.tools.ToolsClient;
import com.venus.tools.common.config.CommonSettings;
import com.venus.tools.common.config.PingSettings;
import com.venus.tools.common.config.TabPrefixMode;
import com.venus.tools.common.config.ToolsConfig;
import com.venus.tools.common.config.UiTheme;
import com.venus.tools.common.gui.BlockThemeAssets;
import com.venus.tools.common.gui.BlockThemeRenderer;
import com.venus.tools.common.gui.ThemePalette;
import com.venus.tools.common.gui.VanillaStyle;
import com.venus.tools.common.gui.component.ToastWidget;
import com.venus.tools.presence.PlayerPresence;
import com.venus.tools.presence.PresenceService;
import com.venus.tools.waypoint.TeleportService;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.Scoreboard;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * 重构增强 Tab 玩家列表（#3）：
 * <ul>
 *   <li>对接网站后端 {@code /api/bluemap/players}，分区展示真实玩家与假人 / Bot；</li>
 *   <li>清晰标注 {@code [在线]} / {@code [挂机]} / {@code [BOT]} 状态徽标与延迟；</li>
 *   <li>支持按住 Tab 右键解锁鼠标，点击玩家行快捷 {@code /tpa <玩家名>} 传送或一键屏蔽/解除标点。</li>
 * </ul>
 */
public final class EnhancedTabOverlay {

    private static final int ROW_H = 18;
    private static final int ROW_GAP = 2;
    private static final int ROW_STEP = ROW_H + ROW_GAP;
    private static final int SECTION_HEADER_H = 15;
    private static final int HEADER_H = 22;
    private static final int FOOTER_H = 16;
    private static final int PANEL_PAD = 8;

    private static final int COLOR_ONLINE = 0xFF34D399;
    private static final int COLOR_AFK = 0xFFFBBF24;
    private static final int COLOR_BOT = 0xFFC4B5FD;
    private static final int COLOR_TEXT_BRIGHT = 0xFFFFFFFF;
    private static final int COLOR_TEXT_AFK = 0xFFD6DEE8;
    private static final int COLOR_TEXT_SUB = 0xFFB8C4D4;
    private static final int COLOR_HUD_BG_TOP = 0xEA141820;
    private static final int COLOR_HUD_BG_BOT = 0xEA0E1117;
    private static final int COLOR_HUD_HEADER_TOP = 0xF21B212D;
    private static final int COLOR_HUD_HEADER_BOT = 0xF2151A24;

    /** 从服务器显示名（如 {@code [main][理想乡]Venus_Yu}）解析出的服标、组织与干净玩家名。 */
    public record ParsedTabName(
            String fullDisplay,
            String cleanName,
            String serverTag,
            String orgTag,
            List<String> tags
    ) {
        public boolean hasTags() {
            return tags != null && !tags.isEmpty();
        }
    }

    private static final class ButtonHitbox {
        int x;
        int y;
        int w;
        int h;
        Runnable action;

        void set(int x, int y, int w, int h, Runnable action) {
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
            this.action = action;
        }

        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    /** 按 UUID 缓存的玩家显示条目与格式化文案，避免每帧分配 Component 与重排字符串。 */
    private static final class CachedPlayerEntry {
        final Object cacheKey;
        UUID uuid;
        String name = "";
        PlayerInfo rawInfo;
        PlayerPresence presence = PlayerPresence.UNKNOWN;
        Component displayName = Component.empty();
        String displayPlain = "";
        String cleanName = "";
        String serverTag = "";
        String orgTag = "";
        List<String> prefixTags = List.of();
        String ownerSuffix = "";
        String compactNameText = "";
        String fullNameText = "";
        int latencyMs = Integer.MIN_VALUE;
        String latencyText = "?";
        long afkMinuteBucket = Long.MIN_VALUE;
        String afkBadge = "●";
        int clippedMaxW = -1;
        boolean clippedShowFull = false;
        String clippedDisplay = "";
        String clippedSource = "";
        long lastDisplayCheckMs = 0L;
        int seenStamp = 0;

        // 复用交互动作闭包，避免交互模式下每帧 new Lambda
        ToolsConfig boundCfg;
        PingSettings boundPing;
        final Runnable tpAction = () -> {
            if (boundCfg != null && !name.isEmpty()) {
                triggerTeleport(boundCfg, name);
            }
        };
        final Runnable muteAction = () -> {
            if (boundCfg != null && boundPing != null && !name.isEmpty()) {
                toggleMute(boundCfg, boundPing, new EntryModel(uuid, name, displayName, latencyMs, rawInfo, presence));
            }
        };
        final Runnable detailAction;

        CachedPlayerEntry(Object cacheKey) {
            this.cacheKey = cacheKey;
            this.detailAction = () -> toggleDetailSelection(this.cacheKey);
        }

        void bindActions(ToolsConfig cfg, PingSettings ping) {
            this.boundCfg = cfg;
            this.boundPing = ping;
        }

        void rebuildDerivedNames() {
            ParsedTabName parsed = parseTabDisplayName(displayPlain, name);
            this.cleanName = parsed.cleanName();
            this.serverTag = parsed.serverTag();
            this.orgTag = parsed.orgTag();
            this.prefixTags = parsed.tags();
            String baseFull = parsed.fullDisplay().isEmpty() ? name : parsed.fullDisplay();
            this.compactNameText = this.cleanName + ownerSuffix;
            this.fullNameText = baseFull + ownerSuffix;
            this.clippedMaxW = -1;
        }

        void updateLatency(int ms) {
            if (this.latencyMs != ms) {
                this.latencyMs = ms;
                this.latencyText = ms >= 0 ? (ms + "ms") : "?";
            }
        }

        String afkBadge(long nowMs) {
            if (presence != null && presence.bot()) {
                return "[BOT]";
            }
            if (presence != null && presence.afk()) {
                Long since = presence.afkSinceMs();
                long bucket = (since != null && since > 0L && nowMs > since)
                        ? (nowMs - since) / 60_000L
                        : -1L;
                if (this.afkMinuteBucket != bucket || this.afkBadge == null) {
                    this.afkMinuteBucket = bucket;
                    String dur = bucket >= 0L ? presence.formatAfkDuration(nowMs) : "";
                    this.afkBadge = dur.isEmpty() ? "[挂机]" : "[挂机 " + dur + "]";
                }
                return this.afkBadge;
            }
            return "●";
        }

        String clippedName(Font font, int maxW, boolean showFull) {
            String src = showFull ? fullNameText : compactNameText;
            if (clippedMaxW != maxW || clippedShowFull != showFull || !src.equals(clippedSource)) {
                clippedMaxW = maxW;
                clippedShowFull = showFull;
                clippedSource = src;
                clippedDisplay = trimText(font, src, maxW);
            }
            return clippedDisplay;
        }
    }

    /** 可测试的玩家分类与排序模型。 */
    public record EntryModel(
            UUID uuid,
            String name,
            Component displayName,
            int latencyMs,
            PlayerInfo rawInfo,
            PlayerPresence presence
    ) {
        public boolean isBot() {
            return presence != null && presence.bot();
        }

        public boolean isAfk() {
            return presence != null && presence.afk();
        }
    }

    public record ClassifiedLists(List<EntryModel> humans, List<EntryModel> bots) {
    }

    private sealed interface DisplayItem permits SectionBanner, PlayerRow {
    }

    private record SectionBanner(String title, int badgeColor) implements DisplayItem {
    }

    private record PlayerRow(CachedPlayerEntry cached) implements DisplayItem {
    }

    private static final long DISPLAY_REFRESH_INTERVAL_MS = 400L;
    private static final List<ButtonHitbox> HITBOX_POOL = new ArrayList<>();
    private static int hitboxCount = 0;
    private static final List<ButtonHitbox> RIGHT_HITBOX_POOL = new ArrayList<>();
    private static int rightHitboxCount = 0;

    private static final Map<Object, CachedPlayerEntry> ENTRY_CACHE = new HashMap<>();
    private static final List<CachedPlayerEntry> ORDERED_ENTRIES = new ArrayList<>();
    private static final List<EntryModel> SCRATCH_MODELS = new ArrayList<>();
    private static final List<DisplayItem> CACHED_ITEMS = new ArrayList<>();
    private static int renderPassStamp = 0;

    private static long cachedPresenceVersion = -1L;
    private static boolean cachedGroupBots = true;
    private static boolean cachedShowAfk = true;
    private static int cachedTotalPlayers = 0;
    private static int cachedHumanCount = 0;
    private static int cachedBotCount = 0;
    private static int cachedAfkCount = 0;
    private static String cachedSummary = "";

    private static String cachedHintTemplate = "";
    private static boolean cachedHintInteractive = false;
    private static TabPrefixMode cachedHintPrefixMode = TabPrefixMode.RIGHT_CLICK_DETAIL;
    private static int cachedHintScrollPct = -1;
    private static int cachedHintMaxW = -1;
    private static String cachedTrimmedHint = "";

    private static Object selectedDetailKey = null;
    private static CachedPlayerEntry hoveredRowEntry = null;
    private static int scrollOffset = 0;
    private static int maxScrollOffset = 0;

    private EnhancedTabOverlay() {
    }

    public static void resetInteraction() {
        hitboxCount = 0;
        rightHitboxCount = 0;
        selectedDetailKey = null;
        hoveredRowEntry = null;
        scrollOffset = 0;
        maxScrollOffset = 0;
    }

    /** 断开连接或资源重载时清空玩家显示缓存，避免跨服残留。 */
    public static void invalidateCaches() {
        resetInteraction();
        ENTRY_CACHE.clear();
        ORDERED_ENTRIES.clear();
        SCRATCH_MODELS.clear();
        CACHED_ITEMS.clear();
        cachedPresenceVersion = -1L;
        cachedSummary = "";
        cachedTrimmedHint = "";
        cachedHintMaxW = -1;
    }

    public static void handleScroll(double verticalOffset) {
        if (maxScrollOffset <= 0) {
            scrollOffset = 0;
            return;
        }
        int stepRows = verticalOffset == 0 ? 0 : (int) Math.copySign(Math.max(1, Math.round(Math.abs(verticalOffset))) * 2, verticalOffset);
        int delta = stepRows * ROW_STEP;
        scrollOffset = Math.max(0, Math.min(maxScrollOffset, scrollOffset - delta));
    }

    public static boolean handleMouseClick(Minecraft mc, double mouseX, double mouseY, int button) {
        if (button == InputConstants.MOUSE_BUTTON_LEFT) {
            for (int i = hitboxCount - 1; i >= 0; i--) {
                ButtonHitbox box = HITBOX_POOL.get(i);
                if (box.contains(mouseX, mouseY)) {
                    if (box.action != null) {
                        box.action.run();
                    }
                    return true;
                }
            }
            return false;
        }
        if (button == InputConstants.MOUSE_BUTTON_RIGHT) {
            for (int i = rightHitboxCount - 1; i >= 0; i--) {
                ButtonHitbox box = RIGHT_HITBOX_POOL.get(i);
                if (box.contains(mouseX, mouseY)) {
                    if (box.action != null) {
                        box.action.run();
                    }
                    return true;
                }
            }
            if (selectedDetailKey != null) {
                selectedDetailKey = null;
                return true;
            }
            return false;
        }
        return false;
    }

    private static void toggleDetailSelection(Object cacheKey) {
        if (Objects.equals(selectedDetailKey, cacheKey)) {
            selectedDetailKey = null;
        } else {
            selectedDetailKey = cacheKey;
        }
    }

    private static int activeClipTop = 0;
    private static int activeClipBottom = Integer.MAX_VALUE;

    private static void addHitbox(int x, int y, int w, int h, Runnable action) {
        int cy0 = Math.max(y, activeClipTop);
        int cy1 = Math.min(y + h, activeClipBottom);
        if (cy1 <= cy0 || w <= 0) {
            return;
        }
        while (HITBOX_POOL.size() <= hitboxCount) {
            HITBOX_POOL.add(new ButtonHitbox());
        }
        HITBOX_POOL.get(hitboxCount++).set(x, cy0, w, cy1 - cy0, action);
    }

    private static void addRightHitbox(int x, int y, int w, int h, Runnable action) {
        while (RIGHT_HITBOX_POOL.size() <= rightHitboxCount) {
            RIGHT_HITBOX_POOL.add(new ButtonHitbox());
        }
        RIGHT_HITBOX_POOL.get(rightHitboxCount++).set(x, y, w, h, action);
    }

    // ==================== 纯逻辑（便于单测） ====================

    /**
     * 解析服务器 Tab 玩家名中的前缀标签（例如 {@code [main][理想乡]Venus_Yu}）。
     *
     * <p>支持任意数量的连续 {@code [...]} 前缀（允许中间带空格或 {@code §} 样式代码），
     * 依次抽取为服务器标签与组织标签，剩余主体作为列表展示用的干净玩家名。
     */
    public static ParsedTabName parseTabDisplayName(String rawDisplay, String profileName) {
        String safeProfile = profileName == null ? "" : profileName.trim();
        String stripped = stripFormattingCodes(rawDisplay).trim();
        if (stripped.isEmpty()) {
            return new ParsedTabName(safeProfile, safeProfile, "", "", List.of());
        }

        List<String> tags = new ArrayList<>(3);
        int idx = 0;
        int len = stripped.length();
        while (idx < len) {
            while (idx < len && Character.isWhitespace(stripped.charAt(idx))) {
                idx++;
            }
            if (idx >= len || stripped.charAt(idx) != '[') {
                break;
            }
            int close = stripped.indexOf(']', idx + 1);
            if (close < 0) {
                break;
            }
            String tag = stripped.substring(idx + 1, close).trim();
            if (!tag.isEmpty()) {
                tags.add(tag);
            }
            idx = close + 1;
        }

        String remainder = idx < len ? stripped.substring(idx).trim() : "";
        String cleanName = remainder.isEmpty() ? safeProfile : remainder;
        String serverTag = tags.size() >= 1 ? tags.get(0) : "";
        String orgTag = tags.size() >= 2 ? tags.get(1) : "";
        return new ParsedTabName(stripped, cleanName, serverTag, orgTag, List.copyOf(tags));
    }

    private static String stripFormattingCodes(String input) {
        if (input == null || input.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(input.length());
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            if (c == '§' && i + 1 < input.length()) {
                i++;
                continue;
            }
            sb.append(c);
        }
        return sb.toString();
    }

    /** 根据模板生成快捷传送命令（默认 {@code /tpa {player}}）。 */
    public static String formatQuickTeleportCommand(String template, String playerName) {
        String tpl = (template == null || template.isBlank()) ? "/tpa {player}" : template.trim();
        String target = playerName == null ? "" : playerName.trim();
        if (target.isEmpty()) {
            return "";
        }
        if (tpl.contains("{player}")) {
            return tpl.replace("{player}", target);
        }
        return tpl + " " + target;
    }

    /** 将玩家按 真实玩家 / Bot 分组并排序（活跃优先于挂机，再按名称字典序）。 */
    public static ClassifiedLists classifyAndSort(List<EntryModel> entries, boolean groupBots) {
        if (entries == null || entries.isEmpty()) {
            return new ClassifiedLists(List.of(), List.of());
        }
        Comparator<EntryModel> cmp = Comparator
                .comparing((EntryModel e) -> e.isBot() ? 1 : 0)
                .thenComparing(e -> e.isAfk() ? 1 : 0)
                .thenComparing(e -> e.name() == null ? "" : e.name(), String.CASE_INSENSITIVE_ORDER);

        if (!groupBots) {
            List<EntryModel> all = new ArrayList<>(entries);
            all.sort(cmp);
            return new ClassifiedLists(all, List.of());
        }
        List<EntryModel> humans = new ArrayList<>();
        List<EntryModel> bots = new ArrayList<>();
        for (EntryModel entry : entries) {
            if (entry.isBot()) {
                bots.add(entry);
            } else {
                humans.add(entry);
            }
        }
        humans.sort(cmp);
        bots.sort(cmp);
        return new ClassifiedLists(humans, bots);
    }

    // ==================== HUD 绘制 ====================

    /**
     * 绘制增强 Tab 列表。
     *
     * @return {@code true} 表示已接管渲染；{@code false} 表示功能关闭，继续走原版。
     */
    public static boolean render(PlayerTabOverlay vanillaOverlay,
                                 GuiGraphicsExtractor graphics,
                                 int screenWidth,
                                 Scoreboard scoreboard,
                                 Objective objective,
                                 Component serverHeader,
                                 Component serverFooter) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null || mc.player == null || graphics == null) {
            return false;
        }
        ToolsClient client = ToolsClient.getInstance();
        ToolsConfig cfg = client == null ? null : client.getConfig();
        if (cfg == null) {
            return false;
        }
        CommonSettings common = cfg.getCommon();
        if (!common.isEnhancedTabEnabled()) {
            return false;
        }

        ClientPacketListener connection = mc.getConnection();
        if (connection == null) {
            return false;
        }

        hitboxCount = 0;
        rightHitboxCount = 0;
        hoveredRowEntry = null;
        PresenceService presenceService = PresenceService.getInstance();
        presenceService.onTabViewed();

        long nowMs = System.currentTimeMillis();
        boolean groupBots = common.isTabGroupBots();
        boolean showAfk = common.isTabShowAfkStatus();
        TabPrefixMode prefixMode = common.getTabPrefixMode();
        syncCachedDisplayList(vanillaOverlay, connection, presenceService, groupBots, showAfk, nowMs);

        List<DisplayItem> items = CACHED_ITEMS;

        int screenH = graphics.guiHeight();
        boolean interactive = TabInteractionState.isInteractive();
        boolean showFullInline = interactive && prefixMode == TabPrefixMode.RIGHT_CLICK_DETAIL;
        int maxCols = screenWidth >= 580 && items.size() > 12 ? 2 : 1;
        int colW = interactive ? (showFullInline ? 292 : 254) : 208;
        if (maxCols == 2 && colW * 2 + 24 > screenWidth - 20) {
            maxCols = 1;
        }

        CachedPlayerEntry detailEntry = (interactive && prefixMode == TabPrefixMode.RIGHT_CLICK_DETAIL
                && selectedDetailKey != null) ? ENTRY_CACHE.get(selectedDetailKey) : null;
        if (detailEntry == null) {
            selectedDetailKey = null;
        }
        int detailBoxH = detailEntry != null ? 44 : 0;

        int panelW = Math.min(screenWidth - 16, maxCols * colW + (maxCols - 1) * 6 + PANEL_PAD * 2);
        int innerColW = (panelW - PANEL_PAD * 2 - (maxCols - 1) * 6) / maxCols;

        int totalRowsHeight = computeTotalHeight(items, maxCols);
        int maxBodyH = Math.max(70, screenH - 72 - HEADER_H - FOOTER_H - detailBoxH);
        int bodyH = Math.min(maxBodyH, Math.max(ROW_H + 8, totalRowsHeight));
        maxScrollOffset = Math.max(0, totalRowsHeight - bodyH);
        scrollOffset = Math.max(0, Math.min(maxScrollOffset, scrollOffset));

        int panelH = HEADER_H + bodyH + detailBoxH + FOOTER_H + 6;
        int panelX = (screenWidth - panelW) / 2;
        int panelY = Math.max(10, Math.min(28, (screenH - panelH) / 4));

        ThemePalette palette = VanillaStyle.palette();
        BlockThemeAssets.BlockThemeStyle s = BlockThemeRenderer.style();
        Font font = mc.font;

        double mouseX = interactive && mc.mouseHandler != null
                ? mc.mouseHandler.getScaledXPos(mc.getWindow()) : -1;
        double mouseY = interactive && mc.mouseHandler != null
                ? mc.mouseHandler.getScaledYPos(mc.getWindow()) : -1;

        drawTabPanel(graphics, palette, panelX, panelY, panelW, panelH);

        // 顶部统计栏
        drawHudText(graphics, font, cachedSummary, panelX + PANEL_PAD, panelY + 7, s.tabHeaderTitle());

        String modeTag = interactive ? "已展开 · 右键关闭" : "右键展开";
        int modeColor = interactive ? s.tabHeaderActive() : s.tabHeaderSub();
        int modeW = font.width(modeTag);
        drawHudText(graphics, font, modeTag, panelX + panelW - PANEL_PAD - modeW, panelY + 7, modeColor);

        // 内容区
        int bodyX = panelX + PANEL_PAD;
        int bodyY = panelY + HEADER_H + 3;
        int bodyBottom = bodyY + bodyH;
        BlockThemeRenderer.drawSheetPanel(graphics, bodyX - 2, bodyY - 1,
                panelW - PANEL_PAD * 2 + 4, bodyH + 2, 0.98f);
        activeClipTop = bodyY;
        activeClipBottom = bodyBottom;
        graphics.enableScissor(panelX + 2, bodyY, panelX + panelW - 2, bodyBottom);
        try {
            renderItems(mc, graphics, font, palette, cfg, items, maxCols,
                    bodyX, bodyY, bodyBottom, innerColW, interactive, showFullInline, showAfk, mouseX, mouseY, nowMs);
        } finally {
            graphics.disableScissor();
            activeClipTop = 0;
            activeClipBottom = Integer.MAX_VALUE;
        }
        // 可滚动时绘制极简滚动条，方便判断长列表位置
        if (maxScrollOffset > 0 && bodyH > 16) {
            int barX = panelX + panelW - 4;
            int trackY = bodyY + 2;
            int trackH = bodyH - 4;
            int thumbH = Math.min(trackH, Math.max(10, trackH * trackH / (trackH + maxScrollOffset)));
            int thumbY = trackY + (trackH - thumbH) * scrollOffset / maxScrollOffset;
            graphics.fill(barX, trackY, barX + 2, trackY + trackH, s.sheetDivider());
            graphics.fill(barX, thumbY, barX + 2, thumbY + thumbH, s.sheetAccent());
        }

        // 详情面板（仅在 RIGHT_CLICK_DETAIL 模式且左键选中玩家行时显示）
        if (detailEntry != null) {
            int detailY = bodyBottom + 2;
            drawDetailCard(graphics, font, palette, panelX + PANEL_PAD, detailY, panelW - PANEL_PAD * 2, detailBoxH - 4,
                    detailEntry, nowMs);
        }

        // 底部提示栏
        int footerY = panelY + panelH - FOOTER_H;
        graphics.fill(panelX + 6, footerY, panelX + panelW - 6, footerY + 1, s.headerDividerLight());
        String tpCmd = cfg.getWaypoint().getQuickTeleportCommand();
        int scrollPct = (maxScrollOffset > 0 && interactive)
                ? Math.round(scrollOffset * 100f / maxScrollOffset) : -1;
        int hintMaxW = panelW - PANEL_PAD * 2;
        String trimmedHint = resolveTrimmedHint(font, interactive, prefixMode, tpCmd, scrollPct, hintMaxW);
        drawCenteredHudText(graphics, font, trimmedHint, panelX + panelW / 2, footerY + 4, s.tabHeaderSub());

        // 悬停方案：在列表外绘制悬浮提示，展示所在服务器与组织
        if (interactive && prefixMode == TabPrefixMode.HOVER_TOOLTIP && hoveredRowEntry != null) {
            drawHoverTooltip(graphics, font, palette, screenWidth, screenH,
                    (int) Math.round(mouseX), (int) Math.round(mouseY), hoveredRowEntry, nowMs);
        }

        // 若有服务器自定义 Header / Footer（如小游戏计分板提示），在 Tab 底部淡雅附加（带半透明衬底保证亮天空可读）
        if (serverFooter != null && !serverFooter.getString().isBlank() && panelY + panelH + 14 < screenH) {
            int fw = font.width(serverFooter) + 12;
            int fx = (screenWidth - fw) / 2;
            int fy = panelY + panelH + 3;
            graphics.fill(fx, fy - 1, fx + fw, fy + font.lineHeight + 2, 0x990C1018);
            drawCenteredHudText(graphics, font, serverFooter, screenWidth / 2, fy + 1, 0xF0FFFFFF);
        }

        return true;
    }

    private static void renderItems(Minecraft mc,
                                    GuiGraphicsExtractor graphics,
                                    Font font,
                                    ThemePalette palette,
                                    ToolsConfig cfg,
                                    List<DisplayItem> items,
                                    int cols,
                                    int bodyX,
                                    int bodyY,
                                    int bodyBottom,
                                    int colW,
                                    boolean interactive,
                                    boolean showFullInline,
                                    boolean showAfkStatus,
                                    double mouseX,
                                    double mouseY,
                                    long nowMs) {
        UUID selfUuid = mc.player != null ? mc.player.getUUID() : null;
        PingSettings pingSettings = cfg.getPing();

        if (cols == 1) {
            int y = bodyY - scrollOffset;
            for (int i = 0; i < items.size(); i++) {
                DisplayItem item = items.get(i);
                int itemH = item instanceof SectionBanner ? SECTION_HEADER_H : ROW_STEP;
                if (y + itemH >= bodyY && y <= bodyBottom) {
                    if (item instanceof SectionBanner banner) {
                        drawSectionBanner(graphics, font, bodyX, y, colW, banner);
                    } else if (item instanceof PlayerRow row) {
                        drawPlayerRow(graphics, font, palette, cfg, pingSettings, selfUuid, nowMs,
                                bodyX, y, colW, row.cached(), interactive, showFullInline, showAfkStatus,
                                mouseX, mouseY);
                    }
                }
                y += itemH;
            }
            return;
        }

        // 双栏模式：分组标题横跨整行，玩家行按两列平铺
        int fullW = colW * 2 + 6;
        int yCursor = bodyY - scrollOffset;
        int colIdx = 0;
        for (int i = 0; i < items.size(); i++) {
            DisplayItem item = items.get(i);
            if (item instanceof SectionBanner banner) {
                if (colIdx > 0) {
                    yCursor += ROW_STEP;
                    colIdx = 0;
                }
                if (yCursor + SECTION_HEADER_H >= bodyY && yCursor <= bodyBottom) {
                    drawSectionBanner(graphics, font, bodyX, yCursor, fullW, banner);
                }
                yCursor += SECTION_HEADER_H;
            } else if (item instanceof PlayerRow row) {
                int rx = bodyX + colIdx * (colW + 6);
                if (yCursor + ROW_H >= bodyY && yCursor <= bodyBottom) {
                    drawPlayerRow(graphics, font, palette, cfg, pingSettings, selfUuid, nowMs,
                            rx, yCursor, colW, row.cached(), interactive, showFullInline, showAfkStatus,
                            mouseX, mouseY);
                }
                colIdx++;
                if (colIdx >= cols) {
                    colIdx = 0;
                    yCursor += ROW_STEP;
                }
            }
        }
    }

    private static int computeTotalHeight(List<DisplayItem> items, int cols) {
        if (cols == 1) {
            int h = 0;
            for (DisplayItem item : items) {
                h += item instanceof SectionBanner ? SECTION_HEADER_H : ROW_STEP;
            }
            return h;
        }
        int h = 0;
        int colIdx = 0;
        for (DisplayItem item : items) {
            if (item instanceof SectionBanner) {
                if (colIdx > 0) {
                    h += ROW_STEP;
                    colIdx = 0;
                }
                h += SECTION_HEADER_H;
            } else {
                colIdx++;
                if (colIdx >= cols) {
                    colIdx = 0;
                    h += ROW_STEP;
                }
            }
        }
        if (colIdx > 0) {
            h += ROW_STEP;
        }
        return h;
    }

    private static void drawSectionBanner(GuiGraphicsExtractor graphics,
                                          Font font,
                                          int x, int y, int w,
                                          SectionBanner banner) {
        BlockThemeAssets.BlockThemeStyle s = BlockThemeRenderer.style();
        int barColor = banner.badgeColor() == COLOR_BOT
                ? (s.sheetTextShadow() ? 0xFFA78BFA : 0xFF6D28D9)
                : s.sheetAccent();
        graphics.fill(x, y + 2, x + 2, y + SECTION_HEADER_H - 3, barColor);
        VanillaStyle.drawSlotText(graphics, font, banner.title(), x + 6, y + 3, s.sheetText());
        int lineStart = x + 10 + font.width(banner.title());
        if (lineStart < x + w - 4) {
            graphics.fill(lineStart, y + SECTION_HEADER_H / 2, x + w - 2, y + SECTION_HEADER_H / 2 + 1, s.sheetDivider());
        }
    }

    private static void drawPlayerRow(GuiGraphicsExtractor graphics,
                                      Font font,
                                      ThemePalette palette,
                                      ToolsConfig cfg,
                                      PingSettings pingSettings,
                                      UUID selfUuid,
                                      long nowMs,
                                      int x, int y, int w,
                                      CachedPlayerEntry cached,
                                      boolean interactive,
                                      boolean showFullInline,
                                      boolean showAfkStatus,
                                      double mouseX,
                                      double mouseY) {
        BlockThemeAssets.BlockThemeStyle s = BlockThemeRenderer.style();
        boolean darkSheet = s.sheetTextShadow();
        boolean isBot = cached.presence != null && cached.presence.bot();
        boolean isAfk = cached.presence != null && cached.presence.afk();
        boolean hovered = interactive
                && mouseY >= activeClipTop && mouseY < activeClipBottom
                && mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + ROW_H;
        boolean selected = interactive && Objects.equals(selectedDetailKey, cached.cacheKey);
        if (hovered) {
            hoveredRowEntry = cached;
        }
        int botCol = darkSheet ? 0xFFA78BFA : 0xFF6D28D9;
        int afkCol = darkSheet ? 0xFFFBBF24 : 0xFFB45309;
        int onCol = darkSheet ? 0xFF34D399 : 0xFF15803D;
        int indicator = isBot ? botCol : (isAfk ? afkCol : onCol);
        if (selected) {
            graphics.fill(x + 1, y + 1, x + w - 1, y + ROW_H - 1, s.listHighlightBg());
            graphics.fill(x + 2, y + 3, x + 4, y + ROW_H - 3, indicator);
        } else if (hovered) {
            graphics.fill(x + 1, y + 1, x + w - 1, y + ROW_H - 1, s.listHoverBg());
            graphics.fill(x + 2, y + 3, x + 4, y + ROW_H - 3, indicator);
        } else {
            graphics.fill(x + 1, y + 1, x + w - 1, y + ROW_H - 1, darkSheet ? 0x16FFFFFF : 0x128A6234);
        }
        if (showFullInline) {
            // 先注册整行左键详情命中区，后续按钮（传送/屏蔽）后注册会优先命中
            addHitbox(x, y, w, ROW_H, cached.detailAction);
        }

        // 1. 头像
        int curX = x + 6;
        if (cached.rawInfo != null && cached.rawInfo.getSkin() != null) {
            PlayerFaceExtractor.extractRenderState(graphics, cached.rawInfo.getSkin(), curX, y + 4, 10, -1);
            curX += 13;
        }

        // 2. 状态徽标（按分钟桶缓存挂机时长字符串）
        if (showAfkStatus) {
            String badge = cached.afkBadge(nowMs);
            VanillaStyle.drawSlotText(graphics, font, badge, curX, y + 5, indicator);
            curX += font.width(badge) + 4;
        }

        // 3. 右侧固定区域：操作按钮（交互模式） + 延迟 ms
        int rightEdge = x + w - 4;
        boolean isSelf = selfUuid != null && selfUuid.equals(cached.uuid);

        if (interactive && !isSelf && !cached.name.isEmpty()) {
            cached.bindActions(cfg, pingSettings);
            boolean muted = pingSettings.isPlayerMuted(cached.uuid, cached.name);
            String muteLabel = muted ? "已屏蔽" : "屏蔽";
            int muteW = Math.max(28, font.width(muteLabel) + 8);
            int muteX = rightEdge - muteW;
            int btnY = y + 2;
            int btnH = ROW_H - 4;
            boolean inClipY = mouseY >= activeClipTop && mouseY < activeClipBottom;
            boolean muteHover = inClipY && mouseX >= muteX && mouseX < muteX + muteW && mouseY >= btnY && mouseY < btnY + btnH;
            drawMiniButton(graphics, font, palette, muteX, btnY, muteW, btnH, muteLabel, muteHover, muted);
            addHitbox(muteX, btnY, muteW, btnH, cached.muteAction);
            rightEdge = muteX - 3;

            String tpLabel = "传送";
            int tpW = Math.max(26, font.width(tpLabel) + 8);
            int tpX = rightEdge - tpW;
            boolean tpHover = inClipY && mouseX >= tpX && mouseX < tpX + tpW && mouseY >= btnY && mouseY < btnY + btnH;
            drawMiniButton(graphics, font, palette, tpX, btnY, tpW, btnH, tpLabel, tpHover, false);
            addHitbox(tpX, btnY, tpW, btnH, cached.tpAction);
            rightEdge = tpX - 4;
        }

        int ms = cached.latencyMs;
        String pingText = cached.latencyText;
        int badCol = darkSheet ? 0xFFFB7185 : 0xFFB91C1C;
        int pingColor = ms < 0 ? s.sheetMuted()
                : (ms < 100 ? onCol : (ms < 220 ? afkCol : badCol));
        int pingW = font.width(pingText);
        VanillaStyle.drawSlotText(graphics, font, pingText, rightEdge - pingW, y + 5, pingColor);
        rightEdge -= pingW + 5;

        // 4. 玩家名字
        int nameMaxW = Math.max(20, rightEdge - curX);
        String shown = cached.clippedName(font, nameMaxW, showFullInline);
        int nameColor = isAfk ? s.tabAfkNameColor() : s.sheetText();
        VanillaStyle.drawSlotText(graphics, font, shown, curX, y + 5, nameColor);
    }

    private static void drawMiniButton(GuiGraphicsExtractor graphics,
                                       Font font,
                                       ThemePalette palette,
                                       int x, int y, int w, int h,
                                       String text,
                                       boolean hovered,
                                       boolean dangerActive) {
        BlockThemeAssets.BlockThemeStyle s = BlockThemeRenderer.style();
        BlockThemeRenderer.drawButton(graphics, x, y, w, h, hovered, false, dangerActive, true, null, 1.0f);
        drawCenteredHudText(graphics, font, text, x + w / 2, y + (h - font.lineHeight) / 2,
                dangerActive ? 0xFFFFFFFF : s.tabHeaderTitle());
    }

    private static void drawTabPanel(GuiGraphicsExtractor graphics, ThemePalette palette,
                                     int x, int y, int w, int h) {
        BlockThemeAssets.BlockThemeStyle s = BlockThemeRenderer.style();
        BlockThemeRenderer.drawPanel(graphics, x, y, w, h, 0.96f);
        BlockThemeRenderer.drawSurface(graphics, x + 2, y + 2, w - 4, HEADER_H - 1,
                palette.headerBgTop(), palette.headerBgBottom(), 0.98f);
        graphics.fill(x + 6, y + 4, x + 8, y + HEADER_H - 4, s.headerAccentBar());
        graphics.fill(x + 2, y + HEADER_H, x + w - 2, y + HEADER_H + 1, s.headerDividerDark());
        graphics.fill(x + 2, y + HEADER_H + 1, x + w - 2, y + HEADER_H + 2, s.headerDividerLight());
        BlockThemeRenderer.drawCorners(graphics, x, y, w, h, 1.0f);
    }

    private static void drawDetailCard(GuiGraphicsExtractor graphics,
                                       Font font,
                                       ThemePalette palette,
                                       int x, int y, int w, int h,
                                       CachedPlayerEntry entry,
                                       long nowMs) {
        BlockThemeAssets.BlockThemeStyle s = BlockThemeRenderer.style();
        BlockThemeRenderer.drawSheetPanel(graphics, x, y, w, h, 0.98f);
        graphics.outline(x + 1, y + 1, Math.max(2, w - 2), Math.max(2, h - 2), s.tabActiveBorder());
        String fullTitle = entry.fullNameText.isEmpty() ? entry.name : entry.fullNameText;
        String serverLabel = entry.serverTag.isEmpty() ? "未标注" : entry.serverTag;
        String orgLabel = entry.orgTag.isEmpty() ? "未标注" : entry.orgTag;
        String statusText = entry.presence != null && entry.presence.bot()
                ? ("假人" + (entry.presence.botOwner().isEmpty() ? "" : " · 主人: " + entry.presence.botOwner()))
                : (entry.presence != null && entry.presence.afk() ? entry.afkBadge(nowMs) : "在线");

        String line1 = trimText(font, "完整名: " + fullTitle + "   (MCID: " + entry.name + ")", w - 16);
        String line2 = trimText(font, "服务器: " + serverLabel + "  ·  组织: " + orgLabel
                + "  ·  状态: " + statusText + "  ·  延迟: " + entry.latencyText, w - 16);
        VanillaStyle.drawSlotText(graphics, font, line1, x + 8, y + 7, s.sheetText());
        VanillaStyle.drawSlotText(graphics, font, line2, x + 8, y + 21, s.sheetMuted());
    }

    private static void drawHoverTooltip(GuiGraphicsExtractor graphics,
                                         Font font,
                                         ThemePalette palette,
                                         int screenW, int screenH,
                                         int mx, int my,
                                         CachedPlayerEntry entry,
                                         long nowMs) {
        List<String> lines = new ArrayList<>(4);
        lines.add("玩家: " + (entry.cleanName.isEmpty() ? entry.name : entry.cleanName));
        lines.add("所在服务器: " + (entry.serverTag.isEmpty() ? "未标注" : entry.serverTag));
        lines.add("所在组织: " + (entry.orgTag.isEmpty() ? "未标注" : entry.orgTag));
        if (!entry.fullNameText.isEmpty() && !entry.fullNameText.equals(entry.cleanName)) {
            lines.add("完整显示: " + entry.fullNameText);
        } else if (entry.presence != null && entry.presence.bot() && !entry.presence.botOwner().isEmpty()) {
            lines.add("Bot 归属: " + entry.presence.botOwner());
        } else if (entry.presence != null && entry.presence.afk()) {
            lines.add("状态: " + entry.afkBadge(nowMs));
        }

        int maxLineW = 0;
        for (String line : lines) {
            maxLineW = Math.max(maxLineW, font.width(line));
        }
        int boxW = Math.min(screenW - 12, maxLineW + 14);
        int boxH = lines.size() * (font.lineHeight + 2) + 8;
        int bx = Math.max(4, Math.min(screenW - boxW - 4, mx + 12));
        int by = Math.max(4, Math.min(screenH - boxH - 4, my + 12));

        graphics.nextStratum();
        BlockThemeAssets.BlockThemeStyle s = BlockThemeRenderer.style();
        BlockThemeRenderer.drawPanel(graphics, bx, by, boxW, boxH, 0.98f);
        int ty = by + 5;
        for (int i = 0; i < lines.size(); i++) {
            int color = i == 0 ? s.tabHeaderTitle() : (i <= 2 ? s.headerAccentBar() : s.tabHeaderSub());
            drawHudText(graphics, font, trimText(font, lines.get(i), boxW - 12), bx + 7, ty, color);
            ty += font.lineHeight + 2;
        }
    }

    private static void drawHudText(GuiGraphicsExtractor graphics, Font font, String text, int x, int y, int color) {
        if (text == null || text.isEmpty()) {
            return;
        }
        graphics.text(font, text, x, y, color, true);
    }

    private static void drawCenteredHudText(GuiGraphicsExtractor graphics, Font font, String text,
                                            int centerX, int y, int color) {
        if (text == null || text.isEmpty()) {
            return;
        }
        graphics.text(font, text, centerX - font.width(text) / 2, y, color, true);
    }

    private static void drawCenteredHudText(GuiGraphicsExtractor graphics, Font font, Component text,
                                            int centerX, int y, int color) {
        if (text == null) {
            return;
        }
        graphics.text(font, text, centerX - font.width(text) / 2, y, color, true);
    }

    private static void triggerTeleport(ToolsConfig cfg, String playerName) {
        String cmd = formatQuickTeleportCommand(cfg.getWaypoint().getQuickTeleportCommand(), playerName);
        if (cmd.isEmpty()) {
            return;
        }
        if (TeleportService.sendCommand(cmd)) {
            ToastWidget.showInfo("已发送: " + (cmd.startsWith("/") ? cmd : "/" + cmd));
        } else {
            ToastWidget.showError("发送传送命令失败");
        }
    }

    private static void toggleMute(ToolsConfig cfg, PingSettings ping, EntryModel entry) {
        if (ping.isPlayerMuted(entry.uuid(), entry.name())) {
            boolean removed = false;
            if (entry.uuid() != null) {
                removed = ping.unmutePlayer(entry.uuid().toString());
            }
            if (!removed) {
                ping.unmutePlayer(entry.name());
            }
            ToastWidget.showSuccess("已解除标点屏蔽: " + entry.name());
        } else {
            ping.mutePlayer(entry.uuid(), entry.name());
            ToastWidget.showWarning("已屏蔽标点: " + entry.name());
        }
        cfg.save();
    }

    private static void syncCachedDisplayList(PlayerTabOverlay vanillaOverlay,
                                              ClientPacketListener connection,
                                              PresenceService presenceService,
                                              boolean groupBots,
                                              boolean showAfk,
                                              long nowMs) {
        long presenceVersion = presenceService.snapshotVersion();
        boolean structureChanged = presenceVersion != cachedPresenceVersion
                || groupBots != cachedGroupBots
                || showAfk != cachedShowAfk;

        int stamp = ++renderPassStamp;
        Collection<PlayerInfo> listed = connection.getListedOnlinePlayers();
        int seenIndex = 0;

        for (PlayerInfo info : listed) {
            if (info == null || info.getProfile() == null) {
                continue;
            }
            UUID uuid = info.getProfile().id();
            String name = info.getProfile().name();
            if (name == null || name.isBlank()) {
                continue;
            }
            Object key = uuid != null ? uuid : name;
            CachedPlayerEntry cached = ENTRY_CACHE.get(key);
            if (cached == null) {
                cached = new CachedPlayerEntry(key);
                ENTRY_CACHE.put(key, cached);
                structureChanged = true;
            }
            cached.seenStamp = stamp;
            cached.uuid = uuid;
            cached.updateLatency(info.getLatency());

            boolean infoChanged = cached.rawInfo != info || !name.equals(cached.name);
            cached.rawInfo = info;

            if (infoChanged || nowMs - cached.lastDisplayCheckMs >= DISPLAY_REFRESH_INTERVAL_MS) {
                cached.lastDisplayCheckMs = nowMs;
                Component nextDisplay = vanillaOverlay != null
                        ? vanillaOverlay.getNameForDisplay(info)
                        : Component.literal(name);
                if (!Objects.equals(nextDisplay, cached.displayName) || !name.equals(cached.name)) {
                    cached.name = name;
                    cached.displayName = nextDisplay;
                    cached.displayPlain = nextDisplay != null ? nextDisplay.getString() : name;
                    cached.rebuildDerivedNames();
                    structureChanged = true;
                }
            }

            PlayerPresence nextPresence = showAfk
                    ? presenceService.getPresence(uuid, name)
                    : PlayerPresence.UNKNOWN;
            if (!Objects.equals(cached.presence, nextPresence)) {
                cached.presence = nextPresence;
                cached.ownerSuffix = (nextPresence.bot() && !nextPresence.botOwner().isEmpty())
                        ? " (" + nextPresence.botOwner() + ")"
                        : "";
                cached.rebuildDerivedNames();
                cached.afkMinuteBucket = Long.MIN_VALUE;
                structureChanged = true;
            }

            if (!structureChanged) {
                if (seenIndex >= ORDERED_ENTRIES.size() || ORDERED_ENTRIES.get(seenIndex) != cached) {
                    structureChanged = true;
                }
            }
            seenIndex++;
        }

        if (seenIndex != ORDERED_ENTRIES.size()) {
            structureChanged = true;
        }
        if (!structureChanged) {
            return;
        }

        // 清理已下线玩家缓存
        ENTRY_CACHE.values().removeIf(e -> e.seenStamp != stamp);
        ORDERED_ENTRIES.clear();
        SCRATCH_MODELS.clear();

        int bots = 0;
        int afks = 0;
        for (PlayerInfo info : listed) {
            if (info == null || info.getProfile() == null) {
                continue;
            }
            UUID uuid = info.getProfile().id();
            String name = info.getProfile().name();
            if (name == null || name.isBlank()) {
                continue;
            }
            Object key = uuid != null ? uuid : name;
            CachedPlayerEntry cached = ENTRY_CACHE.get(key);
            if (cached == null) {
                continue;
            }
            ORDERED_ENTRIES.add(cached);
            SCRATCH_MODELS.add(new EntryModel(
                    cached.uuid, cached.name, cached.displayName, cached.latencyMs, cached.rawInfo, cached.presence));
            if (cached.presence.bot()) {
                bots++;
            } else if (cached.presence.afk()) {
                afks++;
            }
        }

        ClassifiedLists classified = classifyAndSort(SCRATCH_MODELS, groupBots);
        CACHED_ITEMS.clear();
        if (!groupBots) {
            CACHED_ITEMS.add(new SectionBanner("在线列表 (" + classified.humans().size() + ")", COLOR_ONLINE));
            for (EntryModel e : classified.humans()) {
                CachedPlayerEntry c = ENTRY_CACHE.get(e.uuid() != null ? e.uuid() : e.name());
                if (c != null) {
                    CACHED_ITEMS.add(new PlayerRow(c));
                }
            }
        } else {
            if (!classified.humans().isEmpty()) {
                CACHED_ITEMS.add(new SectionBanner("玩家 (" + classified.humans().size() + ")", COLOR_ONLINE));
                for (EntryModel e : classified.humans()) {
                    CachedPlayerEntry c = ENTRY_CACHE.get(e.uuid() != null ? e.uuid() : e.name());
                    if (c != null) {
                        CACHED_ITEMS.add(new PlayerRow(c));
                    }
                }
            }
            if (!classified.bots().isEmpty()) {
                CACHED_ITEMS.add(new SectionBanner("假人 (" + classified.bots().size() + ")", COLOR_BOT));
                for (EntryModel e : classified.bots()) {
                    CachedPlayerEntry c = ENTRY_CACHE.get(e.uuid() != null ? e.uuid() : e.name());
                    if (c != null) {
                        CACHED_ITEMS.add(new PlayerRow(c));
                    }
                }
            }
        }

        cachedPresenceVersion = presenceVersion;
        cachedGroupBots = groupBots;
        cachedShowAfk = showAfk;
        cachedTotalPlayers = ORDERED_ENTRIES.size();
        cachedBotCount = bots;
        cachedAfkCount = afks;
        cachedHumanCount = cachedTotalPlayers - bots;
        cachedSummary = String.format("在线 %d  ·  玩家 %d  ·  Bot %d  ·  挂机 %d",
                cachedTotalPlayers, cachedHumanCount, cachedBotCount, cachedAfkCount);
    }

    private static String resolveTrimmedHint(Font font,
                                           boolean interactive,
                                           TabPrefixMode prefixMode,
                                           String tpCmd,
                                           int scrollPct,
                                           int hintMaxW) {
        String cmdKey = tpCmd == null ? "" : tpCmd;
        if (cachedHintInteractive == interactive
                && cachedHintPrefixMode == prefixMode
                && cachedHintScrollPct == scrollPct
                && cachedHintMaxW == hintMaxW
                && cmdKey.equals(cachedHintTemplate)
                && !cachedTrimmedHint.isEmpty()) {
            return cachedTrimmedHint;
        }
        String hint;
        if (interactive) {
            hint = prefixMode == TabPrefixMode.HOVER_TOOLTIP
                    ? "悬停看服标与组织 · 左键[传送](" + cmdKey + ") · 滚轮翻页 · 再次右键关闭"
                    : "左键玩家行看详情 · 左键[传送](" + cmdKey + ") · 滚轮翻页 · 再次右键关闭";
        } else {
            hint = prefixMode == TabPrefixMode.HOVER_TOOLTIP
                    ? "按住 Tab 时按鼠标右键展开固定，松开 Tab 仍保持开启"
                    : "按住 Tab 时按鼠标右键展开固定，松开 Tab 仍可查看详情与操作";
        }
        if (scrollPct >= 0 && interactive) {
            hint += " (" + scrollPct + "%)";
        }
        cachedHintInteractive = interactive;
        cachedHintPrefixMode = prefixMode;
        cachedHintTemplate = cmdKey;
        cachedHintScrollPct = scrollPct;
        cachedHintMaxW = hintMaxW;
        cachedTrimmedHint = trimText(font, hint, hintMaxW);
        return cachedTrimmedHint;
    }

    private static String trimText(Font font, String text, int maxW) {
        if (text == null || maxW <= 0) {
            return "";
        }
        if (font.width(text) <= maxW) {
            return text;
        }
        String ell = "…";
        int ellW = font.width(ell);
        if (maxW <= ellW) {
            return font.plainSubstrByWidth(text, maxW);
        }
        return font.plainSubstrByWidth(text, maxW - ellW) + ell;
    }
}
