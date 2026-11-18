package com.venus.tools.fashion.util;

import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

/**
 * 「在飞任务」去重器：并发调用 {@link #dedupe(Supplier)} 时，只真正启动一次任务，
 * 其余调用复用同一个 {@link CompletableFuture}。
 *
 * <p><b>为什么需要这个类</b>：{@code FashionAuth#authenticate()} 原先是
 * <pre>{@code
 * CompletableFuture<Session> existing = inFlight;         // volatile 读
 * if (existing != null && !existing.isDone()) return existing;
 * CompletableFuture<Session> future = doAuthenticate(...);
 * inFlight = future;                                     // volatile 写
 * return future.whenComplete((r, t) -> inFlight = null);
 * }</pre>
 * 两个问题：
 * <ol>
 *   <li>「读 + 创建 + 赋值」不是原子的：一批请求同时 401 时，两个线程都读到
 *       {@code inFlight == null}，各自跑一遍完整的 challenge → join → verify，
 *       后到者覆盖 {@code inFlight}，会话文件与内存也可能不一致（认证风暴）。</li>
 *   <li>完成回调无条件 {@code inFlight = null}：如果 A 的认证刚完成、B 已经登记了新 future，
 *       A 的回调会把 B 的登记抹掉，接下来又会有一次重复认证。</li>
 * </ol>
 * 本类用一把锁把「检查 + 启动 + 登记」包成原子操作，并在完成时<b>只在登记仍指向自己</b>时清空，
 * 两个问题一起解决。锁只在创建 future 的瞬间持有（不等待网络），不是热路径。
 *
 * <p>另外提供 {@link #cancelInFlight()} 给「切账号 / 退出登录」用：切号时取消还在飞的旧认证，
 * 避免旧账号的回调把 token 写回新账号（{@code FashionAuth#buildSession} 还额外核对了 profileId）。
 *
 * <p>纯 JDK、不加载任何 Minecraft 类，可直接单测（见 {@code InFlightDeduplicatorTest}）。
 */
public final class InFlightDeduplicator<T> {

    private final Object lock = new Object();
    private CompletableFuture<T> current;

    /**
     * 拿到当前在飞的任务，没有则启动一个新的。
     *
     * @param starter 启动任务的回调；只在需要新建时调用一次，必须返回非 null future
     * @return 在飞的 future（可能属于别的调用方，调用方应只挂回调、不要 cancel 它）
     */
    public CompletableFuture<T> dedupe(Supplier<CompletableFuture<T>> starter) {
        synchronized (lock) {
            CompletableFuture<T> existing = current;
            if (existing != null && !existing.isDone()) {
                return existing;
            }
            CompletableFuture<T> created = starter.get();
            if (created == null) {
                throw new IllegalStateException("InFlightDeduplicator starter 返回了 null future");
            }
            current = created;
            // 只清「自己」：旧任务迟到的完成回调不能抹掉后来者的登记
            created.whenComplete((ignored, throwable) -> clearIfSame(created));
            return created;
        }
    }

    private void clearIfSame(CompletableFuture<T> created) {
        synchronized (lock) {
            if (current == created) {
                current = null;
            }
        }
    }

    /**
     * 取消当前在飞任务并清空登记（切账号 / 退出登录 / 配置热更新时调用）。
     *
     * <p>取消会让 future 以 {@code CancellationException} 完成；调用方应当按失败处理。
     * 只清登记不 cancel 是不够的 —— 旧任务的网络回调回来后仍会继续往下走。
     */
    public void cancelInFlight() {
        CompletableFuture<T> toCancel;
        synchronized (lock) {
            toCancel = current;
            current = null;
        }
        if (toCancel != null && !toCancel.isDone()) {
            toCancel.cancel(true);
        }
    }

    /** 当前是否有在飞任务（诊断用）。 */
    public boolean hasInFlight() {
        synchronized (lock) {
            return current != null && !current.isDone();
        }
    }
}
