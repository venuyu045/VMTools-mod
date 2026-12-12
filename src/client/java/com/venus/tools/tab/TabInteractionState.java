package com.venus.tools.tab;

import com.mojang.blaze3d.platform.InputConstants;
import com.venus.tools.ToolsClient;
import com.venus.tools.common.config.ToolsConfig;
import net.minecraft.client.Minecraft;

/**
 * Tab 列表交互模式状态机（#3）：
 * 按住 Tab 时按鼠标右键解锁光标并进入交互模式，松开 Tab 时自动恢复视角控制。
 */
public final class TabInteractionState {

    private static boolean interactive = false;

    private TabInteractionState() {
    }

    public static boolean isInteractive() {
        return interactive;
    }

    public static boolean isEnhancedTabEnabled() {
        ToolsClient client = ToolsClient.getInstance();
        ToolsConfig cfg = client == null ? null : client.getConfig();
        return cfg == null || cfg.getCommon().isEnhancedTabEnabled();
    }

    /** 每客户端 tick 检查：松开 Tab / 打开其他界面 / 断开连接时立即恢复鼠标捕获。 */
    public static void tick(Minecraft mc) {
        if (!interactive) {
            return;
        }
        if (mc == null || mc.player == null || mc.level == null
                || mc.gui.screen() != null
                || !isEnhancedTabEnabled()
                || mc.options == null
                || !mc.options.keyPlayerList.isDown()) {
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
        if (mc.options == null || !mc.options.keyPlayerList.isDown()) {
            if (interactive) {
                deactivate(mc);
            }
            return false;
        }
        if (!interactive) {
            if (button == InputConstants.MOUSE_BUTTON_RIGHT && action == InputConstants.PRESS) {
                activate(mc);
                return true;
            }
            return false;
        }

        // 交互模式激活中：拦截全部鼠标点击，防止误触攻击/放置方块
        if (action == InputConstants.PRESS) {
            double scaledX = mc.mouseHandler.getScaledXPos(mc.getWindow());
            double scaledY = mc.mouseHandler.getScaledYPos(mc.getWindow());
            boolean handled = EnhancedTabOverlay.handleMouseClick(mc, scaledX, scaledY, button);
            if (!handled && button == InputConstants.MOUSE_BUTTON_RIGHT) {
                deactivate(mc);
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
        if (mc.options == null || !mc.options.keyPlayerList.isDown()) {
            return false;
        }
        EnhancedTabOverlay.handleScroll(verticalOffset);
        return true;
    }
}
