package com.venus.tools.common.keybind;

import com.mojang.blaze3d.platform.InputConstants;
import com.venus.tools.ToolsClient;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * MaLiLib（Litematica / Tweakeroo / MiniHUD / ItemScroller / TweakerMore 等前置模组）键位反射桥接器。
 *
 * <p>通过反射对接 {@code InputEventHandler.getKeybindManager()} 与 {@code ConfigManager}，
 * 在不增加硬性编译/运行期依赖的前提下，让全键盘键位记忆本支持识别并直接解绑 MaLiLib 体系的热键。
 */
public final class MalilibKeybindBridge {

    /** 单条 MaLiLib 热键扫描快照。 */
    public record MalilibBinding(
            String modName,
            String categoryName,
            String actionName,
            List<String> keyIds,
            String comboLabel,
            String comboSignature,
            Object hotkeyRef,
            Object keybindRef
    ) {
    }

    private static volatile boolean initialized = false;
    private static volatile boolean available = false;

    private static Method getKeybindManagerMethod;
    private static Method getKeybindCategoriesMethod;
    private static Method updateUsedKeysMethod;

    private static Method getModNameMethod;
    private static Method getCategoryMethod;
    private static Method getHotkeysMethod;

    private static Method getKeybindMethod;
    private static Method getDisplayNameMethod;
    private static Method getPrettyNameMethod;
    private static Method getNameMethod;
    private static Method markConfigDirtyMethod;

    private static Method getKeysMethod;
    private static Method clearKeysMethod;
    private static Method markKeybindDirtyMethod;

    private static Method getConfigManagerMethod;
    private static Method saveAllConfigsMethod;
    private static Method translateMethod;

    private MalilibKeybindBridge() {
    }

    /** 检查 MaLiLib 是否已加载并初始化反射句柄。 */
    public static boolean isAvailable() {
        ensureInitialized();
        return available;
    }

    private static synchronized void ensureInitialized() {
        if (initialized) {
            return;
        }
        initialized = true;
        try {
            if (!FabricLoader.getInstance().isModLoaded("malilib")) {
                available = false;
                return;
            }
            Class<?> inputEventHandlerCls = Class.forName("fi.dy.masa.malilib.event.InputEventHandler");
            Class<?> keybindManagerCls = Class.forName("fi.dy.masa.malilib.hotkeys.IKeybindManager");
            Class<?> keybindCategoryCls = Class.forName("fi.dy.masa.malilib.hotkeys.KeybindCategory");
            Class<?> hotkeyCls = Class.forName("fi.dy.masa.malilib.hotkeys.IHotkey");
            Class<?> configBaseCls = Class.forName("fi.dy.masa.malilib.config.IConfigBase");
            Class<?> keybindCls = Class.forName("fi.dy.masa.malilib.hotkeys.IKeybind");
            Class<?> configManagerCls = Class.forName("fi.dy.masa.malilib.config.ConfigManager");

            getKeybindManagerMethod = inputEventHandlerCls.getMethod("getKeybindManager");
            getKeybindCategoriesMethod = keybindManagerCls.getMethod("getKeybindCategories");
            updateUsedKeysMethod = keybindManagerCls.getMethod("updateUsedKeys");

            getModNameMethod = keybindCategoryCls.getMethod("getModName");
            getCategoryMethod = keybindCategoryCls.getMethod("getCategory");
            getHotkeysMethod = keybindCategoryCls.getMethod("getHotkeys");

            getKeybindMethod = hotkeyCls.getMethod("getKeybind");
            getDisplayNameMethod = configBaseCls.getMethod("getConfigGuiDisplayName");
            getPrettyNameMethod = configBaseCls.getMethod("getPrettyName");
            getNameMethod = configBaseCls.getMethod("getName");
            markConfigDirtyMethod = configBaseCls.getMethod("markDirty");

            getKeysMethod = keybindCls.getMethod("getKeys");
            clearKeysMethod = keybindCls.getMethod("clearKeys");
            markKeybindDirtyMethod = keybindCls.getMethod("markDirty");

            getConfigManagerMethod = configManagerCls.getMethod("getInstance");
            saveAllConfigsMethod = configManagerCls.getMethod("saveAllConfigs");

            try {
                Class<?> stringUtilsCls = Class.forName("fi.dy.masa.malilib.util.StringUtils");
                translateMethod = stringUtilsCls.getMethod("translate", String.class, Object[].class);
            } catch (Throwable ignored) {
                translateMethod = null;
            }

            available = true;
        } catch (Throwable t) {
            available = false;
            ToolsClient.LOGGER.debug("MaLiLib 反射桥接初始化跳过或失败: {}", t.toString());
        }
    }

    /** 扫描所有已注册到 MaLiLib 的模组热键（仅返回当前已绑定按键的条目）。 */
    public static List<MalilibBinding> scanBindings() {
        if (!isAvailable()) {
            return List.of();
        }
        List<MalilibBinding> result = new ArrayList<>();
        Set<Object> seenKeybinds = Collections.newSetFromMap(new IdentityHashMap<>());
        try {
            Object manager = getKeybindManagerMethod.invoke(null);
            if (manager == null) {
                return List.of();
            }
            Object rawCategories = getKeybindCategoriesMethod.invoke(manager);
            if (!(rawCategories instanceof Collection<?> categories)) {
                return List.of();
            }
            for (Object categoryObj : categories) {
                if (categoryObj == null) {
                    continue;
                }
                String modName = safeTrim((String) getModNameMethod.invoke(categoryObj));
                String rawCategory = safeTrim((String) getCategoryMethod.invoke(categoryObj));
                String translatedCategory = translateCategory(rawCategory);
                String displayCategory = buildDisplayCategory(modName, translatedCategory);

                Object rawHotkeys = getHotkeysMethod.invoke(categoryObj);
                if (!(rawHotkeys instanceof Collection<?> hotkeys)) {
                    continue;
                }
                for (Object hotkey : hotkeys) {
                    if (hotkey == null) {
                        continue;
                    }
                    Object keybind = getKeybindMethod.invoke(hotkey);
                    if (keybind == null || !seenKeybinds.add(keybind)) {
                        continue;
                    }
                    Object rawKeysObj = getKeysMethod.invoke(keybind);
                    if (!(rawKeysObj instanceof Collection<?> rawCodes) || rawCodes.isEmpty()) {
                        continue;
                    }
                    Set<String> keyIdSet = new LinkedHashSet<>();
                    for (Object codeObj : rawCodes) {
                        if (codeObj instanceof Integer scanCode) {
                            String keyId = scanCodeToKeyId(scanCode);
                            if (!keyId.isEmpty()) {
                                keyIdSet.add(keyId);
                            }
                        }
                    }
                    if (keyIdSet.isEmpty()) {
                        continue;
                    }
                    List<String> keyIds = List.copyOf(keyIdSet);
                    String actionName = resolveActionName(hotkey);
                    String comboLabel = keyIds.size() > 1 ? buildComboLabel(keyIds) : "";
                    String comboSignature = buildComboSignature(keyIds);
                    result.add(new MalilibBinding(
                            modName, displayCategory, actionName,
                            keyIds, comboLabel, comboSignature,
                            hotkey, keybind
                    ));
                }
            }
        } catch (Throwable t) {
            ToolsClient.LOGGER.warn("扫描 MaLiLib 键位失败: {}", t.toString());
        }
        return result;
    }

    /** 解绑单条 MaLiLib 热键并立即保存配置与刷新占用键表。 */
    public static boolean unbind(MalilibBinding binding) {
        if (binding == null) {
            return false;
        }
        return unbindBatch(List.of(binding)) > 0;
    }

    /** 批量解绑多条 MaLiLib 热键并统一落盘保存。 */
    public static int unbindBatch(Collection<MalilibBinding> bindings) {
        if (bindings == null || bindings.isEmpty() || !isAvailable()) {
            return 0;
        }
        int unboundCount = 0;
        for (MalilibBinding binding : bindings) {
            if (binding == null || binding.keybindRef() == null) {
                continue;
            }
            try {
                clearKeysMethod.invoke(binding.keybindRef());
                markKeybindDirtyMethod.invoke(binding.keybindRef());
                if (binding.hotkeyRef() != null) {
                    markConfigDirtyMethod.invoke(binding.hotkeyRef());
                }
                unboundCount++;
            } catch (Throwable t) {
                ToolsClient.LOGGER.warn("解绑 MaLiLib 热键 {} 失败: {}", binding.actionName(), t.toString());
            }
        }
        if (unboundCount > 0) {
            try {
                Object configManager = getConfigManagerMethod.invoke(null);
                if (configManager != null) {
                    saveAllConfigsMethod.invoke(configManager);
                }
            } catch (Throwable t) {
                ToolsClient.LOGGER.warn("保存 MaLiLib 配置失败: {}", t.toString());
            }
            try {
                Object keybindManager = getKeybindManagerMethod.invoke(null);
                if (keybindManager != null) {
                    updateUsedKeysMethod.invoke(keybindManager);
                }
            } catch (Throwable t) {
                ToolsClient.LOGGER.warn("刷新 MaLiLib 占用键表失败: {}", t.toString());
            }
        }
        return unboundCount;
    }

    private static String resolveActionName(Object hotkey) {
        try {
            String display = safeTrim((String) getDisplayNameMethod.invoke(hotkey));
            if (!display.isEmpty()) {
                return display;
            }
        } catch (Throwable ignored) {
        }
        try {
            String pretty = safeTrim((String) getPrettyNameMethod.invoke(hotkey));
            if (!pretty.isEmpty()) {
                return pretty;
            }
        } catch (Throwable ignored) {
        }
        try {
            String name = safeTrim((String) getNameMethod.invoke(hotkey));
            if (!name.isEmpty()) {
                return name;
            }
        } catch (Throwable ignored) {
        }
        return "未知热键";
    }

    private static String translateCategory(String rawCategory) {
        if (rawCategory.isEmpty()) {
            return "";
        }
        if (translateMethod != null) {
            try {
                String translated = safeTrim((String) translateMethod.invoke(null, rawCategory, new Object[0]));
                if (!translated.isEmpty()) {
                    return translated;
                }
            } catch (Throwable ignored) {
            }
        }
        try {
            String mcTranslated = safeTrim(Component.translatable(rawCategory).getString());
            if (!mcTranslated.isEmpty()) {
                return mcTranslated;
            }
        } catch (Throwable ignored) {
        }
        return rawCategory;
    }

    // ==================== 纯逻辑转换工具（便于单元测试） ====================

    /**
     * 将 MaLiLib 的鼠标扫描码（{@code -99 ~ -92}）转换为 Minecraft 1-based 鼠标按键编号（{@code 1 ~ 8}）。
     * 非鼠标扫描码返回 {@code -1}。
     */
    public static int scanCodeToMouseButton(int scanCode) {
        if (scanCode >= -99 && scanCode <= -92) {
            return scanCode + 100;
        }
        return -1;
    }

    /** 将 MaLiLib 26.3 SDL3 扫描码转换为 Minecraft 标准 {@code keyId}。 */
    public static String scanCodeToKeyId(int scanCode) {
        if (scanCode == 0 || scanCode < -99) {
            return "";
        }
        int mouseButton = scanCodeToMouseButton(scanCode);
        if (mouseButton > 0) {
            String id = KeyBindingNote.normalizeKeyId(
                    InputConstants.Type.MOUSE.getOrCreate(mouseButton).getName());
            return "key.keyboard.unknown".equals(id) ? "" : id;
        }
        if (scanCode > 0 && scanCode < 512) {
            String id = KeyBindingNote.normalizeKeyId(
                    InputConstants.Type.KEYBOARD.getOrCreate(scanCode).getName());
            return "key.keyboard.unknown".equals(id) ? "" : id;
        }
        return "";
    }

    /** 构造用于同键冲突判定的规范组合键签名（单键直接返回自身 ID，多键按字典序用 {@code +} 拼接）。 */
    public static String buildComboSignature(List<String> keyIds) {
        if (keyIds == null || keyIds.isEmpty()) {
            return "";
        }
        if (keyIds.size() == 1) {
            return KeyBindingNote.normalizeKeyId(keyIds.get(0));
        }
        List<String> sorted = new ArrayList<>(keyIds.size());
        for (String id : keyIds) {
            String norm = KeyBindingNote.normalizeKeyId(id);
            if (!norm.isEmpty() && !sorted.contains(norm)) {
                sorted.add(norm);
            }
        }
        Collections.sort(sorted);
        return String.join("+", sorted);
    }

    /** 构造可读组合键展示文本（如 {@code LCtrl + M} 或 {@code A + C}）。 */
    public static String buildComboLabel(List<String> keyIds) {
        if (keyIds == null || keyIds.isEmpty()) {
            return "";
        }
        List<String> parts = new ArrayList<>(keyIds.size());
        for (String keyId : keyIds) {
            KeyboardLayout.KeyDef def = KeyboardLayout.findById(keyId);
            if (def != null) {
                parts.add(def.label());
            } else {
                parts.add(KeyBindingNote.normalizeKeyId(keyId));
            }
        }
        return String.join(" + ", parts);
    }

    /** 合并 MaLiLib 模组名与分类名作为展示分组标题。 */
    public static String buildDisplayCategory(String modName, String category) {
        String mod = safeTrim(modName);
        String cat = safeTrim(category);
        if (!mod.isEmpty() && !cat.isEmpty()) {
            if (mod.equalsIgnoreCase(cat)) {
                return mod;
            }
            return mod + " · " + cat;
        }
        if (!mod.isEmpty()) {
            return mod;
        }
        if (!cat.isEmpty()) {
            return cat;
        }
        return "MaLiLib";
    }

    private static String safeTrim(String s) {
        return s == null ? "" : s.trim();
    }
}
