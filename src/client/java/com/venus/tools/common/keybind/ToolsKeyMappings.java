package com.venus.tools.common.keybind;

import com.mojang.blaze3d.platform.InputConstants;
import com.venus.tools.ToolsClient;
import com.venus.tools.common.config.KeybindSettings;
import com.venus.tools.common.config.ToolsConfig;
import com.venus.tools.technical.CustomCommandBind;
import com.venus.tools.technical.TechnicalAssistService;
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
    private static final BindingSlot HOME_SLOT = new BindingSlot("open_home", "打开 Game Bar 主页", false);
    private static final BindingSlot WAYPOINT_SLOT = new BindingSlot("open_waypoints", "打开路径点管理", false);
    private static final BindingSlot WARDROBE_SLOT = new BindingSlot("open_wardrobe", "打开时装衣柜", false);
    private static final BindingSlot PING_SLOT = new BindingSlot("ping", "快捷标点 / 长按预览", true);
    private static final BindingSlot EMOTE_SLOT = new BindingSlot("emote_wheel", "打开表情托盘", false);
    private static final BindingSlot KEYMAP_SLOT = new BindingSlot("open_keymap_memory", "打开键位记忆本", false);
    private static final BindingSlot ENDERCHEST_SLOT = new BindingSlot("enderchest", "一键打开末影箱", false);
    private static final BindingSlot TECHNICAL_SLOT = new BindingSlot("open_technical", "打开生电辅助", false);
    private static final BindingSlot AIR_PLACE_SLOT = new BindingSlot("toggle_air_place", "切换浮空放置", false);
    private static final BindingSlot BLOCK_SEARCH_SLOT = new BindingSlot("open_block_search", "打开方块透视搜索", false);
    private static final BindingSlot WAREHOUSE_SEARCH_SLOT = new BindingSlot("open_warehouse_search", "打开仓库物品搜索", false);
    private static final BindingSlot CONTAINER_DEBUG_SLOT = new BindingSlot("open_container_debug", "打开容器调试标记", false);
    private static final BindingSlot CONTAINER_DEBUG_TOGGLE_SLOT = new BindingSlot("toggle_container_debug", "切换准星容器完成状态", false);
    private static final BindingSlot CONTAINER_DEBUG_POS1_SLOT = new BindingSlot("set_container_debug_pos1", "设容器调试 Pos1（摄像机）", false);
    private static final BindingSlot CONTAINER_DEBUG_POS2_SLOT = new BindingSlot("set_container_debug_pos2", "设容器调试 Pos2（摄像机）", false);
    private static final BindingSlot MARKZONE_SLOT = new BindingSlot("open_markzone", "打开标记区", false);

    private static final String CUSTOM_SLOT_PREFIX = "custom_cmd:";

    private static final List<BindingSlot> ALL_SLOTS = List.of(
            SETTINGS_SLOT,
            HOME_SLOT,
            KEYMAP_SLOT,
            WAYPOINT_SLOT,
            ENDERCHEST_SLOT,
            WARDROBE_SLOT,
            TECHNICAL_SLOT,
            AIR_PLACE_SLOT,
            BLOCK_SEARCH_SLOT,
            WAREHOUSE_SEARCH_SLOT,
            CONTAINER_DEBUG_SLOT,
            CONTAINER_DEBUG_TOGGLE_SLOT,
            CONTAINER_DEBUG_POS1_SLOT,
            CONTAINER_DEBUG_POS2_SLOT,
            MARKZONE_SLOT,
            EMOTE_SLOT,
            PING_SLOT
    );

    private static volatile List<CustomBindingSlot> customSlots = List.of();

    private static final class CustomBindingSlot {
        final BindingSlot slot;
        final CustomCommandBind command;

        CustomBindingSlot(BindingSlot slot, CustomCommandBind command) {
            this.slot = slot;
            this.command = command;
        }
    }

    private static final Set<String> HELD_KEYBOARD_IDS = new HashSet<>();
    private static final Set<String> HELD_MOUSE_IDS = new HashSet<>();
    private static volatile boolean pingPressedBySelf = false;
    private static boolean registered = false;

    private static Runnable settingsAction;
    private static Runnable homeAction;
    private static Runnable keymapMemoryAction;
    private static Runnable waypointAction;
    private static Runnable wardrobeAction;
    private static Runnable pingAction;
    private static Runnable emoteWheelAction;
    private static Runnable enderchestAction;
    private static Runnable technicalAction;
    private static Runnable airPlaceToggleAction;
    private static Runnable blockSearchAction;
    private static Runnable warehouseSearchAction;
    private static Runnable containerDebugAction;
    private static Runnable containerDebugToggleAction;
    private static Runnable containerDebugPos1Action;
    private static Runnable containerDebugPos2Action;
    private static Runnable markZoneAction;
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
        HOME_SLOT.update(kb.getOpenHome());
        WAYPOINT_SLOT.update(kb.getOpenWaypoints());
        WARDROBE_SLOT.update(kb.getOpenWardrobe());
        PING_SLOT.update(kb.getPing());
        EMOTE_SLOT.update(kb.getEmoteWheel());
        KEYMAP_SLOT.update(kb.getOpenKeymapMemory());
        ENDERCHEST_SLOT.update(kb.getEnderchest());
        TECHNICAL_SLOT.update(kb.getOpenTechnical());
        AIR_PLACE_SLOT.update(kb.getToggleAirPlace());
        BLOCK_SEARCH_SLOT.update(kb.getOpenBlockSearch());
        WAREHOUSE_SEARCH_SLOT.update(kb.getOpenWarehouseSearch());
        CONTAINER_DEBUG_SLOT.update(kb.getOpenContainerDebug());
        CONTAINER_DEBUG_TOGGLE_SLOT.update(kb.getToggleContainerDebug());
        CONTAINER_DEBUG_POS1_SLOT.update(kb.getSetContainerDebugPos1());
        CONTAINER_DEBUG_POS2_SLOT.update(kb.getSetContainerDebugPos2());
        MARKZONE_SLOT.update(kb.getOpenMarkZone());

        List<CustomBindingSlot> rebuilt = new ArrayList<>();
        if (config != null && config.getTechnical() != null) {
            for (CustomCommandBind cmd : config.getTechnical().getCustomCommands()) {
                if (cmd == null || !cmd.isEnabled() || cmd.getKeybind().isEmpty()
                        || !CustomCommandBind.isValidCommandText(cmd.getCommand())) {
                    continue;
                }
                BindingSlot slot = new BindingSlot(
                        CUSTOM_SLOT_PREFIX + cmd.getId(),
                        "快捷命令: " + cmd.displayName(),
                        false);
                slot.update(cmd.getKeybind());
                if (!slot.keys.isEmpty()) {
                    rebuilt.add(new CustomBindingSlot(slot, cmd));
                }
            }
        }
        customSlots = List.copyOf(rebuilt);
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
        List<CustomBindingSlot> locals = customSlots;
        for (CustomBindingSlot entry : locals) {
            BindingSlot slot = entry.slot;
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
        if (matched.size() == 1) {
            BindingSlot slot = matched.get(0);
            slot.pendingClick = true;
            if (slot == PING_SLOT) {
                pingPressedBySelf = true;
            }
            return;
        }
        // 同键位组合完全冲突时，只触发优先级最高的一项（避免一按连发两帧动作）
        BindingSlot winner = matched.get(0);
        winner.pendingClick = true;
        if (winner == PING_SLOT) {
            pingPressedBySelf = true;
        }
        ToolsClient.LOGGER.warn("检测到快捷键冲突，同一组合触发了 {} 个功能，本次仅执行 [{}]",
                matched.size(), winner.actionName);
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
            com.venus.tools.fashion.ping.core.PingPreviewState.cancelOnFocusLoss();
            pingPressedBySelf = false;
        }
        if (minecraft.gui == null || minecraft.gui.screen() != null) {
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
        if (consumeSlot(HOME_SLOT) && homeAction != null) {
            runSafely("Game Bar 主页", homeAction);
            return;
        }
        if (consumeSlot(ENDERCHEST_SLOT) && enderchestAction != null) {
            runSafely("末影箱", enderchestAction);
            return;
        }
        if (consumeSlot(WARDROBE_SLOT) && wardrobeAction != null) {
            runSafely("衣柜", wardrobeAction);
            return;
        }
        if (consumeSlot(TECHNICAL_SLOT) && technicalAction != null) {
            runSafely("生电辅助", technicalAction);
            return;
        }
        if (consumeSlot(AIR_PLACE_SLOT) && airPlaceToggleAction != null) {
            runSafely("浮空放置开关", airPlaceToggleAction);
            return;
        }
        if (consumeSlot(BLOCK_SEARCH_SLOT) && blockSearchAction != null) {
            runSafely("方块透视搜索", blockSearchAction);
            return;
        }
        if (consumeSlot(WAREHOUSE_SEARCH_SLOT) && warehouseSearchAction != null) {
            runSafely("仓库物品搜索", warehouseSearchAction);
            return;
        }
        if (consumeSlot(CONTAINER_DEBUG_SLOT) && containerDebugAction != null) {
            runSafely("容器调试标记", containerDebugAction);
            return;
        }
        if (consumeSlot(CONTAINER_DEBUG_TOGGLE_SLOT) && containerDebugToggleAction != null) {
            runSafely("切换准星容器完成状态", containerDebugToggleAction);
            return;
        }
        if (consumeSlot(CONTAINER_DEBUG_POS1_SLOT) && containerDebugPos1Action != null) {
            runSafely("设容器调试 Pos1", containerDebugPos1Action);
            return;
        }
        if (consumeSlot(CONTAINER_DEBUG_POS2_SLOT) && containerDebugPos2Action != null) {
            runSafely("设容器调试 Pos2", containerDebugPos2Action);
            return;
        }
        if (consumeSlot(MARKZONE_SLOT) && markZoneAction != null) {
            runSafely("标记区", markZoneAction);
            return;
        }
        if (consumeSlot(EMOTE_SLOT) && emoteWheelAction != null) {
            runSafely("表情托盘", emoteWheelAction);
            return;
        }
        for (CustomBindingSlot entry : customSlots) {
            if (consumeSlot(entry.slot)) {
                runSafely(entry.slot.actionName, () -> TechnicalAssistService.executeCustomCommand(entry.command));
                return;
            }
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
        HOME_SLOT.pendingClick = false;
        KEYMAP_SLOT.pendingClick = false;
        WAYPOINT_SLOT.pendingClick = false;
        ENDERCHEST_SLOT.pendingClick = false;
        WARDROBE_SLOT.pendingClick = false;
        TECHNICAL_SLOT.pendingClick = false;
        AIR_PLACE_SLOT.pendingClick = false;
        BLOCK_SEARCH_SLOT.pendingClick = false;
        WAREHOUSE_SEARCH_SLOT.pendingClick = false;
        CONTAINER_DEBUG_SLOT.pendingClick = false;
        CONTAINER_DEBUG_TOGGLE_SLOT.pendingClick = false;
        CONTAINER_DEBUG_POS1_SLOT.pendingClick = false;
        CONTAINER_DEBUG_POS2_SLOT.pendingClick = false;
        MARKZONE_SLOT.pendingClick = false;
        EMOTE_SLOT.pendingClick = false;
        for (CustomBindingSlot entry : customSlots) {
            entry.slot.pendingClick = false;
        }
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

    public static void setHomeAction(Runnable action) {
        homeAction = action;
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

    public static void setEnderchestAction(Runnable action) {
        enderchestAction = action;
    }

    public static void setTechnicalAction(Runnable action) {
        technicalAction = action;
    }

    public static void setAirPlaceToggleAction(Runnable action) {
        airPlaceToggleAction = action;
    }

    public static void setBlockSearchAction(Runnable action) {
        blockSearchAction = action;
    }

    public static void setWarehouseSearchAction(Runnable action) {
        warehouseSearchAction = action;
    }

    public static void setContainerDebugAction(Runnable action) {
        containerDebugAction = action;
    }

    public static void setContainerDebugToggleAction(Runnable action) {
        containerDebugToggleAction = action;
    }

    public static void setContainerDebugPos1Action(Runnable action) {
        containerDebugPos1Action = action;
    }

    public static void setContainerDebugPos2Action(Runnable action) {
        containerDebugPos2Action = action;
    }

    public static void setMarkZoneAction(Runnable action) {
        markZoneAction = action;
    }

    // ==================== 状态查询与键位记忆本桥接 ====================

    /** 当前标点快捷键的规范化键位列表（只读）。 */
    public static List<String> getPingKeyIds() {
        return PING_SLOT.keys;
    }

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

    public static String homeKeyName() {
        return ModKeybind.formatDisplay(HOME_SLOT.raw);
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

    public static String enderchestKeyName() {
        return ModKeybind.formatDisplay(ENDERCHEST_SLOT.raw);
    }

    public static String technicalKeyName() {
        return ModKeybind.formatDisplay(TECHNICAL_SLOT.raw);
    }

    public static String airPlaceToggleKeyName() {
        return ModKeybind.formatDisplay(AIR_PLACE_SLOT.raw);
    }

    public static String blockSearchKeyName() {
        return ModKeybind.formatDisplay(BLOCK_SEARCH_SLOT.raw);
    }

    public static String warehouseSearchKeyName() {
        return ModKeybind.formatDisplay(WAREHOUSE_SEARCH_SLOT.raw);
    }

    public static String containerDebugKeyName() {
        return ModKeybind.formatDisplay(CONTAINER_DEBUG_SLOT.raw);
    }

    public static String containerDebugToggleKeyName() {
        return ModKeybind.formatDisplay(CONTAINER_DEBUG_TOGGLE_SLOT.raw);
    }

    public static String containerDebugPos1KeyName() {
        return ModKeybind.formatDisplay(CONTAINER_DEBUG_POS1_SLOT.raw);
    }

    public static String containerDebugPos2KeyName() {
        return ModKeybind.formatDisplay(CONTAINER_DEBUG_POS2_SLOT.raw);
    }

    public static String markZoneKeyName() {
        return ModKeybind.formatDisplay(MARKZONE_SLOT.raw);
    }

    /** 供键位记忆本展示模组内置绑定分布。 */
    public static List<BindingDescriptor> describeBindings() {
        List<CustomBindingSlot> locals = customSlots;
        List<BindingDescriptor> out = new ArrayList<>(ALL_SLOTS.size() + locals.size());
        for (BindingSlot slot : ALL_SLOTS) {
            if (!slot.keys.isEmpty()) {
                out.add(new BindingDescriptor(slot.id, slot.actionName, slot.keys,
                        ModKeybind.formatDisplay(slot.raw)));
            }
        }
        for (CustomBindingSlot entry : locals) {
            BindingSlot slot = entry.slot;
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
            case "open_home" -> { kb.setOpenHome(""); yield true; }
            case "open_waypoints" -> { kb.setOpenWaypoints(""); yield true; }
            case "open_wardrobe" -> { kb.setOpenWardrobe(""); yield true; }
            case "ping" -> { kb.setPing(""); yield true; }
            case "emote_wheel" -> { kb.setEmoteWheel(""); yield true; }
            case "open_keymap_memory" -> { kb.setOpenKeymapMemory(""); yield true; }
            case "enderchest" -> { kb.setEnderchest(""); yield true; }
            case "open_technical" -> { kb.setOpenTechnical(""); yield true; }
            case "toggle_air_place" -> { kb.setToggleAirPlace(""); yield true; }
            case "open_block_search" -> { kb.setOpenBlockSearch(""); yield true; }
            case "open_warehouse_search" -> { kb.setOpenWarehouseSearch(""); yield true; }
            case "open_container_debug" -> { kb.setOpenContainerDebug(""); yield true; }
            case "toggle_container_debug" -> { kb.setToggleContainerDebug(""); yield true; }
            case "set_container_debug_pos1" -> { kb.setSetContainerDebugPos1(""); yield true; }
            case "set_container_debug_pos2" -> { kb.setSetContainerDebugPos2(""); yield true; }
            case "open_markzone" -> { kb.setOpenMarkZone(""); yield true; }
            default -> {
                if (id.startsWith(CUSTOM_SLOT_PREFIX)) {
                    String cid = id.substring(CUSTOM_SLOT_PREFIX.length());
                    for (CustomCommandBind cmd : cfg.getTechnical().getCustomCommands()) {
                        if (cmd != null && cid.equals(cmd.getId())) {
                            cmd.setKeybind("");
                            yield true;
                        }
                    }
                }
                yield false;
            }
        };
        if (changed) {
            cfg.save();
            syncFromConfig(cfg);
        }
        return changed;
    }
}
