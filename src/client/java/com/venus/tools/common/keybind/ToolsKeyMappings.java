package com.venus.tools.common.keybind;

import com.mojang.blaze3d.platform.InputConstants;
import com.venus.tools.ToolsClient;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.function.Consumer;

/**
 * 全模组快捷键注册与消费。
 *
 * <p>合并后<b>只有一个按键分类</b>（{@code vmtools:main}），下挂三个键：
 * <table border="1">
 *   <caption>三个快捷键</caption>
 *   <tr><th>功能</th><th>翻译键</th><th>默认键位</th></tr>
 *   <tr><td>路径点管理</td><td>{@code key.vmtools.waypoints}</td><td>{@code M}</td></tr>
 *   <tr><td>时装衣柜</td><td>{@code key.vmfashion.open_wardrobe}</td><td>{@code K}</td></tr>
 *   <tr><td>标点轮盘</td><td>{@code key.vmfashion.ping}</td><td>鼠标中键</td></tr>
 * </table>
 *
 * <p><b>🔴 翻译键一个都不能改（硬约束）</b>：Minecraft 把键位绑定存在
 * {@code options.txt} 里，格式是 {@code key_<翻译键>:<GLFW 键码>}：
 * <pre>
 * key_key.vmtools.waypoints:77
 * key_key.vmfashion.open_wardrobe:75
 * key_key.vmfashion.ping:-98
 * </pre>
 * 改翻译键 = 玩家自定义键位<b>全部失效</b>，回到默认值，而玩家完全不会理解为什么。
 * 代价是语言文件里同时存在 {@code key.vmtools.*} 与 {@code key.vmfashion.*} 前缀 ——
 * 不美观，但玩家看不到键名，只有开发者看代码。
 *
 * <p>唯一可以改的是<b>分类</b>的翻译键：Category 在 {@code options.txt} 里不存任何东西
 * （它只是分组/排序用的元数据），所以保留键名 {@code key.category.vmtools.main}、
 * 值改成 {@code "Venus Mc Tools"} 是零风险的。
 *
 * <p><b>解耦设计</b>：本类不直接引用各子系统的界面类（那些在 P4~P6 才搬入）。
 * 各子系统在自己的初始化里通过 {@link #setWaypointAction(Runnable)} 等方法注册回调，
 * 这样公共层不依赖业务层，P3 阶段就能独立编译通过。
 *
 * <p>26.3 的 API 与旧版本不同（已用官方 jar 的 {@code javap} 逐个核对）：
 * <ul>
 *   <li>{@code KeyMapping(String, InputConstants.Type, int, KeyMapping.Category)}；</li>
 *   <li>分类从枚举变成 {@code KeyMapping.Category}（record，按 {@link Identifier} 注册）；</li>
 *   <li>Fabric 侧注册入口是 {@code KeyMappingHelper#registerKeyMapping}
 *       （旧文档里的 {@code KeyBindingHelper} 已改名）。不经过它注册的按键不会出现在
 *       「控制 → 按键绑定」里。</li>
 * </ul>
 */
public final class ToolsKeyMappings {

    /** 按键分类路径；语言文件里的 key 是 {@code key.category.vmtools.main}。 */
    private static final String CATEGORY_PATH = "main";

    /** 路径点按键翻译键（<b>不可改</b>，见类注释）。 */
    public static final String KEY_NAME_WAYPOINT = "key.vmtools.waypoints";
    /** 衣柜按键翻译键（<b>不可改</b>，见类注释）。 */
    public static final String KEY_NAME_WARDROBE = "key.vmfashion.open_wardrobe";
    /** 标点按键翻译键（<b>不可改</b>，见类注释）。 */
    public static final String KEY_NAME_PING = "key.vmfashion.ping";
    /** 表情托盘按键翻译键（Phase 3 新增，默认 G）。 */
    public static final String KEY_NAME_EMOTE_WHEEL = "key.vmtools.emote_wheel";

    /** 路径点默认键：M。 */
    private static final int DEFAULT_WAYPOINT = InputConstants.KEY_M;
    /** 衣柜默认键：K。 */
    private static final int DEFAULT_WARDROBE = InputConstants.KEY_K;
    /** 标点默认键：鼠标中键。 */
    private static final int DEFAULT_PING = InputConstants.MOUSE_BUTTON_MIDDLE;
    /** 表情托盘默认键：G。 */
    private static final int DEFAULT_EMOTE_WHEEL = InputConstants.KEY_G;

    private static KeyMapping waypointKey;
    private static KeyMapping wardrobeKey;
    private static KeyMapping pingKey;
    private static KeyMapping emoteWheelKey;
    private static boolean registered;

    /** 路径点按键按下时的动作（由 P4 注册）。 */
    private static Runnable waypointAction;
    /** 衣柜按键按下时的动作（由 P5 注册）。 */
    private static Runnable wardrobeAction;
    /** 标点按键按下时的动作（兼容旧入口）。 */
    private static Runnable pingAction;
    /** 表情托盘按键按下时的动作（Phase 3 注册）。 */
    private static Runnable emoteWheelAction;
    /** 标点按键每 tick 状态机驱动器（支持短按标点 + 长按高亮预览）。 */
    private static Consumer<Minecraft> pingTickHandler;

    private ToolsKeyMappings() {
    }

    // ==================== 注册 ====================

    /** 注册三个按键并挂上每 tick 的消费逻辑（只在客户端初始化时调用一次）。 */
    public static void register() {
        if (registered) {
            // 热重载 / 开发环境重复初始化时不能重复注册：
            // 同一个 Category 注册两次会抛 IllegalArgumentException
            return;
        }
        registered = true;

        waypointKey = registerOne(KEY_NAME_WAYPOINT, InputConstants.Type.KEYBOARD, DEFAULT_WAYPOINT);
        wardrobeKey = registerOne(KEY_NAME_WARDROBE, InputConstants.Type.KEYBOARD, DEFAULT_WARDROBE);
        pingKey = registerOne(KEY_NAME_PING, InputConstants.Type.MOUSE, DEFAULT_PING);
        emoteWheelKey = registerOne(KEY_NAME_EMOTE_WHEEL, InputConstants.Type.KEYBOARD, DEFAULT_EMOTE_WHEEL);

        ClientTickEvents.END_CLIENT_TICK.register(ToolsKeyMappings::tick);
    }

    /**
     * 注册单个按键。
     *
     * <p>每个键独立 try/catch：注册失败只影响该快捷键，绝不能让客户端起不来
     * （命令 / 界面仍然可用）。
     */
    private static KeyMapping registerOne(String translationKey, InputConstants.Type type, int defaultKey) {
        try {
            KeyMapping.Category category = resolveCategory();
            return KeyMappingHelper.registerKeyMapping(
                    new KeyMapping(translationKey, type, defaultKey, category));
        } catch (Throwable t) {
            ToolsClient.LOGGER.warn("注册快捷键 {} 失败: {}", translationKey, t.toString());
            return null;
        }
    }

    /**
     * 拿到（或创建）本模组的按键分类。
     *
     * <p>{@code KeyMapping.Category.register} 对同一 ID 重复调用会抛
     * {@link IllegalArgumentException}，所以这里降级成直接构造 —— 分类只是排序用的，
     * 构造出来的对象一样能显示在按键列表里。
     *
     * <p>这段降级逻辑是从原 VMFashion / VMPing 保留下来的关键防护：
     * 原 VMTools 的 {@code KeybindManager} 没有它，重复注册会让客户端直接起不来。
     */
    private static KeyMapping.Category resolveCategory() {
        Identifier id = Identifier.fromNamespaceAndPath(ToolsClient.MOD_ID, CATEGORY_PATH);
        try {
            return KeyMapping.Category.register(id);
        } catch (IllegalArgumentException alreadyRegistered) {
            return new KeyMapping.Category(id);
        }
    }

    // ==================== 每 tick 消费 ====================

    /** 每客户端 tick 调用：有按键按下就执行对应动作。 */
    private static void tick(Minecraft minecraft) {
        if (minecraft == null) {
            return;
        }
        // 已经有界面开着（聊天 / 其它模组界面）时不抢占焦点
        if (minecraft.gui.screen() != null) {
            // 仍然要把积压的点击消费掉，否则关掉界面后会连续触发
            consumeAll(waypointKey);
            consumeAll(wardrobeKey);
            consumeAll(emoteWheelKey);
            if (pingTickHandler != null) {
                pingTickHandler.accept(minecraft);
            } else {
                consumeAll(pingKey);
            }
            return;
        }
        if (consumeAll(waypointKey) && waypointAction != null) {
            runSafely("路径点", waypointAction);
            return;
        }
        if (consumeAll(wardrobeKey) && wardrobeAction != null) {
            runSafely("衣柜", wardrobeAction);
            return;
        }
        if (consumeAll(emoteWheelKey) && emoteWheelAction != null) {
            runSafely("表情托盘", emoteWheelAction);
            return;
        }
        if (pingTickHandler != null) {
            try {
                pingTickHandler.accept(minecraft);
            } catch (Throwable t) {
                ToolsClient.LOGGER.error("执行标点预览状态机失败", t);
            }
        } else if (consumeAll(pingKey) && pingAction != null && minecraft.player != null) {
            runSafely("标点", pingAction);
        }
    }

    /** 动作执行失败只记日志，不让异常冒到 tick 循环里（会崩客户端）。 */
    private static void runSafely(String name, Runnable action) {
        try {
            action.run();
        } catch (Throwable t) {
            ToolsClient.LOGGER.error("执行{}快捷键动作失败", name, t);
        }
    }

    /**
     * 一次性把积压的点击消费掉：按住 M / K / 中键不应该排队打开 N 次界面。
     *
     * @return 这一 tick 是否有按下
     */
    private static boolean consumeAll(KeyMapping mapping) {
        if (mapping == null) {
            return false;
        }
        boolean clicked = false;
        while (mapping.consumeClick()) {
            clicked = true;
        }
        return clicked;
    }

    // ==================== 子系统注册动作 ====================

    /** 注册路径点快捷键的动作（P4 调用）。 */
    public static void setWaypointAction(Runnable action) {
        waypointAction = action;
    }

    /** 注册衣柜快捷键的动作（P5 调用）。 */
    public static void setWardrobeAction(Runnable action) {
        wardrobeAction = action;
    }

    /** 注册标点快捷键的动作（P6 调用）。 */
    public static void setPingAction(Runnable action) {
        pingAction = action;
    }

    /** 注册标点长/短按状态机回调（Phase 2 调用）。 */
    public static void setPingTickHandler(Consumer<Minecraft> handler) {
        pingTickHandler = handler;
    }

    /** 注册表情托盘快捷键动作（Phase 3 调用）。 */
    public static void setEmoteWheelAction(Runnable action) {
        emoteWheelAction = action;
    }

    // ==================== 查询（渲染 / 命中判断 / 命令提示用） ====================

    /** 路径点按键（未注册时返回 {@code null}）。 */
    public static KeyMapping waypointKey() {
        return waypointKey;
    }

    /** 衣柜按键（未注册时返回 {@code null}）。 */
    public static KeyMapping wardrobeKey() {
        return wardrobeKey;
    }

    /**
     * 标点按键（轮盘界面 / 命中判断用；未注册时返回 {@code null}）。
     *
     * <p>注意：{@code ping/mixin/MinecraftPickBlockMixin} 会用
     * {@code pingKey().isDown()} 判断"标点键正被按住"，据此抑制原版中键选取方块。
     */
    public static KeyMapping pingKey() {
        return pingKey;
    }

    /** 表情托盘按键（未注册时返回 {@code null}）。 */
    public static KeyMapping emoteWheelKey() {
        return emoteWheelKey;
    }

    /** 路径点绑定键的可读名称，用于命令提示 / 文档。 */
    public static String waypointKeyName() {
        return readableName(waypointKey, "M");
    }

    /** 衣柜绑定键的可读名称，用于命令提示 / 文档。 */
    public static String wardrobeKeyName() {
        return readableName(wardrobeKey, "K");
    }

    /** 标点绑定键的可读名称，用于命令提示 / 文档。 */
    public static String pingKeyName() {
        return readableName(pingKey, "Mouse Middle");
    }

    /** 表情托盘绑定键的可读名称，用于命令提示 / 文档。 */
    public static String emoteWheelKeyName() {
        return readableName(emoteWheelKey, "G");
    }

    /** 取按键的可读名称；未注册或取名字失败时返回兜底文案。 */
    private static String readableName(KeyMapping mapping, String fallback) {
        if (mapping == null) {
            return fallback;
        }
        try {
            Component name = mapping.getTranslatedKeyMessage();
            String text = name == null ? "" : name.getString();
            return text.isBlank() ? fallback : text;
        } catch (Throwable t) {
            return fallback;
        }
    }
}
