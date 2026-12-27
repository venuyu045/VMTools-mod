package com.venus.tools.tab;

import com.mojang.blaze3d.platform.InputConstants;
import com.venus.tools.ToolsClient;
import com.venus.tools.common.config.ToolsConfig;
import net.minecraft.client.Minecraft;

/**
 * Tab 列表交互模式状态机（#3）：
 * 按住 Tab 时按鼠标右键展开固定并解锁光标（无需再长按 Tab），再次右键或按 Esc 时关闭恢复视角控制。
 */
public final class TabInteractionState {

    private static boolean interactive = false;

    private TabInteractionState() {
    }

    public static boolean isInteractive() {
        return interactive;
    }

    public static boolean shouldKeepTabOpen() {
        return interactive && isEnhancedTabEnabled();
    }

    public static boolean isEnhancedTabEnabled() {
        ToolsClient client = ToolsClient.getInstance();
        ToolsConfig cfg = client == null ? null : client.getConfig();
        return cfg == null || cfg.getCommon().isEnhancedTabEnabled();
    }

    /** 与原版 {@code Hud#extractTabList} 保持一致，避免单人无计分板时进入“隐形锁鼠”态。 */
    private static boolean canShowTabList(Minecraft mc) {
        if (mc == null || mc.player == null || mc.level == null) {
            return false;
        }
        if (!mc.isLocalServer()) {
            return true;
        }
        var conn = mc.getConnection();
        if (conn != null && conn.getListedOnlinePlayers().size() > 1) {
            return true;
        }
        return mc.level.getScoreboard().getDisplayObjective(net.minecraft.world.scores.DisplaySlot.LIST) != null;
    }

    /** 每客户端 tick 检查：打开其他界面 / 断开连接 / 关闭功能时立即恢复鼠标捕获。 */
    public static void tick(Minecraft mc) {
        if (!interactive) {
            return;
        }
        if (mc == null || mc.player == null || mc.level == null
                || mc.gui.screen() != null
                || !isEnhancedTabEnabled()
                || !canShowTabList(mc)) {
            deactivate(mc);
        }
    }

    public static void activate(Minecraft mc) {
        if (interactive || mc == null) {
            return;
        }
        interactive = true;
        if (mc.mouseHandler != null) {
            mc.mouseHandler.releaseMouse();
        }
    }

    public static void deactivate(Minecraft mc) {
        if (!interactive) {
            return;
        }
        interactive = false;
        EnhancedTabOverlay.resetInteraction();
        if (mc != null && mc.mouseHandler != null && mc.gui.screen() == null && mc.isWindowActive()) {
            mc.mouseHandler.grabMouse();
        }
    }

    public static void onDisconnect() {
        interactive = false;
        EnhancedTabOverlay.resetInteraction();
    }

    /**
     * 处理 {@code MouseHandler#onButton} 事件。
     *
     * @return {@code true} 表示事件已被增强 Tab 列表消费，应取消原版游戏按键处理。
     */
    public static boolean onMouseButton(Minecraft mc, int button, int action) {
        if (mc == null || mc.player == null || mc.gui.screen() != null || !isEnhancedTabEnabled()) {
            return false;
        }
        if (!interactive) {
            if (mc.options != null && mc.options.keyPlayerList.isDown()
                    && button == InputConstants.MOUSE_BUTTON_RIGHT && action == InputConstants.PRESS
                    && canShowTabList(mc)) {
                activate(mc);
                return true;
            }
            return false;
        }

        // 交互模式已展开固定：先交由 Tab 列表尝试处理右键（如关闭详情卡），未命中时关闭列表；其余点击拦截防误触
        if (action == InputConstants.PRESS) {
            if (mc.mouseHandler != null && mc.getWindow() != null) {
                double scaledX = mc.mouseHandler.getScaledXPos(mc.getWindow());
                double scaledY = mc.mouseHandler.getScaledYPos(mc.getWindow());
                if (EnhancedTabOverlay.handleMouseClick(mc, scaledX, scaledY, button)) {
                    return true;
                }
            }
            if (button == InputConstants.MOUSE_BUTTON_RIGHT) {
                deactivate(mc);
                return true;
            }
        }
        return true;
    }

    /**
     * 处理 {@code MouseHandler#onScroll} 事件。
     *
     * @return {@code true} 表示滚轮已被增强 Tab 列表消费。
     */
    public static boolean onMouseScroll(Minecraft mc, double verticalOffset) {
        if (!interactive || mc == null || mc.gui.screen() != null || !isEnhancedTabEnabled()) {
            return false;
        }
        EnhancedTabOverlay.handleScroll(verticalOffset);
        return true;
    }
}
