package com.venus.tools.common.config;

import com.venus.tools.escape.AutoEscapeConfig;
import com.venus.tools.escape.HealthMonitorConfig;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 构建覆盖全部模组设置的声明式 {@link ConfigEntry} 列表。
 *
 * <p>将分散在 {@link CommonSettings} / {@link WaypointSettings} / {@link PingSettings} /
 * {@link FashionSettings} / {@link AutoEscapeConfig} / {@link HealthMonitorConfig} 的全部设置项
 * 统一纳入 6 个标签页，方便统一设置页展示与单元测试验证。
 */
public final class ToolsConfigModel {

    private ToolsConfigModel() {
    }

    /** 快捷跳转回调接口（由 GUI 屏幕提供，纯单测传 {@code null} 即可）。 */
    public interface NavigationActions {
        default void openHome() {}
        default void openKeymapMemory() {}
        default void openWaypoints() {}
        default void openWardrobe() {}
        default void openTechnical() {}
        default void openMarkZone() {}
        default void openColorSettings() {}
        default void openSettingsSync() {}
        default void openCustomCommands() {}
        default void openBlockSearch() {}
        default void openContainerDebug() {}
        default void openWarehouseSearch() {}
        default void openEscapeLogs() {}
        default void replayTutorial() {}
        default void checkUpdatesNow() {}
    }

    public static List<ConfigEntry<?>> buildEntries(
            ToolsConfig toolsConfig,
            AutoEscapeConfig autoEscape,
            HealthMonitorConfig healthMonitor,
            NavigationActions actions
    ) {
        ToolsConfig cfg = toolsConfig == null ? new ToolsConfig() : toolsConfig;
        AutoEscapeConfig escapeCfg = autoEscape == null ? new AutoEscapeConfig() : autoEscape;
        HealthMonitorConfig healthCfg = healthMonitor == null ? new HealthMonitorConfig() : healthMonitor;
        NavigationActions nav = actions == null ? new NavigationActions() {} : actions;

        CommonSettings common = cfg.getCommon();
        KeybindSettings keybinds = cfg.getKeybinds();
        WaypointSettings waypoint = cfg.getWaypoint();
        PingSettings ping = cfg.getPing();
        FashionSettings fashion = cfg.getFashion();
        TechnicalSettings technical = cfg.getTechnical();

        List<ConfigEntry<?>> list = new ArrayList<>();

        // ==================== 1. 通用与外观 ====================
        list.add(ConfigEntry.enumCycle(
                "common.ui_theme", ConfigEntry.TabCategory.GENERAL,
                "界面外观主题",
                "切换全模组所有界面的方块材质、配色与专属生物阵容（橡木 / 深板岩）。",
                UiTheme.OAK_WOOD,
                common::getUiTheme, common::setUiTheme,
                UiTheme::next,
                ToolsConfigModel::themeDisplayName));

        list.add(ConfigEntry.floatSlider(
                "common.ui_scale", ConfigEntry.TabCategory.GENERAL,
                "界面缩放比例",
                "调节面板与预览缩放倍率（0.50× ~ 2.00×）。",
                1.0f, 0.5f, 2.0f, 0.05f, 2, "×",
                common::getUiScale, common::setUiScale));

        list.add(ConfigEntry.intSlider(
                "common.animation_duration", ConfigEntry.TabCategory.GENERAL,
                "打开动画时长",
                "界面打开淡入过渡时长（0 = 立即显示，单位毫秒）。",
                200, 0, 1000, 50, " ms",
                common::getAnimationDuration, common::setAnimationDuration));

        list.add(ConfigEntry.boolEntry(
                "common.toast_enabled", ConfigEntry.TabCategory.GENERAL,
                "启用 Toast 提示",
                "开启或关闭右上角保存/换装/操作反馈弹窗。",
                true,
                common::isToastEnabled, common::setToastEnabled));

        list.add(ConfigEntry.boolEntry(
                "common.custom_skin_enabled", ConfigEntry.TabCategory.GENERAL,
                "方块材质与生物贴图",
                "启用橡木 / 深板岩主题的无缝底纹与专属生物精灵贴图；关闭时自动回退为矢量绘制。",
                true,
                common::isCustomSkinEnabled, common::setCustomSkinEnabled));

        list.add(ConfigEntry.boolEntry(
                "common.open_home_by_default", ConfigEntry.TabCategory.GENERAL,
                "默认打开 Game Bar 主页",
                "开启后按路径点快捷键（默认 M）优先进入 Xbox Game Bar 风格自由排版主页；关闭后直接打开经典多栏路径点界面。",
                true,
                common::isOpenHomeByDefault, common::setOpenHomeByDefault));

        list.add(ConfigEntry.actionLink(
                "common.open_home", ConfigEntry.TabCategory.GENERAL,
                "Game Bar 浮动主页",
                "打开全新的顶部功能栏 + 可自由拖动与缩放小窗口工作台主页。",
                "打开主页工作台…",
                nav::openHome));

        list.add(ConfigEntry.boolEntry(
                "common.check_updates", ConfigEntry.TabCategory.GENERAL,
                "自动检查模组更新",
                "进服时后台静默检查网站是否有 VMTools 新版本，发现更新时在聊天栏提示可点击跳转的网站链接。",
                true,
                common::isCheckUpdates, common::setCheckUpdates));

        list.add(ConfigEntry.actionLink(
                "common.check_updates_now", ConfigEntry.TabCategory.GENERAL,
                "检查模组新版本",
                "立即向 VMTools 网站查询最新可用版本，发现更新后将在聊天栏提供跳转链接。",
                "立即检查更新…",
                nav::checkUpdatesNow));

        list.add(ConfigEntry.actionLink(
                "common.keymap_memory", ConfigEntry.TabCategory.GENERAL,
                "全键盘键位记忆本",
                "查看所有原版与第三方模组快捷键分布，并为组合键添加自定义备忘录。",
                "打开键位记忆本…",
                nav::openKeymapMemory));

        list.add(ConfigEntry.actionLink(
                "common.replay_tutorial", ConfigEntry.TabCategory.GENERAL,
                "新手分步教程",
                "重新打开首次进入世界时的 Spotlight 高亮气泡分步功能引导。",
                "重播新手教程…",
                nav::replayTutorial));

        // ==================== 1.5. 按键绑定（模组内统一管理，不再注册到 MC 控制设置） ====================
        list.add(ConfigEntry.keybindEntry(
                "keybind.open_settings", ConfigEntry.TabCategory.KEYBINDS,
                "打开模组设置",
                "打开 VMTools 全部设置界面的快捷键（默认 V + M；左键点击录制，按 Esc 或右键设为未绑定）。",
                KeybindSettings.DEFAULT_OPEN_SETTINGS,
                keybinds::getOpenSettings, keybinds::setOpenSettings));

        list.add(ConfigEntry.keybindEntry(
                "keybind.open_home", ConfigEntry.TabCategory.KEYBINDS,
                "打开 Game Bar 主页",
                "直接打开 Xbox Game Bar 风格自由排版主页的快捷键（默认 V + H）。",
                KeybindSettings.DEFAULT_OPEN_HOME,
                keybinds::getOpenHome, keybinds::setOpenHome));

        list.add(ConfigEntry.keybindEntry(
                "keybind.open_waypoints", ConfigEntry.TabCategory.KEYBINDS,
                "打开路径点管理",
                "打开路径点管理工作台的快捷键（默认 M；支持单键或组合键）。",
                KeybindSettings.DEFAULT_OPEN_WAYPOINTS,
                keybinds::getOpenWaypoints, keybinds::setOpenWaypoints));

        list.add(ConfigEntry.keybindEntry(
                "keybind.open_wardrobe", ConfigEntry.TabCategory.KEYBINDS,
                "打开时装衣柜",
                "打开 3D 时装衣柜界面的快捷键（默认 K；支持单键或组合键）。",
                KeybindSettings.DEFAULT_OPEN_WARDROBE,
                keybinds::getOpenWardrobe, keybinds::setOpenWardrobe));

        list.add(ConfigEntry.keybindEntry(
                "keybind.ping", ConfigEntry.TabCategory.KEYBINDS,
                "快捷标点 / 长按预览",
                "短按立即标点，长按进入 3D 高亮预览的快捷键（默认 鼠标中键；支持鼠标或键盘按键）。",
                KeybindSettings.DEFAULT_PING,
                keybinds::getPing, keybinds::setPing));

        list.add(ConfigEntry.keybindEntry(
                "keybind.emote_wheel", ConfigEntry.TabCategory.KEYBINDS,
                "打开表情托盘",
                "呼出径向表情托盘的快捷键（默认 G；支持按住滑选松手发送）。",
                KeybindSettings.DEFAULT_EMOTE_WHEEL,
                keybinds::getEmoteWheel, keybinds::setEmoteWheel));

        list.add(ConfigEntry.keybindEntry(
                "keybind.open_keymap_memory", ConfigEntry.TabCategory.KEYBINDS,
                "打开键位记忆本",
                "快速打开全键盘键位记忆本的快捷键（默认 未绑定）。",
                KeybindSettings.DEFAULT_OPEN_KEYMAP_MEMORY,
                keybinds::getOpenKeymapMemory, keybinds::setOpenKeymapMemory));

        list.add(ConfigEntry.keybindEntry(
                "keybind.enderchest", ConfigEntry.TabCategory.KEYBINDS,
                "一键打开末影箱",
                "直接执行路径点顶栏的末影箱命令（默认 未绑定，可在「路径点与传送」修改命令）。",
                KeybindSettings.DEFAULT_ENDERCHEST,
                keybinds::getEnderchest, keybinds::setEnderchest));

        list.add(ConfigEntry.keybindEntry(
                "keybind.open_technical", ConfigEntry.TabCategory.KEYBINDS,
                "打开生电辅助",
                "打开生电辅助快捷开关面板的快捷键（默认 未绑定；支持单键或组合键）。",
                KeybindSettings.DEFAULT_OPEN_TECHNICAL,
                keybinds::getOpenTechnical, keybinds::setOpenTechnical));

        list.add(ConfigEntry.keybindEntry(
                "keybind.toggle_air_place", ConfigEntry.TabCategory.KEYBINDS,
                "切换浮空放置",
                "快捷开启或关闭浮空放置（凭空在空中放方块）的快捷键（默认 未绑定；支持单键或组合键）。",
                KeybindSettings.DEFAULT_TOGGLE_AIR_PLACE,
                keybinds::getToggleAirPlace, keybinds::setToggleAirPlace));

        list.add(ConfigEntry.keybindEntry(
                "keybind.open_block_search", ConfigEntry.TabCategory.KEYBINDS,
                "打开方块透视搜索",
                "打开方块模糊搜索与多选透视高亮界面的快捷键（默认 未绑定；支持单键或组合键）。",
                KeybindSettings.DEFAULT_OPEN_BLOCK_SEARCH,
                keybinds::getOpenBlockSearch, keybinds::setOpenBlockSearch));

        list.add(ConfigEntry.keybindEntry(
                "keybind.open_warehouse_search", ConfigEntry.TabCategory.KEYBINDS,
                "打开仓库物品搜索",
                "打开 VMTools 网站仓库物品搜索与箱子定位高亮界面的快捷键（默认 未绑定；支持单键或组合键）。",
                KeybindSettings.DEFAULT_OPEN_WAREHOUSE_SEARCH,
                keybinds::getOpenWarehouseSearch, keybinds::setOpenWarehouseSearch));

        list.add(ConfigEntry.keybindEntry(
                "keybind.open_container_debug", ConfigEntry.TabCategory.KEYBINDS,
                "打开容器调试标记",
                "打开生电容器调试追踪工作台（设定范围、选择合成器/容器、查看完成进度）的快捷键（默认 未绑定）。",
                KeybindSettings.DEFAULT_OPEN_CONTAINER_DEBUG,
                keybinds::getOpenContainerDebug, keybinds::setOpenContainerDebug));

        list.add(ConfigEntry.keybindEntry(
                "keybind.toggle_container_debug", ConfigEntry.TabCategory.KEYBINDS,
                "切换准星容器完成状态",
                "将准星对准的目标容器/方块在「未完成 ↔ 已完成」间手动切换的快捷键（默认 未绑定）。",
                KeybindSettings.DEFAULT_TOGGLE_CONTAINER_DEBUG,
                keybinds::getToggleContainerDebug, keybinds::setToggleContainerDebug));

        list.add(ConfigEntry.keybindEntry(
                "keybind.set_container_debug_pos1", ConfigEntry.TabCategory.KEYBINDS,
                "设容器调试 Pos1（摄像机）",
                "按当前渲染摄像机所在方块坐标设置选区 Pos1，支持灵魂出窍/自由相机定位（默认 未绑定）。",
                KeybindSettings.DEFAULT_SET_CONTAINER_DEBUG_POS1,
                keybinds::getSetContainerDebugPos1, keybinds::setSetContainerDebugPos1));

        list.add(ConfigEntry.keybindEntry(
                "keybind.set_container_debug_pos2", ConfigEntry.TabCategory.KEYBINDS,
                "设容器调试 Pos2（摄像机）",
                "按当前渲染摄像机所在方块坐标设置选区 Pos2，支持灵魂出窍/自由相机定位（默认 未绑定）。",
                KeybindSettings.DEFAULT_SET_CONTAINER_DEBUG_POS2,
                keybinds::getSetContainerDebugPos2, keybinds::setSetContainerDebugPos2));

        list.add(ConfigEntry.keybindEntry(
                "keybind.open_markzone", ConfigEntry.TabCategory.KEYBINDS,
                "打开标记区",
                "打开标记区界面的快捷键（默认 未绑定；支持单键或组合键）。",
                KeybindSettings.DEFAULT_OPEN_MARKZONE,
                keybinds::getOpenMarkZone, keybinds::setOpenMarkZone));

        // ==================== 2. 路径点与传送 ====================
        list.add(ConfigEntry.boolEntry(
                "waypoint.auto_confirm", ConfigEntry.TabCategory.WAYPOINT,
                "传送后自动确认",
                "触发路径点传送后，等待指定延迟自动发送二次确认命令（如领地传送确认）。",
                false,
                waypoint::isAutoConfirmTeleport, waypoint::setAutoConfirmTeleport));

        list.add(ConfigEntry.stringEntry(
                "waypoint.confirm_command", ConfigEntry.TabCategory.WAYPOINT,
                "自动确认命令",
                "自动确认时发送的命令内容（无需加斜杠，例如 res tpconfirm）。",
                "res tpconfirm", 64,
                s -> s != null && !hasControlChars(s),
                waypoint::getConfirmCommand, waypoint::setConfirmCommand));

        list.add(ConfigEntry.intSlider(
                "waypoint.confirm_delay", ConfigEntry.TabCategory.WAYPOINT,
                "自动确认延迟",
                "发送主传送命令后等待多少毫秒再发送确认命令（100 ~ 2000 ms）。",
                200, 100, 2000, 50, " ms",
                waypoint::getConfirmDelay, waypoint::setConfirmDelay));

        list.add(ConfigEntry.boolEntry(
                "waypoint.freeze_enabled", ConfigEntry.TabCategory.WAYPOINT,
                "绕过传送移动检测",
                "执行传送命令时短暂冻结移动发包，防止误判移动取消传送（收到传送回包会立即解除）。",
                true,
                waypoint::isFreezeEnabled, waypoint::setFreezeEnabled));

        list.add(ConfigEntry.intSlider(
                "waypoint.freeze_duration_ms", ConfigEntry.TabCategory.WAYPOINT,
                "冻结最长安全时长",
                "覆盖网络延迟、自动确认与服务端 TPS 抖动的安全上限（2000 ~ 10000 ms，默认 4000 ms；传送完成会自动提前解除）。",
                4000, 2000, 10000, 250, " ms",
                waypoint::getFreezeDurationMs, waypoint::setFreezeDurationMs));

        list.add(ConfigEntry.stringEntry(
                "waypoint.quick_tp_command", ConfigEntry.TabCategory.WAYPOINT,
                "快捷传送命令模板",
                "Tab 列表玩家快捷传送使用的默认命令模板，{player} 会替换为目标玩家名。",
                "/tpa {player}", 64,
                s -> s != null && !s.isBlank() && !hasControlChars(s),
                waypoint::getQuickTeleportCommand, waypoint::setQuickTeleportCommand));

        list.add(ConfigEntry.stringEntry(
                "waypoint.enderchest_command", ConfigEntry.TabCategory.WAYPOINT,
                "末影箱快捷命令",
                "路径点顶栏「末影箱」按钮及末影箱快捷键共用的命令（如 enderchest、ec，无需斜杠）。",
                "enderchest", 50,
                s -> s != null && !s.isBlank() && !hasControlChars(s),
                waypoint::getEnderchestCommand, waypoint::setEnderchestCommand));

        list.add(ConfigEntry.actionLink(
                "waypoint.open_screen", ConfigEntry.TabCategory.WAYPOINT,
                "路径点管理工作台",
                "打开 ClickGUI 多分组路径点浮窗工作台。",
                "打开路径点…",
                nav::openWaypoints));

        // ==================== 3. 标点与高亮 ====================
        list.add(ConfigEntry.boolEntry(
                "ping.enabled", ConfigEntry.TabCategory.PING,
                "启用快捷标点系统",
                "总开关：关闭后不发标点、不轮询也不在 HUD 绘制任何标点。",
                true,
                ping::isEnabled, ping::setEnabled));

        list.add(ConfigEntry.boolEntry(
                "ping.show_own", ConfigEntry.TabCategory.PING,
                "显示自己的标点",
                "是否在屏幕上显示自己发出的标点。",
                true,
                ping::isShowOwnPings, ping::setShowOwnPings));

        list.add(ConfigEntry.boolEntry(
                "ping.show_others", ConfigEntry.TabCategory.PING,
                "显示队友的标点",
                "是否在屏幕上显示同房间其他玩家发来的标点。",
                true,
                ping::isShowOthersPings, ping::setShowOthersPings));

        list.add(ConfigEntry.boolEntry(
                "ping.show_distance", ConfigEntry.TabCategory.PING,
                "显示距离标签",
                "在标点与边缘指示箭头旁显示与玩家的实时距离。",
                true,
                ping::isShowDistance, ping::setShowDistance));

        list.add(ConfigEntry.boolEntry(
                "ping.show_names", ConfigEntry.TabCategory.PING,
                "始终显示标点者名字",
                "关闭时仅在按住 Tab 列表键时展示标点发起者名称。",
                false,
                ping::isShowPlayerNames, ping::setShowPlayerNames));

        list.add(ConfigEntry.boolEntry(
                "ping.play_sound", ConfigEntry.TabCategory.PING,
                "播放标点提示音",
                "自己标点或收到队友新标点时播放提示音效。",
                true,
                ping::isPlaySound, ping::setPlaySound));

        list.add(ConfigEntry.intSlider(
                "ping.sound_volume", ConfigEntry.TabCategory.PING,
                "提示音音量",
                "调节标点提示音效音量（0% ~ 100%）。",
                70, 0, 100, 1, "%",
                () -> Math.round(ping.getSoundVolume() * 100f),
                v -> ping.setSoundVolume(v / 100f)));

        list.add(ConfigEntry.intSlider(
                "ping.max_distance", ConfigEntry.TabCategory.PING,
                "图标最远可见距离",
                "超过此格数的屏幕内标点将平滑淡出，屏幕外改由边缘箭头指示。",
                96, 8, 512, 8, " 格",
                ping::getMaxIconDistance, ping::setMaxIconDistance));

        list.add(ConfigEntry.intSlider(
                "ping.ttl_seconds", ConfigEntry.TabCategory.PING,
                "标点存活时长",
                "本地标点显示时长（3 ~ 20 秒）。",
                20, 3, 20, 1, " 秒",
                ping::getPingTtlSeconds, ping::setPingTtlSeconds));

        list.add(ConfigEntry.intSlider(
                "ping.poll_timeout", ConfigEntry.TabCategory.PING,
                "长轮询等待超时",
                "向标点中继拉取更新的单次长轮询挂起时长（5 ~ 25 秒）。",
                20, 5, 25, 1, " 秒",
                ping::getPollTimeoutSeconds, ping::setPollTimeoutSeconds));

        list.add(ConfigEntry.boolEntry(
                "ping.show_edge", ConfigEntry.TabCategory.PING,
                "屏幕边缘方向箭头",
                "标点位于视野外或背后时在屏幕边缘绘制方向箭头。",
                true,
                ping::isShowEdgeIndicator, ping::setShowEdgeIndicator));

        list.add(ConfigEntry.boolEntry(
                "ping.show_entity_icons", ConfigEntry.TabCategory.PING,
                "显示实体小图标",
                "标中玩家、掉落物或生物时，在徽章内显示头像/物品/刷怪蛋图标。",
                true,
                ping::isShowEntityIcons, ping::setShowEntityIcons));

        list.add(ConfigEntry.boolEntry(
                "ping.track_entities", ConfigEntry.TabCategory.PING,
                "实时追踪移动实体",
                "标中移动中的实体时每帧插值跟随移动，实体死亡或被拾取后自动消失。",
                true,
                ping::isTrackEntities, ping::setTrackEntities));

        list.add(ConfigEntry.intSlider(
                "ping.marker_scale", ConfigEntry.TabCategory.PING,
                "标点缩放比例",
                "统一调节屏幕标点徽章大小（60% ~ 160%）。",
                100, 60, 160, 5, "%",
                ping::getMarkerScalePercent, ping::setMarkerScalePercent));

        list.add(ConfigEntry.boolEntry(
                "ping.highlight_targets", ConfigEntry.TabCategory.PING,
                "3D 目标高亮描边",
                "长按标记键或标中目标时在世界中渲染方块/实体高亮描边（支持多方块与红石参数）。",
                true,
                ping::isHighlightTargets, ping::setHighlightTargets));

        list.add(ConfigEntry.boolEntry(
                "ping.entity_box_fallback", ConfigEntry.TabCategory.PING,
                "实体包围盒线框兜底",
                "针对 Iris 等部分光影覆盖原版实体轮廓的场景，额外绘制 3D 实体包围盒描边线框。",
                false,
                ping::isEntityBoxFallback, ping::setEntityBoxFallback));

        list.add(ConfigEntry.boolEntry(
                "ping.skip_decorative_foliage", ConfigEntry.TabCategory.PING,
                "射线穿透装饰性花草",
                "准星拾取时穿透高草、花朵等装饰方块，但绝不穿透红石元件与交互方块。",
                true,
                ping::isSkipDecorativeFoliage, ping::setSkipDecorativeFoliage));

        list.add(ConfigEntry.stringList(
                "ping.muted_players", ConfigEntry.TabCategory.PING,
                "单玩家标点屏蔽名单",
                "屏蔽指定玩家的标点渲染与提示音（支持在线玩家一键屏蔽/解封与手工管理）。",
                List.of(),
                () -> encodeMutedMap(ping.getMutedPlayers()),
                entriesList -> ping.setMutedPlayers(decodeMutedMap(entriesList))));

        list.add(ConfigEntry.boolEntry(
                "ping.show_status", ConfigEntry.TabCategory.PING,
                "显示 HUD 连接状态",
                "标点中继连接中/降级时在 HUD 显示简短状态提示。",
                true,
                ping::isShowStatus, ping::setShowStatus));

        list.add(ConfigEntry.boolEntry(
                "ping.degrade_local", ConfigEntry.TabCategory.PING,
                "断网降级为纯本地标点",
                "标点中继不可用时仍在本地显示自己的标点。",
                true,
                ping::isDegradeToLocal, ping::setDegradeToLocal));

        list.add(ConfigEntry.boolEntry(
                "ping.debug_logging", ConfigEntry.TabCategory.PING,
                "标点调试日志",
                "输出请求/响应摘要到客户端日志以排查网络问题。",
                false,
                ping::isDebugLogging, ping::setDebugLogging));

        list.add(ConfigEntry.stringEntry(
                "ping.api_url", ConfigEntry.TabCategory.PING,
                "标点后端地址覆盖",
                "留空表示自动跟随时装后端地址（/api/fashion → /api/ping）。",
                "", 300,
                s -> s != null && !hasControlChars(s),
                ping::getApiBaseUrl, ping::setApiBaseUrl));

        // ==================== 4. 时装与同步 ====================
        list.add(ConfigEntry.boolEntry(
                "fashion.enabled", ConfigEntry.TabCategory.FASHION,
                "启用时装渲染",
                "总开关：关闭后不再向渲染管线提交任何时装几何模型。",
                true,
                fashion::isEnabled, fashion::setEnabled));

        list.add(ConfigEntry.boolEntry(
                "fashion.render_others", ConfigEntry.TabCategory.FASHION,
                "渲染其他玩家时装",
                "是否渲染视野内其他玩家穿戴的云端/本地时装。",
                true,
                fashion::isRenderOtherPlayers, fashion::setRenderOtherPlayers));

        list.add(ConfigEntry.intSlider(
                "fashion.render_distance", ConfigEntry.TabCategory.FASHION,
                "时装渲染距离",
                "超过该格数的玩家不再渲染时装（0 = 不限制）。",
                64, 0, 512, 8, " 格",
                () -> (int) Math.round(fashion.getRenderDistance()),
                v -> fashion.setRenderDistance(v)));

        list.add(ConfigEntry.floatSlider(
                "fashion.scale", ConfigEntry.TabCategory.FASHION,
                "全局时装模型缩放",
                "与每件时装自身缩放相乘的全局倍率（0.05× ~ 8.00×）。",
                1.0f, 0.05f, 8.0f, 0.05f, 2, "×",
                fashion::getScale, fashion::setScale));

        list.add(ConfigEntry.boolEntry(
                "fashion.sync_enabled", ConfigEntry.TabCategory.FASHION,
                "启用云端穿戴同步",
                "进服自动认证并拉取/上传玩家时装穿戴配置。",
                true,
                fashion::isSyncEnabled, fashion::setSyncEnabled));

        list.add(ConfigEntry.boolEntry(
                "fashion.wardrobe_filter", ConfigEntry.TabCategory.FASHION,
                "衣柜仅显示网站收藏",
                "开启后衣柜只展示已绑定网站账号里加入衣柜的时装。",
                true,
                fashion::isWardrobeFilterEnabled, fashion::setWardrobeFilterEnabled));

        list.add(ConfigEntry.boolEntry(
                "fashion.download_packs", ConfigEntry.TabCategory.FASHION,
                "自动下载服务端时装包",
                "自动拉取穿戴所需的远程时装包（关闭后仅加载本地 packs）。",
                true,
                fashion::isDownloadServerPacks, fashion::setDownloadServerPacks));

        list.add(ConfigEntry.intSlider(
                "fashion.refresh_interval", ConfigEntry.TabCategory.FASHION,
                "他人穿戴刷新间隔",
                "定时拉取同服玩家时装变更的周期（秒，0 = 关闭定时刷新）。",
                45, 0, 3600, 5, " 秒",
                fashion::getRefreshIntervalSeconds, fashion::setRefreshIntervalSeconds));

        list.add(ConfigEntry.intSlider(
                "fashion.cache_mb", ConfigEntry.TabCategory.FASHION,
                "时装包缓存上限",
                "服务端下发时装包的磁盘缓存上限（MB，0 = 不限制）。",
                512, 0, 8192, 128, " MB",
                fashion::getMaxPackCacheMb, fashion::setMaxPackCacheMb));

        list.add(ConfigEntry.stringEntry(
                "fashion.api_url", ConfigEntry.TabCategory.FASHION,
                "时装后端地址",
                "网站后端基址（留空 = 纯本地离线模式）。",
                FashionSettings.DEFAULT_API_BASE_URL, 300,
                s -> s != null && !hasControlChars(s),
                fashion::getApiBaseUrl, fashion::setApiBaseUrl));

        list.add(ConfigEntry.stringEntry(
                "fashion.auth_server", ConfigEntry.TabCategory.FASHION,
                "皮肤站 Yggdrasil 地址",
                "外置登录皮肤站认证地址；留空则自动探测 authlib-injector 参数。",
                "", 300,
                s -> s != null && !hasControlChars(s),
                fashion::getAuthServer, fashion::setAuthServer));

        list.add(ConfigEntry.actionLink(
                "fashion.open_wardrobe", ConfigEntry.TabCategory.FASHION,
                "3D 时装衣柜",
                "打开 3D 可旋转实时预览时装衣柜界面。",
                "打开衣柜…",
                nav::openWardrobe));

        // ==================== 5. 自动逃逸 ====================
        list.add(ConfigEntry.boolEntry(
                "escape.void.enabled", ConfigEntry.TabCategory.ESCAPE,
                "启用虚空自动逃逸",
                "当玩家 Y 坐标低于设定阈值时自动执行逃逸命令。",
                true,
                escapeCfg::isEnabled, escapeCfg::setEnabled));

        list.add(ConfigEntry.stringEntry(
                "escape.void.threshold", ConfigEntry.TabCategory.ESCAPE,
                "虚空高度阈值 (Y)",
                "玩家 Y 坐标低于该数值时触发虚空逃逸（默认 -70.0）。",
                "-70.0", 16,
                ToolsConfigModel::isFiniteDoubleText,
                () -> String.valueOf(escapeCfg.getThreshold()),
                s -> escapeCfg.setThreshold(Double.parseDouble(s.trim()))));

        list.add(ConfigEntry.stringEntry(
                "escape.void.command", ConfigEntry.TabCategory.ESCAPE,
                "虚空逃逸命令",
                "虚空逃逸触发时自动发送的命令（例如 /ehomes home）。",
                "/ehomes home", 64,
                s -> s != null && !s.isBlank() && !hasControlChars(s),
                escapeCfg::getCommand, escapeCfg::setCommand));

        list.add(ConfigEntry.boolEntry(
                "escape.void.auto_confirm", ConfigEntry.TabCategory.ESCAPE,
                "虚空逃逸自动确认",
                "触发虚空逃逸命令后延迟发送二次确认命令。",
                true,
                escapeCfg::isAutoConfirm, escapeCfg::setAutoConfirm));

        list.add(ConfigEntry.stringEntry(
                "escape.void.confirm_command", ConfigEntry.TabCategory.ESCAPE,
                "虚空逃逸确认命令",
                "虚空逃逸自动确认命令内容（无需加斜杠）。",
                "res tpconfirm", 64,
                s -> s != null && !hasControlChars(s),
                escapeCfg::getConfirmCommand, escapeCfg::setConfirmCommand));

        list.add(ConfigEntry.intSlider(
                "escape.void.confirm_delay", ConfigEntry.TabCategory.ESCAPE,
                "虚空确认延迟",
                "虚空逃逸发送主命令后等待多少毫秒再发确认命令。",
                200, 100, 2000, 50, " ms",
                escapeCfg::getConfirmDelay, escapeCfg::setConfirmDelay));

        list.add(ConfigEntry.boolEntry(
                "escape.health.enabled", ConfigEntry.TabCategory.ESCAPE,
                "启用低血量自动逃逸",
                "当玩家当前生命值低于阈值时自动执行逃逸命令。",
                true,
                healthCfg::isEnabled, healthCfg::setEnabled));

        list.add(ConfigEntry.floatSlider(
                "escape.health.threshold", ConfigEntry.TabCategory.ESCAPE,
                "血量触发阈值",
                "生命值低于该值时触发（20.0 为满血，10.0 为半管血）。",
                10.0f, 1.0f, 20.0f, 0.5f, 1, " HP",
                () -> (float) healthCfg.getThreshold(),
                v -> healthCfg.setThreshold(v)));

        list.add(ConfigEntry.stringEntry(
                "escape.health.command", ConfigEntry.TabCategory.ESCAPE,
                "血量逃逸命令",
                "低血量触发时自动发送的命令（例如 /ehomes home）。",
                "/ehomes home", 64,
                s -> s != null && !s.isBlank() && !hasControlChars(s),
                healthCfg::getCommand, healthCfg::setCommand));

        list.add(ConfigEntry.boolEntry(
                "escape.health.auto_confirm", ConfigEntry.TabCategory.ESCAPE,
                "血量逃逸自动确认",
                "触发低血量逃逸命令后延迟发送二次确认命令。",
                true,
                healthCfg::isAutoConfirm, healthCfg::setAutoConfirm));

        list.add(ConfigEntry.stringEntry(
                "escape.health.confirm_command", ConfigEntry.TabCategory.ESCAPE,
                "血量逃逸确认命令",
                "低血量逃逸自动确认命令内容（无需加斜杠）。",
                "res tpconfirm", 64,
                s -> s != null && !hasControlChars(s),
                healthCfg::getConfirmCommand, healthCfg::setConfirmCommand));

        list.add(ConfigEntry.intSlider(
                "escape.health.confirm_delay", ConfigEntry.TabCategory.ESCAPE,
                "血量确认延迟",
                "血量逃逸发送主命令后等待多少毫秒再发确认命令。",
                200, 100, 2000, 50, " ms",
                healthCfg::getConfirmDelay, healthCfg::setConfirmDelay));

        list.add(ConfigEntry.actionLink(
                "escape.open_logs", ConfigEntry.TabCategory.ESCAPE,
                "实时逃逸监控与触发日志",
                "打开双栏逃逸监控仪表盘查看实时高度/生命值与历史触发记录。",
                "查看触发日志…",
                nav::openEscapeLogs));

        // ==================== 6. Tab 与表情 ====================
        list.add(ConfigEntry.boolEntry(
                "tab.enhanced_enabled", ConfigEntry.TabCategory.TAB_EMOTE,
                "启用增强 Tab 列表",
                "在 Tab 玩家列表分区展示真实玩家 / Bot 与挂机状态，并支持右键解锁交互传送与标点屏蔽。",
                true,
                common::isEnhancedTabEnabled, common::setEnhancedTabEnabled));

        list.add(ConfigEntry.boolEntry(
                "tab.group_bots", ConfigEntry.TabCategory.TAB_EMOTE,
                "Tab 列表分离玩家与 Bot",
                "开启后在 Tab 列表顶部优先展示真实玩家，下方独立分组展示假人 / Bot。",
                true,
                common::isTabGroupBots, common::setTabGroupBots));

        list.add(ConfigEntry.boolEntry(
                "tab.show_afk", ConfigEntry.TabCategory.TAB_EMOTE,
                "显示在线 / 挂机 / Bot 徽标",
                "对接网站后端实时展示玩家在线、挂机与 Bot 归属标记。",
                true,
                common::isTabShowAfkStatus, common::setTabShowAfkStatus));

        list.add(ConfigEntry.enumCycle(
                "tab.prefix_mode", ConfigEntry.TabCategory.TAB_EMOTE,
                "服标与组织标签展示方式",
                "隐藏列表中占用空间的 [main][理想乡] 等前缀，支持在「右键详情显示全部」与「悬停显示服务器与组织」两种方案间切换。",
                TabPrefixMode.RIGHT_CLICK_DETAIL,
                common::getTabPrefixMode, common::setTabPrefixMode,
                TabPrefixMode::next,
                TabPrefixMode::displayName));

        list.add(ConfigEntry.intSlider(
                "tab.presence_poll_seconds", ConfigEntry.TabCategory.TAB_EMOTE,
                "状态数据刷新间隔",
                "向网站后端查询在线玩家 Bot 与挂机状态的周期（5 ~ 60 秒）。",
                10, 5, 60, 1, " 秒",
                common::getTabPresencePollSeconds, common::setTabPresencePollSeconds));

        list.add(ConfigEntry.boolEntry(
                "emote.wheel_enabled", ConfigEntry.TabCategory.TAB_EMOTE,
                "启用表情托盘与头顶展示",
                "按表情键呼出径向表情轮盘并在玩家头顶同步渲染 3D 表情气泡。",
                true,
                common::isEmotesEnabled, common::setEmotesEnabled));

        list.add(ConfigEntry.intSlider(
                "emote.duration_ms", ConfigEntry.TabCategory.TAB_EMOTE,
                "表情头顶停留时长",
                "发送表情后在玩家头顶持续显示的时间（1500 ~ 8000 毫秒）。",
                3500, 1500, 8000, 250, " ms",
                common::getEmoteDurationMs, common::setEmoteDurationMs));

        list.add(ConfigEntry.intSlider(
                "emote.max_distance", ConfigEntry.TabCategory.TAB_EMOTE,
                "头顶表情可见距离",
                "超过此格数的玩家不再渲染头顶 3D 表情（8 ~ 128 格）。",
                48, 8, 128, 4, " 格",
                common::getEmoteMaxDistance, common::setEmoteMaxDistance));

        list.add(ConfigEntry.intSlider(
                "emote.wheel_radius", ConfigEntry.TabCategory.TAB_EMOTE,
                "表情轮盘半径",
                "调整径向表情轮盘的屏幕半径大小（52 ~ 110 像素）。",
                72, 52, 110, 2, " px",
                common::getEmoteWheelRadius, common::setEmoteWheelRadius));

        // ==================== 7. 生电辅助 ====================
        list.add(ConfigEntry.boolEntry(
                "technical.dropped_item_highlight", ConfigEntry.TabCategory.TECHNICAL,
                "物品/船/矿车透视渲染",
                "总开关：在渲染距离内为掉落物、船（含运输船/竹筏）与全部类型矿车绘制穿墙半透明方块与细轮廓框。",
                false,
                technical::isDroppedItemHighlightEnabled, technical::setDroppedItemHighlightEnabled));

        list.add(ConfigEntry.boolEntry(
                "technical.highlight_dropped_items", ConfigEntry.TabCategory.TECHNICAL,
                "透视显示掉落物",
                "总开关开启时，是否透视渲染掉落物（使用自定义边长立方体）。",
                true,
                technical::isHighlightDroppedItems, technical::setHighlightDroppedItems));

        list.add(ConfigEntry.boolEntry(
                "technical.highlight_boats", ConfigEntry.TabCategory.TECHNICAL,
                "透视显示船 / 竹筏",
                "总开关开启时，是否透视渲染普通船、运输船与竹筏（贴合实时碰撞箱）。",
                true,
                technical::isHighlightBoats, technical::setHighlightBoats));

        list.add(ConfigEntry.boolEntry(
                "technical.highlight_minecarts", ConfigEntry.TabCategory.TECHNICAL,
                "透视显示矿车",
                "总开关开启时，是否透视渲染普通、箱子、漏斗、熔炉、TNT 等全部类型矿车（贴合实时碰撞箱）。",
                true,
                technical::isHighlightMinecarts, technical::setHighlightMinecarts));

        list.add(ConfigEntry.enumCycle(
                "technical.highlight_render_mode", ConfigEntry.TabCategory.TECHNICAL,
                "透视渲染样式",
                "切换掉落物 / 船 / 矿车的渲染外观：「填充+线框」或「仅线框」（只有正方体的框）。",
                TechnicalSettings.HighlightRenderMode.FILLED_AND_OUTLINE,
                technical::getHighlightRenderMode, technical::setHighlightRenderMode,
                TechnicalSettings.HighlightRenderMode::next,
                TechnicalSettings.HighlightRenderMode::displayName));

        list.add(ConfigEntry.stringEntry(
                "technical.dropped_item_color", ConfigEntry.TabCategory.TECHNICAL,
                "掉落物透视方块颜色",
                "十六进制 RGB 颜色（例如 #FFAA00、#55FF55）。",
                TechnicalSettings.DEFAULT_DROPPED_ITEM_COLOR, 7,
                TechnicalSettings::isValidHexColor,
                technical::getDroppedItemColorHex, technical::setDroppedItemColorHex));

        list.add(ConfigEntry.stringEntry(
                "technical.boat_color", ConfigEntry.TabCategory.TECHNICAL,
                "船 / 竹筏透视颜色",
                "十六进制 RGB 颜色（默认天青蓝 #38BDF8）。",
                TechnicalSettings.DEFAULT_BOAT_COLOR, 7,
                TechnicalSettings::isValidHexColor,
                technical::getBoatColorHex, technical::setBoatColorHex));

        list.add(ConfigEntry.stringEntry(
                "technical.minecart_color", ConfigEntry.TabCategory.TECHNICAL,
                "矿车透视颜色",
                "十六进制 RGB 颜色（默认翠绿 #4ADE80）。",
                TechnicalSettings.DEFAULT_MINECART_COLOR, 7,
                TechnicalSettings::isValidHexColor,
                technical::getMinecartColorHex, technical::setMinecartColorHex));

        list.add(ConfigEntry.intSlider(
                "technical.dropped_item_alpha", ConfigEntry.TabCategory.TECHNICAL,
                "掉落物方块填充不透明度",
                "调节掉落物透视方块内部填充的可见透明度（5% ~ 90%）。",
                Math.round(TechnicalSettings.DEFAULT_DROPPED_ITEM_ALPHA * 100f), 5, 90, 5, "%",
                () -> Math.round(technical.getDroppedItemFillAlpha() * 100f),
                v -> technical.setDroppedItemFillAlpha(v / 100f)));

        list.add(ConfigEntry.floatSlider(
                "technical.dropped_item_box_size", ConfigEntry.TabCategory.TECHNICAL,
                "掉落物方块边长",
                "透视渲染方块的边长（原版碰撞箱约 0.25 格；默认 0.38 格远距离更易看清）。",
                TechnicalSettings.DEFAULT_DROPPED_ITEM_BOX_SIZE, 0.20f, 0.80f, 0.02f, 2, " 格",
                technical::getDroppedItemBoxSize, technical::setDroppedItemBoxSize));

        list.add(ConfigEntry.intSlider(
                "technical.dropped_item_max_distance", ConfigEntry.TabCategory.TECHNICAL,
                "掉落物透视距离上限",
                "最大渲染距离（实际同时受游戏视频设置渲染距离限制）。",
                TechnicalSettings.DEFAULT_DROPPED_ITEM_MAX_DISTANCE, 16, 512, 16, " 格",
                technical::getDroppedItemMaxDistance, technical::setDroppedItemMaxDistance));

        list.add(ConfigEntry.intSlider(
                "technical.dropped_item_max_count", ConfigEntry.TabCategory.TECHNICAL,
                "掉落物最大渲染数量",
                "保护刷铁机/猪人塔等高密度场景帧率，超上限时优先渲染离玩家最近的掉落物。",
                TechnicalSettings.DEFAULT_DROPPED_ITEM_MAX_COUNT, 64, 2048, 64, " 个",
                technical::getDroppedItemMaxCount, technical::setDroppedItemMaxCount));

        list.add(ConfigEntry.boolEntry(
                "technical.no_entity_push", ConfigEntry.TabCategory.TECHNICAL,
                "禁止被实体推动",
                "屏蔽动物、僵尸、玩家等实体对你施加的挤压推力（保留你推挤其他实体与正常击退；严格反作弊服可能出现回拉）。",
                false,
                technical::isNoEntityPush, technical::setNoEntityPush));

        list.add(ConfigEntry.boolEntry(
                "technical.no_fluid_push", ConfigEntry.TabCategory.TECHNICAL,
                "禁止被水流/岩浆流推动",
                "禁止本地玩家受水流与岩浆流推动（保留游泳、浮力、氧气、摔落免伤与气泡柱水电梯；严格反作弊服可能出现回拉）。",
                false,
                technical::isNoFluidPush, technical::setNoFluidPush));

        list.add(ConfigEntry.boolEntry(
                "technical.no_soul_sand_slow", ConfigEntry.TabCategory.TECHNICAL,
                "禁用灵魂沙减速",
                "踩在灵魂沙上不受减速影响，同时保留灵魂疾行附魔加速、粒子音效与气泡柱（不改动碰撞箱高度；严格反作弊服可能出现回拉）。",
                false,
                technical::isNoSoulSandSlow, technical::setNoSoulSandSlow));

        list.add(ConfigEntry.boolEntry(
                "technical.air_place_enabled", ConfigEntry.TabCategory.TECHNICAL,
                "启用浮空放置",
                "开启后准星对着空气也会渲染候选框，手持方块右键即可凭空放置（严格反作弊服可能拦截）。",
                false,
                technical::isAirPlaceEnabled, technical::setAirPlaceEnabled));

        list.add(ConfigEntry.floatSlider(
                "technical.air_place_distance", ConfigEntry.TabCategory.TECHNICAL,
                "浮空放置距离",
                "候选框与放置位置距眼点的距离（1.0 ~ 6.0 格，默认 3.0 格）。",
                TechnicalSettings.DEFAULT_AIR_PLACE_DISTANCE,
                TechnicalSettings.MIN_AIR_PLACE_DISTANCE,
                TechnicalSettings.MAX_AIR_PLACE_DISTANCE,
                0.5f, 1, " 格",
                technical::getAirPlaceDistance, technical::setAirPlaceDistance));

        list.add(ConfigEntry.stringEntry(
                "technical.air_place_color", ConfigEntry.TabCategory.TECHNICAL,
                "浮空候选框颜色",
                "十六进制 RGB 颜色（默认天青蓝 #38BDF8；目标格被占用时自动显示红色）。",
                TechnicalSettings.DEFAULT_AIR_PLACE_COLOR, 7,
                TechnicalSettings::isValidHexColor,
                technical::getAirPlaceColorHex, technical::setAirPlaceColorHex));

        list.add(ConfigEntry.actionLink(
                "technical.open_panel", ConfigEntry.TabCategory.TECHNICAL,
                "生电辅助快捷面板",
                "打开独立快捷开关面板，方便挂机调试机器时一键切换三项生电功能。",
                "打开生电辅助…",
                nav::openTechnical));

        list.add(ConfigEntry.actionLink(
                "markzone.open_panel", ConfigEntry.TabCategory.TECHNICAL,
                "标记区（单机 / 合作）",
                "打开标记区：单机标记区无上限；合作房间按 /api/coop-rooms 契约共享进度。",
                "打开标记区…",
                nav::openMarkZone));

        list.add(ConfigEntry.actionLink(
                "colors.open_panel", ConfigEntry.TabCategory.GENERAL,
                "颜色设置（R11）",
                "自定义标点、边缘箭头、状态角标、方块/实体透视及路径点颜色。",
                "颜色设置…",
                nav::openColorSettings));

        list.add(ConfigEntry.actionLink(
                "sync.open_panel", ConfigEntry.TabCategory.GENERAL,
                "设置多设备同步（R10）",
                "将白名单内的显示与偏好设置同步到账号云端，跨设备漫游。",
                "设置同步…",
                nav::openSettingsSync));

        list.add(ConfigEntry.actionLink(
                "technical.custom_commands", ConfigEntry.TabCategory.TECHNICAL,
                "自定义快捷命令",
                "管理自定义发送到服务器聊天框或斜杠指令的快捷命令及对应键盘快捷键。",
                "管理自定义命令…",
                nav::openCustomCommands));

        list.add(ConfigEntry.intSlider(
                "technical.block_search_radius", ConfigEntry.TabCategory.TECHNICAL,
                "方块透视扫描半径",
                "方块搜索透视扫描已加载区块的球形半径（16 ~ 160 格，默认 64 格）。",
                TechnicalSettings.DEFAULT_BLOCK_SEARCH_RADIUS,
                TechnicalSettings.MIN_BLOCK_SEARCH_RADIUS,
                TechnicalSettings.MAX_BLOCK_SEARCH_RADIUS,
                8, " 格",
                technical::getBlockSearchRadius, technical::setBlockSearchRadius));

        list.add(ConfigEntry.intSlider(
                "technical.block_search_max_results", ConfigEntry.TabCategory.TECHNICAL,
                "方块透视最大数量",
                "同时透视高亮渲染的最大方块数（32 ~ 1024，超上限时优先保留距玩家最近的方块）。",
                TechnicalSettings.DEFAULT_BLOCK_SEARCH_MAX_RESULTS,
                TechnicalSettings.MIN_BLOCK_SEARCH_MAX_RESULTS,
                TechnicalSettings.MAX_BLOCK_SEARCH_MAX_RESULTS,
                32, " 个",
                technical::getBlockSearchMaxResults, technical::setBlockSearchMaxResults));

        list.add(ConfigEntry.intSlider(
                "technical.block_search_alpha", ConfigEntry.TabCategory.TECHNICAL,
                "方块透视填充不透明度",
                "调节方块搜索透视内部填充颜色的透明度（5% ~ 90%）。",
                Math.round(TechnicalSettings.DEFAULT_BLOCK_SEARCH_ALPHA * 100f), 5, 90, 5, "%",
                () -> Math.round(technical.getBlockSearchFillAlpha() * 100f),
                v -> technical.setBlockSearchFillAlpha(v / 100f)));

        list.add(ConfigEntry.enumCycle(
                "technical.block_search_render_mode", ConfigEntry.TabCategory.TECHNICAL,
                "方块透视渲染样式",
                "切换方块搜索透视的外观：「填充+线框」或「仅线框」。",
                TechnicalSettings.HighlightRenderMode.FILLED_AND_OUTLINE,
                technical::getBlockSearchRenderMode, technical::setBlockSearchRenderMode,
                TechnicalSettings.HighlightRenderMode::next,
                TechnicalSettings.HighlightRenderMode::displayName));

        list.add(ConfigEntry.boolEntry(
                "technical.warehouse_auto_report", ConfigEntry.TabCategory.TECHNICAL,
                "开箱自动同步仓库库存",
                "在主世界打开并关闭已登记仓库内的容器时，自动将最新快照增量上报至 VMTools 网站（不影响野外箱子）。",
                true,
                technical::isWarehouseAutoReportEnabled, technical::setWarehouseAutoReportEnabled));

        list.add(ConfigEntry.stringEntry(
                "technical.warehouse_api_base_url", ConfigEntry.TabCategory.TECHNICAL,
                "仓库搜索 API 地址覆盖",
                "留空时自动跟随时装后端地址推导 /api/warehouses；仅自建独立仓库服务时填写。",
                "", 128,
                s -> s == null || s.isBlank() || s.startsWith("http://") || s.startsWith("https://"),
                technical::getWarehouseApiBaseUrl, technical::setWarehouseApiBaseUrl));

        list.add(ConfigEntry.actionLink(
                "technical.open_block_search", ConfigEntry.TabCategory.TECHNICAL,
                "方块透视搜索",
                "模糊搜索方块名称或 ID，多选勾选并在世界中穿墙透视高亮。",
                "打开方块搜索…",
                nav::openBlockSearch));

        list.add(ConfigEntry.boolEntry(
                "technical.container_debug_enabled", ConfigEntry.TabCategory.TECHNICAL,
                "启用容器调试标记",
                "在设定范围（半径或 Pos1/Pos2 选区）内穿墙标记待调试容器（未完成红框 / 已完成绿框）。",
                false,
                technical::isContainerDebugEnabled, technical::setContainerDebugEnabled));

        list.add(ConfigEntry.boolEntry(
                "technical.container_debug_auto_complete", ConfigEntry.TabCategory.TECHNICAL,
                "关箱自动标为完成",
                "打开并关闭目标容器界面后自动将其标记为已完成；也可使用准星快捷键手动切换。",
                true,
                technical::isContainerDebugAutoCompleteOnClose, technical::setContainerDebugAutoCompleteOnClose));

        list.add(ConfigEntry.boolEntry(
                "technical.container_debug_sync_enabled", ConfigEntry.TabCategory.TECHNICAL,
                "容器调试多端云同步",
                "将选区范围（Pos1/Pos2/模式）与已完成进度实时同步到 VMTools 后端（同服房间共享，单机自动回退本地）。",
                true,
                technical::isContainerDebugSyncEnabled, technical::setContainerDebugSyncEnabled));

        list.add(ConfigEntry.intSlider(
                "technical.container_debug_radius", ConfigEntry.TabCategory.TECHNICAL,
                "容器调试扫描半径",
                "半径模式下扫描已加载区块的球形半径（8 ~ 128 格，默认 32 格）。",
                TechnicalSettings.DEFAULT_CONTAINER_DEBUG_RADIUS,
                TechnicalSettings.MIN_CONTAINER_DEBUG_RADIUS,
                TechnicalSettings.MAX_CONTAINER_DEBUG_RADIUS,
                8, " 格",
                technical::getContainerDebugRadius, technical::setContainerDebugRadius));

        list.add(ConfigEntry.enumCycle(
                "technical.container_debug_filter", ConfigEntry.TabCategory.TECHNICAL,
                "容器调试显示过滤",
                "控制世界中渲染哪些状态的容器：「全部」「仅未完成」「仅已完成」。",
                com.venus.tools.containerdebug.ContainerDebugState.DisplayFilter.ALL,
                technical::getContainerDebugFilter, technical::setContainerDebugFilter,
                com.venus.tools.containerdebug.ContainerDebugState.DisplayFilter::next,
                com.venus.tools.containerdebug.ContainerDebugState.DisplayFilter::displayName));

        list.add(ConfigEntry.enumCycle(
                "technical.container_debug_render_mode", ConfigEntry.TabCategory.TECHNICAL,
                "容器调试渲染样式",
                "切换容器调试透视高亮外观：「填充+线框」或「仅线框」。",
                TechnicalSettings.HighlightRenderMode.FILLED_AND_OUTLINE,
                technical::getContainerDebugRenderMode, technical::setContainerDebugRenderMode,
                TechnicalSettings.HighlightRenderMode::next,
                TechnicalSettings.HighlightRenderMode::displayName));

        list.add(ConfigEntry.stringEntry(
                "technical.container_debug_incomplete_color", ConfigEntry.TabCategory.TECHNICAL,
                "未完成容器颜色",
                "未完成调试容器的高亮颜色（6 位十六进制，如 #F43F5E）。",
                TechnicalSettings.DEFAULT_CONTAINER_DEBUG_INCOMPLETE_COLOR, 7,
                TechnicalSettings::isValidHexColor,
                technical::getContainerDebugIncompleteColorHex, technical::setContainerDebugIncompleteColorHex));

        list.add(ConfigEntry.stringEntry(
                "technical.container_debug_completed_color", ConfigEntry.TabCategory.TECHNICAL,
                "已完成容器颜色",
                "已完成调试容器的高亮颜色（6 位十六进制，如 #4ADE80）。",
                TechnicalSettings.DEFAULT_CONTAINER_DEBUG_COMPLETED_COLOR, 7,
                TechnicalSettings::isValidHexColor,
                technical::getContainerDebugCompletedColorHex, technical::setContainerDebugCompletedColorHex));

        list.add(ConfigEntry.actionLink(
                "technical.open_container_debug", ConfigEntry.TabCategory.TECHNICAL,
                "容器调试标记",
                "设定扫描范围（半径/选区），勾选合成器等容器并追踪调试完成进度。",
                "打开容器调试…",
                nav::openContainerDebug));

        list.add(ConfigEntry.actionLink(
                "technical.open_warehouse_search", ConfigEntry.TabCategory.TECHNICAL,
                "仓库物品搜索",
                "从 VMTools 网站模糊查询物品所在仓库与箱子坐标，点击即可透视箱子。",
                "打开仓库搜索…",
                nav::openWarehouseSearch));

        return list;
    }

    private static String themeDisplayName(UiTheme theme) {
        if (theme == null) {
            return "橡木风格";
        }
        return switch (theme) {
            case OAK_WOOD -> "橡木风格";
            case DEEPSLATE -> "深板岩风格";
        };
    }

    private static boolean hasControlChars(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < 0x20 || c == 0x7F) {
                return true;
            }
        }
        return false;
    }

    private static boolean isFiniteDoubleText(String raw) {
        if (raw == null || raw.isBlank()) {
            return false;
        }
        try {
            return Double.isFinite(Double.parseDouble(raw.trim()));
        } catch (NumberFormatException ignored) {
            return false;
        }
    }

    public static List<String> encodeMutedMap(Map<String, String> muted) {
        if (muted == null || muted.isEmpty()) {
            return List.of();
        }
        List<String> out = new ArrayList<>(muted.size());
        for (Map.Entry<String, String> e : muted.entrySet()) {
            String key = PingSettings.normalizeMuteKey(e.getKey());
            String val = e.getValue() == null ? "" : e.getValue().trim();
            if (key.isEmpty()) {
                continue;
            }
            if (val.isEmpty() || val.equalsIgnoreCase(key)) {
                out.add(key);
            } else {
                out.add(key + "=" + val);
            }
        }
        return out;
    }

    public static Map<String, String> decodeMutedMap(List<String> lines) {
        Map<String, String> map = new LinkedHashMap<>();
        if (lines == null) {
            return map;
        }
        for (String line : lines) {
            if (line == null || line.isBlank()) {
                continue;
            }
            String trimmed = line.trim();
            int eq = trimmed.indexOf('=');
            if (eq > 0) {
                String k = PingSettings.normalizeMuteKey(trimmed.substring(0, eq));
                String v = trimmed.substring(eq + 1).trim();
                if (!k.isEmpty()) {
                    map.put(k, v.isEmpty() ? k : v);
                }
            } else {
                String k = PingSettings.normalizeMuteKey(trimmed);
                if (!k.isEmpty()) {
                    map.put(k, trimmed);
                }
            }
        }
        return map;
    }
}
