package com.venus.tools.common.sync;

/**
 * R10 设置同步的<b>防抖合并</b>器 —— 纯逻辑，不依赖时钟 / 线程，便于单测。
 *
 * <p>语义（3 秒 debounce）：
 * <ul>
 *   <li>每次本地配置变化调用 {@link #noteChange(long)}，把截止时间重新推到 now + delay；</li>
 *   <li>同一窗口内多次变化只算一次上传（{@link #changeCount()} 可观测合并次数）；</li>
 *   <li>{@link #isDue(long)} 为 true 时调用方执行一次上传并 {@link #clear()}。</li>
 * </ul>
 */
public final class SettingsSyncDebouncer {

    /** 默认防抖窗口：3 秒（需求要求 2~5 秒）。 */
    public static final long DEFAULT_DELAY_MS = 3_000L;

    private final long delayMs;

    /** 最近一次变化的时间；-1 = 无待处理变化。 */
    private long lastChangeAt = -1L;

    /** 自上次 clear 以来收到的变化次数（用于单测「多次改只合并成一次」）。 */
    private int changeCount;

    public SettingsSyncDebouncer() {
        this(DEFAULT_DELAY_MS);
    }

    public SettingsSyncDebouncer(long delayMs) {
        if (delayMs <= 0) {
            throw new IllegalArgumentException("delayMs must be positive");
        }
        this.delayMs = delayMs;
    }

    public long delayMs() {
        return delayMs;
    }

    /** 记录一次本地变化（重置防抖计时）。 */
    public void noteChange(long nowMillis) {
        lastChangeAt = nowMillis;
        changeCount++;
    }

    /** 是否有未处理的变化。 */
    public boolean isPending() {
        return lastChangeAt >= 0;
    }

    /** 现在是否到了可以上传的时间。 */
    public boolean isDue(long nowMillis) {
        return isPending() && nowMillis - lastChangeAt >= delayMs;
    }

    /** 距离可上传还差多少毫秒（无待处理→0）。 */
    public long remainingMillis(long nowMillis) {
        if (!isPending()) {
            return 0;
        }
        return Math.max(0, lastChangeAt + delayMs - nowMillis);
    }

    /** 到点的绝对时间（无待处理→-1）。 */
    public long deadlineMillis() {
        return isPending() ? lastChangeAt + delayMs : -1L;
    }

    /** 自上次 clear 以来的变化次数。 */
    public int changeCount() {
        return changeCount;
    }

    /** 上传完成 / 丢弃后清空。 */
    public void clear() {
        lastChangeAt = -1L;
        changeCount = 0;
    }

    /** 纯函数式判断：给定最后一次变化时间与 now，是否已过防抖窗口（无状态版本）。 */
    public static boolean isDueStatic(long lastChangeAtMillis, long nowMillis, long delayMs) {
        if (lastChangeAtMillis < 0L || delayMs <= 0L) {
            return false;
        }
        return nowMillis - lastChangeAtMillis >= delayMs;
    }
}
