package com.venus.tools.common.keybind;

import com.mojang.blaze3d.platform.InputConstants;
import com.venus.tools.ToolsClient;
import com.venus.tools.common.config.KeybindSettings;
import com.venus.tools.common.config.ToolsConfig;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/**
 * 全模组内置快捷键注册与消费（脱离 MC 原版控制设置，统一在模组设置内管理，支持单键与多键组合如 {@code V + M}）。
 */
public final class ToolsKeyMappings {

    public record BindingDescriptor(String id, String actionName, List<String> keyIds, String displayCombo) {
    }

    private static final class BindingSlot {
        final String id;
        final String actionName;
        final boolean holdMode;
        volatile List<String> keys = List.of();
        volatile String raw = "";
        volatile boolean pendingClick = false;

        BindingSlot(String id, String actionName, boolean holdMode) {
            this.id = id;
            this.actionName = actionName;
            this.holdMode = holdMode;
        }

        void update(String rawBinding) {
            this.raw = ModKeybind.normalize(rawBinding);
            this.keys = ModKeybind.parseKeys(this.raw);
            this.pendingClick = false;
        }
    }

    private static final BindingSlot SETTINGS_SLOT = new BindingSlot("open_settings", "打开模组设置", false);
    private static final BindingSlot WAYPOINT_SLOT = new BindingSlot("open_waypoints", "打开路径点管理", false);
    private static final BindingSlot WARDROBE_SLOT = new BindingSlot("open_wardrobe", "打开时装衣柜", false);
    private static final BindingSlot PING_SLOT = new BindingSlot("ping", "快捷标点 / 长按预览", true);
    private static final BindingSlot EMOTE_SLOT = new BindingSlot("emote_wheel", "打开表情托盘", false);
    private static final BindingSlot KEYMAP_SLOT = new BindingSlot("open_keymap_memory", "打开键位记忆本", false);

    private static final List<BindingSlot> ALL_SLOTS = List.of(
            SETTINGS_SLOT,
            KEYMAP_SLOT,
            WAYPOINT_SLOT,
            WARDROBE_SLOT,
            EMOTE_SLOT,
            PING_SLOT
    );

    private static final Set<String> HELD_KEYBOARD_IDS = new HashSet<>();
    private static final Set<String> HELD_MOUSE_IDS = new HashSet<>();
    private static volatile boolean pingPressedBySelf = false;
    private static boolean registered = false;

    private static Runnable settingsAction;
    private static Runnable keymapMemoryAction;
    private static Runnable waypointAction;
    private static Runnable wardrobeAction;
    private static Runnable pingAction;
    private static Runnable emoteWheelAction;
    private static Consumer<Minecraft> pingTickHandler;

    private ToolsKeyMappings() {
    }

    // ==================== 注册与配置同步 ====================

    /** 初始化内置快捷键状态并挂上每 tick 的消费逻辑（不再注册到 MC 原版控制设置）。 */
    public static void register() {
        ToolsClient client = ToolsClient.getInstance();
        syncFromConfig(client == null ? null : client.getConfig());
        if (registered) {
            return;
        }
        registered = true;
        ClientTickEvents.END_CLIENT_TICK.register(ToolsKeyMappings::tick);
    }

    /** 从配置同步全部快捷键绑定（启动与保存设置热生效时调用）。 */
    public static void syncFromConfig(ToolsConfig config) {
        KeybindSettings kb = config == null ? new KeybindSettings() : config.getKeybinds();
        SETTINGS_SLOT.update(kb.getOpenSettings());
        WAYPOINT_SLOT.update(kb.getOpenWaypoints());
        WARDROBE_SLOT.update(kb.getOpenWardrobe());
        PING_SLOT.update(kb.getPing());
        EMOTE_SLOT.update(kb.getEmoteWheel());
        KEYMAP_SLOT.update(kb.getOpenKeymapMemory());
        pingPressedBySelf = false;
    }

    // ==================== 原始键鼠输入采集 ====================

    public static void onKeyInput(String keyId, int action, boolean screenOpen) {
        if (keyId == null || keyId.isEmpty() || "key.keyboard.unknown".equals(keyId)) {
            return;
        }
        if (action == InputConstants.PRESS || action == InputConstants.REPEAT) {
            HELD_KEYBOARD_IDS.add(keyId);
        } else if (action == InputConstants.RELEASE) {
            HELD_KEYBOARD_IDS.remove(keyId);
            refreshPingHeldState();
        }
        if (action == InputConstants.PRESS && !screenOpen) {
            dispatchPress(keyId);
        }
    }

    public static void onMouseInput(int button, int action, boolean screenOpen) {
        String keyId = mouseButtonToKeyId(button);
        if (keyId.isEmpty()) {
            return;
        }
        if (action == InputConstants.PRESS) {
            HELD_MOUSE_IDS.add(keyId);
            if (!screenOpen) {
                dispatchPress(keyId);
            }
        } else if (action == InputConstants.RELEASE) {
            HELD_MOUSE_IDS.remove(keyId);
            refreshPingHeldState();
        }
    }

    public static void onMouseButtonReleaseOnly(int button, int action) {
        if (action == InputConstants.RELEASE) {
            String keyId = mouseButtonToKeyId(button);
            if (!keyId.isEmpty()) {
                HELD_MOUSE_IDS.remove(keyId);
                refreshPingHeldState();
            }
        }
    }

    private static String mouseButtonToKeyId(int button) {
        try {
            InputConstants.Key key = InputConstants.Type.MOUSE.getOrCreate(button);
            return KeyBindingNote.normalizeKeyId(key.getName());
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static void dispatchPress(String pressedKeyId) {
        int maxMatchedKeys = 0;
        List<BindingSlot> matched = null;
        for (BindingSlot slot : ALL_SLOTS) {
            List<String> keys = slot.keys;
            if (keys.isEmpty() || keys.size() < maxMatchedKeys) {
                continue;
            }
            if (ModKeybind.matchesPress(keys, pressedKeyId, ToolsKeyMappings::isKeyPhysicallyDown)) {
                if (keys.size() > maxMatchedKeys) {
                    maxMatchedKeys = keys.size();
                    matched = new ArrayList<>(2);
                    matched.add(slot);
                } else {
                    if (matched == null) {
                        matched = new ArrayList<>(2);
                    }
                    matched.add(slot);
                }
            }
        }
        if (matched == null || matched.isEmpty()) {
            return;
        }
        for (BindingSlot slot : matched) {
            slot.pendingClick = true;
            if (slot == PING_SLOT) {
                pingPressedBySelf = true;
            }
        }
    }

    private static boolean isKeyPhysicallyDown(String keyId) {
        if (keyId == null || keyId.isEmpty()) {
            return false;
        }
        if (keyId.startsWith("key.mouse.")) {
            return HELD_MOUSE_IDS.contains(keyId);
        }
        if (keyId.startsWith("key.keyboard.")) {
            try {
                InputConstants.Key key = InputConstants.getKey(keyId);
                if (key.getType() == InputConstants.Type.KEYBOARD) {
                    return InputConstants.isKeyDown(key.getValue());
                }
            } catch (Throwable ignored) {
            }
            return HELD_KEYBOARD_IDS.contains(keyId);
        }
        return false;
    }

    private static void refreshPingHeldState() {
        if (pingPressedBySelf && !ModKeybind.isAllHeld(PING_SLOT.keys, ToolsKeyMappings::isKeyPhysicallyDown)) {
            pingPressedBySelf = false;
        }
    }

    // ==================== 每 tick 消费 ====================

    private static void tick(Minecraft minecraft) {
        if (minecraft == null) {
            return;
        }
        if (!minecraft.isWindowActive()) {
            HELD_KEYBOARD_IDS.clear();
            HELD_MOUSE_IDS.clear();
            pingPressedBySelf = false;
        }
        if (minecraft.gui.screen() != null) {
            clearPendingNonPing();
            if (pingTickHandler != null) {
                pingTickHandler.accept(minecraft);
            } else {
                PING_SLOT.pendingClick = false;
            }
            return;
        }

        if (consumeSlot(SETTINGS_SLOT) && settingsAction != null) {
            runSafely("模组设置", settingsAction);
            return;
        }
        if (consumeSlot(KEYMAP_SLOT) && keymapMemoryAction != null) {
            runSafely("键位记忆本", keymapMemoryAction);
            return;
        }
        if (consumeSlot(WAYPOINT_SLOT) && waypointAction != null) {
            runSafely("路径点", waypointAction);
            return;
        }
        if (consumeSlot(WARDROBE_SLOT) && wardrobeAction != null) {
            runSafely("衣柜", wardrobeAction);
            return;
        }
        if (consumeSlot(EMOTE_SLOT) && emoteWheelAction != null) {
            runSafely("表情托盘", emoteWheelAction);
            return;
        }

        if (pingTickHandler != null) {
            try {
                pingTickHandler.accept(minecraft);
            } catch (Throwable t) {
                ToolsClient.LOGGER.error("执行标点预览状态机失败", t);
            }
        } else if (consumeSlot(PING_SLOT) && pingAction != null && minecraft.player != null) {
            runSafely("标点", pingAction);
        }
    }

    private static void clearPendingNonPing() {
        SETTINGS_SLOT.pendingClick = false;
        KEYMAP_SLOT.pendingClick = false;
        WAYPOINT_SLOT.pendingClick = false;
        WARDROBE_SLOT.pendingClick = false;
        EMOTE_SLOT.pendingClick = false;
    }

    private static boolean consumeSlot(BindingSlot slot) {
        if (slot.pendingClick) {
            slot.pendingClick = false;
            return true;
        }
        return false;
    }

    private static void runSafely(String name, Runnable action) {
        try {
            action.run();
        } catch (Throwable t) {
            ToolsClient.LOGGER.error("执行{}快捷键动作失败", name, t);
        }
    }

    // ==================== 子系统注册动作 ====================

    public static void setSettingsAction(Runnable action) {
        settingsAction = action;
    }

    public static void setKeymapMemoryAction(Runnable action) {
        keymapMemoryAction = action;
    }

    public static void setWaypointAction(Runnable action) {
        waypointAction = action;
    }

    public static void setWardrobeAction(Runnable action) {
        wardrobeAction = action;
    }

    public static void setPingAction(Runnable action) {
        pingAction = action;
    }

    public static void setPingTickHandler(Consumer<Minecraft> handler) {
        pingTickHandler = handler;
    }

    public static void setEmoteWheelAction(Runnable action) {
        emoteWheelAction = action;
    }

    // ==================== 状态查询与键位记忆本桥接 ====================

    /** 标点键是否正被按住（供 {@code PingPreviewState} 与 {@code MinecraftPickBlockMixin} 使用）。 */
    public static boolean isPingDown() {
        refreshPingHeldState();
        return pingPressedBySelf && ModKeybind.isAllHeld(PING_SLOT.keys, ToolsKeyMappings::isKeyPhysicallyDown);
    }

    /** 消费一次标点按键按下事件（供 {@code PingPreviewState} 使用）。 */
    public static boolean consumePingClick() {
        return consumeSlot(PING_SLOT);
    }

    /** 表情托盘快捷键当前是否仍被按住（供 {@code EmoteWheelScreen} 松手即发使用）。 */
    public static boolean isEmoteWheelDown() {
        return ModKeybind.isAllHeld(EMOTE_SLOT.keys, ToolsKeyMappings::isKeyPhysicallyDown);
    }

    public static String settingsKeyName() {
        return ModKeybind.formatDisplay(SETTINGS_SLOT.raw);
    }

    public static String waypointKeyName() {
        return ModKeybind.formatDisplay(WAYPOINT_SLOT.raw);
    }

    public static String wardrobeKeyName() {
        return ModKeybind.formatDisplay(WARDROBE_SLOT.raw);
    }

    public static String pingKeyName() {
        return ModKeybind.formatDisplay(PING_SLOT.raw);
    }

    public static String emoteWheelKeyName() {
        return ModKeybind.formatDisplay(EMOTE_SLOT.raw);
    }

    /** 供键位记忆本展示模组内置绑定分布。 */
    public static List<BindingDescriptor> describeBindings() {
        List<BindingDescriptor> out = new ArrayList<>(ALL_SLOTS.size());
        for (BindingSlot slot : ALL_SLOTS) {
            if (!slot.keys.isEmpty()) {
                out.add(new BindingDescriptor(slot.id, slot.actionName, slot.keys,
                        ModKeybind.formatDisplay(slot.raw)));
            }
        }
        return out;
    }

    /** 供键位记忆本直接解绑指定模组快捷键并落盘。 */
    public static boolean unbindById(String id) {
        ToolsClient client = ToolsClient.getInstance();
        ToolsConfig cfg = client == null ? null : client.getConfig();
        if (cfg == null || id == null) {
            return false;
        }
        KeybindSettings kb = cfg.getKeybinds();
        boolean changed = switch (id) {
            case "open_settings" -> { kb.setOpenSettings(""); yield true; }
            case "open_waypoints" -> { kb.setOpenWaypoints(""); yield true; }
            case "open_wardrobe" -> { kb.setOpenWardrobe(""); yield true; }
            case "ping" -> { kb.setPing(""); yield true; }
            case "emote_wheel" -> { kb.setEmoteWheel(""); yield true; }
            case "open_keymap_memory" -> { kb.setOpenKeymapMemory(""); yield true; }
            default -> false;
        };
        if (changed) {
            cfg.save();
            syncFromConfig(cfg);
        }
        return changed;
    }
}
