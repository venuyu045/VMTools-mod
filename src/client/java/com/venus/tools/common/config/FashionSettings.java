package com.venus.tools.common.config;

/**
 * 时装与云端同步配置区块（原 VMFashion 的 {@code config/vmfashion/config.json} 主体）。
 *
 * <p>序列化在主配置 {@code config/toolsmod/config.json} 的 {@code "fashion"} 对象下。
 *
 * <p>字段与旧版一一对应（Gson 字段名保持不变，所以旧 config.json 可以直接迁移）：
 * <ul>
 *   <li>渲染：{@code enabled} / {@code renderOtherPlayers} / {@code renderDistance} / {@code scale}</li>
 *   <li>同步：{@code apiBaseUrl} / {@code syncEnabled} / {@code authServer} / {@code refreshIntervalSeconds}</li>
 *   <li>衣柜：{@code wardrobeFilterEnabled}</li>
 *   <li>资产下发：{@code downloadServerPacks} / {@code maxPackCacheMb}</li>
 * </ul>
 *
 * <p>{@code configVersion} 保留旧版的迁移语义：v1 = 默认后端地址留空，v2 = 官方实例。
 */
public final class FashionSettings {

    /**
     * 官方时装后端地址（部署在项目主服务器上，填到 {@code /api/fashion} 这一级）。
     *
     * <p>v1.2.1 起作为默认值：装好 mod 不用改任何配置就能用云端衣柜。
     * 想用自建后端改配置里的 {@code apiBaseUrl}；想纯本地就把地址清空。
     */
    public static final String DEFAULT_API_BASE_URL = "https://www.venusyu045.cn/api/fashion";

    /** 当前配置结构版本：2 = 默认后端地址从「留空」改成官方实例。 */
    private static final int CURRENT_CONFIG_VERSION = 2;

    /** 配置结构版本；老配置没有这个字段（Gson 保留默认值 1），用于一次性迁移。 */
    private int configVersion = 1;

    // ==================== 渲染配置 ====================

    /** 总开关：关闭后不再往渲染管线提交任何时装几何（时装包仍会加载）。 */
    private boolean enabled = true;

    /** 是否渲染其他玩家（本地玩家第三人称始终渲染）。 */
    private boolean renderOtherPlayers = true;

    /** 渲染距离（方块），{@code <= 0} 表示不限制。 */
    private double renderDistance = 64.0;

    /** 全局模型缩放倍率（与每件时装自己的 scale 相乘）。 */
    private float scale = 1.0f;

    // ==================== 同步配置 ====================

    /** 时装后端地址，默认官方实例；留空 = 纯本地模式。 */
    private String apiBaseUrl = DEFAULT_API_BASE_URL;

    /** 是否启用云端同步（需要 apiBaseUrl 且认证成功；关闭后完全离线）。 */
    private boolean syncEnabled = true;

    /** 皮肤站 Yggdrasil 地址；留空则从 authlib-injector 的 javaagent 参数自动探测。 */
    private String authServer = "";

    /** 其他玩家穿戴的定时刷新间隔（秒），{@code <= 0} 关闭。 */
    private int refreshIntervalSeconds = 45;

    /** 衣柜是否只显示网站衣柜里收藏的时装（默认开）。 */
    private boolean wardrobeFilterEnabled = true;

    // ==================== 资产下发配置 ====================

    /** 是否自动下载服务端下发的时装包（关闭后只渲染本地已装的包）。 */
    private boolean downloadServerPacks = true;

    /** 服务端时装包缓存上限（MB），超过后按最久未用淘汰。 */
    private int maxPackCacheMb = 512;

    /** 把越界值拉回合法区间（Gson 反序列化会绕过 setter 的 clamp）。 */
    void sanitize() {
        if (!Float.isFinite(scale) || scale <= 0.0f) {
            scale = 1.0f;
        } else {
            scale = Math.max(0.05f, Math.min(8.0f, scale));
        }
        if (!Double.isFinite(renderDistance) || renderDistance < 0.0) {
            renderDistance = 64.0;
        } else {
            renderDistance = Math.min(512.0, renderDistance);
        }
        apiBaseUrl = apiBaseUrl == null ? "" : apiBaseUrl.trim();
        authServer = authServer == null ? "" : authServer.trim();
        refreshIntervalSeconds = Math.max(0, Math.min(3600, refreshIntervalSeconds));
        maxPackCacheMb = Math.max(0, Math.min(8192, maxPackCacheMb));
        migrateLegacyDefaults();
    }

    /**
     * 老配置一次性迁移到新的默认后端地址。
     *
     * <p>v1.2.0 及更早的默认值是"留空 = 纯本地"，而保存会把所有字段写进 config.json，
     * 所以老玩家的文件里是一个显式的 {@code "apiBaseUrl": ""}。只改字段初始值的话，
     * 这些文件读出来仍然是空地址、永远连不上官方后端。
     *
     * <p>迁移只做一次（靠 {@code configVersion} 判定）：补完地址后写入版本 2，
     * 玩家之后主动清空地址就会保持纯本地，不会被反复填回来。
     */
    private void migrateLegacyDefaults() {
        if (configVersion >= CURRENT_CONFIG_VERSION) {
            return;
        }
        if (apiBaseUrl.isEmpty()) {
            apiBaseUrl = DEFAULT_API_BASE_URL;
        }
        configVersion = CURRENT_CONFIG_VERSION;
    }

    /** 落盘前把结构版本写成当前值（新装用户第一次保存就是 v2，不会再走迁移分支）。 */
    void markCurrentVersion() {
        configVersion = CURRENT_CONFIG_VERSION;
    }

    /** 是否具备云端同步的前提条件（有地址 + 开关打开）。 */
    public boolean canSync() {
        return syncEnabled && !getApiBaseUrl().isBlank();
    }

    /** 是否处于"纯本地模式"（完全没配后端地址）。 */
    public boolean isLocalOnly() {
        return getApiBaseUrl().isBlank();
    }

    // ==================== Getters / Setters ====================

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public boolean isRenderOtherPlayers() {
        return renderOtherPlayers;
    }

    public void setRenderOtherPlayers(boolean renderOtherPlayers) {
        this.renderOtherPlayers = renderOtherPlayers;
    }

    public double getRenderDistance() {
        return renderDistance;
    }

    public void setRenderDistance(double renderDistance) {
        if (!Double.isFinite(renderDistance)) {
            return;
        }
        this.renderDistance = renderDistance <= 0 ? 0 : Math.min(512, renderDistance);
    }

    public float getScale() {
        return scale;
    }

    public void setScale(float scale) {
        if (!Float.isFinite(scale)) {
            return;
        }
        this.scale = Math.max(0.05f, Math.min(8.0f, scale));
    }

    public String getApiBaseUrl() {
        return apiBaseUrl == null ? "" : apiBaseUrl.trim();
    }

    public void setApiBaseUrl(String apiBaseUrl) {
        this.apiBaseUrl = apiBaseUrl == null ? "" : apiBaseUrl.trim();
    }

    public boolean isSyncEnabled() {
        return syncEnabled;
    }

    public void setSyncEnabled(boolean syncEnabled) {
        this.syncEnabled = syncEnabled;
    }

    public String getAuthServer() {
        return authServer == null ? "" : authServer.trim();
    }

    public void setAuthServer(String authServer) {
        this.authServer = authServer == null ? "" : authServer.trim();
    }

    public int getRefreshIntervalSeconds() {
        return refreshIntervalSeconds;
    }

    public void setRefreshIntervalSeconds(int refreshIntervalSeconds) {
        this.refreshIntervalSeconds = Math.max(0, Math.min(3600, refreshIntervalSeconds));
    }

    public boolean isWardrobeFilterEnabled() {
        return wardrobeFilterEnabled;
    }

    public void setWardrobeFilterEnabled(boolean wardrobeFilterEnabled) {
        this.wardrobeFilterEnabled = wardrobeFilterEnabled;
    }

    public boolean isDownloadServerPacks() {
        return downloadServerPacks;
    }

    public void setDownloadServerPacks(boolean downloadServerPacks) {
        this.downloadServerPacks = downloadServerPacks;
    }

    public int getMaxPackCacheMb() {
        return maxPackCacheMb;
    }

    public void setMaxPackCacheMb(int maxPackCacheMb) {
        this.maxPackCacheMb = Math.max(0, Math.min(8192, maxPackCacheMb));
    }
}
