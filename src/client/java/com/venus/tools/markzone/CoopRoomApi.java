package com.venus.tools.markzone;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.venus.tools.fashion.net.PackDownloader;

import java.net.URI;
import java.net.URISyntaxException;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;

/**
 * 合作房间后端 {@code /api/coop-rooms} 的 HTTP 客户端。
 *
 * <p>与 {@code FashionApi} / {@code PingApi} 同风格：
 * <ul>
 *   <li>{@code java.net.http.HttpClient} + {@code sendAsync}（绝不在渲染线程同步发 HTTP）；</li>
 *   <li>JSON 一律 Gson；{@code Authorization: Bearer <token>}（时装 / 标点共用同一 token）；</li>
 *   <li>不跟随重定向；明文 http 非本机回环绝不带 Bearer（{@link PackDownloader#isSecureUrl}）。</li>
 * </ul>
 *
 * <p><b>站点根绝不写死</b>：只从 {@code FashionSettings.apiBaseUrl} 动态推导：
 * {@code https://host:port/api/fashion -> https://host:port/api/coop-rooms}
 * （与 night-goal-20261228 的 {@code WardrobeWebLinks} 同一套 {@link #siteRoot(String)} 思路）。
 *
 * <p>错误处理：后端统一错误体 {@code {"detail":{"code":"...","message":"..."}}}，
 * 这里统一解析成 {@link CoopApiException}（含 status / code / message /
 * {@code latestVersion}（409 version_conflict 时）/ {@code retryAfterMillis}（429 时）。
 *
 * <p>单测：{@link Transport} 可注入（零外网）；也可用 JDK 自带 {@code HttpServer} 起本地桩。
 */
public final class CoopRoomApi {

    /** {@code /api/coop-rooms} 前缀。 */
    public static final String API_PREFIX = "/api/coop-rooms";
    /** 网站「时装绑定」页路径（未绑定引导用）。 */
    public static final String BIND_PATH = "/fashion/bind";

    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(15);

    // ==================== 可注入 Transport（单测用） ====================

    /** 一次 HTTP 调用的请求描述（method / url / JSON body / headers）。 */
    public record TransportRequest(String method, String url, String body, Map<String, String> headers) {
    }

    /** 一次 HTTP 调用的原始响应。headers 的 key 大小写不敏感（用 {@link #header(String)} 取）。 */
    public record RawResponse(int status, String body, Map<String, List<String>> headers) {
        public String header(String name) {
            if (headers == null || name == null) {
                return null;
            }
            for (Map.Entry<String, List<String>> entry : headers.entrySet()) {
                if (entry.getKey() != null && entry.getKey().equalsIgnoreCase(name)
                        && entry.getValue() != null && !entry.getValue().isEmpty()) {
                    return entry.getValue().get(0);
                }
            }
            return null;
        }
    }

    /** 可替换的传输层。生产实现是 {@link HttpClientTransport}，单测可给假实现。 */
    public interface Transport {
        CompletableFuture<RawResponse> send(TransportRequest request);
    }

    /** 默认实现：java.net.http.HttpClient（与 FashionApi / PingApi 同款配置）。 */
    private static final class HttpClientTransport implements Transport {
        private final HttpClient http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                // 不跟随重定向：Bearer 不能被 302 带到别的 host
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();

        @Override
        public CompletableFuture<RawResponse> send(TransportRequest request) {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(request.url()))
                    .timeout(REQUEST_TIMEOUT)
                    .method(request.method(), request.body() == null
                            ? HttpRequest.BodyPublishers.noBody()
                            : HttpRequest.BodyPublishers.ofString(request.body(), StandardCharsets.UTF_8));
            if (request.headers() != null) {
                for (Map.Entry<String, String> entry : request.headers().entrySet()) {
                    if (entry.getKey() != null && entry.getValue() != null) {
                        builder.header(entry.getKey(), entry.getValue());
                    }
                }
            }
            return http.sendAsync(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
                    .thenApply(response -> {
                        Map<String, List<String>> headerMap = new LinkedHashMap<>();
                        response.headers().map().forEach(headerMap::put);
                        return new RawResponse(response.statusCode(), response.body(), headerMap);
                    });
        }
    }

    // ==================== 实例 ====================

    private final String baseUrl;
    private final String fashionApiBaseUrl;
    private final Transport transport;
    private volatile String token;

    /**
     * 正式构造：从 {@code FashionSettings.apiBaseUrl} 动态推导 {@code /api/coop-rooms} 基址。
     *
     * @param fashionApiBaseUrl {@code config.json -> fashion.apiBaseUrl} 的原始值
     */
    public CoopRoomApi(String fashionApiBaseUrl) {
        this(resolveCoopBaseUrl(fashionApiBaseUrl), fashionApiBaseUrl, new HttpClientTransport());
    }

    /** 语义化别名（和 FashionSettings.apiBaseUrl 一起看更清楚）。 */
    public static CoopRoomApi fromFashionSettings(String fashionApiBaseUrl) {
        return new CoopRoomApi(fashionApiBaseUrl);
    }

    /** 单测 / 本地 HttpServer 用：直接给 coop 基址 + 可注入 Transport（可为 null 用默认）。 */
    public static CoopRoomApi forTesting(String coopBaseUrl, Transport transport) {
        return new CoopRoomApi(coopBaseUrl, "", transport == null ? new HttpClientTransport() : transport);
    }

    private CoopRoomApi(String coopBaseUrl, String fashionApiBaseUrl, Transport transport) {
        String trimmed = coopBaseUrl == null ? "" : coopBaseUrl.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        this.baseUrl = trimmed;
        this.fashionApiBaseUrl = fashionApiBaseUrl == null ? "" : fashionApiBaseUrl;
        this.transport = transport;
    }

    public String baseUrl() {
        return baseUrl;
    }

    public String fashionApiBaseUrl() {
        return fashionApiBaseUrl;
    }

    public String token() {
        return token;
    }

    public void setToken(String token) {
        this.token = token;
    }

    public boolean hasToken() {
        return token != null && !token.isBlank();
    }

    // ==================== URL 动态推导（纯函数，可单测） ====================

    /**
     * 从 {@code apiBaseUrl} 取站点根：{@code scheme://host[:port]}（不含路径、userinfo、查询串）。
     *
     * @return 站点根；入参为空 / 不是合法 http(s) 地址时返回空串（调用方据此隐藏或提示）
     */
    public static String siteRoot(String apiBaseUrl) {
        if (apiBaseUrl == null) {
            return "";
        }
        String raw = apiBaseUrl.trim();
        if (raw.isEmpty()) {
            return "";
        }
        try {
            URI uri = new URI(raw);
            String scheme = uri.getScheme();
            String host = uri.getHost();
            if (scheme == null || host == null || host.isBlank()) {
                return "";
            }
            scheme = scheme.toLowerCase(Locale.ROOT);
            if (!"http".equals(scheme) && !"https".equals(scheme)) {
                return "";
            }
            String root = scheme + "://" + host.toLowerCase(Locale.ROOT);
            int port = uri.getPort();
            return port >= 0 ? root + ":" + port : root;
        } catch (URISyntaxException e) {
            return "";
        }
    }

    /** 从时装后端 {@code apiBaseUrl} 推导合作房间 API 基址：{@code {siteRoot}/api/coop-rooms}。 */
    public static String resolveCoopBaseUrl(String fashionApiBaseUrl) {
        String root = siteRoot(fashionApiBaseUrl);
        return root.isEmpty() ? "" : root + API_PREFIX;
    }

    /** 未绑定网站账号时的「去绑定」URL：{@code {siteRoot}/fashion/bind}（不写死域名）。 */
    public static String bindUrl(String fashionApiBaseUrl) {
        String root = siteRoot(fashionApiBaseUrl);
        return root.isEmpty() ? "" : root + BIND_PATH;
    }

    /** 外链 scheme 白名单：只允许 http:// 与 https://（且有主机名）。 */
    public static boolean isAllowedExternalUrl(String url) {
        if (url == null || url.isBlank()) {
            return false;
        }
        try {
            URI uri = new URI(url.trim());
            String scheme = uri.getScheme();
            if (scheme == null) {
                return false;
            }
            scheme = scheme.toLowerCase(Locale.ROOT);
            if (!"http".equals(scheme) && !"https".equals(scheme)) {
                return false;
            }
            String host = uri.getHost();
            return host != null && !host.isBlank();
        } catch (URISyntaxException e) {
            return false;
        }
    }

    // ==================== 房间接口 ====================

    /** {@code POST /api/coop-rooms} — 创建合作房间。 */
    public CompletableFuture<CoopRoomModels.CoopRoomSummary> createRoom(String name, String password) {
        JsonObject body = new JsonObject();
        body.addProperty("name", name == null ? "" : name);
        body.addProperty("password", password == null ? "" : password);
        return send("POST", "", body).thenApply(json -> GSON.fromJson(json, CoopRoomModels.CoopRoomSummary.class));
    }

    /** {@code GET /api/coop-rooms} — 我加入 / 创建的房间列表。 */
    public CompletableFuture<List<CoopRoomModels.CoopRoomSummary>> listRooms() {
        return send("GET", "", null).thenApply(json -> {
            CoopRoomModels.CoopRoomList list = GSON.fromJson(json, CoopRoomModels.CoopRoomList.class);
            return list == null ? new ArrayList<>() : list.getRooms();
        });
    }

    /** {@code POST /api/coop-rooms/join} — 密码加入（已成员免密）。 */
    public CompletableFuture<CoopRoomModels.CoopRoomJoinResult> joinRoom(String roomId, String password) {
        JsonObject body = new JsonObject();
        body.addProperty("roomId", roomId == null ? "" : roomId);
        body.addProperty("password", password == null ? "" : password);
        return send("POST", "/join", body)
                .thenApply(json -> GSON.fromJson(json, CoopRoomModels.CoopRoomJoinResult.class));
    }

    /** {@code GET /api/coop-rooms/{room_id}} — 房间详情（成员）。 */
    public CompletableFuture<CoopRoomModels.CoopRoomSummary> getRoom(String roomId) {
        return send("GET", "/" + encodePath(roomId), null)
                .thenApply(json -> GSON.fromJson(json, CoopRoomModels.CoopRoomSummary.class));
    }

    /** {@code GET /api/coop-rooms/{room_id}/members} — 成员列表。 */
    public CompletableFuture<List<CoopRoomModels.CoopRoomMember>> listMembers(String roomId) {
        return send("GET", "/" + encodePath(roomId) + "/members", null).thenApply(json -> {
            CoopRoomModels.CoopRoomMembers members = GSON.fromJson(json, CoopRoomModels.CoopRoomMembers.class);
            return members == null ? new ArrayList<>() : members.getMembers();
        });
    }

    /** {@code POST /api/coop-rooms/{room_id}/leave} — 退出房间。 */
    public CompletableFuture<CoopRoomModels.CoopOk> leaveRoom(String roomId) {
        return send("POST", "/" + encodePath(roomId) + "/leave", new JsonObject())
                .thenApply(json -> GSON.fromJson(json, CoopRoomModels.CoopOk.class));
    }

    /** {@code POST /api/coop-rooms/{room_id}/kick} — 房主踢人。 */
    public CompletableFuture<CoopRoomModels.CoopOk> kickMember(String roomId, String userId) {
        JsonObject body = new JsonObject();
        body.addProperty("userId", userId == null ? "" : userId);
        return send("POST", "/" + encodePath(roomId) + "/kick", body)
                .thenApply(json -> GSON.fromJson(json, CoopRoomModels.CoopOk.class));
    }

    /** {@code POST /api/coop-rooms/{room_id}/password} — 房主改密。 */
    public CompletableFuture<CoopRoomModels.CoopOk> changePassword(String roomId, String password) {
        JsonObject body = new JsonObject();
        body.addProperty("password", password == null ? "" : password);
        return send("POST", "/" + encodePath(roomId) + "/password", body)
                .thenApply(json -> GSON.fromJson(json, CoopRoomModels.CoopOk.class));
    }

    /** {@code DELETE /api/coop-rooms/{room_id}} — 房主解散房间。 */
    public CompletableFuture<CoopRoomModels.CoopOk> deleteRoom(String roomId) {
        return send("DELETE", "/" + encodePath(roomId), null)
                .thenApply(json -> GSON.fromJson(json, CoopRoomModels.CoopOk.class));
    }

    // ==================== 合作范围（zones） ====================

    /** {@code GET /api/coop-rooms/{room_id}/zones} — 房间内所有成员的区（含他人）。 */
    public CompletableFuture<List<CoopRoomModels.CoopZone>> listZones(String roomId) {
        return send("GET", "/" + encodePath(roomId) + "/zones", null).thenApply(json -> {
            CoopRoomModels.CoopZoneList list = GSON.fromJson(json, CoopRoomModels.CoopZoneList.class);
            return list == null ? new ArrayList<>() : list.getZones();
        });
    }

    /** {@code POST /api/coop-rooms/{room_id}/zones} — 创建自己的合作范围（每人每房 1 个，重复 409）。 */
    public CompletableFuture<CoopRoomModels.CoopZone> createZone(String roomId, CoopRoomModels.CoopZoneWrite write) {
        JsonObject body = write == null ? new JsonObject() : GSON.toJsonTree(write).getAsJsonObject();
        return send("POST", "/" + encodePath(roomId) + "/zones", body)
                .thenApply(json -> GSON.fromJson(json, CoopRoomModels.CoopZone.class));
    }

    /** {@code PUT /api/coop-rooms/{room_id}/zones/{zone_id}} — 改自己的合作范围。 */
    public CompletableFuture<CoopRoomModels.CoopZone> updateZone(String roomId, String zoneId,
                                                               CoopRoomModels.CoopZoneWrite write) {
        JsonObject body = write == null ? new JsonObject() : GSON.toJsonTree(write).getAsJsonObject();
        return send("PUT", "/" + encodePath(roomId) + "/zones/" + encodePath(zoneId), body)
                .thenApply(json -> GSON.fromJson(json, CoopRoomModels.CoopZone.class));
    }

    /** {@code DELETE /api/coop-rooms/{room_id}/zones/{zone_id}} — 删自己的合作范围。 */
    public CompletableFuture<CoopRoomModels.CoopOk> deleteZone(String roomId, String zoneId) {
        return send("DELETE", "/" + encodePath(roomId) + "/zones/" + encodePath(zoneId), null)
                .thenApply(json -> GSON.fromJson(json, CoopRoomModels.CoopOk.class));
    }

    // ==================== 已完成坐标 ====================

    /** {@code GET .../completed?since=N} — 增量拉取（since &lt; version 才 changed=true 返回全量）。 */
    public CompletableFuture<CoopRoomModels.CoopCompletedList> getCompleted(String roomId, long since) {
        long safeSince = Math.max(0L, since);
        return send("GET", "/" + encodePath(roomId) + "/completed?since=" + safeSince, null)
                .thenApply(json -> GSON.fromJson(json, CoopRoomModels.CoopCompletedList.class));
    }

    /** {@code POST .../completed/ops} — 批量标记（baseVersion 冲突 → 409 附 latestVersion）。 */
    public CompletableFuture<CoopRoomModels.CoopCompletedOpsResult> postCompletedOps(
            String roomId, List<CoopRoomModels.CoopCompletedOp> ops, Long baseVersion) {
        JsonObject body = new JsonObject();
        body.add("ops", GSON.toJsonTree(ops == null ? new ArrayList<>() : ops));
        if (baseVersion != null) {
            body.addProperty("baseVersion", baseVersion);
        }
        return send("POST", "/" + encodePath(roomId) + "/completed/ops", body)
                .thenApply(json -> GSON.fromJson(json, CoopRoomModels.CoopCompletedOpsResult.class));
    }

    /** 不带 baseVersion 的重载（服务端不校验版本）。 */
    public CompletableFuture<CoopRoomModels.CoopCompletedOpsResult> postCompletedOps(
            String roomId, List<CoopRoomModels.CoopCompletedOp> ops) {
        return postCompletedOps(roomId, ops, null);
    }

    // ==================== 底层请求 ====================

    private CompletableFuture<JsonObject> send(String method, String path, JsonObject body) {
        return guarded(() -> {
            if (baseUrl.isBlank()) {
                return CompletableFuture.failedFuture(
                        new CoopApiException(-1, "no_base_url", "未配置合作房间后端地址（请先配置时装 apiBaseUrl）"));
            }
            String current = token;
            if (current == null || current.isBlank()) {
                return CompletableFuture.failedFuture(new CoopApiException(401, "no_token", "尚未登录时装/标点后端"));
            }
            if (!PackDownloader.isSecureUrl(baseUrl)) {
                // 明文 http（非本机回环）绝不带 Bearer：宁可直接失败，也不把凭据发到网上
                return CompletableFuture.failedFuture(
                        new CoopApiException(400, "insecure_backend", "后端地址不是 https，出于安全已停止发送登录凭据"));
            }

            Map<String, String> headers = new LinkedHashMap<>();
            headers.put("Accept", "application/json");
            headers.put("Content-Type", "application/json");
            headers.put("User-Agent", "VMTools-MarkZone");
            headers.put("Authorization", "Bearer " + current);

            String bodyText = body == null ? null : GSON.toJson(body);
            TransportRequest request = new TransportRequest(method, baseUrl + path, bodyText, headers);
            return transport.send(request).thenApply(response -> {
                if (response.status() / 100 == 2) {
                    return parseObject(response.body());
                }
                throw parseError(response.status(), response.body(), response.header("Retry-After"));
            });
        });
    }

    private static JsonObject parseObject(String text) {
        if (text == null || text.isBlank()) {
            return new JsonObject();
        }
        try {
            JsonElement element = JsonParser.parseString(text);
            return element != null && element.isJsonObject() ? element.getAsJsonObject() : new JsonObject();
        } catch (Exception e) {
            return new JsonObject();
        }
    }

    private static CompletableFuture<JsonObject> guarded(
            java.util.function.Supplier<CompletableFuture<JsonObject>> supplier) {
        try {
            return supplier.get();
        } catch (Throwable t) {
            return CompletableFuture.failedFuture(t);
        }
    }

    private static String encodePath(String segment) {
        if (segment == null || segment.isBlank()) {
            return "";
        }
        return URLEncoder.encode(segment, StandardCharsets.UTF_8).replace("+", "%20");
    }

    // ==================== 错误解析 ====================

    /**
     * 解析后端统一错误体 {@code {"detail":{"code":"...","message":"..."}}}（也兼容扁平格式）。
     *
     * <p>公开静态方法：单测直接喂 JSON 字符串断言，无需起 HTTP 服务。
     */
    public static CoopApiException parseError(int status, String bodyText, String retryAfterHeader) {
        String code = "http_" + status;
        String message = bodyText == null || bodyText.isBlank() ? ("HTTP " + status) : bodyText;
        int latestVersion = -1;
        try {
            JsonElement element = JsonParser.parseString(bodyText == null ? "" : bodyText);
            if (element != null && element.isJsonObject()) {
                JsonObject error = element.getAsJsonObject();
                JsonElement detail = error.get("detail");
                JsonObject detailObject = null;
                if (detail != null && detail.isJsonObject()) {
                    detailObject = detail.getAsJsonObject();
                } else if (detail != null && detail.isJsonPrimitive()) {
                    message = detail.getAsString();
                }
                JsonObject fields = detailObject != null ? detailObject : error;
                if (fields.has("code") && !fields.get("code").isJsonNull()) {
                    code = fields.get("code").getAsString();
                }
                if (fields.has("message") && !fields.get("message").isJsonNull()) {
                    message = fields.get("message").getAsString();
                }
                if (fields.has("latestVersion") && !fields.get("latestVersion").isJsonNull()) {
                    try {
                        latestVersion = fields.get("latestVersion").getAsInt();
                    } catch (Exception ignored) {
                        latestVersion = -1;
                    }
                }
                if (latestVersion < 0 && error.has("latestVersion") && !error.get("latestVersion").isJsonNull()) {
                    try {
                        latestVersion = error.get("latestVersion").getAsInt();
                    } catch (Exception ignored) {
                        latestVersion = -1;
                    }
                }
            }
        } catch (Exception ignored) {
            // 非 JSON 错误体：保留原文 message
        }
        return new CoopApiException(status, code, message, latestVersion, parseRetryAfterMillis(retryAfterHeader));
    }

    /** 解析 {@code Retry-After} 秒数（后端 429 的该头恒为整数秒）。解析失败返回 -1。 */
    public static long parseRetryAfterMillis(String header) {
        if (header == null || header.isBlank()) {
            return -1L;
        }
        try {
            long seconds = Long.parseLong(header.trim());
            return Math.max(0L, seconds) * 1000L;
        } catch (NumberFormatException e) {
            return -1L;
        }
    }

    /** 把任意异常剥成 {@link CoopApiException}（非 Coop 的返回 null）。 */
    public static CoopApiException unwrapApi(Throwable throwable) {
        Throwable current = throwable;
        while (current != null) {
            if (current instanceof CoopApiException api) {
                return api;
            }
            if ((current instanceof CompletionException || current instanceof ExecutionException)
                    && current.getCause() != null) {
                current = current.getCause();
                continue;
            }
            break;
        }
        return null;
    }

    /** 把错误码翻译成给玩家看的中文提示（界面 toast / 状态栏共用）。 */
    public static String describeError(Throwable throwable) {
        CoopApiException api = unwrapApi(throwable);
        if (api == null) {
            return throwable == null ? "未知错误" : throwable.toString();
        }
        String message = api.getMessage() == null ? "" : api.getMessage();
        switch (api.code()) {
            case "account_not_linked":
                return "当前 MC 账号还没有绑定网站账号，请点「去绑定」完成绑定后再用合作房间";
            case "invalid_password":
                return message.isBlank() ? "房间密码错误" : message;
            case "join_rate_limited": {
                long seconds = Math.max(1L, (api.retryAfterMillis() + 999L) / 1000L);
                return "加入尝试过于频繁，请 " + seconds + " 秒后再试";
            }
            case "zone_already_exists":
                return "你在这个合作房间已经有一个合作范围了（每个账号每房只能 1 个）";
            case "zone_not_owned":
                return "只能编辑 / 删除自己创建的合作范围";
            case "version_conflict":
                return "房间进度已被其他成员更新（最新版本 " + api.latestVersion() + "），已自动刷新，请重试";
            case "completed_limit_exceeded":
                return "该合作房间的已完成标记数量已达上限";
            case "owner_only":
                return "只有房主可以执行该操作";
            case "owner_cannot_leave":
                return "房主不能退出合作房间，请使用「解散房间」";
            case "room_not_found":
                return "合作房间不存在";
            case "not_room_member":
                return "你不是该合作房间的成员";
            case "zone_not_found":
                return "合作范围不存在";
            case "member_not_found":
                return "该用户不是此合作房间的成员";
            case "cannot_kick_owner":
                return "不能踢出房主";
            case "invalid_room_name":
                return "房间名不合法：" + message;
            case "bad_request":
                return "请求参数有误：" + message;
            case "no_token":
            case "bad_token":
            case "unauthorized":
                return "登录已过期，请重新认证";
            case "no_base_url":
                return "未配置后端地址（请先在时装设置里填 apiBaseUrl）";
            case "insecure_backend":
                return "后端地址不是 https，出于安全已停止发送登录凭据";
            default:
                return message.isBlank() ? api.code() : message;
        }
    }

    // ==================== 异常 ====================

    /** 后端返回的非 2xx 响应（含 409 version_conflict 的 latestVersion 与 429 的 Retry-After）。 */
    public static final class CoopApiException extends RuntimeException {
        private final int status;
        private final String code;
        private final int latestVersion;
        private final long retryAfterMillis;

        public CoopApiException(int status, String code, String message) {
            this(status, code, message, -1, -1L);
        }

        public CoopApiException(int status, String code, String message, int latestVersion, long retryAfterMillis) {
            super(message == null ? code : message);
            this.status = status;
            this.code = code == null ? "unknown" : code;
            this.latestVersion = latestVersion;
            this.retryAfterMillis = retryAfterMillis;
        }

        public int status() {
            return status;
        }

        public String code() {
            return code;
        }

        /** 409 version_conflict 时后端附带的 latestVersion；没有则为 -1。 */
        public int latestVersion() {
            return latestVersion;
        }

        /** 429 join_rate_limited 时由 Retry-After 换算的毫秒；没有则为 -1。 */
        public long retryAfterMillis() {
            return retryAfterMillis;
        }

        public boolean isAccountNotLinked() {
            return status == 403 && "account_not_linked".equals(code);
        }

        public boolean isVersionConflict() {
            return status == 409 && "version_conflict".equals(code);
        }

        public boolean hasCode(String expected) {
            return expected != null && expected.equals(code);
        }

        public boolean needsReauth() {
            return status == 401 || "unauthorized".equals(code) || "bad_token".equals(code)
                    || "no_token".equals(code);
        }

        @Override
        public String toString() {
            return "CoopApiException[" + status + " " + code + ": " + getMessage() + "]";
        }
    }
}
