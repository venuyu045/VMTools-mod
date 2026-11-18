package com.venus.tools;

import com.venus.tools.common.config.ToolsConfig;
import com.venus.tools.common.keybind.ToolsKeyMappings;
import com.venus.tools.escape.AutoEscapeManager;
import com.venus.tools.escape.HealthMonitorManager;
import com.venus.tools.waypoint.WaypointManager;
import com.venus.tools.waypoint.freeze.FreezeManager;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Venus Mc Tools 5.0 —— 客户端模组入口。
 *
 * <p>5.0 是一次三合一重构：把原 VMTools（路径点 / 传送 / 冻结 / 自动逃逸 / 血量监控）、
 * 原 VMFashion（GeckoLib 时装渲染 + 云端同步 + 衣柜）与原 VMPing（标点轮盘，
 * 实际来自 VMFashion 2.0 的内置版）合并为单一模组。
 *
 * <p><b>当前状态</b>：P4 阶段的过渡入口 —— 已接入路径点与逃逸子系统。
 * 时装（P5）与标点（P6）尚未接入；P7 会把本类重写为完整生命周期入口
 * （初始化 12 步 / 关闭 12 步）。
 *
 * <p>纯客户端模组（{@code environment: "client"}）：不注册任何服务端 entrypoint，
 * 也不向服务器发自定义载荷 —— 标点全部走 HTTP 中继，服务器装不装 mod 都能用。
 */
@Environment(EnvType.CLIENT)
public class ToolsClient implements ClientModInitializer {

    /** 模组 id；必须与 fabric.mod.json 的 {@code id} 一致。 */
    public static final String MOD_ID = "vmtools";

    /** 模组显示名。 */
    public static final String MOD_NAME = "Venus Mc Tools";

    /** 全模组共用日志器。 */
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private static ToolsClient instance;

    /** 模组版本（HTTP User-Agent / 诊断用），来自 fabric.mod.json 的 version 字段。 */
    private static String cachedVersion = "0.0.0";

    /** 主配置实例。 */
    private volatile ToolsConfig config;

    /** 路径点管理器。 */
    private WaypointManager waypointManager;

    /** 自动逃逸管理器。 */
    private AutoEscapeManager autoEscapeManager;

    /** 血量监控管理器。 */
    private HealthMonitorManager healthMonitorManager;

    /** 旧 mod 残留警告是否已发过（只提示一次，避免刷屏）。 */
    private boolean legacyWarningSent;

    public static ToolsClient getInstance() {
        return instance;
    }

    /** 模组版本（{@code fabric.mod.json} 里展开后的版本号）。 */
    public static String version() {
        return cachedVersion;
    }

    /**
     * 主配置实例。
     *
     * <p>初始化极早期（其它 mod 的 entrypoint / 单测）可能还没赋值，此时返回一个临时默认实例，
     * 而不是 {@code null} —— 让调用点不必到处判空，也避免"一个空指针让所有反馈消失"。
     */
    public ToolsConfig getConfig() {
        ToolsConfig current = config;
        if (current == null) {
            current = new ToolsConfig();
            config = current;
        }
        return current;
    }

    /**
     * 配置热更新时整体替换（{@code /vmtools config reload}）。
     *
     * <p>调用方负责在替换后通知各子系统重载（见 {@code fashion/config/ConfigReloader}）。
     */
    public void replaceConfig(ToolsConfig newConfig) {
        if (newConfig != null) {
            this.config = newConfig;
        }
    }

    /** 路径点管理器。 */
    public WaypointManager getWaypointManager() {
        return waypointManager;
    }

    /** 自动逃逸管理器。 */
    public AutoEscapeManager getAutoEscapeManager() {
        return autoEscapeManager;
    }

    /** 血量监控管理器。 */
    public HealthMonitorManager getHealthMonitorManager() {
        return healthMonitorManager;
    }

    @Override
    public void onInitializeClient() {
        instance = this;
        cachedVersion = FabricLoader.getInstance().getModContainer(MOD_ID)
                .map(container -> container.getMetadata().getVersion().getFriendlyString())
                .orElse("0.0.0");

        LOGGER.info("[{}] 正在初始化（v{}）...", MOD_NAME, cachedVersion);

        // ---- 1. 配置（缺失字段自动用默认值，兼容旧 config.json）----
        config = ToolsConfig.load();

        // ---- 2. 快捷键：一个 Category（vmtools:main）下挂 3 个键 ----
        ToolsKeyMappings.register();

        // ---- 3. 路径点 ----
        waypointManager = new WaypointManager();
        ToolsKeyMappings.setWaypointAction(() -> {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft != null && minecraft.gui.screen() == null) {
                minecraft.gui.setScreen(new com.venus.tools.waypoint.gui.WaypointScreen());
            }
        });

        // ---- 4. 冻结（传送时拦截移动包）----
        FreezeManager.getInstance().register();

        // ---- 5. 自动逃逸与血量监控 ----
        autoEscapeManager = AutoEscapeManager.getInstance();
        autoEscapeManager.register();
        healthMonitorManager = HealthMonitorManager.getInstance();
        healthMonitorManager.register();

        // ---- 6. 旧 mod 残留检测 ----
        warnIfLegacyModsPresent();

        LOGGER.info("[{}] 初始化完成（P4 阶段）：快捷键 {} / {} / {}",
                MOD_NAME,
                ToolsKeyMappings.waypointKeyName(),
                ToolsKeyMappings.wardrobeKeyName(),
                ToolsKeyMappings.pingKeyName());
    }

    /**
     * 检测旧版 mod 是否还装在同一实例里。
     *
     * <p>为什么必须检测：5.0 沿用了 {@code vmtools} 这个 mod id，但 VMFashion / VMPing 是
     * 另外两个 id。玩家升级时如果只丢进新 jar 而不删旧 jar，会出现：
     * <ul>
     *   <li>按键重复注册（{@code KeyMapping.Category.register} 对同一 ID 二次调用抛
     *       {@link IllegalArgumentException}）；</li>
     *   <li>HUD 元素画两遍（两个 mod 各注册一个 {@code pings} 元素）；</li>
     *   <li>mixin 注入两次。</li>
     * </ul>
     * 这些对普通玩家完全不可读。所以启动时主动检测并在聊天栏给红字提示。
     *
     * <p>不用 {@code fabric.mod.json} 的 {@code breaks} 字段：那会让 Fabric Loader
     * 直接拒绝启动，比"提示后继续"更糟（玩家可能只是想先看看新版）。
     */
    private void warnIfLegacyModsPresent() {
        if (legacyWarningSent) {
            return;
        }
        boolean fashion = FabricLoader.getInstance().isModLoaded("vmfashion");
        boolean ping = FabricLoader.getInstance().isModLoaded("vmping");
        if (!fashion && !ping) {
            return;
        }
        legacyWarningSent = true;
        String names = (fashion ? "VMFashion " : "") + (ping ? "VMPing" : "");
        LOGGER.warn("检测到旧版模组仍在运行：{}。它们的功能已并入 VMTools 5.0，"
                + "请删除 mods/ 目录下的旧 jar，否则会出现按键重复注册。", names.trim());
        // 用 literal 而不是 translatable：这段是给玩家的紧急提示，
        // 宁可中文硬编码也要保证在任何语言环境下都能看懂
        ChatUtilHolder.showLocal(Component.literal(
                "[VMTools] 检测到旧版 " + names.trim() + " 仍在运行。"
                        + "它们的功能已并入 VMTools 5.0，请删除 mods/ 目录下的旧 jar，"
                        + "否则会出现按键重复注册。"));
    }

    /**
     * 保存所有数据（{@code CLIENT_STOPPING} 时调用）。
     *
     * <p>P7 会扩成完整的 12 步关闭顺序（先停网络层 → 落盘 → 关线程 → 释放 GL）。
     * 当前只保存已接入的子系统。
     */
    public void saveAll() {
        LOGGER.info("[{}] 正在保存数据...", MOD_NAME);
        saveQuietly("配置", () -> {
            if (config != null) {
                config.save();
            }
        });
        saveQuietly("路径点", () -> {
            if (waypointManager != null) {
                waypointManager.save();
            }
        });
        LOGGER.info("[{}] 数据保存完成", MOD_NAME);
    }

    /** 每一步保存互相独立：某一项失败不能阻止其它项收尾。 */
    private static void saveQuietly(String name, Runnable action) {
        try {
            action.run();
        } catch (Throwable t) {
            LOGGER.error("保存{}失败（已忽略，继续其它项）", name, t);
        }
    }

    /**
     * 延迟取 {@code ChatUtil} 的持有类。
     *
     * <p>直接 import 会让本类在初始化早期就触碰 {@code ChatUtil} 的静态状态；
     * 用一个极小的内部类把引用推迟到真正需要时（且集中一处，便于后续替换）。
     */
    private static final class ChatUtilHolder {
        private ChatUtilHolder() {
        }

        static void showLocal(Component message) {
            try {
                com.venus.tools.common.util.ChatUtil.showLocalMessage(message);
            } catch (Throwable t) {
                LOGGER.warn("聊天栏提示失败: {}", t.toString());
            }
        }
    }
}
