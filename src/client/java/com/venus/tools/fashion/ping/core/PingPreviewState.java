package com.venus.tools.fashion.ping.core;

import com.mojang.blaze3d.platform.InputConstants;
import com.venus.tools.common.config.PingSettings;
import com.venus.tools.common.keybind.ToolsKeyMappings;
import com.venus.tools.fashion.ping.PingService;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

/**
 * 标点按键短按 / 长按预览状态机（#5）。
 *
 * <ul>
 *   <li>短按（{@code < 180ms} 松开）：立即在准星处发送快捷标点；</li>
 *   <li>长按（{@code >= 180ms} 仍按住）：进入高亮预览模式，实时追踪准星方块/实体；松手确认标点；</li>
 *   <li>预览期间按鼠标右键或 {@code Esc}：立即取消本次标点（松开标点键后恢复空闲）。</li>
 * </ul>
 */
public final class PingPreviewState {

    /** 判定长按的阈值（毫秒）。 */
    public static final long LONG_PRESS_THRESHOLD_MS = 180L;

    public enum Phase {
        IDLE,
        PENDING_PRESS,
        PREVIEWING,
        CANCELLED
    }

    public enum TransitionAction {
        NONE,
        QUICK_PING,
        ENTER_PREVIEW,
        UPDATE_PREVIEW,
        CONFIRM_PREVIEW,
        CANCELLED
    }

    /** 可脱离 Minecraft 独立单测的纯状态机内核。 */
    public static final class StateMachine {
        private final long longPressThresholdMs;
        private Phase phase = Phase.IDLE;
        private long pressStartMs;

        public StateMachine() {
            this(LONG_PRESS_THRESHOLD_MS);
        }

        public StateMachine(long longPressThresholdMs) {
            this.longPressThresholdMs = Math.max(50L, longPressThresholdMs);
        }

        public Phase phase() {
            return phase;
        }

        public long pressStartMs() {
            return pressStartMs;
        }

        public void reset() {
            phase = Phase.IDLE;
            pressStartMs = 0L;
        }

        public void forceCancel(boolean keyStillDown) {
            if (phase == Phase.PENDING_PRESS || phase == Phase.PREVIEWING) {
                phase = keyStillDown ? Phase.CANCELLED : Phase.IDLE;
            }
        }

        public TransitionAction update(boolean keyDown, boolean clicked, boolean cancelRequested, long nowMs) {
            if (cancelRequested && (phase == Phase.PENDING_PRESS || phase == Phase.PREVIEWING)) {
                phase = keyDown ? Phase.CANCELLED : Phase.IDLE;
                return TransitionAction.CANCELLED;
            }
            if (phase == Phase.CANCELLED) {
                if (!keyDown) {
                    phase = Phase.IDLE;
                }
                return TransitionAction.NONE;
            }
            // 在两 tick 之间快速完成一次“按下并松开”
            if (clicked && !keyDown) {
                Phase prev = phase;
                phase = Phase.IDLE;
                return prev == Phase.PREVIEWING
                        ? TransitionAction.CONFIRM_PREVIEW
                        : TransitionAction.QUICK_PING;
            }
            if (keyDown) {
                if (phase == Phase.IDLE) {
                    phase = Phase.PENDING_PRESS;
                    pressStartMs = nowMs;
                    return TransitionAction.NONE;
                }
                if (phase == Phase.PENDING_PRESS) {
                    if (nowMs - pressStartMs >= longPressThresholdMs) {
                        phase = Phase.PREVIEWING;
                        return TransitionAction.ENTER_PREVIEW;
                    }
                    return TransitionAction.NONE;
                }
                if (phase == Phase.PREVIEWING) {
                    return TransitionAction.UPDATE_PREVIEW;
                }
                return TransitionAction.NONE;
            }
            // keyDown == false
            if (phase == Phase.PENDING_PRESS) {
                phase = Phase.IDLE;
                if (nowMs - pressStartMs >= longPressThresholdMs) {
                    return TransitionAction.CONFIRM_PREVIEW;
                }
                return TransitionAction.QUICK_PING;
            }
            if (phase == Phase.PREVIEWING) {
                phase = Phase.IDLE;
                return TransitionAction.CONFIRM_PREVIEW;
            }
            return TransitionAction.NONE;
        }
    }

    private static final StateMachine MACHINE = new StateMachine(LONG_PRESS_THRESHOLD_MS);
    private static volatile PingRaycast.Target previewTarget;

    private PingPreviewState() {
    }

    /** 每客户端 tick 由 {@link ToolsKeyMappings} 调用。 */
    public static void tick(Minecraft mc) {
        if (mc == null) {
            return;
        }
        PingSettings settings = PingService.getInstance().settings();
        boolean enabled = settings != null && settings.isEnabled();
        if (mc.gui.screen() != null || mc.player == null || mc.level == null || !enabled) {
            consumePendingKey(ToolsKeyMappings.pingKey());
            reset();
            return;
        }

        KeyMapping pingKey = ToolsKeyMappings.pingKey();
        if (pingKey == null) {
            reset();
            return;
        }

        boolean keyDown = pingKey.isDown();
        boolean clicked = consumePendingKey(pingKey);
        boolean cancelRequested = (MACHINE.phase() == Phase.PREVIEWING || MACHINE.phase() == Phase.PENDING_PRESS)
                && isCancelKeyDown(mc);
        if (cancelRequested) {
            consumePendingKey(mc.options.keyUse);
        }

        long now = System.currentTimeMillis();
        TransitionAction action = MACHINE.update(keyDown, clicked, cancelRequested, now);
        switch (action) {
            case QUICK_PING -> {
                previewTarget = null;
                PingAction.pingAtCrosshair();
            }
            case ENTER_PREVIEW, UPDATE_PREVIEW -> {
                refreshTarget(mc, settings);
            }
            case CONFIRM_PREVIEW -> {
                PingRaycast.Target confirmed = previewTarget;
                if (confirmed == null) {
                    confirmed = PingRaycast.pick(mc, PingRaycast.resolvePickDistance(settings));
                }
                previewTarget = null;
                if (confirmed != null) {
                    PingAction.confirmTarget(confirmed, null);
                }
            }
            case CANCELLED -> {
                previewTarget = null;
            }
            case NONE -> {
                if (MACHINE.phase() != Phase.PREVIEWING) {
                    previewTarget = null;
                }
            }
        }
    }

    /** 渲染线程每帧刷新一次预览准星，保证高刷屏下 3D 高亮丝滑跟随。 */
    public static void refreshInRenderFrame(Minecraft mc) {
        if (mc == null || mc.level == null || mc.player == null || mc.gui.screen() != null) {
            return;
        }
        if (MACHINE.phase() != Phase.PREVIEWING) {
            return;
        }
        PingSettings settings = PingService.getInstance().settings();
        if (settings == null || !settings.isEnabled()) {
            reset();
            return;
        }
        refreshTarget(mc, settings);
    }

    /** 被 Mixin 拦截右键或 Esc 时调用：立即取消预览。 */
    public static boolean cancelFromInput() {
        Phase current = MACHINE.phase();
        if (current != Phase.PREVIEWING && current != Phase.PENDING_PRESS) {
            return false;
        }
        KeyMapping pingKey = ToolsKeyMappings.pingKey();
        boolean keyDown = pingKey != null && pingKey.isDown();
        MACHINE.forceCancel(keyDown);
        previewTarget = null;
        return true;
    }

    public static boolean isPreviewing() {
        return MACHINE.phase() == Phase.PREVIEWING;
    }

    public static boolean isPendingOrPreviewing() {
        Phase p = MACHINE.phase();
        return p == Phase.PENDING_PRESS || p == Phase.PREVIEWING;
    }

    public static Phase phase() {
        return MACHINE.phase();
    }

    public static PingRaycast.Target currentTarget() {
        return MACHINE.phase() == Phase.PREVIEWING ? previewTarget : null;
    }

    public static void reset() {
        MACHINE.reset();
        previewTarget = null;
    }

    private static void refreshTarget(Minecraft mc, PingSettings settings) {
        previewTarget = PingRaycast.pick(mc, PingRaycast.resolvePickDistance(settings));
    }

    private static boolean isCancelKeyDown(Minecraft mc) {
        try {
            if (mc.options != null && mc.options.keyUse != null && mc.options.keyUse.isDown()) {
                return true;
            }
            return InputConstants.isKeyDown(InputConstants.KEY_ESCAPE);
        } catch (Throwable t) {
            return false;
        }
    }

    private static boolean consumePendingKey(KeyMapping mapping) {
        if (mapping == null) {
            return false;
        }
        boolean clicked = false;
        while (mapping.consumeClick()) {
            clicked = true;
        }
        return clicked;
    }
}
