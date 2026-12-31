package com.venus.tools.common.sync;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.venus.tools.fashion.net.PackDownloader;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;

/**
 * R10 设置同步的 HTTP 客户端（{@code /api/mod/settings}）。
 *
 * <p>鉴权复用时装 token（{@code FashionAuth.Session.token}，{@code Authorization: Bearer ...}）。
 * URL 由配置的 {@code apiBaseUrl} 用 {@link SettingsSyncService#buildEndpoint(String)} 推导，
 * <b>绝不写死域名</b>。
 *
 * <p>只返回 {@link Response}（状态码 + JSON），不抛业务异常：
 * 409 的 {@code detail.latest} 由 {@link SettingsSyncService#parseConflict(JsonObject)} 解析；
 * 403 {@code account_not_linked} 由调用方按业务处理。
 */
public final class SettingsSyncApi {

    private static final Gson GSON = new Gson();
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(15);

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            // 不跟随重定向：Authorization: Bearer 不能被 302 带到另一个 host
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    private final String endpoint;

    public SettingsSyncApi(String apiBaseUrl) {
        this.endpoint = SettingsSyncService.buildEndpoint(apiBaseUrl);
    }

    public String endpoint() {
        return endpoint;
    }

    /** 一次 HTTP 响应（状态码 + 已解析的 JSON；空 body → {}）。 */
    public record Response(int status, JsonObject body) {
        public boolean ok() {
            return status >= 200 && status < 300;
        }

        public String code() {
            if (body == null) {
                return "";
            }
            try {
                if (body.has("detail") && body.get("detail").isJsonObject()) {
                    JsonObject detail = body.getAsJsonObject("detail");
                    if (detail.has("code") && !detail.get("code").isJsonNull()) {
                        return detail.get("code").getAsString();
                    }
                }
                if (body.has("code") && !body.get("code").isJsonNull()) {
                    return body.get("code").getAsString();
                }
            } catch (Exception ignored) {
                // 非标准错误体
            }
            return "";
        }
    }

    /** GET /api/mod/settings */
    public CompletableFuture<Response> fetch(String token) {
        if (endpoint.isBlank()) {
            return CompletableFuture.failedFuture(new IllegalArgumentException("未配置后端地址"));
        }
        if (token != null && !token.isBlank() && !PackDownloader.isSecureUrl(endpoint)) {
            return CompletableFuture.failedFuture(
                    new IllegalArgumentException("后端地址不是 https（本机回环除外），已停止发送登录凭据"));
        }
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(endpoint))
                    .timeout(REQUEST_TIMEOUT)
                    .header("Accept", "application/json")
                    .header("User-Agent", "VMTools")
                    .GET();
            addToken(builder, token);
            return http.sendAsync(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
                    .thenApply(SettingsSyncApi::toResponse);
        } catch (Exception e) {
            return CompletableFuture.failedFuture(e);
        }
    }

    /** PUT /api/mod/settings，body={baseVersion,schemaVersion,settings}。 */
    public CompletableFuture<Response> push(String token, int baseVersion, int schemaVersion, JsonObject settings) {
        if (endpoint.isBlank()) {
            return CompletableFuture.failedFuture(new IllegalArgumentException("未配置后端地址"));
        }
        if (token != null && !token.isBlank() && !PackDownloader.isSecureUrl(endpoint)) {
            return CompletableFuture.failedFuture(
                    new IllegalArgumentException("后端地址不是 https（本机回环除外），已停止发送登录凭据"));
        }
        try {
            JsonObject body = new JsonObject();
            body.addProperty("baseVersion", baseVersion);
            body.addProperty("schemaVersion", schemaVersion);
            body.add("settings", settings == null ? new JsonObject() : settings);
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(endpoint))
                    .timeout(REQUEST_TIMEOUT)
                    .header("Accept", "application/json")
                    .header("Content-Type", "application/json")
                    .header("User-Agent", "VMTools")
                    .PUT(HttpRequest.BodyPublishers.ofString(GSON.toJson(body), StandardCharsets.UTF_8));
            addToken(builder, token);
            return http.sendAsync(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
                    .thenApply(SettingsSyncApi::toResponse);
        } catch (Exception e) {
            return CompletableFuture.failedFuture(e);
        }
    }

    private static void addToken(HttpRequest.Builder builder, String token) {
        if (token != null && !token.isBlank()) {
            builder.header("Authorization", "Bearer " + token);
        }
    }

    private static Response toResponse(HttpResponse<String> response) {
        String text = response.body();
        if (text == null || text.isBlank()) {
            return new Response(response.statusCode(), new JsonObject());
        }
        try {
            return new Response(response.statusCode(), JsonParser.parseString(text).getAsJsonObject());
        } catch (Exception e) {
            return new Response(response.statusCode(), new JsonObject());
        }
    }

    /** 关闭底层 HttpClient（配置重载 / 退出时）。 */
    public void close() {
        try {
            http.shutdownNow();
        } catch (Throwable ignored) {
            // ignore
        }
    }
}
