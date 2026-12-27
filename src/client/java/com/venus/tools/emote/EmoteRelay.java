package com.venus.tools.emote;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.venus.tools.ToolsClient;
import com.venus.tools.common.config.PingSettings;
import com.venus.tools.common.config.ToolsConfig;
import com.venus.tools.fashion.ping.core.ClientContext;
import com.venus.tools.fashion.ping.core.PingClock;
import com.venus.tools.fashion.ping.core.PingStore;
import com.venus.tools.fashion.ping.core.PollGuard;
import com.venus.tools.fashion.ping.core.RoomKey;
import com.venus.tools.fashion.ping.net.PingApi;
import com.venus.tools.fashion.ping.net.PingAuthBridge;
import com.venus.tools.fashion.ping.net.PingCodec;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 表情房间中继客户端（#7）：
 * 复用 {@link PingAuthBridge}（时装认证 token）与 {@link PingApi} 向 {@code /api/ping/rooms/{roomId}/emotes}
 * 发送与长轮询同房间玩家头顶表情。断网 / 单机时自动降级为纯本地展示。
 */
public final class EmoteRelay {

    private static final long[] BACKOFF_MS = {1_500L, 3_000L, 6_000L, 12_000L, 30_000L};
    private static final long MIN_POLL_INTERVAL_MS = 250L;
    private static final long LONG_RETRY_MS = 5 * 60 * 1000L;

    private final PingAuthBridge bridge;
    private final EmoteStore store;
    private final PingClock clock = new PingClock();
    private final PollGuard polling = new PollGuard();
    private final AtomicLong generation = new AtomicLong(0L);
    private final AtomicLong failures = new AtomicLong(0L);
    private final AtomicBoolean started = new AtomicBoolean(false);

    private volatile PingApi api;
    private volatile String roomId = "";
    private volatile long lastSeq = 0L;
    private volatile long nextRetryAtMs = 0L;
    private volatile boolean online = false;

    public EmoteRelay(PingAuthBridge bridge, EmoteStore store) {
        this.bridge = bridge;
        this.store = store;
    }

    public boolean isStarted() {
        return started.get();
    }

    public boolean isOnline() {
        return online;
    }

    public synchronized void start(ToolsConfig cfg) {
        if (cfg == null || !cfg.getCommon().isEmotesEnabled()) {
            stop();
            return;
        }
        String newRoomId = ClientContext.roomId();
        if (newRoomId.isBlank()) {
            started.set(false);
            roomId = "";
            online = false;
            return;
        }
        long gen = generation.incrementAndGet();
        polling.reset();
        started.set(true);
        roomId = newRoomId;
        lastSeq = 0L;
        failures.set(0L);
        nextRetryAtMs = 0L;
        online = false;
        clock.reset();

        String normalized = RoomKey.normalize(ClientContext.rawServerAddress());
        if (RoomKey.SINGLEPLAYER.equals(normalized) || RoomKey.LAN.equals(normalized)) {
            roomId = "";
            return;
        }
        PingSettings pingSettings = cfg.getPing();
        if (!pingSettings.relayEnabled(bridge.fashionApiBaseUrl()) || !bridge.available()) {
            return;
        }

        closeClient();
        PingApi newApi = new PingApi(bridge.apiBaseUrl());
        this.api = newApi;

        bridge.ensureSession().whenComplete((session, throwable) -> {
            if (generation.get() != gen || !started.get()) {
                return;
            }
            if (throwable != null || session == null || session.token() == null || session.token().isBlank()) {
                scheduleRetry(gen, failures.incrementAndGet(), BACKOFF_MS[0]);
                return;
            }
            newApi.setToken(session.token());
            online = true;
            failures.set(0L);
            pollLoop(gen);
        });
    }

    public synchronized void stop() {
        generation.incrementAndGet();
        started.set(false);
        polling.reset();
        online = false;
        roomId = "";
        lastSeq = 0L;
        nextRetryAtMs = 0L;
        clock.reset();
        store.clear();
        closeClient();
    }

    public void tick(ToolsConfig cfg) {
        store.pruneExpired(System.currentTimeMillis());
        if (cfg == null || !cfg.getCommon().isEmotesEnabled()) {
            return;
        }
        long retryAt = nextRetryAtMs;
        if (retryAt > 0L && System.currentTimeMillis() >= retryAt && started.get()) {
            nextRetryAtMs = 0L;
            long gen = generation.get();
            PingApi currentApi = api;
            if (currentApi != null && currentApi.hasToken()) {
                pollLoop(gen);
            } else {
                start(cfg);
            }
        }
    }

    /**
     * 发送表情：先立即写入本地 {@link EmoteStore}，若中继在线再异步 POST 到后端房间。
     */
    public EmoteData.ActiveEmote sendEmote(String emoteId, int durationMs) {
        UUID self = ClientContext.selfUuid();
        String selfName = ClientContext.selfName();
        String dim = ClientContext.dimensionId();
        long now = System.currentTimeMillis();
        int clampedDur = Math.max(1000, Math.min(10000, durationMs));

        EmoteData.ActiveEmote local = new EmoteData.ActiveEmote(
                "local-" + now, self, selfName, dim, emoteId, now, now + clampedDur);
        if (self != null) {
            store.put(local);
        }

        PingApi currentApi = api;
        if (!online || currentApi == null || !currentApi.hasToken() || roomId.isBlank()) {
            return local;
        }

        JsonObject body = new JsonObject();
        body.addProperty("dimension", dim.isBlank() ? "minecraft:overworld" : dim);
        body.addProperty("emoteId", emoteId);
        body.addProperty("durationMs", clampedDur);
        body.addProperty("clientTime", now);

        long gen = generation.get();
        currentApi.sendEmote(roomId, body).whenComplete((resp, err) -> {
            if (generation.get() != gen || err != null) {
                if (err != null) {
                    ToolsClient.LOGGER.debug("表情发送至后端失败（保留本地展示）: {}", err.toString());
                }
                return;
            }
            long serverTime = PingCodec.optLong(resp, "serverTime", now);
            if (serverTime > 0L) {
                clock.sync(serverTime, System.currentTimeMillis());
            }
        });
        return local;
    }

    private void pollLoop(long gen) {
        if (generation.get() != gen || !started.get()) {
            return;
        }
        PingApi currentApi = api;
        if (currentApi == null || !currentApi.hasToken() || roomId.isBlank()) {
            return;
        }
        if (!polling.tryStart(gen)) {
            return;
        }
        long since = lastSeq;
        long startedAt = System.currentTimeMillis();
        currentApi.pollEmotes(roomId, since, 20, "").whenComplete((resp, err) -> {
            polling.finish(gen);
            if (generation.get() != gen || !started.get()) {
                return;
            }
            if (err != null) {
                PingApi.ApiException apiErr = PingApi.unwrap(err);
                online = false;
                long count = failures.incrementAndGet();
                long delay = apiErr.needsReauth() || apiErr.backendUnavailable() || apiErr.status() == 429
                        ? backoff(count)
                        : LONG_RETRY_MS;
                scheduleRetry(gen, count, delay);
                return;
            }
            online = true;
            failures.set(0L);
            nextRetryAtMs = 0L;

            long seq = PingCodec.optLong(resp, "seq", lastSeq);
            long serverTime = PingCodec.optLong(resp, "serverTime", 0L);
            if (serverTime > 0L) {
                clock.sync(serverTime, System.currentTimeMillis());
            }
            if (PingStore.isRoomReset(seq, lastSeq)) {
                lastSeq = 0L;
            }
            if (seq > lastSeq) {
                lastSeq = seq;
            }

            List<EmoteData.ActiveEmote> decoded = decodeEmotes(resp, clock.offsetMs());
            UUID self = ClientContext.selfUuid();
            long nowLocal = System.currentTimeMillis();
            for (EmoteData.ActiveEmote e : decoded) {
                if (e.isExpired(nowLocal)) {
                    continue;
                }
                // 自己刚发的本地已有展示，避免远端回显重置弹性弹出动画
                if (self != null && self.equals(e.playerUuid())) {
                    EmoteData.ActiveEmote existing = store.getActive(self, nowLocal);
                    if (existing != null && existing.emoteId().equals(e.emoteId())) {
                        continue;
                    }
                }
                store.put(e);
            }

            long elapsed = System.currentTimeMillis() - startedAt;
            long delay = Math.max(0L, MIN_POLL_INTERVAL_MS - elapsed);
            if (delay > 0L) {
                CompletableFuture.delayedExecutor(delay, TimeUnit.MILLISECONDS)
                        .execute(() -> pollLoop(gen));
            } else {
                pollLoop(gen);
            }
        });
    }

    /** 解析 {@code GET /api/ping/rooms/{roomId}/emotes} 返回体（纯函数，便于单测）。 */
    public static List<EmoteData.ActiveEmote> decodeEmotes(JsonObject resp, long clockOffsetMs) {
        if (resp == null || !resp.has("emotes") || !resp.get("emotes").isJsonArray()) {
            return List.of();
        }
        JsonArray arr = resp.getAsJsonArray("emotes");
        List<EmoteData.ActiveEmote> out = new ArrayList<>(arr.size());
        long localNow = System.currentTimeMillis();
        for (JsonElement el : arr) {
            if (!el.isJsonObject()) {
                continue;
            }
            JsonObject obj = el.getAsJsonObject();
            String id = PingCodec.optString(obj, "id", "");
            String emoteId = PingCodec.optString(obj, "emoteId", "");
            String dim = PingCodec.optString(obj, "dimension", "");
            int durationMs = (int) PingCodec.optLong(obj, "durationMs", 3500L);
            long serverTime = PingCodec.optLong(obj, "serverTime", 0L);
            long expiresAtServer = PingCodec.optLong(obj, "expiresAt", 0L);

            JsonObject playerObj = obj.has("player") && obj.get("player").isJsonObject()
                    ? obj.getAsJsonObject("player") : null;
            UUID uuid = playerObj == null ? null : PingCodec.parseUuid(PingCodec.optString(playerObj, "uuid", ""));
            String name = playerObj == null ? "" : PingCodec.optString(playerObj, "name", "");
            if (uuid == null || emoteId.isBlank()) {
                continue;
            }

            long remaining;
            if (expiresAtServer > serverTime && serverTime > 0) {
                long alignedNow = localNow + clockOffsetMs;
                // 若客户端时钟与服务端相差超过 60s（尚未完成时钟校准或单元测试传入相对时间戳），按服务端自身时长计算
                if (Math.abs(alignedNow - serverTime) > 60_000L) {
                    remaining = Math.min(10000L, expiresAtServer - serverTime);
                } else {
                    remaining = expiresAtServer - alignedNow;
                }
            } else {
                remaining = Math.max(1000L, Math.min(10000L, durationMs));
            }
            if (remaining <= 0L) {
                continue;
            }
            long startedAt = serverTime > 0 ? Math.min(localNow, serverTime - clockOffsetMs) : localNow;
            out.add(new EmoteData.ActiveEmote(
                    id, uuid, name, dim, emoteId, startedAt, localNow + remaining));
        }
        return out;
    }

    private void scheduleRetry(long gen, long count, long delayMs) {
        if (generation.get() != gen || !started.get()) {
            return;
        }
        nextRetryAtMs = System.currentTimeMillis() + Math.max(500L, delayMs);
    }

    private static long backoff(long count) {
        int idx = (int) Math.min(BACKOFF_MS.length - 1, Math.max(0L, count - 1));
        return BACKOFF_MS[idx];
    }

    private synchronized void closeClient() {
        PingApi current = api;
        api = null;
        if (current != null) {
            current.close();
        }
    }
}
