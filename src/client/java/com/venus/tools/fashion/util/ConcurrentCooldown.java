package com.venus.tools.fashion.util;

import java.util.concurrent.atomic.AtomicLong;

/**
 * 线程安全的「冷却窗口」闸门：同一个时间窗口内，并发调用中<b>只有一个</b>能通过。
 *
 * <p><b>为什么需要这个类</b>：仓库里原先有多处用 {@code volatile long lastXxxAtMs} 做冷却，
 * 写法都是
 * <pre>{@code
 * if (now - lastAt < WINDOW) return false;   // ① 读
 * lastAt = now;                              // ② 写
 * return true;
 * }</pre>
 * 这不是原子的：两个线程可以同时通过 ①，然后各自执行 ② 和后续动作。
 * 本类把「读 + 判 + 写」收进一次 {@code compareAndSet} 循环，保证窗口内只有一个成功者。
 * 用它替换 {@code SyncService} 的 401 重认证冷却与 {@code PingRelay} 的
 * 「作废共享时装会话」冷却，避免并发 401 时穿透冷却、连带清掉时装会话（认证风暴）。
 *
 * <p><b>时钟回拨</b>：如果 {@code nowMs} 小于上次成功的时间戳（NTP 校时 / 手动改系统时间），
 * 不能把它当成「还在窗口内」——否则会一直拒绝到真实时间追上旧值。此时直接把时间戳
 * 推进到 {@code nowMs} 并放行（宁可多一次，也不要永久卡死）。
 *
 * <p>纯 JDK、不加载任何 Minecraft 类，可直接单测（见 {@code ConcurrentCooldownTest}）。
 */
public final class ConcurrentCooldown {

    /** 哨兵：从未成功过。不能用 0，因为 {@code System.currentTimeMillis()} 也可能被注入 0 做测试。 */
    private static final long NEVER = Long.MIN_VALUE;

    private final long windowMs;
    private final AtomicLong lastAcquiredAtMs = new AtomicLong(NEVER);

    /**
     * @param windowMs 冷却窗口（毫秒）；{@code <= 0} 表示不设窗口，每次都放行
     */
    public ConcurrentCooldown(long windowMs) {
        this.windowMs = Math.max(0L, windowMs);
    }

    /**
     * 尝试占用本次窗口。
     *
     * @param nowMs 当前时间戳（调用方传入，便于单测注入）
     * @return {@code true} = 本次是窗口内唯一成功者，调用方应执行被保护的动作
     */
    public boolean tryAcquire(long nowMs) {
        if (windowMs <= 0L) {
            return true;
        }
        for (;;) {
            long last = lastAcquiredAtMs.get();
            // 只有「时间正常前进且仍在窗口内」才拒绝；nowMs < last 是时钟回拨，放行并推进时间戳
            if (last != NEVER && nowMs >= last && nowMs - last < windowMs) {
                return false;
            }
            if (lastAcquiredAtMs.compareAndSet(last, nowMs)) {
                return true;
            }
            // CAS 失败说明别的线程刚成功过：重新读，下一轮会看到窗口内而返回 false
        }
    }

    /** 清空窗口（新会话 / 配置热更新 / 退服重进时调用，让下一局可以立即触发）。 */
    public void reset() {
        lastAcquiredAtMs.set(NEVER);
    }

    /** 上次成功的时间戳；从未成功过返回 {@code 0}（诊断用）。 */
    public long lastAcquiredAtMs() {
        long value = lastAcquiredAtMs.get();
        return value == NEVER ? 0L : value;
    }
}
