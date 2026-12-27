package com.venus.tools.fashion.ping.net;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.venus.tools.fashion.ping.core.PingData;
import com.venus.tools.fashion.ping.core.PingKind;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 标点协议 v1 的 JSON 编解码（纯函数，不碰网络、不碰 Minecraft，可直接单测）。
 *
 * <p>契约（沿用独立版 VMPing 的 {@code /api/ping} 契约）：
 * <ul>
 *   <li>发送：{@code POST /rooms/{roomId}/pings}，body 由 {@link #encodeSend} 生成；</li>
 *   <li>拉取：{@code GET /rooms/{roomId}/pings?since=}，响应由 {@link #decodePollResponse} 解析。</li>
 * </ul>
 *
 * <p>解析一律「容错」：服务端将来加字段、某些字段缺失，都不能让客户端崩。
 * 唯一不能容错的是坐标 —— 非有限数（NaN/Inf）的标点直接丢弃，否则渲染层会把整个
 * 世界坐标算成 NaN，画面直接黑掉。
 */
public final class PingCodec {

    private PingCodec() {
    }

    // ==================== 发送 ====================

    /** 兼容旧签名的发送编码（无 {@code targetType}）。 */
    public static JsonObject encodeSend(String dimension, double x, double y, double z,
                                        PingKind kind, UUID targetUuid, String targetName,
                                        long clientTime) {
        return encodeSend(dimension, x, y, z, kind, targetUuid, targetName, null, clientTime);
    }

    /**
     * 组装发送标点的请求体。
     *
     * @param dimension  维度 id（{@code minecraft:overworld}）
     * @param x          世界坐标
     * @param y          世界坐标
     * @param z          世界坐标
     * @param kind       标点类型（白名单值）
     * @param targetUuid 点到实体时的实体 UUID，可空
     * @param targetName 点到实体时的实体名，可空（超长会裁剪到 64 字符内，匹配服务端校验上限）
     * @param targetType 点到实体时的实体类型 id（例如 {@code minecraft:creeper}），可空；
     *                   旧版服务端设置 {@code extra="ignore"} 会自动忽略，不影响兼容性
     * @param clientTime 客户端时间戳（仅用于服务端统计延迟，服务端不信它）
     */
    public static JsonObject encodeSend(String dimension, double x, double y, double z,
                                        PingKind kind, UUID targetUuid, String targetName,
                                        String targetType, long clientTime) {
        JsonObject body = new JsonObject();
        body.addProperty("dimension", dimension == null ? "" : dimension);
        body.addProperty("x", x);
        body.addProperty("y", y);
        body.addProperty("z", z);
        body.addProperty("kind", (kind == null ? PingKind.DEFAULT : kind).id());
        if (targetUuid != null) {
            body.addProperty("targetUuid", targetUuid.toString());
        }
        if (targetName != null && !targetName.isBlank()) {
            String trimmed = targetName.trim();
            if (trimmed.length() > 64) {
                trimmed = trimmed.substring(0, 64);
            }
            body.addProperty("targetName", trimmed);
        }
        if (targetType != null && !targetType.isBlank()) {
            String trimmedType = targetType.trim();
            if (trimmedType.length() > 128) {
                trimmedType = trimmedType.substring(0, 128);
            }
            body.addProperty("targetType", trimmedType);
        }
        body.addProperty("clientTime", clientTime);
        return body;
    }

    // ==================== 拉取 ====================

    private static final int MAX_POLL_BATCH = 512;
    private static final double MAX_WORLD_HORIZ = 3.2e7;
    private static final double MAX_WORLD_Y = 1.0e5;
    private static final long MAX_PING_FUTURE_TTL_MS = 10 * 60 * 1000L;

    /** 一次长轮询响应的解析结果。 */
    public record PollResult(long seq, long serverTime, List<PingData> pings, boolean hasSeq) {
        public static final PollResult EMPTY = new PollResult(-1L, 0L, List.of(), false);

        public PollResult(long seq, long serverTime, List<PingData> pings) {
            this(seq, serverTime, pings, seq >= 0L);
        }
    }

    /**
     * 解析长轮询响应。
     *
     * <p>响应形状：
     * <pre>{@code {"seq": 45, "serverTime": 1730000001000, "pings": [ ... ]}}</pre>
     */
    public static PollResult decodePollResponse(JsonObject response) {
        if (response == null) {
            return PollResult.EMPTY;
        }
        boolean hasSeq = response.has("seq") && response.get("seq").isJsonPrimitive();
        long seq = hasSeq ? optLong(response, "seq", -1L) : -1L;
        if (seq < 0L) {
            hasSeq = false;
        }
        long serverTime = Math.max(0L, optLong(response, "serverTime", 0L));
        List<PingData> pings = new ArrayList<>();
        JsonElement element = response.get("pings");
        if (element != null && element.isJsonArray()) {
            JsonArray array = element.getAsJsonArray();
            int limit = Math.min(array.size(), MAX_POLL_BATCH);
            for (int i = 0; i < limit; i++) {
                JsonElement item = array.get(i);
                if (item == null || !item.isJsonObject()) {
                    continue;
                }
                PingData data = decodePing(item.getAsJsonObject());
                if (data != null) {
                    pings.add(data);
                }
            }
        }
        return new PollResult(seq, serverTime, pings, hasSeq);
    }

    /**
     * 解析单条标点；坐标非法（NaN/Inf/越界）时返回 {@code null}（丢弃这条，而不是整批失败）。
     */
    public static PingData decodePing(JsonObject object) {
        if (object == null) {
            return null;
        }
        String id = sanitizeText(optString(object, "id", ""), 128);
        if (id.isBlank()) {
            return null;
        }
        double x = optDouble(object, "x", Double.NaN);
        double y = optDouble(object, "y", Double.NaN);
        double z = optDouble(object, "z", Double.NaN);
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)
                || Math.abs(x) > MAX_WORLD_HORIZ || Math.abs(z) > MAX_WORLD_HORIZ || Math.abs(y) > MAX_WORLD_Y) {
            return null;
        }
        JsonObject player = object.has("player") && object.get("player").isJsonObject()
                ? object.getAsJsonObject("player") : null;
        UUID playerUuid = parseUuid(player == null ? null : optString(player, "uuid", ""));
        String playerName = player == null ? "" : sanitizeText(optString(player, "name", ""), 32);

        long nowMs = System.currentTimeMillis();
        long serverTime = Math.max(0L, optLong(object, "serverTime", 0L));
        long rawExpiresAt = optLong(object, "expiresAt", 0L);
        long maxExpiresAt = nowMs + MAX_PING_FUTURE_TTL_MS;
        long expiresAt = rawExpiresAt <= 0L ? 0L : Math.min(rawExpiresAt, maxExpiresAt);

        return new PingData(
                id,
                optLong(object, "seq", 0L),
                playerUuid,
                playerName,
                sanitizeText(optString(object, "dimension", ""), 128),
                x, y, z,
                PingKind.fromId(optString(object, "kind", "default")),
                parseUuid(optString(object, "targetUuid", "")),
                sanitizeText(optString(object, "targetName", ""), 64),
                sanitizeText(optString(object, "targetType", ""), 128),
                serverTime,
                expiresAt,
                false);
    }

    /** 过滤控制字符并按码点边界安全截断，防止孤立 UTF-16 代理项。 */
    private static String sanitizeText(String raw, int maxChars) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(Math.min(raw.length(), maxChars));
        for (int i = 0; i < raw.length() && sb.length() < maxChars; i++) {
            char c = raw.charAt(i);
            if (c < 0x20 || c == 0x7F) {
                continue;
            }
            if (Character.isHighSurrogate(c)) {
                if (i + 1 < raw.length() && Character.isLowSurrogate(raw.charAt(i + 1)) && sb.length() + 2 <= maxChars) {
                    sb.append(c).append(raw.charAt(i + 1));
                    i++;
                }
                continue;
            }
            if (Character.isLowSurrogate(c)) {
                continue;
            }
            sb.append(c);
        }
        return sb.toString();
    }

    // ==================== 小工具 ====================

    /** 宽松 UUID 解析：接受带横线与 32 位无横线两种写法，非法返回 {@code null}。 */
    public static UUID parseUuid(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String value = raw.trim();
        try {
            if (value.length() == 32) {
                StringBuilder dashed = new StringBuilder(36);
                for (int i = 0; i < 32; i++) {
                    if (i == 8 || i == 12 || i == 16 || i == 20) {
                        dashed.append('-');
                    }
                    dashed.append(value.charAt(i));
                }
                return UUID.fromString(dashed.toString());
            }
            return UUID.fromString(value);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    public static String optString(JsonObject object, String key, String fallback) {
        if (object == null || !object.has(key)) {
            return fallback;
        }
        JsonElement element = object.get(key);
        if (element == null || element.isJsonNull() || !element.isJsonPrimitive()) {
            return fallback;
        }
        try {
            return element.getAsString();
        } catch (Exception e) {
            return fallback;
        }
    }

    public static long optLong(JsonObject object, String key, long fallback) {
        if (object == null || !object.has(key)) {
            return fallback;
        }
        JsonElement element = object.get(key);
        if (element == null || element.isJsonNull() || !element.isJsonPrimitive()) {
            return fallback;
        }
        try {
            return element.getAsLong();
        } catch (Exception e) {
            return fallback;
        }
    }

    public static double optDouble(JsonObject object, String key, double fallback) {
        if (object == null || !object.has(key)) {
            return fallback;
        }
        JsonElement element = object.get(key);
        if (element == null || element.isJsonNull() || !element.isJsonPrimitive()) {
            return fallback;
        }
        try {
            return element.getAsDouble();
        } catch (Exception e) {
            return fallback;
        }
    }

    public static boolean optBoolean(JsonObject object, String key, boolean fallback) {
        if (object == null || !object.has(key)) {
            return fallback;
        }
        JsonElement element = object.get(key);
        if (element == null || element.isJsonNull() || !element.isJsonPrimitive()) {
            return fallback;
        }
        try {
            return element.getAsBoolean();
        } catch (Exception e) {
            return fallback;
        }
    }
}
