package com.venus.tools.escape.gui;

import com.venus.tools.common.gui.UnifiedConfigScreen;
import com.venus.tools.common.gui.VanillaStyle;
import com.venus.tools.common.gui.component.ThemedButton;
import com.venus.tools.common.gui.component.ToastWidget;
import com.venus.tools.escape.AutoEscapeConfig;
import com.venus.tools.escape.AutoEscapeManager;
import com.venus.tools.escape.HealthMonitorConfig;
import com.venus.tools.escape.HealthMonitorManager;
import com.venus.tools.waypoint.gui.WaypointScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * 逃逸小工具界面（虚空逃逸 + 血量监控）—— MC 原版容器双栏布局。
 *
 * <p>修复记录：
 * <ul>
 *   <li>修复 MC 26.3 SDL3 左键编号（{@code 1} 替代旧版 GLFW {@code 0}），解决切换标签页与勾选框点不动的问题；</li>
 *   <li>修复旧实现在双窗口循环与 {@code enableScissor} 内多次调用 {@code super.extractRenderState} 导致的组件重复绘制与裁剪错乱；</li>
 *   <li>改用统一的原版灰底容器双栏面板，去掉易变方框的 Unicode 符号，采用像素复选框。</li>
 * </ul>
 */
public class AutoEscapeScreen extends Screen {

    /** 鼠标左键（MC 26.3 使用 SDL3 1-based 编号）。 */
    private static final int LEFT_BUTTON = 1;

    private static final int MIN_PANEL_W = 340;
    private static final int MAX_PANEL_W = 540;
    private static final int MIN_PANEL_H = 230;
    private static final int MAX_PANEL_H = 360;
    private static final int HEADER_HEIGHT = 28;
    private static final int FOOTER_HEIGHT = 32;
    private static final int PADDING = 10;
    private static final int CARD_GAP = 8;
    private static final int LOG_LINE_H = 11;

    private final Screen parent;

    private int panelX;
    private int panelY;
    private int panelW;
    private int panelH;

    private int leftCardX;
    private int rightCardX;
    private int cardY;
    private int cardW;
    private int cardH;

    // 控件几何坐标（用于点击命中与渲染一致）
    private int voidEnableY;
    private int voidAutoConfirmY;
    private int voidLogX;
    private int voidLogY;
    private int voidLogW;
    private int voidLogH;

    private int healthEnableY;
    private int healthAutoConfirmY;
    private int healthLogX;
    private int healthLogY;
    private int healthLogW;
    private int healthLogH;

    private EditBox voidThresholdField;
    private EditBox voidCommandField;
    private EditBox voidConfirmCmdField;
    private EditBox voidConfirmDelayField;
    private EditBox healthThresholdField;
    private EditBox healthCommandField;
    private EditBox healthConfirmCmdField;
    private EditBox healthConfirmDelayField;

    private boolean thresholdInvalidVoid = false;
    private boolean thresholdInvalidHealth = false;

    private int voidLogScroll = 0;
    private int healthLogScroll = 0;

    public AutoEscapeScreen() {
        this(null);
    }

    public AutoEscapeScreen(Screen parent) {
        super(Component.literal("逃逸小工具"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        this.panelW = Math.min(MAX_PANEL_W, Math.max(240, this.width - 12));
        this.panelH = Math.min(MAX_PANEL_H, Math.max(180, this.height - 12));
        this.panelX = Math.max(2, (this.width - panelW) / 2);
        this.panelY = Math.max(2, (this.height - panelH) / 2);

        // 顶部导航切换与关闭按钮（按面板宽度自适应，避免窄屏相互遮挡）
        int topBtnY = panelY + 4;
        boolean compactHeader = panelW < 340;
        int navBtnW = compactHeader ? 62 : 82;
        int allSetBtnW = compactHeader ? 54 : 66;
        int closeBtnW = compactHeader ? 42 : 52;
        this.addRenderableWidget(ThemedButton.create(
                Component.literal(compactHeader ? "路径点" : "路径点管理"),
                button -> switchToWaypoints(),
                panelX + PADDING, topBtnY, navBtnW, 20));

        ThemedButton escapeTabBtn = ThemedButton.create(
                Component.literal(compactHeader ? "逃逸" : "逃逸小工具"),
                button -> {},
                panelX + PADDING + navBtnW + 4, topBtnY, navBtnW, 20).withAccented(true);
        this.addRenderableWidget(escapeTabBtn);

        this.addRenderableWidget(ThemedButton.create(
                Component.literal("全部设置"),
                button -> {
                    saveAllConfigs();
                    if (this.minecraft != null) {
                        this.minecraft.gui.setScreen(new UnifiedConfigScreen(this));
                    }
                },
                panelX + panelW - PADDING - closeBtnW - 4 - allSetBtnW, topBtnY, allSetBtnW, 20));

        this.addRenderableWidget(ThemedButton.create(
                Component.literal(parent == null ? "关闭" : "返回"),
                button -> onClose(),
                panelX + panelW - PADDING - closeBtnW, topBtnY, closeBtnW, 20));

        // 左右两张卡片几何
        int innerW = panelW - PADDING * 2;
        this.cardW = (innerW - CARD_GAP) / 2;
        this.leftCardX = panelX + PADDING;
        this.rightCardX = leftCardX + cardW + CARD_GAP;
        this.cardY = panelY + HEADER_HEIGHT + 8;
        this.cardH = panelH - HEADER_HEIGHT - FOOTER_HEIGHT - 16;

        AutoEscapeConfig vc = AutoEscapeManager.getInstance().getConfig();
        HealthMonitorConfig hc = HealthMonitorManager.getInstance().getConfig();

        // 左卡（虚空逃逸）控件布局
        int labelColW = 58;
        int leftFieldX = leftCardX + 8 + labelColW;
        int fieldW = Math.max(48, cardW - 16 - labelColW);
        int yL = cardY + 26;
        this.voidEnableY = yL;
        yL += 18;

        String prevVoidTh = voidThresholdField != null ? voidThresholdField.getValue() : String.valueOf(vc.getThreshold());
        voidThresholdField = makeField(leftFieldX, yL, fieldW, prevVoidTh, "-70.0", 12, text -> {
            try {
                double v = Double.parseDouble(text.trim());
                thresholdInvalidVoid = !Double.isFinite(v);
                if (!thresholdInvalidVoid) {
                    AutoEscapeManager.getInstance().setThreshold(v);
                }
            } catch (NumberFormatException ignored) {
                thresholdInvalidVoid = !text.isBlank();
            }
        });
        this.addRenderableWidget(voidThresholdField);
        yL += 22;

        String prevVoidCmd = voidCommandField != null ? voidCommandField.getValue() : vc.getCommand();
        voidCommandField = makeField(leftFieldX, yL, fieldW, prevVoidCmd, "/ehomes home", 64,
                text -> AutoEscapeManager.getInstance().setCommand(text));
        this.addRenderableWidget(voidCommandField);
        yL += 22;

        this.voidAutoConfirmY = yL;
        yL += 17;
        int delayW = 46;
        int confirmCmdW = Math.max(40, fieldW - delayW - 4);
        String prevVoidConfirmCmd = voidConfirmCmdField != null ? voidConfirmCmdField.getValue() : vc.getConfirmCommand();
        voidConfirmCmdField = makeField(leftFieldX, yL, confirmCmdW, prevVoidConfirmCmd, "确认命令", 64,
                text -> vc.setConfirmCommand(text));
        this.addRenderableWidget(voidConfirmCmdField);
        String prevVoidDelay = voidConfirmDelayField != null ? voidConfirmDelayField.getValue() : String.valueOf(vc.getConfirmDelay());
        voidConfirmDelayField = makeField(leftFieldX + confirmCmdW + 4, yL, delayW, prevVoidDelay, "ms", 6, text -> {
            try {
                int ms = Integer.parseInt(text.trim());
                vc.setConfirmDelay(AutoEscapeManager.safeConfirmDelayMs(ms));
            } catch (NumberFormatException ignored) {
            }
        });
        this.addRenderableWidget(voidConfirmDelayField);
        yL += 42;
        this.voidLogX = leftCardX + 8;
        this.voidLogY = Math.min(yL, cardY + cardH - 28);
        this.voidLogW = cardW - 16;
        this.voidLogH = Math.max(20, cardY + cardH - 6 - this.voidLogY);

        // 右卡（血量监控）控件布局
        int rightFieldX = rightCardX + 8 + labelColW;
        int yR = cardY + 26;
        this.healthEnableY = yR;
        yR += 18;

        String prevHealthTh = healthThresholdField != null ? healthThresholdField.getValue() : String.valueOf(hc.getThreshold());
        healthThresholdField = makeField(rightFieldX, yR, fieldW, prevHealthTh, "10.0", 12, text -> {
            try {
                double v = Double.parseDouble(text.trim());
                thresholdInvalidHealth = !Double.isFinite(v) || v < 0;
                if (!thresholdInvalidHealth) {
                    HealthMonitorManager.getInstance().setThreshold(v);
                }
            } catch (NumberFormatException ignored) {
                thresholdInvalidHealth = !text.isBlank();
            }
        });
        this.addRenderableWidget(healthThresholdField);
        yR += 22;

        String prevHealthCmd = healthCommandField != null ? healthCommandField.getValue() : hc.getCommand();
        healthCommandField = makeField(rightFieldX, yR, fieldW, prevHealthCmd, "/home", 64,
                text -> HealthMonitorManager.getInstance().setCommand(text));
        this.addRenderableWidget(healthCommandField);
        yR += 22;

        this.healthAutoConfirmY = yR;
        yR += 17;
        String prevHealthConfirmCmd = healthConfirmCmdField != null ? healthConfirmCmdField.getValue() : hc.getConfirmCommand();
        healthConfirmCmdField = makeField(rightFieldX, yR, confirmCmdW, prevHealthConfirmCmd, "确认命令", 64,
                text -> hc.setConfirmCommand(text));
        this.addRenderableWidget(healthConfirmCmdField);
        String prevHealthDelay = healthConfirmDelayField != null ? healthConfirmDelayField.getValue() : String.valueOf(hc.getConfirmDelay());
        healthConfirmDelayField = makeField(rightFieldX + confirmCmdW + 4, yR, delayW, prevHealthDelay, "ms", 6, text -> {
            try {
                int ms = Integer.parseInt(text.trim());
                hc.setConfirmDelay(AutoEscapeManager.safeConfirmDelayMs(ms));
            } catch (NumberFormatException ignored) {
            }
        });
        this.addRenderableWidget(healthConfirmDelayField);
        yR += 42;
        this.healthLogX = rightCardX + 8;
        this.healthLogY = Math.min(yR, cardY + cardH - 28);
        this.healthLogW = cardW - 16;
        this.healthLogH = Math.max(20, cardY + cardH - 6 - this.healthLogY);

        // 底部保存与清空日志按钮
        int saveBtnW = 84;
        int clearLogBtnW = 64;
        int saveBtnX = panelX + panelW - PADDING - saveBtnW;
        int footerBtnY = panelY + panelH - FOOTER_HEIGHT + 6;
        this.addRenderableWidget(ThemedButton.create(
                Component.literal("清空日志"),
                button -> {
                    AutoEscapeManager.getInstance().clearLogs();
                    HealthMonitorManager.getInstance().clearLogs();
                    voidLogScroll = 0;
                    healthLogScroll = 0;
                    ToastWidget.showInfo("已清空触发日志");
                },
                saveBtnX - 6 - clearLogBtnW, footerBtnY, clearLogBtnW, 20));
        this.addRenderableWidget(ThemedButton.create(
                Component.literal("保存配置"),
                button -> {
                    if (thresholdInvalidVoid || thresholdInvalidHealth) {
                        ToastWidget.showError("阈值格式无效，请修正后再保存");
                        return;
                    }
                    saveAllConfigs();
                    ToastWidget.showSuccess("逃逸配置已保存");
                },
                saveBtnX, footerBtnY, saveBtnW, 20).withAccented(true));
    }

    private EditBox makeField(int x, int y, int w, String value, String placeholder, int maxLen,
                              java.util.function.Consumer<String> listener) {
        EditBox field = new EditBox(this.font, x, y, w, 16, Component.literal(""));
        field.setHint(Component.literal(placeholder).withStyle(s -> s.withColor(0xFF9E9E9E)));
        field.setMaxLength(maxLen);
        field.setValue(value == null ? "" : value);
        field.setResponder(listener);
        return field;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        context.fill(0, 0, this.width, this.height, VanillaStyle.overlayColor());
        VanillaStyle.panel(context, panelX, panelY, panelW, panelH);
        VanillaStyle.headerBanner(context, panelX, panelY, panelW, HEADER_HEIGHT, 1.0f, false);

        Minecraft mc = Minecraft.getInstance();

        // 左卡：虚空逃逸
        AutoEscapeConfig vc = AutoEscapeManager.getInstance().getConfig();
        drawEscapeCard(context, mc, leftCardX, cardY, cardW, cardH,
                "虚空逃逸", vc.isEnabled(),
                voidEnableY, voidAutoConfirmY, vc.isAutoConfirm(),
                voidLogX, voidLogY, voidLogW, voidLogH,
                AutoEscapeManager.getInstance().getLogEntries(), voidLogScroll,
                true, mouseX, mouseY);

        // 右卡：血量监控
        HealthMonitorConfig hc = HealthMonitorManager.getInstance().getConfig();
        drawEscapeCard(context, mc, rightCardX, cardY, cardW, cardH,
                "血量监控", hc.isEnabled(),
                healthEnableY, healthAutoConfirmY, hc.isAutoConfirm(),
                healthLogX, healthLogY, healthLogW, healthLogH,
                HealthMonitorManager.getInstance().getLogEntries(), healthLogScroll,
                false, mouseX, mouseY);

        // 底栏提示与分隔线
        VanillaStyle.separator(context, panelX + 6, panelX + panelW - 6, panelY + panelH - FOOTER_HEIGHT);
        int footerTextMaxW = Math.max(40, panelW - PADDING * 2 - 160);
        drawText(context, trimToWidth("输入自动暂存；离开界面或点击「保存配置」落盘", footerTextMaxW),
                panelX + PADDING, panelY + panelH - FOOTER_HEIGHT + 12, VanillaStyle.mutedTextColor());

        // 控件只在这里渲染一次
        super.extractRenderState(context, mouseX, mouseY, delta);
        ToastWidget.render(context);
    }

    private void drawEscapeCard(GuiGraphicsExtractor context, Minecraft mc,
                                int cx, int cy, int cw, int ch,
                                String title, boolean enabled,
                                int enableY, int autoConfirmY, boolean autoConfirm,
                                int logX, int logY, int logW, int logH,
                                List<String> logs, int scroll,
                                boolean isVoidCard, int mouseX, int mouseY) {
        // 卡片底板（精致分段卡片 + 启用态顶部圆角适应亮条）
        VanillaStyle.sectionCard(context, cx, cy, cw, ch, 1.0f);
        if (enabled) {
            context.fill(cx + 3, cy + 1, cx + cw - 3, cy + 3, VanillaStyle.successColor());
        }
        drawText(context, title, cx + 8, cy + 7, VanillaStyle.textColor());
        String badge = enabled ? "[运行中]" : "[已停用]";
        int badgeColor = enabled ? VanillaStyle.successColor() : VanillaStyle.mutedTextColor();
        drawText(context, badge, cx + cw - 8 - this.font.width(badge), cy + 7, badgeColor);
        VanillaStyle.separator(context, cx + 4, cx + cw - 4, cy + 20);

        // 启用开关像素复选框
        int cbX = cx + 8;
        boolean enableHovered = isCheckHovered(mouseX, mouseY, cbX, enableY, "启用此监控");
        VanillaStyle.checkbox(context, cbX, enableY + 1, enabled ? 1 : 0, enableHovered);
        drawText(context, "启用此监控", cbX + 14, enableY + 2,
                enabled ? VanillaStyle.successColor() : VanillaStyle.textColor());

        // 输入标签
        int fieldStartY = enableY + 18;
        drawText(context, isVoidCard ? "高度阈值：" : "血量阈值：", cbX, fieldStartY + 4, VanillaStyle.textColor());
        drawText(context, "逃逸命令：", cbX, fieldStartY + 26, VanillaStyle.textColor());

        // 自动确认复选框与确认命令/延迟标签
        boolean acHovered = isCheckHovered(mouseX, mouseY, cbX, autoConfirmY, "自动发送确认命令");
        VanillaStyle.checkbox(context, cbX, autoConfirmY + 1, autoConfirm ? 1 : 0, acHovered);
        drawText(context, "自动发送确认命令", cbX + 14, autoConfirmY + 2,
                autoConfirm ? VanillaStyle.successColor() : VanillaStyle.mutedTextColor());
        drawText(context, "确认/延迟：", cbX, autoConfirmY + 21, VanillaStyle.mutedTextColor());

        // 实时状态行
        int statusY = autoConfirmY + 37;
        boolean invalid = isVoidCard ? thresholdInvalidVoid : thresholdInvalidHealth;
        if (invalid) {
            drawText(context, "阈值格式无效（请输入合法数字）", cbX, statusY, VanillaStyle.dangerColor());
        } else if (mc.player != null) {
            if (isVoidCard) {
                double py = mc.player.getY();
                boolean trig = AutoEscapeManager.getInstance().isTriggered();
                drawText(context, String.format("当前高度：Y=%.1f", py), cbX, statusY, VanillaStyle.textColor());
                String st = !enabled ? "未启用" : (trig ? "已触发" : "安全");
                int stColor = !enabled ? VanillaStyle.mutedTextColor()
                        : (trig ? VanillaStyle.dangerColor() : VanillaStyle.successColor());
                drawText(context, st, cx + cw - 8 - this.font.width(st), statusY, stColor);
            } else {
                float hp = mc.player.getHealth();
                boolean trig = HealthMonitorManager.getInstance().isTriggered();
                drawText(context, String.format("当前生命：%.1f / 20", hp), cbX, statusY, VanillaStyle.textColor());
                String st = !enabled ? "未启用" : (trig ? "已触发" : "正常");
                int stColor = !enabled ? VanillaStyle.mutedTextColor()
                        : (trig ? VanillaStyle.dangerColor() : VanillaStyle.successColor());
                drawText(context, st, cx + cw - 8 - this.font.width(st), statusY, stColor);
            }
        } else {
            drawText(context, "状态：未进入游戏世界", cbX, statusY, VanillaStyle.mutedTextColor());
        }

        // 日志标题与凹槽框
        drawText(context, "触发日志", logX, logY - 11, VanillaStyle.mutedTextColor());
        VanillaStyle.slot(context, logX, logY, logW, logH);
        renderLogBox(context, logs, scroll, logX + 4, logY + 4, logW - 8, logH - 8);
    }

    private void renderLogBox(GuiGraphicsExtractor context, List<String> logs, int scroll,
                              int x, int y, int w, int h) {
        if (logs.isEmpty()) {
            drawText(context, "暂无触发记录", x, y + 2, VanillaStyle.mutedTextColor());
            return;
        }
        int visibleLines = Math.max(1, h / LOG_LINE_H);
        int maxScroll = Math.max(0, logs.size() - visibleLines);
        int safeScroll = Math.max(0, Math.min(maxScroll, scroll));
        int start = Math.max(0, logs.size() - visibleLines - safeScroll);
        int end = Math.min(logs.size(), start + visibleLines);

        context.enableScissor(x, y, x + w, y + h);
        int ly = y;
        for (int i = start; i < end; i++) {
            String line = trimToWidth(logs.get(i), w - 6);
            drawText(context, line, x, ly, VanillaStyle.textColor());
            ly += LOG_LINE_H;
        }
        context.disableScissor();

        // 若有滚动，画极简原版滑块指示
        if (maxScroll > 0) {
            int trackX = x + w - 4;
            context.fill(trackX, y, trackX + 3, y + h, VanillaStyle.scrollbarBgColor());
            int thumbH = Math.max(8, (int) ((float) visibleLines / logs.size() * h));
            int thumbY = y + (int) ((float) (maxScroll - safeScroll) / maxScroll * (h - thumbH));
            context.fill(trackX, thumbY, trackX + 3, thumbY + thumbH, VanillaStyle.scrollbarColor());
        }
    }

    private boolean isCheckHovered(double mx, double my, int x, int y, String label) {
        int w = 14 + this.font.width(label);
        return mx >= x && mx <= x + w && my >= y && my <= y + 14;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == LEFT_BUTTON) {
            double mx = event.x();
            double my = event.y();

            if (isCheckHovered(mx, my, leftCardX + 8, voidEnableY, "启用此监控")) {
                AutoEscapeManager.getInstance().toggle();
                boolean on = AutoEscapeManager.getInstance().getConfig().isEnabled();
                ToastWidget.showInfo(on ? "虚空自动逃逸已启用" : "虚空自动逃逸已停用");
                return true;
            }
            if (isCheckHovered(mx, my, leftCardX + 8, voidAutoConfirmY, "自动发送确认命令")) {
                AutoEscapeConfig vc = AutoEscapeManager.getInstance().getConfig();
                AutoEscapeManager.getInstance().setAutoConfirm(!vc.isAutoConfirm());
                return true;
            }
            if (isCheckHovered(mx, my, rightCardX + 8, healthEnableY, "启用此监控")) {
                HealthMonitorManager.getInstance().toggle();
                boolean on = HealthMonitorManager.getInstance().getConfig().isEnabled();
                ToastWidget.showInfo(on ? "血量监控已启用" : "血量监控已停用");
                return true;
            }
            if (isCheckHovered(mx, my, rightCardX + 8, healthAutoConfirmY, "自动发送确认命令")) {
                HealthMonitorConfig hc = HealthMonitorManager.getInstance().getConfig();
                HealthMonitorManager.getInstance().setAutoConfirm(!hc.isAutoConfirm());
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        int step = verticalAmount > 0 ? 1 : -1;
        if (mouseX >= voidLogX && mouseX <= voidLogX + voidLogW
                && mouseY >= voidLogY && mouseY <= voidLogY + voidLogH) {
            int max = Math.max(0, AutoEscapeManager.getInstance().getLogEntries().size()
                    - Math.max(1, (voidLogH - 8) / LOG_LINE_H));
            voidLogScroll = Math.max(0, Math.min(max, voidLogScroll + step));
            return true;
        }
        if (mouseX >= healthLogX && mouseX <= healthLogX + healthLogW
                && mouseY >= healthLogY && mouseY <= healthLogY + healthLogH) {
            int max = Math.max(0, HealthMonitorManager.getInstance().getLogEntries().size()
                    - Math.max(1, (healthLogH - 8) / LOG_LINE_H));
            healthLogScroll = Math.max(0, Math.min(max, healthLogScroll + step));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    @Override
    public boolean keyPressed(KeyEvent input) {
        if (input.isEscape()) {
            onClose();
            return true;
        }
        if (input.key() == com.mojang.blaze3d.platform.InputConstants.KEY_RETURN
                || input.key() == com.mojang.blaze3d.platform.InputConstants.KEY_NUMPADENTER) {
            if (thresholdInvalidVoid || thresholdInvalidHealth) {
                ToastWidget.showError("阈值格式无效，请修正后再保存");
                return true;
            }
            saveAllConfigs();
            ToastWidget.showSuccess("逃逸配置已保存");
            return true;
        }
        return super.keyPressed(input);
    }

    private void switchToWaypoints() {
        saveAllConfigs();
        if (this.minecraft != null) {
            if (this.parent instanceof WaypointScreen) {
                this.minecraft.gui.setScreen(this.parent);
                return;
            }
            this.minecraft.gui.setScreen(new WaypointScreen(this));
        }
    }

    private void saveAllConfigs() {
        AutoEscapeManager.getInstance().saveConfig();
        HealthMonitorManager.getInstance().saveConfig();
    }

    @Override
    public void onClose() {
        saveAllConfigs();
        if (this.minecraft != null) {
            this.minecraft.gui.setScreen(parent);
        }
    }

    private String trimToWidth(String text, int maxWidth) {
        if (text == null || maxWidth <= 0) {
            return "";
        }
        if (this.font.width(text) <= maxWidth) {
            return text;
        }
        String ellipsis = "...";
        int limit = Math.max(0, maxWidth - this.font.width(ellipsis));
        return this.font.plainSubstrByWidth(text, limit) + ellipsis;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean isInGameUi() {
        return this.minecraft != null && this.minecraft.level != null;
    }

    private void drawText(GuiGraphicsExtractor context, String text, int x, int y, int color) {
        context.text(this.font, text, x, y, color, false);
    }
}
