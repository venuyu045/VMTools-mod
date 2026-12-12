package com.venus.tools.uipreview;

import com.venus.tools.ToolsClient;
import com.venus.tools.common.config.ToolsConfig;
import com.venus.tools.common.gui.UIState;
import com.venus.tools.escape.AutoEscapeManager;
import com.venus.tools.escape.HealthMonitorManager;
import com.venus.tools.fashion.cosmetic.CosmeticCategory;
import com.venus.tools.fashion.cosmetic.CosmeticDefinition;
import com.venus.tools.fashion.cosmetic.CosmeticPack;
import com.venus.tools.fashion.cosmetic.CosmeticRegistry;
import com.venus.tools.fashion.cosmetic.LocalLoadout;
import com.venus.tools.fashion.cosmetic.WardrobeCollection;
import com.venus.tools.waypoint.Waypoint;
import com.venus.tools.waypoint.WaypointColor;
import com.venus.tools.waypoint.WaypointGroup;
import com.venus.tools.waypoint.WaypointManager;

import java.nio.file.Path;
import java.util.List;
import java.util.Set;

/**
 * UI 预览器的测试数据灌入器。
 */
public final class Fixtures {

    private Fixtures() {
    }

    public static void installBase() {
        UIState.reset();
        ToolsClient.getInstance().replaceConfig(new ToolsConfig());

        WaypointManager wm = new WaypointManager();

        WaypointGroup common = new WaypointGroup("常用地点");
        common.setColor(WaypointColor.CYAN);
        common.setExpanded(true);
        common.addWaypoint(new Waypoint("主城广场", "/warp spawn", common.getId()));
        Waypoint home = new Waypoint("温馨家园", "/home base", common.getId());
        home.setColor(WaypointColor.GREEN);
        home.setAutoConfirm(Boolean.TRUE);
        common.addWaypoint(home);
        Waypoint shop = new Waypoint("红石商店", "/res tp shop", common.getId());
        shop.setColor(WaypointColor.YELLOW);
        common.addWaypoint(shop);

        WaypointGroup mine = new WaypointGroup("矿洞");
        mine.setColor(WaypointColor.ORANGE);
        mine.setExpanded(true);
        Waypoint m1 = new Waypoint("深层钻石矿道", "/res tp diamond_mine", mine.getId());
        m1.setColor(WaypointColor.BLUE);
        mine.addWaypoint(m1);
        Waypoint m2 = new Waypoint("下界远古残骸", "/res tp nether_mine", mine.getId());
        m2.setColor(WaypointColor.RED);
        mine.addWaypoint(m2);

        WaypointGroup village = new WaypointGroup("村庄");
        village.setColor(WaypointColor.PURPLE);
        village.setExpanded(false);
        village.addWaypoint(new Waypoint("图书管理员交易所", "/res tp librarian", village.getId()));

        wm.addGroup(common);
        wm.addGroup(mine);
        wm.addGroup(village);
        ToolsClient.getInstance().setWaypointManager(wm);

        // 脱险与低血量监控预设日志
        AutoEscapeManager.getInstance().setLogEntries(List.of(
                "[22:10:04] 自动脱离触发: /home safe (距虚空 12 格)",
                "[22:14:22] 延迟确认已执行: /tpaccept"
        ));
        HealthMonitorManager.getInstance().getConfig().setEnabled(true);
        HealthMonitorManager.getInstance().setLogEntries(List.of(
                "[22:18:51] 低血量脱离触发: HP 4.5 <= 6.0 -> /home"
        ));

        // 时装测试数据
        CosmeticDefinition alien = new CosmeticDefinition(
                "lw_alien", "alien", "Alien",
                CosmeticCategory.PET, Path.of("alien.geo.json"), Path.of("alien.png"),
                null, null, "body", Set.of(), 1.0f);
        CosmeticDefinition easter = new CosmeticDefinition(
                "lw_easter", "basket", "Easter Basket",
                CosmeticCategory.BACK, Path.of("basket.geo.json"), Path.of("basket.png"),
                null, null, "body", Set.of(), 1.0f);
        CosmeticDefinition foxEars = new CosmeticDefinition(
                "em_fox", "ears", "Em Fox Ears",
                CosmeticCategory.HAT, Path.of("ears.geo.json"), Path.of("ears.png"),
                null, null, "head", Set.of(), 1.0f);
        CosmeticDefinition iceWings = new CosmeticDefinition(
                "vm_wings", "ice", "Ice Wings",
                CosmeticCategory.WINGS, Path.of("ice.geo.json"), Path.of("ice.png"),
                null, null, "body", Set.of(), 1.0f);

        CosmeticRegistry.getInstance().setFixtures(List.of(
                new CosmeticPack("demo", "演示时装包", "1.0.0", "Venus_Yu", "MIT",
                        Path.of("demo"), List.of(alien, easter, foxEars, iceWings))
        ));

        WardrobeCollection.getInstance().setFixtures(true, true, List.of(
                new WardrobeCollection.Entry("lw_alien:alien", "Alien", "pet", "lw_alien"),
                new WardrobeCollection.Entry("lw_easter:basket", "Easter Basket", "back", "lw_easter"),
                new WardrobeCollection.Entry("em_fox:ears", "Em Fox Ears", "hat", "em_fox"),
                new WardrobeCollection.Entry("vm_wings:ice", "Ice Wings", "wings", "vm_wings")
        ));

        LocalLoadout.getInstance().clear();
        LocalLoadout.getInstance().wear("pet", "lw_alien:alien");
        LocalLoadout.getInstance().wear("wings", "vm_wings:ice");
    }

    public static List<WaypointGroup> sampleImportGroups() {
        WaypointGroup g = new WaypointGroup("导入测试分组");
        g.setColor(WaypointColor.GREEN);
        g.addWaypoint(new Waypoint("末地经验塔", "/res tp end_farm", g.getId()));
        g.addWaypoint(new Waypoint("监守者刷怪笼", "/res tp deep_dark", g.getId()));
        return List.of(g);
    }
}
