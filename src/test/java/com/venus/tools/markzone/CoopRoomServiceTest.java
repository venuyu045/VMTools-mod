package com.venus.tools.markzone;

import com.google.gson.Gson;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link CoopRoomService} 的纯逻辑单测：
 * 切房立即清空缓存绝不串房、退房清空、409 version_conflict 自动拉最新后重放、
 * 403 account_not_linked 引导状态与绑定 URL、429 Retry-After 提示、CoopRoomState 守卫。
 */
class CoopRoomServiceTest {

    static final class Script implements CoopRoomApi.Transport {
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
            return CompletableFuture.failedFuture(new IllegalStateException("无预置响应: " + request.url()));
        }
    }

    static CoopRoomApi.RawResponse resp(int status, String body) {
        return new CoopRoomApi.RawResponse(status, body, Map.of());
    }

    static CoopRoomApi.RawResponse resp(int status, String body, Map<String, List<String>> headers) {
        return new CoopRoomApi.RawResponse(status, body, headers);
    }

    private static String summary(String roomId, String name, String role, String owner, long version) {
        return "{\"roomId\":\"" + roomId + "\",\"name\":\"" + name + "\",\"role\":\"" + role
                + "\",\"ownerUserId\":\"" + owner + "\",\"memberCount\":1,\"progressVersion\":" + version + "}";
    }

    private static String zonesJson(String roomId, String zoneId) {
        return "{\"zones\":[{\"id\":\"" + zoneId + "\",\"roomId\":\"" + roomId
                + "\",\"dimension\":\"minecraft:overworld\",\"ownerUserId\":\"u1\",\"name\":\"区\","
                + "\"scopeMode\":\"BOX\",\"pos1\":\"0,64,0\",\"pos2\":\"2,66,2\"}]}";
    }

    private static String completedJson(String roomId, long version, String zoneId) {
        return "{\"roomId\":\"" + roomId + "\",\"version\":" + version + ",\"changed\":true,\"count\":1,"
                + "\"entries\":[{\"zoneId\":\"" + zoneId + "\",\"dimension\":\"minecraft:overworld\","
                + "\"x\":1,\"y\":2,\"z\":3,\"completedBy\":\"u1\"}]}";
    }

    private static CoopRoomService newService(Script script) {
        CoopRoomApi api = CoopRoomApi.forTesting("https://host/api/coop-rooms", script);
        api.setToken("tk");
        return new CoopRoomService(api, "https://host/api/fashion");
    }

    // ==================== 切房清空缓存：绝不串房 ====================

    @Test
    void 切房立即清空缓存_旧房数据绝不带进新房(@TempDir Path dir) throws Exception {
        Script script = new Script();
        CoopRoomService service = newService(script);

        // --- roomA 正常进入并载入内容 ---
        script.add(resp(200, summary("roomA", "A 房", "owner", "u1", 2)));
        script.add(resp(200, "{\"members\":[{\"userId\":\"u1\",\"role\":\"owner\"}]}"));
        script.add(resp(200, zonesJson("roomA", "zA")));
        script.add(resp(200, completedJson("roomA", 2, "zA")));
        CoopRoomModels.CoopRoomSummary a = service.switchToRoom("roomA").get(3, TimeUnit.SECONDS);
        assertEquals("roomA", a.getRoomId());
        assertEquals("roomA", service.state().roomId());
        assertEquals(1, service.state().zones().size());
        assertEquals("zA", service.state().zones().get(0).getId());
        assertEquals(2L, service.state().version());
        assertEquals(1, service.state().completed().size());

        // --- 切到 roomB：GET 还没返回时，旧缓存必须已经清空（同步 clearActiveRoom）---
        CompletableFuture<CoopRoomApi.RawResponse> gate = new CompletableFuture<>();
        script.addFuture(gate);
        CompletableFuture<CoopRoomModels.CoopRoomSummary> switching = service.switchToRoom("roomB");

        assertEquals("", service.state().roomId(), "切房瞬间 roomId 必须先清空");
        assertEquals(0L, service.state().version(), "切房瞬间 version 必须清零");
        assertTrue(service.state().zones().isEmpty(), "切房瞬间 zones 必须清空");
        assertTrue(service.state().completed().isEmpty(), "切房瞬间 completed 必须清空");
        assertNull(service.activeRoom());

        // 现在才让 roomB 的 getRoom 响应回来，并排好后续 3 个请求的响应
        script.add(resp(200, "{\"members\":[]}"));
        script.add(resp(200, zonesJson("roomB", "zB")));
        script.add(resp(200, completedJson("roomB", 4, "zB")));
        gate.complete(resp(200, summary("roomB", "B 房", "member", "u0", 4)));

        CoopRoomModels.CoopRoomSummary b = switching.get(3, TimeUnit.SECONDS);
        assertEquals("roomB", b.getRoomId());
        assertEquals("roomB", service.state().roomId());
        assertEquals(1, service.state().zones().size());
        assertEquals("zB", service.state().zones().get(0).getId());
        for (CoopRoomModels.CoopZone zone : service.state().zones()) {
            assertFalse("zA".equals(zone.getId()), "A 房的 zone 绝不能出现在 B 房");
            assertEquals("roomB", zone.getRoomId());
        }
        assertEquals(4L, service.state().version());

        // --- 退房：立即清空内存 ---
        script.add(resp(200, "{\"ok\":true}"));
        service.leaveRoom("roomB").get(3, TimeUnit.SECONDS);
        assertEquals("", service.state().roomId());
        assertEquals(0L, service.state().version());
        assertTrue(service.state().zones().isEmpty());
        assertTrue(service.state().completed().isEmpty());
        assertNull(service.activeRoom());
    }

    @Test
    void 切房清空后缓存文件也不含旧房内容(@TempDir Path dir) throws Exception {
        Script script = new Script();
        Path cacheFile = dir.resolve("markzones_coop_cache.json");
        CoopRoomApi api = CoopRoomApi.forTesting("https://host/api/coop-rooms", script);
        api.setToken("tk");
        CoopRoomService service = new CoopRoomService(api, "https://host/api/fashion", cacheFile);

        script.add(resp(200, summary("roomA", "A 房", "owner", "u1", 1)));
        script.add(resp(200, "{\"members\":[]}"));
        script.add(resp(200, zonesJson("roomA", "zA")));
        script.add(resp(200, completedJson("roomA", 1, "zA")));
        service.switchToRoom("roomA").get(3, TimeUnit.SECONDS);
        assertTrue(Files.exists(cacheFile));
        assertTrue(Files.readString(cacheFile).contains("roomA"));

        CompletableFuture<CoopRoomApi.RawResponse> gate = new CompletableFuture<>();
        script.addFuture(gate);
        service.switchToRoom("roomB");
        String cleared = Files.readString(cacheFile);
        assertFalse(cleared.contains("roomA"), "清空后缓存文件不得再有上一房间内容");
        assertFalse(cleared.contains("zA"));
    }

    // ==================== 409 version_conflict 自动拿 latestVersion 重放 ops ====================

    @Test
    void 版本冲突409_version_conflict会拉最新latestVersion后重放ops() throws Exception {
        Script script = new Script();
        CoopRoomService service = newService(script);

        // 进入 room r1，version=2
        script.add(resp(200, summary("r1", "R 房", "owner", "u1", 2)));
        script.add(resp(200, "{\"members\":[]}"));
        script.add(resp(200, "{\"zones\":[]}"));
        script.add(resp(200, "{\"roomId\":\"r1\",\"version\":2,\"changed\":true,\"count\":0,\"entries\":[]}"));
        service.switchToRoom("r1").get(3, TimeUnit.SECONDS);
        assertEquals(2L, service.state().version());
        int before = script.requests.size();
        assertEquals(4, before);

        // 1) POST ops baseVersion=2 → 409 latestVersion=5
        script.add(resp(409, "{\"detail\":{\"code\":\"version_conflict\",\"message\":\"版本冲突\",\"latestVersion\":5}}"));
        // 2) GET completed?since=2 → 最新全量快照 version=5
        script.add(resp(200, "{\"roomId\":\"r1\",\"version\":5,\"changed\":true,\"count\":1,"
                + "\"entries\":[{\"zoneId\":\"z1\",\"dimension\":\"minecraft:overworld\","
                + "\"x\":1,\"y\":2,\"z\":3,\"completedBy\":\"u1\"}]}"));
        // 3) 重放 POST ops baseVersion=5 → 成功 version=6
        script.add(resp(200, "{\"roomId\":\"r1\",\"version\":6,\"changed\":true,\"applied\":1,\"count\":2}"));
        // 4) 成功后按旧 since=5 拉快照
        script.add(resp(200, "{\"roomId\":\"r1\",\"version\":6,\"changed\":true,\"count\":2,"
                + "\"entries\":[{\"zoneId\":\"z1\",\"dimension\":\"minecraft:overworld\","
                + "\"x\":1,\"y\":2,\"z\":3,\"completedBy\":\"u1\"}]}"));

        CoopRoomModels.CoopCompletedOp op = CoopRoomModels.CoopCompletedOp.markCompleted("z1", List.of("1,2,3"));
        CoopRoomModels.CoopCompletedOpsResult result = service.applyOps(List.of(op)).get(3, TimeUnit.SECONDS);
        assertNotNull(result);
        assertEquals(6L, result.getVersion());
        assertEquals(6L, service.state().version());
        assertEquals(8, script.requests.size());

        CoopRoomApi.TransportRequest first = script.requests.get(before);
        assertEquals("POST", first.method());
        assertTrue(first.url().endsWith("/r1/completed/ops"));
        assertTrue(first.body().contains("\"baseVersion\":2"));
        assertTrue(first.body().contains("mark_completed"));

        CoopRoomApi.TransportRequest second = script.requests.get(before + 1);
        assertEquals("GET", second.method());
        assertTrue(second.url().endsWith("/r1/completed?since=2"), "应拉最新快照: " + second.url());

        CoopRoomApi.TransportRequest third = script.requests.get(before + 2);
        assertEquals("POST", third.method());
        assertTrue(third.body().contains("\"baseVersion\":5"), "应以 latestVersion 5 重放: " + third.body());
        assertTrue(third.body().contains("mark_completed"));

        CoopRoomApi.TransportRequest fourth = script.requests.get(before + 3);
        assertEquals("GET", fourth.method());
        assertTrue(fourth.url().endsWith("/r1/completed?since=5"));
    }

    // ==================== 403 account_not_linked / 429 Retry-After ====================

    @Test
    void 未绑定403_account_not_linked会设置未绑定态并给出动态去绑定URL() {
        Script script = new Script();
        CoopRoomService service = newService(script);
        script.add(resp(403, "{\"detail\":{\"code\":\"account_not_linked\","
                + "\"message\":\"请先绑定网站账号后使用合作房间\"}}"));
        assertThrows(CompletionException.class, () -> service.refreshRooms().join());
        assertEquals(CoopRoomService.AccountLinkState.NOT_LINKED, service.accountLinkState());
        assertEquals("https://host/fashion/bind", service.bindUrl());
        assertTrue(service.lastErrorMessage().contains("绑定"));
    }

    @Test
    void 限流429_join_rate_limited会读取RetryAfter并给友好提示() {
        Script script = new Script();
        CoopRoomService service = newService(script);
        script.add(resp(429, "{\"detail\":{\"code\":\"join_rate_limited\","
                        + "\"message\":\"加入尝试过于频繁，请稍后再试\"}}",
                Map.of("Retry-After", List.of("25"))));
        assertThrows(CompletionException.class, () -> service.joinRoom("r1", "pw").join());
        assertTrue(service.lastErrorMessage().contains("25"), service.lastErrorMessage());
    }

    // ==================== CoopRoomState 的 roomId 守卫 ====================

    @Test
    void CoopRoomState严格按roomId拒收别房的zones与completed() {
        Gson gson = new Gson();
        CoopRoomModels.CoopZone zoneA = gson.fromJson(
                "{\"id\":\"zA\",\"roomId\":\"roomA\",\"dimension\":\"minecraft:overworld\",\"ownerUserId\":\"u1\","
                        + "\"name\":\"A\",\"scopeMode\":\"BOX\",\"pos1\":\"0,0,0\",\"pos2\":\"1,1,1\"}",
                CoopRoomModels.CoopZone.class);
        CoopRoomModels.CoopZone zoneB = gson.fromJson(
                "{\"id\":\"zB\",\"roomId\":\"roomB\",\"dimension\":\"minecraft:overworld\",\"ownerUserId\":\"u1\","
                        + "\"name\":\"B\",\"scopeMode\":\"BOX\",\"pos1\":\"0,0,0\",\"pos2\":\"1,1,1\"}",
                CoopRoomModels.CoopZone.class);

        CoopRoomModels.CoopRoomState state = new CoopRoomModels.CoopRoomState();
        state.beginRoom("roomA");
        state.replaceZones(List.of(zoneB));
        assertTrue(state.zones().isEmpty(), "别房的 zone 必须被拒收");
        state.replaceZones(List.of(zoneA, zoneB));
        assertEquals(1, state.zones().size());
        assertEquals("zA", state.zones().get(0).getId());

        CoopRoomModels.CoopCompletedList listB = gson.fromJson(
                "{\"roomId\":\"roomB\",\"version\":9,\"changed\":true,\"count\":1,\"entries\":[]}",
                CoopRoomModels.CoopCompletedList.class);
        state.applyCompleted(listB);
        assertEquals(0L, state.version(), "别房快照不能改本房 version");
        assertEquals(0, state.completed().size());

        // clear / beginRoom 都会把上一房彻底清掉
        state.beginRoom("roomX");
        assertEquals("roomX", state.roomId());
        assertEquals(0, state.zones().size());
        assertEquals(0L, state.version());
    }
}
