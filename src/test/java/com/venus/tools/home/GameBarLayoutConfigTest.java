package com.venus.tools.home;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class GameBarLayoutConfigTest {

    @Test
    void widgetDefinitionsHaveUniqueIdsAndValidBounds() {
        Set<String> ids = new HashSet<>();
        for (GameBarWidgetDef def : GameBarWidgetDef.ALL) {
            assertTrue(ids.add(def.id()), "重复的组件 ID: " + def.id());
            assertTrue(def.minW() > 0 && def.defaultW() >= def.minW());
            assertTrue(def.minH() > 0 && def.defaultH() >= def.minH());
            assertFalse(def.shortLabel().isBlank());
            assertFalse(def.title().isBlank());
        }
    }

    @Test
    void defaultCockpitLayoutFitsWithoutOverlapOnWideScreen() {
        GameBarLayoutConfig cfg = new GameBarLayoutConfig();
        cfg.applyDefaultLayout(960, 540, 38, 524);

        List<GameBarWindowState> visible = cfg.orderedVisibleWindows();
        assertEquals(5, visible.size());
        for (GameBarWindowState ws : visible) {
            assertTrue(ws.x >= 0 && ws.y >= 38);
            assertTrue(ws.x + ws.width <= 960);
            assertTrue(ws.y + ws.height <= 524);
        }
        for (int i = 0; i < visible.size(); i++) {
            for (int j = i + 1; j < visible.size(); j++) {
                GameBarWindowState a = visible.get(i);
                GameBarWindowState b = visible.get(j);
                boolean overlap = a.x < b.x + b.width && a.x + a.width > b.x
                        && a.y < b.y + b.height && a.y + a.height > b.y;
                assertFalse(overlap, "默认布局存在重叠: " + a.id + " vs " + b.id);
            }
        }
    }

    @Test
    void defaultLayoutStaysInBoundsOnCompactScreen() {
        GameBarLayoutConfig cfg = new GameBarLayoutConfig();
        cfg.applyDefaultLayout(640, 360, 38, 344);
        for (GameBarWindowState ws : cfg.orderedVisibleWindows()) {
            int effH = ws.collapsed ? GameBarLayoutConfig.DEFAULT_HEADER_H : ws.height;
            assertTrue(ws.x >= 0 && ws.x + ws.width <= 640);
            assertTrue(ws.y >= 38 && ws.y + effH <= 344);
        }
    }

    @Test
    void gridSnapAndClampWorkAsExpected() {
        GameBarLayoutConfig cfg = new GameBarLayoutConfig();
        // 默认关闭实时吸附以保证拖动丝滑
        assertFalse(cfg.gridSnap);
        cfg.gridSnap = true;
        cfg.snapSize = 12;
        assertEquals(24, cfg.snap(19));
        assertEquals(12, cfg.snap(17));
        cfg.gridSnap = false;
        assertEquals(19, cfg.snap(19));

        GameBarWindowState ws = new GameBarWindowState("waypoints", -50, -10, 9999, 9999, true, false, true);
        GameBarLayoutConfig.clampWindow(ws, 640, 38, 340, 140, 102, 19);
        assertEquals(2, ws.x);
        assertEquals(38, ws.y);
        assertEquals(632, ws.width);
        assertEquals(302, ws.height);
    }

    @Test
    void waypointFavoritesMultiGroupFilterAndSchemaMigrationWork() {
        GameBarLayoutConfig oldCfg = GameBarLayoutConfig.fromJson(
                "{\"schemaVersion\":1,\"gridSnap\":true,\"snapSize\":12,\"windows\":{}}");
        assertNotNull(oldCfg);
        assertFalse(oldCfg.gridSnap, "从 v1 迁移应自动关闭跳格吸附以修复拖动卡顿");
        assertEquals(GameBarLayoutConfig.CURRENT_SCHEMA, oldCfg.schemaVersion);

        GameBarLayoutConfig cfg = new GameBarLayoutConfig();
        cfg.applyDefaultLayout(960, 540, 38, 524);

        assertTrue(cfg.toggleFavoriteGroup("grp_a"));
        assertTrue(cfg.isFavoriteGroup("grp_a"));
        cfg.toggleWaypointGroupFilter("grp_a");
        assertTrue(cfg.isWaypointGroupSelected("grp_a"));
        // 取消收藏分组应自动移除对应的多选筛选状态
        assertFalse(cfg.toggleFavoriteGroup("grp_a"));
        assertFalse(cfg.isFavoriteGroup("grp_a"));
        assertFalse(cfg.isWaypointGroupSelected("grp_a"));

        assertTrue(cfg.toggleFavoriteWaypoint("wp1"));
        assertTrue(cfg.isFavoriteWaypoint("wp1"));
        assertFalse(cfg.toggleFavoriteWaypoint("wp1"));
        assertFalse(cfg.isFavoriteWaypoint("wp1"));

        cfg.toggleWaypointGroupFilter("g1");
        cfg.toggleWaypointGroupFilter("g2");
        assertTrue(cfg.isWaypointGroupSelected("g1"));
        assertTrue(cfg.isWaypointGroupSelected("g2"));
        cfg.toggleWaypointGroupFilter("g1");
        assertFalse(cfg.isWaypointGroupSelected("g1"));
        assertTrue(cfg.isWaypointGroupSelected("g2"));

        cfg.toggleFavoriteOnlyFilter();
        assertTrue(cfg.waypointFavoritesOnly);
        cfg.clearWaypointGroupFilters();
        assertFalse(cfg.waypointFavoritesOnly);
        assertTrue(cfg.selectedWaypointGroupIds.isEmpty());

        int favShown = cfg.applyFavoritesOnlyView(960, 38, 524);
        assertTrue(favShown >= 5);
        for (GameBarWindowState ws : cfg.windows.values()) {
            assertEquals(ws.favorite, ws.visible);
        }
    }

    @Test
    void resizeEdgeDetectionHandlesCornerRightBottomAndCollapsed() {
        assertEquals(GameBarLayoutConfig.ResizeEdge.CORNER,
                GameBarLayoutConfig.detectResizeEdge(298, 198, 100, 100, 200, 100, false, 4, 10));
        assertEquals(GameBarLayoutConfig.ResizeEdge.RIGHT,
                GameBarLayoutConfig.detectResizeEdge(300, 150, 100, 100, 200, 100, false, 4, 10));
        assertEquals(GameBarLayoutConfig.ResizeEdge.BOTTOM,
                GameBarLayoutConfig.detectResizeEdge(180, 200, 100, 100, 200, 100, false, 4, 10));
        assertEquals(GameBarLayoutConfig.ResizeEdge.NONE,
                GameBarLayoutConfig.detectResizeEdge(150, 150, 100, 100, 200, 100, false, 4, 10));
        assertEquals(GameBarLayoutConfig.ResizeEdge.NONE,
                GameBarLayoutConfig.detectResizeEdge(298, 198, 100, 100, 200, 100, true, 4, 10));
    }

    @Test
    void parallelFavoriteGroupWindowsAutoSpawnAvoidOverlapAndHideOnUnfavorite() {
        GameBarLayoutConfig cfg = new GameBarLayoutConfig();
        cfg.applyDefaultLayout(960, 540, 38, 524);
        cfg.toggleFavoriteGroup("grp_main");
        cfg.toggleFavoriteGroup("grp_end");

        java.util.Map<String, Integer> counts = java.util.Map.of("grp_main", 6, "grp_end", 4, "grp_other", 2);
        assertTrue(cfg.syncFavoriteGroupWindows(counts, 960, 540, 38, 524));

        GameBarWindowState wMain = cfg.windows.get(GameBarWidgetDef.groupWidgetId("grp_main"));
        GameBarWindowState wEnd = cfg.windows.get(GameBarWidgetDef.groupWidgetId("grp_end"));
        assertNotNull(wMain);
        assertNotNull(wEnd);
        assertTrue(wMain.visible && wMain.favorite);
        assertTrue(wEnd.visible && wEnd.favorite);
        // 有并行分组小窗时自动隐藏单框汇总「路径点总览」，避免挤在一起重复
        assertFalse(cfg.windows.get(GameBarWidgetDef.ID_WAYPOINTS).visible);

        // 两个新建的并行分组小窗之间不应重叠
        boolean overlap = wMain.x < wEnd.x + wEnd.width && wMain.x + wMain.width > wEnd.x
                && wMain.y < wEnd.y + wEnd.height && wMain.y + wMain.height > wEnd.y;
        assertFalse(overlap, "并行分组小窗发生重叠");

        // 取消收藏 grp_end 后应自动隐藏
        cfg.toggleFavoriteGroup("grp_end");
        assertTrue(cfg.syncFavoriteGroupWindows(counts, 960, 540, 38, 524));
        assertFalse(wEnd.visible);
        assertTrue(wMain.visible);

        // 删除 grp_main 后应自动清理残留窗口与收藏 ID
        java.util.Map<String, Integer> afterDelete = java.util.Map.of("grp_other", 2);
        assertTrue(cfg.syncFavoriteGroupWindows(afterDelete, 960, 540, 38, 524));
        assertNull(cfg.windows.get(GameBarWidgetDef.groupWidgetId("grp_main")));
        assertFalse(cfg.isFavoriteGroup("grp_main"));
    }

    @Test
    void bringToFrontAndJsonRoundTripPersistState(@TempDir Path tempDir) {
        GameBarLayoutConfig cfg = new GameBarLayoutConfig();
        cfg.applyDefaultLayout(800, 480, 38, 464);
        cfg.bringToFront(GameBarWidgetDef.ID_ESCAPE);
        assertEquals(GameBarWidgetDef.ID_ESCAPE, cfg.renderOrder.get(cfg.renderOrder.size() - 1));

        GameBarWindowState groupWin = cfg.getOrCreateGroupWindow("grp_machine", 800, 480, 38, 464);
        groupWin.visible = true;
        groupWin.favorite = true;
        cfg.panelOpacity = 0.78f;

        Path file = tempDir.resolve("gamebar_layout.json");
        cfg.saveTo(file);

        GameBarLayoutConfig loaded = GameBarLayoutConfig.loadFrom(file);
        assertEquals(0.78f, loaded.panelOpacity, 0.001f);
        assertTrue(loaded.windows.containsKey(GameBarWidgetDef.groupWidgetId("grp_machine")));
        assertTrue(loaded.windows.get(GameBarWidgetDef.groupWidgetId("grp_machine")).visible);
        assertEquals(List.of("grp_machine"), loaded.pinnedGroupIds());
    }
}
