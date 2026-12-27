package com.venus.tools.common.gui;

import com.venus.tools.common.config.KeybindSettings;
import com.venus.tools.common.keybind.ModKeybind;

import java.util.List;

/**
 * 首次进入世界时的 Spotlight 分步新手教程数据模型（纯 Java，便于单元测试）。
 *
 * <p>每一步会动态读取玩家当前的 {@link KeybindSettings} 快捷键绑定，
 * 即使玩家自定义或解绑了某个按键，引导文案也会实时反映真实键位。
 */
public final class TutorialSteps {

    private TutorialSteps() {
    }

    /** 高亮聚光灯（Spotlight）聚焦区域类型。 */
    public enum FocusRegion {
        /** 居中欢迎卡片（带双主题快捷切换按钮） */
        CENTER_WELCOME,
        /** 左上角/全局设置入口示意区 */
        SETTINGS_PANEL,
        /** 屏幕上方路径点浮窗示意区 */
        WAYPOINT_FLOATS,
        /** 屏幕右侧 3D 时装衣柜示意区 */
        WARDROBE_PREVIEW,
        /** 屏幕准星标点示意区 */
        CROSSHAIR_PING,
        /** 生电辅助（透视渲染 / 浮空放置 / 快捷命令）示意区 */
        TECHNICAL_ASSIST,
        /** 自动逃逸与血量监控示意区 */
        AUTO_ESCAPE,
        /** 屏幕中央径向表情轮盘示意区 */
        EMOTE_WHEEL,
        /** 屏幕顶部增强 Tab 与键位本示意区 */
        TAB_AND_KEYMAP,
        /** 完成页（引导用户随时在设置中重播） */
        FINISH_CARD
    }

    /** 引导卡片内附带的「立即体验」快捷跳转动作。 */
    public enum QuickAction {
        NONE,
        OPEN_SETTINGS,
        OPEN_WAYPOINTS,
        OPEN_WARDROBE,
        OPEN_TECHNICAL,
        OPEN_AUTO_ESCAPE,
        OPEN_KEYMAP_MEMORY
    }

    /** 单个教学步骤定义。 */
    public record TutorialStep(
            String id,
            String badge,
            String title,
            String keybindLabel,
            List<String> lines,
            String tip,
            FocusRegion focusRegion,
            QuickAction quickAction,
            String actionLabel
    ) {
        public boolean isWelcome() {
            return focusRegion == FocusRegion.CENTER_WELCOME;
        }

        public boolean hasQuickAction() {
            return quickAction != null && quickAction != QuickAction.NONE
                    && actionLabel != null && !actionLabel.isBlank();
        }
    }

    /**
     * 按当前键位配置构建完整 10 步新手引导，覆盖当前全部核心模块。
     */
    public static List<TutorialStep> buildSteps(KeybindSettings rawKeybinds) {
        KeybindSettings kb = rawKeybinds == null ? new KeybindSettings() : rawKeybinds;
        String settingsKey = formatKey(kb.getOpenSettings());
        String waypointKey = formatKey(kb.getOpenWaypoints());
        String enderchestKey = kb.getEnderchest().isBlank() ? "" : formatKey(kb.getEnderchest());
        String waypointBadge = enderchestKey.isEmpty()
                ? waypointKey
                : waypointKey + " · 末影箱 " + enderchestKey;
        String wardrobeKey = formatKey(kb.getOpenWardrobe());
        String pingKey = formatKey(kb.getPing());
        String technicalKey = kb.getOpenTechnical().isBlank() ? "设置内打开" : formatKey(kb.getOpenTechnical());
        String airPlaceKey = kb.getToggleAirPlace().isBlank() ? "未绑定" : formatKey(kb.getToggleAirPlace());
        String technicalBadge = kb.getToggleAirPlace().isBlank()
                ? technicalKey
                : technicalKey + " · 浮空 " + airPlaceKey;
        String emoteKey = formatKey(kb.getEmoteWheel());
        String keymapBadge = kb.getOpenKeymapMemory().isBlank()
                ? "设置内打开"
                : formatKey(kb.getOpenKeymapMemory());

        return List.of(
                new TutorialStep(
                        "welcome",
                        "欢迎",
                        "欢迎使用 VMTools！",
                        "共 10 步 · 可点底部圆点跳转",
                        List.of(
                                "VMTools 集成了路径点、3D 时装衣柜、标点高亮、",
                                "生电辅助、自动逃逸、表情轮盘与增强 Tab 列表。",
                                "两分钟带你了解全部功能，也可随时跳过。"
                        ),
                        "下方可一键切换「橡木 / 深板岩」双满配方块材质主题！",
                        FocusRegion.CENTER_WELCOME,
                        QuickAction.NONE,
                        ""
                ),
                new TutorialStep(
                        "settings",
                        "核心入口",
                        "统一设置中心",
                        settingsKey,
                        List.of(
                                "集中管理橡木/深板岩双主题、缩放、动画与全部开关。",
                                "支持单键或组合键录制，按 Esc 或右键即可解绑。",
                                "修改设置或键位后，别忘了点击「保存并生效」。"
                        ),
                        "无需再去 Minecraft 原版控制界面里翻找模组按键。",
                        FocusRegion.SETTINGS_PANEL,
                        QuickAction.OPEN_SETTINGS,
                        "打开统一设置 →"
                ),
                new TutorialStep(
                        "waypoints",
                        "探索传送",
                        "路径点管理工作台",
                        waypointBadge,
                        List.of(
                                "可自由拖拽的分组浮窗，支持搜索、折叠与一键传送。",
                                "顶栏自带「末影箱」「Back」按钮与多级布局撤回。",
                                "末影箱支持在设置中绑定独立快捷键，一键秒开。"
                        ),
                        "左键标题栏拖动分组，右键路径点可编辑或删除。",
                        FocusRegion.WAYPOINT_FLOATS,
                        QuickAction.OPEN_WAYPOINTS,
                        "打开路径点 →"
                ),
                new TutorialStep(
                        "wardrobe",
                        "个性装扮",
                        "3D 时装衣柜",
                        wardrobeKey,
                        List.of(
                                "按披风、翅膀、帽子、背包、宠物、光环分类浏览，",
                                "右侧提供实时 3D 展示台，支持鼠标拖动旋转预览。",
                                "内置精选官方时装包，首次进入即可免费试穿。"
                        ),
                        "连接后端登录后，换装与自定义时装包会在多人间同步。",
                        FocusRegion.WARDROBE_PREVIEW,
                        QuickAction.OPEN_WARDROBE,
                        "打开时装衣柜 →"
                ),
                new TutorialStep(
                        "ping",
                        "团队协作",
                        "准星快捷标点 & 3D 高亮",
                        pingKey,
                        List.of(
                                "对准方块或实体短按即可发送带距离与方向的标点，",
                                "支持实体小图标、实时追踪与多方块/红石 3D 高亮。",
                                "长按按键可进入预览状态，松手即可精准落点。"
                        ),
                        "可在「标点与高亮」分类中调整透明度或屏蔽指定玩家。",
                        FocusRegion.CROSSHAIR_PING,
                        QuickAction.NONE,
                        ""
                ),
                new TutorialStep(
                        "technical",
                        "生电效率",
                        "生电辅助 & 浮空放置",
                        technicalBadge,
                        List.of(
                                "掉落物/船/矿车透视渲染（支持填充+线框 / 仅线框）。",
                                "支持防实体/流体推动、自定义快捷命令（聊天或 / 指令）。",
                                "浮空放置：准星对空显示候选框（默认 3 格），右键凭空放方块。"
                        ),
                        "可为「浮空放置」和每条快捷命令分别绑定独立快捷键。",
                        FocusRegion.TECHNICAL_ASSIST,
                        QuickAction.OPEN_TECHNICAL,
                        "打开生电辅助 →"
                ),
                new TutorialStep(
                        "escape",
                        "生存保命",
                        "自动逃逸与血量监控",
                        "默认已开启 · 可随时关闭",
                        List.of(
                                "虚空自动逃逸与低血量自动逃逸现已默认开启，",
                                "跌入虚空或血量低于阈值时会自动执行逃逸命令。",
                                "进入监控面板可自定义命令、延迟、阈值与查看日志。"
                        ),
                        "若无需自动触发，前往「全部设置 → 自动逃逸」关闭即可。",
                        FocusRegion.AUTO_ESCAPE,
                        QuickAction.OPEN_AUTO_ESCAPE,
                        "查看逃逸监控 →"
                ),
                new TutorialStep(
                        "emote",
                        "社交表达",
                        "径向表情轮盘",
                        emoteKey,
                        List.of(
                                "按住快捷键呼出圆形表情轮盘，滑选目标表情后松手，",
                                "头顶就会展示生动气泡表情，让团队沟通更有趣。",
                                "轮盘半径、显示时长与最远可见距离均可自定义。"
                        ),
                        "若与其他模组冲突，可在统一设置里随时改键或解绑。",
                        FocusRegion.EMOTE_WHEEL,
                        QuickAction.NONE,
                        ""
                ),
                new TutorialStep(
                        "tab_keymap",
                        "效率工具",
                        "增强 Tab 与键位记忆本",
                        "Tab / " + keymapBadge,
                        List.of(
                                "按住 Tab 查看自动分组的玩家与假人列表，右键卡片可",
                                "展开并固定详情（再次右键收起），还支持快捷传送。",
                                "键位记忆本可识别 MaLiLib 系热键并支持页内直接解绑。"
                        ),
                        "还能给冷门组合键写中文备忘录，再也不用死记硬背！",
                        FocusRegion.TAB_AND_KEYMAP,
                        QuickAction.OPEN_KEYMAP_MEMORY,
                        "打开键位记忆本 →"
                ),
                new TutorialStep(
                        "finish",
                        "完成",
                        "一切就绪，开始冒险！",
                        "随时可重播教程",
                        List.of(
                                "点击底部进度圆点可随时回看任意一步的介绍。",
                                "之后如果忘记了快捷键或入口，只需打开统一设置，",
                                "在「通用与外观」里点击「重播新手教程…」即可。"
                        ),
                        "祝你游戏愉快！点击下方「开始使用」关闭引导。",
                        FocusRegion.FINISH_CARD,
                        QuickAction.OPEN_SETTINGS,
                        "去配置偏好 →"
                )
        );
    }

    /** 生成用于 Tab 与键位记忆本示意区的真实键帽文案。 */
    public static List<String> keyCapLabels(KeybindSettings rawKeybinds) {
        KeybindSettings kb = rawKeybinds == null ? new KeybindSettings() : rawKeybinds;
        return List.of(
                shortCap(kb.getOpenSettings(), "V+M"),
                shortCap(kb.getOpenWaypoints(), "M"),
                shortCap(kb.getOpenWardrobe(), "K"),
                shortCap(kb.getEmoteWheel(), "G"),
                "Tab"
        );
    }

    private static String shortCap(String raw, String fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        String formatted = ModKeybind.formatDisplay(raw);
        if (formatted == null || formatted.isBlank()) {
            return fallback;
        }
        String compact = formatted.replace(" + ", "+").trim();
        return compact.length() > 7 ? compact.substring(0, 6) + "…" : compact;
    }

    private static String formatKey(String raw) {
        if (raw == null || raw.isBlank()) {
            return "未绑定";
        }
        String formatted = ModKeybind.formatDisplay(raw);
        return (formatted == null || formatted.isBlank()) ? "未绑定" : formatted;
    }
}
