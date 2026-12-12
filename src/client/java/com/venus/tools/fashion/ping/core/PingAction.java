package com.venus.tools.fashion.ping.core;

import com.venus.tools.ToolsClient;
import com.venus.tools.common.config.PingSettings;
import com.venus.tools.fashion.ping.PingService;
import com.venus.tools.fashion.ping.net.PingRelay;
import net.minecraft.client.Minecraft;

/**
 * 纯标点触发器 —— 按下标点键即刻完成射线拾取并发送标点，不弹出任何拦截视角的轮盘界面。
 */
public final class PingAction {

    /** 防止鼠标中键微动连点/按住误触造成的 220ms 短防抖冷却。 */
    private static final long TRIGGER_COOLDOWN_MS = 220L;
    private static volatile long lastTriggerAtMs;
    /** 最近一次按键触发结果（供 /vmfashion ping debug 诊断）。 */
    private static volatile String lastStatus = "NOT_TRIGGERED";
    private static volatile long triggerCount;

    private PingAction() {
    }

    public static String diagnosticsSummary() {
        return "triggers=" + triggerCount + " last=" + lastStatus;
    }

    /**
     * 按当前准星方向立刻执行一次纯标点（按键绑定调用）。
     *
     * @return 是否成功生成标点（开启防抖或被配置禁用时返回 {@code false}）
     */
    public static boolean pingAtCrosshair() {
        return pingAtCrosshair(null);
    }

    /**
     * 按当前准星方向立刻执行一次纯标点（支持命令显式指定覆盖类型）。
     *
     * @param overrideKind 显式指定类型时覆盖自动识别；传 {@code null} 则自动识别
     * @return 是否成功发送/入库标点
     */
    public static boolean pingAtCrosshair(PingKind overrideKind) {
        triggerCount++;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft == null || minecraft.level == null || minecraft.player == null) {
            lastStatus = "NO_WORLD";
            return false;
        }
        PingSettings settings = PingService.getInstance().settings();
        if (settings == null || !settings.isEnabled()) {
            lastStatus = "DISABLED";
            return false;
        }
        long now = System.currentTimeMillis();
        if (overrideKind == null && now - lastTriggerAtMs < TRIGGER_COOLDOWN_MS) {
            lastStatus = "COOLDOWN";
            return false;
        }

        // 未命中任何实体/方块/水面（对着空气）时直接返回，不消耗防抖冷却以便紧接着微调准星
        PingRaycast.Target target = PingRaycast.pick(minecraft, PingRaycast.resolvePickDistance(settings));
        if (target == null) {
            lastStatus = "MISS_AIR";
            return false;
        }
        lastTriggerAtMs = now;
        return sendResolvedTarget(target, overrideKind);
    }

    /** 长按预览松手确认发送标点（不消耗短按防抖判定，直接复用已选中的目标）。 */
    public static boolean confirmTarget(PingRaycast.Target target, PingKind overrideKind) {
        triggerCount++;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft == null || minecraft.level == null || minecraft.player == null) {
            lastStatus = "NO_WORLD";
            return false;
        }
        PingSettings settings = PingService.getInstance().settings();
        if (settings == null || !settings.isEnabled()) {
            lastStatus = "DISABLED";
            return false;
        }
        if (target == null) {
            lastStatus = "MISS_AIR";
            return false;
        }
        lastTriggerAtMs = System.currentTimeMillis();
        return sendResolvedTarget(target, overrideKind);
    }

    private static boolean sendResolvedTarget(PingRaycast.Target target, PingKind overrideKind) {
        PingKind kind = overrideKind != null ? overrideKind : target.kind();
        PingRelay relay = PingService.getInstance().relay();
        PingData ping = relay.sendPing(target, kind);
        if (ping != null) {
            lastStatus = "OK(" + kind.id()
                    + (target.entityUuid() != null ? ",entity=" + target.entityName() : ",block")
                    + ")";
            PingService.getInstance().onLocalPing(ping);
            return true;
        }
        lastStatus = "RELAY_DROPPED";
        ToolsClient.LOGGER.warn("标点未入库：中继未在线且已关闭本地降级");
        return false;
    }
}
