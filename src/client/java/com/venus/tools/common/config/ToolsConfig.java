package com.venus.tools.common.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.venus.tools.ToolsClient;
import com.venus.tools.common.path.ToolsPaths;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * 模组主配置 —— <b>单一文件 + 四个嵌套区块</b>。
 *
 * <p>落盘位置：{@code config/toolsmod/config.json}
 *
 * <pre>{@code
 * {
 *   "common":   { ... },   // UI 缩放 / 动画 / Toast（原三份 ToolsConfig 的重复部分）
 *   "waypoint": { ... },   // 路径点与传送（原 config/vmtools.json）
 *   "fashion":  { ... },   // 时装与云端同步（原 config/vmfashion/config.json 主体）
 *   "ping":     { ... }    // 标点（原 config/vmfashion/config.json 的 ping 子对象）
 * }
 * }</pre>
 *
 * <p><b>为什么是单一文件而不是四个文件</b>：可读性（玩家一眼看到全部设置）、
 * 迁移复杂度（一次迁移而不是四次）、原子性（一次写入要么全成要么全不成）、
 * 体积（这点配置量不值得四次 IO）。唯一例外是自动逃逸 / 血量监控 —— 它们的 Manager
 * 在构造函数里读盘，并进来会形成"主配置必须先加载才能构造 Manager"的顺序耦合，
 * 所以保持独立文件（见 {@link ToolsPaths#autoEscapeConfig()}）。
 *
 * <p><b>三条迁移铁律</b>（由 {@code common.migrate.DataMigration} 执行）：
 * <ol>
 *   <li>新配置已存在 → <b>一个字段都不写</b>（玩家可能已在新界面改过值）；</li>
 *   <li>旧文件永不删除（迁移是单向的，保留回退可能）；</li>
 *   <li>迁移失败不写盘、不阻断启动。</li>
 * </ol>
 */
public final class ToolsConfig {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    // ==================== 四个区块 ====================

    /** 通用界面配置。 */
    private CommonSettings common = new CommonSettings();

    /** 路径点与传送配置。 */
    private WaypointSettings waypoint = new WaypointSettings();

    /** 时装与云端同步配置。 */
    private FashionSettings fashion = new FashionSettings();

    /** 标点配置。 */
    private PingSettings ping = new PingSettings();

    /** 内置快捷键绑定配置。 */
    private KeybindSettings keybinds = new KeybindSettings();

    /** 生电辅助配置。 */
    private TechnicalSettings technical = new TechnicalSettings();

    /** 颜色配置（R11：全部渲染 / 标注模块的颜色覆盖；缺省 null = 内置默认色）。 */
    private ColorSettings colors = new ColorSettings();

    /** 新建默认配置时把颜色缓存也回到默认值（避免上一个配置对象的缓存残留）。 */
    public ToolsConfig() {
        getColors().refreshCache();
    }

    // ==================== 加载 ====================

    /**
     * 从磁盘加载配置。
     *
     * <p>兼容性：
     * <ul>
     *   <li>文件不存在 → 返回全默认值；</li>
     *   <li>文件是空内容 / {@code null} → 返回全默认值（Gson 会返回 null，必须兜住，否则后续 NPE）；</li>
     *   <li>JSON 语法错误 → 记日志 + 备份坏文件 + 返回全默认值（<b>不能让客户端崩在初始化阶段</b>）；</li>
     *   <li>缺字段 → Gson 用字段初始值，天然向后兼容。</li>
     * </ul>
     */
    public static ToolsConfig load() {
        Path file = ToolsPaths.configFile();
        if (!Files.exists(file)) {
            // 没有新配置文件：尝试把旧配置的字段合并进来（铁律 1 由 merger 自己判断）
            ToolsConfig migrated = loadFromLegacy();
            if (migrated != null) {
                return migrated;
            }
            return new ToolsConfig();
        }
        try {
            String json = Files.readString(file);
            ToolsConfig config = GSON.fromJson(json, ToolsConfig.class);
            if (config == null) {
                ToolsClient.LOGGER.warn("配置文件内容为空，使用默认配置");
                return new ToolsConfig();
            }
            config.sanitize();
            ToolsClient.LOGGER.info("配置文件已加载：{}", file);
            return config;
        } catch (Exception e) {
            // 手改坏的 JSON 抛 JsonSyntaxException（RuntimeException），必须一并兜住
            ToolsClient.LOGGER.error("加载配置文件失败，使用默认配置", e);
            backupBrokenFile(file);
            return new ToolsConfig();
        }
    }

    /** 把坏掉的配置文件改名备份，避免下次启动继续读到它，也不丢玩家原始内容。 */
    private static void backupBrokenFile(Path file) {
        try {
            Path backup = file.resolveSibling(file.getFileName() + ".broken");
            Files.move(file, backup, StandardCopyOption.REPLACE_EXISTING);
            ToolsClient.LOGGER.warn("已把损坏的配置文件备份到 {}", backup);
        } catch (IOException io) {
            ToolsClient.LOGGER.warn("备份损坏的配置文件失败: {}", io.toString());
        }
    }

    /**
     * 尝试从旧配置合并出一份新配置。
     *
     * <p>流程：把 {@link ToolsConfig} 的默认值序列化成 {@code JsonObject} →
     * 交给 {@link LegacyConfigMerger} 把旧字段搬进来 → 反序列化回对象。
     *
     * <p>为什么要走 JSON 中转而不是直接 set：旧字段名与新字段名并非一一对应
     * （旧的 {@code uiScale} 在新结构里属于 {@code common} 区块），用 JSON 做中间表示
     * 可以让"搬字段"这件事完全由合并器控制，本类不必知道旧格式长什么样。
     *
     * @return 合并成功返回新配置；没有旧配置或合并失败返回 {@code null}
     */
    private static ToolsConfig loadFromLegacy() {
        try {
            com.google.gson.JsonObject fresh = GSON.toJsonTree(new ToolsConfig()).getAsJsonObject();
            boolean merged = com.venus.tools.common.migrate.LegacyConfigMerger.mergeInto(fresh);
            if (!merged) {
                return null;
            }
            ToolsConfig config = GSON.fromJson(fresh, ToolsConfig.class);
            if (config == null) {
                return null;
            }
            config.sanitize();
            ToolsClient.LOGGER.info("已从旧配置迁移出新的 config.json");
            return config;
        } catch (Throwable t) {
            ToolsClient.LOGGER.warn("合并旧配置失败，使用默认配置: {}", t.toString());
            return null;
        }
    }

    // ==================== 保存 ====================

    /**
     * 保存配置到磁盘。
     *
     * <p><b>原子写</b>：先写 {@code .tmp} 再 {@code ATOMIC_MOVE}。直接覆盖写有两个风险：
     * 写入过程中崩溃会留下半个文件；写失败时原文件已经被截断。原子写保证"要么是新内容，
     * 要么还是旧内容"，不会两头空。
     *
     * <p>（这是从原 VMPing 抄过来的健壮性改进 —— 原 VMFashion 的保存是非原子写。）
     */
    public synchronized void save() {
        Path file = ToolsPaths.configFile();
        Path tmp = null;
        try {
            Path parent = file.getParent();
            if (parent == null) {
                parent = file.toAbsolutePath().getParent();
            }
            Files.createDirectories(parent);
            tmp = Files.createTempFile(parent, "config-", ".tmp");
            // 落盘时把结构版本写成当前值，避免下次启动重复走迁移分支
            getFashion().markCurrentVersion();
            Files.writeString(tmp, GSON.toJson(this));
            try {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException atomicUnsupported) {
                // 某些文件系统不支持原子移动，退化为普通替换
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
            }
            tmp = null;
        } catch (IOException e) {
            ToolsClient.LOGGER.error("保存配置文件失败", e);
        } finally {
            if (tmp != null) {
                try {
                    Files.deleteIfExists(tmp);
                } catch (IOException ignored) {
                    // 清理临时文件失败不影响主流程
                }
            }
        }
    }

    // ==================== 收敛越界值 ====================

    /** 把从文件读入的数值全部收敛到安全范围（Gson 反序列化会绕过 setter 的 clamp）。 */
    private void sanitize() {
        if (common == null) {
            common = new CommonSettings();
        }
        if (waypoint == null) {
            waypoint = new WaypointSettings();
        }
        if (fashion == null) {
            fashion = new FashionSettings();
        }
        if (ping == null) {
            ping = new PingSettings();
        }
        if (keybinds == null) {
            keybinds = new KeybindSettings();
        }
        if (technical == null) {
            technical = new TechnicalSettings();
        }
        if (colors == null) {
            colors = new ColorSettings();
        }
        common.sanitize();
        waypoint.sanitize();
        fashion.sanitize();
        ping.sanitize();
        keybinds.sanitize();
        technical.sanitize();
        colors.refreshCache();
    }

    // ==================== 区块访问器（永不返回 null） ====================

    /** 通用界面配置。 */
    public CommonSettings getCommon() {
        if (common == null) {
            common = new CommonSettings();
        }
        return common;
    }

    /** 路径点与传送配置。 */
    public WaypointSettings getWaypoint() {
        if (waypoint == null) {
            waypoint = new WaypointSettings();
        }
        return waypoint;
    }

    /** 时装与云端同步配置。 */
    public FashionSettings getFashion() {
        if (fashion == null) {
            fashion = new FashionSettings();
        }
        return fashion;
    }

    /** 标点配置。 */
    public PingSettings getPing() {
        if (ping == null) {
            ping = new PingSettings();
        }
        return ping;
    }

    /** 内置快捷键绑定配置。 */
    public KeybindSettings getKeybinds() {
        if (keybinds == null) {
            keybinds = new KeybindSettings();
        }
        return keybinds;
    }

    /** 生电辅助配置。 */
    public TechnicalSettings getTechnical() {
        if (technical == null) {
            technical = new TechnicalSettings();
        }
        return technical;
    }

    /** 颜色配置（R11）。 */
    public ColorSettings getColors() {
        if (colors == null) {
            colors = new ColorSettings();
        }
        return colors;
    }

    // ==================== 区块替换（GUI「恢复默认」用） ====================

    public void setCommon(CommonSettings common) {
        this.common = common == null ? new CommonSettings() : common;
    }

    public void setWaypoint(WaypointSettings waypoint) {
        this.waypoint = waypoint == null ? new WaypointSettings() : waypoint;
    }

    public void setFashion(FashionSettings fashion) {
        this.fashion = fashion == null ? new FashionSettings() : fashion;
    }

    public void setPing(PingSettings ping) {
        this.ping = ping == null ? new PingSettings() : ping;
    }

    public void setKeybinds(KeybindSettings keybinds) {
        this.keybinds = keybinds == null ? new KeybindSettings() : keybinds;
    }

    public void setTechnical(TechnicalSettings technical) {
        this.technical = technical == null ? new TechnicalSettings() : technical;
    }

    public void setColors(ColorSettings colors) {
        this.colors = colors == null ? new ColorSettings() : colors;
    }

    // ==================== 便捷委托（旧调用点兼容） ====================

    /*
     * 合并前 VMTools 的 ModConfig 是一个扁平类，GUI 里直接 config.isFreezeEnabled() 这样调用。
     * 拆成区块后如果让所有调用点改成 config.getWaypoint().isFreezeEnabled()，
     * 要改 20 多处且容易漏。这里加一层委托：旧调用点零改动，新代码仍推荐走区块访问器。
     */

    /** 委托到 {@link WaypointSettings#isAutoConfirmTeleport()}。 */
    public boolean isAutoConfirmTeleport() {
        return getWaypoint().isAutoConfirmTeleport();
    }

    /** 委托到 {@link WaypointSettings#setAutoConfirmTeleport(boolean)}。 */
    public void setAutoConfirmTeleport(boolean value) {
        getWaypoint().setAutoConfirmTeleport(value);
    }

    /** 委托到 {@link WaypointSettings#getConfirmCommand()}。 */
    public String getConfirmCommand() {
        return getWaypoint().getConfirmCommand();
    }

    /** 委托到 {@link WaypointSettings#setConfirmCommand(String)}。 */
    public void setConfirmCommand(String value) {
        getWaypoint().setConfirmCommand(value);
    }

    /** 委托到 {@link WaypointSettings#getConfirmDelay()}。 */
    public int getConfirmDelay() {
        return getWaypoint().getConfirmDelay();
    }

    /** 委托到 {@link WaypointSettings#setConfirmDelay(int)}。 */
    public void setConfirmDelay(int value) {
        getWaypoint().setConfirmDelay(value);
    }

    /** 委托到 {@link WaypointSettings#isFreezeEnabled()}。 */
    public boolean isFreezeEnabled() {
        return getWaypoint().isFreezeEnabled();
    }

    /** 委托到 {@link WaypointSettings#setFreezeEnabled(boolean)}。 */
    public void setFreezeEnabled(boolean value) {
        getWaypoint().setFreezeEnabled(value);
    }

    /** 委托到 {@link CommonSettings#getUiScale()}。 */
    public float getUiScale() {
        return getCommon().getUiScale();
    }

    /** 委托到 {@link CommonSettings#setUiScale(float)}。 */
    public void setUiScale(float value) {
        getCommon().setUiScale(value);
    }

    /** 委托到 {@link CommonSettings#getAnimationDuration()}。 */
    public int getAnimationDuration() {
        return getCommon().getAnimationDuration();
    }

    /** 委托到 {@link CommonSettings#setAnimationDuration(int)}。 */
    public void setAnimationDuration(int value) {
        getCommon().setAnimationDuration(value);
    }

    /** 委托到 {@link CommonSettings#getUiTheme()}。 */
    public UiTheme getUiTheme() {
        return getCommon().getUiTheme();
    }

    /** 委托到 {@link CommonSettings#setUiTheme(UiTheme)}。 */
    public void setUiTheme(UiTheme theme) {
        getCommon().setUiTheme(theme);
    }

    // ==================== 时装配置委托（旧调用点兼容） ====================

    /** 委托到 {@link FashionSettings#isEnabled()}。 */
    public boolean isEnabled() {
        return getFashion().isEnabled();
    }

    /** 委托到 {@link FashionSettings#setEnabled(boolean)}。 */
    public void setEnabled(boolean value) {
        getFashion().setEnabled(value);
    }

    /** 委托到 {@link FashionSettings#isRenderOtherPlayers()}。 */
    public boolean isRenderOtherPlayers() {
        return getFashion().isRenderOtherPlayers();
    }

    /** 委托到 {@link FashionSettings#setRenderOtherPlayers(boolean)}。 */
    public void setRenderOtherPlayers(boolean value) {
        getFashion().setRenderOtherPlayers(value);
    }

    /** 委托到 {@link FashionSettings#getRenderDistance()}。 */
    public double getRenderDistance() {
        return getFashion().getRenderDistance();
    }

    /** 委托到 {@link FashionSettings#setRenderDistance(double)}。 */
    public void setRenderDistance(double value) {
        getFashion().setRenderDistance(value);
    }

    /** 委托到 {@link FashionSettings#getScale()}。 */
    public float getScale() {
        return getFashion().getScale();
    }

    /** 委托到 {@link FashionSettings#setScale(float)}。 */
    public void setScale(float value) {
        getFashion().setScale(value);
    }

    /** 委托到 {@link FashionSettings#getApiBaseUrl()}。 */
    public String getApiBaseUrl() {
        return getFashion().getApiBaseUrl();
    }

    /** 委托到 {@link FashionSettings#setApiBaseUrl(String)}。 */
    public void setApiBaseUrl(String value) {
        getFashion().setApiBaseUrl(value);
    }

    /** 委托到 {@link FashionSettings#isSyncEnabled()}。 */
    public boolean isSyncEnabled() {
        return getFashion().isSyncEnabled();
    }

    /** 委托到 {@link FashionSettings#setSyncEnabled(boolean)}。 */
    public void setSyncEnabled(boolean value) {
        getFashion().setSyncEnabled(value);
    }

    /** 委托到 {@link FashionSettings#getAuthServer()}。 */
    public String getAuthServer() {
        return getFashion().getAuthServer();
    }

    /** 委托到 {@link FashionSettings#setAuthServer(String)}。 */
    public void setAuthServer(String value) {
        getFashion().setAuthServer(value);
    }

    /** 委托到 {@link FashionSettings#getRefreshIntervalSeconds()}。 */
    public int getRefreshIntervalSeconds() {
        return getFashion().getRefreshIntervalSeconds();
    }

    /** 委托到 {@link FashionSettings#setRefreshIntervalSeconds(int)}。 */
    public void setRefreshIntervalSeconds(int value) {
        getFashion().setRefreshIntervalSeconds(value);
    }

    /** 委托到 {@link FashionSettings#isWardrobeFilterEnabled()}。 */
    public boolean isWardrobeFilterEnabled() {
        return getFashion().isWardrobeFilterEnabled();
    }

    /** 委托到 {@link FashionSettings#setWardrobeFilterEnabled(boolean)}。 */
    public void setWardrobeFilterEnabled(boolean value) {
        getFashion().setWardrobeFilterEnabled(value);
    }

    /** 委托到 {@link FashionSettings#isDownloadServerPacks()}。 */
    public boolean isDownloadServerPacks() {
        return getFashion().isDownloadServerPacks();
    }

    /** 委托到 {@link FashionSettings#setDownloadServerPacks(boolean)}。 */
    public void setDownloadServerPacks(boolean value) {
        getFashion().setDownloadServerPacks(value);
    }

    /** 委托到 {@link FashionSettings#getMaxPackCacheMb()}。 */
    public int getMaxPackCacheMb() {
        return getFashion().getMaxPackCacheMb();
    }

    /** 委托到 {@link FashionSettings#setMaxPackCacheMb(int)}。 */
    public void setMaxPackCacheMb(int value) {
        getFashion().setMaxPackCacheMb(value);
    }

    /** 委托到 {@link FashionSettings#canSync()}。 */
    public boolean canSync() {
        return getFashion().canSync();
    }

    /** 委托到 {@link FashionSettings#isLocalOnly()}。 */
    public boolean isLocalOnly() {
        return getFashion().isLocalOnly();
    }

    /** 委托到 {@link CommonSettings#isToastEnabled()}。 */
    public boolean isToastEnabled() {
        return getCommon().isToastEnabled();
    }

    /** 委托到 {@link CommonSettings#setToastEnabled(boolean)}。 */
    public void setToastEnabled(boolean value) {
        getCommon().setToastEnabled(value);
    }
}
