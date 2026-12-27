package com.venus.tools.fashion.ping.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 标点仓库 —— 当前屏幕上"活着"的标点集合。
 *
 * <p>数据来源有两个：
 * <ol>
 *   <li>自己标点（本地立即插入，标记 {@code local=false} 的走中继确认，{@code local=true} 的只在本地）；</li>
 *   <li>长轮询从服务端拉回来的**别人的**标点。</li>
 * </ol>
 *
 * <p>线程模型：HTTP 回调线程写、渲染线程读，所以底层用 {@link ConcurrentHashMap}；
 * 渲染侧拿到的是快照列表（{@link #snapshot(long)}），不会边遍历边被改。
 *
 * <p>容量：{@link #MAX_PINGS} 条，超出时先清过期、仍超出就丢最早的（服务端也有同样的上限，
 * 这里是客户端侧的第二道保险，防止被恶意房间刷爆内存）。
 *
 * <p>合订版适配：只改包名（{@code com.venus.tools.fashion.ping.core}），存储逻辑与独立版 VMPing 逐行一致。
 */
public final class PingStore {

    /** 客户端最多同时显示的标点数量。 */
    public static final int MAX_PINGS = 512;

    /** id → 标点。 */
    private final Map<String, PingData> pings = new ConcurrentHashMap<>();
    /**
     * 已消费到的最大服务端序号（长轮询游标）。
     *
     * <p>用 {@link AtomicLong} 的 CAS 累加取最大值：旧写法是 {@code volatile long} 上
     * {@code if (seq > lastSeq) lastSeq = seq} 的先查后改，自己标点确认回调与长轮询
     * {@code putAll} 并发时，B 可能基于旧值判断后写回更小的值，让游标回退、服务端重放旧标点。
     */
    private final AtomicLong lastSeq = new AtomicLong(0L);
    /** 单调递增版本号：每次集合内容变化时递增，供渲染侧复用快照列表。 */
    private final AtomicLong version = new AtomicLong(0L);
    /** 服务端时钟。 */
    private final PingClock clock = new PingClock();
    /** 最近一次排序快照缓存（按 version + dimension + 最早过期时间判定有效性）。 */
    private volatile SnapshotCache cachedSnapshot;

    private record SnapshotCache(long version, String dimension, long nextExpireMs, List<PingData> list) {
    }

    public PingClock clock() {
        return clock;
    }

    public long lastSeq() {
        return lastSeq.get();
    }

    /** 当前仓库数据版本号（每次增删改清递增）。 */
    public long version() {
        return version.get();
    }

    /** 仅推进长轮询游标（用于跳过被屏蔽玩家的标点而不入库）。 */
    public void advanceCursor(long seq) {
        if (seq > 0L) {
            lastSeq.accumulateAndGet(seq, Math::max);
        }
    }

    /** 插入/替换一条标点（同 id 覆盖，保证长轮询重放不会出现重复标记）。 */
    public void put(PingData data) {
        if (data == null || data.id() == null || data.id().isBlank()) {
            return;
        }
        pings.put(data.id(), data);
        lastSeq.accumulateAndGet(data.seq(), Math::max);
        trimToLimit();
        version.incrementAndGet();
    }

    /** 原子地将仍在仓库中的 {@code oldId} 替换为 {@code replacement}（防止异步回包复活已被删除的标点）。 */
    public boolean replaceIfPresent(String oldId, PingData replacement) {
        if (oldId == null || replacement == null || replacement.id() == null || replacement.id().isBlank()) {
            return false;
        }
        synchronized (this) {
            if (pings.remove(oldId) == null) {
                return false;
            }
            pings.put(replacement.id(), replacement);
            lastSeq.accumulateAndGet(replacement.seq(), Math::max);
            trimToLimit();
            version.incrementAndGet();
            return true;
        }
    }

    /** 批量插入（长轮询一帧返回多条）。 */
    public void putAll(List<PingData> batch) {
        if (batch == null || batch.isEmpty()) {
            return;
        }
        boolean changed = false;
        for (PingData data : batch) {
            if (data != null && data.id() != null && !data.id().isBlank()) {
                pings.put(data.id(), data);
                lastSeq.accumulateAndGet(data.seq(), Math::max);
                changed = true;
            }
        }
        if (changed) {
            trimToLimit();
            version.incrementAndGet();
        }
    }

    /** 移除一条（例如服务端撤回或刷新同一实体的旧标点）。 */
    public void remove(String id) {
        if (id != null && pings.remove(id) != null) {
            version.incrementAndGet();
        }
    }

    /**
     * 移除指定标点者在当前仓库中指向同一 {@code targetUuid} 的旧标点（避免反复标中同一实体时叠加多个标签）。
     */
    public void removeByTarget(UUID ownerUuid, UUID targetUuid) {
        if (targetUuid == null) {
            return;
        }
        boolean[] removed = {false};
        pings.entrySet().removeIf(entry -> {
            PingData ping = entry.getValue();
            if (!targetUuid.equals(ping.targetUuid())) {
                return false;
            }
            if (ownerUuid == null || ping.isOwn(ownerUuid)) {
                removed[0] = true;
                return true;
            }
            return false;
        });
        if (removed[0]) {
            version.incrementAndGet();
        }
    }

    /** 清理所有已过期的标点；返回清理条数（诊断用）。 */
    public int expire(long nowMs) {
        int before = pings.size();
        pings.entrySet().removeIf(entry -> entry.getValue().expired(nowMs));
        int removed = before - pings.size();
        if (removed > 0) {
            version.incrementAndGet();
        }
        return removed;
    }

    /**
     * 渲染快照：按 {@code serverTime, seq} 升序（先来的先画，后来的压在上面），已过期的顺手剔除。
     *
     * @param nowMs 当前服务端时间（{@link PingClock#now()}）
     */
    public List<PingData> snapshot(long nowMs) {
        return snapshot("", nowMs);
    }

    /**
     * 同一维度的排序快照（带版本与过期时间缓存：在数据版本与维度不变且未到最近过期时间时零分配复用）。
     */
    public List<PingData> snapshot(String dimension, long nowMs) {
        String dimKey = (dimension == null || dimension.isBlank()) ? "" : dimension;
        long ver = version.get();
        SnapshotCache cache = cachedSnapshot;
        if (cache != null
                && cache.version == ver
                && Objects.equals(cache.dimension, dimKey)
                && nowMs < cache.nextExpireMs) {
            return cache.list;
        }

        // 若到了缓存的最早过期时间，顺手清掉已过期条目并刷新版本号
        if (cache != null && nowMs >= cache.nextExpireMs) {
            expire(nowMs);
        }

        long buildVer = version.get();
        List<PingData> out = new ArrayList<>(pings.size());
        long minExpire = Long.MAX_VALUE;
        boolean filterDim = !dimKey.isEmpty();
        for (PingData data : pings.values()) {
            if (data.expired(nowMs)) {
                continue;
            }
            if (filterDim && !dimKey.equals(data.dimension())) {
                continue;
            }
            out.add(data);
            if (data.expiresAt() < minExpire) {
                minExpire = data.expiresAt();
            }
        }
        if (out.size() > 1) {
            out.sort(Comparator.comparingLong(PingData::serverTime).thenComparingLong(PingData::seq));
        }
        List<PingData> immutable = Collections.unmodifiableList(out);
        if (version.get() == buildVer) {
            cachedSnapshot = new SnapshotCache(buildVer, dimKey, minExpire, immutable);
        }
        return immutable;
    }

    /** 当前存活条数。 */
    public int size() {
        return pings.size();
    }

    /** 清空（退服 / 换服 / 换房间时调用，重置游标）。 */
    public void clear() {
        pings.clear();
        lastSeq.set(0L);
        cachedSnapshot = null;
        version.incrementAndGet();
    }

    /** 仅清空当前本地缓存的标点，保留 long-poll 游标（避免 /vmtools ping clear 后立即被重拉回来）。 */
    public void clearKeepCursor() {
        pings.clear();
        cachedSnapshot = null;
        version.incrementAndGet();
    }

    /** 是否仍包含指定 ID 的标点（用于异步回包防止复活已删除/已清空的标点）。 */
    public boolean contains(String id) {
        return id != null && pings.containsKey(id);
    }

    /** 只清别人的标点，保留自己的（切维度时自己的标记还能看见一会儿）。 */
    public void clearOthers(UUID self) {
        boolean[] removed = {false};
        pings.entrySet().removeIf(entry -> {
            if (!entry.getValue().isOwn(self)) {
                removed[0] = true;
                return true;
            }
            return false;
        });
        if (removed[0]) {
            version.incrementAndGet();
        }
    }

    /**
     * 只把长轮询游标归零（不清标点）。
     *
     * <p>房间被服务端回收重建后 {@code seq} 会从 0 重新开始；如果本地还拿着旧的高位
     * {@code since}，之后每次长轮询服务端都不会返回任何标点（只能退服恢复）。
     * 所以检测到序号回退时调用本方法，让下一次轮询从 0 开始补齐当前房间的存活标点。
     */
    public void resetCursor() {
        lastSeq.set(0L);
    }

    /**
     * 长轮询返回的房间序号是否说明「房间被服务端回收后重建」，需要把游标归零。
     *
     * <p>判定条件是 {@code serverSeq < localSeq}，<b>包含 serverSeq == 0 的情况</b>：
     * 后端 {@code snapshot(create=False)} 对不存在的房间返回 {@code seq=0}（见
     * {@code core/ping_relay.py}），而"房间空闲回收后只剩自己在线、还没人发过标点"
     * 恰恰是最常见的回收场景 —— 少了 {@code 0} 这一支，客户端会一直带着旧的高位
     * {@code since} 轮询一个 seq 从 0 开始的房间，永远收不到任何标点（只能退服恢复）。
     *
     * <p>抽成静态纯函数是为了能直接单测（{@code PingRelay} 依赖 Minecraft 类，跑不了单测）。
     *
     * @param serverSeq 本次长轮询响应里的房间序号（{@code seq} 字段）
     * @param localSeq  本地游标（{@link #lastSeq()}）
     * @return {@code true} = 序号确实回退，应调用 {@link #resetCursor()}
     */
    public static boolean isRoomReset(long serverSeq, long localSeq) {
        return serverSeq < localSeq;
    }

    /** 服务端时钟校准（长轮询响应里带 serverTime）。 */
    public void syncClock(long serverTimeMs) {
        clock.sync(serverTimeMs, System.currentTimeMillis());
    }

    /** 当前时间（服务端时间轴）。 */
    public long now() {
        return clock.now();
    }

    /** 容量上限保护。 */
    private void trimToLimit() {
        if (pings.size() <= MAX_PINGS) {
            return;
        }
        long now = clock.now();
        pings.entrySet().removeIf(entry -> entry.getValue().expired(now));
        if (pings.size() <= MAX_PINGS) {
            return;
        }
        // 仍然超限：按 serverTime 从旧到新删，直到回到上限
        List<PingData> sorted = new ArrayList<>(pings.values());
        sorted.sort(Comparator.comparingLong(PingData::serverTime));
        int toRemove = sorted.size() - MAX_PINGS;
        for (int i = 0; i < toRemove && i < sorted.size(); i++) {
            pings.remove(sorted.get(i).id());
        }
    }
}
