package com.venus.tools.warehouse;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.venus.tools.ToolsClient;
import com.venus.tools.common.config.ToolsConfig;
import com.venus.tools.common.util.FuzzyMatcher;
import com.venus.tools.fashion.sync.SyncService;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * VMTools 网站仓库物品搜索异步客户端。
 *
 * <p>复用 {@code GET /api/warehouses/items/search?q=...&limit=...}（公开只读接口，无需额外登录）。
 * 当用户输入跨字模糊查询（例如「钻块」「深层 钻」）导致服务端连续 {@code LIKE} 返回空列表时，
 * 自动提取锚点词二次请求并在客户端使用 {@link FuzzyMatcher} 进行模糊匹配与排序，无需改动后端。
 */
public final class WarehouseSearchClient {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(8);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(12);
    private static final int PRIMARY_LIMIT = 80;
    private static final int FALLBACK_LIMIT = 200;

    private static final WarehouseSearchClient INSTANCE = new WarehouseSearchClient();

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(CONNECT_TIMEOUT)
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    private WarehouseSearchClient() {
    }

    public static WarehouseSearchClient getInstance() {
        return INSTANCE;
    }

    /** 解析当前生效的仓库 API 基址（例如 {@code https://www.venusyu045.cn/api/warehouses}）。 */
    public static String resolveBaseUrl() {
        ToolsClient client = ToolsClient.getInstance();
        ToolsConfig cfg = client == null ? null : client.getConfig();
        if (cfg == null) {
            return "";
        }
        return cfg.getTechnical().resolveWarehouseApiBaseUrl(cfg.getFashion().getApiBaseUrl());
    }

    /** 异步搜索仓库物品（含跨字模糊锚点回退）。 */
    public CompletableFuture<WarehouseSearchModels.SearchResponse> search(String rawQuery) {
        String query = rawQuery == null ? "" : rawQuery.trim();
        if (query.isEmpty()) {
            return CompletableFuture.completedFuture(new WarehouseSearchModels.SearchResponse(List.of(), 0, false));
        }
        String baseUrl = resolveBaseUrl();
        if (baseUrl.isBlank()) {
            return CompletableFuture.failedFuture(new IllegalStateException("未配置 VMTools 网站后端地址"));
        }

        return fetchItems(baseUrl, query, PRIMARY_LIMIT).thenCompose(primary -> {
            List<WarehouseSearchModels.ItemResult> ranked = WarehouseSearchModels.filterAndRank(primary, query);
            if (!ranked.isEmpty()) {
                return CompletableFuture.completedFuture(
                        new WarehouseSearchModels.SearchResponse(ranked, ranked.size(), false));
            }
            String anchor = FuzzyMatcher.extractSearchAnchor(query);
            String normQuery = FuzzyMatcher.normalize(query);
            if (anchor.isEmpty() || anchor.equalsIgnoreCase(normQuery)) {
                return CompletableFuture.completedFuture(
                        new WarehouseSearchModels.SearchResponse(List.of(), 0, false));
            }
            return fetchItems(baseUrl, anchor, FALLBACK_LIMIT).thenApply(candidates -> {
                List<WarehouseSearchModels.ItemResult> filtered =
                        WarehouseSearchModels.filterAndRank(candidates, query);
                return new WarehouseSearchModels.SearchResponse(filtered, filtered.size(), true);
            });
        });
    }

    private CompletableFuture<List<WarehouseSearchModels.ItemResult>> fetchItems(
            String baseUrl, String query, int limit) {
        String encoded = URLEncoder.encode(query, StandardCharsets.UTF_8);
        URI uri;
        try {
            uri = URI.create(baseUrl + "/items/search?q=" + encoded + "&limit=" + limit);
        } catch (Exception e) {
            return CompletableFuture.failedFuture(new IllegalArgumentException("仓库搜索地址格式无效: " + baseUrl, e));
        }
        HttpRequest req = HttpRequest.newBuilder(uri)
                .timeout(REQUEST_TIMEOUT)
                .header("Accept", "application/json")
                .header("User-Agent", "VMTools/" + ToolsClient.version())
                .GET()
                .build();
        return http.sendAsync(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
                .thenApply(resp -> {
                    int code = resp.statusCode();
                    if (code / 100 != 2) {
                        throw new IllegalStateException("网站接口返回 HTTP " + code);
                    }
                    String body = resp.body();
                    if (body == null || body.isBlank()) {
                        return List.of();
                    }
                    JsonObject json = JsonParser.parseString(body).getAsJsonObject();
                    return WarehouseSearchModels.parseItems(json);
                });
    }

    /**
     * 异步上报单箱内容快照到 {@code POST /api/warehouses/containers/report}（Plan A）。
     *
     * <p>未登录 / 同步关闭 / 未配置地址时静默跳过，绝不干扰玩家游戏。
     */
    public void reportContainer(
            int anchorX, int anchorY, int anchorZ,
            Integer partnerX, Integer partnerY, Integer partnerZ,
            String dimension,
            List<WarehouseContainerReporter.ReportedItem> items
    ) {
        String baseUrl = resolveBaseUrl();
        if (baseUrl.isBlank()) {
            return;
        }
        SyncService sync = SyncService.getInstance();
        if (sync == null || !sync.isEnabled()) {
            return;
        }
        sync.ensureSession().thenCompose(session -> {
            String token = session == null ? "" : session.token();
            if (token == null || token.isBlank()) {
                return CompletableFuture.completedFuture(null);
            }
            JsonObject body = new JsonObject();
            body.addProperty("x", anchorX);
            body.addProperty("y", anchorY);
            body.addProperty("z", anchorZ);
            if (partnerX != null && partnerY != null && partnerZ != null) {
                body.addProperty("partner_x", partnerX);
                body.addProperty("partner_y", partnerY);
                body.addProperty("partner_z", partnerZ);
            }
            body.addProperty("dimension", dimension == null ? "minecraft:overworld" : dimension);
            JsonArray arr = new JsonArray();
            if (items != null) {
                for (WarehouseContainerReporter.ReportedItem it : items) {
                    if (it == null || it.count() <= 0 || it.itemId() == null || it.itemId().isBlank()) {
                        continue;
                    }
                    JsonObject obj = new JsonObject();
                    obj.addProperty("item_id", it.itemId());
                    obj.addProperty("display_name", it.displayName() == null ? "" : it.displayName());
                    obj.addProperty("count", it.count());
                    arr.add(obj);
                }
            }
            body.add("items", arr);

            URI uri;
            try {
                uri = URI.create(baseUrl + "/containers/report");
            } catch (Exception e) {
                return CompletableFuture.completedFuture(null);
            }
            HttpRequest req = HttpRequest.newBuilder(uri)
                    .timeout(REQUEST_TIMEOUT)
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json")
                    .header("Authorization", "Bearer " + token)
                    .header("User-Agent", "VMTools/" + ToolsClient.version())
                    .POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8))
                    .build();
            return http.sendAsync(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
                    .thenAccept(resp -> {
                        if (resp.statusCode() / 100 != 2) {
                            ToolsClient.LOGGER.debug("仓库容器增量上报返回 HTTP {}: pos=({},{},{})",
                                    resp.statusCode(), anchorX, anchorY, anchorZ);
                        }
                    });
        }).exceptionally(err -> {
            ToolsClient.LOGGER.debug("仓库容器增量上报失败（忽略）: {}", err.toString());
            return null;
        });
    }

    public void close() {
        try {
            http.shutdownNow();
        } catch (Throwable t) {
            ToolsClient.LOGGER.debug("关闭仓库搜索 HttpClient 失败（忽略）: {}", t.toString());
        }
    }
}
