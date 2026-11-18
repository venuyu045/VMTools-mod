package com.venus.tools.fashion.ping.core;

import java.util.concurrent.atomic.AtomicLong;

/**
 * 长轮询的「代次感知」在飞闸门：同一时刻只允许一个长轮询，且<b>只有发起它的那一代</b>能解除。
 *
 * <p><b>为什么需要这个类</b>：{@code PingRelay} 原先用 {@code AtomicBoolean polling} 加
 * {@code generation} 代次号，回调里是
 * <pre>{@code
 * polling.set(false);                       // ① 无条件清标志
 * if (generation.get() != gen) return;      // ② 之后才判代次
 * }</pre>
 * {@code reload()} / 换服时 {@code closeClients()} 会让旧 HttpClient 的在飞请求立即异常完成；
 * 如果旧回调发生在<b>新会话已经 {@code CAS(false,true)} 成功之后</b>，① 会把新会话的标志清成 false，
 * 于是 {@code tick()} 兜底或重试调度又能 CAS 成功 —— 同一时刻出现两个长轮询，
 * 两个回调各自递归 {@code pollLoop}，请求倍增、标点与提示音重复。
 *
 * <p>本类把标志换成「当前在飞请求的代次号」：
 * <ul>
 *   <li>{@link #tryStart(long)} 只在空闲时成功，并记下代次；</li>
 *   <li>{@link #finish(long)} 用 {@code compareAndSet(代次, 空闲)} —— 迟到回调传的是旧代次，
 *       清不掉新代次的登记；</li>
 *   <li>{@link #reset()} 供 {@code start()} / {@code stop()} 强制清空，让新会话能立刻开跑。</li>
 * </ul>
 *
 * <p>纯 JDK、不加载任何 Minecraft 类，可直接单测（见 {@code PollGuardTest}）。
 */
public final class PollGuard {

    /** 空闲哨兵。代次号必须 {@code > 0}（{@code PingRelay#generation} 从 0 自增，首次 start 即 1）。 */
    private static final long IDLE = 0L;

    private final AtomicLong inFlightGeneration = new AtomicLong(IDLE);

    /**
     * 尝试占用闸门。
     *
     * @param generation 本次会话代号，必须 {@code > 0}
     * @return {@code true} = 空闲且登记成功，调用方可以发请求
     */
    public boolean tryStart(long generation) {
        if (generation <= IDLE) {
            throw new IllegalArgumentException("PollGuard 代次号必须 > 0，实际 " + generation);
        }
        return inFlightGeneration.compareAndSet(IDLE, generation);
    }

    /** 请求结束（成功或失败）时解除登记；只有代次匹配才生效。 */
    public void finish(long generation) {
        if (generation <= IDLE) {
            return;
        }
        inFlightGeneration.compareAndSet(generation, IDLE);
    }

    /** 强制清空（新会话 start / 退服 stop 时调用）。 */
    public void reset() {
        inFlightGeneration.set(IDLE);
    }

    public boolean isIdle() {
        return inFlightGeneration.get() == IDLE;
    }

    /** 当前在飞请求的代次；空闲返回 {@code 0}（诊断用）。 */
    public long currentGeneration() {
        return inFlightGeneration.get();
    }
}
