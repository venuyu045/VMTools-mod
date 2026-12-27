package com.venus.tools.presence;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.venus.tools.ToolsClient;
import com.venus.tools.common.config.ToolsConfig;
import com.venus.tools.fashion.net.FashionAuth;
import com.venus.tools.fashion.net.PackDownloader;
import com.venus.tools.fashion.ping.net.PingCodec;
import com.venus.tools.fashion.sync.SyncService;
import net.minecraft.client.Minecraft;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 网站后端玩家状态服务（#3）：定时/按需拉取 {@code GET /api/bluemap/players}，
 * 缓存每个玩家的 Bot 归属与挂机（AFK）状态。
 *
 * <p>当后端未配置、网络不可达或玩家未收录时平滑降级为“未知/在线”，绝不阻塞渲染线程。
 */
public final class PresenceService {

    private static final PresenceService INSTANCE = new PresenceService();
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(8);
    private static final long MIN_ON_DEMAND_INTERVAL_MS = 3_000L;

    /** 纯不可变快照（线程安全原子替换）。 */
    public record Snapshot(
            Map<UUID, PlayerPresence> byUuid,
            Map<String, PlayerPresence> byLowerName,
            Map<String, String> botOwnersByLowerName,
            long fetchedAtMs
    ) {
        public static final Snapshot EMPTY = new Snapshot(Map.of(), Map.of(), Map.of(), 0L);
    }

    private volatile ToolsConfig config;
    private volatile HttpClient httpClient;
    private volatile String activePlayersUrl = "";
    private volatile Snapshot snapshot = Snapshot.EMPTY;
    private final AtomicLong snapshotVersion = new AtomicLong(0L);
    private final AtomicLong generation = new AtomicLong(0L);
    private volatile long lastAttemptMs = 0L;
    private volatile long lastFailureLogMs = 0L;
    private final AtomicBoolean inFlight = new AtomicBoolean(false);

    private PresenceService() {
    }

    public static PresenceService getInstance() {
        return INSTANCE;
    }

    /** 初始化（启动或配置热更新时调用）。 */
    public synchronized void initialize(ToolsConfig newConfig) {
        this.config = newConfig;
        String nextUrl = resolvePlayersUrl(newConfig);
        if (!nextUrl.equals(this.activePlayersUrl)) {
            closeClient();
            this.activePlayersUrl = nextUrl;
            this.snapshot = Snapshot.EMPTY;
            this.snapshotVersion.incrementAndGet();
            this.lastAttemptMs = 0L;
        }
    }

    public void applyConfig(ToolsConfig newConfig) {
        initialize(newConfig);
    }

    public void onJoin() {
        generation.incrementAndGet();
        this.snapshot = Snapshot.EMPTY;
        this.snapshotVersion.incrementAndGet();
        this.lastAttemptMs = 0L;
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && !mc.isLocalServer()) {
            pollIfDue(true);
        }
    }

    public void onDisconnect() {
        generation.incrementAndGet();
        this.snapshot = Snapshot.EMPTY;
        this.snapshotVersion.incrementAndGet();
        this.lastAttemptMs = 0L;
    }

    public void shutdown() {
        onDisconnect();
        closeClient();
    }

    public void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.getConnection() == null || mc.isLocalServer()) {
            return;
        }
        ToolsConfig cfg = currentConfig();
        if (cfg == null || !cfg.getCommon().isEnhancedTabEnabled() || !cfg.getCommon().isTabShowAfkStatus()) {
            return;
        }
        pollIfDue(false);
    }

    /** 打开 Tab 列表时触发按需刷新（节流 3 秒避免每帧发请求）。 */
    public void onTabViewed() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.getConnection() == null || mc.isLocalServer()) {
            return;
        }
        ToolsConfig cfg = currentConfig();
        if (cfg == null || !cfg.getCommon().isEnhancedTabEnabled() || !cfg.getCommon().isTabShowAfkStatus()) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now - lastAttemptMs >= MIN_ON_DEMAND_INTERVAL_MS) {
            pollIfDue(true);
        }
    }

    /** 查询指定玩家的 Bot / AFK 状态（只读内存快照，绝不阻塞）。 */
    public PlayerPresence getPresence(UUID uuid, String playerName) {
        Snapshot snap = this.snapshot;
        if (uuid != null) {
            PlayerPresence byId = snap.byUuid().get(uuid);
            if (byId != null) {
                return byId;
            }
        }
        if (playerName != null && !playerName.isBlank()) {
            String lower = playerName.trim().toLowerCase(Locale.ROOT);
            PlayerPresence byName = snap.byLowerName().get(lower);
            if (byName != null) {
                return byName;
            }
            String owner = snap.botOwnersByLowerName().get(lower);
            if (owner != null) {
                return new PlayerPresence(uuid, playerName.trim(), "", false, null, true, owner);
            }
        }
        return PlayerPresence.UNKNOWN;
    }

    public Snapshot currentSnapshot() {
        return snapshot;
    }

    /** 玩家状态快照单调版本号（用于 Tab 列表按变更缓存重建）。 */
    public long snapshotVersion() {
        return snapshotVersion.get();
    }

    public String activePlayersUrl() {
        return activePlayersUrl;
    }

    // ==================== 网络请求 ====================

    private void pollIfDue(boolean force) {
        String url = resolvePlayersUrl(currentConfig());
        if (url.isBlank() || !PackDownloader.isSecureUrl(url)) {
            return;
        }
        ToolsConfig cfg = currentConfig();
        long intervalMs = (cfg == null ? 10L : cfg.getCommon().getTabPresencePollSeconds()) * 1000L;
        long now = System.currentTimeMillis();
        if (!force && now - lastAttemptMs < intervalMs) {
            return;
        }
        if (!inFlight.compareAndSet(false, true)) {
            return;
        }
        final long reqGen = generation.get();
        lastAttemptMs = now;
        try {
            HttpClient client = ensureClient();
            HttpRequest.Builder req = HttpRequest.newBuilder(URI.create(url))
                    .timeout(REQUEST_TIMEOUT)
                    .header("Accept", "application/json")
                    .header("User-Agent", "VMTools/" + ToolsClient.version())
                    .GET();
            // 可选附带已有会话 token；游客态接口也支持匿名读取
            FashionAuth auth = SyncService.getInstance().auth();
            FashionAuth.Session session = auth == null ? null : auth.session();
            if (session != null && !session.expired() && session.token() != null && !session.token().isBlank()) {
                req.header("Authorization", "Bearer " + session.token());
            }
            client.sendAsync(req.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
                    .whenComplete((resp, err) -> {
                        try {
                            if (generation.get() != reqGen) {
                                return;
                            }
                            if (err != null) {
                                logFailureThrottled(err.toString());
                                return;
                            }
                            if (resp.statusCode() / 100 != 2) {
                                logFailureThrottled("HTTP " + resp.statusCode());
                                return;
                            }
                            Snapshot parsed = parsePresenceResponse(resp.body(), System.currentTimeMillis());
                            if (parsed != null && generation.get() == reqGen) {
                                this.snapshot = parsed;
                                this.snapshotVersion.incrementAndGet();
                            }
                        } catch (Throwable t) {
                            logFailureThrottled(t.toString());
                        } finally {
                            inFlight.set(false);
                        }
                    });
        } catch (Throwable t) {
            inFlight.set(false);
            logFailureThrottled(t.toString());
        }
    }

    private void logFailureThrottled(String reason) {
        long now = System.currentTimeMillis();
        if (now - lastFailureLogMs >= 60_000L) {
            lastFailureLogMs = now;
            ToolsClient.LOGGER.debug("拉取玩家 Bot/AFK 状态失败（已平滑降级）: {}", reason);
        }
    }

    private synchronized HttpClient ensureClient() {
        if (httpClient == null) {
            httpClient = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(8))
                    .followRedirects(HttpClient.Redirect.NEVER)
                    .build();
        }
        return httpClient;
    }

    private synchronized void closeClient() {
        if (httpClient != null) {
            try {
                httpClient.shutdownNow();
            } catch (Throwable ignored) {
            }
            httpClient = null;
        }
    }

    private ToolsConfig currentConfig() {
        ToolsConfig cfg = this.config;
        if (cfg != null) {
            return cfg;
        }
        ToolsClient client = ToolsClient.getInstance();
        return client == null ? null : client.getConfig();
    }

    // ==================== 纯函数（便于单元测试） ====================

    public static String resolvePlayersUrl(ToolsConfig cfg) {
        if (cfg == null) {
            return "";
        }
        return derivePlayersUrl(cfg.getApiBaseUrl(), cfg.getPing().getApiBaseUrl());
    }

    /**
     * 从时装后端地址或标点后端地址推导 {@code /api/bluemap/players}。
     */
    public static String derivePlayersUrl(String fashionApiBaseUrl, String pingOverrideUrl) {
        String fashion = trimTrailingSlash(fashionApiBaseUrl);
        if (!fashion.isEmpty()) {
            if (fashion.endsWith("/api/fashion")) {
                return fashion.substring(0, fashion.length() - "/fashion".length()) + "/bluemap/players";
            }
            if (fashion.endsWith("/fashion")) {
                return fashion.substring(0, fashion.length() - "/fashion".length()) + "/bluemap/players";
            }
            if (fashion.endsWith("/api")) {
                return fashion + "/bluemap/players";
            }
            return fashion + "/api/bluemap/players";
        }
        String ping = trimTrailingSlash(pingOverrideUrl);
        if (!ping.isEmpty()) {
            if (ping.endsWith("/api/ping")) {
                return ping.substring(0, ping.length() - "/ping".length()) + "/bluemap/players";
            }
            if (ping.endsWith("/ping")) {
                return ping.substring(0, ping.length() - "/ping".length()) + "/bluemap/players";
            }
            return ping + "/bluemap/players";
        }
        return "";
    }

    /** 解析 {@code /api/bluemap/players} 返回体（纯函数）。 */
    public static Snapshot parsePresenceResponse(String json, long fetchedAtMs) {
        if (json == null || json.isBlank()) {
            return null;
        }
        JsonElement rootEl = JsonParser.parseString(json);
        if (!rootEl.isJsonObject()) {
            return null;
        }
        JsonObject root = rootEl.getAsJsonObject();

        Map<UUID, PlayerPresence> byUuid = new HashMap<>();
        Map<String, PlayerPresence> byLowerName = new HashMap<>();
        Map<String, String> botOwners = new HashMap<>();

        if (root.has("botOwners") && root.get("botOwners").isJsonObject()) {
            JsonObject ownersObj = root.getAsJsonObject("botOwners");
            for (Map.Entry<String, JsonElement> entry : ownersObj.entrySet()) {
                String botName = entry.getKey() == null ? "" : entry.getKey().trim();
                String owner = entry.getValue() != null && entry.getValue().isJsonPrimitive()
                        ? entry.getValue().getAsString().trim()
                        : "";
                if (!botName.isEmpty()) {
                    botOwners.put(botName.toLowerCase(Locale.ROOT), owner);
                }
            }
        }

        if (root.has("players") && root.get("players").isJsonArray()) {
            JsonArray arr = root.getAsJsonArray("players");
            for (JsonElement el : arr) {
                if (!el.isJsonObject()) {
                    continue;
                }
                JsonObject obj = el.getAsJsonObject();
                UUID uuid = PingCodec.parseUuid(PingCodec.optString(obj, "uuid", ""));
                String name = PingCodec.optString(obj, "name", "").trim();
                String world = PingCodec.optString(obj, "world", "").trim();
                boolean afk = obj.has("afk") && obj.get("afk").isJsonPrimitive() && obj.get("afk").getAsBoolean();
                Long afkSince = null;
                if (obj.has("afkSince") && obj.get("afkSince").isJsonPrimitive() && obj.get("afkSince").getAsJsonPrimitive().isNumber()) {
                    afkSince = obj.get("afkSince").getAsLong();
                }
                String botOwner = PingCodec.optString(obj, "botOwner", "").trim();
                boolean isBot = (obj.has("isBot") && obj.get("isBot").isJsonPrimitive() && obj.get("isBot").getAsBoolean())
                        || !botOwner.isEmpty();
                if (!isBot && !name.isEmpty() && botOwners.containsKey(name.toLowerCase(Locale.ROOT))) {
                    isBot = true;
                    botOwner = botOwners.get(name.toLowerCase(Locale.ROOT));
                }
                PlayerPresence presence = new PlayerPresence(uuid, name, world, afk, afkSince, isBot, botOwner);
                if (uuid != null) {
                    byUuid.put(uuid, presence);
                }
                if (!name.isEmpty()) {
                    byLowerName.put(name.toLowerCase(Locale.ROOT), presence);
                }
            }
        }

        return new Snapshot(
                Collections.unmodifiableMap(byUuid),
                Collections.unmodifiableMap(byLowerName),
                Collections.unmodifiableMap(botOwners),
                fetchedAtMs
        );
    }

    private static String trimTrailingSlash(String raw) {
        String s = raw == null ? "" : raw.trim();
        while (s.endsWith("/")) {
            s = s.substring(0, s.length() - 1);
        }
        return s;
    }
}
