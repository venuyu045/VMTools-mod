package com.venus.tools.home;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.venus.tools.ToolsClient;
import com.venus.tools.common.path.ToolsPaths;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Xbox Game Bar 主页浮动小窗口布局配置与纯数学排版算法。
 *
 * <p>落盘路径：{@code config/toolsmod/gamebar_layout.json}。
 */
public final class GameBarLayoutConfig {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    public static final int CURRENT_SCHEMA = 3;
    public static final int DEFAULT_HEADER_H = 19;
    public static final int MIN_SNAP_SIZE = 6;
    public static final int MAX_SNAP_SIZE = 32;
    public static final int EDGE_MARGIN = 6;

    public enum ResizeEdge {
        NONE,
        RIGHT,
        BOTTOM,
        CORNER
    }

    public int schemaVersion = CURRENT_SCHEMA;
    /** 仅在松手时对齐网格，拖动过程中始终 1:1 丝滑跟随鼠标。 */
    public boolean gridSnap = false;
    public int snapSize = 12;
    public boolean locked = false;
    public float panelOpacity = 0.90f;
    public List<String> renderOrder = new ArrayList<>();
    public Map<String, GameBarWindowState> windows = new LinkedHashMap<>();

    /** 在「路径点」页面中加星收藏、要显示在主页的分组 ID 集合。 */
    public Set<String> favoriteGroupIds = new LinkedHashSet<>();
    /** 收藏的路径点 ID 集合（独立存放在布局文件中，不改动路径点原始结构）。 */
    public Set<String> favoriteWaypointIds = new LinkedHashSet<>();
    /** 路径点小组件当前多选筛选的分组 ID（空集合 = 全部）。 */
    public Set<String> selectedWaypointGroupIds = new LinkedHashSet<>();
    /** 路径点小组件是否开启「仅看收藏」筛选。 */
    public boolean waypointFavoritesOnly = false;

    // ==================== 序列化与磁盘 IO ====================

    public static GameBarLayoutConfig load() {
        return loadFrom(ToolsPaths.gameBarLayout());
    }

    public static GameBarLayoutConfig loadFrom(Path path) {
        if (path != null && Files.exists(path)) {
            try {
                String json = Files.readString(path);
                GameBarLayoutConfig cfg = fromJson(json);
                if (cfg != null) {
                    return cfg;
                }
            } catch (Exception e) {
                ToolsClient.LOGGER.warn("加载 Game Bar 布局配置失败，将使用默认布局", e);
            }
        }
        return new GameBarLayoutConfig();
    }

    public static GameBarLayoutConfig fromJson(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        GameBarLayoutConfig cfg = GSON.fromJson(json, GameBarLayoutConfig.class);
        if (cfg != null) {
            if (cfg.schemaVersion < 2) {
                // v1 默认开启了实时 12px 吸附导致拖动卡顿，迁移到 v2 时自动关闭实时跳格吸附
                cfg.gridSnap = false;
            }
            if (cfg.schemaVersion < 3) {
                cfg.schemaVersion = CURRENT_SCHEMA;
            }
            cfg.sanitize();
        }
        return cfg;
    }

    public String toJson() {
        sanitize();
        return GSON.toJson(this);
    }

    public synchronized void save() {
        saveTo(ToolsPaths.gameBarLayout());
    }

    public synchronized void saveTo(Path path) {
        if (path == null) {
            return;
        }
        Path tmp = null;
        try {
            Path parent = path.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
                tmp = Files.createTempFile(parent, "gamebar_layout-", ".tmp");
            } else {
                tmp = Files.createTempFile("gamebar_layout-", ".tmp");
            }
            Files.writeString(tmp, toJson());
            try {
                Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException ignored) {
                Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING);
            }
            tmp = null;
        } catch (IOException e) {
            ToolsClient.LOGGER.error("保存 Game Bar 布局配置失败", e);
        } finally {
            if (tmp != null) {
                try {
                    Files.deleteIfExists(tmp);
                } catch (IOException ignored) {
                }
            }
        }
    }

    public void sanitize() {
        if (renderOrder == null) {
            renderOrder = new ArrayList<>();
        }
        if (windows == null) {
            windows = new LinkedHashMap<>();
        }
        if (favoriteGroupIds == null) {
            favoriteGroupIds = new LinkedHashSet<>();
        }
        if (favoriteWaypointIds == null) {
            favoriteWaypointIds = new LinkedHashSet<>();
        }
        if (selectedWaypointGroupIds == null) {
            selectedWaypointGroupIds = new LinkedHashSet<>();
        }
        favoriteGroupIds.removeIf(s -> s == null || s.isBlank());
        favoriteWaypointIds.removeIf(s -> s == null || s.isBlank());
        selectedWaypointGroupIds.removeIf(s -> s == null || s.isBlank());

        if (snapSize < MIN_SNAP_SIZE || snapSize > MAX_SNAP_SIZE) {
            snapSize = 12;
        }
        if (!Float.isFinite(panelOpacity)) {
            panelOpacity = 0.90f;
        } else {
            panelOpacity = Math.max(0.65f, Math.min(1.00f, panelOpacity));
        }
        windows.entrySet().removeIf(e -> e.getKey() == null || e.getKey().isBlank() || e.getValue() == null);
        for (Map.Entry<String, GameBarWindowState> e : windows.entrySet()) {
            GameBarWindowState ws = e.getValue();
            if (ws.id == null || ws.id.isBlank()) {
                ws.id = e.getKey();
            }
            ws.sanitize(GameBarWidgetDef.minWidthFor(ws.id), GameBarWidgetDef.minHeightFor(ws.id));
        }
        List<String> cleaned = new ArrayList<>(windows.size());
        for (String id : renderOrder) {
            if (id != null && windows.containsKey(id) && !cleaned.contains(id)) {
                cleaned.add(id);
            }
        }
        for (String id : windows.keySet()) {
            if (!cleaned.contains(id)) {
                cleaned.add(id);
            }
        }
        renderOrder = cleaned;
    }

    // ==================== 收藏路径点分组与多选分组 ====================

    public boolean isFavoriteGroup(String groupId) {
        return groupId != null && favoriteGroupIds.contains(groupId);
    }

    public boolean toggleFavoriteGroup(String groupId) {
        if (groupId == null || groupId.isBlank()) {
            return false;
        }
        if (favoriteGroupIds.contains(groupId)) {
            favoriteGroupIds.remove(groupId);
            selectedWaypointGroupIds.remove(groupId);
            return false;
        }
        favoriteGroupIds.add(groupId);
        return true;
    }

    public boolean isFavoriteWaypoint(String waypointId) {
        return waypointId != null && favoriteWaypointIds.contains(waypointId);
    }

    public boolean toggleFavoriteWaypoint(String waypointId) {
        if (waypointId == null || waypointId.isBlank()) {
            return false;
        }
        if (favoriteWaypointIds.contains(waypointId)) {
            favoriteWaypointIds.remove(waypointId);
            return false;
        }
        favoriteWaypointIds.add(waypointId);
        return true;
    }

    public boolean isWaypointGroupSelected(String groupId) {
        return groupId != null && selectedWaypointGroupIds.contains(groupId);
    }

    public void toggleWaypointGroupFilter(String groupId) {
        if (groupId == null || groupId.isBlank()) {
            return;
        }
        if (selectedWaypointGroupIds.contains(groupId)) {
            selectedWaypointGroupIds.remove(groupId);
        } else {
            selectedWaypointGroupIds.add(groupId);
        }
    }

    public void clearWaypointGroupFilters() {
        selectedWaypointGroupIds.clear();
        waypointFavoritesOnly = false;
    }

    public void toggleFavoriteOnlyFilter() {
        waypointFavoritesOnly = !waypointFavoritesOnly;
    }

    /**
     * 将「路径点」页收藏的分组同步为主页上的<b>独立并行浮动小窗</b>（{@code wp_group:<id>}）。
     *
     * <ul>
     *   <li>已收藏且存在于 {@code groupItemCounts} 的分组：若尚未有窗口则自动按内容高度找不重叠空位创建并显示，若已有则设为可见；</li>
     *   <li>已取消收藏或已删除的分组窗口：自动隐藏（已删除则移除）；</li>
     *   <li>有收藏分组时自动隐藏旧的单框汇总 {@code waypoints} 窗口（避免重复拥挤，用户仍可随时从顶栏/组件库重新打开）。</li>
     * </ul>
     *
     * @return 配置是否发生变更（调用方据此决定是否落盘）
     */
    public boolean syncFavoriteGroupWindows(Map<String, Integer> groupItemCounts,
                                            int screenW, int screenH, int workTop, int workBottom) {
        sanitize();
        boolean changed = false;

        // 1) 移除已被删除分组的残留窗口与收藏 ID
        List<String> toRemove = new ArrayList<>();
        for (String wid : windows.keySet()) {
            if (GameBarWidgetDef.isGroupWidget(wid)) {
                String gid = GameBarWidgetDef.extractGroupId(wid);
                if (!groupItemCounts.containsKey(gid)) {
                    toRemove.add(wid);
                }
            }
        }
        for (String wid : toRemove) {
            removeWindow(wid);
            changed = true;
        }
        if (favoriteGroupIds.removeIf(gid -> !groupItemCounts.containsKey(gid))) {
            changed = true;
        }
        if (selectedWaypointGroupIds.removeIf(gid -> !groupItemCounts.containsKey(gid))) {
            changed = true;
        }

        // 2) 对取消收藏的分组窗口自动隐藏
        for (Map.Entry<String, GameBarWindowState> e : windows.entrySet()) {
            if (!GameBarWidgetDef.isGroupWidget(e.getKey())) {
                continue;
            }
            String gid = GameBarWidgetDef.extractGroupId(e.getKey());
            GameBarWindowState ws = e.getValue();
            boolean shouldShow = favoriteGroupIds.contains(gid);
            if (!shouldShow && ws.visible) {
                ws.visible = false;
                ws.favorite = false;
                changed = true;
            }
        }

        // 3) 对新收藏的分组自动创建并行独立小窗（按内容行数估算舒适高度 + 智能避让重叠）
        List<GameBarWindowState> placed = new ArrayList<>();
        for (GameBarWindowState ws : windows.values()) {
            if (ws.visible && !(GameBarWidgetDef.ID_WAYPOINTS.equals(ws.id) && !favoriteGroupIds.isEmpty())) {
                placed.add(ws);
            }
        }

        for (String gid : favoriteGroupIds) {
            String wid = GameBarWidgetDef.groupWidgetId(gid);
            GameBarWindowState ws = windows.get(wid);
            int itemCount = Math.max(1, groupItemCounts.getOrDefault(gid, 1));
            int idealW = 148;
            int idealH = Math.max(68, Math.min(210, DEFAULT_HEADER_H + 12 + itemCount * 19));

            if (ws == null) {
                int[] pos = findFreeWindowPosition(placed, idealW, idealH, screenW, workTop, workBottom, 8);
                ws = new GameBarWindowState(wid, pos[0], pos[1], idealW, idealH, true, false, true);
                clampWindow(ws, screenW, workTop, workBottom,
                        GameBarWidgetDef.minWidthFor(wid), GameBarWidgetDef.minHeightFor(wid), DEFAULT_HEADER_H);
                windows.put(wid, ws);
                renderOrder.add(wid);
                placed.add(ws);
                changed = true;
            } else if (!ws.visible || !ws.favorite) {
                ws.visible = true;
                ws.favorite = true;
                ws.collapsed = false;
                if (!placed.contains(ws)) {
                    int[] pos = findFreeWindowPosition(placed, ws.width, ws.height, screenW, workTop, workBottom, 8);
                    ws.x = pos[0];
                    ws.y = pos[1];
                    clampWindow(ws, screenW, workTop, workBottom,
                            GameBarWidgetDef.minWidthFor(wid), GameBarWidgetDef.minHeightFor(wid), DEFAULT_HEADER_H);
                    placed.add(ws);
                }
                changed = true;
            }
        }

        // 4) 有独立并行分组窗口时，隐藏旧的单框汇总「路径点」窗口避免挤在一起重复显示
        if (!favoriteGroupIds.isEmpty()) {
            GameBarWindowState summaryWin = windows.get(GameBarWidgetDef.ID_WAYPOINTS);
            if (summaryWin != null && summaryWin.visible) {
                summaryWin.visible = false;
                changed = true;
            }
        }

        return changed;
    }

    /** 在画布中央优先区域寻找一个尽量不与现有可见小窗重叠的空位。 */
    private static int[] findFreeWindowPosition(List<GameBarWindowState> occupied, int w, int h,
                                                int screenW, int workTop, int workBottom, int gap) {
        int minX = EDGE_MARGIN;
        int maxX = Math.max(minX, screenW - w - EDGE_MARGIN);
        int minY = workTop + 4;
        int maxY = Math.max(minY, workBottom - h - 2);
        // 从中左往右、从上往下扫描（让并行分组优先并排落在中间留白区，一眼就能看到！）
        int startX = Math.max(minX, Math.min(maxX, (screenW - w) / 2 - (w + gap) / 2));
        int step = 12;

        // 先扫中央区域，再扫全画布
        int[][] ranges = {
                {startX, maxX, minY, maxY},
                {minX, maxX, minY, maxY}
        };
        for (int[] r : ranges) {
            for (int y = r[2]; y <= r[3]; y += step) {
                for (int x = r[0]; x <= r[1]; x += step) {
                    if (!overlapsAny(occupied, x, y, w, h, gap)) {
                        return new int[]{x, y};
                    }
                }
            }
        }
        // 实在放满时做温和阶梯错落兜底
        int idx = occupied.size();
        int fx = Math.max(minX, Math.min(maxX, startX + (idx * 18) % Math.max(24, maxX - minX + 1)));
        int fy = Math.max(minY, Math.min(maxY, minY + (idx * 20) % Math.max(24, maxY - minY + 1)));
        return new int[]{fx, fy};
    }

    private static boolean overlapsAny(List<GameBarWindowState> occupied, int x, int y, int w, int h, int gap) {
        for (GameBarWindowState o : occupied) {
            if (!o.visible) {
                continue;
            }
            int oh = o.collapsed ? DEFAULT_HEADER_H : o.height;
            boolean hit = x - gap < o.x + o.width && x + w + gap > o.x
                    && y - gap < o.y + oh && y + h + gap > o.y;
            if (hit) {
                return true;
            }
        }
        return false;
    }

    /** 仅显示已收藏的小窗口（隐藏其他未收藏窗口）。 */
    public int applyFavoritesOnlyView(int screenW, int workTop, int workBottom) {
        int shown = 0;
        for (GameBarWindowState ws : windows.values()) {
            ws.visible = ws.favorite;
            if (ws.visible) {
                ws.collapsed = false;
                clampWindow(ws, screenW, workTop, workBottom,
                        GameBarWidgetDef.minWidthFor(ws.id), GameBarWidgetDef.minHeightFor(ws.id), DEFAULT_HEADER_H);
                shown++;
            }
        }
        return shown;
    }

    // ==================== 默认驾驶舱布局与补齐 ====================

    public boolean ensureBuiltInsInitialized(int screenW, int screenH, int workTop, int workBottom) {
        sanitize();
        if (windows.isEmpty()) {
            applyDefaultLayout(screenW, screenH, workTop, workBottom);
            return true;
        }
        boolean added = false;
        int offset = 0;
        for (GameBarWidgetDef def : GameBarWidgetDef.ALL) {
            if (!windows.containsKey(def.id())) {
                int x = EDGE_MARGIN + 24 + (offset * 18) % Math.max(40, screenW / 3);
                int y = workTop + 14 + (offset * 16) % Math.max(40, Math.max(41, workBottom - workTop - 80));
                GameBarWindowState ws = new GameBarWindowState(
                        def.id(), x, y, def.defaultW(), def.defaultH(),
                        false, false, def.defaultFavorite());
                clampWindow(ws, screenW, workTop, workBottom, def.minW(), def.minH(), DEFAULT_HEADER_H);
                windows.put(def.id(), ws);
                renderOrder.add(def.id());
                offset++;
                added = true;
            }
        }
        return added;
    }

    public void applyDefaultLayout(int screenW, int screenH, int workTop, int workBottom) {
        windows.clear();
        renderOrder.clear();

        int gap = 8;
        int availW = Math.max(260, screenW - EDGE_MARGIN * 2);
        int availH = Math.max(160, workBottom - workTop);

        for (GameBarWidgetDef def : GameBarWidgetDef.ALL) {
            GameBarWindowState ws = new GameBarWindowState(
                    def.id(), EDGE_MARGIN + 20, workTop + 12,
                    def.defaultW(), def.defaultH(),
                    def.defaultVisible(), false, def.defaultFavorite());
            windows.put(def.id(), ws);
            renderOrder.add(def.id());
        }

        boolean wide = screenW >= 620;
        boolean medium = screenW >= 460;
        int leftW = wide ? 196 : (medium ? 162 : Math.max(126, (availW - gap) / 2));
        int rightW = wide ? 216 : (medium ? 176 : Math.max(132, availW - leftW - gap));
        int leftX = EDGE_MARGIN;
        int rightX = Math.max(leftX + leftW + gap, screenW - EDGE_MARGIN - rightW);

        int topY = workTop + 4;

        // 左列：快捷指令 / 生电辅助 / 自动逃逸
        int minLeftSum = 74 + 86 + 74 + gap * 2;
        if (availH >= minLeftSum) {
            int extra = availH - minLeftSum;
            int qaH = Math.min(106, 74 + extra / 5);
            int escH = Math.min(96, 74 + extra / 5);
            int techH = Math.min(220, availH - qaH - escH - gap * 2);
            place(GameBarWidgetDef.ID_QUICK_ACTIONS, leftX, topY, leftW, qaH, true, false, true);
            place(GameBarWidgetDef.ID_TECHNICAL, leftX, topY + qaH + gap, leftW, techH, true, false, true);
            place(GameBarWidgetDef.ID_ESCAPE, leftX, topY + qaH + gap + techH + gap, leftW, escH, true, false, true);
        } else {
            int qaH = Math.min(88, Math.max(74, availH / 2 - 4));
            int techH = Math.max(86, availH - qaH - gap - DEFAULT_HEADER_H - 4);
            place(GameBarWidgetDef.ID_QUICK_ACTIONS, leftX, topY, leftW, qaH, true, false, true);
            place(GameBarWidgetDef.ID_TECHNICAL, leftX, topY + qaH + gap, leftW, techH, true, false, true);
            place(GameBarWidgetDef.ID_ESCAPE, leftX, workBottom - DEFAULT_HEADER_H - 2, leftW, 92, true, true, true);
        }

        // 右列：路径点 / 容器调试
        int minRightSum = 108 + 86 + gap;
        if (availH >= minRightSum) {
            int cdH = Math.min(118, Math.max(86, (int) (availH * 0.30f)));
            int wpH = Math.max(108, Math.min(290, availH - cdH - gap));
            place(GameBarWidgetDef.ID_WAYPOINTS, rightX, topY, rightW, wpH, true, false, true);
            place(GameBarWidgetDef.ID_CONTAINER_DEBUG, rightX, topY + wpH + gap, rightW, cdH, true, false, true);
        } else {
            place(GameBarWidgetDef.ID_WAYPOINTS, rightX, topY, rightW, Math.max(108, availH - DEFAULT_HEADER_H - gap), true, false, true);
            place(GameBarWidgetDef.ID_CONTAINER_DEBUG, rightX, workBottom - DEFAULT_HEADER_H - 2, rightW, 102, true, true, true);
        }

        int centerX = Math.max(EDGE_MARGIN, (screenW - 180) / 2);
        int idx = 0;
        for (GameBarWidgetDef def : GameBarWidgetDef.ALL) {
            if (!def.defaultVisible()) {
                int ox = (idx % 3 - 1) * 18;
                int oy = (idx % 4) * 14;
                place(def.id(), centerX + ox, topY + 26 + oy, def.defaultW(), def.defaultH(), false, false, def.defaultFavorite());
                idx++;
            }
        }

        clampAll(screenW, workTop, workBottom, DEFAULT_HEADER_H);
    }

    private void place(String id, int x, int y, int w, int h,
                       boolean visible, boolean collapsed, boolean favorite) {
        GameBarWindowState ws = windows.get(id);
        if (ws == null) {
            return;
        }
        int minW = GameBarWidgetDef.minWidthFor(id);
        int minH = GameBarWidgetDef.minHeightFor(id);
        ws.x = x;
        ws.y = y;
        ws.width = Math.max(minW, w);
        ws.height = Math.max(minH, h);
        ws.visible = visible;
        ws.collapsed = collapsed;
        ws.favorite = favorite;
    }

    public void autoArrangeVisible(int screenW, int screenH, int workTop, int workBottom) {
        List<GameBarWindowState> visibleList = new ArrayList<>();
        for (String id : renderOrder) {
            GameBarWindowState ws = windows.get(id);
            if (ws != null && ws.visible) {
                visibleList.add(ws);
            }
        }
        if (visibleList.isEmpty()) {
            return;
        }
        int gap = 8;
        int startX = EDGE_MARGIN;
        int availW = Math.max(180, screenW - EDGE_MARGIN * 2);
        int colW = Math.max(148, Math.min(212, (availW - gap * 2) / 3));
        int cols = Math.max(1, (availW + gap) / (colW + gap));
        int[] colY = new int[cols];
        for (int i = 0; i < cols; i++) {
            colY[i] = workTop + 4;
        }

        for (GameBarWindowState ws : visibleList) {
            int best = 0;
            for (int c = 1; c < cols; c++) {
                if (colY[c] < colY[best]) {
                    best = c;
                }
            }
            int minW = GameBarWidgetDef.minWidthFor(ws.id);
            int minH = GameBarWidgetDef.minHeightFor(ws.id);
            ws.width = Math.max(minW, Math.min(colW, availW));
            ws.x = startX + best * (colW + gap);
            ws.y = colY[best];
            int effectiveH = ws.collapsed ? DEFAULT_HEADER_H : Math.max(minH, ws.height);
            colY[best] += effectiveH + gap;
            clampWindow(ws, screenW, workTop, workBottom, minW, minH, DEFAULT_HEADER_H);
        }
    }

    // ==================== 查询、置顶、网格吸附与缩放检测 ====================

    public GameBarWindowState getOrCreateGroupWindow(String groupId, int screenW, int screenH,
                                                     int workTop, int workBottom) {
        String wid = GameBarWidgetDef.groupWidgetId(groupId);
        GameBarWindowState existing = windows.get(wid);
        if (existing != null) {
            return existing;
        }
        int w = GameBarWidgetDef.defaultWidthFor(wid);
        int h = GameBarWidgetDef.defaultHeightFor(wid);
        int x = Math.max(EDGE_MARGIN, (screenW - w) / 2);
        int y = Math.max(workTop + 4, (workTop + workBottom - h) / 2);
        GameBarWindowState created = new GameBarWindowState(wid, x, y, w, h, false, false, false);
        clampWindow(created, screenW, workTop, workBottom,
                GameBarWidgetDef.minWidthFor(wid), GameBarWidgetDef.minHeightFor(wid), DEFAULT_HEADER_H);
        windows.put(wid, created);
        renderOrder.add(wid);
        return created;
    }

    public void removeWindow(String id) {
        windows.remove(id);
        renderOrder.remove(id);
    }

    public void bringToFront(String id) {
        if (id == null || !windows.containsKey(id)) {
            return;
        }
        renderOrder.remove(id);
        renderOrder.add(id);
    }

    public int snap(int value) {
        if (!gridSnap || snapSize <= 1) {
            return value;
        }
        return Math.round((float) value / snapSize) * snapSize;
    }

    public void clampAll(int screenW, int workTop, int workBottom, int headerH) {
        for (GameBarWindowState ws : windows.values()) {
            clampWindow(ws, screenW, workTop, workBottom,
                    GameBarWidgetDef.minWidthFor(ws.id), GameBarWidgetDef.minHeightFor(ws.id), headerH);
        }
    }

    public static void clampWindow(GameBarWindowState ws, int screenW, int workTop, int workBottom,
                                   int minW, int minH, int headerH) {
        if (ws == null) {
            return;
        }
        int maxW = Math.max(minW, screenW - 8);
        int maxH = Math.max(minH, workBottom - workTop);
        ws.width = Math.max(minW, Math.min(maxW, ws.width));
        ws.height = Math.max(minH, Math.min(maxH, ws.height));

        int visibleH = ws.collapsed ? headerH : ws.height;
        int minX = 2;
        int maxX = Math.max(minX, screenW - ws.width - 2);
        int minY = Math.max(2, workTop);
        int maxY = Math.max(minY, workBottom - Math.min(visibleH, Math.max(headerH, workBottom - workTop)));
        ws.x = Math.max(minX, Math.min(maxX, ws.x));
        ws.y = Math.max(minY, Math.min(maxY, ws.y));
    }

    public static ResizeEdge detectResizeEdge(double mouseX, double mouseY,
                                              int wx, int wy, int ww, int wh,
                                              boolean collapsed, int edgeTol, int cornerSize) {
        if (collapsed) {
            return ResizeEdge.NONE;
        }
        int rx = wx + ww;
        int by = wy + wh;
        boolean inCorner = mouseX >= rx - cornerSize && mouseX <= rx + edgeTol
                && mouseY >= by - cornerSize && mouseY <= by + edgeTol;
        if (inCorner) {
            return ResizeEdge.CORNER;
        }
        boolean onRight = mouseX >= rx - edgeTol && mouseX <= rx + edgeTol
                && mouseY >= wy + DEFAULT_HEADER_H && mouseY <= by;
        if (onRight) {
            return ResizeEdge.RIGHT;
        }
        boolean onBottom = mouseY >= by - edgeTol && mouseY <= by + edgeTol
                && mouseX >= wx && mouseX <= rx;
        if (onBottom) {
            return ResizeEdge.BOTTOM;
        }
        return ResizeEdge.NONE;
    }

    public List<GameBarWindowState> orderedVisibleWindows() {
        List<GameBarWindowState> out = new ArrayList<>();
        for (String id : renderOrder) {
            GameBarWindowState ws = windows.get(id);
            if (ws != null && ws.visible) {
                out.add(ws);
            }
        }
        return out;
    }

    public List<String> pinnedGroupIds() {
        List<String> out = new ArrayList<>();
        for (String id : windows.keySet()) {
            if (GameBarWidgetDef.isGroupWidget(id)) {
                out.add(GameBarWidgetDef.extractGroupId(id));
            }
        }
        return out;
    }

    public int countVisible() {
        int n = 0;
        for (GameBarWindowState ws : windows.values()) {
            if (ws.visible) {
                n++;
            }
        }
        return n;
    }

    public int countFavorites() {
        int n = 0;
        for (GameBarWindowState ws : windows.values()) {
            if (ws.favorite) {
                n++;
            }
        }
        return n;
    }
}
