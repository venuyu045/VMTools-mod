package com.venus.tools.markzone;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link CoopRoomApi} 的纯逻辑单测：
 * URL 动态推导（不写死域名）、错误解析（403/429/409/413）、全量端点方法/路径、
 * 以及用 JDK 自带 HttpServer 打的本地桩（零外网依赖）。
 */
class CoopRoomApiTest {

    private static final String COOP_BASE = "https://box.example/api/coop-rooms";

    // ==================== 可注入 Transport 的假实现 ====================

    static final class FakeTransport implements CoopRoomApi.Transport {
        final List<CoopRoomApi.TransportRequest> requests = new ArrayList<>();
        final ArrayDeque<Object> queue = new ArrayDeque<>();

        void add(CoopRoomApi.RawResponse response) {
            queue.add(response);
        }

        void addFuture(CompletableFuture<CoopRoomApi.RawResponse> future) {
            queue.add(future);
        }

        @Override
        @SuppressWarnings("unchecked")
        public CompletableFuture<CoopRoomApi.RawResponse> send(CoopRoomApi.TransportRequest request) {
            requests.add(request);
            Object next = queue.poll();
            if (next instanceof CoopRoomApi.RawResponse response) {
                return CompletableFuture.completedFuture(response);
            }
            if (next instanceof CompletableFuture<?> future) {
                return (CompletableFuture<CoopRoomApi.RawResponse>) future;
            }
            return CompletableFuture.failedFuture(new IllegalStateException("没有预置响应: " + request.url()));
        }
    }

    static CoopRoomApi.RawResponse json(int status, String body) {
        return new CoopRoomApi.RawResponse(status, body, Map.of());
    }

    static CoopRoomApi.RawResponse json(int status, String body, Map<String, List<String>> headers) {
        return new CoopRoomApi.RawResponse(status, body, headers);
    }

    private static CoopRoomApi newApi(FakeTransport fake) {
        CoopRoomApi api = CoopRoomApi.forTesting(COOP_BASE, fake);
        api.setToken("tk");
        return api;
    }

    // ==================== URL 动态推导 ====================

    @Test
    void apiBaseUrl动态推导站点根与coop前缀_绝不写死域名() {
        assertEquals("https://host", CoopRoomApi.siteRoot("https://host/api/fashion"));
        assertEquals("https://host/api/coop-rooms",
                CoopRoomApi.resolveCoopBaseUrl("https://host/api/fashion"));
        assertEquals("https://host/api/coop-rooms",
                CoopRoomApi.resolveCoopBaseUrl("https://host/api"));
        assertEquals("https://host/fashion/bind",
                CoopRoomApi.bindUrl("https://host/api/fashion"));

        assertEquals("https://host:8443", CoopRoomApi.siteRoot("HTTPS://Host:8443/api/fashion/"));
        assertEquals("https://host:8443/api/coop-rooms",
                CoopRoomApi.resolveCoopBaseUrl("HTTPS://Host:8443/api/fashion/"));
        assertEquals("http://127.0.0.1:8000/api/coop-rooms",
                CoopRoomApi.resolveCoopBaseUrl("http://127.0.0.1:8000/api/fashion"));

        assertEquals("", CoopRoomApi.siteRoot(null));
        assertEquals("", CoopRoomApi.siteRoot(""));
        assertEquals("", CoopRoomApi.siteRoot("not a url"));
        assertEquals("", CoopRoomApi.siteRoot("ftp://host/api/fashion"));
        assertEquals("", CoopRoomApi.resolveCoopBaseUrl(""));
        assertEquals("", CoopRoomApi.bindUrl(""));
    }

    @Test
    void 外链scheme白名单只允许http与https() {
        assertTrue(CoopRoomApi.isAllowedExternalUrl("https://host/fashion/bind"));
        assertTrue(CoopRoomApi.isAllowedExternalUrl("http://host/fashion/bind"));
        assertFalse(CoopRoomApi.isAllowedExternalUrl("javascript:alert(1)"));
        assertFalse(CoopRoomApi.isAllowedExternalUrl("file:///etc/passwd"));
        assertFalse(CoopRoomApi.isAllowedExternalUrl(""));
        assertFalse(CoopRoomApi.isAllowedExternalUrl(null));
    }

    // ==================== 错误解析 ====================

    @Test
    void 错误解析_403_account_not_linked() {
        CoopRoomApi.CoopApiException e = CoopRoomApi.parseError(403,
                "{\"detail\":{\"code\":\"account_not_linked\",\"message\":\"请先绑定网站账号后使用合作房间\"}}", null);
        assertEquals(403, e.status());
        assertEquals("account_not_linked", e.code());
        assertTrue(e.isAccountNotLinked());
        assertTrue(e.getMessage().contains("绑定"));
    }

    @Test
    void 错误解析_429_join_rate_limited读取RetryAfter() {
        CoopRoomApi.CoopApiException e = CoopRoomApi.parseError(429,
                "{\"detail\":{\"code\":\"join_rate_limited\",\"message\":\"加入尝试过于频繁，请稍后再试\"}}", "30");
        assertEquals(429, e.status());
        assertEquals("join_rate_limited", e.code());
        assertEquals(30000L, e.retryAfterMillis());
        String text = CoopRoomApi.describeError(e);
        assertTrue(text.contains("30"), "提示里应带 Retry-After 秒数: " + text);
    }

    @Test
    void 错误解析_409_version_conflict带latestVersion() {
        CoopRoomApi.CoopApiException e = CoopRoomApi.parseError(409,
                "{\"detail\":{\"code\":\"version_conflict\",\"message\":\"版本冲突\",\"latestVersion\":7}}", null);
        assertEquals(409, e.status());
        assertTrue(e.isVersionConflict());
        assertEquals(7, e.latestVersion());
    }

    @Test
    void 错误解析_409_zone_already_exists与403_zone_not_owned与413完成上限() {
        CoopRoomApi.CoopApiException exists = CoopRoomApi.parseError(409,
                "{\"detail\":{\"code\":\"zone_already_exists\",\"message\":\"每人每房只能 1 个\"}}", null);
        assertEquals("zone_already_exists", exists.code());
        assertEquals(409, exists.status());

        CoopRoomApi.CoopApiException notOwned = CoopRoomApi.parseError(403,
                "{\"detail\":{\"code\":\"zone_not_owned\",\"message\":\"只能编辑自己的\"}}", null);
        assertEquals("zone_not_owned", notOwned.code());
        assertEquals(403, notOwned.status());

        CoopRoomApi.CoopApiException limit = CoopRoomApi.parseError(413,
                "{\"detail\":{\"code\":\"completed_limit_exceeded\",\"message\":\"已达上限\"}}", null);
        assertEquals("completed_limit_exceeded", limit.code());
        assertTrue(CoopRoomApi.describeError(limit).contains("上限"));
    }

    @Test
    void 非JSON错误体也能解析不抛异常() {
        CoopRoomApi.CoopApiException e = CoopRoomApi.parseError(502, "<html>bad gateway</html>", null);
        assertEquals(502, e.status());
        assertEquals("http_502", e.code());
        assertNotNull(e.getMessage());
    }

    // ==================== 全量端点：方法 / 路径 / 请求体 ====================

    private static JsonObject bodyOf(CoopRoomApi.TransportRequest request) {
        return JsonParser.parseString(request.body()).getAsJsonObject();
    }

    @Test
    void 全量端点调用_方法路径请求体与返回解析正确() {
        FakeTransport fake = new FakeTransport();
        CoopRoomApi api = newApi(fake);
        String summaryJson = "{\"roomId\":\"r1\",\"name\":\"房\",\"role\":\"owner\","
                + "\"ownerUserId\":\"u1\",\"memberCount\":2,\"progressVersion\":3}";

        // 1 create
        fake.add(json(201, summaryJson));
        CoopRoomModels.CoopRoomSummary created = api.createRoom("房1", "pw").join();
        assertEquals("r1", created.getRoomId());
        assertEquals(3L, created.getProgressVersion());
        assertEquals("POST", fake.requests.get(0).method());
        assertEquals(COOP_BASE, fake.requests.get(0).url());
        assertEquals("Bearer tk", fake.requests.get(0).headers().get("Authorization"));
        assertEquals("房1", bodyOf(fake.requests.get(0)).get("name").getAsString());

        // 2 list
        fake.add(json(200, "{\"rooms\":[" + summaryJson + "]}"));
        assertEquals(1, api.listRooms().join().size());
        assertEquals("GET", fake.requests.get(1).method());

        // 3 join
        fake.add(json(200, "{\"roomId\":\"r1\",\"name\":\"房\",\"role\":\"member\",\"alreadyMember\":false}"));
        assertFalse(api.joinRoom("r1", "pw").join().isAlreadyMember());
        assertEquals(COOP_BASE + "/join", fake.requests.get(2).url());

        // 4 get
        fake.add(json(200, summaryJson));
        assertEquals("r1", api.getRoom("r1").join().getRoomId());
        assertEquals(COOP_BASE + "/r1", fake.requests.get(3).url());

        // 5 members
        fake.add(json(200, "{\"members\":[{\"userId\":\"u1\",\"role\":\"owner\",\"joinedAt\":\"t\"}]}"));
        assertEquals(1, api.listMembers("r1").join().size());
        assertEquals(COOP_BASE + "/r1/members", fake.requests.get(4).url());

        // 6 leave
        fake.add(json(200, "{\"ok\":true}"));
        api.leaveRoom("r1").join();
        assertEquals("POST", fake.requests.get(5).method());
        assertEquals(COOP_BASE + "/r1/leave", fake.requests.get(5).url());

        // 7 kick
        fake.add(json(200, "{\"ok\":true}"));
        api.kickMember("r1", "u2").join();
        assertEquals("u2", bodyOf(fake.requests.get(6)).get("userId").getAsString());
        assertEquals(COOP_BASE + "/r1/kick", fake.requests.get(6).url());

        // 8 password
        fake.add(json(200, "{\"ok\":true}"));
        api.changePassword("r1", "newpw").join();
        assertEquals("newpw", bodyOf(fake.requests.get(7)).get("password").getAsString());
        assertEquals(COOP_BASE + "/r1/password", fake.requests.get(7).url());

        // 9 deleteRoom
        fake.add(json(200, "{\"ok\":true}"));
        api.deleteRoom("r1").join();
        assertEquals("DELETE", fake.requests.get(8).method());
        assertEquals(COOP_BASE + "/r1", fake.requests.get(8).url());

        // 10 listZones
        String zoneJson = "{\"id\":\"z1\",\"roomId\":\"r1\",\"dimension\":\"minecraft:overworld\","
                + "\"ownerUserId\":\"u1\",\"name\":\"我的区\",\"scopeMode\":\"BOX\","
                + "\"pos1\":\"0,64,0\",\"pos2\":\"2,66,2\",\"radius\":null}";
        fake.add(json(200, "{\"zones\":[" + zoneJson + "]}"));
        assertEquals(1, api.listZones("r1").join().size());
        assertEquals(COOP_BASE + "/r1/zones", fake.requests.get(9).url());

        // 11 createZone
        fake.add(json(201, zoneJson));
        CoopRoomModels.CoopZoneWrite write = new CoopRoomModels.CoopZoneWrite(
                "minecraft:overworld", "我的区", MarkZoneScopeMode.BOX, "0,64,0", "2,66,2", null);
        api.createZone("r1", write).join();
        assertEquals("POST", fake.requests.get(10).method());
        assertEquals("BOX", bodyOf(fake.requests.get(10)).get("scopeMode").getAsString());

        // 12 updateZone
        fake.add(json(200, zoneJson));
        api.updateZone("r1", "z1", write).join();
        assertEquals("PUT", fake.requests.get(11).method());
        assertEquals(COOP_BASE + "/r1/zones/z1", fake.requests.get(11).url());

        // 13 deleteZone
        fake.add(json(200, "{\"ok\":true}"));
        api.deleteZone("r1", "z1").join();
        assertEquals("DELETE", fake.requests.get(12).method());
        assertEquals(COOP_BASE + "/r1/zones/z1", fake.requests.get(12).url());

        // 14 getCompleted(since)
        fake.add(json(200, "{\"roomId\":\"r1\",\"version\":5,\"changed\":true,\"count\":1,"
                + "\"entries\":[{\"zoneId\":\"z1\",\"dimension\":\"minecraft:overworld\","
                + "\"x\":1,\"y\":2,\"z\":3,\"completedBy\":\"u1\"}]}"));
        CoopRoomModels.CoopCompletedList completed = api.getCompleted("r1", 42).join();
        assertTrue(completed.isChanged());
        assertEquals(5L, completed.getVersion());
        assertEquals(1, completed.getEntries().size());
        assertEquals(COOP_BASE + "/r1/completed?since=42", fake.requests.get(13).url());

        // 15 postCompletedOps(baseVersion)
        fake.add(json(200, "{\"roomId\":\"r1\",\"version\":6,\"changed\":true,\"applied\":1,\"count\":2}"));
        CoopRoomModels.CoopCompletedOp op = CoopRoomModels.CoopCompletedOp.markCompleted("z1", List.of("1,2,3"));
        CoopRoomModels.CoopCompletedOpsResult result = api.postCompletedOps("r1", List.of(op), 5L).join();
        assertEquals(6L, result.getVersion());
        assertEquals(1, result.getApplied());
        JsonObject opBody = bodyOf(fake.requests.get(14));
        assertEquals(5, opBody.get("baseVersion").getAsInt());
        assertEquals("mark_completed", opBody.getAsJsonArray("ops").get(0).getAsJsonObject().get("op").getAsString());
        assertEquals(COOP_BASE + "/r1/completed/ops", fake.requests.get(14).url());

        assertEquals(15, fake.requests.size());
    }

    @Test
    void 未登录或非安全地址时发请求应失败为CoopApiException() {
        FakeTransport fake = new FakeTransport();
        CoopRoomApi noToken = CoopRoomApi.forTesting(COOP_BASE, fake);
        assertThrows(java.util.concurrent.CompletionException.class, () -> noToken.listRooms().join());
        assertTrue(fake.requests.isEmpty());

        CoopRoomApi insecure = CoopRoomApi.forTesting("http://example.com/api/coop-rooms", fake);
        insecure.setToken("tk");
        assertThrows(java.util.concurrent.CompletionException.class, () -> insecure.listRooms().join());
    }

    // ==================== 本地 HttpServer 桩（零外网） ====================

    @Test
    void 本地HttpServer桩可跑通真实HttpClient链路() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/coop-rooms", exchange -> {
            String path = exchange.getRequestURI().getPath();
            String auth = exchange.getRequestHeaders().getFirst("Authorization");
            String body = exchange.getRequestBody().readAllBytes().length + "";
            try {
                if ("/api/coop-rooms".equals(path) && "GET".equals(exchange.getRequestMethod())) {
                    assertTrue("Bearer local-token".equals(auth));
                    writeJson(exchange, 200, "{\"rooms\":[{\"roomId\":\"local-room\",\"name\":\"本地房\","
                            + "\"role\":\"owner\",\"ownerUserId\":\"u1\",\"memberCount\":1,\"progressVersion\":0}]}");
                } else if ("/api/coop-rooms/local-room/completed".equals(path)) {
                    writeJson(exchange, 200, "{\"roomId\":\"local-room\",\"version\":1,\"changed\":true,"
                            + "\"count\":0,\"entries\":[]}");
                } else {
                    writeJson(exchange, 404, "{\"detail\":{\"code\":\"not_found\",\"message\":\"no\"}}");
                }
            } catch (Throwable t) {
                writeJson(exchange, 500, "{\"detail\":{\"code\":\"test_error\",\"message\":\"\"}}");
            }
        });
        server.start();
        try {
            int port = server.getAddress().getPort();
            CoopRoomApi api = CoopRoomApi.forTesting("http://127.0.0.1:" + port + "/api/coop-rooms", null);
            api.setToken("local-token");
            List<CoopRoomModels.CoopRoomSummary> rooms = api.listRooms().get(5, TimeUnit.SECONDS);
            assertEquals(1, rooms.size());
            assertEquals("local-room", rooms.get(0).getRoomId());
            assertEquals(1L, api.getCompleted("local-room", 0).get(5, TimeUnit.SECONDS).getVersion());
        } finally {
            server.stop(0);
        }
    }

    private static void writeJson(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }
}
