package com.venus.tools.waypoint.gui;

import com.venus.tools.ToolsClient;
import com.venus.tools.common.config.ToolsConfig;
import com.venus.tools.common.gui.ConfirmScreen;
import com.venus.tools.common.gui.BlockThemeRenderer;
import com.venus.tools.common.gui.UIState;
import com.venus.tools.common.gui.VanillaStyle;
import com.venus.tools.common.gui.component.ThemedButton;
import com.venus.tools.common.gui.component.ToastWidget;
import com.venus.tools.common.config.ConfigEntry;
import com.venus.tools.common.gui.UnifiedConfigScreen;
import com.venus.tools.escape.gui.AutoEscapeScreen;
import com.venus.tools.waypoint.TeleportService;
import com.venus.tools.waypoint.Waypoint;
import com.venus.tools.waypoint.WaypointFilters;
import com.venus.tools.waypoint.WaypointGroup;
import com.venus.tools.waypoint.WaypointIO;
import com.venus.tools.waypoint.WaypointManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.Component;

import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * 路径点管理工作台 —— ClickGUI 自由浮窗多栏交互（支持 MC 原版风格与深绿风格切换）。
 *
 * <p>核心交互约定：
 * <ul>
 *   <li>每个路径点分组是一个独立可拖拽浮窗，支持自由摆放并持久化到 {@link UIState}；</li>
 *   <li>严守 4px 拖拽死区：鼠标按下标题栏移动不足 4px 视为纯点击（原地展开/折叠，绝不漂移坐标）；</li>
 *   <li>组内条目单击传送、按住垂直拖动超过 5px 即可组内排序，右键唤出上下文菜单。</li>
 * </ul>
 */
public class WaypointScreen extends Screen {

    // ---- 布局与交互常量 ----
    private static final int LEFT_BUTTON = 1;
    private static final int RIGHT_BUTTON = 3;

    private static final int DEFAULT_WIN_WIDTH = 124;
    private static final int WIN_HEADER_H = 16;
    private static final int WIN_ROW_H = 15;
    private static final int WIN_DEFAULT_MAX_BODY_H = 176;
    private static final int WIN_GAP_X = 6;
    private static final int WIN_GAP_Y = 8;

    private static final double DRAG_DEADZONE_PX = 4.0;
    private static final double ITEM_DRAG_DEADZONE_PX = 5.0;

    private static final String WINDOW_KEY_PREFIX = "wp_";
    private static final Set<String> BUILTIN_CONFIG_JSON_NAMES = Set.of(
            "config.json", "waypoints.json", "waypoints.backup.json",
            "auto_escape.json", "health_monitor.json",
            "tool_windows.json", "ui_state.json", "gamebar_layout.json", "session.json", "loadout.json",
            "wardrobe.json", "trusted_keys.json", "pack_catalog.json", "pack-catalog.json",
            "keymap_notes.json", "keymap_notes.backup.json", "vmtools.json"
    );

    private static final ScheduledExecutorService CONFIRM_EXECUTOR =
            Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "VMTools-AutoConfirm");
                t.setDaemon(true);
                return t;
            });

    // ---- 管理器与状态 ----
    private final Screen parent;
    private final WaypointManager manager;
    private final UIState uiState;
    private final com.venus.tools.home.GameBarLayoutConfig gameBarLayout;
    private final List<GroupWindow> windows = new ArrayList<>();
    private static java.util.concurrent.ScheduledFuture<?> pendingConfirmFuture = null;

    /** 断开连接/退服时取消尚未发出的自动确认传送任务。 */
    public static void cancelPendingConfirm() {
        java.util.concurrent.ScheduledFuture<?> f = pendingConfirmFuture;
        pendingConfirmFuture = null;
        if (f != null && !f.isDone()) {
            f.cancel(false);
        }
    }

    private EditBox searchField;
    private Button clearSearchBtn;
    private String searchKeyword = "";

    private Button enderchestBtn;
    private Button backBtn;
    private Button undoLayoutBtn;
    private final WaypointLayoutHistory layoutHistory = WaypointLayoutHistory.session();
    private WaypointLayoutHistory.LayoutSnapshot dragStartSnapshot = null;

    private int workTop;
    private int workBottom;
    private int topBarHeight;
    private int topBarBgX;
    private int topBarBgY;
    private int topBarBgW;
    private int topBarBgH;

    // 浮窗拖拽（带死区保护）
    private GroupWindow pressedHeaderWindow = null;
    private double headerPressX = 0;
    private double headerPressY = 0;
    private int headerWinStartX = 0;
    private int headerWinStartY = 0;
    private boolean headerDragging = false;

    // 组内路径点点击/拖拽排序状态
    private GroupWindow pressedItemWindow = null;
    private Waypoint pressedItem = null;
    private int pressedItemIndex = -1;
    private double itemPressX = 0;
    private double itemPressY = 0;
    private boolean itemDragging = false;
    private int itemDropIndex = -1;

    // 悬浮右键菜单
    private boolean showContextMenu = false;
    private int contextMenuX = 0;
    private int contextMenuY = 0;
    private int contextMenuW = 92;
    private Waypoint contextWaypoint = null;
    private WaypointGroup contextGroup = null;
    private List<ContextAction> contextActions = new ArrayList<>();

    private boolean uiStateDirty = false;

    public WaypointScreen() {
        this(null);
    }

    public WaypointScreen(Screen parent) {
        super(Component.literal("路径点管理"));
        this.parent = parent;
        this.manager = ToolsClient.getInstance().getWaypointManager();
        this.uiState = UIState.load();
        this.gameBarLayout = com.venus.tools.home.GameBarLayoutConfig.load();
    }

    @Override
    public void onClose() {
        saveUIStateIfNeeded();
        if (this.minecraft != null) {
            this.minecraft.gui.setScreen(parent);
        }
    }

    @Override
    protected void init() {
        boolean singleRow = this.width >= 580;
        int topPad = 6;
        int btnH = 18;
        this.topBarHeight = singleRow ? 26 : 48;
        this.workTop = topPad + topBarHeight + 4;
        this.workBottom = this.height - 30;

        // 1) 构建顶栏悬浮操作条（新增「找块」「查仓」快捷入口）
        int row1Y = topPad + 3;
        boolean compact = this.width < 360;
        int presetTotalW = compact ? (30 + 2 + 40 + 2 + 30 + 2 + 28 + 2 + 28) : (34 + 3 + 46 + 3 + 36 + 3 + 32 + 3 + 32);
        int navBtnW = singleRow ? 38 : (this.width < 340 ? 30 : 34);
        int navGap = singleRow ? 3 : 2;
        int navTotalW = navBtnW * 5 + navGap * 4; // 撤回 + 重排 + 逃逸 + 设置 + 关闭

        if (singleRow) {
            int searchW = Math.max(84, Math.min(188, this.width - presetTotalW - navTotalW - 60));
            int totalBarW = presetTotalW + 8 + searchW + 2 + 18 + 8 + navTotalW;
            int barX = Math.max(6, (this.width - totalBarW) / 2);

            this.topBarBgX = barX - 4;
            this.topBarBgY = topPad;
            this.topBarBgW = totalBarW + 8;
            this.topBarBgH = 24;

            int x = barX;
            x = addPresetButtons(x, row1Y, btnH) + 8;
            x = addSearchWidgets(x, row1Y + 1, searchW, 16) + 8;
            addTopNavButtons(x, row1Y, btnH, navBtnW, navGap);
        } else {
            int barW = Math.max(180, this.width - 12);
            int barX = Math.max(2, (this.width - barW) / 2);
            this.topBarBgX = barX;
            this.topBarBgY = topPad;
            this.topBarBgW = barW;
            this.topBarBgH = 44;

            addPresetButtons(barX + 4, row1Y, btnH);
            addTopNavButtons(barX + barW - 4 - navTotalW, row1Y, btnH, navBtnW, navGap);
            addSearchWidgets(barX + 4, row1Y + 21, Math.max(60, barW - 28), 16);
        }

        // 2) 构建底栏核心管理按钮（右下）
        int bottomBtnY = this.height - 24;
        int bGap = 4;
        int bwAddWp = 58;
        int bwAddGrp = 48;
        int bwImport = 36;
        int bwExport = 36;
        int bx = this.width - 8 - (bwAddWp + bGap + bwAddGrp + bGap + bwImport + bGap + bwExport);

        this.addRenderableWidget(ThemedButton.create(Component.literal("+ 路径点"), b -> openAddWaypointDialog(null),
                bx, bottomBtnY, bwAddWp, 18).withAccented(true));
        bx += bwAddWp + bGap;
        this.addRenderableWidget(ThemedButton.create(Component.literal("+ 分组"), b -> openAddGroupDialog(),
                bx, bottomBtnY, bwAddGrp, 18).withAccented(true));
        bx += bwAddGrp + bGap;
        this.addRenderableWidget(ThemedButton.create(Component.literal("导入"), b -> handleImport(),
                bx, bottomBtnY, bwImport, 18));
        bx += bwImport + bGap;
        this.addRenderableWidget(ThemedButton.create(Component.literal("导出"), b -> handleExport(),
                bx, bottomBtnY, bwExport, 18));

        // 3) 构建自由浮窗列表（读取持久坐标，未保存组才按防重叠空位摆放）
        syncGroupWindows();
        updatePresetButtonStates();
        updateUndoButtonState();
    }

    private int addPresetButtons(int startX, int y, int h) {
        int x = startX;
        boolean compact = this.width < 360;
        int gap = compact ? 2 : 3;
        int homeW = compact ? 30 : 34;
        int ecW = compact ? 40 : 46;
        int backW = compact ? 30 : 36;
        int toolW = compact ? 28 : 32;

        this.addRenderableWidget(ThemedButton.create(Component.literal("主页"), b -> {
            saveUIStateIfNeeded();
            if (this.minecraft != null) {
                this.minecraft.gui.setScreen(new com.venus.tools.home.gui.GameBarHomeScreen(null));
            }
        }, x, y, homeW, h).withAccented(true));
        x += homeW + gap;

        this.enderchestBtn = ThemedButton.create(Component.literal("末影箱"), b -> openEnderchest(),
                x, y, ecW, h);
        this.addRenderableWidget(this.enderchestBtn);
        x += ecW + gap;

        this.backBtn = ThemedButton.create(Component.literal("Back"), b -> sendPresetCommand("/back"),
                x, y, backW, h);
        this.addRenderableWidget(this.backBtn);
        x += backW + gap;

        this.addRenderableWidget(ThemedButton.create(Component.literal("找块"), b -> {
            if (this.minecraft != null) {
                this.minecraft.gui.setScreen(new com.venus.tools.blocksearch.gui.BlockSearchScreen(this, null));
            }
        }, x, y, toolW, h));
        x += toolW + gap;

        this.addRenderableWidget(ThemedButton.create(Component.literal("查仓"), b -> {
            if (this.minecraft != null) {
                this.minecraft.gui.setScreen(new com.venus.tools.warehouse.gui.WarehouseSearchScreen(this, null));
            }
        }, x, y, toolW, h));
        return x + toolW;
    }

    private int addSearchWidgets(int x, int y, int searchW, int h) {
        this.searchField = new EditBox(this.font, x, y, searchW, h, Component.translatable("vmtools.search.hint"));
        this.searchField.setHint(Component.translatable("vmtools.search.hint")
                .withStyle(s -> s.withColor(0xFF9E9E9E)));
        this.searchField.setMaxLength(48);
        this.searchField.setValue(searchKeyword);
        this.searchField.setResponder(this::onSearchChanged);
        this.addRenderableWidget(this.searchField);

        this.clearSearchBtn = ThemedButton.create(Component.literal("X"), b -> {
            if (this.searchField != null) {
                this.searchField.setValue("");
            }
            onSearchChanged("");
        }, x + searchW + 2, y, 18, h);
        this.clearSearchBtn.active = !searchKeyword.isEmpty();
        this.addRenderableWidget(this.clearSearchBtn);
        return x + searchW + 2 + 18;
    }

    private void addTopNavButtons(int startX, int y, int h, int btnW, int gap) {
        int x = startX;
        this.undoLayoutBtn = ThemedButton.create(Component.literal("撤回"), b -> undoLastLayout(),
                x, y, btnW, h);
        this.addRenderableWidget(this.undoLayoutBtn);
        x += btnW + gap;

        this.addRenderableWidget(ThemedButton.create(Component.literal("重排"), b -> {
            relayoutAllWindows();
            ToastWidget.showInfo("已整齐重排分组浮窗（可点击撤回恢复）");
        }, x, y, btnW, h));
        x += btnW + gap;

        this.addRenderableWidget(ThemedButton.create(Component.literal("逃逸"), b -> openEscapeScreen(),
                x, y, btnW, h));
        x += btnW + gap;

        this.addRenderableWidget(ThemedButton.create(Component.literal("设置"), b -> openSettings(),
                x, y, btnW, h));
        x += btnW + gap;

        this.addRenderableWidget(ThemedButton.create(Component.literal("关闭"), b -> onClose(),
                x, y, btnW, h));
    }

    private void syncGroupWindows() {
        List<WaypointGroup> groups = manager.getGroups();
        Map<String, GroupWindow> existingById = new LinkedHashMap<>();
        for (GroupWindow win : windows) {
            existingById.put(win.group.getId(), win);
        }

        List<GroupWindow> ordered = new ArrayList<>();
        List<GroupWindow> unpositioned = new ArrayList<>();

        // 按保存的 Z-order 优先重建已存在组
        for (String key : uiState.getGroupRenderOrder()) {
            String gid = key.startsWith(WINDOW_KEY_PREFIX) ? key.substring(WINDOW_KEY_PREFIX.length()) : key;
            WaypointGroup g = manager.findGroup(gid);
            if (g != null && ordered.stream().noneMatch(w -> w.group.getId().equals(gid))) {
                GroupWindow w = buildWindowForGroup(g, existingById.get(gid), unpositioned);
                ordered.add(w);
            }
        }
        // 再补齐剩余分组
        for (WaypointGroup g : groups) {
            if (ordered.stream().noneMatch(w -> w.group.getId().equals(g.getId()))) {
                GroupWindow w = buildWindowForGroup(g, existingById.get(g.getId()), unpositioned);
                ordered.add(w);
            }
        }

        if (!unpositioned.isEmpty()) {
            placeNewWindowsWithoutOverlap(unpositioned, ordered);
        }

        windows.clear();
        windows.addAll(ordered);
        for (GroupWindow win : windows) {
            clampWindow(win);
        }
        saveUIStateIfNeeded();
    }

    private GroupWindow buildWindowForGroup(WaypointGroup group, GroupWindow existing, List<GroupWindow> unpositioned) {
        if (existing != null) {
            existing.group = group;
            return existing;
        }
        UIState.WindowState saved = uiState.getWindowState(WINDOW_KEY_PREFIX + group.getId());
        if (saved != null) {
            int w = saved.width >= 96 ? saved.width : DEFAULT_WIN_WIDTH;
            int mh = saved.maxHeight >= 60 ? saved.maxHeight : WIN_DEFAULT_MAX_BODY_H;
            return new GroupWindow(group, saved.x, saved.y, w, mh);
        }
        GroupWindow fresh = new GroupWindow(group, 12, workTop, DEFAULT_WIN_WIDTH, WIN_DEFAULT_MAX_BODY_H);
        unpositioned.add(fresh);
        return fresh;
    }

    /** 为新建（未持久化坐标）的分组浮窗逐个寻找与已有浮窗不重叠的空位。 */
    private void placeNewWindowsWithoutOverlap(List<GroupWindow> targets, List<GroupWindow> allWindows) {
        List<WaypointLayoutHistory.Bounds> occupied = new ArrayList<>();
        for (GroupWindow win : allWindows) {
            if (!targets.contains(win)) {
                occupied.add(toBounds(win));
            }
        }
        int minX = 4;
        int minY = workTop + 2;
        for (GroupWindow win : targets) {
            int winH = win.totalHeight(searchKeyword);
            int maxX = Math.max(minX, this.width - win.width - 4);
            int maxY = Math.max(minY, workBottom - WIN_HEADER_H - 2);
            int[] pos = WaypointLayoutHistory.findNonOverlappingPosition(
                    occupied, win.width, winH, 12,
                    minX, minY, maxX, maxY, workBottom,
                    WIN_GAP_X, WIN_GAP_Y);
            win.x = pos[0];
            win.y = pos[1];
            clampWindow(win);
            occupied.add(toBounds(win));
            markWindowDirty(win);
        }
    }

    private WaypointLayoutHistory.Bounds toBounds(GroupWindow win) {
        return new WaypointLayoutHistory.Bounds(win.x, win.y, win.width, win.totalHeight(searchKeyword));
    }

    /** 对主动点击「重排」的窗口按横向均衡多列瀑布流排布（最左/最矮列优先）。 */
    private void placeWaterfall(List<GroupWindow> targets) {
        int startX = 12;
        int stepX = DEFAULT_WIN_WIDTH + WIN_GAP_X;
        int cols = Math.max(1, (this.width - startX - 8 + WIN_GAP_X) / stepX);
        int[] colBottomY = new int[cols];
        for (int i = 0; i < cols; i++) {
            colBottomY[i] = workTop + 2;
        }

        for (GroupWindow win : targets) {
            int bestCol = 0;
            for (int c = 1; c < cols; c++) {
                if (colBottomY[c] < colBottomY[bestCol]) {
                    bestCol = c;
                }
            }
            win.x = startX + bestCol * stepX;
            win.y = colBottomY[bestCol];
            clampWindow(win);
            colBottomY[bestCol] = win.y + win.totalHeight(searchKeyword) + WIN_GAP_Y;
            markWindowDirty(win);
        }
    }

    public void relayoutAllWindows() {
        layoutHistory.push(captureLayoutSnapshot());
        List<GroupWindow> copy = new ArrayList<>(windows);
        placeWaterfall(copy);
        saveUIStateIfNeeded();
        updateUndoButtonState();
    }

    /** 从多级撤回栈弹出上一步布局快照，仅恢复当前仍存在的分组。 */
    private void undoLastLayout() {
        WaypointLayoutHistory.LayoutSnapshot snapshot = layoutHistory.undo();
        if (snapshot == null) {
            updateUndoButtonState();
            ToastWidget.showInfo("没有可撤回的布局记录");
            return;
        }

        Map<String, GroupWindow> byKey = new LinkedHashMap<>();
        for (GroupWindow win : windows) {
            byKey.put(WINDOW_KEY_PREFIX + win.group.getId(), win);
        }

        // 先按快照的 Z-order 排布仍存在的分组，再把快照之后新建的分组保留在末尾
        List<GroupWindow> reordered = new ArrayList<>(windows.size());
        for (String key : snapshot.renderOrder()) {
            GroupWindow win = byKey.remove(key);
            if (win != null) {
                applyRectIfPresent(win, snapshot.states().get(key));
                reordered.add(win);
            }
        }
        for (Map.Entry<String, GroupWindow> remain : byKey.entrySet()) {
            GroupWindow win = remain.getValue();
            applyRectIfPresent(win, snapshot.states().get(remain.getKey()));
            reordered.add(win);
        }

        windows.clear();
        windows.addAll(reordered);
        uiStateDirty = true;
        saveUIStateIfNeeded();
        updateUndoButtonState();
        ToastWidget.showSuccess("已撤回布局（剩余 " + layoutHistory.size() + " 步）");
    }

    private void applyRectIfPresent(GroupWindow win, WaypointLayoutHistory.WindowRect rect) {
        if (rect == null) {
            return;
        }
        win.x = rect.x();
        win.y = rect.y();
        if (rect.width() >= 96) {
            win.width = rect.width();
        }
        if (rect.maxHeight() >= 60) {
            win.maxHeight = rect.maxHeight();
        }
        win.group.setExpanded(rect.expanded());
        clampWindow(win);
        markWindowDirty(win);
    }

    private WaypointLayoutHistory.LayoutSnapshot captureLayoutSnapshot() {
        Map<String, WaypointLayoutHistory.WindowRect> states = new LinkedHashMap<>(windows.size());
        List<String> order = new ArrayList<>(windows.size());
        for (GroupWindow win : windows) {
            String key = WINDOW_KEY_PREFIX + win.group.getId();
            order.add(key);
            states.put(key, new WaypointLayoutHistory.WindowRect(
                    win.x, win.y, win.group.isExpanded(), win.width, win.maxHeight));
        }
        return new WaypointLayoutHistory.LayoutSnapshot(states, order);
    }

    private void updateUndoButtonState() {
        if (undoLayoutBtn != null) {
            undoLayoutBtn.active = layoutHistory.canUndo();
        }
    }

    private void clampWindow(GroupWindow win) {
        int minX = 4;
        int maxX = Math.max(minX, this.width - win.width - 4);
        int minY = workTop;
        int maxY = Math.max(minY, workBottom - WIN_HEADER_H - 2);
        win.x = Math.max(minX, Math.min(maxX, win.x));
        win.y = Math.max(minY, Math.min(maxY, win.y));
    }

    private void bringToFront(GroupWindow win) {
        if (win == null) {
            return;
        }
        if (windows.remove(win)) {
            windows.add(win);
            uiStateDirty = true;
        }
    }

    private void markWindowDirty(GroupWindow win) {
        uiState.setWindowState(WINDOW_KEY_PREFIX + win.group.getId(),
                win.x, win.y, win.group.isExpanded(), win.width, win.maxHeight);
        uiStateDirty = true;
    }

    private void saveUIStateIfNeeded() {
        if (!uiStateDirty) {
            return;
        }
        uiStateDirty = false;
        List<String> order = new ArrayList<>(windows.size());
        for (GroupWindow win : windows) {
            order.add(WINDOW_KEY_PREFIX + win.group.getId());
            uiState.setWindowState(WINDOW_KEY_PREFIX + win.group.getId(),
                    win.x, win.y, win.group.isExpanded(), win.width, win.maxHeight);
        }
        uiState.setGroupRenderOrder(order);
        uiState.save();
    }

    private void onSearchChanged(String newKeyword) {
        this.searchKeyword = newKeyword == null ? "" : newKeyword;
        if (this.clearSearchBtn != null) {
            this.clearSearchBtn.active = !this.searchKeyword.isEmpty();
        }
        for (GroupWindow win : windows) {
            win.scrollOffset = 0;
        }
        closeContextMenu();
    }

    private void updatePresetButtonStates() {
        boolean inWorld = this.minecraft != null && this.minecraft.player != null;
        if (enderchestBtn != null) enderchestBtn.active = inWorld;
        if (backBtn != null) backBtn.active = inWorld;
    }

    // ==================== 渲染 ====================

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        updatePresetButtonStates();
        updateUndoButtonState();

        // 1) 全屏轻遮罩（深绿风格下几乎透明以透出游戏世界；MC 风格保持容器暗幕）
        context.fill(0, 0, this.width, this.height, VanillaStyle.overlayColor());

        // 2) 顶栏与底栏容器底条（优雅悬浮工具坞 + 细分隔线）
        VanillaStyle.panel(context, topBarBgX, topBarBgY, topBarBgW, topBarBgH);
        int bottomBarY = this.height - 28;
        int bottomBarW = Math.max(40, this.width - 8);
        VanillaStyle.panel(context, 4, bottomBarY, bottomBarW, 24);
        context.fill(7, bottomBarY + 5, 9, bottomBarY + 19, VanillaStyle.accentColor());

        // 3) 所有自由分组浮窗（按 Z-order 从底层到顶层绘制）
        for (GroupWindow win : windows) {
            // 搜索过滤：分组名或任一途径点匹配即可见（统一逻辑见 WaypointFilters）
            if (!WaypointFilters.groupMatches(win.group, searchKeyword)) {
                continue;
            }
            drawGroupWindow(context, win, mouseX, mouseY);
        }

        // 3.5) 主题装饰（野外探索）：首个浮窗顶缘 + 第二浮窗顶缘专属生物（避开顶栏工具坞）
        if (!windows.isEmpty()) {
            GroupWindow first = windows.get(0);
            GroupWindow second = windows.size() >= 2 ? windows.get(1) : first;
            int minY = topBarBgY + topBarBgH + 14;
            BlockThemeRenderer.drawWaypointGroupDecor(context,
                    first.x, first.y,
                    second.x, second.y, second.width,
                    minY);
        }

        // 4) 底栏操作提示（左端，根据可用宽度裁剪以免压到右侧管理按钮）
        int totalWaypoints = manager.getTotalWaypointCount();
        int favGrpCount = gameBarLayout.favoriteGroupIds.size();
        String hint = manager.getGroups().size() + "组/" + totalWaypoints + "点 | 已收藏" + favGrpCount + "组（主页独立并行小窗）";
        int decorOffset = 116;
        int hintX = 15 + decorOffset;
        int hintMaxW = Math.max(40, this.width - 216 - decorOffset);
        VanillaStyle.drawText(context, this.font, trimToWidth(hint, hintMaxW),
                hintX, bottomBarY + 8, VanillaStyle.mutedTextColor());

        // 5) 控件（按钮与搜索框）
        super.extractRenderState(context, mouseX, mouseY, delta);

        BlockThemeRenderer.drawWaypointDecor(context, bottomBarY);

        // 6) 右键菜单、撤回按钮提示与全局 Toast
        if (undoLayoutBtn != null && undoLayoutBtn.isMouseOver(mouseX, mouseY)) {
            String tip = layoutHistory.canUndo()
                    ? "撤回上一次布局变更（剩余 " + layoutHistory.size() + " 步，含重排与手动拖动）"
                    : "暂无可撤回的布局记录";
            context.setTooltipForNextFrame(Component.literal(tip), mouseX, mouseY);
        }
        if (showContextMenu) {
            drawContextMenu(context, mouseX, mouseY);
        }
        ToastWidget.render(context, this.width, this.height);
    }

    private void drawGroupWindow(GuiGraphicsExtractor context, GroupWindow win, int mouseX, int mouseY) {
        List<Waypoint> items = win.filteredWaypoints(searchKeyword);
        boolean searching = !searchKeyword.isBlank();
        boolean expanded = win.group.isExpanded();

        // 1) 标题栏命中判定（顶层优先且无菜单遮挡）
        GroupWindow topHit = topWindowAt(mouseX, mouseY);
        boolean headerHovered = !showContextMenu && topHit == win
                && isInside(mouseX, mouseY, win.x, win.y, win.width, WIN_HEADER_H);

        VanillaStyle.windowHeader(context, win.x, win.y, win.width, WIN_HEADER_H, headerHovered, expanded);

        // 颜色方标
        int badgeSize = 6;
        com.venus.tools.waypoint.WaypointColor groupColor = win.group.getColor() != null
                ? win.group.getColor() : com.venus.tools.waypoint.WaypointColor.WHITE;
        VanillaStyle.colorBadge(context, win.x + 4, win.y + (WIN_HEADER_H - badgeSize) / 2,
                badgeSize, groupColor.getARGB(), 1.0f);

        // 右侧折叠箭头、数量标与「收藏到主页」星标
        String countText = String.valueOf(items.size());
        int arrowW = 6;
        int rightCountX = win.x + win.width - 4 - arrowW - 3 - this.font.width(countText);
        int starW = 11;
        int starX = rightCountX - starW - 2;
        int starY = win.y + (WIN_HEADER_H - 7) / 2;
        boolean fav = gameBarLayout.isFavoriteGroup(win.group.getId());
        boolean starHovered = !showContextMenu && topHit == win
                && isInside(mouseX, mouseY, starX - 1, win.y + 1, starW + 2, WIN_HEADER_H - 2);
        int arrowX = win.x + win.width - 9;
        int arrowY = win.y + (WIN_HEADER_H - 3) / 2;
        int textColor = (searching && items.isEmpty())
                ? VanillaStyle.mutedTextColor()
                : VanillaStyle.textColor();

        VanillaStyle.pixelArrow(context, arrowX, arrowY, expanded, textColor);
        VanillaStyle.drawText(context, this.font, countText,
                rightCountX, win.y + 4, VanillaStyle.mutedTextColor());
        com.venus.tools.home.gui.GameBarIcons.drawStar(context, starX + 2, starY, fav,
                fav ? 0xFFFBBF24 : (starHovered ? 0xFFFFFFFF : VanillaStyle.mutedTextColor()));

        // 分组名称
        int nameX = win.x + 13;
        int nameMaxW = Math.max(16, starX - nameX - 2);
        VanillaStyle.drawText(context, this.font, trimToWidth(win.group.getName(), nameMaxW),
                nameX, win.y + 4, textColor);

        if (starHovered) {
            context.setTooltipForNextFrame(
                    Component.literal(fav ? "已收藏到主页（作为独立并行小窗显示，点击取消）" : "收藏此分组到主页（作为独立并行小窗显示）"),
                    mouseX, mouseY);
        } else if (headerHovered) {
            context.setTooltipForNextFrame(
                    Component.literal("左键展开/收起 / 按住拖动 / 右键菜单"), mouseX, mouseY);
        }

        // 2) 折叠状态下只画标题条
        if (!expanded) {
            return;
        }

        // 3) 展开内容体
        int bodyY = win.y + WIN_HEADER_H;
        int bodyH = win.bodyHeight(searchKeyword);
        VanillaStyle.windowBody(context, win.x, bodyY, win.width, bodyH);

        if (items.isEmpty()) {
            String emptyMsg = searching ? "无匹配" : "空分组";
            VanillaStyle.drawSlotCenteredText(context, this.font, emptyMsg,
                    win.x + win.width / 2, bodyY + 4, VanillaStyle.slotMutedTextColor());
            return;
        }

        int totalContentH = items.size() * WIN_ROW_H;
        int maxScroll = Math.max(0, totalContentH - bodyH);
        win.scrollOffset = Math.max(0, Math.min(maxScroll, win.scrollOffset));
        boolean hasScrollBar = maxScroll > 0;
        int rowTextAreaW = win.width - (hasScrollBar ? 5 : 2);

        context.enableScissor(win.x + 1, bodyY, win.x + win.width - 1, bodyY + bodyH - 1);
        for (int i = 0; i < items.size(); i++) {
            int rowY = bodyY + i * WIN_ROW_H - win.scrollOffset;
            if (rowY + WIN_ROW_H < bodyY || rowY > bodyY + bodyH) {
                continue;
            }
            Waypoint wp = items.get(i);
            boolean rowHovered = !showContextMenu && topHit == win
                    && mouseY >= Math.max(bodyY, rowY) && mouseY < Math.min(bodyY + bodyH, rowY + WIN_ROW_H)
                    && mouseX >= win.x + 1 && mouseX < win.x + win.width - 1;

            boolean autoEnabled = wp.getAutoConfirm() != null && wp.getAutoConfirm();
            int wpColor = (wp.getColor() != null ? wp.getColor() : com.venus.tools.waypoint.WaypointColor.WHITE).getARGB();
            VanillaStyle.listRow(context, win.x + 1, rowY, rowTextAreaW - 1, WIN_ROW_H,
                    rowHovered, autoEnabled, wpColor);
            if (!rowHovered && i > 0) {
                int divColor = BlockThemeRenderer.style().sheetDivider();
                context.fill(win.x + 5, rowY, win.x + rowTextAreaW - 4, rowY + 1, divColor);
            }

            // 颜色小晶石徽标
            VanillaStyle.colorBadge(context, win.x + 4, rowY + 5, 5, wpColor, 1.0f);

            // 自动确认独立覆盖标示
            int suffixW = 0;
            if (wp.getAutoConfirm() != null) {
                String tag = wp.getAutoConfirm() ? "*" : "-";
                suffixW = this.font.width(tag) + 3;
                int tagColor = wp.getAutoConfirm()
                        ? VanillaStyle.slotAccentColor()
                        : VanillaStyle.slotDangerColor();
                VanillaStyle.drawSlotText(context, this.font, tag,
                        win.x + rowTextAreaW - suffixW, rowY + 3, tagColor);
            }

            // 名称（确保在任意主题的高亮/常规底上都有高对比）
            int labelX = win.x + 12;
            int labelMaxW = Math.max(12, rowTextAreaW - 14 - suffixW);
            int rowTextColor = VanillaStyle.slotTextColor();
            VanillaStyle.drawSlotText(context, this.font, trimToWidth(wp.getName(), labelMaxW),
                    labelX, rowY + 3, rowTextColor);

            if (rowHovered && !itemDragging) {
                context.setTooltipForNextFrame(
                        Component.literal(wp.getName() + " : " + wp.getCommand()), mouseX, mouseY);
            }
        }

        // 若正在组内拖动排序，绘制插入目标指示线
        if (itemDragging && pressedItemWindow == win && itemDropIndex >= 0) {
            int dropY = bodyY + itemDropIndex * WIN_ROW_H - win.scrollOffset;
            dropY = Math.max(bodyY + 1, Math.min(bodyY + bodyH - 2, dropY));
            context.fill(win.x + 2, dropY - 1, win.x + rowTextAreaW, dropY + 1, VanillaStyle.accentColor());
        }
        context.disableScissor();

        // 极细圆角滚动条
        if (hasScrollBar) {
            int sbX = win.x + win.width - 4;
            VanillaStyle.roundedFill(context, sbX, bodyY + 1, 3, Math.max(2, bodyH - 2), 1,
                    VanillaStyle.scrollbarBgColor());
            int thumbH = Math.max(10, (int) ((float) bodyH / totalContentH * (bodyH - 2)));
            int thumbY = bodyY + 1 + (int) ((float) win.scrollOffset / maxScroll * (bodyH - 2 - thumbH));
            VanillaStyle.roundedFill(context, sbX, thumbY, 3, thumbH, 1, VanillaStyle.scrollbarColor());
        }
    }

    private void drawContextMenu(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        int itemH = 16;
        int menuH = contextActions.size() * itemH + 6;
        VanillaStyle.panel(context, contextMenuX, contextMenuY, contextMenuW, menuH);

        for (int i = 0; i < contextActions.size(); i++) {
            ContextAction act = contextActions.get(i);
            int iy = contextMenuY + 3 + i * itemH;
            boolean hovered = isInside(mouseX, mouseY, contextMenuX + 3, iy, contextMenuW - 6, itemH);
            if (hovered) {
                int indColor = act.danger() ? VanillaStyle.dangerColor() : VanillaStyle.accentColor();
                VanillaStyle.listRow(context, contextMenuX + 3, iy, contextMenuW - 6, itemH,
                        true, false, indColor);
            }
            int color = act.danger() ? VanillaStyle.dangerColor() : VanillaStyle.textColor();
            VanillaStyle.drawText(context, this.font, act.label(), contextMenuX + 7, iy + 4, color);
        }
    }

    // ==================== 鼠标与键盘交互 ====================

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x();
        double my = event.y();
        int btn = event.button();

        // 1) 优先处理右键悬浮菜单点击
        if (showContextMenu) {
            int itemH = 16;
            int menuH = contextActions.size() * itemH + 6;
            if (isInside(mx, my, contextMenuX, contextMenuY, contextMenuW, menuH)) {
                if (btn == LEFT_BUTTON) {
                    if (my < contextMenuY + 3) {
                        return true;
                    }
                    int idx = (int) ((my - contextMenuY - 3) / itemH);
                    if (idx >= 0 && idx < contextActions.size()) {
                        ContextAction act = contextActions.get(idx);
                        closeContextMenu();
                        act.runnable().run();
                    }
                }
                return true;
            }
            closeContextMenu();
            if (btn == RIGHT_BUTTON) {
                // 允许右击空白处再直接打开新位置的菜单
            } else {
                return true;
            }
        }

        // 2) 先让顶栏、底栏原版/深绿按钮和搜索框处理
        if (super.mouseClicked(event, doubleClick)) {
            return true;
        }

        // 3) 命中从顶到底顺序的分组浮窗
        GroupWindow hitWin = topWindowAt(mx, my);
        if (hitWin == null) {
            return false;
        }
        bringToFront(hitWin);

        // 3a) 命中标题条
        if (isInside(mx, my, hitWin.x, hitWin.y, hitWin.width, WIN_HEADER_H)) {
            if (btn == LEFT_BUTTON) {
                int countW = this.font.width(String.valueOf(hitWin.filteredWaypoints(searchKeyword).size()));
                int rightCountX = hitWin.x + hitWin.width - 4 - 6 - 3 - countW;
                int starX = rightCountX - 11 - 2;
                if (isInside(mx, my, starX - 1, hitWin.y + 1, 13, WIN_HEADER_H - 2)) {
                    toggleFavoriteGroupToHome(hitWin.group);
                    return true;
                }
                pressedHeaderWindow = hitWin;
                headerPressX = mx;
                headerPressY = my;
                headerWinStartX = hitWin.x;
                headerWinStartY = hitWin.y;
                headerDragging = false;
                dragStartSnapshot = captureLayoutSnapshot();
                return true;
            }
            if (btn == RIGHT_BUTTON) {
                openGroupContextMenu(hitWin.group, (int) mx, (int) my);
                return true;
            }
        }

        // 3b) 命中展开后的内容区域
        if (hitWin.group.isExpanded()) {
            int bodyY = hitWin.y + WIN_HEADER_H;
            int bodyH = hitWin.bodyHeight(searchKeyword);
            if (isInside(mx, my, hitWin.x, bodyY, hitWin.width, bodyH)) {
                List<Waypoint> items = hitWin.filteredWaypoints(searchKeyword);
                int idx = (int) ((my - bodyY + hitWin.scrollOffset) / WIN_ROW_H);
                if (idx >= 0 && idx < items.size()) {
                    Waypoint wp = items.get(idx);
                    if (btn == LEFT_BUTTON) {
                        pressedItemWindow = hitWin;
                        pressedItem = wp;
                        pressedItemIndex = hitWin.group.getWaypoints().indexOf(wp);
                        itemPressX = mx;
                        itemPressY = my;
                        itemDragging = false;
                        itemDropIndex = -1;
                        return true;
                    }
                    if (btn == RIGHT_BUTTON) {
                        openWaypointContextMenu(hitWin.group, wp, (int) mx, (int) my);
                        return true;
                    }
                } else if (btn == RIGHT_BUTTON) {
                    openGroupContextMenu(hitWin.group, (int) mx, (int) my);
                    return true;
                }
            }
        }
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double deltaX, double deltaY) {
        if (event.button() != LEFT_BUTTON) {
            return super.mouseDragged(event, deltaX, deltaY);
        }
        double mx = event.x();
        double my = event.y();

        // 1) 分组浮窗拖拽（必须跨越 4px 死区才进入移动态，点击不会跑！）
        if (pressedHeaderWindow != null) {
            if (!headerDragging) {
                double dist = Math.hypot(mx - headerPressX, my - headerPressY);
                if (dist >= DRAG_DEADZONE_PX) {
                    headerDragging = true;
                }
            }
            if (headerDragging) {
                pressedHeaderWindow.x = (int) Math.round(headerWinStartX + (mx - headerPressX));
                pressedHeaderWindow.y = (int) Math.round(headerWinStartY + (my - headerPressY));
                clampWindow(pressedHeaderWindow);
                markWindowDirty(pressedHeaderWindow);
            }
            return true;
        }

        // 2) 组内路径点垂直拖动排序（仅未搜索时生效且需跨越 5px 死区）
        if (pressedItemWindow != null && pressedItem != null && searchKeyword.isBlank()) {
            if (!itemDragging) {
                if (Math.hypot(mx - itemPressX, my - itemPressY) >= ITEM_DRAG_DEADZONE_PX) {
                    itemDragging = true;
                }
            }
            if (itemDragging) {
                int bodyY = pressedItemWindow.y + WIN_HEADER_H;
                int rawIdx = (int) Math.round((my - bodyY + pressedItemWindow.scrollOffset) / (double) WIN_ROW_H);
                int max = pressedItemWindow.group.getWaypointCount();
                itemDropIndex = Math.max(0, Math.min(max, rawIdx));
            }
            return true;
        }

        return super.mouseDragged(event, deltaX, deltaY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (event.button() == LEFT_BUTTON) {
            if (pressedHeaderWindow != null) {
                GroupWindow win = pressedHeaderWindow;
                boolean wasDragging = headerDragging;
                WaypointLayoutHistory.LayoutSnapshot beforeDrag = dragStartSnapshot;
                pressedHeaderWindow = null;
                headerDragging = false;
                dragStartSnapshot = null;
                if (!wasDragging) {
                    // 纯点击标题：只原地展开/折叠，坐标绝不移动
                    win.group.toggleExpanded();
                    win.scrollOffset = 0;
                    manager.save();
                    markWindowDirty(win);
                } else {
                    if (beforeDrag != null && (win.x != headerWinStartX || win.y != headerWinStartY)) {
                        layoutHistory.push(beforeDrag);
                        updateUndoButtonState();
                    }
                    markWindowDirty(win);
                }
                saveUIStateIfNeeded();
                return true;
            }

            if (pressedItemWindow != null && pressedItem != null) {
                GroupWindow win = pressedItemWindow;
                Waypoint wp = pressedItem;
                int fromIdx = pressedItemIndex;
                boolean wasDragging = itemDragging;
                int dropIdx = itemDropIndex;

                pressedItemWindow = null;
                pressedItem = null;
                pressedItemIndex = -1;
                itemDragging = false;
                itemDropIndex = -1;

                if (wasDragging && fromIdx >= 0 && dropIdx >= 0) {
                    win.group.moveWaypoint(fromIdx, dropIdx);
                    manager.save();
                } else if (!wasDragging) {
                    executeTeleport(wp);
                }
                return true;
            }
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (showContextMenu) {
            closeContextMenu();
            return true;
        }
        GroupWindow hitWin = topWindowAt(mouseX, mouseY);
        if (hitWin != null && hitWin.group.isExpanded()) {
            int bodyY = hitWin.y + WIN_HEADER_H;
            int bodyH = hitWin.bodyHeight(searchKeyword);
            if (isInside(mouseX, mouseY, hitWin.x, bodyY, hitWin.width, bodyH)) {
                int totalH = hitWin.filteredWaypoints(searchKeyword).size() * WIN_ROW_H;
                int maxScroll = Math.max(0, totalH - bodyH);
                if (maxScroll > 0) {
                    hitWin.scrollOffset = Math.max(0, Math.min(maxScroll,
                            hitWin.scrollOffset - (int) (verticalAmount * WIN_ROW_H)));
                    return true;
                }
            }
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    @Override
    public boolean keyPressed(KeyEvent input) {
        if (input.isEscape()) {
            if (showContextMenu) {
                closeContextMenu();
                return true;
            }
            if (!searchKeyword.isEmpty()) {
                if (searchField != null) {
                    searchField.setValue("");
                }
                onSearchChanged("");
                return true;
            }
            onClose();
            return true;
        }
        if (input.keycode() == com.mojang.blaze3d.platform.InputConstants.KEY_F
                && input.hasControlDown() && searchField != null) {
            this.setFocused(searchField);
            return true;
        }
        if (input.keycode() == com.mojang.blaze3d.platform.InputConstants.KEY_Z
                && input.hasControlDown()) {
            if (undoLayoutBtn != null && undoLayoutBtn.active) {
                undoLastLayout();
                return true;
            }
        }
        return super.keyPressed(input);
    }

    @Override
    public void removed() {
        saveUIStateIfNeeded();
        super.removed();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean isInGameUi() {
        return true;
    }

    // ==================== 业务操作与菜单 ====================

    private void openGroupContextMenu(WaypointGroup group, int mx, int my) {
        this.contextGroup = group;
        this.contextWaypoint = null;
        this.contextActions = new ArrayList<>();
        boolean favHome = gameBarLayout.isFavoriteGroup(group.getId());
        contextActions.add(new ContextAction(favHome ? "取消收藏到主页" : "收藏到主页", false,
                () -> toggleFavoriteGroupToHome(group)));
        contextActions.add(new ContextAction("新增路径点", false, () -> openAddWaypointDialog(group)));
        contextActions.add(new ContextAction(group.isExpanded() ? "收起分组" : "展开分组", false, () -> {
            group.toggleExpanded();
            manager.save();
        }));
        contextActions.add(new ContextAction("上移一位", false, () -> moveGroupInRenderOrder(group.getId(), -1)));
        contextActions.add(new ContextAction("下移一位", false, () -> moveGroupInRenderOrder(group.getId(), 1)));
        contextActions.add(new ContextAction("编辑分组", false, () -> openEditGroupDialog(group)));
        contextActions.add(new ContextAction("导出此组", false, () -> exportSingleGroup(group)));
        contextActions.add(new ContextAction("全部展开", false, () -> setAllExpanded(true)));
        contextActions.add(new ContextAction("全部收起", false, () -> setAllExpanded(false)));
        contextActions.add(new ContextAction("删除分组", true, () -> confirmDeleteGroup(group)));
        showMenuAt(mx, my);
    }

    private void openWaypointContextMenu(WaypointGroup group, Waypoint wp, int mx, int my) {
        this.contextGroup = group;
        this.contextWaypoint = wp;
        this.contextActions = new ArrayList<>();
        contextActions.add(new ContextAction("立即传送", false, () -> executeTeleport(wp)));
        contextActions.add(new ContextAction("编辑路径点", false, () -> openEditWaypointDialog(group, wp)));
        int idx = group.getWaypoints().indexOf(wp);
        if (searchKeyword.isBlank()) {
            if (idx > 0) {
                contextActions.add(new ContextAction("上移一位", false, () -> {
                    group.moveWaypoint(idx, idx - 1);
                    manager.save();
                }));
            }
            if (idx >= 0 && idx + 1 < group.getWaypointCount()) {
                contextActions.add(new ContextAction("下移一位", false, () -> {
                    group.moveWaypoint(idx, idx + 2);
                    manager.save();
                }));
            }
        }
        contextActions.add(new ContextAction("复制命令", false, () -> {
            if (this.minecraft != null && this.minecraft.keyboardHandler != null) {
                String rawCmd = wp.getCommand() == null ? "" : wp.getCommand().trim();
                String fullCmd = rawCmd.isEmpty() ? "" : (rawCmd.startsWith("/") ? rawCmd : "/" + rawCmd);
                this.minecraft.keyboardHandler.setClipboard(fullCmd);
                ToastWidget.showSuccess("已复制命令: " + wp.getDisplayCommand());
            }
        }));
        contextActions.add(new ContextAction("删除路径点", true, () -> confirmDeleteWaypoint(group, wp)));
        showMenuAt(mx, my);
    }

    private void toggleFavoriteGroupToHome(WaypointGroup group) {
        if (group == null) {
            return;
        }
        boolean next = gameBarLayout.toggleFavoriteGroup(group.getId());
        gameBarLayout.save();
        ToastWidget.showInfo(next
                ? ("已收藏「" + group.getName() + "」→ 回主页将作为独立小窗并行显示")
                : ("已取消收藏分组「" + group.getName() + "」"));
    }

    private void showMenuAt(int mx, int my) {
        int menuH = contextActions.size() * 16 + 6;
        this.contextMenuX = Math.max(4, Math.min(this.width - contextMenuW - 4, mx));
        this.contextMenuY = Math.max(4, Math.min(this.height - menuH - 4, my));
        this.showContextMenu = true;
    }

    private void closeContextMenu() {
        this.showContextMenu = false;
        this.contextActions.clear();
        this.contextGroup = null;
        this.contextWaypoint = null;
    }

    private void setAllExpanded(boolean expanded) {
        for (GroupWindow win : windows) {
            win.group.setExpanded(expanded);
            win.scrollOffset = 0;
            markWindowDirty(win);
        }
        manager.save();
        saveUIStateIfNeeded();
    }

    private void openAddWaypointDialog(WaypointGroup defaultGroup) {
        WaypointGroup target = defaultGroup;
        if (target == null && !manager.getGroups().isEmpty()) {
            target = manager.getGroups().get(0);
        }
        if (target == null) {
            ToastWidget.showWarning("请先创建至少一个分组");
            openAddGroupDialog();
            return;
        }
        this.minecraft.gui.setScreen(new EditWaypointScreen(this, null, target));
    }

    private void openEditWaypointDialog(WaypointGroup group, Waypoint wp) {
        this.minecraft.gui.setScreen(new EditWaypointScreen(this, wp, group));
    }

    private void openAddGroupDialog() {
        this.minecraft.gui.setScreen(new EditGroupScreen(this, null));
    }

    private void openEditGroupDialog(WaypointGroup group) {
        this.minecraft.gui.setScreen(new EditGroupScreen(this, group));
    }

    private void confirmDeleteGroup(WaypointGroup group) {
        String msg = "确定要删除分组「" + group.getName() + "」（含 " + group.getWaypointCount() + " 个路径点）吗？";
        this.minecraft.gui.setScreen(new ConfirmScreen(
                this,
                Component.literal("删除分组"),
                Component.literal(msg),
                Component.translatable("vmtools.gui.delete"),
                () -> {
                    manager.removeGroup(group.getId());
                    uiState.removeWindowState(WINDOW_KEY_PREFIX + group.getId());
                    uiStateDirty = true;
                    refreshWaypoints();
                    ToastWidget.showSuccess("已删除分组: " + group.getName());
                },
                () -> {}
        ));
    }

    private void confirmDeleteWaypoint(WaypointGroup group, Waypoint wp) {
        String msg = "确定要删除路径点「" + wp.getName() + "」吗？";
        this.minecraft.gui.setScreen(new ConfirmScreen(
                this,
                Component.literal("删除路径点"),
                Component.literal(msg),
                Component.translatable("vmtools.gui.delete"),
                () -> {
                    manager.removeWaypoint(group.getId(), wp.getId());
                    ToastWidget.showSuccess("已删除路径点: " + wp.getName());
                },
                () -> {}
        ));
    }

    private void openSettings() {
        this.minecraft.gui.setScreen(new UnifiedConfigScreen(this, ConfigEntry.TabCategory.WAYPOINT));
    }

    private void openEscapeScreen() {
        if (this.parent instanceof com.venus.tools.escape.gui.AutoEscapeScreen) {
            this.minecraft.gui.setScreen(this.parent);
            return;
        }
        this.minecraft.gui.setScreen(new com.venus.tools.escape.gui.AutoEscapeScreen(this));
    }

    public void refreshWaypoints() {
        syncGroupWindows();
    }

    private void openEnderchest() {
        if (this.minecraft == null || this.minecraft.player == null || this.minecraft.getConnection() == null) {
            ToastWidget.showError("未进入游戏世界");
            return;
        }
        if (TeleportService.sendEnderchestCommand()) {
            String raw = ToolsClient.getInstance().getConfig().getWaypoint().getEnderchestCommand();
            String clean = TeleportService.normalizeCommand(raw);
            String shown = "/" + (clean != null ? clean : "enderchest");
            ToastWidget.showSuccess("已执行: " + shown);
            this.onClose();
        }
    }

    private void sendPresetCommand(String cmd) {
        if (this.minecraft == null || this.minecraft.player == null || this.minecraft.getConnection() == null) {
            ToastWidget.showError("未进入游戏世界");
            return;
        }
        String clean = TeleportService.normalizeCommand(cmd);
        if (clean == null) {
            ToastWidget.showError("无效命令: " + cmd);
            return;
        }
        TeleportService.sendCommand(clean);
        ToastWidget.showSuccess("已执行: /" + clean);
        this.onClose();
    }

    private void executeTeleport(Waypoint wp) {
        if (executeWaypointTeleport(manager, wp, this.minecraft)) {
            this.onClose();
        }
    }

    /** 供路径点界面与 Game Bar 主页小组件共用的传送 + 自动确认 + 移动冻结逻辑。 */
    public static boolean executeWaypointTeleport(WaypointManager manager, Waypoint wp, Minecraft mc) {
        if (manager == null || wp == null || !manager.executeTeleport(wp)) {
            return false;
        }
        ToolsConfig config = ToolsClient.getInstance().getConfig();
        boolean shouldConfirm = wp.shouldAutoConfirm(config.isAutoConfirmTeleport());
        if (shouldConfirm) {
            String clean = TeleportService.normalizeCommand(config.getConfirmCommand());
            int delay = Math.max(100, Math.min(2000, config.getConfirmDelay()));
            ClientPacketListener expectedConnection = mc == null ? null : mc.getConnection();
            if (clean != null && expectedConnection != null) {
                // 先把冻结窗口覆盖到「确认延迟 + 完整传送安全时长」，避免在发送 res tpconfirm 前后提前解冻
                if (config.isFreezeEnabled()) {
                    com.venus.tools.waypoint.freeze.FreezeManager freeze =
                            com.venus.tools.waypoint.freeze.FreezeManager.getInstance();
                    freeze.extendAtLeast(delay + freeze.resolveConfiguredDurationMs());
                }
                cancelPendingConfirm();
                pendingConfirmFuture = CONFIRM_EXECUTOR.schedule(() -> {
                    Minecraft client = Minecraft.getInstance();
                    client.execute(() -> {
                        if (client.player != null && client.getConnection() == expectedConnection) {
                            if (config.isFreezeEnabled() && TeleportService.shouldFreezeCommand(clean)) {
                                com.venus.tools.waypoint.freeze.FreezeManager freeze =
                                        com.venus.tools.waypoint.freeze.FreezeManager.getInstance();
                                freeze.activate(freeze.resolveConfiguredDurationMs());
                            }
                            client.getConnection().sendCommand(clean);
                        }
                    });
                }, delay, TimeUnit.MILLISECONDS);
            }
        }
        return true;
    }

    /**
     * 调整分组窗口的显示顺序（右键菜单「上移一位 / 下移一位」）。
     * windows 列表顺序既决定渲染层级（后者在上），也通过 saveUIStateIfNeeded 持久化到
     * UIState 的 groupRenderOrder；改动前压一份布局快照，撤回按钮可以撤销。
     */
    private void moveGroupInRenderOrder(String groupId, int delta) {
        int index = -1;
        for (int i = 0; i < windows.size(); i++) {
            GroupWindow w = windows.get(i);
            if (w.group.getId().equals(groupId)) {
                index = i;
                break;
            }
        }
        int target = index + delta;
        if (index < 0 || target < 0 || target >= windows.size()) {
            ToastWidget.showInfo(delta < 0 ? "已经在最上面了" : "已经在最下面了");
            return;
        }
        layoutHistory.push(captureLayoutSnapshot());
        GroupWindow tmp = windows.get(index);
        windows.set(index, windows.get(target));
        windows.set(target, tmp);
        uiStateDirty = true;
        saveUIStateIfNeeded();
        updateUndoButtonState();
        ToastWidget.showSuccess(delta < 0 ? "分组已上移" : "分组已下移");
    }

    /**
     * 导出单个分组（R9）：只导出所选分组及其路径点，文件名自动清洗非法字符。
     * 空分组不生成文件，直接提示。
     */
    private void exportSingleGroup(WaypointGroup group) {
        if (group == null) {
            return;
        }
        if (group.getWaypointCount() == 0) {
            ToastWidget.showError("分组「" + group.getName() + "」没有路径点，未生成导出文件");
            return;
        }
        Path exportDir = com.venus.tools.common.path.ToolsPaths.exports();
        try {
            java.nio.file.Files.createDirectories(exportDir);
        } catch (Exception e) {
            ToolsClient.LOGGER.error("创建导出目录失败", e);
        }
        String fileName = WaypointIO.buildSingleGroupFileName(group.getName(), java.time.LocalDateTime.now());
        Path exportFile = exportDir.resolve(fileName);
        boolean success = WaypointIO.exportGroupToFile(exportFile, group);
        if (success) {
            ToastWidget.showSuccess("已导出分组到: " + exportFile.toAbsolutePath());
            try {
                java.awt.Desktop.getDesktop().open(exportDir.toAbsolutePath().toFile());
            } catch (Exception e) {
                ToolsClient.LOGGER.warn("无法打开导出目录", e);
            }
        } else {
            ToastWidget.showError("导出分组失败");
        }
    }

    private void handleExport() {
        try {
            Path exportDir = com.venus.tools.common.path.ToolsPaths.exports();
            Files.createDirectories(exportDir);
            String fileName = "waypoints_" + java.time.LocalDateTime.now()
                    .format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")) + ".json";
            Path exportFile = exportDir.resolve(fileName);
            if (WaypointIO.exportToFile(exportFile, manager.getGroups())) {
                ToastWidget.showSuccess("已导出到: " + fileName);
            } else {
                ToastWidget.showError("导出失败");
            }
        } catch (Exception e) {
            ToolsClient.LOGGER.error("导出路径点失败", e);
            ToastWidget.showError("导出出错: " + e.getMessage());
        }
    }

    private void handleImport() {
        Path exportDir = com.venus.tools.common.path.ToolsPaths.exports();
        Path legacyDir = com.venus.tools.common.path.ToolsPaths.root();
        List<Path> candidates = new ArrayList<>();
        collectImportFiles(exportDir, candidates);
        if (candidates.isEmpty()) {
            collectImportFiles(legacyDir, candidates);
        }
        if (candidates.isEmpty()) {
            ToastWidget.showWarning("未找到可导入的 JSON 文件（请放在 config/toolsmod/exports/）");
            return;
        }
        candidates.sort(Comparator.comparingLong(p -> {
            try {
                return -Files.getLastModifiedTime(p).toMillis();
            } catch (Exception e) {
                return 0L;
            }
        }));
        Path latest = candidates.get(0);
        List<WaypointGroup> imported = WaypointIO.importFromFile(latest);
        if (imported == null || imported.isEmpty()) {
            ToastWidget.showError("导入文件无效或无有效分组: " + latest.getFileName());
            return;
        }
        this.minecraft.gui.setScreen(new ImportConfirmScreen(this, latest.getFileName().toString(), imported));
    }

    private static void collectImportFiles(Path dir, List<Path> out) {
        if (dir == null || !Files.isDirectory(dir)) {
            return;
        }
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir, "*.json")) {
            for (Path p : stream) {
                String name = p.getFileName().toString().toLowerCase(Locale.ROOT);
                if (!BUILTIN_CONFIG_JSON_NAMES.contains(name)) {
                    out.add(p);
                }
            }
        } catch (Exception ignored) {
        }
    }

    // ==================== 辅助方法与内部模型 ====================

    private GroupWindow topWindowAt(double mx, double my) {
        for (int i = windows.size() - 1; i >= 0; i--) {
            GroupWindow w = windows.get(i);
            if (!WaypointFilters.groupMatches(w.group, searchKeyword)) {
                continue;
            }
            int h = w.totalHeight(searchKeyword);
            if (isInside(mx, my, w.x, w.y, w.width, h)) {
                return w;
            }
        }
        return null;
    }

    private static boolean isInside(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private String trimToWidth(String text, int maxW) {
        if (text == null || text.isEmpty() || this.font.width(text) <= maxW) {
            return text == null ? "" : text;
        }
        String ell = "...";
        int ew = this.font.width(ell);
        if (maxW <= ew) {
            return this.font.plainSubstrByWidth(text, maxW);
        }
        return this.font.plainSubstrByWidth(text, maxW - ew) + ell;
    }

    private record ContextAction(String label, boolean danger, Runnable runnable) {
    }

    private static final class GroupWindow {
        WaypointGroup group;
        int x;
        int y;
        int width;
        int maxHeight;
        int scrollOffset = 0;

        GroupWindow(WaypointGroup group, int x, int y, int width, int maxHeight) {
            this.group = group;
            this.x = x;
            this.y = y;
            this.width = width;
            this.maxHeight = maxHeight;
        }

        List<Waypoint> filteredWaypoints(String query) {
            if (query == null || query.isBlank()) {
                return group.getWaypoints();
            }
            // 统一走 WaypointFilters（名称或命令，忽略大小写）
            return WaypointFilters.filterWaypoints(group, query);
        }

        int bodyHeight(String query) {
            if (!group.isExpanded()) {
                return 0;
            }
            int count = filteredWaypoints(query).size();
            int raw = count == 0 ? 18 : count * WIN_ROW_H + 2;
            return Math.min(maxHeight, raw);
        }

        int totalHeight(String query) {
            return WIN_HEADER_H + bodyHeight(query);
        }
    }
}
