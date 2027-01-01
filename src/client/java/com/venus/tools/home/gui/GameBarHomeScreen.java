package com.venus.tools.home.gui;

import com.mojang.blaze3d.platform.InputConstants;
import com.venus.tools.ToolsClient;
import com.venus.tools.blocksearch.BlockSearchService;
import com.venus.tools.blocksearch.gui.BlockSearchScreen;
import com.venus.tools.common.config.ConfigEntry;
import com.venus.tools.common.config.TechnicalSettings;
import com.venus.tools.common.config.ToolsConfig;
import com.venus.tools.common.config.UiTheme;
import com.venus.tools.common.gui.BlockThemeAssets;
import com.venus.tools.common.gui.BlockThemeRenderer;
import com.venus.tools.common.gui.KeymapMemoryScreen;
import com.venus.tools.common.gui.ThemePalette;
import com.venus.tools.common.gui.UnifiedConfigScreen;
import com.venus.tools.common.gui.VanillaStyle;
import com.venus.tools.common.gui.component.ToastWidget;
import com.venus.tools.common.keybind.ToolsKeyMappings;
import com.venus.tools.containerdebug.ContainerDebugService;
import com.venus.tools.containerdebug.ContainerDebugState;
import com.venus.tools.containerdebug.gui.ContainerDebugScreen;
import com.venus.tools.emote.EmoteService;
import com.venus.tools.escape.AutoEscapeConfig;
import com.venus.tools.escape.AutoEscapeManager;
import com.venus.tools.escape.HealthMonitorConfig;
import com.venus.tools.escape.HealthMonitorManager;
import com.venus.tools.escape.gui.AutoEscapeScreen;
import com.venus.tools.fashion.cosmetic.CosmeticRegistry;
import com.venus.tools.fashion.cosmetic.LocalLoadout;
import com.venus.tools.fashion.gui.WardrobeScreen;
import com.venus.tools.home.GameBarLayoutConfig;
import com.venus.tools.home.GameBarWidgetDef;
import com.venus.tools.home.GameBarWindowState;
import com.venus.tools.markzone.CoopRoomService;
import com.venus.tools.markzone.MarkZoneRuntime;
import com.venus.tools.markzone.gui.MarkZoneScreen;
import com.venus.tools.technical.CustomCommandBind;
import com.venus.tools.technical.TechnicalAssistService;
import com.venus.tools.technical.gui.CustomCommandsScreen;
import com.venus.tools.technical.gui.TechnicalAssistScreen;
import com.venus.tools.warehouse.WarehouseHighlightStore;
import com.venus.tools.warehouse.gui.WarehouseSearchScreen;
import com.venus.tools.waypoint.TeleportService;
import com.venus.tools.waypoint.Waypoint;
import com.venus.tools.waypoint.WaypointColor;
import com.venus.tools.waypoint.WaypointGroup;
import com.venus.tools.waypoint.WaypointManager;
import com.venus.tools.waypoint.gui.EditWaypointScreen;
import com.venus.tools.waypoint.gui.WaypointScreen;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Xbox Game Bar 风格 VMTools 浮动工作台主页（v5.28.0）。
 *
 * <p>完整适配「橡木 / 深板岩」双套方块材质主题，丝滑 1:1 拖动与缩放（仅松手时可选网格吸附），
 * 支持顶栏「收藏区 / 更多区」分区、路径点多分组同时展示与单项星标收藏、以及生电辅助等小窗口按尺寸自动展开。
 */
public final class GameBarHomeScreen extends Screen {

    private static final int LEFT_BUTTON = 1;
    private static final int RIGHT_BUTTON = 3;

    private static final int TOP_BAR_Y = 6;
    private static final int TOP_BAR_H = 26;
    private static final int HEADER_H = GameBarLayoutConfig.DEFAULT_HEADER_H;
    private static final int EDGE_TOL = 4;
    private static final int CORNER_SIZE = 10;
    private static final double DRAG_DEADZONE = 3.0;
    private static final float[] OPACITY_PRESETS = {0.74f, 0.84f, 0.90f, 0.96f, 1.00f};
    private static final DateTimeFormatter CLOCK_FMT = DateTimeFormatter.ofPattern("HH:mm");

    private record HitRect(int x, int y, int w, int h, Runnable action, String tooltip) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private record TopItem(int x, int y, int w, int h, String id, String label, boolean isWidget,
                           boolean active, boolean favorite, Runnable action, Runnable rightAction) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private final Screen parent;
    private final GameBarLayoutConfig layout;

    private boolean editMode = false;
    private boolean showPicker = false;
    private int pickerScroll = 0;
    private int pickerMaxScroll = 0;
    private int pickerX;
    private int pickerY;
    private int pickerW;
    private int pickerH;

    private int workTop;
    private int workBottom;

    // 顶栏缓存（只在脏标记或分钟变化时重建，避免每帧无谓分配）
    private int topBarX;
    private int topBarW;
    private int favDividerX = -1;
    private boolean topBarDirty = true;
    private String lastClockText = "";
    private final List<TopItem> topItems = new ArrayList<>();
    private final List<HitRect> dockButtons = new ArrayList<>();
    private final List<HitRect> pickerButtons = new ArrayList<>();

    // 每个浮窗内的滚轮偏移与每帧生成的交互热区
    private final Map<String, Integer> windowScrolls = new HashMap<>();
    private final Map<String, Integer> windowMaxScrolls = new HashMap<>();
    private final Map<String, List<HitRect>> windowHits = new HashMap<>();

    // 丝滑拖动与缩放状态（拖动中 1:1 跟随，开启吸附时仅在松手对齐）
    private GameBarWindowState pressedWindow = null;
    private boolean headerPressed = false;
    private boolean draggingWindow = false;
    private GameBarLayoutConfig.ResizeEdge resizingEdge = GameBarLayoutConfig.ResizeEdge.NONE;
    private double pressX;
    private double pressY;
    private int startWinX;
    private int startWinY;
    private int startWinW;
    private int startWinH;
    private boolean layoutDirty = false;

    public GameBarHomeScreen() {
        this(null);
    }

    public GameBarHomeScreen(Screen parent) {
        super(Component.literal("VMTools 主页"));
        this.parent = parent;
        this.layout = GameBarLayoutConfig.load();
    }

    public static void open(Screen parent) {
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        if (mc != null && mc.gui != null) {
            mc.gui.setScreen(new GameBarHomeScreen(parent));
        }
    }

    @Override
    protected void init() {
        // 返回主页时从磁盘同步最新收藏分组，并自动把每个收藏分组展开为独立并行小窗
        GameBarLayoutConfig disk = GameBarLayoutConfig.load();
        this.layout.favoriteGroupIds.clear();
        this.layout.favoriteGroupIds.addAll(disk.favoriteGroupIds);

        this.workTop = TOP_BAR_Y + TOP_BAR_H + 6;
        this.workBottom = this.height - (editMode ? 38 : 16);

        boolean initialized = layout.ensureBuiltInsInitialized(this.width, this.height, workTop, workBottom);
        boolean syncedGroups = layout.syncFavoriteGroupWindows(buildGroupItemCounts(), this.width, this.height, workTop, workBottom);
        layout.clampAll(this.width, workTop, workBottom, HEADER_H);
        if (initialized || syncedGroups) {
            layoutDirty = true;
            saveLayoutIfDirty();
        }
        topBarDirty = true;
        rebuildTopBarIfNeeded();
        if (showPicker) {
            layoutPicker();
        }
    }

    @Override
    public void onClose() {
        saveLayoutIfDirty();
        if (this.minecraft != null) {
            this.minecraft.gui.setScreen(parent);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private void saveLayoutIfDirty() {
        if (layoutDirty) {
            layoutDirty = false;
            layout.save();
        }
    }

    // ==================== 顶栏与组件库布局计算（带脏标记缓存） ====================

    private void rebuildTopBarIfNeeded() {
        String clockText = LocalTime.now().format(CLOCK_FMT);
        if (!topBarDirty && clockText.equals(lastClockText)) {
            return;
        }
        lastClockText = clockText;
        topBarDirty = false;

        topItems.clear();
        favDividerX = -1;
        int pad = 6;
        int gap = 3;
        int itemH = 18;
        int iy = TOP_BAR_Y + (TOP_BAR_H - itemH) / 2;

        UiTheme theme = VanillaStyle.currentTheme();
        String themeLabel = theme == UiTheme.OAK_WOOD ? "橡木" : "深板岩";

        int homeW = 44;
        int clockW = this.font.width(clockText) + 6;
        int themeBtnW = this.font.width(themeLabel) + 10;
        int pickerBtnW = 42;
        int editBtnW = editMode ? 38 : 36;
        int lockBtnW = 19;
        int gearBtnW = 19;
        int closeBtnW = 19;
        int rightFixedW = themeBtnW + gap + pickerBtnW + gap + editBtnW + gap
                + lockBtnW + gap + gearBtnW + gap + closeBtnW;
        int leftFixedW = homeW + gap + clockW + 6;
        int maxCenterW = Math.max(40, this.width - 16 - pad * 2 - leftFixedW - rightFixedW - 10);

        List<GameBarWidgetDef> favDefs = new ArrayList<>();
        List<GameBarWidgetDef> otherDefs = new ArrayList<>();
        for (GameBarWidgetDef def : GameBarWidgetDef.ALL) {
            GameBarWindowState ws = layout.windows.get(def.id());
            if (ws != null && ws.favorite) {
                favDefs.add(def);
            } else {
                otherDefs.add(def);
            }
        }

        List<GameBarWidgetDef> shownFavs = new ArrayList<>();
        List<GameBarWidgetDef> shownOthers = new ArrayList<>();
        int usedCenterW = 0;

        for (GameBarWidgetDef def : favDefs) {
            int bw = Math.max(30, this.font.width(def.shortLabel()) + 12);
            int nextW = shownFavs.isEmpty() ? bw : usedCenterW + gap + bw;
            if (nextW <= maxCenterW) {
                shownFavs.add(def);
                usedCenterW = nextW;
            }
        }

        boolean needDivider = !shownFavs.isEmpty() && !otherDefs.isEmpty();
        int dividerSpace = needDivider ? 7 : 0;
        for (GameBarWidgetDef def : otherDefs) {
            int bw = Math.max(30, this.font.width(def.shortLabel()) + 12);
            int nextW = usedCenterW + (shownOthers.isEmpty() ? dividerSpace : 0) + gap + bw;
            if (nextW <= maxCenterW) {
                if (shownOthers.isEmpty() && needDivider) {
                    usedCenterW += dividerSpace;
                }
                shownOthers.add(def);
                usedCenterW = (shownFavs.isEmpty() && shownOthers.size() == 1) ? bw : usedCenterW + gap + bw;
            }
        }

        int totalW = pad + leftFixedW + usedCenterW + (usedCenterW > 0 ? 8 : 0) + rightFixedW + pad;
        this.topBarW = Math.min(this.width - 8, totalW);
        this.topBarX = Math.max(4, (this.width - this.topBarW) / 2);

        int x = topBarX + pad;
        topItems.add(new TopItem(x, iy, homeW, itemH, "_home", "主页", false, !showPicker, false,
                () -> {
                    showPicker = false;
                    int favShown = layout.countFavorites();
                    ToastWidget.showInfo("Game Bar 主页 · 已打开 " + layout.countVisible() + " 窗 / 收藏 " + favShown + " 项");
                }, null));
        x += homeW + gap;

        topItems.add(new TopItem(x, iy, clockW, itemH, "_clock", clockText, false, false, false, null, null));
        x += clockW + 6;

        // 左侧收藏区（已加星功能固定在这里）
        for (GameBarWidgetDef def : shownFavs) {
            int bw = Math.max(30, this.font.width(def.shortLabel()) + 12);
            GameBarWindowState ws = layout.windows.get(def.id());
            boolean open = ws != null && ws.visible;
            final String wid = def.id();
            topItems.add(new TopItem(x, iy, bw, itemH, wid, def.shortLabel(), true, open, true,
                    () -> toggleWidget(wid),
                    () -> openFullScreenFor(wid)));
            x += bw + gap;
        }

        // 收藏区与普通功能区之间的竖向分隔线
        if (!shownFavs.isEmpty() && !shownOthers.isEmpty()) {
            this.favDividerX = x + 2;
            x += 7;
        }

        // 右侧普通功能区
        for (GameBarWidgetDef def : shownOthers) {
            int bw = Math.max(30, this.font.width(def.shortLabel()) + 12);
            GameBarWindowState ws = layout.windows.get(def.id());
            boolean open = ws != null && ws.visible;
            final String wid = def.id();
            topItems.add(new TopItem(x, iy, bw, itemH, wid, def.shortLabel(), true, open, false,
                    () -> toggleWidget(wid),
                    () -> openFullScreenFor(wid)));
            x += bw + gap;
        }

        // 右侧控制区紧贴 bar 右缘
        int rx = topBarX + topBarW - pad - rightFixedW;
        topItems.add(new TopItem(rx, iy, themeBtnW, itemH, "_theme", themeLabel, false, false, false,
                this::cycleTheme, null));
        rx += themeBtnW + gap;

        topItems.add(new TopItem(rx, iy, pickerBtnW, itemH, "_picker", "组件", false, showPicker, false,
                () -> {
                    showPicker = !showPicker;
                    if (showPicker) {
                        pickerScroll = 0;
                        layoutPicker();
                    }
                    topBarDirty = true;
                }, null));
        rx += pickerBtnW + gap;

        topItems.add(new TopItem(rx, iy, editBtnW, itemH, "_edit", editMode ? "完成" : "编辑", false, editMode, false,
                this::toggleEditMode, null));
        rx += editBtnW + gap;

        topItems.add(new TopItem(rx, iy, lockBtnW, itemH, "_lock", "", false, layout.locked, false,
                () -> {
                    layout.locked = !layout.locked;
                    layoutDirty = true;
                    saveLayoutIfDirty();
                    topBarDirty = true;
                    ToastWidget.showInfo(layout.locked ? "已锁定窗口位置与大小" : "已解锁，可丝滑拖动与缩放");
                }, null));
        rx += lockBtnW + gap;

        topItems.add(new TopItem(rx, iy, gearBtnW, itemH, "_settings", "", false, false, false,
                () -> openScreen(new UnifiedConfigScreen(this)), null));
        rx += gearBtnW + gap;

        topItems.add(new TopItem(rx, iy, closeBtnW, itemH, "_close", "", false, false, false,
                this::onClose, null));
    }

    private void cycleTheme() {
        ToolsConfig cfg = ToolsClient.getInstance().getConfig();
        UiTheme next = cfg.getCommon().getUiTheme().next();
        cfg.getCommon().setUiTheme(next);
        cfg.save();
        topBarDirty = true;
        ToastWidget.showInfo("已切换主题：" + (next == UiTheme.OAK_WOOD ? "橡木" : "深板岩"));
    }

    private void layoutPicker() {
        this.pickerW = Math.min(280, this.width - 16);
        this.pickerH = Math.min(this.height - TOP_BAR_Y - TOP_BAR_H - 48, 320);
        this.pickerX = Math.max(8, Math.min(this.width - pickerW - 8, topBarX + topBarW - pickerW));
        this.pickerY = TOP_BAR_Y + TOP_BAR_H + 5;
    }

    private void toggleEditMode() {
        editMode = !editMode;
        this.workBottom = this.height - (editMode ? 38 : 16);
        layout.clampAll(this.width, workTop, workBottom, HEADER_H);
        topBarDirty = true;
        if (showPicker) {
            layoutPicker();
        }
        if (!editMode) {
            saveLayoutIfDirty();
        }
    }

    private Map<String, Integer> buildGroupItemCounts() {
        Map<String, Integer> counts = new HashMap<>();
        WaypointManager wm = waypointManager();
        if (wm != null) {
            for (WaypointGroup g : wm.getGroups()) {
                counts.put(g.getId(), g.getWaypointCount());
            }
        }
        return counts;
    }

    private void toggleWidget(String id) {
        if (GameBarWidgetDef.isGroupWidget(id)) {
            String gid = GameBarWidgetDef.extractGroupId(id);
            WaypointGroup g = waypointManager().findGroup(gid);
            String gname = g != null ? g.getName() : "此分组";
            boolean nowFav = layout.toggleFavoriteGroup(gid);
            GameBarWindowState ws = layout.windows.get(id);
            if (ws != null) {
                ws.visible = nowFav;
                ws.favorite = nowFav;
            }
            layoutDirty = true;
            saveLayoutIfDirty();
            topBarDirty = true;
            ToastWidget.showInfo(nowFav
                    ? ("已固定分组「" + gname + "」为独立小窗")
                    : ("已从主页移除分组「" + gname + "」（可在路径点页重新加星）"));
            return;
        }
        GameBarWindowState ws = layout.windows.get(id);
        if (ws == null) {
            return;
        }
        if (!ws.visible) {
            ws.visible = true;
            ws.collapsed = false;
            layout.bringToFront(id);
            GameBarLayoutConfig.clampWindow(ws, this.width, workTop, workBottom,
                    GameBarWidgetDef.minWidthFor(id), GameBarWidgetDef.minHeightFor(id), HEADER_H);
        } else {
            ws.visible = false;
        }
        layoutDirty = true;
        saveLayoutIfDirty();
        topBarDirty = true;
    }

    private void toggleFavorite(String id) {
        if (GameBarWidgetDef.isGroupWidget(id)) {
            toggleWidget(id);
            return;
        }
        GameBarWindowState ws = layout.windows.get(id);
        if (ws == null) {
            return;
        }
        ws.favorite = !ws.favorite;
        layoutDirty = true;
        saveLayoutIfDirty();
        topBarDirty = true;
        GameBarWidgetDef def = GameBarWidgetDef.byId(id);
        String name = def != null ? def.title() : "小窗";
        ToastWidget.showInfo(ws.favorite
                ? ("已收藏「" + name + "」→ 置顶在顶栏左侧收藏区")
                : ("已取消收藏「" + name + "」"));
    }

    // ==================== 渲染主入口 ====================

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        ThemePalette p = VanillaStyle.palette();
        BlockThemeAssets.BlockThemeStyle s = BlockThemeRenderer.style();

        // 轻透遮罩，保留游戏世界背景
        ctx.fill(0, 0, this.width, this.height, editMode ? 0x8606080C : 0x5606080C);

        // 编辑模式下绘制对齐参考网格
        if (editMode) {
            drawAlignmentGrid(ctx, p);
        }

        // 若开启松手网格吸附且正在拖动，显示吸附目标虚框预览（本体依然 1:1 丝滑跟随！）
        if (layout.gridSnap && draggingWindow && pressedWindow != null) {
            int sx = layout.snap(pressedWindow.x);
            int sy = layout.snap(pressedWindow.y);
            int sh = pressedWindow.collapsed ? HEADER_H : pressedWindow.height;
            ctx.outline(sx, sy, pressedWindow.width, sh, VanillaStyle.withAlpha(p.accent(), 0.72f));
        }

        rebuildTopBarIfNeeded();

        // 绘制所有可见浮动小窗口（按 Z-order 从底到顶）
        windowHits.clear();
        List<GameBarWindowState> visible = layout.orderedVisibleWindows();
        GameBarWindowState topWindow = visible.isEmpty() ? null : visible.get(visible.size() - 1);
        String hoveredTooltip = null;
        for (GameBarWindowState ws : visible) {
            String tip = drawFloatingWindow(ctx, ws, ws == topWindow, mouseX, mouseY, p, s);
            if (tip != null) {
                hoveredTooltip = tip;
            }
        }

        if (visible.isEmpty()) {
            drawEmptyHint(ctx, p, s);
        }

        // 顶部 Game Bar 工具栏（永远压在最上层）
        drawTopBar(ctx, mouseX, mouseY, p, s);

        // 组件库下拉面板
        if (showPicker) {
            drawWidgetPicker(ctx, mouseX, mouseY, p, s);
        }

        // 编辑模式底部排版坞 / 普通模式极简提示
        dockButtons.clear();
        if (editMode) {
            drawEditDock(ctx, mouseX, mouseY, p, s);
        } else {
            drawStatusHint(ctx, p);
        }

        // 悬停提示
        if (hoveredTooltip != null && !hoveredTooltip.isEmpty() && !draggingWindow
                && resizingEdge == GameBarLayoutConfig.ResizeEdge.NONE) {
            drawSimpleTooltip(ctx, hoveredTooltip, mouseX, mouseY, p);
        }

        ToastWidget.render(ctx, this.width, this.height);
    }

    private void drawAlignmentGrid(GuiGraphicsExtractor ctx, ThemePalette p) {
        int step = Math.max(12, layout.snapSize * 2);
        int lineColor = VanillaStyle.withAlpha(p.accent(), 0.14f);
        for (int gx = step; gx < this.width; gx += step) {
            ctx.fill(gx, workTop, gx + 1, workBottom, lineColor);
        }
        for (int gy = workTop + step; gy < workBottom; gy += step) {
            ctx.fill(0, gy, this.width, gy + 1, lineColor);
        }
    }

    private void drawEmptyHint(GuiGraphicsExtractor ctx, ThemePalette p, BlockThemeAssets.BlockThemeStyle s) {
        int cx = this.width / 2;
        int cy = (workTop + workBottom) / 2;
        int bw = 224;
        int bh = 56;
        int bx = cx - bw / 2;
        int by = cy - bh / 2;
        ctx.fill(bx + 2, by + 3, bx + bw + 2, by + bh + 3, 0x48000000);
        BlockThemeRenderer.drawSheetPanel(ctx, bx, by, bw, bh, layout.panelOpacity);
        VanillaStyle.drawSlotCenteredText(ctx, this.font, "当前主页没有打开的小窗口", cx, by + 14, s.sheetText());
        VanillaStyle.drawSlotCenteredText(ctx, this.font, "点击顶部功能按钮或「组件」即可添加到主页", cx, by + 30, s.sheetMuted());
    }

    // ==================== 顶栏绘制（完整适配橡木 / 深板岩主题） ====================

    private void drawTopBar(GuiGraphicsExtractor ctx, int mouseX, int mouseY,
                            ThemePalette p, BlockThemeAssets.BlockThemeStyle s) {
        ctx.fill(topBarX + 2, TOP_BAR_Y + 3, topBarX + topBarW + 2, TOP_BAR_Y + TOP_BAR_H + 3, 0x58000000);
        BlockThemeRenderer.drawSurface(ctx, topBarX + 1, TOP_BAR_Y + 1, topBarW - 2, TOP_BAR_H - 2,
                p.headerBgTop(), p.headerBgBottom(), 0.96f);
        ctx.fill(topBarX + 1, TOP_BAR_Y + 1, topBarX + topBarW - 1, TOP_BAR_Y + 2, VanillaStyle.withAlpha(s.btnHi(), 0.9f));
        ctx.fill(topBarX + 1, TOP_BAR_Y + TOP_BAR_H - 2, topBarX + topBarW - 1, TOP_BAR_Y + TOP_BAR_H - 1, s.frameShade());
        ctx.outline(topBarX, TOP_BAR_Y, topBarW, TOP_BAR_H, editMode ? p.accent() : p.outerBorder());

        // 收藏区与普通功能区竖向分隔线
        if (favDividerX > 0) {
            ctx.fill(favDividerX, TOP_BAR_Y + 5, favDividerX + 1, TOP_BAR_Y + TOP_BAR_H - 5, s.headerDividerDark());
            ctx.fill(favDividerX + 1, TOP_BAR_Y + 5, favDividerX + 2, TOP_BAR_Y + TOP_BAR_H - 5, VanillaStyle.withAlpha(s.headerDividerLight(), 0.65f));
        }

        for (TopItem item : topItems) {
            if ("_clock".equals(item.id)) {
                VanillaStyle.drawCenteredText(ctx, this.font, item.label,
                        item.x + item.w / 2, item.y + (item.h - this.font.lineHeight) / 2, p.textMuted());
                ctx.fill(item.x + item.w + 2, item.y + 3, item.x + item.w + 3, item.y + item.h - 3, s.headerDividerDark());
                continue;
            }
            boolean hovered = item.contains(mouseX, mouseY);
            if ("_home".equals(item.id)) {
                BlockThemeRenderer.drawButton(ctx, item.x, item.y, item.w, item.h, hovered, true, true, null, 1.0f);
                GameBarIcons.drawHome(ctx, item.x + 5, item.y + 5, 0xFFFFFFFF);
                VanillaStyle.drawText(ctx, this.font, item.label, item.x + 15,
                        item.y + (item.h - this.font.lineHeight) / 2, 0xFFFFFFFF);
            } else if ("_edit".equals(item.id)) {
                BlockThemeRenderer.drawButton(ctx, item.x, item.y, item.w, item.h, hovered, editMode, true,
                        editMode ? Boolean.TRUE : null, 1.0f);
                VanillaStyle.drawCenteredText(ctx, this.font, item.label,
                        item.x + item.w / 2, item.y + (item.h - this.font.lineHeight) / 2, 0xFFFFFFFF);
            } else if ("_lock".equals(item.id)) {
                BlockThemeRenderer.drawButton(ctx, item.x, item.y, item.w, item.h, hovered, false, layout.locked, true, null, 1.0f);
                GameBarIcons.drawLock(ctx, item.x + 6, item.y + 5, layout.locked, layout.locked ? 0xFFFFFFFF : p.textPrimary());
            } else if ("_settings".equals(item.id)) {
                BlockThemeRenderer.drawButton(ctx, item.x, item.y, item.w, item.h, hovered, false, true, null, 1.0f);
                GameBarIcons.drawGear(ctx, item.x + 6, item.y + 5, p.textPrimary());
            } else if ("_close".equals(item.id)) {
                BlockThemeRenderer.drawButton(ctx, item.x, item.y, item.w, item.h, hovered, false, hovered, true, null, 1.0f);
                GameBarIcons.drawClose(ctx, item.x + 7, item.y + 6, hovered ? 0xFFFFFFFF : p.textPrimary());
            } else if ("_picker".equals(item.id)) {
                BlockThemeRenderer.drawButton(ctx, item.x, item.y, item.w, item.h, hovered, showPicker, true, null, 1.0f);
                GameBarIcons.drawGrid(ctx, item.x + 5, item.y + 5, showPicker ? 0xFFFFFFFF : p.textPrimary());
                VanillaStyle.drawText(ctx, this.font, item.label, item.x + 15,
                        item.y + (item.h - this.font.lineHeight) / 2, showPicker ? 0xFFFFFFFF : p.textPrimary());
            } else if ("_theme".equals(item.id)) {
                BlockThemeRenderer.drawButton(ctx, item.x, item.y, item.w, item.h, hovered, false, true, null, 1.0f);
                VanillaStyle.drawCenteredText(ctx, this.font, item.label,
                        item.x + item.w / 2, item.y + (item.h - this.font.lineHeight) / 2, p.textPrimary());
            } else {
                // 小功能按钮：打开时显示内页材质高亮，收藏项左上角带小金点
                if (item.active) {
                    BlockThemeRenderer.drawTab(ctx, item.x, item.y, item.w, item.h, true, hovered, 1.0f);
                } else {
                    BlockThemeRenderer.drawButton(ctx, item.x, item.y, item.w, item.h, hovered, false, true, null, 0.90f);
                }
                int textCol = item.active ? s.tabActiveText() : (hovered ? p.textPrimary() : p.textMuted());
                if (item.active) {
                    VanillaStyle.drawSlotCenteredText(ctx, this.font, item.label,
                            item.x + item.w / 2, item.y + (item.h - this.font.lineHeight) / 2, textCol);
                } else {
                    VanillaStyle.drawCenteredText(ctx, this.font, item.label,
                            item.x + item.w / 2, item.y + (item.h - this.font.lineHeight) / 2, textCol);
                }
                // 激活指示条
                if (item.active) {
                    GameBarWidgetDef def = GameBarWidgetDef.byId(item.id);
                    int dotCol = 0xFF000000 | (def != null ? def.accentRgb() : (p.accent() & 0xFFFFFF));
                    ctx.fill(item.x + 4, item.y + item.h - 2, item.x + item.w - 4, item.y + item.h, dotCol);
                }
                // 收藏星点
                if (item.favorite) {
                    ctx.fill(item.x + 2, item.y + 2, item.x + 5, item.y + 5, 0xFFFBBF24);
                }
            }
        }
    }

    // ==================== 浮动小窗口绘制（完整适配双主题） ====================

    private String drawFloatingWindow(GuiGraphicsExtractor ctx, GameBarWindowState ws,
                                      boolean focused, int mouseX, int mouseY,
                                      ThemePalette p, BlockThemeAssets.BlockThemeStyle s) {
        String id = ws.id;
        boolean isGroup = GameBarWidgetDef.isGroupWidget(id);
        GameBarWidgetDef def = GameBarWidgetDef.byId(id);
        WaypointGroup wpGroup = null;
        String title;
        int accent;
        boolean hasFullScreen;

        if (isGroup) {
            String gid = GameBarWidgetDef.extractGroupId(id);
            wpGroup = waypointManager().findGroup(gid);
            title = wpGroup != null ? (wpGroup.getName() + " (" + wpGroup.getWaypointCount() + ")") : "已删除分组";
            accent = (wpGroup != null && wpGroup.getColor() != null)
                    ? wpGroup.getColor().getARGB()
                    : 0xFF38BDF8;
            hasFullScreen = true;
        } else if (def != null) {
            title = def.title();
            accent = 0xFF000000 | def.accentRgb();
            hasFullScreen = def.hasFullScreen();
        } else {
            return null;
        }

        int wx = ws.x;
        int wy = ws.y;
        int ww = ws.width;
        int wh = ws.collapsed ? HEADER_H : ws.height;
        boolean windowHovered = mouseX >= wx && mouseX < wx + ww && mouseY >= wy && mouseY < wy + wh;
        boolean headerHovered = mouseX >= wx && mouseX < wx + ww && mouseY >= wy && mouseY < wy + HEADER_H;

        String hoveredTip = null;
        List<HitRect> hits = new ArrayList<>();
        windowHits.put(id, hits);

        // 立体投影
        ctx.fill(wx + 2, wy + 3, wx + ww + 2, wy + wh + 3, focused ? 0x5A000000 : 0x38000000);

        // 主体：真实方块主题内页材质（橡木羊皮纸 / 深板岩暗石板）+ 透明度控制
        if (!ws.collapsed) {
            BlockThemeRenderer.drawSheetPanel(ctx, wx, wy + HEADER_H - 1, ww, wh - HEADER_H + 1, layout.panelOpacity);
        }

        // 标题栏：真实方块主题木板/石砖头带
        int hTop = (headerHovered || focused) ? p.headerHoverTop() : p.headerBgTop();
        int hBot = (headerHovered || focused) ? p.headerHoverBottom() : p.headerBgBottom();
        BlockThemeRenderer.drawSurface(ctx, wx + 1, wy + 1, ww - 2, HEADER_H - 2,
                hTop, hBot, Math.min(1.0f, layout.panelOpacity + 0.08f));
        ctx.fill(wx + 1, wy + 1, wx + ww - 1, wy + 2, focused ? s.cornerMain() : s.btnHi());
        ctx.fill(wx + 1, wy + HEADER_H - 1, wx + ww - 1, wy + HEADER_H, s.frameShade());
        // 左侧彩色功能标识条
        ctx.fill(wx + 1, wy + 3, wx + 4, wy + HEADER_H - 3, accent);

        // 标题栏右侧小按钮：★  ↗  ─  ×
        int btnSize = 13;
        int btnGap = 1;
        int bx = wx + ww - 3 - btnSize;
        int by = wy + (HEADER_H - btnSize) / 2;

        boolean closeHov = mouseX >= bx && mouseX < bx + btnSize && mouseY >= by && mouseY < by + btnSize;
        if (closeHov) {
            ctx.fill(bx, by, bx + btnSize, by + btnSize, 0xCCDC2626);
            hoveredTip = "从主页隐藏";
        }
        GameBarIcons.drawClose(ctx, bx + 4, by + 4, closeHov ? 0xFFFFFFFF : p.textPrimary());
        hits.add(new HitRect(bx, by, btnSize, btnSize, () -> toggleWidget(id), "隐藏"));
        bx -= (btnSize + btnGap);

        boolean minHov = mouseX >= bx && mouseX < bx + btnSize && mouseY >= by && mouseY < by + btnSize;
        if (minHov) {
            ctx.fill(bx, by, bx + btnSize, by + btnSize, 0x33FFFFFF);
            hoveredTip = ws.collapsed ? "展开窗口" : "折叠为标题栏";
        }
        GameBarIcons.drawMinimize(ctx, bx + 4, by + 4, ws.collapsed, minHov ? 0xFFFFFFFF : p.textPrimary());
        hits.add(new HitRect(bx, by, btnSize, btnSize, () -> {
            ws.collapsed = !ws.collapsed;
            layoutDirty = true;
            saveLayoutIfDirty();
        }, "折叠"));
        bx -= (btnSize + btnGap);

        if (hasFullScreen) {
            boolean expHov = mouseX >= bx && mouseX < bx + btnSize && mouseY >= by && mouseY < by + btnSize;
            if (expHov) {
                ctx.fill(bx, by, bx + btnSize, by + btnSize, 0x33FFFFFF);
                hoveredTip = "打开完整页面";
            }
            GameBarIcons.drawExpand(ctx, bx + 3, by + 3, expHov ? 0xFFFFFFFF : p.textPrimary());
            hits.add(new HitRect(bx, by, btnSize, btnSize, () -> openFullScreenFor(id), "完整版"));
            bx -= (btnSize + btnGap);
        }

        boolean starHov = mouseX >= bx && mouseX < bx + btnSize && mouseY >= by && mouseY < by + btnSize;
        if (starHov) {
            ctx.fill(bx, by, bx + btnSize, by + btnSize, 0x33FFFFFF);
            hoveredTip = ws.favorite
                    ? "已收藏：置顶在顶栏左侧「收藏区」并受「仅看收藏」保留（点击取消）"
                    : "收藏后将置顶到顶栏左侧「收藏区」";
        }
        GameBarIcons.drawStar(ctx, bx + 3, by + 3, ws.favorite,
                ws.favorite ? 0xFFFBBF24 : (starHov ? 0xFFFFFFFF : p.textMuted()));
        hits.add(new HitRect(bx, by, btnSize, btnSize, () -> toggleFavorite(id), "收藏"));

        String titleShown = trim(title, Math.max(24, bx - wx - 10));
        VanillaStyle.drawText(ctx, this.font, titleShown, wx + 8, wy + (HEADER_H - this.font.lineHeight) / 2,
                focused ? p.textPrimary() : 0xFFEAEAEA);

        // 内容区
        if (!ws.collapsed) {
            int bodyX = wx + 5;
            int bodyY = wy + HEADER_H + 4;
            int bodyW = Math.max(20, ww - 10);
            int bodyH = Math.max(12, wh - HEADER_H - 8);

            ctx.enableScissor(wx + 1, wy + HEADER_H + 1, wx + ww - 1, wy + wh - 1);
            int contentH = drawWidgetBody(ctx, ws, wpGroup, bodyX, bodyY, bodyW, bodyH, mouseX, mouseY, p, s, hits);
            ctx.disableScissor();

            int maxScroll = Math.max(0, contentH - bodyH);
            windowMaxScrolls.put(id, maxScroll);
            int curScroll = Math.max(0, Math.min(maxScroll, windowScrolls.getOrDefault(id, 0)));
            windowScrolls.put(id, curScroll);

            if (maxScroll > 0 && bodyH > 16) {
                int trackX = wx + ww - 4;
                int thumbH = Math.max(12, (int) ((float) bodyH * bodyH / contentH));
                int thumbY = bodyY + (int) ((float) curScroll / maxScroll * (bodyH - thumbH));
                ctx.fill(trackX, bodyY, trackX + 2, bodyY + bodyH, VanillaStyle.withAlpha(s.sheetDivider(), 0.7f));
                ctx.fill(trackX, thumbY, trackX + 2, thumbY + thumbH, p.accent());
            }
        }

        // 外框与角铁/缩放手柄
        GameBarLayoutConfig.ResizeEdge edge = (!layout.locked && windowHovered)
                ? GameBarLayoutConfig.detectResizeEdge(mouseX, mouseY, wx, wy, ww, wh, ws.collapsed, EDGE_TOL, CORNER_SIZE)
                : GameBarLayoutConfig.ResizeEdge.NONE;
        int borderColor = editMode ? p.accent()
                : (edge != GameBarLayoutConfig.ResizeEdge.NONE ? p.btnHoverBorder()
                : (focused ? p.innerBorder() : p.outerBorder()));
        ctx.outline(wx, wy, ww, wh, borderColor);

        if (!ws.collapsed && !layout.locked && (editMode || windowHovered || headerHovered)) {
            int gripColor = (edge == GameBarLayoutConfig.ResizeEdge.CORNER || editMode)
                    ? p.accent() : s.sheetMuted();
            GameBarIcons.drawResizeGrip(ctx, wx + ww - 1, wy + wh - 1, gripColor);
        }

        return hoveredTip;
    }

    // ==================== 13+1 个真实可交互小组件 ====================

    private int drawWidgetBody(GuiGraphicsExtractor ctx, GameBarWindowState ws, WaypointGroup wpGroup,
                               int x, int y, int w, int h, int mx, int my,
                               ThemePalette p, BlockThemeAssets.BlockThemeStyle s, List<HitRect> hits) {
        int scroll = windowScrolls.getOrDefault(ws.id, 0);
        int sy = y - scroll;

        if (wpGroup != null) {
            return drawWaypointRows(ctx, wpGroup.getWaypoints(), x, sy, w, y, y + h, mx, my, p, s, hits, false);
        }
        return switch (ws.id) {
            case GameBarWidgetDef.ID_QUICK_ACTIONS -> drawQuickActions(ctx, x, sy, w, h, y, y + h, mx, my, p, s, hits);
            case GameBarWidgetDef.ID_WAYPOINTS -> drawWaypointsWidget(ctx, x, sy, w, y, y + h, mx, my, p, s, hits);
            case GameBarWidgetDef.ID_FAV_WAYPOINTS -> drawFavWaypointsWidget(ctx, x, sy, w, y, y + h, mx, my, p, s, hits);
            case GameBarWidgetDef.ID_TECHNICAL -> drawTechnicalWidget(ctx, x, sy, w, h, y, y + h, mx, my, p, s, hits);
            case GameBarWidgetDef.ID_ESCAPE -> drawEscapeWidget(ctx, x, sy, w, h, y, y + h, mx, my, p, s, hits);
            case GameBarWidgetDef.ID_CONTAINER_DEBUG -> drawContainerDebugWidget(ctx, x, sy, w, h, y, y + h, mx, my, p, s, hits);
            case GameBarWidgetDef.ID_BLOCK_SEARCH -> drawBlockSearchWidget(ctx, x, sy, w, y, y + h, mx, my, p, s, hits);
            case GameBarWidgetDef.ID_WAREHOUSE -> drawWarehouseWidget(ctx, x, sy, w, y, y + h, mx, my, p, s, hits);
            case GameBarWidgetDef.ID_MARKZONE -> drawMarkZoneWidget(ctx, x, sy, w, y, y + h, mx, my, p, s, hits);
            case GameBarWidgetDef.ID_WARDROBE -> drawWardrobeWidget(ctx, x, sy, w, y, y + h, mx, my, p, s, hits);
            case GameBarWidgetDef.ID_PING -> drawPingWidget(ctx, x, sy, w, y, y + h, mx, my, p, s, hits);
            case GameBarWidgetDef.ID_EMOTE -> drawEmoteWidget(ctx, x, sy, w, y, y + h, mx, my, p, s, hits);
            case GameBarWidgetDef.ID_KEYMAP -> drawKeymapWidget(ctx, x, sy, w, y, y + h, p, s);
            default -> {
                VanillaStyle.drawSlotText(ctx, this.font, "暂无内容", x, sy + 2, s.sheetMuted());
                yield 18;
            }
        };
    }

    private int drawQuickActions(GuiGraphicsExtractor ctx, int x, int sy, int w, int bodyH,
                                 int clipTop, int clipBot, int mx, int my,
                                 ThemePalette p, BlockThemeAssets.BlockThemeStyle s, List<HitRect> hits) {
        record CmdItem(String label, String sub, Runnable action) {}
        List<CmdItem> items = new ArrayList<>();
        items.add(new CmdItem("末影箱", "/enderchest", () -> {
            if (TeleportService.sendEnderchestCommand()) {
                ToastWidget.showSuccess("已执行末影箱命令");
                onClose();
            } else {
                ToastWidget.showError("未进入世界或命令冷却中");
            }
        }));
        items.add(new CmdItem("Back 返回", "/back", () -> {
            if (TeleportService.sendCommand("/back")) {
                ToastWidget.showSuccess("已执行 /back");
                onClose();
            } else {
                ToastWidget.showError("未进入世界或命令冷却中");
            }
        }));
        TechnicalSettings tech = TechnicalAssistService.settings();
        if (tech != null) {
            for (CustomCommandBind cmd : tech.getCustomCommands()) {
                if (cmd != null && cmd.isEnabled() && CustomCommandBind.isValidCommandText(cmd.getCommand())) {
                    final CustomCommandBind c = cmd;
                    items.add(new CmdItem(c.displayName(), c.getCommand(), () -> {
                        if (TechnicalAssistService.executeCustomCommand(c)) {
                            onClose();
                        }
                    }));
                }
            }
        }
        int cols = w >= 240 ? 3 : 2;
        int gap = 4;
        int bw = Math.max(36, (w - gap * (cols - 1)) / cols);
        boolean roomy = bodyH >= 140;
        int bh = roomy ? 24 : 19;
        int cy = sy;
        for (int i = 0; i < items.size(); i++) {
            int col = i % cols;
            int row = i / cols;
            int bx = x + col * (bw + gap);
            int by = sy + row * (bh + gap);
            // 避免最后一行出现孤儿按钮留白：单独一行时自动拉满整行宽度
            boolean isOrphan = (i == items.size() - 1) && (col == 0);
            int itemW = isOrphan ? w : (col == cols - 1 ? (x + w - bx) : bw);
            CmdItem it = items.get(i);
            String label = (roomy && !it.sub.isEmpty()) ? (it.label + " · " + trim(it.sub, itemW - 34)) : it.label;
            drawThemedBtn(ctx, bx, by, itemW, bh, label, false, null, mx, my, clipTop, clipBot, hits, it.action);
            cy = Math.max(cy, by + bh);
        }
        int nextY = cy + 5;
        drawThemedBtn(ctx, x, nextY, w, 18, "管理自定义快捷命令…", true, null, mx, my, clipTop, clipBot, hits,
                () -> openScreen(new CustomCommandsScreen(this)));
        return (nextY + 18) - sy + 2;
    }

    // ---- 路径点：支持多选多个分组同时显示 + 星标收藏路径点 ----

    private int drawWaypointsWidget(GuiGraphicsExtractor ctx, int x, int sy, int w, int clipTop, int clipBot,
                                    int mx, int my, ThemePalette p, BlockThemeAssets.BlockThemeStyle s,
                                    List<HitRect> hits) {
        WaypointManager wm = waypointManager();
        List<WaypointGroup> groups = wm.getGroups();
        if (groups.isEmpty()) {
            VanillaStyle.drawSlotText(ctx, this.font, "暂无路径点分组", x, sy + 2, s.sheetMuted());
            drawThemedBtn(ctx, x, sy + 18, w, 18, "+ 打开路径点工作台", true, null,
                    mx, my, clipTop, clipBot, hits, () -> openScreen(new WaypointScreen(this)));
            return 40;
        }

        // 清理已删除或已取消收藏的分组筛选 ID
        layout.favoriteGroupIds.removeIf(gid -> wm.findGroup(gid) == null);
        layout.selectedWaypointGroupIds.removeIf(gid -> wm.findGroup(gid) == null || !layout.isFavoriteGroup(gid));

        // 主页「路径点」仅展示在「路径点页面」里加星收藏的分组
        List<WaypointGroup> favGroups = new ArrayList<>();
        for (WaypointGroup g : groups) {
            if (layout.isFavoriteGroup(g.getId())) {
                favGroups.add(g);
            }
        }
        if (favGroups.isEmpty()) {
            VanillaStyle.drawSlotText(ctx, this.font, "尚未收藏任何路径点分组", x + 2, sy + 4, s.sheetText());
            VanillaStyle.drawSlotText(ctx, this.font, "前往「路径点」页点击分组标题", x + 2, sy + 18, s.sheetMuted());
            VanillaStyle.drawSlotText(ctx, this.font, "的星标，即可同步显示在主页", x + 2, sy + 30, s.sheetMuted());
            drawThemedBtn(ctx, x, sy + 48, w, 20, "去路径点页收藏分组", true, null,
                    mx, my, clipTop, clipBot, hits, () -> openScreen(new WaypointScreen(this)));
            return 74;
        }

        // 顶部分组多选筛选胶囊：「全部」 / 「星标 N」 / 已收藏的分组多选开关
        int gx = x;
        int gy = sy;
        int pillH = 15;
        int pGap = 3;

        boolean allActive = layout.selectedWaypointGroupIds.isEmpty() && !layout.waypointFavoritesOnly;
        int allW = Math.min(w, this.font.width("全部") + 10);
        drawFilterPill(ctx, gx, gy, allW, pillH, "全部", allActive, p.accent(), mx, my, clipTop, clipBot, p, s, hits,
                () -> {
                    layout.clearWaypointGroupFilters();
                    windowScrolls.put(GameBarWidgetDef.ID_WAYPOINTS, 0);
                    layoutDirty = true;
                    saveLayoutIfDirty();
                });
        gx += allW + pGap;

        int favCount = countExistingFavoriteWaypoints(wm);
        String favLabel = "星标 " + favCount;
        int favW = Math.min(w, this.font.width(favLabel) + 14);
        if (gx + favW > x + w && gx > x) {
            gx = x;
            gy += pillH + 2;
        }
        drawFilterPill(ctx, gx, gy, favW, pillH, favLabel, layout.waypointFavoritesOnly, 0xFFF59E0B,
                mx, my, clipTop, clipBot, p, s, hits, () -> {
                    layout.toggleFavoriteOnlyFilter();
                    windowScrolls.put(GameBarWidgetDef.ID_WAYPOINTS, 0);
                    layoutDirty = true;
                    saveLayoutIfDirty();
                });
        gx += favW + pGap;

        for (WaypointGroup g : favGroups) {
            String gn = trim(g.getName(), 68);
            int pw = Math.min(w, this.font.width(gn) + 10);
            if (gx + pw > x + w && gx > x) {
                gx = x;
                gy += pillH + 2;
            }
            boolean sel = layout.isWaypointGroupSelected(g.getId());
            final String gid = g.getId();
            drawFilterPill(ctx, gx, gy, pw, pillH, gn, sel, p.accent(), mx, my, clipTop, clipBot, p, s, hits,
                    () -> {
                        layout.toggleWaypointGroupFilter(gid);
                        windowScrolls.put(GameBarWidgetDef.ID_WAYPOINTS, 0);
                        layoutDirty = true;
                        saveLayoutIfDirty();
                    });
            gx += pw + pGap;
        }

        // 底部提示 + 顶部快捷动作：提醒用户已收藏的分组已作为独立并行小窗展开
        int curY = gy + pillH + 5;
        int favGroupShownCount = favGroups.size();
        if (curY + 14 >= clipTop && curY <= clipBot) {
            VanillaStyle.drawSlotText(ctx, this.font,
                    "已展开 " + favGroupShownCount + " 个独立分组小窗（可分别拖动/缩放）",
                    x + 2, curY + 1, s.sheetMuted());
        }
        curY += 16;
        boolean multiFilter = !layout.selectedWaypointGroupIds.isEmpty();
        int shownGroups = 0;

        for (WaypointGroup g : favGroups) {
            if (multiFilter && !layout.isWaypointGroupSelected(g.getId())) {
                continue;
            }
            List<Waypoint> rows = new ArrayList<>();
            for (Waypoint wp : g.getWaypoints()) {
                if (!layout.waypointFavoritesOnly || layout.isFavoriteWaypoint(wp.getId())) {
                    rows.add(wp);
                }
            }
            if (rows.isEmpty() && layout.waypointFavoritesOnly) {
                continue;
            }
            shownGroups++;
            // 分组标题条（同时显示组内数量）
            if (curY + 14 >= clipTop && curY <= clipBot) {
                ctx.fill(x, curY, x + w, curY + 13, VanillaStyle.withAlpha(s.sheetDivider(), 0.72f));
                ctx.fill(x, curY + 2, x + 2, curY + 11, p.accent());
                VanillaStyle.drawSlotText(ctx, this.font,
                        trim(g.getName() + " (" + rows.size() + ")", w - 8),
                        x + 5, curY + 2, s.sheetText());
            }
            curY += 15;
            curY += drawWaypointRows(ctx, rows, x, curY, w, clipTop, clipBot, mx, my, p, s, hits, false) + 4;
        }

        if (shownGroups == 0) {
            if (curY + 16 >= clipTop && curY <= clipBot) {
                VanillaStyle.drawSlotText(ctx, this.font,
                        layout.waypointFavoritesOnly ? "暂无收藏路径点（点右侧星标添加）" : "没有匹配的路径点",
                        x + 2, curY + 2, s.sheetMuted());
            }
            curY += 18;
        }

        // 底部快捷栏：管理收藏 | 收藏小窗 | 经典多栏
        int b3 = Math.max(30, (w - 8) / 3);
        drawThemedBtn(ctx, x, curY, b3, 17, "管理分组", true, null,
                mx, my, clipTop, clipBot, hits, () -> openScreen(new WaypointScreen(this)));
        drawThemedBtn(ctx, x + b3 + 4, curY, b3, 17, "星标小窗", false, null,
                mx, my, clipTop, clipBot, hits, () -> {
                    GameBarWindowState favWs = layout.windows.get(GameBarWidgetDef.ID_FAV_WAYPOINTS);
                    if (favWs != null) {
                        favWs.visible = true;
                        favWs.collapsed = false;
                        layout.bringToFront(favWs.id);
                        layoutDirty = true;
                        saveLayoutIfDirty();
                        topBarDirty = true;
                    }
                });
        drawThemedBtn(ctx, x + (b3 + 4) * 2, curY, w - (b3 + 4) * 2, 17, "+ 路径点", false, null,
                mx, my, clipTop, clipBot, hits, () -> {
                    WaypointGroup target = favGroups.get(0);
                    if (!layout.selectedWaypointGroupIds.isEmpty()) {
                        String first = layout.selectedWaypointGroupIds.iterator().next();
                        WaypointGroup found = wm.findGroup(first);
                        if (found != null) {
                            target = found;
                        }
                    }
                    openScreen(new EditWaypointScreen(this, null, target));
                });
        return (curY + 17) - sy + 2;
    }

    private int drawFavWaypointsWidget(GuiGraphicsExtractor ctx, int x, int sy, int w, int clipTop, int clipBot,
                                       int mx, int my, ThemePalette p, BlockThemeAssets.BlockThemeStyle s,
                                       List<HitRect> hits) {
        WaypointManager wm = waypointManager();
        List<Waypoint> favs = new ArrayList<>();
        for (WaypointGroup g : wm.getGroups()) {
            for (Waypoint wp : g.getWaypoints()) {
                if (layout.isFavoriteWaypoint(wp.getId())) {
                    favs.add(wp);
                }
            }
        }
        if (favs.isEmpty()) {
            VanillaStyle.drawSlotText(ctx, this.font, "暂无收藏的路径点", x + 2, sy + 4, s.sheetMuted());
            VanillaStyle.drawSlotText(ctx, this.font, "在「路径点」行尾点星标即可添加", x + 2, sy + 18, s.sheetMuted());
            return 36;
        }
        return drawWaypointRows(ctx, favs, x, sy, w, clipTop, clipBot, mx, my, p, s, hits, true);
    }

    private int drawWaypointRows(GuiGraphicsExtractor ctx, List<Waypoint> list, int x, int y, int w,
                                 int clipTop, int clipBot, int mx, int my,
                                 ThemePalette p, BlockThemeAssets.BlockThemeStyle s, List<HitRect> hits,
                                 boolean showGroupName) {
        if (list.isEmpty()) {
            VanillaStyle.drawSlotText(ctx, this.font, "此分组暂无路径点", x + 2, y + 2, s.sheetMuted());
            return 16;
        }
        int rowH = 17;
        int cols = w >= 380 ? 3 : (w >= 250 ? 2 : 1);
        int gap = 3;
        int colW = (w - gap * (cols - 1)) / cols;
        int maxEnd = y;
        WaypointManager wm = waypointManager();

        for (int i = 0; i < list.size(); i++) {
            Waypoint wp = list.get(i);
            int rx = x + (i % cols) * (colW + gap);
            int ry = y + (i / cols) * (rowH + 2);
            maxEnd = Math.max(maxEnd, ry + rowH);
            if (ry + rowH < clipTop || ry > clipBot) {
                continue;
            }
            boolean hov = my >= clipTop && my <= clipBot && mx >= rx && mx < rx + colW && my >= ry && my < ry + rowH;
            int col = wp.getColor() != null ? wp.getColor().getARGB() : WaypointColor.WHITE.getARGB();
            boolean starred = layout.isFavoriteWaypoint(wp.getId());

            VanillaStyle.listRow(ctx, rx, ry, colW, rowH, hov, starred, col);
            ctx.fill(rx + 1, ry + rowH - 1, rx + colW - 1, ry + rowH, VanillaStyle.withAlpha(s.sheetDivider(), 0.45f));

            // 右侧星标收藏按钮（点击只切换收藏，不触发传送）
            int starW = 14;
            int starX = rx + colW - starW - 1;
            boolean starHov = hov && mx >= starX;
            if (starHov) {
                ctx.fill(starX, ry + 1, starX + starW, ry + rowH - 1, VanillaStyle.withAlpha(p.accent(), 0.28f));
            }
            GameBarIcons.drawStar(ctx, starX + 3, ry + 5, starred,
                    starred ? 0xFFF59E0B : (hov ? s.sheetText() : VanillaStyle.withAlpha(s.sheetMuted(), 0.45f)));

            int hy0 = Math.max(clipTop, ry);
            int hy1 = Math.min(clipBot, ry + rowH);
            final String wpId = wp.getId();
            hits.add(new HitRect(starX, hy0, starW, hy1 - hy0, () -> {
                boolean next = layout.toggleFavoriteWaypoint(wpId);
                layoutDirty = true;
                saveLayoutIfDirty();
                ToastWidget.showInfo(next ? ("已收藏路径点：" + wp.getName()) : ("已取消收藏：" + wp.getName()));
            }, starred ? "取消收藏此路径点" : "收藏到主页「星标」"));

            String displayName = wp.getName();
            if (showGroupName) {
                WaypointGroup grp = wm.findWaypointGroup(wpId);
                if (grp != null) {
                    displayName = wp.getName() + " · " + grp.getName();
                }
            }
            VanillaStyle.drawSlotText(ctx, this.font, trim(displayName, colW - starW - 12),
                    rx + 7, ry + (rowH - this.font.lineHeight) / 2,
                    hov && !starHov ? s.sheetAccent() : s.sheetText());

            hits.add(new HitRect(rx, hy0, starX - rx, hy1 - hy0, () -> {
                WaypointScreen.executeWaypointTeleport(waypointManager(), wp, this.minecraft);
                onClose();
            }, wp.getDisplayCommand()));
        }
        return maxEnd - y;
    }

    // ---- 生电辅助：随窗口高度自动展开为完整 9 项详情视图 ----

    private int drawTechnicalWidget(GuiGraphicsExtractor ctx, int x, int sy, int w, int bodyH,
                                    int clipTop, int clipBot, int mx, int my,
                                    ThemePalette p, BlockThemeAssets.BlockThemeStyle s, List<HitRect> hits) {
        TechnicalSettings tech = TechnicalAssistService.settings();
        if (tech == null) {
            return 16;
        }

        // 小尺寸：紧凑 6 开关网格
        if (bodyH < 168) {
            record ToggleDef(String label, boolean on, Runnable toggle) {}
            List<ToggleDef> toggles = List.of(
                    new ToggleDef("掉落物透视", tech.isDroppedItemHighlightEnabled(), () -> {
                        tech.setDroppedItemHighlightEnabled(!tech.isDroppedItemHighlightEnabled());
                        TechnicalAssistService.saveConfig();
                    }),
                    new ToggleDef("浮空放置", tech.isAirPlaceEnabled(), () -> {
                        tech.setAirPlaceEnabled(!tech.isAirPlaceEnabled());
                        TechnicalAssistService.saveConfig();
                    }),
                    new ToggleDef("防实体推动", tech.isNoEntityPush(), () -> {
                        tech.setNoEntityPush(!tech.isNoEntityPush());
                        TechnicalAssistService.saveConfig();
                    }),
                    new ToggleDef("防流体推动", tech.isNoFluidPush(), () -> {
                        tech.setNoFluidPush(!tech.isNoFluidPush());
                        TechnicalAssistService.saveConfig();
                    }),
                    new ToggleDef("禁灵魂沙减速", tech.isNoSoulSandSlow(), () -> {
                        tech.setNoSoulSandSlow(!tech.isNoSoulSandSlow());
                        TechnicalAssistService.saveConfig();
                    }),
                    new ToggleDef("船·矿车透视", tech.isHighlightBoats() || tech.isHighlightMinecarts(), () -> {
                        boolean next = !(tech.isHighlightBoats() || tech.isHighlightMinecarts());
                        tech.setHighlightBoats(next);
                        tech.setHighlightMinecarts(next);
                        TechnicalAssistService.saveConfig();
                    })
            );
            int cols = w >= 164 ? 2 : 1;
            int gap = 4;
            int bw = (w - gap * (cols - 1)) / cols;
            int bh = 20;
            int cy = sy;
            for (int i = 0; i < toggles.size(); i++) {
                ToggleDef t = toggles.get(i);
                int bx = x + (i % cols) * (bw + gap);
                int by = sy + (i / cols) * (bh + gap);
                drawThemedBtn(ctx, bx, by, bw, bh, t.label, false, t.on, mx, my, clipTop, clipBot, hits, t.toggle);
                cy = Math.max(cy, by + bh);
            }
            int nextY = cy + 5;
            drawThemedBtn(ctx, x, nextY, w, 17, "拉大自动展开全部 9 项…", true, null,
                    mx, my, clipTop, clipBot, hits, () -> openScreen(new TechnicalAssistScreen(this)));
            return (nextY + 17) - sy + 2;
        }

        // 较大尺寸：自动展开全部 9 项生电辅助卡片 + 子开关 + 紧凑步进距离调节（清爽扁平、修复深底深字）
        int y = sy;
        // 1) 掉落物/船/矿车透视（含子开关）
        int c1H = 40;
        drawCardShell(ctx, x, y, w, c1H, tech.isDroppedItemHighlightEnabled(), clipTop, clipBot, s, p);
        if (y + c1H >= clipTop && y <= clipBot) {
            VanillaStyle.drawSlotText(ctx, this.font, "物品/船/矿车透视", x + 6, y + 5, s.sheetText());
            drawSoftTogglePill(ctx, x + w - 36, y + 3, 31, 14,
                    tech.isDroppedItemHighlightEnabled() ? "开" : "关",
                    tech.isDroppedItemHighlightEnabled(),
                    mx, my, clipTop, clipBot, p, s, hits, () -> {
                        tech.setDroppedItemHighlightEnabled(!tech.isDroppedItemHighlightEnabled());
                        TechnicalAssistService.saveConfig();
                    });
            int chipGap = 3;
            int chipTotal = w - 10;
            int sw = (chipTotal - chipGap * 3) / 4;
            int cx0 = x + 5;
            int cy0 = y + 21;
            drawSoftChip(ctx, cx0, cy0, sw, 14, "掉落", tech.isHighlightDroppedItems(),
                    mx, my, clipTop, clipBot, p, s, hits, () -> {
                        tech.setHighlightDroppedItems(!tech.isHighlightDroppedItems());
                        TechnicalAssistService.saveConfig();
                    });
            drawSoftChip(ctx, cx0 + sw + chipGap, cy0, sw, 14, "船筏", tech.isHighlightBoats(),
                    mx, my, clipTop, clipBot, p, s, hits, () -> {
                        tech.setHighlightBoats(!tech.isHighlightBoats());
                        TechnicalAssistService.saveConfig();
                    });
            drawSoftChip(ctx, cx0 + (sw + chipGap) * 2, cy0, sw, 14, "矿车", tech.isHighlightMinecarts(),
                    mx, my, clipTop, clipBot, p, s, hits, () -> {
                        tech.setHighlightMinecarts(!tech.isHighlightMinecarts());
                        TechnicalAssistService.saveConfig();
                    });
            boolean outlineOnly = tech.getHighlightRenderMode() == TechnicalSettings.HighlightRenderMode.OUTLINE_ONLY;
            drawSoftChip(ctx, cx0 + (sw + chipGap) * 3, cy0, chipTotal - (sw + chipGap) * 3, 14,
                    outlineOnly ? "线框" : "填充", outlineOnly,
                    mx, my, clipTop, clipBot, p, s, hits, () -> {
                        tech.setHighlightRenderMode(tech.getHighlightRenderMode().next());
                        TechnicalAssistService.saveConfig();
                    });
        }
        y += c1H + 3;

        // 2) 浮空放置（单行紧凑步进器：[-] 3.0格 [+] [开/关]）
        int c2H = 22;
        drawCardShell(ctx, x, y, w, c2H, tech.isAirPlaceEnabled(), clipTop, clipBot, s, p);
        if (y + c2H >= clipTop && y <= clipBot) {
            int togW = 31;
            int stepW = 13;
            int valW = 34;
            int rightX = x + w - 5 - togW;
            drawSoftTogglePill(ctx, rightX, y + 4, togW, 14,
                    tech.isAirPlaceEnabled() ? "开" : "关", tech.isAirPlaceEnabled(),
                    mx, my, clipTop, clipBot, p, s, hits, () -> {
                        tech.setAirPlaceEnabled(!tech.isAirPlaceEnabled());
                        TechnicalAssistService.saveConfig();
                    });
            int plusX = rightX - 4 - stepW;
            int valX = plusX - 1 - valW;
            int minusX = valX - 1 - stepW;
            drawSoftStepBtn(ctx, minusX, y + 4, stepW, 14, "-",
                    mx, my, clipTop, clipBot, p, s, hits, () -> {
                        tech.setAirPlaceDistance(tech.getAirPlaceDistance() - 0.5f);
                        TechnicalAssistService.saveConfig();
                    });
            String distStr = String.format("%.1f格", tech.getAirPlaceDistance());
            VanillaStyle.drawSlotCenteredText(ctx, this.font, distStr,
                    valX + valW / 2, y + (c2H - this.font.lineHeight) / 2, s.sheetMuted());
            drawSoftStepBtn(ctx, plusX, y + 4, stepW, 14, "+",
                    mx, my, clipTop, clipBot, p, s, hits, () -> {
                        tech.setAirPlaceDistance(tech.getAirPlaceDistance() + 0.5f);
                        TechnicalAssistService.saveConfig();
                    });
            VanillaStyle.drawSlotText(ctx, this.font, trim("浮空放置", Math.max(24, minusX - x - 8)),
                    x + 6, y + (c2H - this.font.lineHeight) / 2, s.sheetText());
        }
        y += c2H + 3;

        // 3~5) 物理开关三连
        y = drawCompactTechToggleRow(ctx, x, y, w, "防实体推动", "不被生物/玩家挤开", tech.isNoEntityPush(),
                clipTop, clipBot, mx, my, p, s, hits, () -> {
                    tech.setNoEntityPush(!tech.isNoEntityPush());
                    TechnicalAssistService.saveConfig();
                });
        y = drawCompactTechToggleRow(ctx, x, y, w, "防流体推动", "忽略水流与岩浆推力", tech.isNoFluidPush(),
                clipTop, clipBot, mx, my, p, s, hits, () -> {
                    tech.setNoFluidPush(!tech.isNoFluidPush());
                    TechnicalAssistService.saveConfig();
                });
        y = drawCompactTechToggleRow(ctx, x, y, w, "禁灵魂沙减速", "保留灵魂疾行加速", tech.isNoSoulSandSlow(),
                clipTop, clipBot, mx, my, p, s, hits, () -> {
                    tech.setNoSoulSandSlow(!tech.isNoSoulSandSlow());
                    TechnicalAssistService.saveConfig();
                });

        // 6) 方块透视搜索
        int bsCount = BlockSearchService.state().selectedCount();
        y = drawCompactTechActionRow(ctx, x, y, w, "方块透视", "已选 " + bsCount + " 种 / 命中 " + BlockSearchService.lastTotalMatched(),
                "找块", bsCount > 0, clipTop, clipBot, mx, my, p, s, hits,
                () -> openScreen(new BlockSearchScreen(this, null)));

        // 7) 容器调试标记
        boolean cdOn = ContainerDebugService.isEnabled();
        y = drawCompactTechActionRow(ctx, x, y, w, "容器调试",
                "进度 " + ContainerDebugService.completedMatched() + "/" + ContainerDebugService.totalMatched(),
                cdOn ? "开" : "关", cdOn, clipTop, clipBot, mx, my, p, s, hits,
                ContainerDebugService::toggleEnabled);

        // 8) 仓库物品搜索
        int whCount = WarehouseHighlightStore.getInstance().count();
        y = drawCompactTechActionRow(ctx, x, y, w, "仓库查物", "高亮箱子 " + whCount + " 个",
                "查仓", whCount > 0, clipTop, clipBot, mx, my, p, s, hits,
                () -> openScreen(new WarehouseSearchScreen(this, null)));

        // 9) 自定义快捷命令
        int cmdCount = tech.getCustomCommands().size();
        y = drawCompactTechActionRow(ctx, x, y, w, "自定义命令", "已配置 " + cmdCount + " 条",
                "管理", false, clipTop, clipBot, mx, my, p, s, hits,
                () -> openScreen(new CustomCommandsScreen(this)));

        drawThemedBtn(ctx, x, y + 1, w, 17, "打开生电辅助完整设置…", true, null,
                mx, my, clipTop, clipBot, hits, () -> openScreen(new TechnicalAssistScreen(this)));
        return (y + 18) - sy + 2;
    }

    private int drawCompactTechToggleRow(GuiGraphicsExtractor ctx, int x, int y, int w,
                                         String title, String desc, boolean on,
                                         int clipTop, int clipBot, int mx, int my,
                                         ThemePalette p, BlockThemeAssets.BlockThemeStyle s,
                                         List<HitRect> hits, Runnable toggle) {
        int h = w >= 200 ? 25 : 20;
        drawCardShell(ctx, x, y, w, h, on, clipTop, clipBot, s, p);
        if (y + h >= clipTop && y <= clipBot) {
            VanillaStyle.drawSlotText(ctx, this.font, title, x + 6, y + (w >= 200 ? 3 : 5), s.sheetText());
            if (w >= 200) {
                VanillaStyle.drawSlotText(ctx, this.font, desc, x + 6, y + 13, s.sheetMuted());
            }
            drawSoftTogglePill(ctx, x + w - 36, y + (h - 14) / 2, 31, 14, on ? "开" : "关",
                    on, mx, my, clipTop, clipBot, p, s, hits, toggle);
        }
        return y + h + 2;
    }

    private int drawCompactTechActionRow(GuiGraphicsExtractor ctx, int x, int y, int w,
                                         String title, String status, String btnText, boolean active,
                                         int clipTop, int clipBot, int mx, int my,
                                         ThemePalette p, BlockThemeAssets.BlockThemeStyle s,
                                         List<HitRect> hits, Runnable action) {
        int h = 25;
        drawCardShell(ctx, x, y, w, h, active, clipTop, clipBot, s, p);
        if (y + h >= clipTop && y <= clipBot) {
            VanillaStyle.drawSlotText(ctx, this.font, title, x + 6, y + 3, s.sheetText());
            VanillaStyle.drawSlotText(ctx, this.font, trim(status, Math.max(24, w - 48)), x + 6, y + 13, s.sheetMuted());
            if (btnText.equals("开") || btnText.equals("关")) {
                drawSoftTogglePill(ctx, x + w - 36, y + (h - 14) / 2, 31, 14, btnText,
                        active, mx, my, clipTop, clipBot, p, s, hits, action);
            } else {
                drawSoftStepBtn(ctx, x + w - 38, y + (h - 14) / 2, 33, 14, btnText,
                        mx, my, clipTop, clipBot, p, s, hits, action);
            }
        }
        return y + h + 2;
    }

    /** 适配内容内页（浅羊皮纸 / 暗石板）的卡片底色：彻底修复橡木主题深棕底配深棕字的严重对比度 Bug。 */
    private static int sheetCardBg(BlockThemeAssets.BlockThemeStyle s, boolean hovered) {
        if (s.sheetTextShadow()) {
            // 深板岩暗石板内页：略微提亮的冷灰玻璃层
            return hovered ? 0x26FFFFFF : 0x16FFFFFF;
        }
        // 橡木浅羊皮纸内页：轻微暖米色纸层，保证深棕字高对比清晰可读
        return hovered ? 0x52D8C094 : 0x36EDE0C2;
    }

    private static int sheetCardBorder(BlockThemeAssets.BlockThemeStyle s) {
        return VanillaStyle.withAlpha(s.sheetDivider(), s.sheetTextShadow() ? 0.72f : 0.90f);
    }

    private static int sheetCardActiveBg(BlockThemeAssets.BlockThemeStyle s, ThemePalette p) {
        return VanillaStyle.withAlpha(p.success(), s.sheetTextShadow() ? 0.16f : 0.12f);
    }

    private void drawCardShell(GuiGraphicsExtractor ctx, int x, int y, int w, int h, boolean active,
                               int clipTop, int clipBot, BlockThemeAssets.BlockThemeStyle s, ThemePalette p) {
        if (y + h < clipTop || y > clipBot) {
            return;
        }
        ctx.fill(x, y, x + w, y + h, active ? sheetCardActiveBg(s, p) : sheetCardBg(s, false));
        ctx.outline(x, y, w, h, active
                ? VanillaStyle.withAlpha(p.success(), s.sheetTextShadow() ? 0.65f : 0.50f)
                : sheetCardBorder(s));
        if (active) {
            ctx.fill(x + 1, y + 2, x + 3, y + h - 2, p.success());
        }
    }

    private void drawSoftTogglePill(GuiGraphicsExtractor ctx, int x, int y, int w, int h,
                                    String label, boolean on,
                                    int mx, int my, int clipTop, int clipBot,
                                    ThemePalette p, BlockThemeAssets.BlockThemeStyle s,
                                    List<HitRect> hits, Runnable action) {
        if (y + h < clipTop || y > clipBot || w <= 4) {
            return;
        }
        boolean hov = my >= clipTop && my <= clipBot && mx >= x && mx < x + w && my >= y && my < y + h;
        int bg;
        int border;
        int textColor;
        if (on) {
            bg = hov ? s.toggleOnHoverTop() : p.success();
            border = hov ? s.cornerMain() : s.toggleOnBorder();
            textColor = 0xFFFFFFFF;
        } else {
            // 关闭态改用克制的中性灰棕/石板色，避免把普通“关”画成刺眼报警红
            if (s.sheetTextShadow()) {
                bg = hov ? 0xFF475569 : 0xFF334155;
                border = hov ? 0xFF64748B : 0xFF1E293B;
                textColor = 0xFFCBD5E1;
            } else {
                bg = hov ? 0xFFAE936F : 0xFFC8B28E;
                border = hov ? 0xFF8C6F47 : 0xFFA28A66;
                textColor = 0xFF3B2210;
            }
        }
        ctx.fill(x + 1, y + 1, x + w - 1, y + h - 1, bg);
        ctx.outline(x, y, w, h, border);
        if (s.sheetTextShadow() || on) {
            VanillaStyle.drawCenteredText(ctx, this.font, label,
                    x + w / 2, y + (h - this.font.lineHeight) / 2, textColor);
        } else {
            VanillaStyle.drawSlotCenteredText(ctx, this.font, label,
                    x + w / 2, y + (h - this.font.lineHeight) / 2, textColor);
        }
        int hy0 = Math.max(clipTop, y);
        int hy1 = Math.min(clipBot, y + h);
        if (hy1 > hy0 && action != null) {
            hits.add(new HitRect(x, hy0, w, hy1 - hy0, action, null));
        }
    }

    private void drawSoftChip(GuiGraphicsExtractor ctx, int x, int y, int w, int h,
                              String label, boolean on,
                              int mx, int my, int clipTop, int clipBot,
                              ThemePalette p, BlockThemeAssets.BlockThemeStyle s,
                              List<HitRect> hits, Runnable action) {
        if (y + h < clipTop || y > clipBot || w <= 4) {
            return;
        }
        boolean hov = my >= clipTop && my <= clipBot && mx >= x && mx < x + w && my >= y && my < y + h;
        if (on) {
            ctx.fill(x + 1, y + 1, x + w - 1, y + h - 1, hov ? s.toggleOnHoverTop() : p.success());
            ctx.outline(x, y, w, h, hov ? s.cornerMain() : s.toggleOnBorder());
            VanillaStyle.drawCenteredText(ctx, this.font, trim(label, w - 4),
                    x + w / 2, y + (h - this.font.lineHeight) / 2, 0xFFFFFFFF);
        } else {
            ctx.fill(x + 1, y + 1, x + w - 1, y + h - 1, sheetCardBg(s, hov));
            ctx.outline(x, y, w, h, hov ? p.accent() : sheetCardBorder(s));
            VanillaStyle.drawSlotCenteredText(ctx, this.font, trim(label, w - 4),
                    x + w / 2, y + (h - this.font.lineHeight) / 2, hov ? s.sheetText() : s.sheetMuted());
        }
        int hy0 = Math.max(clipTop, y);
        int hy1 = Math.min(clipBot, y + h);
        if (hy1 > hy0 && action != null) {
            hits.add(new HitRect(x, hy0, w, hy1 - hy0, action, null));
        }
    }

    private void drawSoftStepBtn(GuiGraphicsExtractor ctx, int x, int y, int w, int h,
                                 String label, int mx, int my, int clipTop, int clipBot,
                                 ThemePalette p, BlockThemeAssets.BlockThemeStyle s,
                                 List<HitRect> hits, Runnable action) {
        if (y + h < clipTop || y > clipBot || w <= 4) {
            return;
        }
        boolean hov = my >= clipTop && my <= clipBot && mx >= x && mx < x + w && my >= y && my < y + h;
        ctx.fill(x + 1, y + 1, x + w - 1, y + h - 1,
                s.sheetTextShadow()
                        ? (hov ? 0xFF475569 : 0xFF2D3748)
                        : (hov ? 0xFFD9BE8C : 0xFFE6D4AE));
        ctx.outline(x, y, w, h, hov ? p.accent() : s.sheetBorder());
        VanillaStyle.drawSlotCenteredText(ctx, this.font, label,
                x + w / 2, y + (h - this.font.lineHeight) / 2, s.sheetText());
        int hy0 = Math.max(clipTop, y);
        int hy1 = Math.min(clipBot, y + h);
        if (hy1 > hy0 && action != null) {
            hits.add(new HitRect(x, hy0, w, hy1 - hy0, action, null));
        }
    }

    private int drawEscapeWidget(GuiGraphicsExtractor ctx, int x, int sy, int w, int bodyH,
                                 int clipTop, int clipBot, int mx, int my,
                                 ThemePalette p, BlockThemeAssets.BlockThemeStyle s, List<HitRect> hits) {
        AutoEscapeConfig esc = AutoEscapeManager.getInstance().getConfig();
        HealthMonitorConfig hp = HealthMonitorManager.getInstance().getConfig();
        int rowH = 21;
        drawThemedBtn(ctx, x, sy, w, rowH,
                String.format("虚空逃逸 Y < %.0f", esc.getThreshold()),
                false, esc.isEnabled(), mx, my, clipTop, clipBot, hits, () -> {
                    esc.setEnabled(!esc.isEnabled());
                    esc.save();
                });
        drawThemedBtn(ctx, x, sy + rowH + 4, w, rowH,
                String.format("低血逃逸 HP<=%.0f", hp.getThreshold()),
                false, hp.isEnabled(), mx, my, clipTop, clipBot, hits, () -> {
                    hp.setEnabled(!hp.isEnabled());
                    hp.save();
                });
        int btnY = sy + (rowH + 4) * 2;
        if (bodyH >= 104) {
            VanillaStyle.drawSlotText(ctx, this.font, "虚空命令: " + trim(esc.getCommand(), w - 50), x + 2, btnY, s.sheetMuted());
            VanillaStyle.drawSlotText(ctx, this.font, "低血命令: " + trim(hp.getCommand(), w - 50), x + 2, btnY + 12, s.sheetMuted());
            btnY += 26;
        }
        drawThemedBtn(ctx, x, btnY, w, 17, "详细阈值与日志…", true, null,
                mx, my, clipTop, clipBot, hits, () -> openScreen(new AutoEscapeScreen(this)));
        return (btnY + 17) - sy + 2;
    }

    private int drawContainerDebugWidget(GuiGraphicsExtractor ctx, int x, int sy, int w, int bodyH,
                                         int clipTop, int clipBot, int mx, int my,
                                         ThemePalette p, BlockThemeAssets.BlockThemeStyle s, List<HitRect> hits) {
        boolean on = ContainerDebugService.isEnabled();
        int done = ContainerDebugService.completedMatched();
        int total = ContainerDebugService.totalMatched();
        ContainerDebugState.ScopeMode mode = ContainerDebugService.currentScopeMode();
        String modeLabel = mode == ContainerDebugState.ScopeMode.BOX ? "两点选区" : "半径模式";

        VanillaStyle.drawSlotText(ctx, this.font, modeLabel + "  进度 " + done + "/" + total, x, sy + 1, s.sheetText());
        int barY = sy + 13;
        ctx.fill(x, barY, x + w, barY + 6, s.sheetDivider());
        if (total > 0) {
            int fillW = Math.max(2, (int) ((float) done / total * w));
            ctx.fill(x, barY, x + fillW, barY + 6, done >= total ? 0xFF22C55E : 0xFFE11D48);
        }

        int r1Y = barY + 11;
        int b3W = (w - 8) / 3;
        drawThemedBtn(ctx, x, r1Y, b3W, 19, on ? "透视:开" : "透视:关", false, on,
                mx, my, clipTop, clipBot, hits, ContainerDebugService::toggleEnabled);
        drawThemedBtn(ctx, x + b3W + 4, r1Y, b3W, 19, "设Pos1", false, null,
                mx, my, clipTop, clipBot, hits, ContainerDebugService::setPos1Shortcut);
        drawThemedBtn(ctx, x + (b3W + 4) * 2, r1Y, w - (b3W + 4) * 2, 19, "设Pos2", false, null,
                mx, my, clipTop, clipBot, hits, ContainerDebugService::setPos2Shortcut);

        int r2Y = r1Y + 23;
        if (bodyH >= 112) {
            ContainerDebugState.SelectionBox box = ContainerDebugService.currentSelectionBox();
            String p1 = box != null && box.pos1() != null ? box.pos1().toKey() : "未设置";
            String p2 = box != null && box.pos2() != null ? box.pos2().toKey() : "未设置";
            VanillaStyle.drawSlotText(ctx, this.font, "Pos1: " + p1, x + 2, r2Y, s.sheetMuted());
            VanillaStyle.drawSlotText(ctx, this.font, "Pos2: " + p2, x + 2, r2Y + 11, s.sheetMuted());
            r2Y += 24;
        }
        drawThemedBtn(ctx, x, r2Y, w, 17, "打开容器调试工作台…", true, null,
                mx, my, clipTop, clipBot, hits, () -> openScreen(new ContainerDebugScreen(this)));
        return (r2Y + 17) - sy + 2;
    }

    private int drawBlockSearchWidget(GuiGraphicsExtractor ctx, int x, int sy, int w, int clipTop, int clipBot,
                                      int mx, int my, ThemePalette p, BlockThemeAssets.BlockThemeStyle s,
                                      List<HitRect> hits) {
        int selCount = BlockSearchService.state().selectedCount();
        int matched = BlockSearchService.lastTotalMatched();
        VanillaStyle.drawSlotText(ctx, this.font, "已选 " + selCount + " 种方块", x, sy + 1, s.sheetText());
        VanillaStyle.drawSlotText(ctx, this.font, "当前命中: " + matched + " 处", x, sy + 13, s.sheetMuted());
        int by = sy + 28;
        int hw = (w - 4) / 2;
        drawThemedBtn(ctx, x, by, hw, 19, "找块搜索", true, null,
                mx, my, clipTop, clipBot, hits, () -> openScreen(new BlockSearchScreen(this, null)));
        drawThemedBtn(ctx, x + hw + 4, by, w - hw - 4, 19, "清除高亮", false, null,
                mx, my, clipTop, clipBot, hits, () -> {
                    BlockSearchService.clearAll();
                    ToastWidget.showInfo("已清空方块透视高亮");
                });
        return (by + 19) - sy + 2;
    }

    private int drawWarehouseWidget(GuiGraphicsExtractor ctx, int x, int sy, int w, int clipTop, int clipBot,
                                    int mx, int my, ThemePalette p, BlockThemeAssets.BlockThemeStyle s,
                                    List<HitRect> hits) {
        int chests = WarehouseHighlightStore.getInstance().count();
        VanillaStyle.drawSlotText(ctx, this.font, "高亮箱子: " + chests + " 个", x, sy + 1, s.sheetText());
        VanillaStyle.drawSlotText(ctx, this.font, chests > 0 ? "世界中呼吸穿墙显示" : "去查仓可点亮目标箱", x, sy + 13, s.sheetMuted());
        int by = sy + 28;
        int hw = (w - 4) / 2;
        drawThemedBtn(ctx, x, by, hw, 19, "搜索物品", true, null,
                mx, my, clipTop, clipBot, hits, () -> openScreen(new WarehouseSearchScreen(this, null)));
        drawThemedBtn(ctx, x + hw + 4, by, w - hw - 4, 19, "清空高亮", false, null,
                mx, my, clipTop, clipBot, hits, () -> {
                    WarehouseHighlightStore.getInstance().clear();
                    ToastWidget.showInfo("已清空仓库箱子高亮");
                });
        return (by + 19) - sy + 2;
    }

    private int drawMarkZoneWidget(GuiGraphicsExtractor ctx, int x, int sy, int w, int clipTop, int clipBot,
                                   int mx, int my, ThemePalette p, BlockThemeAssets.BlockThemeStyle s,
                                   List<HitRect> hits) {
        int singleCount = MarkZoneRuntime.singleStore().getZones().size();
        CoopRoomService coop = MarkZoneRuntime.coopOrNull();
        String coopLine = (coop != null && coop.activeRoom() != null)
                ? ("合作房: " + trim(coop.activeRoom().getName(), w - 42))
                : "合作房: 未进入";
        VanillaStyle.drawSlotText(ctx, this.font, "单机标记区: " + singleCount + " 个", x, sy + 1, s.sheetText());
        VanillaStyle.drawSlotText(ctx, this.font, coopLine, x, sy + 13, s.sheetMuted());
        int by = sy + 28;
        drawThemedBtn(ctx, x, by, w, 19, "打开标记区管理…", true, null,
                mx, my, clipTop, clipBot, hits, () -> openScreen(new MarkZoneScreen(this)));
        return (by + 19) - sy + 2;
    }

    private int drawWardrobeWidget(GuiGraphicsExtractor ctx, int x, int sy, int w, int clipTop, int clipBot,
                                   int mx, int my, ThemePalette p, BlockThemeAssets.BlockThemeStyle s,
                                   List<HitRect> hits) {
        int worn = LocalLoadout.getInstance().snapshot().size();
        int total = CosmeticRegistry.getInstance().size();
        VanillaStyle.drawSlotText(ctx, this.font, "当前穿戴: " + worn + " 件", x, sy + 1, s.sheetText());
        VanillaStyle.drawSlotText(ctx, this.font, "本地已装: " + total + " 件时装", x, sy + 13, s.sheetMuted());
        int by = sy + 28;
        drawThemedBtn(ctx, x, by, w, 19, "打开 3D 时装衣柜…", true, null,
                mx, my, clipTop, clipBot, hits, WardrobeScreen::open);
        return (by + 19) - sy + 2;
    }

    private int drawPingWidget(GuiGraphicsExtractor ctx, int x, int sy, int w, int clipTop, int clipBot,
                               int mx, int my, ThemePalette p, BlockThemeAssets.BlockThemeStyle s,
                               List<HitRect> hits) {
        ToolsConfig cfg = ToolsClient.getInstance().getConfig();
        boolean on = cfg.getPing().isEnabled();
        VanillaStyle.drawSlotText(ctx, this.font, "快捷键: " + ToolsKeyMappings.pingKeyName(), x, sy + 1, s.sheetMuted());
        int by = sy + 15;
        drawThemedBtn(ctx, x, by, w, 19, on ? "快捷标点: 已开启" : "快捷标点: 已关闭", false, on,
                mx, my, clipTop, clipBot, hits, () -> {
                    cfg.getPing().setEnabled(!on);
                    cfg.save();
                });
        drawThemedBtn(ctx, x, by + 23, w, 16, "标点详细设置…", true, null,
                mx, my, clipTop, clipBot, hits,
                () -> openScreen(new UnifiedConfigScreen(this, ConfigEntry.TabCategory.PING)));
        return (by + 39) - sy + 2;
    }

    private int drawEmoteWidget(GuiGraphicsExtractor ctx, int x, int sy, int w, int clipTop, int clipBot,
                                int mx, int my, ThemePalette p, BlockThemeAssets.BlockThemeStyle s,
                                List<HitRect> hits) {
        ToolsConfig cfg = ToolsClient.getInstance().getConfig();
        boolean on = cfg.getCommon().isEmotesEnabled();
        VanillaStyle.drawSlotText(ctx, this.font, "快捷键: " + ToolsKeyMappings.emoteWheelKeyName(), x, sy + 1, s.sheetMuted());
        int by = sy + 15;
        int hw = (w - 4) / 2;
        drawThemedBtn(ctx, x, by, hw, 19, on ? "显示:开" : "显示:关", false, on,
                mx, my, clipTop, clipBot, hits, () -> {
                    cfg.getCommon().setEmotesEnabled(!on);
                    cfg.save();
                });
        drawThemedBtn(ctx, x + hw + 4, by, w - hw - 4, 19, "表情托盘", true, null,
                mx, my, clipTop, clipBot, hits, () -> EmoteService.getInstance().openWheel());
        return (by + 19) - sy + 2;
    }

    private int drawKeymapWidget(GuiGraphicsExtractor ctx, int x, int sy, int w, int clipTop, int clipBot,
                                 ThemePalette p, BlockThemeAssets.BlockThemeStyle s) {
        List<ToolsKeyMappings.BindingDescriptor> list = ToolsKeyMappings.describeBindings();
        if (list.isEmpty()) {
            VanillaStyle.drawSlotText(ctx, this.font, "暂未绑定任何快捷键", x, sy + 2, s.sheetMuted());
            return 18;
        }
        int rowH = 14;
        int y = sy;
        for (ToolsKeyMappings.BindingDescriptor d : list) {
            if (y + rowH >= clipTop && y <= clipBot) {
                String combo = d.displayCombo();
                int cw = this.font.width(combo) + 6;
                ctx.fill(x, y, x + w, y + rowH - 1, sheetCardBg(s, false));
                VanillaStyle.drawSlotText(ctx, this.font, trim(d.actionName(), Math.max(20, w - cw - 6)),
                        x + 3, y + 2, s.sheetText());
                ctx.fill(x + w - cw, y + 1, x + w - 1, y + rowH - 2, s.keyBoundBg());
                ctx.outline(x + w - cw, y + 1, cw - 1, rowH - 3, s.keyBoundBorder());
                VanillaStyle.drawCenteredText(ctx, this.font, combo, x + w - cw / 2 - 1, y + 2, 0xFFFFFFFF);
            }
            y += rowH;
        }
        return y - sy;
    }

    // ==================== 通用主题化组件绘制原语 ====================

    private void drawThemedBtn(GuiGraphicsExtractor ctx, int x, int y, int w, int h,
                               String label, boolean accented, Boolean toggleState,
                               int mx, int my, int clipTop, int clipBot,
                               List<HitRect> hits, Runnable action) {
        if (y + h < clipTop || y > clipBot || w <= 4) {
            return;
        }
        boolean hov = my >= clipTop && my <= clipBot && mx >= x && mx < x + w && my >= y && my < y + h;
        BlockThemeRenderer.drawButton(ctx, x, y, w, h, hov, accented, false, true, toggleState, 1.0f);
        VanillaStyle.drawCenteredText(ctx, this.font, trim(label, w - 8),
                x + w / 2, y + (h - this.font.lineHeight) / 2, 0xFFFFFFFF);
        int hy0 = Math.max(clipTop, y);
        int hy1 = Math.min(clipBot, y + h);
        if (hy1 > hy0 && action != null) {
            hits.add(new HitRect(x, hy0, w, hy1 - hy0, action, null));
        }
    }

    private void drawFilterPill(GuiGraphicsExtractor ctx, int x, int y, int w, int h,
                                String label, boolean selected, int activeAccent,
                                int mx, int my, int clipTop, int clipBot,
                                ThemePalette p, BlockThemeAssets.BlockThemeStyle s,
                                List<HitRect> hits, Runnable action) {
        if (y + h < clipTop || y > clipBot) {
            return;
        }
        boolean hov = my >= clipTop && my <= clipBot && mx >= x && mx < x + w && my >= y && my < y + h;
        if (selected) {
            ctx.fill(x, y, x + w, y + h, VanillaStyle.withAlpha(activeAccent, 0.85f));
            ctx.outline(x, y, w, h, 0xFFFFFFFF);
            VanillaStyle.drawCenteredText(ctx, this.font, label, x + w / 2, y + (h - this.font.lineHeight) / 2, 0xFFFFFFFF);
        } else {
            ctx.fill(x, y, x + w, y + h, sheetCardBg(s, hov));
            ctx.outline(x, y, w, h, hov ? activeAccent : sheetCardBorder(s));
            VanillaStyle.drawSlotCenteredText(ctx, this.font, label, x + w / 2, y + (h - this.font.lineHeight) / 2,
                    hov ? s.sheetText() : s.sheetMuted());
        }
        hits.add(new HitRect(x, Math.max(clipTop, y), w, Math.min(clipBot, y + h) - Math.max(clipTop, y), action, null));
    }

    // ==================== 组件库下拉抽屉（明确分区：已收藏 vs 其他） ====================

    private void drawWidgetPicker(GuiGraphicsExtractor ctx, int mouseX, int mouseY,
                                  ThemePalette p, BlockThemeAssets.BlockThemeStyle s) {
        pickerButtons.clear();
        ctx.fill(pickerX + 3, pickerY + 4, pickerX + pickerW + 3, pickerY + pickerH + 4, 0x66000000);
        BlockThemeRenderer.drawSheetPanel(ctx, pickerX, pickerY + 20, pickerW, pickerH - 20, 0.98f);
        BlockThemeRenderer.drawSurface(ctx, pickerX + 1, pickerY + 1, pickerW - 2, 19,
                p.headerBgTop(), p.headerBgBottom(), 1.0f);
        ctx.outline(pickerX, pickerY, pickerW, pickerH, p.accent());

        VanillaStyle.drawText(ctx, this.font, "小组件库 · 收藏置顶到顶栏左侧", pickerX + 8, pickerY + 6, p.textPrimary());
        int closeX = pickerX + pickerW - 18;
        boolean closeHov = mouseX >= closeX && mouseX < closeX + 14 && mouseY >= pickerY + 3 && mouseY < pickerY + 17;
        GameBarIcons.drawClose(ctx, closeX + 4, pickerY + 7, closeHov ? 0xFFFF7B72 : p.textPrimary());
        pickerButtons.add(new HitRect(closeX, pickerY + 3, 14, 14, () -> {
            showPicker = false;
            topBarDirty = true;
        }, null));

        int listTop = pickerY + 22;
        int listBot = pickerY + pickerH - 4;
        int listH = listBot - listTop;
        int y = listTop + 2 - pickerScroll;
        int rowW = pickerW - 14;
        int rx = pickerX + 6;

        ctx.enableScissor(pickerX + 1, listTop, pickerX + pickerW - 1, listBot);

        List<GameBarWidgetDef> favDefs = new ArrayList<>();
        List<GameBarWidgetDef> otherDefs = new ArrayList<>();
        for (GameBarWidgetDef def : GameBarWidgetDef.ALL) {
            GameBarWindowState ws = layout.windows.get(def.id());
            if (ws != null && ws.favorite) {
                favDefs.add(def);
            } else {
                otherDefs.add(def);
            }
        }

        if (!favDefs.isEmpty()) {
            y = drawPickerSection(ctx, "已收藏（固定在顶栏左侧）", favDefs, rx, y, rowW, listTop, listBot, mouseX, mouseY, p, s);
        }
        if (!otherDefs.isEmpty()) {
            y = drawPickerSection(ctx, "更多功能小组件", otherDefs, rx, y + 4, rowW, listTop, listBot, mouseX, mouseY, p, s);
        }

        List<WaypointGroup> groups = waypointManager().getGroups();
        if (!groups.isEmpty()) {
            y += 6;
            if (y + 12 >= listTop && y <= listBot) {
                VanillaStyle.drawSlotText(ctx, this.font, "路径点分组独立小窗", rx, y, s.sheetMuted());
            }
            y += 13;
            for (WaypointGroup g : groups) {
                String wid = GameBarWidgetDef.groupWidgetId(g.getId());
                GameBarWindowState ws = layout.windows.get(wid);
                boolean vis = ws != null && ws.visible;
                int rowH = 20;
                if (y + rowH >= listTop && y <= listBot) {
                    boolean grpFav = layout.isFavoriteGroup(g.getId());
                    ctx.fill(rx, y, rx + rowW, y + rowH - 2, sheetCardBg(s, false));
                    ctx.outline(rx, y, rowW, rowH - 2, sheetCardBorder(s));
                    ctx.fill(rx + 2, y + 3, rx + 5, y + rowH - 5, grpFav ? 0xFFF59E0B : 0xFF38BDF8);
                    VanillaStyle.drawSlotText(ctx, this.font,
                            trim(g.getName() + " (" + g.getWaypointCount() + ")", rowW - 68),
                            rx + 9, y + 4, s.sheetText());
                    // 星标显示是否已在「路径点」页收藏到主页
                    int starX = rx + rowW - 58;
                    GameBarIcons.drawStar(ctx, starX + 4, y + 5, grpFav, grpFav ? 0xFFF59E0B : s.sheetMuted());
                    final String gid = g.getId();
                    pickerButtons.add(new HitRect(starX, Math.max(listTop, y), 15,
                            Math.min(listBot, y + rowH - 2) - Math.max(listTop, y),
                            () -> {
                                boolean next = layout.toggleFavoriteGroup(gid);
                                layout.syncFavoriteGroupWindows(buildGroupItemCounts(), this.width, this.height, workTop, workBottom);
                                layoutDirty = true;
                                saveLayoutIfDirty();
                                ToastWidget.showInfo(next
                                        ? ("已收藏分组「" + g.getName() + "」→ 已作为独立小窗显示")
                                        : ("已取消收藏分组「" + g.getName() + "」"));
                            }, null));
                    int togX = rx + rowW - 40;
                    int togW = 38;
                    BlockThemeRenderer.drawButton(ctx, togX, y + 2, togW, rowH - 6, false, vis, false, true,
                            vis ? Boolean.TRUE : null, 1.0f);
                    VanillaStyle.drawCenteredText(ctx, this.font, vis ? "已显示" : "显示",
                            togX + togW / 2, y + 4, 0xFFFFFFFF);
                    pickerButtons.add(new HitRect(togX, Math.max(listTop, y + 2), togW,
                            Math.min(listBot, y + rowH - 4) - Math.max(listTop, y + 2),
                            () -> {
                                boolean next = layout.toggleFavoriteGroup(gid);
                                layout.syncFavoriteGroupWindows(buildGroupItemCounts(), this.width, this.height, workTop, workBottom);
                                layoutDirty = true;
                                saveLayoutIfDirty();
                                ToastWidget.showInfo(next
                                        ? ("已显示独立分组小窗「" + g.getName() + "」")
                                        : ("已隐藏分组小窗「" + g.getName() + "」"));
                            }, null));
                }
                y += rowH;
            }
        }

        ctx.disableScissor();

        int contentH = (y + pickerScroll) - (listTop + 2);
        this.pickerMaxScroll = Math.max(0, contentH - listH);
        this.pickerScroll = Math.max(0, Math.min(pickerMaxScroll, pickerScroll));
        if (pickerMaxScroll > 0) {
            int trackX = pickerX + pickerW - 5;
            int thumbH = Math.max(14, (int) ((float) listH * listH / contentH));
            int thumbY = listTop + (int) ((float) pickerScroll / pickerMaxScroll * (listH - thumbH));
            ctx.fill(trackX, listTop, trackX + 2, listBot, s.sheetDivider());
            ctx.fill(trackX, thumbY, trackX + 2, thumbY + thumbH, p.accent());
        }
    }

    private int drawPickerSection(GuiGraphicsExtractor ctx, String title, List<GameBarWidgetDef> defs,
                                  int rx, int y, int rowW, int listTop, int listBot,
                                  int mouseX, int mouseY, ThemePalette p, BlockThemeAssets.BlockThemeStyle s) {
        if (y + 12 >= listTop && y <= listBot) {
            VanillaStyle.drawSlotText(ctx, this.font, title, rx, y, s.sheetMuted());
        }
        y += 13;
        for (GameBarWidgetDef def : defs) {
            GameBarWindowState ws = layout.windows.get(def.id());
            boolean vis = ws != null && ws.visible;
            boolean fav = ws != null && ws.favorite;
            int rowH = 22;
            if (y + rowH >= listTop && y <= listBot) {
                boolean hov = mouseX >= rx && mouseX < rx + rowW && mouseY >= Math.max(listTop, y) && mouseY < Math.min(listBot, y + rowH);
                ctx.fill(rx, y, rx + rowW, y + rowH - 2, sheetCardBg(s, hov));
                ctx.outline(rx, y, rowW, rowH - 2, sheetCardBorder(s));
                ctx.fill(rx + 2, y + 3, rx + 5, y + rowH - 5, 0xFF000000 | def.accentRgb());
                VanillaStyle.drawSlotText(ctx, this.font, def.title(), rx + 9, y + 4, s.sheetText());
                VanillaStyle.drawSlotText(ctx, this.font, def.category(), rx + 9 + this.font.width(def.title()) + 5, y + 4, s.sheetMuted());

                int starX = rx + rowW - 58;
                GameBarIcons.drawStar(ctx, starX + 4, y + 6, fav, fav ? 0xFFF59E0B : s.sheetMuted());
                pickerButtons.add(new HitRect(starX, Math.max(listTop, y), 15,
                        Math.min(listBot, y + rowH - 2) - Math.max(listTop, y),
                        () -> toggleFavorite(def.id()), null));

                int togX = rx + rowW - 40;
                int togW = 38;
                BlockThemeRenderer.drawButton(ctx, togX, y + 2, togW, rowH - 6, false, vis, false, true,
                        vis ? Boolean.TRUE : null, 1.0f);
                VanillaStyle.drawCenteredText(ctx, this.font, vis ? "已显示" : "添加",
                        togX + togW / 2, y + 5, 0xFFFFFFFF);
                pickerButtons.add(new HitRect(togX, Math.max(listTop, y + 2), togW,
                        Math.min(listBot, y + rowH - 4) - Math.max(listTop, y + 2),
                        () -> toggleWidget(def.id()), null));
            }
            y += rowH;
        }
        return y;
    }

    // ==================== 底部编辑坞与提示 ====================

    private void drawEditDock(GuiGraphicsExtractor ctx, int mouseX, int mouseY,
                              ThemePalette p, BlockThemeAssets.BlockThemeStyle s) {
        record DockAct(String label, boolean accent, Boolean toggle, Runnable run) {}
        List<DockAct> actions = List.of(
                new DockAct(layout.gridSnap ? "松手吸附: 开" : "松手吸附: 关", false, layout.gridSnap, () -> {
                    layout.gridSnap = !layout.gridSnap;
                    layoutDirty = true;
                    saveLayoutIfDirty();
                }),
                new DockAct(String.format("透明: %d%%", Math.round(layout.panelOpacity * 100)), false, null, () -> {
                    int idx = 0;
                    for (int i = 0; i < OPACITY_PRESETS.length; i++) {
                        if (Math.abs(OPACITY_PRESETS[i] - layout.panelOpacity) < 0.03f) {
                            idx = (i + 1) % OPACITY_PRESETS.length;
                            break;
                        }
                    }
                    layout.panelOpacity = OPACITY_PRESETS[idx];
                    layoutDirty = true;
                    saveLayoutIfDirty();
                }),
                new DockAct("仅看收藏", false, null, () -> {
                    int n = layout.applyFavoritesOnlyView(this.width, workTop, workBottom);
                    layoutDirty = true;
                    saveLayoutIfDirty();
                    topBarDirty = true;
                    ToastWidget.showInfo("已切换为仅显示收藏窗口（共 " + n + " 个）");
                }),
                new DockAct("整齐排布", false, null, () -> {
                    layout.autoArrangeVisible(this.width, this.height, workTop, workBottom);
                    layoutDirty = true;
                    saveLayoutIfDirty();
                    ToastWidget.showInfo("已整齐排布当前可见窗口");
                }),
                new DockAct("重置默认", false, null, () -> {
                    layout.applyDefaultLayout(this.width, this.height, workTop, workBottom);
                    layoutDirty = true;
                    saveLayoutIfDirty();
                    topBarDirty = true;
                    ToastWidget.showInfo("已恢复默认 Game Bar 主页排版");
                }),
                new DockAct("添加组件", true, null, () -> {
                    showPicker = true;
                    pickerScroll = 0;
                    layoutPicker();
                    topBarDirty = true;
                })
        );

        int gap = 4;
        int totalW = 10;
        List<Integer> widths = new ArrayList<>();
        for (DockAct a : actions) {
            int bw = this.font.width(a.label) + 12;
            widths.add(bw);
            totalW += bw + gap;
        }
        totalW += 2;
        int dockH = 26;
        int dockX = Math.max(4, (this.width - totalW) / 2);
        int dockY = this.height - dockH - 6;

        ctx.fill(dockX + 2, dockY + 3, dockX + totalW + 2, dockY + dockH + 3, 0x58000000);
        BlockThemeRenderer.drawSurface(ctx, dockX + 1, dockY + 1, totalW - 2, dockH - 2,
                p.headerBgTop(), p.headerBgBottom(), 0.96f);
        ctx.outline(dockX, dockY, totalW, dockH, p.accent());

        int bx = dockX + 6;
        int by = dockY + 4;
        for (int i = 0; i < actions.size(); i++) {
            DockAct a = actions.get(i);
            int bw = widths.get(i);
            boolean hov = mouseX >= bx && mouseX < bx + bw && mouseY >= by && mouseY < by + 18;
            BlockThemeRenderer.drawButton(ctx, bx, by, bw, 18, hov, a.accent, false, true, a.toggle, 1.0f);
            VanillaStyle.drawCenteredText(ctx, this.font, a.label, bx + bw / 2,
                    by + (18 - this.font.lineHeight) / 2, 0xFFFFFFFF);
            dockButtons.add(new HitRect(bx, by, bw, 18, a.run, null));
            bx += bw + gap;
        }
    }

    private void drawStatusHint(GuiGraphicsExtractor ctx, ThemePalette p) {
        String text = layout.locked
                ? "布局已锁定 · 点顶栏锁图标解锁丝滑拖动与缩放"
                : "丝滑拖动标题栏 · 拖边缘/右下角缩放 · 星标收藏置顶到顶栏左侧";
        VanillaStyle.drawCenteredText(ctx, this.font, text, this.width / 2, this.height - 12,
                VanillaStyle.withAlpha(p.textPrimary(), 0.78f));
    }

    private void drawSimpleTooltip(GuiGraphicsExtractor ctx, String tip, int mx, int my, ThemePalette p) {
        int tw = this.font.width(tip) + 10;
        int th = 16;
        int tx = Math.min(this.width - tw - 4, mx + 10);
        int ty = Math.min(this.height - th - 4, my + 12);
        ctx.fill(tx, ty, tx + tw, ty + th, 0xEE14110E);
        ctx.outline(tx, ty, tw, th, p.accent());
        VanillaStyle.drawText(ctx, this.font, tip, tx + 5, ty + 4, 0xFFFFFFFF);
    }

    // ==================== 鼠标与键盘交互 ====================

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        double mx = event.x();
        double my = event.y();
        int btn = event.button();

        for (TopItem item : topItems) {
            if (item.contains(mx, my)) {
                if (btn == LEFT_BUTTON && item.action != null) {
                    item.action.run();
                    return true;
                }
                if (btn == RIGHT_BUTTON && item.rightAction != null) {
                    item.rightAction.run();
                    return true;
                }
                return true;
            }
        }

        if (showPicker) {
            if (mx >= pickerX && mx < pickerX + pickerW && my >= pickerY && my < pickerY + pickerH) {
                if (btn == LEFT_BUTTON) {
                    for (HitRect h : pickerButtons) {
                        if (h.contains(mx, my)) {
                            h.action.run();
                            return true;
                        }
                    }
                }
                return true;
            } else {
                showPicker = false;
                topBarDirty = true;
            }
        }

        if (editMode && btn == LEFT_BUTTON) {
            for (HitRect h : dockButtons) {
                if (h.contains(mx, my)) {
                    h.action.run();
                    return true;
                }
            }
        }

        List<GameBarWindowState> visible = layout.orderedVisibleWindows();
        for (int i = visible.size() - 1; i >= 0; i--) {
            GameBarWindowState ws = visible.get(i);
            int wh = ws.collapsed ? HEADER_H : ws.height;

            if (!layout.locked && btn == LEFT_BUTTON) {
                GameBarLayoutConfig.ResizeEdge edge = GameBarLayoutConfig.detectResizeEdge(
                        mx, my, ws.x, ws.y, ws.width, wh, ws.collapsed, EDGE_TOL, CORNER_SIZE);
                if (edge != GameBarLayoutConfig.ResizeEdge.NONE) {
                    layout.bringToFront(ws.id);
                    pressedWindow = ws;
                    resizingEdge = edge;
                    pressX = mx;
                    pressY = my;
                    startWinW = ws.width;
                    startWinH = ws.height;
                    return true;
                }
            }

            if (mx >= ws.x && mx < ws.x + ws.width && my >= ws.y && my < ws.y + wh) {
                layout.bringToFront(ws.id);
                List<HitRect> hits = windowHits.get(ws.id);
                if (btn == LEFT_BUTTON && hits != null) {
                    for (HitRect h : hits) {
                        if (h.contains(mx, my)) {
                            h.action.run();
                            return true;
                        }
                    }
                }
                if (my < ws.y + HEADER_H) {
                    if (btn == RIGHT_BUTTON) {
                        openFullScreenFor(ws.id);
                        return true;
                    }
                    if (btn == LEFT_BUTTON && !layout.locked) {
                        pressedWindow = ws;
                        headerPressed = true;
                        draggingWindow = false;
                        pressX = mx;
                        pressY = my;
                        startWinX = ws.x;
                        startWinY = ws.y;
                        return true;
                    }
                }
                return true;
            }
        }
        return super.mouseClicked(event, doubled);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (pressedWindow == null) {
            return super.mouseDragged(event, dx, dy);
        }
        double mx = event.x();
        double my = event.y();

        // 1:1 丝滑缩放（不中途跳格！）
        if (resizingEdge != GameBarLayoutConfig.ResizeEdge.NONE) {
            int minW = GameBarWidgetDef.minWidthFor(pressedWindow.id);
            int minH = GameBarWidgetDef.minHeightFor(pressedWindow.id);
            int newW = startWinW;
            int newH = startWinH;
            if (resizingEdge == GameBarLayoutConfig.ResizeEdge.RIGHT
                    || resizingEdge == GameBarLayoutConfig.ResizeEdge.CORNER) {
                newW = (int) Math.round(startWinW + (mx - pressX));
            }
            if (resizingEdge == GameBarLayoutConfig.ResizeEdge.BOTTOM
                    || resizingEdge == GameBarLayoutConfig.ResizeEdge.CORNER) {
                newH = (int) Math.round(startWinH + (my - pressY));
            }
            pressedWindow.width = Math.max(minW, Math.min(this.width - pressedWindow.x - 2, newW));
            pressedWindow.height = Math.max(minH, Math.min(workBottom - pressedWindow.y, newH));
            layoutDirty = true;
            return true;
        }

        // 1:1 丝滑移动（不中途跳格！若开启松手吸附，仅在 mouseReleased 对齐）
        if (headerPressed) {
            if (!draggingWindow && Math.hypot(mx - pressX, my - pressY) >= DRAG_DEADZONE) {
                draggingWindow = true;
            }
            if (draggingWindow) {
                pressedWindow.x = (int) Math.round(startWinX + (mx - pressX));
                pressedWindow.y = (int) Math.round(startWinY + (my - pressY));
                GameBarLayoutConfig.clampWindow(pressedWindow, this.width, workTop, workBottom,
                        GameBarWidgetDef.minWidthFor(pressedWindow.id),
                        GameBarWidgetDef.minHeightFor(pressedWindow.id),
                        HEADER_H);
                layoutDirty = true;
            }
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (pressedWindow != null) {
            // 若开启松手吸附，此时轻柔对齐到网格
            if (layout.gridSnap) {
                if (draggingWindow) {
                    pressedWindow.x = layout.snap(pressedWindow.x);
                    pressedWindow.y = layout.snap(pressedWindow.y);
                } else if (resizingEdge != GameBarLayoutConfig.ResizeEdge.NONE) {
                    pressedWindow.width = Math.max(GameBarWidgetDef.minWidthFor(pressedWindow.id),
                            layout.snap(pressedWindow.width));
                    pressedWindow.height = Math.max(GameBarWidgetDef.minHeightFor(pressedWindow.id),
                            layout.snap(pressedWindow.height));
                }
                GameBarLayoutConfig.clampWindow(pressedWindow, this.width, workTop, workBottom,
                        GameBarWidgetDef.minWidthFor(pressedWindow.id),
                        GameBarWidgetDef.minHeightFor(pressedWindow.id),
                        HEADER_H);
            }
            pressedWindow = null;
            headerPressed = false;
            draggingWindow = false;
            resizingEdge = GameBarLayoutConfig.ResizeEdge.NONE;
            saveLayoutIfDirty();
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double hx, double vy) {
        int step = (int) Math.signum(vy) * -22;
        if (step == 0) {
            return false;
        }
        if (showPicker && mx >= pickerX && mx < pickerX + pickerW && my >= pickerY && my < pickerY + pickerH) {
            pickerScroll = Math.max(0, Math.min(pickerMaxScroll, pickerScroll + step));
            return true;
        }
        List<GameBarWindowState> visible = layout.orderedVisibleWindows();
        for (int i = visible.size() - 1; i >= 0; i--) {
            GameBarWindowState ws = visible.get(i);
            int wh = ws.collapsed ? HEADER_H : ws.height;
            if (!ws.collapsed && mx >= ws.x && mx < ws.x + ws.width && my >= ws.y + HEADER_H && my < ws.y + wh) {
                int max = windowMaxScrolls.getOrDefault(ws.id, 0);
                if (max > 0) {
                    int next = Math.max(0, Math.min(max, windowScrolls.getOrDefault(ws.id, 0) + step));
                    windowScrolls.put(ws.id, next);
                    return true;
                }
            }
        }
        return super.mouseScrolled(mx, my, hx, vy);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.key() == InputConstants.KEY_ESCAPE) {
            if (showPicker) {
                showPicker = false;
                topBarDirty = true;
                return true;
            }
            if (editMode) {
                toggleEditMode();
                return true;
            }
            onClose();
            return true;
        }
        return super.keyPressed(event);
    }

    // ==================== 跳转与辅助 ====================

    private int countExistingFavoriteWaypoints(WaypointManager wm) {
        int n = 0;
        for (WaypointGroup g : wm.getGroups()) {
            for (Waypoint wp : g.getWaypoints()) {
                if (layout.isFavoriteWaypoint(wp.getId())) {
                    n++;
                }
            }
        }
        return n;
    }

    private void openFullScreenFor(String id) {
        if (GameBarWidgetDef.isGroupWidget(id)
                || GameBarWidgetDef.ID_WAYPOINTS.equals(id)
                || GameBarWidgetDef.ID_FAV_WAYPOINTS.equals(id)) {
            openScreen(new WaypointScreen(this));
        } else if (GameBarWidgetDef.ID_TECHNICAL.equals(id)) {
            openScreen(new TechnicalAssistScreen(this));
        } else if (GameBarWidgetDef.ID_ESCAPE.equals(id)) {
            openScreen(new AutoEscapeScreen(this));
        } else if (GameBarWidgetDef.ID_CONTAINER_DEBUG.equals(id)) {
            openScreen(new ContainerDebugScreen(this));
        } else if (GameBarWidgetDef.ID_BLOCK_SEARCH.equals(id)) {
            openScreen(new BlockSearchScreen(this, null));
        } else if (GameBarWidgetDef.ID_WAREHOUSE.equals(id)) {
            openScreen(new WarehouseSearchScreen(this, null));
        } else if (GameBarWidgetDef.ID_MARKZONE.equals(id)) {
            openScreen(new MarkZoneScreen(this));
        } else if (GameBarWidgetDef.ID_WARDROBE.equals(id)) {
            WardrobeScreen.open();
        } else if (GameBarWidgetDef.ID_EMOTE.equals(id)) {
            EmoteService.getInstance().openWheel();
        } else if (GameBarWidgetDef.ID_KEYMAP.equals(id)) {
            openScreen(new KeymapMemoryScreen(this));
        } else if (GameBarWidgetDef.ID_PING.equals(id)) {
            openScreen(new UnifiedConfigScreen(this, ConfigEntry.TabCategory.PING));
        }
    }

    private void openScreen(Screen screen) {
        saveLayoutIfDirty();
        if (this.minecraft != null && this.minecraft.gui != null) {
            this.minecraft.gui.setScreen(screen);
        }
    }

    private WaypointManager waypointManager() {
        return ToolsClient.getInstance().getWaypointManager();
    }

    private String trim(String text, int maxW) {
        if (text == null || text.isEmpty() || this.font.width(text) <= maxW) {
            return text == null ? "" : text;
        }
        String ell = "..";
        int ellW = this.font.width(ell);
        if (maxW <= ellW) {
            return this.font.plainSubstrByWidth(text, Math.max(4, maxW));
        }
        return this.font.plainSubstrByWidth(text, maxW - ellW) + ell;
    }
}
