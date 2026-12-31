package com.venus.tools.common.sync;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.venus.tools.common.config.ToolsConfig;
import com.venus.tools.common.path.ToolsPaths;

import java.net.URI;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

/**
 * R10 —— Mod 设置多设备同步（客户端服务 + 纯逻辑判定）。
 *
 * <p>本类分两层：
 * <ul>
 *   <li><b>纯静态判定</b>（可直接单测，不碰网络 / 不碰磁盘）：
 *       {@link #buildEndpoint(String)}、{@link #onBindCompleted(JsonObject, JsonObject)}、
 *       {@link #decideOnFirstBind(JsonObject, CloudSnapshot)}、
 *       {@link #parseConflict(String)}、{@link #handleConflict(JsonObject, CloudSnapshot, ConflictChoice)}；</li>
 *   <li><b>运行时单例</b>：{@link #getInstance()}，管理 autoSync、3s 防抖、手动上传/拉取、
 *       409 冲突与「恢复上次备份」。</li>
 * </ul>
 *
 * <p><b>首次绑定防覆盖</b>（最重要的安全规则）：
 * 新设备登录 / 绑定完成时 {@link #onBindCompleted(JsonObject, JsonObject)} 做判定：
 * 云端已有设置（version&gt;0）而本地仍是默认值 → 返回 {@link SyncDecision#PULL_CLOUD}，
 * <b>绝不自动用本地覆盖云端</b>。只有本地改过且云端为空时才允许 {@link SyncDecision#UPLOAD_LOCAL}。
 * 本地改过但云端也有 → {@link SyncDecision#MERGE}（UI 提供三种选择：拉取云端 / 上传本地 / 字段合并）。
 *
 * <p>协议（后端已实现）：
 * <pre>
 * GET  /api/mod/settings → {schemaVersion,version,settings,updatedAt,updatedByMcUuid}
 * PUT  /api/mod/settings {baseVersion,schemaVersion,settings}
 *   200 同上；409 detail={code:"version_conflict",message,latest:{...}}；
 *   403 account_not_linked（未绑定网站账号）
 * </pre>
 */
public final class SettingsSyncService {

    private static final SettingsSyncService INSTANCE = new SettingsSyncService();
    private static final Gson GSON = new GsonBuilder().create();

    // ==================== 纯逻辑类型 ====================

    /** 首次绑定 / 状态机判定结果。 */
    public enum SyncDecision {
        /** 拉取云端覆盖本地（云端有设置 + 本地默认 → 必须选它，防覆盖）。 */
        PULL_CLOUD,
        /** 上传本地（云端为空且本地改过）。 */
        UPLOAD_LOCAL,
        /** 云端与本地都有改动 → 让玩家选：拉取云端 / 上传本地 / 字段合并。 */
        MERGE,
        /** 无事可做（两边都是默认，或两边一致）。 */
        NO_ACTION
    }

    /** 409 冲突时玩家的三种选择。 */
    public enum ConflictChoice {
        /** 保留本地并重试（用 latest.version 作新 baseVersion 重新 PUT）。 */
        KEEP_LOCAL,
        /** 采用云端（拉取 latest.settings）。 */
        ACCEPT_CLOUD,
        /** 字段级合并后再上传。 */
        MERGE_FIELDS
    }

    /** 云端 GET/PUT 的响应快照。 */
    public record CloudSnapshot(int schemaVersion, int version, JsonObject settings,
                                String updatedAt, String updatedByMcUuid) {
        public boolean hasSettings() {
            return version > 0;
        }
    }

    /** 409 错误体解析结果。 */
    public record ConflictInfo(String code, String message, CloudSnapshot latest) {
    }

    /** 冲突处理结果：选哪条路、得到什么 settings、下一次 PUT 的 baseVersion。 */
    public record ConflictResolution(ConflictChoice choice, JsonObject settings, int baseVersion) {
    }

    /** 运行时同步结果（给 UI / 命令看）。 */
    public record SyncOutcome(boolean success, int version, String message) {
        public static SyncOutcome of(boolean success, int version, String message) {
            return new SyncOutcome(success, version, message);
        }
    }

    private SettingsSyncService() {
    }

    public static SettingsSyncService getInstance() {
        return INSTANCE;
    }

    // ==================== 纯静态：URL 推导 ====================

    /**
     * 从配置的 {@code apiBaseUrl} 推导 {@code /api/mod/settings} 的完整 URL（纯函数）。
     *
     * <p>规则（官方实例 {@code https://host/api/fashion} → 站点根 {@code https://host} →
     * {@code /api/mod/settings}）：
     * <ul>
     *   <li>去掉空白与结尾斜杠；空串 → 空串（纯本地模式，不构造 URL）；</li>
     *   <li>路径以 {@code /api/fashion} 结尾 → 截掉这部分得到站点根；</li>
     *   <li>路径以 {@code /fashion} 结尾 → 截掉；</li>
     *   <li>路径里含 {@code /api/} → 取它前面的部分作为站点根；</li>
     *   <li>其余（裸域名 / 任意前缀）→ 把给定路径当站点根。</li>
     * </ul>
     * 不接受无 scheme / 非 http(s) / 带 userinfo 的地址。
     */
    public static String buildEndpoint(String apiBaseUrl) {
        if (apiBaseUrl == null) {
            return "";
        }
        String trimmed = apiBaseUrl.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        if (trimmed.isEmpty()) {
            return "";
        }
        URI uri;
        try {
            uri = URI.create(trimmed);
        } catch (Exception e) {
            return "";
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!"http".equals(scheme) && !"https".equals(scheme)) {
            return "";
        }
        if (uri.getHost() == null || uri.getRawUserInfo() != null) {
            return "";
        }

        String path = uri.getRawPath() == null ? "" : uri.getRawPath();
        while (path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }
        String lower = path.toLowerCase(Locale.ROOT);
        String root;
        if (lower.endsWith("/api/fashion")) {
            root = path.substring(0, path.length() - "/api/fashion".length());
        } else if (lower.endsWith("/fashion")) {
            root = path.substring(0, path.length() - "/fashion".length());
        } else {
            int index = lower.indexOf("/api/");
            if (index >= 0) {
                root = path.substring(0, index);
            } else if (lower.endsWith("/api")) {
                root = path.substring(0, path.length() - "/api".length());
            } else {
                root = path;
            }
        }
        while (root.endsWith("/")) {
            root = root.substring(0, root.length() - 1);
        }
        String authority = uri.getRawAuthority() == null ? "" : uri.getRawAuthority();
        return scheme + "://" + authority + root + "/api/mod/settings";
    }

    // ==================== 纯静态：首次绑定防覆盖判定 ====================

    /**
     * 「绑定 / 登录完成」时的首次绑定判定入口（需求点名的 {@code onBindCompleted(local, cloud)}）。
     *
     * @param localSettings 本地当前设置（{@link SettingsSyncPolicy#collectWhitelisted(ToolsConfig)} 的产出）
     * @param cloudResponse 云端 GET 的响应体（可 null = 没拉到）
     * @return 判定结果；云端有设置 + 本地默认 → {@code PULL_CLOUD}（绝不自动上传本地）
     */
    public static SyncDecision onBindCompleted(JsonObject localSettings, JsonObject cloudResponse) {
        return decideOnFirstBind(localSettings, parseCloud(cloudResponse));
    }

    /** 同上的 ToolsConfig 便捷重载。 */
    public static SyncDecision onBindCompleted(ToolsConfig localConfig, JsonObject cloudResponse) {
        return onBindCompleted(SettingsSyncPolicy.collectWhitelisted(localConfig), cloudResponse);
    }

    /** 首次绑定判定（纯逻辑，cloud 用 {@link CloudSnapshot}）。 */
    public static SyncDecision decideOnFirstBind(JsonObject localSettings, CloudSnapshot cloud) {
        boolean cloudHas = cloud != null && cloud.version() > 0;
        if (cloudHas && cloud.schemaVersion() > SettingsSyncPolicy.SCHEMA_VERSION) {
            // 云端是更新版本的 schema：不认识的字段保不了，只能先拉下来（不能拿旧格式覆盖）
            return SyncDecision.PULL_CLOUD;
        }
        boolean localDefault = SettingsSyncPolicy.isDefaultSettings(localSettings);
        if (!cloudHas) {
            return localDefault ? SyncDecision.NO_ACTION : SyncDecision.UPLOAD_LOCAL;
        }
        if (localDefault) {
            return SyncDecision.PULL_CLOUD;
        }
        if (SettingsSyncPolicy.sameSettings(localSettings, cloud.settings())) {
            return SyncDecision.NO_ACTION;
        }
        return SyncDecision.MERGE;
    }

    /** 首次绑定判定（整数 version 重载，测试用）。 */
    public static SyncDecision decideOnFirstBind(JsonObject localSettings, int cloudVersion, JsonObject cloudSettings) {
        return decideOnFirstBind(localSettings, new CloudSnapshot(
                SettingsSyncPolicy.SCHEMA_VERSION, cloudVersion, cloudSettings, null, null));
    }

    // ==================== 纯静态：响应解析 ====================

    /** 解析云端 GET/PUT 响应体；null / 缺字段都给安全默认。 */
    public static CloudSnapshot parseCloud(JsonObject response) {
        if (response == null) {
            return new CloudSnapshot(0, 0, new JsonObject(), null, null);
        }
        int schemaVersion = intField(response, "schemaVersion", 0);
        int version = intField(response, "version", 0);
        JsonObject settings = new JsonObject();
        if (response.has("settings") && response.get("settings").isJsonObject()) {
            settings = response.getAsJsonObject("settings").deepCopy();
        }
        String updatedAt = stringField(response, "updatedAt");
        String updatedBy = stringField(response, "updatedByMcUuid");
        return new CloudSnapshot(schemaVersion, version, settings, updatedAt, updatedBy);
    }

    /** 从 409 响应体解析 {@code detail.code} / {@code detail.message} / {@code detail.latest}。 */
    public static ConflictInfo parseConflict(JsonObject responseBody) {
        if (responseBody == null) {
            return new ConflictInfo("", "", null);
        }
        JsonObject detail = responseBody;
        if (responseBody.has("detail") && responseBody.get("detail").isJsonObject()) {
            detail = responseBody.getAsJsonObject("detail");
        }
        String code = stringField(detail, "code");
        String message = stringField(detail, "message");
        CloudSnapshot latest = null;
        if (detail.has("latest") && detail.get("latest").isJsonObject()) {
            latest = parseCloud(detail.getAsJsonObject("latest"));
        } else if (detail.has("settings") && detail.get("settings").isJsonObject()) {
            latest = parseCloud(detail);
        }
        return new ConflictInfo(code == null ? "" : code, message == null ? "" : message, latest);
    }

    /** 409 响应体字符串重载。 */
    public static ConflictInfo parseConflict(String responseBodyText) {
        if (responseBodyText == null || responseBodyText.isBlank()) {
            return new ConflictInfo("", "", null);
        }
        try {
            JsonElement element = JsonParser.parseString(responseBodyText);
            return element.isJsonObject()
                    ? parseConflict(element.getAsJsonObject())
                    : new ConflictInfo("", "", null);
        } catch (Exception e) {
            return new ConflictInfo("", "", null);
        }
    }

    /** 提取错误码（403 account_not_linked 等）：detail.code 优先。 */
    public static String errorCode(JsonObject body) {
        if (body == null) {
            return "";
        }
        if (body.has("detail") && body.get("detail").isJsonObject()) {
            String code = stringField(body.getAsJsonObject("detail"), "code");
            if (code != null && !code.isBlank()) {
                return code;
            }
        }
        String code = stringField(body, "code");
        return code == null ? "" : code;
    }

    // ==================== 纯静态：409 冲突处理 ====================

    /**
     * 409 冲突后按玩家选择给出结果（纯逻辑）。
     *
     * <p>三种选择：
     * <ul>
     *   <li>{@link ConflictChoice#KEEP_LOCAL}：保留本地，用 latest.version 作为新 baseVersion 重试；</li>
     *   <li>{@link ConflictChoice#ACCEPT_CLOUD}：采用云端 latest.settings；</li>
     *   <li>{@link ConflictChoice#MERGE_FIELDS}：字段级合并（本地改过的保留，本地默认的跟云端）。</li>
     * </ul>
     */
    public static ConflictResolution handleConflict(JsonObject localSettings, CloudSnapshot latest,
                                                     ConflictChoice choice) {
        ConflictChoice effective = choice == null ? ConflictChoice.ACCEPT_CLOUD : choice;
        int baseVersion = latest == null ? 0 : latest.version();
        JsonObject remote = latest == null || latest.settings() == null
                ? new JsonObject() : latest.settings();
        JsonObject chosen = switch (effective) {
            case KEEP_LOCAL -> SettingsSyncPolicy.whitelistOnly(localSettings);
            case ACCEPT_CLOUD -> SettingsSyncPolicy.whitelistOnly(remote);
            case MERGE_FIELDS -> SettingsSyncPolicy.mergeFields(localSettings, remote);
        };
        return new ConflictResolution(effective, chosen, baseVersion);
    }

    /** 同上的最新响应体重载（会先按 409 detail 解析）。 */
    public static ConflictResolution handleConflict(JsonObject localSettings, JsonObject latestResponse,
                                                     ConflictChoice choice) {
        ConflictInfo info = parseConflict(latestResponse);
        return handleConflict(localSettings, info.latest(), choice);
    }

    /** 无 choice 版：默认「采用云端」（最安全，不覆盖别人刚写的最新版本）。 */
    public static ConflictResolution handleConflict(JsonObject localSettings, CloudSnapshot latest) {
        return handleConflict(localSettings, latest, ConflictChoice.ACCEPT_CLOUD);
    }

    /** 两参便捷重载：直接把 409 响应体当 latestResponse 传入。 */
    public static ConflictResolution handleConflict(JsonObject localSettings, JsonObject latestResponse) {
        ConflictInfo info = parseConflict(latestResponse);
        return handleConflict(localSettings, info.latest(), ConflictChoice.ACCEPT_CLOUD);
    }

    /** 409 时可给 UI 的三种选择（按界面展示顺序）。 */
    public static List<ConflictChoice> conflictChoices() {
        return List.of(ConflictChoice.ACCEPT_CLOUD, ConflictChoice.KEEP_LOCAL, ConflictChoice.MERGE_FIELDS);
    }

    // ==================== 运行时单例 ====================

    private volatile boolean initialized;
    private volatile ToolsConfig config;
    private volatile SettingsSyncState state = new SettingsSyncState();
    private volatile SettingsSyncDebouncer debouncer = new SettingsSyncDebouncer();
    private volatile JsonObject lastObserved;
    private volatile SettingsSyncApi api;
    private volatile Supplier<String> tokenSupplier = () -> "";
    private volatile String lastMessage = "";
    private volatile boolean conflictPending;
    private volatile CloudSnapshot conflictLatest;

    /** 初始化（由 ToolsClient 在配置加载后调用；可重复调用）。 */
    public synchronized void initialize(ToolsConfig config) {
        this.config = config;
        this.state = SettingsSyncState.load(ToolsPaths.settingsSyncState());
        this.debouncer = new SettingsSyncDebouncer();
        this.lastObserved = config == null ? null : SettingsSyncPolicy.collectWhitelisted(config);
        this.conflictPending = false;
        this.conflictLatest = null;
        this.initialized = true;
        closeApi();
    }

    /** 设置当前时装 token 的取值器（ToolsClient 接入 FashionAuth.Session）。 */
    public void setTokenSupplier(Supplier<String> supplier) {
        this.tokenSupplier = supplier == null ? () -> "" : supplier;
    }

    public SettingsSyncState state() {
        return state;
    }

    public boolean isAutoSync() {
        return state.autoSync;
    }

    /** autoSync 开关（本地状态文件，不进同步）。 */
    public void setAutoSync(boolean enabled) {
        state.autoSync = enabled;
        saveState();
    }

    public String lastMessage() {
        return lastMessage;
    }

    public boolean isConflictPending() {
        return conflictPending;
    }

    public CloudSnapshot conflictLatest() {
        return conflictLatest;
    }

    public SettingsSyncDebouncer debouncer() {
        return debouncer;
    }

    /**
     * 登录 / 网站绑定完成后的异步入口：拉云端 → {@link #onBindCompleted(JsonObject, JsonObject)} 判定。
     *
     * <p>安全规则：云端有设置 + 本地默认 → {@code PULL_CLOUD} 自动拉取（绝不自动上传本地）；
     * 云端为空 + 本地改过 → {@code UPLOAD_LOCAL}；两边都改 → 标记冲突，等玩家在界面三选一。
     */
    public CompletableFuture<SyncDecision> onBindCompletedAsync() {
        ToolsConfig currentConfig = config;
        if (currentConfig == null || !initialized) {
            return CompletableFuture.completedFuture(SyncDecision.NO_ACTION);
        }
        String token = currentToken();
        if (token.isBlank()) {
            return CompletableFuture.completedFuture(SyncDecision.NO_ACTION);
        }
        return api().fetch(token).thenApply(resp -> {
            if (!resp.ok()) {
                return SyncDecision.NO_ACTION;
            }
            CloudSnapshot snap = parseCloud(resp.body());
            SyncDecision decision = decideOnFirstBind(
                    SettingsSyncPolicy.collectWhitelisted(currentConfig), snap);
            switch (decision) {
                case PULL_CLOUD -> {
                    SettingsSyncPolicy.applyToConfig(currentConfig, snap.settings());
                    state.recordSuccess(snap.version(), snap.schemaVersion(), snap.settings(),
                            System.currentTimeMillis());
                    state.unknownFields = extractUnknownFields(snap.settings());
                    lastObserved = SettingsSyncPolicy.collectWhitelisted(currentConfig);
                    saveState();
                    lastMessage = "首次绑定：已拉取云端设置（v" + snap.version() + "）";
                }
                case UPLOAD_LOCAL -> uploadNow();
                case MERGE -> {
                    conflictPending = true;
                    conflictLatest = snap;
                    lastMessage = "首次绑定：云端与本地都有设置 — 请选择 拉取云端 / 上传本地 / 字段合并";
                }
                case NO_ACTION -> {
                    if (snap.version() > 0) {
                        state.lastSyncedVersion = snap.version();
                        saveState();
                    }
                }
            }
            return decision;
        }).exceptionally(t -> SyncDecision.NO_ACTION);
    }

    /** 退出 / 配置重载时释放 HttpClient。 */
    public void shutdown() {
        closeApi();
        initialized = false;
    }

    /** 每客户端 tick 调用：检测本地变化 → 3 秒防抖 → 自动上传。 */
    public void tick() {
        if (!initialized || config == null) {
            return;
        }
        JsonObject current = SettingsSyncPolicy.collectWhitelisted(config);
        if (lastObserved == null) {
            lastObserved = current;
            return;
        }
        if (!current.equals(lastObserved)) {
            lastObserved = current;
            debouncer.noteChange(System.currentTimeMillis());
        }
        long now = System.currentTimeMillis();
        if (state.autoSync && debouncer.isDue(now)) {
            debouncer.clear();
            uploadNow();
        }
    }

    /** 手动「立即上传」：把白名单 payload PUT 到 /api/mod/settings（baseVersion=最后成功版本）。 */
    public CompletableFuture<SyncOutcome> uploadNow() {
        ToolsConfig currentConfig = config;
        if (currentConfig == null) {
            return CompletableFuture.completedFuture(SyncOutcome.of(false, state.lastSyncedVersion, "尚未初始化"));
        }
        JsonObject payload = SettingsSyncPolicy.withUnknownFields(
                SettingsSyncPolicy.collectWhitelisted(currentConfig), state.unknownFields);
        if (!SettingsSyncPolicy.isWithinServerLimit(payload)) {
            return CompletableFuture.completedFuture(SyncOutcome.of(false, state.lastSyncedVersion,
                    "设置数据超过 256KB 上限，已拒绝上传"));
        }
        String token = currentToken();
        if (token.isBlank()) {
            lastMessage = "尚未登录时装账号，无法上传设置";
            return CompletableFuture.completedFuture(SyncOutcome.of(false, state.lastSyncedVersion, lastMessage));
        }
        int baseVersion = state.lastSyncedVersion;
        return api().push(token, baseVersion, SettingsSyncPolicy.SCHEMA_VERSION, payload)
                .thenApply(resp -> handleUploadResponse(resp, payload, currentConfig))
                .exceptionally(t -> {
                    lastMessage = "上传失败：" + rootMessage(t);
                    return SyncOutcome.of(false, state.lastSyncedVersion, lastMessage);
                });
    }

    private SyncOutcome handleUploadResponse(SettingsSyncApi.Response resp, JsonObject payload,
                                               ToolsConfig currentConfig) {
        long now = System.currentTimeMillis();
        state.lastAttemptAtMillis = now;
        if (resp.ok()) {
            CloudSnapshot snap = parseCloud(resp.body());
            int newVersion = snap.version() > 0 ? snap.version() : state.lastSyncedVersion + 1;
            JsonObject snapshot = snap.settings().size() > 0 ? snap.settings() : payload;
            state.recordSuccess(newVersion, snap.schemaVersion(), snapshot, now);
            state.unknownFields = extractUnknownFields(snap.settings());
            conflictPending = false;
            conflictLatest = null;
            saveState();
            lastObserved = SettingsSyncPolicy.collectWhitelisted(currentConfig);
            lastMessage = "设置已上传（v" + newVersion + "）";
            return SyncOutcome.of(true, newVersion, lastMessage);
        }
        if (resp.status() == 409) {
            ConflictInfo info = parseConflict(resp.body());
            conflictPending = true;
            conflictLatest = info.latest();
            lastMessage = "版本冲突：云端已被其他设备更新 — 可「拉取云端」「上传本地」或「字段合并」"
                    + (info.message().isBlank() ? "" : "（" + info.message() + "）");
            return SyncOutcome.of(false, info.latest() == null ? state.lastSyncedVersion : info.latest().version(),
                    lastMessage);
        }
        if (resp.status() == 403 && "account_not_linked".equals(errorCode(resp.body()))) {
            lastMessage = "未绑定网站账号：请先在「账号登录与网站绑定」完成绑定后再同步设置";
            return SyncOutcome.of(false, state.lastSyncedVersion, lastMessage);
        }
        lastMessage = "上传失败（HTTP " + resp.status() + "）";
        return SyncOutcome.of(false, state.lastSyncedVersion, lastMessage);
    }

    /** 手动「立即拉取」：GET 云端 settings 并应用到本地配置。 */
    public CompletableFuture<SyncOutcome> pullNow() {
        ToolsConfig currentConfig = config;
        if (currentConfig == null) {
            return CompletableFuture.completedFuture(SyncOutcome.of(false, state.lastSyncedVersion, "尚未初始化"));
        }
        String token = currentToken();
        if (token.isBlank()) {
            lastMessage = "尚未登录时装账号，无法拉取设置";
            return CompletableFuture.completedFuture(SyncOutcome.of(false, state.lastSyncedVersion, lastMessage));
        }
        return api().fetch(token).thenApply(resp -> {
            if (!resp.ok()) {
                lastMessage = resp.status() == 403 && "account_not_linked".equals(errorCode(resp.body()))
                        ? "未绑定网站账号：请先完成网站绑定"
                        : "拉取失败（HTTP " + resp.status() + "）";
                return SyncOutcome.of(false, state.lastSyncedVersion, lastMessage);
            }
            CloudSnapshot snap = parseCloud(resp.body());
            int applied = SettingsSyncPolicy.applyToConfig(currentConfig, snap.settings());
            state.recordSuccess(snap.version(), snap.schemaVersion(), snap.settings(), System.currentTimeMillis());
            state.unknownFields = extractUnknownFields(snap.settings());
            saveState();
            lastObserved = SettingsSyncPolicy.collectWhitelisted(currentConfig);
            conflictPending = false;
            conflictLatest = null;
            lastMessage = "已拉取云端设置（v" + snap.version() + "，应用 " + applied + " 个字段）";
            return SyncOutcome.of(true, snap.version(), lastMessage);
        }).exceptionally(t -> {
            lastMessage = "拉取失败：" + rootMessage(t);
            return SyncOutcome.of(false, state.lastSyncedVersion, lastMessage);
        });
    }

    /** 409 后按选择处理（设置 state 的下一次 baseVersion 并应用对应 settings）。 */
    public void resolveConflict(ConflictChoice choice) {
        if (conflictLatest == null || config == null) {
            return;
        }
        ConflictResolution resolution = handleConflict(SettingsSyncPolicy.collectWhitelisted(config),
                conflictLatest, choice);
        if (choice == ConflictChoice.ACCEPT_CLOUD || choice == ConflictChoice.MERGE_FIELDS) {
            SettingsSyncPolicy.applyToConfig(config, resolution.settings());
            lastObserved = SettingsSyncPolicy.collectWhitelisted(config);
        }
        state.lastSyncedVersion = resolution.baseVersion();
        if (choice == ConflictChoice.ACCEPT_CLOUD) {
            state.recordSuccess(resolution.baseVersion(), SettingsSyncPolicy.SCHEMA_VERSION,
                    resolution.settings(), System.currentTimeMillis());
            state.unknownFields = extractUnknownFields(conflictLatest.settings());
        }
        conflictPending = false;
        conflictLatest = null;
        saveState();
        lastMessage = switch (choice) {
            case ACCEPT_CLOUD -> "已采用云端最新设置";
            case KEEP_LOCAL -> "已保留本地设置，将以最新版本号为基线上传";
            case MERGE_FIELDS -> "已按字段合并，正在上传合并结果";
        };
        if (choice == ConflictChoice.KEEP_LOCAL || choice == ConflictChoice.MERGE_FIELDS) {
            uploadNow();
        }
    }

    /** 「恢复上次备份」：把最后一次成功同步的 settings 快照写回本地配置。 */
    public boolean restoreLastBackup() {
        if (config == null || !state.hasBackup()) {
            return false;
        }
        SettingsSyncPolicy.applyToConfig(config, state.lastSyncedSettings);
        lastObserved = SettingsSyncPolicy.collectWhitelisted(config);
        lastMessage = "已恢复上次同步备份";
        return true;
    }

    private String currentToken() {
        try {
            String token = tokenSupplier.get();
            return token == null ? "" : token.trim();
        } catch (Throwable t) {
            return "";
        }
    }

    private SettingsSyncApi api() {
        ToolsConfig currentConfig = config;
        String base = currentConfig == null ? "" : currentConfig.getApiBaseUrl();
        SettingsSyncApi current = api;
        if (current == null || !current.endpoint().equals(buildEndpoint(base))) {
            closeApi();
            current = new SettingsSyncApi(base);
            api = current;
        }
        return current;
    }

    private void closeApi() {
        SettingsSyncApi current = api;
        api = null;
        if (current != null) {
            current.close();
        }
    }

    private void saveState() {
        try {
            state.save(ToolsPaths.settingsSyncState());
        } catch (Throwable ignored) {
            // 状态文件写失败不影响游戏
        }
    }

    private static JsonObject extractUnknownFields(JsonObject cloudSettings) {
        JsonObject out = new JsonObject();
        if (cloudSettings == null) {
            return out;
        }
        JsonObject with = SettingsSyncPolicy.withUnknownFields(new JsonObject(), cloudSettings);
        // withUnknownFields 已过滤 blacklist/whitelist，只留 unknown
        return with;
    }

    private static String rootMessage(Throwable throwable) {
        Throwable cause = throwable;
        while (cause != null && cause.getCause() != null && cause.getCause() != cause) {
            cause = cause.getCause();
        }
        return cause == null || cause.getMessage() == null ? "" : cause.getMessage();
    }

    private static int intField(JsonObject object, String key, int defaultValue) {
        if (object == null || !object.has(key) || object.get(key).isJsonNull()) {
            return defaultValue;
        }
        try {
            return object.get(key).getAsInt();
        } catch (Exception e) {
            return defaultValue;
        }
    }

    private static String stringField(JsonObject object, String key) {
        if (object == null || !object.has(key) || object.get(key).isJsonNull()) {
            return null;
        }
        try {
            return object.get(key).getAsString();
        } catch (Exception e) {
            return null;
        }
    }
}
