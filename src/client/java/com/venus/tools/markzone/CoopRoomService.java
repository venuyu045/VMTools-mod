package com.venus.tools.markzone;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * 合作房间（{@code /api/coop-rooms}）的同步服务与本地缓存管理。
 *
 * <p>这一层负责三件事：
 * <ol>
 *   <li><b>账号绑定状态</b>：收到 403 {@code account_not_linked} → {@link AccountLinkState#NOT_LINKED}，
 *       同时给出 {@link #bindUrl()}（从 apiBaseUrl 动态推导，不写死域名）；</li>
 *   <li><b>唯一活动房间</b>：{@link #switchToRoom(String)} 进来第一件事就是
 *       {@link #clearActiveRoom()}（清空内存中的 zones / completed / version）——
 *       上一房间的缓存绝不可能残留到下一房间（防串房）；</li>
 *   <li><b>冲突安全重试</b>：{@link #applyOps} 带 {@code baseVersion} 发 ops，遇 409
 *       {@code version_conflict} 时自动 {@code GET completed?since=旧version} 拉最新
 *       {@code latestVersion} 的全量快照，再按新版本号重放 ops（最多 3 次）。</li>
 * </ol>
 *
 * <p>所有方法返回 {@link CompletableFuture}，绝不在渲染 / GUI 线程阻塞。
 * 这个类不引用任何 Minecraft 类（token 由外部用 {@link #setTokenSource} 注入），可单测。
 */
public final class CoopRoomService {

    private static final Logger LOG = LoggerFactory.getLogger("vmtools.markzone");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    /** 网站账号绑定状态。 */
    public enum AccountLinkState {
        /** 还没问过服务端。 */
        UNKNOWN,
        /** 已绑定（任一接口成功即可确认）。 */
        LINKED,
        /** 403 account_not_linked：看 {@link CoopRoomService#bindUrl()} 去绑定。 */
        NOT_LINKED
    }

    /** token 提供者（外部把时装会话的 token 异步递进来；单测可注入假实现）。 */
    public interface TokenSource {
        CompletableFuture<String> token();
    }

    private final CoopRoomApi api;
    private final String fashionApiBaseUrl;
    private final Path cacheFile;
    private final Object lock = new Object();
    private final CoopRoomModels.CoopRoomState state = new CoopRoomModels.CoopRoomState();

    private volatile CoopRoomModels.CoopRoomSummary activeRoom;
    private volatile List<CoopRoomModels.CoopRoomSummary> rooms = List.of();
    private volatile List<CoopRoomModels.CoopRoomMember> members = List.of();
    private volatile AccountLinkState accountLinkState = AccountLinkState.UNKNOWN;
    private volatile String lastErrorMessage = "";
    private volatile long lastErrorAtMs = 0L;
    private volatile String myUserId = "";
    private volatile TokenSource tokenSource;
    private volatile long lastAutoRefreshMs = 0L;
    private volatile boolean autoRefreshInFlight = false;

    public CoopRoomService(CoopRoomApi api, String fashionApiBaseUrl) {
        this(api, fashionApiBaseUrl, null);
    }

    public CoopRoomService(CoopRoomApi api, String fashionApiBaseUrl, Path cacheFile) {
        this.api = api;
        this.fashionApiBaseUrl = fashionApiBaseUrl == null ? "" : fashionApiBaseUrl;
        this.cacheFile = cacheFile;
        loadCacheFromDisk();
    }

    public CoopRoomApi api() {
        return api;
    }

    public String fashionApiBaseUrl() {
        return fashionApiBaseUrl;
    }

    /** 未绑定时的「去绑定」URL（从 apiBaseUrl 动态推导，禁止写死域名）。 */
    public String bindUrl() {
        return CoopRoomApi.bindUrl(fashionApiBaseUrl);
    }

    public AccountLinkState accountLinkState() {
        return accountLinkState;
    }

    public boolean isAccountLinked() {
        return accountLinkState == AccountLinkState.LINKED;
    }

    public CoopRoomModels.CoopRoomSummary activeRoom() {
        return activeRoom;
    }

    public CoopRoomModels.CoopRoomState state() {
        return state;
    }

    public List<CoopRoomModels.CoopRoomSummary> rooms() {
        return rooms;
    }

    public List<CoopRoomModels.CoopRoomMember> members() {
        return members;
    }

    public String myUserId() {
        return myUserId == null ? "" : myUserId;
    }

    public String lastErrorMessage() {
        return lastErrorMessage == null ? "" : lastErrorMessage;
    }

    public long lastErrorAtMs() {
        return lastErrorAtMs;
    }

    public void clearLastError() {
        lastErrorMessage = "";
    }

    public void setTokenSource(TokenSource tokenSource) {
        this.tokenSource = tokenSource;
    }

    /** 外部（如 ToolsClient）手动塞 token：等价于把 TokenSource 固定成常量。 */
    public void setToken(String token) {
        api.setToken(token);
    }

    // ==================== 错误 / 成功状态收口 ====================

    private void recordSuccess() {
        accountLinkState = AccountLinkState.LINKED;
        lastErrorMessage = "";
    }

    private void recordError(Throwable throwable) {
        CoopRoomApi.CoopApiException apiError = CoopRoomApi.unwrapApi(throwable);
        lastErrorMessage = CoopRoomApi.describeError(throwable);
        lastErrorAtMs = System.currentTimeMillis();
        if (apiError != null && apiError.isAccountNotLinked()) {
            accountLinkState = AccountLinkState.NOT_LINKED;
        }
    }

    private <T> CompletableFuture<T> observe(CompletableFuture<T> future) {
        return future.whenComplete((value, throwable) -> {
            if (throwable != null) {
                recordError(throwable);
            } else {
                recordSuccess();
            }
        });
    }

    // ==================== token 注入 ====================

    private CompletableFuture<String> ensureToken() {
        TokenSource source = tokenSource;
        if (source != null) {
            try {
                CompletableFuture<String> future = source.token();
                if (future != null) {
                    return future.thenApply(token -> token == null ? "" : token);
                }
            } catch (Throwable t) {
                return CompletableFuture.failedFuture(t);
            }
        }
        String token = api.token();
        if (token != null && !token.isBlank()) {
            return CompletableFuture.completedFuture(token);
        }
        return CompletableFuture.failedFuture(new CoopRoomApi.CoopApiException(401, "no_token", "尚未登录时装/标点后端"));
    }

    /** 统一调用壳子：先确保 token → 调接口 → 若 401 再取一次 token 重试一次。 */
    private <T> CompletableFuture<T> call(Function<String, CompletableFuture<T>> action) {
        return ensureToken().thenCompose(token -> {
            api.setToken(token);
            try {
                return action.apply(token).exceptionallyCompose(throwable -> {
                    CoopRoomApi.CoopApiException apiError = CoopRoomApi.unwrapApi(throwable);
                    if (apiError != null && apiError.needsReauth() && tokenSource != null) {
                        return ensureToken().thenCompose(newToken -> {
                            api.setToken(newToken);
                            try {
                                return action.apply(newToken);
                            } catch (Throwable t) {
                                return CompletableFuture.<T>failedFuture(t);
                            }
                        });
                    }
                    return CompletableFuture.<T>failedFuture(throwable);
                });
            } catch (Throwable t) {
                return CompletableFuture.<T>failedFuture(t);
            }
        });
    }

    private <T> CompletableFuture<T> noActiveRoom() {
        return CompletableFuture.failedFuture(new CoopRoomApi.CoopApiException(400, "bad_request", "尚未进入合作房间"));
    }

    // ==================== 房间列表 / 成员 ====================

    public CompletableFuture<List<CoopRoomModels.CoopRoomSummary>> refreshRooms() {
        return observe(call(token -> api.listRooms().thenApply(list -> {
            rooms = list == null ? List.of() : List.copyOf(list);
            return rooms;
        })));
    }

    public CompletableFuture<List<CoopRoomModels.CoopRoomMember>> refreshMembers() {
        CoopRoomModels.CoopRoomSummary room = activeRoom;
        if (room == null) {
            return noActiveRoom();
        }
        String roomId = room.getRoomId();
        return observe(call(token -> api.listMembers(roomId).thenApply(list -> {
            if (activeRoom != null && roomId.equals(activeRoom.getRoomId())) {
                members = list == null ? List.of() : List.copyOf(list);
            }
            return list == null ? List.<CoopRoomModels.CoopRoomMember>of() : list;
        })));
    }

    public CompletableFuture<List<CoopRoomModels.CoopZone>> refreshZones() {
        CoopRoomModels.CoopRoomSummary room = activeRoom;
        if (room == null) {
            return noActiveRoom();
        }
        String roomId = room.getRoomId();
        return observe(call(token -> api.listZones(roomId).thenApply(list -> {
            // 只接受当前活动房间的返回；期间切了房就丢弃（防串房）
            if (activeRoom != null && roomId.equals(activeRoom.getRoomId())) {
                state.replaceZones(list);
                persistCache();
            }
            return list == null ? List.<CoopRoomModels.CoopZone>of() : list;
        })));
    }

    /** 增量拉取已完成清单（since 用本地 version；since &lt; version 时服务端返回全量快照）。 */
    public CompletableFuture<CoopRoomModels.CoopCompletedList> refreshCompleted() {
        CoopRoomModels.CoopRoomSummary room = activeRoom;
        if (room == null) {
            return noActiveRoom();
        }
        String roomId = room.getRoomId();
        long since = state.version();
        return observe(call(token -> api.getCompleted(roomId, since).thenApply(list -> {
            if (activeRoom != null && roomId.equals(activeRoom.getRoomId())) {
                state.applyCompleted(list);
                persistCache();
            }
            return list;
        })));
    }

    /** 一次刷新全部：成员 + zones + completed。 */
    public CompletableFuture<Void> refreshAll() {
        CompletableFuture<?> membersFuture = refreshMembers();
        CompletableFuture<?> zonesFuture = refreshZones();
        CompletableFuture<?> completedFuture = refreshCompleted();
        return CompletableFuture.allOf(membersFuture, zonesFuture, completedFuture).thenApply(ignored -> null);
    }

    // ==================== 房间切换 / 生命周期 ====================

    /**
     * 立即清空活动房间缓存（zones / completed / version / members 全部清空，并清掉缓存文件）。
     *
     * <p>切换房间或退房时第一时间调它 —— 不能等网络返回再清（否则中间会显示上一房间的数据）。
     */
    public void clearActiveRoom() {
        synchronized (lock) {
            activeRoom = null;
            state.clear();
            members = List.of();
            myUserId = "";
        }
        persistCache();
    }

    /**
     * 切换到指定房间：<b>先清空旧缓存</b> → GET 房间详情 → beginRoom(roomId) → refreshAll。
     */
    public CompletableFuture<CoopRoomModels.CoopRoomSummary> switchToRoom(String roomId) {
        clearActiveRoom();
        if (roomId == null || roomId.isBlank()) {
            return CompletableFuture.failedFuture(
                    new CoopRoomApi.CoopApiException(400, "bad_request", "roomId 不能为空"));
        }
        return observe(call(token -> api.getRoom(roomId).thenCompose(summary -> {
            if (summary == null) {
                return CompletableFuture.failedFuture(
                        new CoopRoomApi.CoopApiException(404, "room_not_found", "合作房间不存在"));
            }
            synchronized (lock) {
                activeRoom = summary;
                state.beginRoom(roomId);
                if (summary.isOwner()) {
                    myUserId = summary.getOwnerUserId();
                }
                persistCache();
            }
            return refreshAll().thenApply(ignored -> summary);
        })));
    }

    public CompletableFuture<CoopRoomModels.CoopRoomSummary> createRoom(String name, String password) {
        return observe(call(token -> api.createRoom(name, password).thenApply(summary -> {
            if (summary != null && summary.getRoomId() != null && !summary.getRoomId().isBlank()) {
                List<CoopRoomModels.CoopRoomSummary> next = new ArrayList<>(rooms);
                next.removeIf(r -> summary.getRoomId().equals(r.getRoomId()));
                next.add(0, summary);
                rooms = List.copyOf(next);
            }
            return summary;
        })));
    }

    public CompletableFuture<CoopRoomModels.CoopRoomJoinResult> joinRoom(String roomId, String password) {
        return observe(call(token -> api.joinRoom(roomId, password)));
    }

    public CompletableFuture<CoopRoomModels.CoopOk> leaveRoom(String roomId) {
        return observe(call(token -> api.leaveRoom(roomId).thenApply(ok -> {
            if (activeRoom != null && roomId != null && roomId.equals(activeRoom.getRoomId())) {
                clearActiveRoom();
            }
            rooms = rooms.stream().filter(r -> !roomId.equals(r.getRoomId())).toList();
            return ok;
        })));
    }

    public CompletableFuture<CoopRoomModels.CoopOk> deleteRoom(String roomId) {
        return observe(call(token -> api.deleteRoom(roomId).thenApply(ok -> {
            if (activeRoom != null && roomId != null && roomId.equals(activeRoom.getRoomId())) {
                clearActiveRoom();
            }
            rooms = rooms.stream().filter(r -> !roomId.equals(r.getRoomId())).toList();
            return ok;
        })));
    }

    public CompletableFuture<CoopRoomModels.CoopOk> changePassword(String roomId, String password) {
        return observe(call(token -> api.changePassword(roomId, password)));
    }

    public CompletableFuture<CoopRoomModels.CoopOk> kickMember(String roomId, String userId) {
        return observe(call(token -> api.kickMember(roomId, userId).thenCompose(ok -> {
            if (activeRoom != null && roomId.equals(activeRoom.getRoomId())) {
                return refreshAll().thenApply(ignored -> ok);
            }
            return CompletableFuture.completedFuture(ok);
        })));
    }

    // ==================== 自己的合作范围 ====================

    public CompletableFuture<CoopRoomModels.CoopZone> createMyZone(CoopRoomModels.CoopZoneWrite write) {
        CoopRoomModels.CoopRoomSummary room = activeRoom;
        if (room == null) {
            return noActiveRoom();
        }
        String roomId = room.getRoomId();
        return observe(call(token -> api.createZone(roomId, write).thenCompose(zone -> {
            if (zone != null && zone.getOwnerUserId() != null && !zone.getOwnerUserId().isBlank()) {
                myUserId = zone.getOwnerUserId();
            }
            return refreshZones().thenApply(ignored -> zone);
        })));
    }

    public CompletableFuture<CoopRoomModels.CoopZone> updateMyZone(String zoneId, CoopRoomModels.CoopZoneWrite write) {
        CoopRoomModels.CoopRoomSummary room = activeRoom;
        if (room == null) {
            return noActiveRoom();
        }
        return observe(call(token -> api.updateZone(room.getRoomId(), zoneId, write)
                .thenCompose(zone -> refreshZones().thenApply(ignored -> zone))));
    }

    public CompletableFuture<CoopRoomModels.CoopOk> deleteMyZone(String zoneId) {
        CoopRoomModels.CoopRoomSummary room = activeRoom;
        if (room == null) {
            return noActiveRoom();
        }
        return observe(call(token -> api.deleteZone(room.getRoomId(), zoneId)
                .thenCompose(ok -> refreshZones().thenApply(ignored -> ok))));
    }

    // ==================== 已完成坐标 ops（带 409 version_conflict 安全重试） ====================

    /**
     * 批量应用 ops。自动带当前本地 {@code version} 作为 {@code baseVersion}。
     *
     * <p>若 409 {@code version_conflict}（冲突时 detail 带 {@code latestVersion}）：
     * 先 {@code GET .../completed?since=旧version} 拉最新全量快照并更新本地 version，
     * 再用最新 version 作为 baseVersion 重放原 ops（最多 3 次），全程对调用方透明。
     */
    public CompletableFuture<CoopRoomModels.CoopCompletedOpsResult> applyOps(
            List<CoopRoomModels.CoopCompletedOp> ops) {
        CoopRoomModels.CoopRoomSummary room = activeRoom;
        if (room == null) {
            return noActiveRoom();
        }
        return observe(applyOpsWithRetry(room.getRoomId(), ops, 3));
    }

    private CompletableFuture<CoopRoomModels.CoopCompletedOpsResult> applyOpsWithRetry(
            String roomId, List<CoopRoomModels.CoopCompletedOp> ops, int retriesLeft) {
        long baseVersion = state.version();
        return call(token -> api.postCompletedOps(roomId, ops, baseVersion).thenCompose(result -> {
            if (result != null && result.getVersion() != state.version()) {
                // 成功后按旧 since 拉一次完整快照，把 entries / version 同步到最新
                return refreshCompleted().thenApply(ignored -> result);
            }
            return CompletableFuture.completedFuture(result);
        })).exceptionallyCompose(throwable -> {
            CoopRoomApi.CoopApiException apiError = CoopRoomApi.unwrapApi(throwable);
            if (apiError != null && apiError.isVersionConflict() && retriesLeft > 0) {
                long since = state.version();
                return call(token -> api.getCompleted(roomId, since).thenCompose(snapshot -> {
                    if (activeRoom == null || !roomId.equals(activeRoom.getRoomId())) {
                        return CompletableFuture.<CoopRoomModels.CoopCompletedOpsResult>failedFuture(
                                new CoopRoomApi.CoopApiException(409, "version_conflict", "已切换房间，放弃重试"));
                    }
                    state.applyCompleted(snapshot);
                    persistCache();
                    return applyOpsWithRetry(roomId, ops, retriesLeft - 1);
                }));
            }
            return CompletableFuture.failedFuture(throwable);
        });
    }

    public CompletableFuture<CoopRoomModels.CoopCompletedOpsResult> markCompleted(String zoneId, List<String> coords) {
        return applyOps(List.of(CoopRoomModels.CoopCompletedOp.markCompleted(zoneId, coords)));
    }

    public CompletableFuture<CoopRoomModels.CoopCompletedOpsResult> markIncomplete(String zoneId, List<String> coords) {
        return applyOps(List.of(CoopRoomModels.CoopCompletedOp.markIncomplete(zoneId, coords)));
    }

    public CompletableFuture<CoopRoomModels.CoopCompletedOpsResult> clearCompleted(String zoneId) {
        return applyOps(List.of(CoopRoomModels.CoopCompletedOp.clear(zoneId)));
    }

    // ==================== 定时增量刷新 ====================

    /** 每 tick 调（ToolsClient 的 END_CLIENT_TICK 里）：5 秒一次增量刷新，不阻塞。 */
    public void tick() {
        if (activeRoom == null || autoRefreshInFlight) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now - lastAutoRefreshMs < 5000L) {
            return;
        }
        lastAutoRefreshMs = now;
        autoRefreshInFlight = true;
        refreshCompleted().whenComplete((value, throwable) -> autoRefreshInFlight = false);
    }

    /** 进服：重新探测绑定状态（旧状态可能已变）。 */
    public void onJoin() {
        accountLinkState = AccountLinkState.UNKNOWN;
    }

    /** 退服：清空活动房间缓存（绝不把上一个服务器的房间缓存带回来）。 */
    public void onDisconnect() {
        clearActiveRoom();
        rooms = List.of();
        accountLinkState = AccountLinkState.UNKNOWN;
    }

    // ==================== 本地缓存文件（markzones_coop_cache.json） ====================

    private void loadCacheFromDisk() {
        if (cacheFile == null || !Files.exists(cacheFile)) {
            return;
        }
        try {
            String text = Files.readString(cacheFile, StandardCharsets.UTF_8);
            CacheFile cached = GSON.fromJson(text, CacheFile.class);
            if (cached == null || cached.state == null || cached.state.roomId().isBlank()
                    || cached.activeRoom == null
                    || !cached.state.roomId().equals(cached.activeRoom.getRoomId())) {
                return;
            }
            state.restoreFrom(cached.state);
            activeRoom = cached.activeRoom;
            members = cached.members == null ? List.of() : List.copyOf(cached.members);
            myUserId = cached.myUserId == null ? "" : cached.myUserId;
        } catch (Exception e) {
            LOG.warn("读取合作房间缓存失败（忽略）: {}", e.toString());
        }
    }

    private void persistCache() {
        if (cacheFile == null) {
            return;
        }
        try {
            CacheFile cached = new CacheFile();
            cached.state = state;
            cached.activeRoom = activeRoom;
            cached.members = members;
            cached.myUserId = myUserId;
            String json = GSON.toJson(cached);
            Path parent = cacheFile.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Path tmp = cacheFile.resolveSibling(cacheFile.getFileName() + ".tmp");
            Files.writeString(tmp, json, StandardCharsets.UTF_8);
            try {
                Files.move(tmp, cacheFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, cacheFile, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            LOG.warn("写入合作房间缓存失败（忽略）: {}", e.toString());
        }
    }

    private static final class CacheFile {
        CoopRoomModels.CoopRoomState state;
        CoopRoomModels.CoopRoomSummary activeRoom;
        List<CoopRoomModels.CoopRoomMember> members = new ArrayList<>();
        String myUserId = "";
    }
}
