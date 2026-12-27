package com.venus.tools.waypoint.freeze;

import com.venus.tools.ToolsClient;
import com.venus.tools.common.config.ToolsConfig;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;

/**
 * 冻结管理器 — 在延迟传送等待期间冻结玩家移动包发送。
 *
 * <p>改进点（5.20.1）：
 * <ol>
 *   <li>默认安全时长提升至 {@code 4000ms}（可在设置页 2000~10000ms 调节），覆盖网络 RTT、
 *       {@code client.execute} 排队与服务端 TPS 抖动；</li>
 *   <li>配合自动确认（{@code res tpconfirm}）提供 {@link #extendAtLeast(long)}，确保在确认命令延迟
 *       发送前及确认后的完整倒计时期间都不会提前解冻；</li>
 *   <li>收到服务端传送回包（位移 ≥ 2 格或跨维度重生）时立即提前解除冻结，避免到达后仍粘滞。</li>
 * </ol>
 */
public class FreezeManager {

    public static final long DEFAULT_FREEZE_DURATION_MS = 4000L;
    public static final long MIN_FREEZE_DURATION_MS = 2000L;
    public static final long MAX_FREEZE_DURATION_MS = 10_000L;
    /** 判定为真实服务端传送到达的最小位移平方（2.0 格） */
    public static final double TELEPORT_RELEASE_DIST_SQ = 2.0d * 2.0d;

    private static volatile FreezeManager instance;

    /** 是否处于冻结状态（被 Mixin 注入点与客户端 tick 跨线程读写，需 volatile 保证可见性） */
    private volatile boolean frozen = false;

    /** 冻结开始时间（System.nanoTime，避免系统时钟跳变影响） */
    private volatile long freezeStartNanos = 0L;

    /** 本次激活的冻结持续时间（毫秒） */
    private volatile long activeDurationMs = DEFAULT_FREEZE_DURATION_MS;

    /** 默认兜底冻结持续时间（毫秒） */
    private volatile long freezeDuration = DEFAULT_FREEZE_DURATION_MS;

    /** 冻结开始时的玩家锚点坐标（用于判断是否收到真实传送位移） */
    private volatile boolean hasAnchor = false;
    private volatile double anchorX = 0.0d;
    private volatile double anchorY = 0.0d;
    private volatile double anchorZ = 0.0d;

    private FreezeManager() {
    }

    public static FreezeManager getInstance() {
        if (instance == null) {
            synchronized (FreezeManager.class) {
                if (instance == null) {
                    instance = new FreezeManager();
                }
            }
        }
        return instance;
    }

    public void register() {
        ToolsClient.LOGGER.info("注册冻结管理器");
        ClientTickEvents.END_CLIENT_TICK.register(this::onClientTick);
    }

    public static boolean isActive() {
        return instance != null && instance.frozen;
    }

    public boolean isFrozen() {
        return frozen;
    }

    public void toggle() {
        if (frozen) {
            deactivate();
        } else {
            activate(resolveConfiguredDurationMs());
        }
    }

    /** 读取设置页配置的冻结时长（未初始化时回退默认值）。 */
    public long resolveConfiguredDurationMs() {
        ToolsClient client = ToolsClient.getInstance();
        ToolsConfig cfg = client == null ? null : client.getConfig();
        if (cfg != null && cfg.getWaypoint() != null) {
            return clampDuration(cfg.getWaypoint().getFreezeDurationMs());
        }
        return clampDuration(freezeDuration);
    }

    /**
     * 激活冻结模式（若已处于冻结态，保留原锚点并刷新剩余时长为不小于 {@code durationMs}）。
     */
    public synchronized void activate(long durationMs) {
        long clamped = clampDuration(durationMs);
        long now = System.nanoTime();
        if (frozen) {
            long remainingMs = Math.max(0L, activeDurationMs - (now - freezeStartNanos) / 1_000_000L);
            if (clamped > remainingMs) {
                freezeStartNanos = now;
                activeDurationMs = clamped;
                ToolsClient.LOGGER.info("冻结模式已续期至 {} ms", clamped);
            }
            return;
        }
        captureAnchor();
        freezeStartNanos = now;
        activeDurationMs = clamped;
        frozen = true;
        ToolsClient.LOGGER.info("冻结模式已激活，持续 {} ms", clamped);
    }

    /**
     * 确保当前冻结剩余时长至少为 {@code minRemainingMs}（若未冻结则直接激活）。
     * 用于自动确认传送（{@code confirmDelay + freezeDuration}）。
     */
    public synchronized void extendAtLeast(long minRemainingMs) {
        long clamped = Math.max(MIN_FREEZE_DURATION_MS, Math.min(MAX_FREEZE_DURATION_MS + 2500L, minRemainingMs));
        if (!frozen) {
            captureAnchor();
            freezeStartNanos = System.nanoTime();
            activeDurationMs = clamped;
            frozen = true;
            ToolsClient.LOGGER.info("冻结模式已激活（含自动确认），持续 {} ms", clamped);
            return;
        }
        long now = System.nanoTime();
        long elapsedMs = (now - freezeStartNanos) / 1_000_000L;
        long neededTotal = elapsedMs + clamped;
        if (neededTotal > activeDurationMs) {
            activeDurationMs = neededTotal;
            ToolsClient.LOGGER.info("冻结模式已延长，总时长 {} ms", activeDurationMs);
        }
    }

    /** 收到服务端 {@code ClientboundPlayerPositionPacket} 时触发：若发生明显传送位移立即解除冻结。 */
    public static void onServerTeleport(double newX, double newY, double newZ) {
        FreezeManager mgr = instance;
        if (mgr == null || !mgr.frozen) {
            return;
        }
        if (shouldReleaseOnTeleport(mgr.hasAnchor, mgr.anchorX, mgr.anchorY, mgr.anchorZ, newX, newY, newZ)) {
            ToolsClient.LOGGER.info("检测到服务端传送完成，提前解除移动冻结");
            mgr.deactivate();
        }
    }

    /** 收到服务端 {@code ClientboundRespawnPacket}（跨维度传送/重生）时立即解除冻结。 */
    public static void onServerRespawn() {
        FreezeManager mgr = instance;
        if (mgr != null && mgr.frozen) {
            ToolsClient.LOGGER.info("检测到维度切换/重生，提前解除移动冻结");
            mgr.deactivate();
        }
    }

    /** 纯数学判断：收到服务端位置同步包后是否应提前解除冻结（便于单测）。 */
    public static boolean shouldReleaseOnTeleport(
            boolean hasAnchor,
            double anchorX, double anchorY, double anchorZ,
            double newX, double newY, double newZ
    ) {
        if (!hasAnchor) {
            return true;
        }
        double dx = newX - anchorX;
        double dy = newY - anchorY;
        double dz = newZ - anchorZ;
        return (dx * dx + dy * dy + dz * dz) >= TELEPORT_RELEASE_DIST_SQ;
    }

    public synchronized void deactivate() {
        if (!frozen) {
            return;
        }
        frozen = false;
        freezeStartNanos = 0L;
        hasAnchor = false;
        ToolsClient.LOGGER.info("冻结模式已解除");
    }

    private void captureAnchor() {
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.player != null) {
                anchorX = mc.player.getX();
                anchorY = mc.player.getY();
                anchorZ = mc.player.getZ();
                hasAnchor = true;
                return;
            }
        } catch (Throwable ignored) {
        }
        hasAnchor = false;
    }

    private void onClientTick(Minecraft client) {
        if (!frozen) {
            return;
        }
        if (client.player == null) {
            deactivate();
            return;
        }
        long elapsedMs = (System.nanoTime() - freezeStartNanos) / 1_000_000L;
        if (elapsedMs >= activeDurationMs) {
            deactivate();
        }
    }

    public long getFreezeDuration() {
        return freezeDuration;
    }

    public void setFreezeDuration(long durationMs) {
        this.freezeDuration = clampDuration(durationMs);
    }

    public long getRemainingTime() {
        if (!frozen) {
            return 0L;
        }
        long elapsedMs = (System.nanoTime() - freezeStartNanos) / 1_000_000L;
        return Math.max(0L, activeDurationMs - elapsedMs);
    }

    public static long clampDuration(long durationMs) {
        return Math.max(MIN_FREEZE_DURATION_MS, Math.min(MAX_FREEZE_DURATION_MS, durationMs));
    }
}
