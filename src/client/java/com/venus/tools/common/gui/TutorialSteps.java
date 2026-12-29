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
        /** 居中欢迎卡片（带主题快捷切换按钮） */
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
        /** 透视 / 框体颜色自定义示意区（v5.13.1 补） */
        COLOR_SETTINGS,
        /** 屏幕中央径向表情轮盘示意区 */
        EMOTE_WHEEL,
        /** 屏幕顶部增强 Tab 与键位本示意区 */
        TAB_AND_KEYMAP,
        /** 生电辅助工作台示意区（v5.13.1 补） */
        TECHNICAL,
        /** 标记区（单机无限 / 合作房间密码）示意区（v5.13.1 补） */
        MARK_ZONE,
        /** 多设备设置同步示意区（v5.13.1 补） */
        SETTINGS_SYNC,
        /** 常见问题排查示意区（v5.13.1 补） */
        FAQ,
        /** 完成页（引导用户随时在设置中重播） */
        FINISH_CARD
    }

    /** 单个教学步骤定义。 */
    public record TutorialStep(
            String id,
            String badge,
            String title,
            String keybindLabel,
            List<String> lines,
            String tip,
            FocusRegion focusRegion
    ) {
        public boolean isWelcome() {
            return focusRegion == FocusRegion.CENTER_WELCOME;
        }
    }

    /**
     * 按当前键位配置构建完整 15 步新手引导（v5.13.1 补全版）。
     */
    public static List<TutorialStep> buildSteps(KeybindSettings rawKeybinds) {
        KeybindSettings kb = rawKeybinds == null ? new KeybindSettings() : rawKeybinds;
        String settingsKey = formatKey(kb.getOpenSettings());
        String waypointKey = formatKey(kb.getOpenWaypoints());
        String wardrobeKey = formatKey(kb.getOpenWardrobe());
        String pingKey = formatKey(kb.getPing());
        String emoteKey = formatKey(kb.getEmoteWheel());
        String keymapKey = formatKey(kb.getOpenKeymapMemory());
        String keymapBadge = kb.getOpenKeymapMemory().isBlank() ? "设置内打开" : keymapKey;
        String technicalKey = kb.getOpenTechnical().isBlank() ? "设置内打开" : formatKey(kb.getOpenTechnical());

        return List.of(
                new TutorialStep(
                        "welcome",
                        "欢迎",
                        "欢迎使用 VMTools！",
                        "共 15 步 · 可随时跳过",
                        List.of(
                                "VMTools 把路径点、3D 时装衣柜、标点高亮、",
                                "表情轮盘、增强 Tab、生电辅助与设置同步合为一体。",
                                "接下来用不到两分钟，带你快速上手全部功能。"
                        ),
                        "下方可一键切换「橡木主题」体验插图与羊皮纸界面！",
                        FocusRegion.CENTER_WELCOME
                ),
                new TutorialStep(
                        "settings",
                        "核心入口",
                        "统一设置中心",
                        settingsKey,
                        List.of(
                                "按下快捷键即可打开统一设置，集中调整 7 套",
                                "外观主题、界面缩放、动画时长与各子系统开关。",
                                "模组快捷键都在这里统一录制，按 Esc 即可解绑。"
                        ),
                        "无需再进 Minecraft 原版控制设置里翻找模组按键。",
                        FocusRegion.SETTINGS_PANEL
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
                        FocusRegion.ACCOUNT_BINDING
                ),
                new TutorialStep(
                        "wardrobe",
                        "个性装扮",
                        "3D 时装衣柜",
                        wardrobeKey,
                        List.of(
                                "按披风、翅膀、帽子、背包、宠物、光环分类浏览，",
                                "右侧提供实时 3D 展示台，支持鼠标拖动旋转预览。",
                                "登录同步后，装备与自定义时装包会在多人间实时显示。"
                        ),
                        "内置精选官方时装包，首次进入即可免费试穿。",
                        FocusRegion.WARDROBE_PREVIEW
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
                        FocusRegion.MARK_ZONE
                ),
                new TutorialStep(
                        "waypoints",
                        "探索传送",
                        "路径点管理工作台",
                        waypointKey,
                        List.of(
                                "打开后会出现可自由拖拽的分组浮窗，支持",
                                "搜索筛选、折叠收起、一键传送与自动二次确认。",
                                "顶栏还自带「末影箱」「Back」快捷按钮与布局撤回。"
                        ),
                        "提示：左键标题栏拖动分组，右键路径点可编辑或删除。",
                        FocusRegion.WAYPOINT_FLOATS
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
                        FocusRegion.WAYPOINT_EXPORT
                ),
                new TutorialStep(
                        "ping",
                        "团队协作",
                        "准星快捷标点 & 3D 高亮",
                        pingKey,
                        List.of(
                                "对准方块或实体短按即可发送带距离与方向的",
                                "屏幕/世界标点，队友无需装服务端插件也能共享。",
                                "长按按键可进入预览状态，松手即可精准落点。"
                        ),
                        "想关闭或调整标点透明度？前往「统一设置 → 标点与高亮」。",
                        FocusRegion.CROSSHAIR_PING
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
                        FocusRegion.COLOR_SETTINGS
                ),
                new TutorialStep(
                        "emote",
                        "社交表达",
                        "径向表情轮盘",
                        emoteKey,
                        List.of(
                                "按住快捷键呼出圆形表情轮盘，移动鼠标滑选",
                                "目标表情后松手，头顶就会展示生动气泡表情。",
                                "轮盘半径、显示时长与最远可见距离都可自定义。"
                        ),
                        "如果和其他模组键位冲突，可在统一设置里随时改键。",
                        FocusRegion.EMOTE_WHEEL
                ),
                new TutorialStep(
                        "tab_keymap",
                        "效率工具",
                        "增强 Tab 与键位记忆本",
                        "Tab / " + keymapBadge,
                        List.of(
                                "按住 Tab 查看自动分组的真实玩家与 Bot 列表，",
                                "右键点击玩家卡片可固定并查看详细服务器/状态。",
                                "键位记忆本用可视化全键盘展示所有模组冲突键位。"
                        ),
                        "还能给冷门组合键写中文备忘录，再也不用死记硬背！",
                        FocusRegion.TAB_AND_KEYMAP
                ),
                new TutorialStep(
                        "technical",
                        "生电辅助",
                        "生电辅助工作台",
                        technicalKey,
                        List.of(
                                "按快捷键或「统一设置 → 生电」打开生电辅助：",
                                "掉落物 / 船 / 矿车可透视方块、禁止实体与流体推动、",
                                "自定义快捷命令（支持聊天内容与 / 指令）都在这里。"
                        ),
                        "透视颜色、透明度、边长与「仅线框」渲染模式都可在颜色设置里调。",
                        FocusRegion.TECHNICAL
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
                        FocusRegion.SETTINGS_SYNC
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
                        FocusRegion.FAQ
                ),
                new TutorialStep(
                        "finish",
                        "完成",
                        "一切就绪，开始冒险！",
                        "随时可重播教程",
                        List.of(
                                "现在你可以自由探索世界了。如果之后忘记了",
                                "某个快捷键或功能入口，只需打开「统一设置」，",
                                "在「通用与外观」里点击「重播新手教程…」即可。"
                        ),
                        "祝你游戏愉快！点击下方「开始使用」关闭引导。",
                        FocusRegion.FINISH_CARD
                )
        );
    }

    private static String formatKey(String raw) {
        if (raw == null || raw.isBlank()) {
            return "未绑定";
        }
        String formatted = ModKeybind.formatDisplay(raw);
        return (formatted == null || formatted.isBlank()) ? "未绑定" : formatted;
    }
}
