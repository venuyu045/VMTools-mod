package com.venus.tools.containerdebug;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.venus.tools.ToolsClient;
import com.venus.tools.fashion.net.FashionAuth;
import com.venus.tools.fashion.ping.PingService;
import com.venus.tools.fashion.ping.core.ClientContext;
import com.venus.tools.fashion.ping.core.RoomKey;
import com.venus.tools.fashion.ping.net.PingAuthBridge;
import net.minecraft.client.Minecraft;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 容器调试标记多端同步客户端。
 *
 * <p>复用 {@link PingAuthBridge}（时装/标点 JWT 与后端地址）与房间键（{@link ClientContext#roomId()}），
 * 向 {@code /api/ping/rooms/{roomId}/container-debug} 增量同步范围（mode/Pos1/Pos2）与已完成进度：
 * <ul>
 *   <li>单线程串行执行器保证操作顺序严格一致、绝不阻塞游戏主线程；</li>
 *   <li>本地修改立即生效并异步推送原子增量 op，避免多端同时调试相互覆盖；</li>
 *   <li>单机/未启用后端/关闭同步开关时自动降级为纯本地模式。</li>
 * </ul>
 */
public final class ContainerDebugSyncClient {

    private static final ContainerDebugSyncClient INSTANCE = new ContainerDebugSyncClient();
    private static final Gson GSON = new Gson();
    private static final long POLL_INTERVAL_MS = 2_000L;
    private static final long RETRY_BACKOFF_MS = 8_000L;
    private static final long AUTH_INVALIDATE_COOLDOWN_MS = 15_000L;
    private static final int MAX_COORDS_PER_OP = 2048;

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(6))
            .build();
    private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "vmtools-container-debug-sync");
        t.setDaemon(true);
        return t;
    });

    private final AtomicLong epoch = new AtomicLong(0L);
    private final AtomicInteger pendingOps = new AtomicInteger(0);
    private final AtomicBoolean pollInFlight = new AtomicBoolean(false);

    private volatile String activeRoomId = "";
    private volatile String activeDimension = "";
    private volatile String activeScopeKey = "";
    private volatile int lastVersion = -1;
    private volatile long lastPollAtMs = 0L;
    private volatile long retryAfterMs = 0L;
    private volatile long lastAuthInvalidateMs = 0L;
    private volatile boolean online = false;
    private volatile String statusText = "本地模式";
    private volatile String lastUpdatedBy = "";

    private ContainerDebugSyncClient() {
    }

    public static ContainerDebugSyncClient getInstance() {
        return INSTANCE;
    }

    public boolean isOnline() {
        return online;
    }

    public String statusText() {
        return statusText;
    }

    public int lastVersion() {
        return lastVersion;
    }

    public String lastUpdatedBy() {
        return lastUpdatedBy;
    }

    public void onDisconnect() {
        epoch.incrementAndGet();
        activeRoomId = "";
        activeDimension = "";
        activeScopeKey = "";
        lastVersion = -1;
        online = false;
        lastUpdatedBy = "";
        retryAfterMs = 0L;
        lastPollAtMs = 0L;
        pendingOps.set(0);
        pollInFlight.set(false);
        statusText = "本地模式";
    }

    public void shutdown() {
        onDisconnect();
        executor.shutdownNow();
    }

    /** 每 tick 调用（主线程，轻量零阻塞）。 */
    public void tick(Minecraft mc, boolean activeUiOrEnabled) {
        if (!canSyncNow(mc)) {
            if (online || !activeRoomId.isEmpty()) {
                activeRoomId = "";
                activeDimension = "";
                activeScopeKey = "";
                lastVersion = -1;
                online = false;
                statusText = "本地模式";
            }
            return;
        }
        String roomId = ClientContext.roomId();
        String dim = mc.level.dimension().identifier().toString();
        String scopeKey = ContainerDebugService.currentScopeKey();

        if (!roomId.equals(activeRoomId) || !dim.equals(activeDimension) || !scopeKey.equals(activeScopeKey)) {
            epoch.incrementAndGet();
            activeRoomId = roomId;
            activeDimension = dim;
            activeScopeKey = scopeKey;
            lastVersion = -1;
            online = false;
            retryAfterMs = 0L;
            lastPollAtMs = 0L;
            statusText = "同步中…";
        }

        if (!activeUiOrEnabled && lastVersion >= 0) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now < retryAfterMs || pollInFlight.get() || pendingOps.get() > 0) {
            return;
        }
        long interval = lastVersion < 0 ? 300L : POLL_INTERVAL_MS;
        if (now - lastPollAtMs < interval) {
            return;
        }
        lastPollAtMs = now;
        pullNow();
    }

    /** 立即触发一次远端拉取。 */
    public void pullNow() {
        Minecraft mc = Minecraft.getInstance();
        if (!canSyncNow(mc)) {
            return;
        }
        final String roomId = activeRoomId.isEmpty() ? ClientContext.roomId() : activeRoomId;
        final String dim = activeDimension.isEmpty() ? mc.level.dimension().identifier().toString() : activeDimension;
        final String scopeKey = activeScopeKey.isEmpty() ? ContainerDebugService.currentScopeKey() : activeScopeKey;
        final long myEpoch = epoch.get();
        final int since = Math.max(0, lastVersion);

        if (!pollInFlight.compareAndSet(false, true)) {
            return;
        }
        executor.execute(() -> {
            try {
                if (epoch.get() != myEpoch || pendingOps.get() > 0) {
                    return;
                }
                doPull(roomId, dim, scopeKey, since, myEpoch);
            } catch (Throwable t) {
                ToolsClient.LOGGER.debug("容器调试同步拉取失败: {}", t.toString());
                if (epoch.get() == myEpoch) {
                    online = false;
                    statusText = "同步异常";
                    retryAfterMs = System.currentTimeMillis() + RETRY_BACKOFF_MS;
                }
            } finally {
                pollInFlight.set(false);
            }
        });
    }

    public void pushCompletedDelta(String scopeKey, List<ContainerDebugState.BlockCoord> coords, boolean completed) {
        if (coords == null || coords.isEmpty()) {
            return;
        }
        List<String> keys = new ArrayList<>(coords.size());
        for (ContainerDebugState.BlockCoord c : coords) {
            if (c != null) {
                keys.add(c.toKey());
            }
        }
        if (keys.isEmpty()) {
            return;
        }
        String op = completed ? "mark_completed" : "mark_incomplete";
        for (int i = 0; i < keys.size(); i += MAX_COORDS_PER_OP) {
            List<String> chunk = new ArrayList<>(keys.subList(i, Math.min(keys.size(), i + MAX_COORDS_PER_OP)));
            JsonObject body = new JsonObject();
            body.addProperty("op", op);
            JsonArray arr = new JsonArray();
            for (String k : chunk) {
                arr.add(k);
            }
            body.add("coords", arr);
            enqueueOp(scopeKey, body);
        }
    }

    public void pushClearCompleted(String scopeKey) {
        JsonObject body = new JsonObject();
        body.addProperty("op", "clear_completed");
        enqueueOp(scopeKey, body);
    }

    public void pushBox(String scopeKey, ContainerDebugState.ScopeMode mode,
                        ContainerDebugState.BlockCoord pos1, ContainerDebugState.BlockCoord pos2) {
        JsonObject body = new JsonObject();
        body.addProperty("op", "set_box");
        body.addProperty("scopeMode", (mode == null ? ContainerDebugState.ScopeMode.RADIUS : mode).name());
        if (pos1 != null) {
            body.addProperty("pos1", pos1.toKey());
        } else {
            body.add("pos1", null);
        }
        if (pos2 != null) {
            body.addProperty("pos2", pos2.toKey());
        } else {
            body.add("pos2", null);
        }
        enqueueOp(scopeKey, body);
    }

    public void pushScopeMode(String scopeKey, ContainerDebugState.ScopeMode mode) {
        JsonObject body = new JsonObject();
        body.addProperty("op", "set_scope_mode");
        body.addProperty("scopeMode", (mode == null ? ContainerDebugState.ScopeMode.RADIUS : mode).name());
        enqueueOp(scopeKey, body);
    }

    private void enqueueOp(String scopeKey, JsonObject body) {
        Minecraft mc = Minecraft.getInstance();
        if (!canSyncNow(mc)) {
            return;
        }
        final String roomId = ClientContext.roomId();
        final String dim = mc.level.dimension().identifier().toString();
        final long myEpoch = epoch.get();
        body.addProperty("dimension", dim);
        String payload = GSON.toJson(body);

        pendingOps.incrementAndGet();
        executor.execute(() -> {
            try {
                if (epoch.get() != myEpoch) {
                    return;
                }
                doPostOp(roomId, dim, scopeKey, payload, myEpoch);
            } catch (Throwable t) {
                ToolsClient.LOGGER.debug("容器调试同步推送失败: {}", t.toString());
                if (epoch.get() == myEpoch) {
                    online = false;
                    statusText = "同步异常";
                    retryAfterMs = System.currentTimeMillis() + RETRY_BACKOFF_MS;
                }
            } finally {
                pendingOps.decrementAndGet();
            }
        });
    }

    private void doPull(String roomId, String dim, String scopeKey, int since, long myEpoch) throws Exception {
        PingAuthBridge bridge = bridge();
        String token = fetchToken(bridge);
        if (token == null) {
            if (epoch.get() == myEpoch) {
                online = false;
                statusText = "未登录";
                retryAfterMs = System.currentTimeMillis() + RETRY_BACKOFF_MS;
            }
            return;
        }
        String url = bridge.apiBaseUrl()
                + "/rooms/" + urlEnc(roomId) + "/container-debug"
                + "?dimension=" + urlEnc(dim)
                + "&since=" + since;
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(8))
                .header("Authorization", "Bearer " + token)
                .header("Accept", "application/json")
                .GET()
                .build();
        HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (resp.statusCode() == 401) {
            handleUnauthorized(bridge);
            return;
        }
        if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
            if (epoch.get() == myEpoch) {
                online = false;
                statusText = "HTTP " + resp.statusCode();
                retryAfterMs = System.currentTimeMillis() + RETRY_BACKOFF_MS;
            }
            return;
        }
        if (epoch.get() != myEpoch || pendingOps.get() > 0) {
            return;
        }
        applyResponseJson(resp.body(), scopeKey, myEpoch, true);
    }

    private void doPostOp(String roomId, String dim, String scopeKey, String jsonPayload, long myEpoch) throws Exception {
        PingAuthBridge bridge = bridge();
        String token = fetchToken(bridge);
        if (token == null) {
            if (epoch.get() == myEpoch) {
                online = false;
                statusText = "未登录";
                retryAfterMs = System.currentTimeMillis() + RETRY_BACKOFF_MS;
            }
            return;
        }
        String url = bridge.apiBaseUrl() + "/rooms/" + urlEnc(roomId) + "/container-debug/ops";
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(10))
                .header("Authorization", "Bearer " + token)
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(jsonPayload, StandardCharsets.UTF_8))
                .build();
        HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (resp.statusCode() == 401) {
            handleUnauthorized(bridge);
            return;
        }
        if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
            if (epoch.get() == myEpoch) {
                online = false;
                statusText = "HTTP " + resp.statusCode();
                retryAfterMs = System.currentTimeMillis() + RETRY_BACKOFF_MS;
            }
            return;
        }
        if (epoch.get() != myEpoch) {
            return;
        }
        applyResponseJson(resp.body(), scopeKey, myEpoch, pendingOps.get() <= 1);
    }

    private void applyResponseJson(String body, String scopeKey, long myEpoch, boolean applyIfChanged) {
        JsonObject obj = GSON.fromJson(body, JsonObject.class);
        if (obj == null) {
            return;
        }
        int remoteVersion = obj.has("version") && !obj.get("version").isJsonNull()
                ? obj.get("version").getAsInt() : 0;
        boolean changed = !obj.has("changed") || obj.get("changed").getAsBoolean();
        String updatedBy = obj.has("updatedBy") && !obj.get("updatedBy").isJsonNull()
                ? obj.get("updatedBy").getAsString() : "";

        online = true;
        lastUpdatedBy = updatedBy;
        statusText = "已同步 v" + remoteVersion;
        if (!changed || !applyIfChanged) {
            if (remoteVersion > lastVersion) {
                lastVersion = remoteVersion;
            }
            return;
        }
        // 初次拉取（lastVersion < 0）且云端还是空版本 0 时，若本地已有进度/选区则不冲掉本地数据
        boolean remoteEmpty = remoteVersion == 0;
        if (lastVersion < 0 && remoteEmpty) {
            lastVersion = 0;
            pushLocalBootstrapIfNeeded(scopeKey);
            return;
        }
        if (remoteVersion <= lastVersion && lastVersion >= 0) {
            return;
        }

        ContainerDebugState.ScopeMode mode = ContainerDebugState.ScopeMode.RADIUS;
        if (obj.has("scopeMode") && !obj.get("scopeMode").isJsonNull()) {
            try {
                mode = ContainerDebugState.ScopeMode.valueOf(obj.get("scopeMode").getAsString().trim().toUpperCase());
            } catch (IllegalArgumentException ignored) {
                mode = ContainerDebugState.ScopeMode.RADIUS;
            }
        }
        ContainerDebugState.BlockCoord pos1 = obj.has("pos1") && !obj.get("pos1").isJsonNull()
                ? ContainerDebugState.BlockCoord.parseKey(obj.get("pos1").getAsString()) : null;
        ContainerDebugState.BlockCoord pos2 = obj.has("pos2") && !obj.get("pos2").isJsonNull()
                ? ContainerDebugState.BlockCoord.parseKey(obj.get("pos2").getAsString()) : null;

        List<String> completed = new ArrayList<>();
        if (obj.has("completed") && obj.get("completed").isJsonArray()) {
            for (JsonElement el : obj.getAsJsonArray("completed")) {
                if (el != null && el.isJsonPrimitive()) {
                    completed.add(el.getAsString());
                }
            }
        }
        lastVersion = remoteVersion;

        Minecraft mc = Minecraft.getInstance();
        ContainerDebugState.ScopeMode finalMode = mode;
        Runnable apply = () -> {
            if (epoch.get() != myEpoch) {
                return;
            }
            ContainerDebugService.applyRemoteState(scopeKey, finalMode, pos1, pos2, completed);
        };
        if (mc != null) {
            mc.execute(apply);
        } else {
            apply.run();
        }
    }

    /** 云端首次为空时，若本地已有选区或进度，自动初始化上传至云端。 */
    private void pushLocalBootstrapIfNeeded(String scopeKey) {
        ContainerDebugState st = ContainerDebugService.state();
        ContainerDebugState.ScopeMode mode = st.getScopeMode(scopeKey);
        ContainerDebugState.SelectionBox box = st.getSelectionBox(scopeKey);
        var localCompleted = st.completedKeysSnapshot(scopeKey);
        if (mode != ContainerDebugState.ScopeMode.RADIUS || box.pos1() != null || box.pos2() != null) {
            pushBox(scopeKey, mode, box.pos1(), box.pos2());
        }
        if (!localCompleted.isEmpty()) {
            List<ContainerDebugState.BlockCoord> coords = new ArrayList<>(localCompleted.size());
            for (String k : localCompleted) {
                ContainerDebugState.BlockCoord c = ContainerDebugState.BlockCoord.parseKey(k);
                if (c != null) {
                    coords.add(c);
                }
            }
            pushCompletedDelta(scopeKey, coords, true);
        }
    }

    private void handleUnauthorized(PingAuthBridge bridge) {
        long now = System.currentTimeMillis();
        if (now - lastAuthInvalidateMs >= AUTH_INVALIDATE_COOLDOWN_MS) {
            lastAuthInvalidateMs = now;
            bridge.invalidateSession();
        }
        online = false;
        statusText = "认证刷新中";
        retryAfterMs = now + 3_000L;
    }

    private static String fetchToken(PingAuthBridge bridge) {
        try {
            FashionAuth.Session session = bridge.ensureSession().get(6, TimeUnit.SECONDS);
            if (session == null || session.token() == null || session.token().isBlank()) {
                return null;
            }
            return session.token();
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static PingAuthBridge bridge() {
        return PingService.getInstance().authBridge();
    }

    private static boolean canSyncNow(Minecraft mc) {
        if (mc == null || mc.level == null || mc.player == null) {
            return false;
        }
        if (!ContainerDebugService.settings().isContainerDebugSyncEnabled()) {
            return false;
        }
        String normalized = RoomKey.normalize(ClientContext.rawServerAddress());
        if (normalized.isBlank()
                || RoomKey.SINGLEPLAYER.equals(normalized)
                || RoomKey.LAN.equals(normalized)) {
            return false;
        }
        if (ClientContext.roomId().isBlank()) {
            return false;
        }
        return bridge().available();
    }

    private static String urlEnc(String s) {
        return URLEncoder.encode(s == null ? "" : s, StandardCharsets.UTF_8);
    }
}
