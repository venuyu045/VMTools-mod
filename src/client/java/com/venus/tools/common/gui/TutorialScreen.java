package com.venus.tools.common.gui;

import com.mojang.blaze3d.platform.InputConstants;
import com.venus.tools.ToolsClient;
import com.venus.tools.common.config.CommonSettings;
import com.venus.tools.common.config.ToolsConfig;
import com.venus.tools.common.config.UiTheme;
import com.venus.tools.common.gui.component.ThemedButton;
import com.venus.tools.common.gui.component.ToastWidget;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

/**
 * 首次进入世界时触发的 Spotlight 高亮分步气泡教程界面。
 *
 * <p>采用「全屏压暗 + 聚光灯挖孔高亮区 + 指向型图文气泡卡片」的轻量引导方式：
 * <ul>
 *   <li>支持「上一步 / 下一步 / 跳过教程 / 开始使用」与键盘左右方向键 / Enter / Esc；</li>
 *   <li>实时读取玩家当前快捷键设置，动态显示键位胶囊；</li>
 *   <li>欢迎页内置一键切换「橡木插图主题」按钮，方便玩家直接体验全新插画风格。</li>
 * </ul>
 */
public class TutorialScreen extends Screen {

    private static final int BUBBLE_W = 320;
    private static final int BUBBLE_H = 184;
    private static final int HEADER_H = 26;
    private static final int DIM_COLOR = 0xAE0A0D12;

    private final Screen parent;
    private final boolean markCompleteOnClose;
    private final java.util.List<TutorialSteps.TutorialStep> steps;

    private int stepIndex = 0;
    private long openedAtMs = System.currentTimeMillis();

    // 当前帧计算的布局（供渲染与气泡指针复用）
    private int spotX, spotY, spotW, spotH;
    private boolean hasSpotlight;
    private int bubbleX, bubbleY;

    private ThemedButton prevBtn;
    private ThemedButton nextBtn;
    private ThemedButton skipBtn;
    private ThemedButton themeQuickBtn;

    public TutorialScreen(Screen parent, boolean markCompleteOnClose) {
        super(Component.literal("VMTools 新手教程"));
        this.parent = parent;
        this.markCompleteOnClose = markCompleteOnClose;
        ToolsConfig cfg = ToolsClient.getInstance() != null ? ToolsClient.getInstance().getConfig() : new ToolsConfig();
        this.steps = TutorialSteps.buildSteps(cfg.getKeybinds());
        this.stepIndex = 0;
    }

    /** 首次进世界自动弹出教程。 */
    public static void openFirstTime() {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null) {
            mc.gui.setScreen(new TutorialScreen(null, true));
        }
    }

    /** 从设置页手动重播教程。 */
    public static void openReplay(Screen parent) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null) {
            mc.gui.setScreen(new TutorialScreen(parent, false));
        }
    }

    @Override
    protected void init() {
        computeLayout();
        rebuildStepWidgets();
    }

    private void rebuildStepWidgets() {
        this.clearWidgets();
        computeLayout();

        TutorialSteps.TutorialStep step = currentStep();
        boolean isFirst = stepIndex <= 0;
        boolean isLast = stepIndex >= steps.size() - 1;

        int footerY = bubbleY + BUBBLE_H - 28;

        // 左下：跳过教程
        skipBtn = ThemedButton.create(
                Component.literal(isLast ? "关闭" : "跳过教程"),
                b -> finishTutorial(true),
                bubbleX + 10, footerY, 60, 19);
        this.addRenderableWidget(skipBtn);

        // 右下：上一步 + 下一步/开始使用
        int nextW = isLast ? 68 : 56;
        int nextX = bubbleX + BUBBLE_W - 10 - nextW;
        nextBtn = ThemedButton.create(
                Component.literal(isLast ? "开始使用" : "下一步"),
                b -> {
                    if (isLast) {
                        finishTutorial(false);
                    } else {
                        stepIndex++;
                        rebuildStepWidgets();
                    }
                },
                nextX, footerY, nextW, 19).withAccented(true);
        this.addRenderableWidget(nextBtn);

        int prevW = 50;
        prevBtn = ThemedButton.create(
                Component.literal("上一步"),
                b -> {
                    if (stepIndex > 0) {
                        stepIndex--;
                        rebuildStepWidgets();
                    }
                },
                nextX - prevW - 6, footerY, prevW, 19);
        prevBtn.active = !isFirst;
        this.addRenderableWidget(prevBtn);

        // 欢迎页：快捷切换橡木插图主题按钮
        themeQuickBtn = null;
        if (step.isWelcome()) {
            boolean oakNow = VanillaStyle.isOakTheme();
            String label = oakNow ? "已启用橡木主题（切回原版）" : "一键体验橡木插图主题";
            int tw = 154;
            themeQuickBtn = ThemedButton.create(
                    Component.literal(label),
                    b -> toggleQuickOakTheme(),
                    bubbleX + (BUBBLE_W - tw) / 2,
                    bubbleY + BUBBLE_H - 52,
                    tw, 18);
            if (!oakNow) {
                themeQuickBtn.withAccented(true);
            }
            this.addRenderableWidget(themeQuickBtn);
        }
    }

    private void toggleQuickOakTheme() {
        ToolsClient client = ToolsClient.getInstance();
        if (client == null) {
            return;
        }
        ToolsConfig cfg = client.getConfig();
        UiTheme next = cfg.getCommon().getUiTheme() == UiTheme.OAK_WOOD
                ? UiTheme.MC_VANILLA
                : UiTheme.OAK_WOOD;
        cfg.getCommon().setUiTheme(next);
        cfg.save();
        ToastWidget.showSuccess(next == UiTheme.OAK_WOOD
                ? "已切换为「橡木插图」主题！"
                : "已切换为「MC 原版」主题");
        rebuildStepWidgets();
    }

    private void finishTutorial(boolean skipped) {
        if (markCompleteOnClose) {
            ToolsClient client = ToolsClient.getInstance();
            if (client != null) {
                CommonSettings common = client.getConfig().getCommon();
                common.markTutorialCompleted();
                client.getConfig().save();
            }
            if (skipped) {
                ToastWidget.showInfo("已跳过教程，可在「统一设置」中随时重播");
            } else {
                ToastWidget.showSuccess("新手引导已完成，祝你游戏愉快！");
            }
        }
        if (this.minecraft != null) {
            this.minecraft.gui.setScreen(parent);
        }
    }

    private TutorialSteps.TutorialStep currentStep() {
        int clamped = Math.max(0, Math.min(steps.size() - 1, stepIndex));
        return steps.get(clamped);
    }

    private void computeLayout() {
        TutorialSteps.TutorialStep step = currentStep();
        int sw = Math.max(320, this.width);
        int sh = Math.max(200, this.height);

        hasSpotlight = true;
        switch (step.focusRegion()) {
            case CENTER_WELCOME, FINISH_CARD -> {
                hasSpotlight = false;
                spotX = spotY = spotW = spotH = 0;
                bubbleX = (sw - BUBBLE_W) / 2;
                bubbleY = Math.max(28, (sh - BUBBLE_H) / 2);
            }
            case SETTINGS_PANEL, ACCOUNT_BINDING, COLOR_SETTINGS, SETTINGS_SYNC -> {
                spotW = Math.min(180, sw / 3);
                spotH = Math.min(96, sh / 3);
                spotX = Math.max(18, sw / 2 - BUBBLE_W / 2 - 42);
                spotY = Math.max(24, sh / 2 - spotH / 2 - 36);
                bubbleX = Math.min(sw - BUBBLE_W - 16, Math.max(16, (sw - BUBBLE_W) / 2 + 44));
                bubbleY = Math.min(sh - BUBBLE_H - 16, Math.max(28, spotY + 26));
                if (spotX + spotW > bubbleX - 8) {
                    spotX = Math.max(12, sw / 2 - spotW / 2);
                    spotY = Math.max(18, sh / 2 - BUBBLE_H / 2 - spotH - 14);
                    bubbleX = (sw - BUBBLE_W) / 2;
                    bubbleY = Math.min(sh - BUBBLE_H - 12, spotY + spotH + 14);
                }
            }
            case WAYPOINT_FLOATS, WAYPOINT_EXPORT, MARK_ZONE -> {
                spotW = Math.min(240, sw - 40);
                spotH = 68;
                spotX = (sw - spotW) / 2;
                spotY = Math.max(18, sh / 2 - BUBBLE_H / 2 - spotH - 14);
                bubbleX = (sw - BUBBLE_W) / 2;
                bubbleY = Math.min(sh - BUBBLE_H - 14, spotY + spotH + 16);
            }
            case WARDROBE_PREVIEW, TECHNICAL -> {
                spotW = Math.min(118, sw / 4);
                spotH = Math.min(148, sh - 60);
                spotX = Math.min(sw - spotW - 18, (sw + BUBBLE_W) / 2 - 22);
                spotY = Math.max(22, (sh - spotH) / 2);
                bubbleX = Math.max(14, spotX - BUBBLE_W - 16);
                bubbleY = Math.max(24, (sh - BUBBLE_H) / 2);
                if (bubbleX < 12) {
                    spotX = (sw - spotW) / 2;
                    spotY = 16;
                    bubbleX = (sw - BUBBLE_W) / 2;
                    bubbleY = Math.min(sh - BUBBLE_H - 12, spotY + spotH + 14);
                }
            }
            case CROSSHAIR_PING -> {
                spotW = 86;
                spotH = 86;
                spotX = (sw - spotW) / 2;
                spotY = Math.max(20, (sh - spotH) / 2 - 58);
                bubbleX = (sw - BUBBLE_W) / 2;
                bubbleY = Math.min(sh - BUBBLE_H - 14, spotY + spotH + 16);
            }
            case EMOTE_WHEEL -> {
                spotW = 104;
                spotH = 104;
                spotX = (sw - spotW) / 2;
                spotY = Math.max(16, (sh - spotH) / 2 - 64);
                bubbleX = (sw - BUBBLE_W) / 2;
                bubbleY = Math.min(sh - BUBBLE_H - 14, spotY + spotH + 14);
            }
            case TAB_AND_KEYMAP, FAQ -> {
                spotW = Math.min(270, sw - 40);
                spotH = 66;
                spotX = (sw - spotW) / 2;
                spotY = Math.max(18, sh / 2 - BUBBLE_H / 2 - spotH - 14);
                bubbleX = (sw - BUBBLE_W) / 2;
                bubbleY = Math.min(sh - BUBBLE_H - 14, spotY + spotH + 16);
            }
        }
        bubbleX = Math.max(8, Math.min(sw - BUBBLE_W - 8, bubbleX));
        bubbleY = Math.max(24, Math.min(sh - BUBBLE_H - 8, bubbleY));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        computeLayout();
        boolean oak = VanillaStyle.isOakTheme();
        long elapsed = System.currentTimeMillis() - openedAtMs;
        float pulse = 0.55f + 0.45f * (float) Math.sin(elapsed / 320.0);

        // 1) 全屏压暗遮罩（聚光灯区域镂空保持明亮）
        if (hasSpotlight) {
            drawSpotlightOverlay(context, pulse, oak);
            drawSpotlightMockup(context, currentStep(), pulse, oak);
            drawBubblePointer(context, oak);
        } else {
            context.fill(0, 0, this.width, this.height, DIM_COLOR);
        }

        // 2) 气泡主卡片（跟随当前主题；橡木风格使用真实木纹头带 + 羊皮纸底槽 + 金角铁）
        drawBubbleCard(context, currentStep(), oak);

        // 3) 按钮控件
        super.extractRenderState(context, mouseX, mouseY, delta);

        // 4) 橡木风格下在教程卡片周围渲染全套新生成的像素角色插图
        if (oak) {
            drawOakTutorialCharacters(context);
        }

        ToastWidget.render(context);
    }

    private void drawSpotlightOverlay(GuiGraphicsExtractor context, float pulse, boolean oak) {
        int sx0 = Math.max(0, spotX);
        int sy0 = Math.max(0, spotY);
        int sx1 = Math.min(this.width, spotX + spotW);
        int sy1 = Math.min(this.height, spotY + spotH);

        // 四周压暗，中间聚光区域完全透明透出游戏世界
        context.fill(0, 0, this.width, sy0, DIM_COLOR);
        context.fill(0, sy1, this.width, this.height, DIM_COLOR);
        context.fill(0, sy0, sx0, sy1, DIM_COLOR);
        context.fill(sx1, sy0, this.width, sy1, DIM_COLOR);

        // 聚光灯外框发光脉冲
        int glowRgb = oak ? 0x00F3C447 : 0x005EEAD4;
        int outerGlow = ((int) (0x55 + 0x55 * pulse) << 24) | glowRgb;
        int crispRim = oak ? 0xFFF3C447 : VanillaStyle.accentColor();
        context.outline(sx0 - 3, sy0 - 3, sx1 - sx0 + 6, sy1 - sy0 + 6, outerGlow);
        context.outline(sx0 - 1, sy0 - 1, sx1 - sx0 + 2, sy1 - sy0 + 2, crispRim);

        // 四角高亮折线
        int arm = 8;
        int c = 0xFFFFF3B0;
        context.fill(sx0 - 2, sy0 - 2, sx0 - 2 + arm, sy0, c);
        context.fill(sx0 - 2, sy0 - 2, sx0, sy0 - 2 + arm, c);
        context.fill(sx1 + 2 - arm, sy0 - 2, sx1 + 2, sy0, c);
        context.fill(sx1, sy0 - 2, sx1 + 2, sy0 - 2 + arm, c);
        context.fill(sx0 - 2, sy1, sx0 - 2 + arm, sy1 + 2, c);
        context.fill(sx0 - 2, sy1 + 2 - arm, sx0, sy1 + 2, c);
        context.fill(sx1 + 2 - arm, sy1, sx1 + 2, sy1 + 2, c);
        context.fill(sx1, sy1 + 2 - arm, sx1 + 2, sy1 + 2, c);
    }

    /** 在聚光灯框内绘制对应功能的轻量示意图，帮助玩家秒懂作用位置与形态。 */
    private void drawSpotlightMockup(GuiGraphicsExtractor context, TutorialSteps.TutorialStep step,
                                     float pulse, boolean oak) {
        int cx = spotX + spotW / 2;
        int cy = spotY + spotH / 2;
        int accent = oak ? 0xFFF3C447 : VanillaStyle.accentColor();

        switch (step.focusRegion()) {
            case SETTINGS_PANEL, ACCOUNT_BINDING, COLOR_SETTINGS, SETTINGS_SYNC -> {
                // 示意 mini 设置窗格 + 开关条
                context.fill(spotX + 8, spotY + 8, spotX + spotW - 8, spotY + 20, oak ? 0xDD6D4220 : 0xDD1E293B);
                VanillaStyle.drawText(context, this.font, "VMTools 设置", spotX + 14, spotY + 10, 0xFFFFF5DC);
                for (int r = 0; r < 3; r++) {
                    int ry = spotY + 26 + r * 20;
                    context.fill(spotX + 10, ry, spotX + spotW - 46, ry + 12, 0x88202020);
                    int pillColor = (r == 1) ? 0xFFDC2626 : 0xFF22C55E;
                    context.fill(spotX + spotW - 40, ry, spotX + spotW - 12, ry + 12, pillColor);
                }
            }
            case WAYPOINT_FLOATS, WAYPOINT_EXPORT, MARK_ZONE -> {
                // 示意两张路径点小浮窗
                int w1x = spotX + 12;
                int w1w = Math.min(96, spotW / 2 - 18);
                drawMiniGroup(context, w1x, spotY + 10, w1w, "主世界基地", "家 / 交易所", oak);
                drawMiniGroup(context, w1x + w1w + 14, spotY + 14, w1w, "资源区", "末地门 / 农场", oak);
            }
            case WARDROBE_PREVIEW, TECHNICAL -> {
                // 示意 3D 展示台轮廓 + 星芒
                if (oak) {
                    OakThemeRenderer.drawOakDisplayWell(context, spotX + 8, spotY + 8, spotW - 16, spotH - 16, 0.92f);
                } else {
                    context.fill(spotX + 8, spotY + 8, spotX + spotW - 8, spotY + spotH - 8, 0x9918202B);
                }
                // 简易方块人剪影
                int pColor = oak ? 0xFFE6CFA0 : 0xCCCBD5E1;
                context.fill(cx - 10, cy - 36, cx + 10, cy - 16, pColor); // 头
                context.fill(cx - 12, cy - 14, cx + 12, cy + 16, pColor); // 身
                context.fill(cx - 20, cy - 14, cx - 13, cy + 12, pColor); // 左臂
                context.fill(cx + 13, cy - 14, cx + 20, cy + 12, pColor); // 右臂
                context.fill(cx - 10, cy + 18, cx - 2, cy + 44, pColor);  // 左腿
                context.fill(cx + 2, cy + 18, cx + 10, cy + 44, pColor);   // 右腿
                // 翅膀轮廓
                int wing = oak ? 0xCCF3C447 : 0xCC38BDF8;
                context.fill(cx - 28, cy - 10, cx - 13, cy + 6, wing);
                context.fill(cx + 13, cy - 10, cx + 28, cy + 6, wing);
            }
            case CROSSHAIR_PING -> {
                // 准星 + 脉冲标点圆环
                int r = 14 + (int) Math.round(pulse * 5);
                context.outline(cx - r, cy - r, r * 2, r * 2, 0xDD38BDF8);
                context.fill(cx - 7, cy - 1, cx + 8, cy + 1, 0xFFFFFFFF);
                context.fill(cx - 1, cy - 7, cx + 1, cy + 8, 0xFFFFFFFF);
                VanillaStyle.drawCenteredText(context, this.font, "PING", cx, cy + r + 3, accent);
            }
            case EMOTE_WHEEL -> {
                // 8 扇区表情轮盘示意
                String[] icons = {"\u263A", "\u2764", "\u2605", "\u266A", "\u2714", "!", "?", "\u2600"};
                int rad = 32;
                context.outline(cx - rad - 10, cy - rad - 10, (rad + 10) * 2, (rad + 10) * 2, 0x99FFFFFF);
                for (int i = 0; i < icons.length; i++) {
                    double a = (Math.PI * 2.0 * i) / icons.length - Math.PI / 2.0;
                    int ex = cx + (int) Math.round(Math.cos(a) * rad);
                    int ey = cy + (int) Math.round(Math.sin(a) * rad);
                    boolean hi = i == (int) ((System.currentTimeMillis() / 550L) % icons.length);
                    context.fill(ex - 9, ey - 9, ex + 9, ey + 9, hi ? accent : 0xAA222222);
                    VanillaStyle.drawCenteredText(context, this.font, icons[i], ex, ey - 4, hi ? 0xFF1F140A : 0xFFFFFFFF);
                }
            }
            case TAB_AND_KEYMAP, FAQ -> {
                // 顶排 Tab 分组示意 + 键帽示意
                context.fill(spotX + 10, spotY + 8, spotX + spotW / 2 - 4, spotY + 30, 0xCC1E3A2F);
                VanillaStyle.drawCenteredText(context, this.font, "玩家 (在线)", spotX + spotW / 4 + 3, spotY + 15, 0xFF86EFAC);
                context.fill(spotX + spotW / 2 + 4, spotY + 8, spotX + spotW - 10, spotY + 30, 0xCC3B2E1E);
                VanillaStyle.drawCenteredText(context, this.font, "Bot / 挂机", spotX + spotW * 3 / 4 - 3, spotY + 15, 0xFFFDE68A);
                String[] caps = {"V", "M", "K", "G", "Tab"};
                int capW = 36;
                int startX = cx - (caps.length * (capW + 6) - 6) / 2;
                for (int i = 0; i < caps.length; i++) {
                    int kx = startX + i * (capW + 6);
                    int ky = spotY + 38;
                    context.fill(kx, ky, kx + capW, ky + 18, oak ? 0xFFEEDDB8 : 0xFF334155);
                    context.outline(kx, ky, capW, 18, accent);
                    VanillaStyle.drawSlotCenteredText(context, this.font, caps[i], kx + capW / 2, ky + 5,
                            oak ? OakThemeRenderer.PARCHMENT_TEXT : 0xFFFFFFFF);
                }
            }
            default -> {
            }
        }
    }

    private void drawMiniGroup(GuiGraphicsExtractor context, int x, int y, int w, String header, String row, boolean oak) {
        context.fill(x, y, x + w, y + 42, oak ? 0xEEEDE0C0 : 0xDD1E293B);
        context.fill(x, y, x + w, y + 14, oak ? 0xFF6D4220 : 0xFF0F766E);
        context.outline(x, y, w, 42, oak ? 0xFF3E2411 : 0xFF5EEAD4);
        VanillaStyle.drawText(context, this.font, header, x + 5, y + 3, 0xFFFFFFFF);
        VanillaStyle.drawSlotText(context, this.font, row, x + 5, y + 22,
                oak ? OakThemeRenderer.PARCHMENT_TEXT : 0xFFE2E8F0);
    }

    /** 绘制连接气泡卡片与聚光灯区域的小三角箭头。 */
    private void drawBubblePointer(GuiGraphicsExtractor context, boolean oak) {
        int arrowColor = oak ? 0xFFF3C447 : VanillaStyle.accentColor();
        int bubbleCx = bubbleX + BUBBLE_W / 2;
        int spotCx = spotX + spotW / 2;
        if (bubbleY >= spotY + spotH) {
            // 气泡在聚光灯下方 → 顶边画向上箭头
            int ax = Math.max(bubbleX + 20, Math.min(bubbleX + BUBBLE_W - 20, spotCx));
            for (int i = 0; i < 6; i++) {
                context.fill(ax - i, bubbleY - 6 + i, ax + i + 1, bubbleY - 5 + i, arrowColor);
            }
        } else if (bubbleX + BUBBLE_W <= spotX) {
            // 气泡在聚光灯左侧 → 右边画向右箭头
            int ay = Math.max(bubbleY + 24, Math.min(bubbleY + BUBBLE_H - 24, spotY + spotH / 2));
            for (int i = 0; i < 6; i++) {
                context.fill(bubbleX + BUBBLE_W + 5 - i, ay - i, bubbleX + BUBBLE_W + 6 - i, ay + i + 1, arrowColor);
            }
        } else if (bubbleX >= spotX + spotW) {
            // 气泡在聚光灯右侧 → 左边画向左箭头
            int ay = Math.max(bubbleY + 24, Math.min(bubbleY + BUBBLE_H - 24, spotY + spotH / 2));
            for (int i = 0; i < 6; i++) {
                context.fill(bubbleX - 6 + i, ay - i, bubbleX - 5 + i, ay + i + 1, arrowColor);
            }
        } else {
            // 默认画底部指示点
            context.fill(bubbleCx - 2, bubbleY - 4, bubbleCx + 2, bubbleY, arrowColor);
        }
    }

    private void drawBubbleCard(GuiGraphicsExtractor context, TutorialSteps.TutorialStep step, boolean oak) {
        // 外框与头带
        VanillaStyle.panel(context, bubbleX, bubbleY, BUBBLE_W, BUBBLE_H, 1.0f);
        VanillaStyle.headerBanner(context, bubbleX, bubbleY, BUBBLE_W, HEADER_H, 1.0f);

        // 徽标 + 标题
        int badgeX = bubbleX + 10;
        int badgeW = this.font.width(step.badge()) + 10;
        int badgeY = bubbleY + (HEADER_H - 14) / 2;
        context.fill(badgeX, badgeY, badgeX + badgeW, badgeY + 14,
                oak ? 0xFF1F7A34 : VanillaStyle.accentColor());
        context.outline(badgeX, badgeY, badgeW, 14, oak ? 0xFFF3C447 : 0x66FFFFFF);
        VanillaStyle.drawCenteredText(context, this.font, step.badge(),
                badgeX + badgeW / 2, badgeY + 3, 0xFFFFFFFF);

        String counter = (stepIndex + 1) + " / " + steps.size();
        int counterW = this.font.width(counter);
        VanillaStyle.drawText(context, this.font, counter,
                bubbleX + BUBBLE_W - 12 - counterW, bubbleY + (HEADER_H - this.font.lineHeight) / 2,
                oak ? 0xFFFDE68A : VanillaStyle.mutedTextColor());

        int titleX = badgeX + badgeW + 8;
        VanillaStyle.drawText(context, this.font, step.title(),
                titleX, bubbleY + (HEADER_H - this.font.lineHeight) / 2, VanillaStyle.textColor());

        // 内容区底槽（橡木风格用真实羊皮纸！）
        int bodyX = bubbleX + 8;
        int bodyY = bubbleY + HEADER_H + 6;
        int bodyW = BUBBLE_W - 16;
        int bodyH = BUBBLE_H - HEADER_H - (step.isWelcome() ? 60 : 38);
        if (oak) {
            OakThemeRenderer.drawParchmentPanel(context, bodyX, bodyY, bodyW, bodyH, 1.0f);
        } else {
            VanillaStyle.sectionCard(context, bodyX, bodyY, bodyW, bodyH, 0.9f);
        }

        // 快捷键胶囊标签
        int pillY = bodyY + 7;
        String keyText = "快捷键：" + step.keybindLabel();
        int pillW = Math.min(bodyW - 16, this.font.width(keyText) + 14);
        int pillX = bodyX + 8;
        context.fill(pillX, pillY, pillX + pillW, pillY + 15,
                oak ? 0xFF6D4220 : 0xFF1F2937);
        context.outline(pillX, pillY, pillW, 15, oak ? 0xFFD99A26 : VanillaStyle.accentColor());
        VanillaStyle.drawText(context, this.font, keyText,
                pillX + 7, pillY + 3, oak ? 0xFFFFF3B0 : 0xFFE2E8F0);

        // 说明正文行（羊皮纸浅底禁用投影，避免出现重影/散光）
        int lineY = pillY + 21;
        int textColor = oak ? OakThemeRenderer.PARCHMENT_TEXT : VanillaStyle.textColor();
        int tipColor = oak ? OakThemeRenderer.PARCHMENT_ACCENT : VanillaStyle.accentColor();
        for (String line : step.lines()) {
            VanillaStyle.drawSlotText(context, this.font, line, bodyX + 10, lineY, textColor);
            lineY += 13;
        }

        // 底部小贴士
        if (step.tip() != null && !step.tip().isBlank() && lineY + 11 <= bodyY + bodyH - 2) {
            VanillaStyle.drawSlotText(context, this.font, "• " + step.tip(),
                    bodyX + 10, Math.min(bodyY + bodyH - 13, lineY + 4), tipColor);
        }

        // 进度小圆点（居中在底部按钮之间）
        int dotGap = 9;
        int totalDotsW = steps.size() * dotGap - 4;
        int dotStartX = bubbleX + 78 + Math.max(0, (bubbleX + BUBBLE_W - 134 - (bubbleX + 78) - totalDotsW) / 2);
        int dotY = bubbleY + BUBBLE_H - 20;
        for (int i = 0; i < steps.size(); i++) {
            int dx = dotStartX + i * dotGap;
            boolean current = (i == stepIndex);
            int color = current ? (oak ? 0xFFF3C447 : VanillaStyle.accentColor())
                    : (i < stepIndex ? 0xAA22C55E : 0x66808080);
            context.fill(dx, dotY, dx + (current ? 6 : 4), dotY + 4, color);
        }
    }

    /** 橡木风格下，新手教程专属生物阵容：僵尸趴框 + 绯红鹦鹉栖息（全模组零重复）。 */
    private void drawOakTutorialCharacters(GuiGraphicsExtractor context) {
        // 左上角僵尸趴边框（略微上移避免压住左上角徽标）
        OakThemeRenderer.drawZombie(context, Math.max(0, bubbleX - 20), Math.max(0, bubbleY - 31), 44, 38, 1.0f);
        // 顶边右侧绯红鹦鹉栖息
        OakThemeRenderer.drawParrot(context, Math.min(this.width - 30, bubbleX + BUBBLE_W - 44),
                Math.max(0, bubbleY - 31), 24, 33, 1.0f);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.isEscape()) {
            finishTutorial(true);
            return true;
        }
        int key = event.key();
        if (key == InputConstants.KEY_RIGHT || key == InputConstants.KEY_RETURN
                || key == InputConstants.KEY_NUMPADENTER || key == InputConstants.KEY_SPACE) {
            if (stepIndex < steps.size() - 1) {
                stepIndex++;
                rebuildStepWidgets();
            } else {
                finishTutorial(false);
            }
            return true;
        }
        if (key == InputConstants.KEY_LEFT) {
            if (stepIndex > 0) {
                stepIndex--;
                rebuildStepWidgets();
            }
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean isInGameUi() {
        return this.minecraft != null && this.minecraft.level != null;
    }
}
