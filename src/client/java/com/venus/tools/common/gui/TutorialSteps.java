package com.venus.tools.common.gui;

import com.venus.tools.common.config.KeybindSettings;
import com.venus.tools.common.keybind.ModKeybind;

import java.util.List;

/**
 * 首次进入世界时的 Spotlight 分步新手教程数据模型（纯 Java，便于单元测试）。
 *
 * <p>每一步会动态读取玩家当前的 {@link KeybindSettings} 快捷键绑定，
 * 即使玩家自定义或解绑了某个按键，引导文案也会实时反映真实键位。
 *
 * <p>v5.13.1：在原有 8 步（欢迎 / 统一设置 / 路径点 / 衣柜 / 标点 / 表情 / Tab 键位本 / 完成）
 * 基础上补齐 7 个新功能主题：账号绑定与网站衣柜、标记区（单机无限 / 合作房间密码）、
 * 路径点单分组导出、透视 / 框体颜色自定义、生电辅助、多设备设置同步、常见问题排查。
 * 仍沿用既有 Spotlight 界面：橡木主题无阴影字、可跳过、可重播、不再提示、进度本地持久化。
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
        /** 账号绑定与网站衣柜示意区（v5.13.1 补） */
        ACCOUNT_BINDING,
        /** 屏幕上方路径点浮窗示意区 */
        WAYPOINT_FLOATS,
        /** 路径点单分组导出示意区（v5.13.1 补） */
        WAYPOINT_EXPORT,
        /** 屏幕右侧 3D 时装衣柜示意区 */
        WARDROBE_PREVIEW,
        /** 屏幕准星标点示意区 */
        CROSSHAIR_PING,
        /** 生电辅助（透视渲染 / 浮空放置 / 快捷命令）示意区 */
        TECHNICAL_ASSIST,
        /** 自动逃逸与血量监控示意区 */
        AUTO_ESCAPE,
        /** 透视 / 框体颜色自定义示意区（v5.13.1 补） */
        COLOR_SETTINGS,
        /** 屏幕中央径向表情轮盘示意区 */
        EMOTE_WHEEL,
        /** 屏幕顶部增强 Tab 与键位本示意区 */
        TAB_AND_KEYMAP,
        /** 标记区（单机无限 / 合作房间密码）示意区（v5.13.1 补） */
        MARK_ZONE,
        /** 多设备设置同步示意区（v5.13.1 补） */
        SETTINGS_SYNC,
        /** 常见问题排查示意区（v5.13.1 补） */
        FAQ,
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
     * 按当前键位配置构建完整 16 步新手引导，覆盖当前全部核心模块。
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
                        "共 16 步 · 可点底部圆点跳转",
                        List.of(
                                "VMTools 集成了路径点、3D 时装衣柜、标点高亮、",
                                "标记区、生电辅助、自动逃逸、表情轮盘与设置同步。",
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
                        "account_bind",
                        "账号绑定",
                        "账号绑定与网站衣柜",
                        "统一设置 → 时装与同步",
                        List.of(
                                "在「统一设置 → 时装与同步」或衣柜底部点「绑定网站账号」，",
                                "按提示在浏览器打开网站「时装绑定」页输入 6 位用户码即可完成。",
                                "绑定后衣柜只显示网站「我的衣柜」收藏，点「时装中心」可跳转网站。"
                        ),
                        "未绑定时衣柜只显示内置官方试穿包，绝不会串用别人的时装。",
                        FocusRegion.ACCOUNT_BINDING,
                        QuickAction.NONE,
                        ""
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
                        "mark_zone",
                        "标记区",
                        "标记区：单机无限 / 合作房间",
                        "统一设置 → 标记区",
                        List.of(
                                "标记区用来共享哪些地方已经探索 / 完成：单机模式不限数量，",
                                "也可以创建或加入合作房间（输入房间密码）和队友一起标记。",
                                "每人每房可设一个范围，勾选结果会实时同步给所有房间成员。"
                        ),
                        "合作房间密码只用于加入房间；房间与进度都在云端按账号保存。",
                        FocusRegion.MARK_ZONE,
                        QuickAction.NONE,
                        ""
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
                        "waypoint_export",
                        "分享路径点",
                        "路径点·单分组导出",
                        "路径点分组右键",
                        List.of(
                                "在路径点工作台任意分组上点右键，选择「导出此组」，",
                                "即可把该分组单独导出为一个 json 文件，方便发给朋友导入。",
                                "导入时还能选择「跳过 / 覆盖 / 新建副本」三种重名策略。"
                        ),
                        "新格式带 formatVersion=2 与 sortOrder，旧版全量导出也仍可导入。",
                        FocusRegion.WAYPOINT_EXPORT,
                        QuickAction.NONE,
                        ""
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
                        "color_settings",
                        "颜色自定义",
                        "透视 / 框体颜色自定义",
                        "统一设置 → 颜色设置",
                        List.of(
                                "在「统一设置 → 颜色设置」可自定义全部透视和框体颜色：",
                                "标点类型色、文字底衬、边缘箭头、状态角标、路径点颜色，",
                                "还有方块标点透视色和掉落物 / 船 / 矿车透视色。"
                        ),
                        "输入 #RRGGBB 或 #AARRGGBB，留空=默认色；改完点「保存并生效」。",
                        FocusRegion.COLOR_SETTINGS,
                        QuickAction.NONE,
                        ""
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
                        "settings_sync",
                        "多设备同步",
                        "多设备设置同步",
                        "统一设置 → 设置同步",
                        List.of(
                                "在「统一设置 → 设置同步」可把常用设置同步到其他设备：",
                                "点「立即上传 / 立即拉取」，支持 3 秒防抖自动上传与恢复上次备份。",
                                "首次绑定会先判定：云端有设置且本地默认时只拉取，绝不覆盖云端。"
                        ),
                        "只同步白名单里的显示与开关；token、密码和本机路径不会上传。",
                        FocusRegion.SETTINGS_SYNC,
                        QuickAction.NONE,
                        ""
                ),
                new TutorialStep(
                        "faq",
                        "常见问题",
                        "常见问题：遇到问题怎么排查",
                        "/vmfashion status · diag",
                        List.of(
                                "先看「统一设置」搜索框：输入症状关键词可以直接定位到对应选项。",
                                "状态排查可执行 /vmfashion status，导出诊断用 /vmfashion diag；",
                                "改坏配置用 /vmfashion reload 热重载，键位冲突可看「键位记忆本」。"
                        ),
                        "诊断文件在 config/toolsmod/diag/，仍解决不了再附上 logs/latest.log。",
                        FocusRegion.FAQ,
                        QuickAction.NONE,
                        ""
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
