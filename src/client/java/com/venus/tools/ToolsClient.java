package com.venus.tools;

import com.venus.tools.common.config.ToolsConfig;
import com.venus.tools.common.keybind.ToolsKeyMappings;
import com.venus.tools.common.sync.SettingsSyncService;
import com.venus.tools.markzone.MarkZoneRuntime;
import com.venus.tools.common.migrate.DataMigration;
import com.venus.tools.common.migrate.MigrationReport;
import com.venus.tools.common.util.ChatUtil;
import com.venus.tools.emote.EmoteService;
import com.venus.tools.escape.AutoEscapeManager;
import com.venus.tools.escape.HealthMonitorManager;
import com.venus.tools.fashion.command.FashionCommand;
import com.venus.tools.fashion.config.ConfigReloader;
import com.venus.tools.fashion.cosmetic.LoadoutStore;
import com.venus.tools.fashion.cosmetic.LocalLoadout;
import com.venus.tools.fashion.cosmetic.PackLoader;
import com.venus.tools.fashion.cosmetic.WardrobeCollection;
import com.venus.tools.fashion.gui.WardrobeScreen;
import com.venus.tools.fashion.ping.PingService;
import com.venus.tools.fashion.ping.core.PingAction;
import com.venus.tools.fashion.ping.core.PingPreviewState;
import com.venus.tools.fashion.ping.render.PingHighlightTracker;
import com.venus.tools.fashion.ping.render.WorldHighlightRenderer;
import com.venus.tools.fashion.render.CosmeticAssets;
import com.venus.tools.fashion.resource.ClientResourceReloader;
import com.venus.tools.fashion.resource.DefaultPackInstaller;
import com.venus.tools.fashion.sync.AssetSyncService;
import com.venus.tools.fashion.sync.SyncService;
import com.venus.tools.presence.PresenceService;
import com.venus.tools.tab.EnhancedTabOverlay;
import com.venus.tools.tab.TabInteractionState;
import com.venus.tools.waypoint.WaypointManager;
import com.venus.tools.waypoint.freeze.FreezeManager;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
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
 * <p>纯客户端模组（{@code environment: "client"}）：不注册任何服务端 entrypoint，
 * 也不向服务器发自定义载荷 —— 标点全部走 HTTP 中继，服务器装不装 mod 都能用。
 *
 * <h2>初始化顺序（12 步，顺序不可随意调整）</h2>
 * <ol>
 *   <li>读版本号；</li>
 *   <li><b>数据迁移必须最先</b>（早于任何 {@code load()}，否则 {@code load()} 会创建目录，
 *       让"目标存在则跳过"的幂等判断失效 —— 详见 {@code common.migrate.DataMigration}）；</li>
 *   <li>加载配置；</li>
 *   <li>注册快捷键；</li>
 *   <li>路径点（依赖配置）；</li>
 *   <li>冻结（依赖配置）；</li>
 *   <li>自动逃逸 + 血量监控（各自独立文件，构造函数读盘）；</li>
 *   <li>释放内置时装包 → 扫描时装包 → 读本地穿戴 → 读衣柜缓存；</li>
 *   <li>同步层 + 资产下发（配置了后端才真正启用）；</li>
 *   <li>标点（复用同步层的认证会话，必须在上一步之后）；</li>
 *   <li>注册命令 + 资源重载 + 快捷键动作；</li>
 *   <li>注册生命周期事件（进服 / 退服 / 每 tick / 退出）。</li>
 * </ol>
 *
 * <h2>关闭顺序（见 {@link #saveAll()}）</h2>
 * 先停会继续发请求 / 写盘的后台层 → 落盘 → 关 debounce 线程 → 释放 GL 资源。
 * 顺序反了会出现"退游戏时还在写半个包"或"GL 资源已释放但渲染线程还在用"。
 */
@Environment(EnvType.CLIENT)
public class ToolsClient implements ClientModInitializer {

    /** 模组 id；必须与 fabric.mod.json 的 {@code id} 一致。 */
    public static final String MOD_ID = "vmtools";

    /** 模组显示名。 */
    public static final String MOD_NAME = "Venus Mc Tools";

    /** 全模组共用日志器。 */
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private static volatile ToolsClient instance;

    /** 模组版本（HTTP User-Agent / 诊断用），来自 fabric.mod.json 的 version 字段。 */
    private static volatile String cachedVersion = "0.0.0";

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

    /** 数据迁移摘要（有迁移才非空；进世界后提示玩家一次）。 */
    private String migrationSummary;
    /** 迁移摘要是否已提示过。 */
    private boolean migrationNoticeSent;
    /** 首次进世界后延迟弹出新手教程的倒计时 tick（-1 = 未激活）。 */
    private int tutorialDelayTicks = -1;
    /** 当前会话是否已触发过一次新手教程（避免关闭后重复弹窗）。 */
    private boolean tutorialShownThisSession;

    public static ToolsClient getInstance() {
        return instance;
    }

    /** 模组版本（{@code fabric.mod.json} 里展开后的版本号）。 */
    public static String version() {
        return cachedVersion;
    }

    // ==================== 配置 ====================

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
     * 配置热更新时整体替换（{@code /vmtools fashion config reload}）。
     *
     * <p>调用方负责在替换后通知各子系统重载 —— 见 {@link ConfigReloader#reload()}。
     */
    public void replaceConfig(ToolsConfig newConfig) {
        if (newConfig != null) {
            this.config = newConfig;
        }
    }

    // ==================== 子系统访问器 ====================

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

    // ==================== 初始化 ====================

    @Override
    public void onInitializeClient() {
        instance = this;
        cachedVersion = FabricLoader.getInstance().getModContainer(MOD_ID)
                .map(container -> container.getMetadata().getVersion().getFriendlyString())
                .orElse("0.0.0");

        LOGGER.info("[{}] 正在初始化（v{}）...", MOD_NAME, cachedVersion);

        // ---- 步骤 2：数据迁移（必须最先，早于任何 load()）----
        // P8 会接上 DataMigration；当前阶段先留空占位，保证顺序语义正确
        migrateLegacyDataIfNeeded();

        // ---- 步骤 3：配置 ----
        config = ToolsConfig.load();

        // ---- 步骤 4：快捷键 ----
        ToolsKeyMappings.register();

        // ---- 步骤 5~7：路径点 / 冻结 / 逃逸 ----
        initWaypointAndEscape();

        // ---- 步骤 8~10：时装与标点 ----
        initFashionAndPing();

        // ---- 步骤 10.5：标记区（单机存储 + 合作房间服务）----
        MarkZoneRuntime.initialize();

        // ---- 步骤 11：命令 / 资源重载 / 快捷键动作 ----
        FashionCommand.register();
        ClientResourceReloader.register();
        registerKeyActions();

        // ---- 步骤 12：生命周期事件 ----
        registerLifecycleEvents();

        LOGGER.info("[{}] 初始化完成：快捷键 设置 {} / 路径点 {} / 末影箱 {} / 衣柜 {} / 生电 {} / 浮空放置 {} / 标点 {} / 表情 {}",
                MOD_NAME,
                ToolsKeyMappings.settingsKeyName(),
                ToolsKeyMappings.waypointKeyName(),
                ToolsKeyMappings.enderchestKeyName(),
                ToolsKeyMappings.wardrobeKeyName(),
                ToolsKeyMappings.technicalKeyName(),
                ToolsKeyMappings.airPlaceToggleKeyName(),
                ToolsKeyMappings.pingKeyName(),
                ToolsKeyMappings.emoteWheelKeyName());
    }

    /**
     * 步骤 2：旧数据目录迁移。
     *
     * <p><b>必须在 {@link ToolsConfig#load()} 之前调用</b>：{@code load()} 在配置不存在时
     * 会创建 {@code config/toolsmod/} 目录，而迁移的幂等判断依赖"目标文件是否存在"。
     * 目录被提前创建后，"目录存在就整体跳过"的策略会让所有数据都不搬。
     */
    private void migrateLegacyDataIfNeeded() {
        try {
            MigrationReport report = DataMigration.run();
            if (report.hasMigrated()) {
                migrationSummary = report.summary();
            }
            if (report.hasFailed()) {
                LOGGER.warn("[数据迁移] 有 {} 项失败，旧文件已保留在 config/ 下，可手动处理",
                        report.failedCount());
            }
        } catch (Throwable t) {
            // 迁移失败绝不能阻断启动：旧数据仍在原处，玩家手动处理即可
            LOGGER.error("数据迁移失败（已忽略，继续启动）", t);
        }
    }

    /** 步骤 5~7：路径点、冻结、自动逃逸、血量监控。 */
    private void initWaypointAndEscape() {
        waypointManager = new WaypointManager();
        FreezeManager.getInstance().register();
        autoEscapeManager = AutoEscapeManager.getInstance();
        autoEscapeManager.register();
        healthMonitorManager = HealthMonitorManager.getInstance();
        healthMonitorManager.register();
    }

    /** 步骤 8~10：时装（包加载 / 穿戴 / 同步）与标点。 */
    private void initFashionAndPing() {
        // 释放 jar 里的内置时装包到 config/toolsmod/packs/，并清掉旧版释放的示例包
        DefaultPackInstaller.installIfMissing();

        // 加载时装包
        PackLoader.LoadResult loadResult = PackLoader.reload();
        LOGGER.info("已加载 {} 个时装包，共 {} 件时装",
                loadResult.packs().size(), loadResult.cosmeticCount());
        for (String warning : loadResult.warnings()) {
            LOGGER.warn("时装包: {}", warning);
        }

        // 本地穿戴持久化：先读磁盘（重启不丢），随后进服时若云端有数据会覆盖它
        LoadoutStore.loadInto(LocalLoadout.getInstance());

        // 网站衣柜收藏的磁盘缓存：先读出来，界面第一次打开就能按收藏过滤
        WardrobeCollection.getInstance().loadFromDisk();

        // 同步层：配置了后端地址才启用；否则保持纯本地
        CosmeticAssets.invalidate();
        SyncService.getInstance().initialize(config);
        AssetSyncService.getInstance().initialize(config);

        // 标点：注册 HUD，认证复用上面的 SyncService 会话
        PingService.getInstance().initialize(config);

        // R10 设置多设备同步：复用时装 token，tick 内 3 秒防抖自动上传
        SettingsSyncService.getInstance().initialize(config);
        SettingsSyncService.getInstance().setTokenSupplier(() -> {
            var auth = SyncService.getInstance().auth();
            var session = auth == null ? null : auth.session();
            return session == null || session.expired() ? "" : session.token();
        });

        // Phase 3：玩家 Bot/AFK 状态拉取 + 表情托盘/中继
        PresenceService.getInstance().initialize(config);
        EmoteService.getInstance().initialize(config);
    }

    /** 步骤 11：把快捷键接到对应界面。 */
    private void registerKeyActions() {
        ToolsKeyMappings.setSettingsAction(() -> {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft != null && minecraft.gui.screen() == null) {
                minecraft.gui.setScreen(new com.venus.tools.common.gui.UnifiedConfigScreen(null));
            }
        });
        ToolsKeyMappings.setKeymapMemoryAction(() -> {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft != null && minecraft.gui.screen() == null) {
                minecraft.gui.setScreen(new com.venus.tools.common.gui.KeymapMemoryScreen(null));
            }
        });
        ToolsKeyMappings.setHomeAction(() -> {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft != null && minecraft.gui.screen() == null) {
                minecraft.gui.setScreen(new com.venus.tools.home.gui.GameBarHomeScreen(null));
            }
        });
        ToolsKeyMappings.setWaypointAction(() -> {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft != null && minecraft.gui.screen() == null) {
                if (config != null && config.getCommon().isOpenHomeByDefault()) {
                    minecraft.gui.setScreen(new com.venus.tools.home.gui.GameBarHomeScreen(null));
                } else {
                    minecraft.gui.setScreen(new com.venus.tools.waypoint.gui.WaypointScreen());
                }
            }
        });
        ToolsKeyMappings.setEnderchestAction(() -> {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft != null && minecraft.gui.screen() == null) {
                if (minecraft.player == null || minecraft.getConnection() == null) {
                    com.venus.tools.common.gui.component.ToastWidget.showError("未进入游戏世界");
                    return;
                }
                LOGGER.info("触发末影箱快捷键（{}）", ToolsKeyMappings.enderchestKeyName());
                if (!com.venus.tools.waypoint.TeleportService.sendEnderchestCommand()) {
                    minecraft.player.sendOverlayMessage(Component.literal("[VMTools] 末影箱命令冷却中"));
                }
            }
        });
        ToolsKeyMappings.setWardrobeAction(() -> {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft != null && minecraft.gui.screen() == null) {
                WardrobeScreen.open();
            }
        });
        ToolsKeyMappings.setTechnicalAction(com.venus.tools.technical.TechnicalAssistService::openScreen);
        ToolsKeyMappings.setAirPlaceToggleAction(com.venus.tools.technical.TechnicalAssistService::toggleAirPlace);
        ToolsKeyMappings.setBlockSearchAction(com.venus.tools.blocksearch.BlockSearchService::openScreen);
        ToolsKeyMappings.setContainerDebugAction(com.venus.tools.containerdebug.ContainerDebugService::openScreen);
        ToolsKeyMappings.setContainerDebugToggleAction(com.venus.tools.containerdebug.ContainerDebugService::toggleAtCrosshair);
        ToolsKeyMappings.setContainerDebugPos1Action(com.venus.tools.containerdebug.ContainerDebugService::setPos1Shortcut);
        ToolsKeyMappings.setContainerDebugPos2Action(com.venus.tools.containerdebug.ContainerDebugService::setPos2Shortcut);
        ToolsKeyMappings.setWarehouseSearchAction(() ->
                com.venus.tools.warehouse.gui.WarehouseSearchScreen.open(null));
        ToolsKeyMappings.setMarkZoneAction(() -> com.venus.tools.markzone.gui.MarkZoneScreen.open(null));
        ToolsKeyMappings.setPingAction(() -> {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft != null && minecraft.gui.screen() == null && minecraft.player != null
                    && config != null && config.getPing().isEnabled()) {
                PingAction.pingAtCrosshair();
            }
        });
        ToolsKeyMappings.setPingTickHandler(PingPreviewState::tick);
        ToolsKeyMappings.setEmoteWheelAction(() -> EmoteService.getInstance().openWheel());
    }

    /** 步骤 12：进服 / 退服 / 每 tick / 退出。 */
    private void registerLifecycleEvents() {
        // 进服：同步层认证（内部会转发 AssetSyncService.onJoin，不重复调用）+ 标点/状态/表情启动
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
            runQuietly("进服同步", () -> SyncService.getInstance().onJoin());
            runQuietly("进服标点", () -> PingService.getInstance().onJoin());
            runQuietly("进服玩家状态", () -> PresenceService.getInstance().onJoin());
            runQuietly("进服表情", () -> EmoteService.getInstance().onJoin());
            runQuietly("进服标记区", MarkZoneRuntime::onJoin);
            runQuietly("进服检查更新", () -> com.venus.tools.common.update.ModUpdateChecker.getInstance().checkOnJoin());
            runQuietly("进服重置逃逸状态", () -> {
                if (autoEscapeManager != null) {
                    autoEscapeManager.resetTriggerState();
                }
                if (healthMonitorManager != null) {
                    healthMonitorManager.resetTriggerState();
                }
            });
            if (!tutorialShownThisSession && config != null && config.getCommon().shouldShowTutorial()) {
                tutorialDelayTicks = 20;
            }
        });

        // 退服：清缓存 + 重置逃逸与 Tab 交互状态
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            tutorialDelayTicks = -1;
            runQuietly("退服同步", () -> SyncService.getInstance().onDisconnect());
            runQuietly("退服资产下发", () -> AssetSyncService.getInstance().onDisconnect());
            runQuietly("退服标点", () -> PingService.getInstance().onDisconnect());
            runQuietly("退服玩家状态", () -> PresenceService.getInstance().onDisconnect());
            runQuietly("退服表情", () -> EmoteService.getInstance().onDisconnect());
            runQuietly("退服标记区", MarkZoneRuntime::onDisconnect);
            runQuietly("重置 Tab 交互", TabInteractionState::onDisconnect);
            runQuietly("清空 Tab 缓存", EnhancedTabOverlay::invalidateCaches);
            runQuietly("重置冻结状态", () -> com.venus.tools.waypoint.freeze.FreezeManager.getInstance().deactivate());
            runQuietly("清空标点渲染缓存", com.venus.tools.fashion.ping.render.PingRenderer::invalidateCaches);
            runQuietly("清空 3D 高亮缓存", () -> {
                PingHighlightTracker.invalidate();
                WorldHighlightRenderer.invalidate();
                com.venus.tools.blocksearch.BlockSearchService.onDisconnect();
                com.venus.tools.containerdebug.ContainerDebugService.onDisconnect();
                com.venus.tools.warehouse.WarehouseHighlightStore.getInstance().clear();
                com.venus.tools.warehouse.WarehouseContainerReporter.reset();
            });
            // triggered 为 true 时不会再次触发，不重置会让切服后逃逸功能一直失效
            runQuietly("重置逃逸状态", () -> {
                com.venus.tools.waypoint.gui.WaypointScreen.cancelPendingConfirm();
                if (autoEscapeManager != null) {
                    autoEscapeManager.resetTriggerState();
                }
                if (healthMonitorManager != null) {
                    healthMonitorManager.resetTriggerState();
                }
            });
        });

        // 每 tick：各子系统的周期任务
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            runQuietly("同步 tick", () -> SyncService.getInstance().tick());
            runQuietly("资产下发 tick", () -> AssetSyncService.getInstance().tick());
            runQuietly("标点 tick", () -> PingService.getInstance().tick());
            runQuietly("设置同步 tick", () -> SettingsSyncService.getInstance().tick());
            runQuietly("标记区 tick", MarkZoneRuntime::tick);
            runQuietly("玩家状态 tick", () -> PresenceService.getInstance().tick());
            runQuietly("表情 tick", () -> EmoteService.getInstance().tick());
            runQuietly("Tab 交互 tick", () -> TabInteractionState.tick(client));
            runQuietly("方块透视扫描 tick", () -> com.venus.tools.blocksearch.BlockSearchService.tick(client));
            runQuietly("容器调试扫描 tick", () -> com.venus.tools.containerdebug.ContainerDebugService.tick(client));
            runQuietly("更新提示 tick", () -> com.venus.tools.common.update.ModUpdateChecker.getInstance().tick(client));
            // 旧 mod 残留检测 / 迁移结果提示放在 tick 里：
            // 进世界后玩家才看得到聊天栏，且只提示一次
            if (client.player != null) {
                if (!legacyWarningSent) {
                    warnIfLegacyModsPresent();
                }
                if (!migrationNoticeSent && migrationSummary != null) {
                    migrationNoticeSent = true;
                    runQuietly("迁移结果提示", () -> ChatUtil.showLocalMessage(
                            Component.literal(migrationSummary + "（旧文件已保留在 config/ 下）")));
                }
                if (tutorialDelayTicks >= 0 && !tutorialShownThisSession
                        && client.level != null && client.gui.screen() == null && !client.isPaused()) {
                    if (tutorialDelayTicks > 0) {
                        tutorialDelayTicks--;
                    } else {
                        tutorialDelayTicks = -1;
                        tutorialShownThisSession = true;
                        if (config != null && config.getCommon().shouldShowTutorial()) {
                            runQuietly("弹出新手分步教程", com.venus.tools.common.gui.TutorialScreen::openFirstTime);
                        }
                    }
                }
            }
        });

        // 退出游戏：保存所有数据
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> saveAll());
    }

    // ==================== 旧 mod 残留检测 ====================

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
     * 这些对普通玩家完全不可读。所以启动后主动检测并在聊天栏给红字提示。
     *
     * <p>不用 {@code fabric.mod.json} 的 {@code breaks} 字段：那会让 Fabric Loader
     * 直接拒绝启动，比"提示后继续"更糟（玩家可能只是想先看看新版）。
     */
    private void warnIfLegacyModsPresent() {
        if (legacyWarningSent) {
            return;
        }
        boolean fashion = isModLoadedQuietly("vmfashion");
        boolean ping = isModLoadedQuietly("vmping");
        if (!fashion && !ping) {
            return;
        }
        legacyWarningSent = true;
        StringBuilder names = new StringBuilder();
        if (fashion) {
            names.append("VMFashion");
        }
        if (ping) {
            if (names.length() > 0) {
                names.append(" / ");
            }
            names.append("VMPing");
        }
        String nameText = names.toString();
        LOGGER.warn("检测到旧版模组仍在运行：{}。它们的功能已并入 VMTools 5.0，"
                + "请删除 mods/ 目录下的旧 jar，否则会出现按键重复注册。", nameText);
        // 用 literal 而不是 translatable：这是紧急提示，宁可中文硬编码也要保证看懂
        runQuietly("旧 mod 警告", () -> ChatUtil.showLocalMessage(Component.literal(
                "[VMTools] 检测到旧版 " + nameText + " 仍在运行。"
                        + "它们的功能已并入 VMTools 5.0，请删除 mods/ 目录下的旧 jar，"
                        + "否则会出现按键重复注册。")));
    }

    /** {@code isModLoaded} 包一层：FabricLoader 异常不该影响启动。 */
    private static boolean isModLoadedQuietly(String modId) {
        try {
            return FabricLoader.getInstance().isModLoaded(modId);
        } catch (Throwable t) {
            return false;
        }
    }

    // ==================== 关闭 ====================

    /**
     * 保存所有数据 + 释放后台资源（{@code CLIENT_STOPPING}）。
     *
     * <p>顺序：先停掉会继续发请求 / 写盘的后台层 → 落盘 → 关闭 debounce 线程 → 释放 GL 资源。
     * 旧实现只保存配置与穿戴：HttpClient、4 个 worker、saver 调度线程、PingApi 的
     * delayedExecutor、已注册的 DynamicTexture 都没有显式释放路径（虽都是 daemon，
     * 进程退出即回收，但退出瞬间仍可能在写半个包或打 "HttpClient was not closed" 警告）。
     */
    public void saveAll() {
        LOGGER.info("[{}] 正在保存数据...", MOD_NAME);

        // 1) 先停后台网络层（它们还会继续发请求 / 写盘）
        runQuietly("关闭标点子系统", () -> PingService.getInstance().shutdown());
        runQuietly("关闭表情子系统", () -> EmoteService.getInstance().shutdown());
        runQuietly("关闭玩家状态子系统", () -> PresenceService.getInstance().shutdown());
        runQuietly("关闭时装同步层", () -> SyncService.getInstance().shutdown());
        runQuietly("关闭时装包自动下发", () -> AssetSyncService.getInstance().shutdown());
        runQuietly("关闭仓库搜索客户端", () -> com.venus.tools.warehouse.WarehouseSearchClient.getInstance().close());
        runQuietly("关闭容器调试同步客户端", () -> com.venus.tools.containerdebug.ContainerDebugSyncClient.getInstance().shutdown());
        runQuietly("关闭更新检查客户端", () -> com.venus.tools.common.update.ModUpdateChecker.getInstance().close());
        runQuietly("关闭设置同步", () -> SettingsSyncService.getInstance().shutdown());

        // 2) 落盘
        runQuietly("保存配置", () -> {
            if (config != null) {
                config.save();
            }
        });
        runQuietly("保存路径点", () -> {
            if (waypointManager != null) {
                waypointManager.save();
            }
        });
        runQuietly("保存标记区", MarkZoneRuntime::saveAll);
        // 必须在 LoadoutStore.shutdown() 之前，别丢 debounce 中的变更
        runQuietly("保存本地穿戴", LoadoutStore::saveNow);
        runQuietly("保存容器调试进度", com.venus.tools.containerdebug.ContainerDebugService::saveNow);
        runQuietly("保存衣柜收藏", () -> WardrobeCollection.getInstance().saveNow());

        // 3) 关 debounce 线程
        runQuietly("关闭穿戴 debounce", LoadoutStore::shutdown);

        // 4) 释放 GL 资源（贴图）
        runQuietly("释放时装渲染缓存", CosmeticAssets::invalidate);

        LOGGER.info("[{}] 数据保存完成", MOD_NAME);
    }

    /** 退出路径上的每个动作互相独立：某一层失败不能阻止其它层收尾。 */
    private static void runQuietly(String name, Runnable action) {
        try {
            action.run();
        } catch (Throwable t) {
            LOGGER.debug("{}失败（忽略）: {}", name, t.toString());
        }
    }
}
