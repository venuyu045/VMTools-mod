package com.venus.tools;

import com.venus.tools.common.config.ToolsConfig;
import com.venus.tools.common.keybind.ToolsKeyMappings;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Venus Mc Tools 5.0 —— 客户端模组入口。
 *
 * <p>5.0 是一次三合一重构：把原 VMTools（路径点 / 传送 / 冻结 / 自动逃逸 / 血量监控）、
 * 原 VMFashion（GeckoLib 时装渲染 + 云端同步 + 衣柜）与原 VMPing（标点轮盘，
 * 实际来自 VMFashion 2.0 的内置版）合并为单一模组。
 *
 * <p><b>当前状态</b>：P3 阶段的过渡入口，已持有配置实例，供公共层调用。
 * 后续阶段逐步接入各子系统，P7 会被重写为完整生命周期入口（初始化 12 步 / 关闭 12 步）。
 *
 * <p>纯客户端模组（{@code environment: "client"}）：不注册任何服务端 entrypoint，
 * 也不向服务器发自定义载荷 —— 标点全部走 HTTP 中继，服务器装不装 mod 都能用。
 */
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

    /** 主配置实例（P7 会在此之上接入各子系统）。 */
    private volatile ToolsConfig config;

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

    @Override
    public void onInitializeClient() {
        instance = this;
        cachedVersion = FabricLoader.getInstance().getModContainer(MOD_ID)
                .map(container -> container.getMetadata().getVersion().getFriendlyString())
                .orElse("0.0.0");

        LOGGER.info("[{}] 正在初始化（v{}）...", MOD_NAME, cachedVersion);

        // 配置（缺失字段自动用默认值，兼容旧 config.json）
        config = ToolsConfig.load();

        // 快捷键：一个 Category（vmtools:main）下挂 3 个键
        ToolsKeyMappings.register();

        LOGGER.info("[{}] 公共层初始化完成（P3 阶段）：快捷键 {} / {} / {}",
                MOD_NAME,
                ToolsKeyMappings.waypointKeyName(),
                ToolsKeyMappings.wardrobeKeyName(),
                ToolsKeyMappings.pingKeyName());
    }
}
