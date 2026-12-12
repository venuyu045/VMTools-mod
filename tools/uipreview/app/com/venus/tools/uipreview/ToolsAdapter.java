package com.venus.tools.uipreview;

import com.venus.tools.ToolsClient;
import com.venus.tools.common.config.UiTheme;
import com.venus.tools.common.gui.ToolsSettingsScreen;
import com.venus.tools.escape.gui.AutoEscapeScreen;
import com.venus.tools.fashion.gui.WardrobeScreen;
import com.venus.tools.waypoint.WaypointGroup;
import com.venus.tools.waypoint.gui.EditGroupScreen;
import com.venus.tools.waypoint.gui.EditWaypointScreen;
import com.venus.tools.waypoint.gui.ImportConfirmScreen;
import com.venus.tools.waypoint.gui.WaypointScreen;
import com.venus.tools.waypoint.gui.WaypointSettingsScreen;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import uipreview.UiPreviewAdapter;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * VMTools 三合一全量界面的 UI 预览适配器。
 */
public class ToolsAdapter implements UiPreviewAdapter {

    private final Map<String, Scenario> scenarios = new LinkedHashMap<>();

    public ToolsAdapter() {
        register(new Scenario("wardrobe", "时装衣柜主界面（MC 原版风格 + 3D 展示预览）",
                screen -> {
                },
                (screen, w, h) -> new int[]{w - 1, h - 1}));

        register(new Scenario("wardrobe-selected", "时装衣柜（选中卡片 + 3D 模型展示）",
                screen -> selectFirstWardrobeCard(screen),
                (screen, w, h) -> new int[]{w - 1, h - 1}));

        register(new Scenario("waypoint", "路径点管理工作台（ClickGUI 自由浮窗 - MC 原版风格）",
                screen -> {
                },
                (screen, w, h) -> new int[]{w - 1, h - 1}));

        register(new Scenario("waypoint-dark-green", "路径点管理工作台（ClickGUI 自由浮窗 - 深绿风格）",
                screen -> {
                },
                (screen, w, h) -> new int[]{50, 56}));

        register(new Scenario("wardrobe-dark-green", "时装衣柜主界面（深绿风格 + 3D 展示预览）",
                screen -> selectFirstWardrobeCard(screen),
                (screen, w, h) -> new int[]{w - 1, h - 1}));

        register(new Scenario("tools-settings-dark-green", "VMTools 通用设置总览页（深绿风格）",
                screen -> {
                },
                (screen, w, h) -> new int[]{w - 1, h - 1}));

        register(new Scenario("auto-escape-dark-green", "自动脱险控制台（深绿风格）",
                screen -> {
                },
                (screen, w, h) -> new int[]{w - 1, h - 1}));

        register(new Scenario("edit-waypoint-dark-green", "添加路径点弹窗（深绿风格）",
                screen -> {
                },
                (screen, w, h) -> new int[]{w - 1, h - 1}));

        register(new Scenario("waypoint-frost-blue", "路径点工作台（冰川极光风格）",
                screen -> {
                },
                (screen, w, h) -> new int[]{50, 56}));

        register(new Scenario("wardrobe-amethyst", "时装衣柜（紫晶幻夜风格）",
                screen -> selectFirstWardrobeCard(screen),
                (screen, w, h) -> new int[]{w - 1, h - 1}));

        register(new Scenario("tools-settings-gold-obsidian", "通用设置（鎏金黑曜风格）",
                screen -> {
                },
                (screen, w, h) -> new int[]{w - 1, h - 1}));

        register(new Scenario("wardrobe-ivory-light", "时装衣柜（极简云白风格）",
                screen -> selectFirstWardrobeCard(screen),
                (screen, w, h) -> new int[]{w - 1, h - 1}));

        register(new Scenario("waypoint-ivory-light", "路径点工作台（极简云白风格）",
                screen -> {
                },
                (screen, w, h) -> new int[]{50, 56}));

        register(new Scenario("waypoint-search", "路径点管理（搜索过滤态）",
                screen -> {
                    EditBox search = findFirstEditBox(screen);
                    if (search != null) {
                        search.insertText("矿");
                    }
                },
                (screen, w, h) -> new int[]{w - 1, h - 1}));

        register(new Scenario("edit-waypoint", "添加 / 编辑路径点弹窗（验证无巨大灰白框）",
                screen -> {
                },
                (screen, w, h) -> new int[]{w - 1, h - 1}));

        register(new Scenario("edit-group", "新建 / 编辑分组弹窗（验证无巨大灰白框）",
                screen -> {
                },
                (screen, w, h) -> new int[]{w - 1, h - 1}));

        register(new Scenario("import-confirm", "导入确认弹窗（含命令摘要预览）",
                screen -> {
                },
                (screen, w, h) -> new int[]{w - 1, h - 1}));

        register(new Scenario("waypoint-settings", "路径点传送设置弹窗",
                screen -> {
                },
                (screen, w, h) -> new int[]{w - 1, h - 1}));

        register(new Scenario("tools-settings", "VMTools 通用设置总览页",
                screen -> {
                },
                (screen, w, h) -> new int[]{w - 1, h - 1}));

        register(new Scenario("auto-escape", "虚空脱离与低血量自动脱险控制台",
                screen -> {
                },
                (screen, w, h) -> new int[]{w - 1, h - 1}));
    }

    private void register(Scenario s) {
        scenarios.put(s.name(), s);
    }

    @Override
    public String modId() {
        return ToolsClient.MOD_ID;
    }

    @Override
    public void installFixtures(String scenarioName, Path workDir) {
        Fixtures.installBase();
        UiTheme theme = UiTheme.MC_VANILLA;
        if (scenarioName != null) {
            if (scenarioName.endsWith("-dark-green")) {
                theme = UiTheme.DARK_GREEN;
            } else if (scenarioName.endsWith("-frost-blue")) {
                theme = UiTheme.FROST_BLUE;
            } else if (scenarioName.endsWith("-amethyst")) {
                theme = UiTheme.AMETHYST;
            } else if (scenarioName.endsWith("-gold-obsidian")) {
                theme = UiTheme.GOLD_OBSIDIAN;
            } else if (scenarioName.endsWith("-ivory-light")) {
                theme = UiTheme.IVORY_LIGHT;
            }
        }
        ToolsClient.getInstance().getConfig().setUiTheme(theme);
    }

    @Override
    public Screen createScreen() {
        return WardrobeScreen.createScreen(null);
    }

    @Override
    public Screen createScreen(String scenarioName) {
        WaypointScreen baseWaypoint = new WaypointScreen();
        List<WaypointGroup> groups = ToolsClient.getInstance().getWaypointManager().getGroups();
        WaypointGroup firstGroup = groups.isEmpty() ? null : groups.get(0);

        return switch (scenarioName) {
            case "wardrobe", "wardrobe-selected", "wardrobe-dark-green",
                 "wardrobe-amethyst", "wardrobe-ivory-light" -> WardrobeScreen.createScreen(null);
            case "waypoint", "waypoint-search", "waypoint-dark-green",
                 "waypoint-frost-blue", "waypoint-ivory-light" -> baseWaypoint;
            case "edit-waypoint", "edit-waypoint-dark-green" -> new EditWaypointScreen(baseWaypoint, null, firstGroup);
            case "edit-group" -> new EditGroupScreen(baseWaypoint, null);
            case "import-confirm" -> new ImportConfirmScreen(baseWaypoint, Fixtures.sampleImportGroups());
            case "waypoint-settings" -> new WaypointSettingsScreen(baseWaypoint);
            case "tools-settings", "tools-settings-dark-green", "tools-settings-gold-obsidian" ->
                    new ToolsSettingsScreen(null);
            case "auto-escape", "auto-escape-dark-green" -> new AutoEscapeScreen(null);
            default -> WardrobeScreen.createScreen(null);
        };
    }

    @Override
    public Map<String, Scenario> scenarios() {
        return scenarios;
    }

    @Override
    public Map<String, Object> describeState(Screen screen) {
        return Map.of("screen", screen.getClass().getSimpleName());
    }

    private static void selectFirstWardrobeCard(Screen screen) {
        screen.keyPressed(new net.minecraft.client.input.KeyEvent(
                com.mojang.blaze3d.platform.InputConstants.KEY_RIGHT, 0, 0));
    }

    private static EditBox findFirstEditBox(Screen screen) {
        for (var child : screen.children()) {
            if (child instanceof EditBox box) {
                return box;
            }
        }
        return null;
    }
}
