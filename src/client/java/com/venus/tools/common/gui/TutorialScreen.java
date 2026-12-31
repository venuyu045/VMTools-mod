package com.venus.tools.common.gui;

import com.mojang.blaze3d.platform.InputConstants;
import com.venus.tools.ToolsClient;
import com.venus.tools.common.config.CommonSettings;
import com.venus.tools.common.config.KeybindSettings;
import com.venus.tools.common.config.ToolsConfig;
import com.venus.tools.common.config.UiTheme;
import com.venus.tools.common.gui.component.ThemedButton;
import com.venus.tools.common.gui.component.ToastWidget;
import com.venus.tools.escape.gui.AutoEscapeScreen;
import com.venus.tools.fashion.gui.WardrobeScreen;
import com.venus.tools.technical.gui.TechnicalAssistScreen;
import com.venus.tools.waypoint.gui.WaypointScreen;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.List;

/**
 * 首次进入世界时触发的 Spotlight 高亮分步气泡教程界面。
 *
 * <p>采用「全屏压暗 + 聚光灯挖孔高亮区 + 指向型图文气泡卡片」的引导方式：
 * <ul>
 *   <li>完整适配橡木风格与深板岩风格两套方块材质主题（无硬编码暖色残留）；</li>
 *   <li>支持「上一步 / 下一步 / 跳过 / 开始使用」、点击进度圆点直达、键盘方向键 / Home / End / Enter / Esc；</li>
 *   <li>实时读取玩家当前快捷键设置，动态显示键位胶囊与键帽示意；</li>
 *   <li>欢迎页支持一键循环切换双满配主题，各功能页内置「立即体验」快捷入口。</li>
 * </ul>
 */
public class TutorialScreen extends Screen {

    private static final int MAX_BUBBLE_W = 344;
    private static final int MAX_BUBBLE_H = 198;
    private static final int HEADER_H = 26;
    private static final int DIM_COLOR = 0xAE0A0D12;

    private final Screen parent;
    private final boolean markCompleteOnClose;
    private final KeybindSettings keybinds;
    private final List<TutorialSteps.TutorialStep> steps;

    private int stepIndex = 0;
    private final long openedAtMs = System.currentTimeMillis();

    // 当前帧计算的布局（供渲染、点击命中与气泡指针复用）
    private int bubbleW = MAX_BUBBLE_W;
    private int bubbleH = MAX_BUBBLE_H;
    private int spotX, spotY, spotW, spotH;
    private boolean hasSpotlight;
    private int bubbleX, bubbleY;

    // 底部进度圆点几何参数（用于点击跳转与 Tooltip 悬停检测）
    private int dotStartX;
    private int dotY;
    private int dotGap;

    private ThemedButton prevBtn;
    private ThemedButton nextBtn;
    private ThemedButton skipBtn;
    private ThemedButton actionBtn;

    public TutorialScreen(Screen parent, boolean markCompleteOnClose) {
        super(Component.literal("VMTools 新手教程"));
        this.parent = parent;
        this.markCompleteOnClose = markCompleteOnClose;
        ToolsConfig cfg = ToolsClient.getInstance() != null ? ToolsClient.getInstance().getConfig() : new ToolsConfig();
        this.keybinds = cfg.getKeybinds();
        this.steps = TutorialSteps.buildSteps(this.keybinds);
        this.stepIndex = 0;
    }

    /** 首次进世界（或教程版本升级后）自动弹出教程。 */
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

        int footerY = bubbleY + bubbleH - 28;
        int skipW = bubbleW < 300 ? 48 : 58;
        int nextW = isLast ? (bubbleW < 300 ? 54 : 64) : (bubbleW < 300 ? 44 : 52);
        int prevW = bubbleW < 300 ? 42 : 46;

        // 左下：跳过教程 / 关闭
        skipBtn = ThemedButton.create(
                Component.literal(isLast ? "关闭" : "跳过"),
                b -> finishTutorial(true),
                bubbleX + 10, footerY, skipW, 19);
        this.addRenderableWidget(skipBtn);

        // 右下：上一步 + 下一步/开始使用
        int nextX = bubbleX + bubbleW - 10 - nextW;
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

        prevBtn = ThemedButton.create(
                Component.literal("上一步"),
                b -> {
                    if (stepIndex > 0) {
                        stepIndex--;
                        rebuildStepWidgets();
                    }
                },
                nextX - prevW - 5, footerY, prevW, 19);
        prevBtn.active = !isFirst;
        this.addRenderableWidget(prevBtn);

        // 内页底部快捷按钮：欢迎页切换双主题；其余有快捷入口的步骤显示「立即体验」
        actionBtn = null;
        if (step.isWelcome()) {
            UiTheme cur = VanillaStyle.currentTheme();
            ThemePalette pal = ThemePalette.of(cur);
            String label = "切换主题：" + themeLabelWithDesc(cur);
            int tw = Math.min(bubbleW - 36, 178);
            actionBtn = ThemedButton.create(
                    Component.literal(label),
                    b -> cycleQuickTheme(),
                    bubbleX + (bubbleW - tw) / 2,
                    bubbleY + bubbleH - 53,
                    tw, 18)
                    .withSwatch(pal.swatchPrimary(), pal.swatchSecondary())
                    .withAccented(true);
            this.addRenderableWidget(actionBtn);
        } else if (step.hasQuickAction()) {
            int aw = Math.min(bubbleW - 44, Math.max(112, this.font.width(step.actionLabel()) + 24));
            actionBtn = ThemedButton.create(
                    Component.literal(step.actionLabel()),
                    b -> runQuickAction(step.quickAction()),
                    bubbleX + (bubbleW - aw) / 2,
                    bubbleY + bubbleH - 53,
                    aw, 18);
            this.addRenderableWidget(actionBtn);
        }
    }

    private void cycleQuickTheme() {
        ToolsClient client = ToolsClient.getInstance();
        if (client == null) {
            return;
        }
        ToolsConfig cfg = client.getConfig();
        UiTheme next = cfg.getCommon().getUiTheme().next();
        cfg.getCommon().setUiTheme(next);
        cfg.save();
        ToastWidget.showSuccess("已切换为「" + themeLabelWithDesc(next) + "」");
        rebuildStepWidgets();
    }

    private void runQuickAction(TutorialSteps.QuickAction action) {
        if (this.minecraft == null || action == null || action == TutorialSteps.QuickAction.NONE) {
            return;
        }
        if (markCompleteOnClose) {
            markCompletedQuietly();
        }
        Screen returnTarget = markCompleteOnClose ? null : this;
        switch (action) {
            case OPEN_SETTINGS -> {
                if (!markCompleteOnClose && this.parent instanceof UnifiedConfigScreen) {
                    this.minecraft.gui.setScreen(this.parent);
                } else {
                    this.minecraft.gui.setScreen(new UnifiedConfigScreen(returnTarget));
                }
            }
            case OPEN_WAYPOINTS -> this.minecraft.gui.setScreen(new WaypointScreen(returnTarget));
            case OPEN_WARDROBE -> this.minecraft.gui.setScreen(WardrobeScreen.createScreen(returnTarget));
            case OPEN_TECHNICAL -> this.minecraft.gui.setScreen(new TechnicalAssistScreen(returnTarget));
            case OPEN_AUTO_ESCAPE -> this.minecraft.gui.setScreen(new AutoEscapeScreen(returnTarget));
            case OPEN_KEYMAP_MEMORY -> this.minecraft.gui.setScreen(new KeymapMemoryScreen(returnTarget));
            default -> {
            }
        }
    }

    private static String themeLabelWithDesc(UiTheme theme) {
        if (theme == null) {
            return "橡木（友好生物）";
        }
        return switch (theme) {
            case OAK_WOOD -> "橡木（友好生物）";
            case DEEPSLATE -> "深板岩（敌对生物）";
        };
    }

    private void markCompletedQuietly() {
        ToolsClient client = ToolsClient.getInstance();
        if (client != null) {
            CommonSettings common = client.getConfig().getCommon();
            common.markTutorialCompleted();
            client.getConfig().save();
        }
    }

    private void finishTutorial(boolean skipped) {
        if (markCompleteOnClose) {
            markCompletedQuietly();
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

    private boolean hasMiddleButton(TutorialSteps.TutorialStep step) {
        return step.isWelcome() || step.hasQuickAction();
    }

    private void computeLayout() {
        TutorialSteps.TutorialStep step = currentStep();
        int sw = Math.max(180, this.width);
        int sh = Math.max(130, this.height);

        bubbleW = Math.min(MAX_BUBBLE_W, Math.max(160, sw - 12));
        bubbleH = Math.min(MAX_BUBBLE_H, Math.max(118, sh - 12));

        hasSpotlight = true;
        switch (step.focusRegion()) {
            case CENTER_WELCOME, FINISH_CARD -> {
                hasSpotlight = false;
                spotX = spotY = spotW = spotH = 0;
                bubbleX = (sw - bubbleW) / 2;
                bubbleY = Math.max(24, (sh - bubbleH) / 2);
            }
            case SETTINGS_PANEL, ACCOUNT_BINDING, COLOR_SETTINGS, SETTINGS_SYNC -> {
                spotW = Math.min(182, sw / 3);
                spotH = Math.min(92, sh / 3);
                spotX = Math.max(16, sw / 2 - bubbleW / 2 - 40);
                spotY = Math.max(22, sh / 2 - spotH / 2 - 34);
                bubbleX = Math.min(sw - bubbleW - 14, Math.max(14, (sw - bubbleW) / 2 + 44));
                bubbleY = Math.min(sh - bubbleH - 12, Math.max(26, spotY + 22));
                if (spotX + spotW > bubbleX - 8) {
                    spotX = Math.max(12, (sw - spotW) / 2);
                    spotY = Math.max(14, sh / 2 - bubbleH / 2 - spotH - 12);
                    bubbleX = (sw - bubbleW) / 2;
                    bubbleY = Math.min(sh - bubbleH - 10, spotY + spotH + 14);
                }
            }
            case WAYPOINT_FLOATS, WAYPOINT_EXPORT, MARK_ZONE -> {
                spotW = Math.min(248, sw - 36);
                spotH = 66;
                spotX = (sw - spotW) / 2;
                spotY = Math.max(14, sh / 2 - bubbleH / 2 - spotH - 12);
                bubbleX = (sw - bubbleW) / 2;
                bubbleY = Math.min(sh - bubbleH - 10, spotY + spotH + 14);
            }
            case WARDROBE_PREVIEW -> {
                spotW = Math.min(118, sw / 4);
                spotH = Math.min(148, sh - 60);
                spotX = Math.min(sw - spotW - 16, (sw + bubbleW) / 2 - 20);
                spotY = Math.max(20, (sh - spotH) / 2);
                bubbleX = Math.max(12, spotX - bubbleW - 16);
                bubbleY = Math.max(22, (sh - bubbleH) / 2);
                if (bubbleX < 10) {
                    spotX = (sw - spotW) / 2;
                    spotY = 14;
                    bubbleX = (sw - bubbleW) / 2;
                    bubbleY = Math.min(sh - bubbleH - 10, spotY + spotH + 12);
                }
            }
            case CROSSHAIR_PING -> {
                spotW = 84;
                spotH = 84;
                spotX = (sw - spotW) / 2;
                spotY = Math.max(14, (sh - spotH) / 2 - 64);
                bubbleX = (sw - bubbleW) / 2;
                bubbleY = Math.min(sh - bubbleH - 10, spotY + spotH + 14);
            }
            case TECHNICAL_ASSIST -> {
                spotW = Math.min(264, sw - 36);
                spotH = 72;
                spotX = (sw - spotW) / 2;
                spotY = Math.max(14, sh / 2 - bubbleH / 2 - spotH - 12);
                bubbleX = (sw - bubbleW) / 2;
                bubbleY = Math.min(sh - bubbleH - 10, spotY + spotH + 14);
            }
            case AUTO_ESCAPE -> {
                spotW = Math.min(256, sw - 36);
                spotH = 68;
                spotX = (sw - spotW) / 2;
                spotY = Math.max(14, sh / 2 - bubbleH / 2 - spotH - 12);
                bubbleX = (sw - bubbleW) / 2;
                bubbleY = Math.min(sh - bubbleH - 10, spotY + spotH + 14);
            }
            case EMOTE_WHEEL -> {
                spotW = 100;
                spotH = 100;
                spotX = (sw - spotW) / 2;
                spotY = Math.max(12, (sh - spotH) / 2 - 70);
                bubbleX = (sw - bubbleW) / 2;
                bubbleY = Math.min(sh - bubbleH - 10, spotY + spotH + 12);
            }
            case TAB_AND_KEYMAP, FAQ -> {
                spotW = Math.min(282, sw - 36);
                spotH = 66;
                spotX = (sw - spotW) / 2;
                spotY = Math.max(14, sh / 2 - bubbleH / 2 - spotH - 12);
                bubbleX = (sw - bubbleW) / 2;
                bubbleY = Math.min(sh - bubbleH - 10, spotY + spotH + 14);
            }
        }
        bubbleX = Math.max(8, Math.min(sw - bubbleW - 8, bubbleX));
        bubbleY = Math.max(20, Math.min(sh - bubbleH - 8, bubbleY));

        // 若窗口极矮导致聚光灯与气泡重叠，直接隐藏聚光灯确保文字卡片清晰可读
        if (hasSpotlight && spotH > 0) {
            boolean overlapX = spotX < bubbleX + bubbleW && spotX + spotW > bubbleX;
            boolean overlapY = spotY < bubbleY + bubbleH && spotY + spotH > bubbleY;
            if (overlapX && overlapY) {
                hasSpotlight = false;
            }
        }

        // 计算底部进度圆点位置
        int skipW = bubbleW < 300 ? 48 : 58;
        boolean isLast = stepIndex >= steps.size() - 1;
        int nextW = isLast ? (bubbleW < 300 ? 54 : 64) : (bubbleW < 300 ? 44 : 52);
        int prevW = bubbleW < 300 ? 42 : 46;
        int leftEdge = bubbleX + 10 + skipW + 6;
        int rightEdge = bubbleX + bubbleW - 10 - nextW - 5 - prevW - 6;
        int availW = Math.max(40, rightEdge - leftEdge);
        dotGap = Math.max(6, Math.min(10, availW / Math.max(1, steps.size())));
        int totalDotsW = (steps.size() - 1) * dotGap + 6;
        dotStartX = leftEdge + Math.max(0, (availW - totalDotsW) / 2);
        dotY = bubbleY + bubbleH - 20;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        computeLayout();
        long elapsed = System.currentTimeMillis() - openedAtMs;
        float pulse = 0.55f + 0.45f * (float) Math.sin(elapsed / 320.0);

        // 1) 全屏压暗遮罩（聚光灯区域镂空保持明亮）
        if (hasSpotlight) {
            drawSpotlightOverlay(context, pulse);
            drawSpotlightMockup(context, currentStep(), pulse);
            drawBubblePointer(context);
        } else {
            context.fill(0, 0, this.width, this.height, DIM_COLOR);
        }

        // 2) 气泡主卡片（完全由当前方块材质主题驱动）
        drawBubbleCard(context, currentStep(), mouseX, mouseY);

        // 3) 按钮控件
        super.extractRenderState(context, mouseX, mouseY, delta);

        // 4) 当前主题专属教程生物插图
        BlockThemeRenderer.drawTutorialDecor(context, this.width, bubbleX, bubbleY, bubbleW);

        // 5) 进度圆点悬停提示
        int hoveredDot = hitTestDot(mouseX, mouseY);
        if (hoveredDot >= 0 && hoveredDot < steps.size()) {
            TutorialSteps.TutorialStep target = steps.get(hoveredDot);
            context.setComponentTooltipForNextFrame(
                    this.font,
                    List.of(
                            Component.literal((hoveredDot + 1) + ". " + target.title())
                                    .withStyle(ChatFormatting.WHITE, ChatFormatting.BOLD),
                            Component.literal(hoveredDot == stepIndex ? "当前步骤" : "点击跳转到此步")
                                    .withStyle(ChatFormatting.GRAY)
                    ),
                    mouseX, mouseY
            );
        }

        ToastWidget.render(context);
    }

    private void drawSpotlightOverlay(GuiGraphicsExtractor context, float pulse) {
        BlockThemeAssets.BlockThemeStyle s = BlockThemeRenderer.style();
        int sx0 = Math.max(0, spotX);
        int sy0 = Math.max(0, spotY);
        int sx1 = Math.min(this.width, spotX + spotW);
        int sy1 = Math.min(this.height, spotY + spotH);

        context.fill(0, 0, this.width, sy0, DIM_COLOR);
        context.fill(0, sy1, this.width, this.height, DIM_COLOR);
        context.fill(0, sy0, sx0, sy1, DIM_COLOR);
        context.fill(sx1, sy0, this.width, sy1, DIM_COLOR);

        int glowBase = s.headerAccentBar();
        int glowRgb = glowBase & 0x00FFFFFF;
        int outerGlow = ((int) (0x55 + 0x55 * pulse) << 24) | glowRgb;
        context.outline(sx0 - 3, sy0 - 3, sx1 - sx0 + 6, sy1 - sy0 + 6, outerGlow);
        context.outline(sx0 - 1, sy0 - 1, sx1 - sx0 + 2, sy1 - sy0 + 2, glowBase);

        int arm = 8;
        int cornerColor = s.cornerBright();
        context.fill(sx0 - 2, sy0 - 2, sx0 - 2 + arm, sy0, cornerColor);
        context.fill(sx0 - 2, sy0 - 2, sx0, sy0 - 2 + arm, cornerColor);
        context.fill(sx1 + 2 - arm, sy0 - 2, sx1 + 2, sy0, cornerColor);
        context.fill(sx1, sy0 - 2, sx1 + 2, sy0 - 2 + arm, cornerColor);
        context.fill(sx0 - 2, sy1, sx0 - 2 + arm, sy1 + 2, cornerColor);
        context.fill(sx0 - 2, sy1 + 2 - arm, sx0, sy1 + 2, cornerColor);
        context.fill(sx1 + 2 - arm, sy1, sx1 + 2, sy1 + 2, cornerColor);
        context.fill(sx1, sy1 + 2 - arm, sx1 + 2, sy1 + 2, cornerColor);
    }

    /** 在聚光灯框内绘制对应功能的轻量示意图，帮助玩家快速理解作用形态。 */
    private void drawSpotlightMockup(GuiGraphicsExtractor context, TutorialSteps.TutorialStep step, float pulse) {
        BlockThemeAssets.BlockThemeStyle s = BlockThemeRenderer.style();
        ThemePalette pal = VanillaStyle.palette();
        int cx = spotX + spotW / 2;
        int cy = spotY + spotH / 2;
        int accent = s.headerAccentBar();

        switch (step.focusRegion()) {
            case SETTINGS_PANEL, ACCOUNT_BINDING, COLOR_SETTINGS, SETTINGS_SYNC -> {
                context.fill(spotX + 8, spotY + 8, spotX + spotW - 8, spotY + 21,
                        VanillaStyle.withAlpha(pal.headerBgTop(), 0.92f));
                VanillaStyle.drawText(context, this.font, "VMTools 设置", spotX + 14, spotY + 11, pal.textPrimary());
                for (int r = 0; r < 3; r++) {
                    int ry = spotY + 27 + r * 20;
                    if (ry + 12 > spotY + spotH - 4) {
                        break;
                    }
                    context.fill(spotX + 10, ry, spotX + spotW - 46, ry + 12,
                            VanillaStyle.withAlpha(pal.slotBgTop(), 0.85f));
                    int pillColor = (r == 1) ? pal.danger() : pal.success();
                    context.fill(spotX + spotW - 40, ry, spotX + spotW - 12, ry + 12, pillColor);
                }
            }
            case WAYPOINT_FLOATS, WAYPOINT_EXPORT, MARK_ZONE -> {
                int w1x = spotX + 12;
                int w1w = Math.min(104, spotW / 2 - 18);
                drawMiniGroup(context, w1x, spotY + 10, w1w, "主世界基地", "家 / 交易所");
                drawMiniGroup(context, w1x + w1w + 14, spotY + 14, w1w, "资源区", "末地门 / 农场");
            }
            case WARDROBE_PREVIEW -> {
                BlockThemeRenderer.drawDisplayWell(context, spotX + 8, spotY + 8, spotW - 16, spotH - 16, 0.92f);
                int pColor = pal.textPrimary();
                context.fill(cx - 10, cy - 36, cx + 10, cy - 16, pColor);
                context.fill(cx - 12, cy - 14, cx + 12, cy + 16, pColor);
                context.fill(cx - 20, cy - 14, cx - 13, cy + 12, pColor);
                context.fill(cx + 13, cy - 14, cx + 20, cy + 12, pColor);
                context.fill(cx - 10, cy + 18, cx - 2, cy + 44, pColor);
                context.fill(cx + 2, cy + 18, cx + 10, cy + 44, pColor);
                int wing = VanillaStyle.withAlpha(accent, 0.85f);
                context.fill(cx - 28, cy - 10, cx - 13, cy + 6, wing);
                context.fill(cx + 13, cy - 10, cx + 28, cy + 6, wing);
            }
            case CROSSHAIR_PING -> {
                int r = 14 + (int) Math.round(pulse * 5);
                context.outline(cx - r, cy - r, r * 2, r * 2, VanillaStyle.withAlpha(accent, 0.9f));
                context.fill(cx - 7, cy - 1, cx + 8, cy + 1, 0xFFFFFFFF);
                context.fill(cx - 1, cy - 7, cx + 1, cy + 8, 0xFFFFFFFF);
                VanillaStyle.drawCenteredText(context, this.font, "PING", cx, cy + r + 3, accent);
            }
            case TECHNICAL_ASSIST -> {
                // 左：掉落物/矿车透视方块线框示意
                int bx = spotX + 14;
                int by = spotY + 10;
                int bw = (spotW - 38) / 2;
                context.fill(bx, by, bx + bw, by + 34, 0x35FFAA00);
                context.outline(bx, by, bw, 34, 0xFFFFAA00);
                VanillaStyle.drawCenteredText(context, this.font, "透视高亮", bx + bw / 2, by + 6, 0xFFFFD166);
                VanillaStyle.drawCenteredText(context, this.font, "物品·船·矿车", bx + bw / 2, by + 19, 0xFFFDE68A);

                // 右：浮空放置候选框示意
                int ax = bx + bw + 10;
                int pulseAlpha = (int) (0x30 + 0x28 * pulse);
                context.fill(ax, by, ax + bw, by + 34, (pulseAlpha << 24) | 0x38BDF8);
                context.outline(ax, by, bw, 34, 0xFF38BDF8);
                VanillaStyle.drawCenteredText(context, this.font, "浮空放置", ax + bw / 2, by + 6, 0xFF7DD3FC);
                VanillaStyle.drawCenteredText(context, this.font, "默认 3.0 格", ax + bw / 2, by + 19, 0xFFE0F2FE);

                // 底部：自定义快捷命令条
                int barY = spotY + 49;
                context.fill(bx, barY, spotX + spotW - 14, barY + 15, VanillaStyle.withAlpha(pal.slotBgTop(), 0.9f));
                context.outline(bx, barY, spotW - 28, 15, accent);
                VanillaStyle.drawCenteredText(context, this.font, "!!here  /  /cmd  → 独立按键直发", cx, barY + 3, pal.textPrimary());
            }
            case AUTO_ESCAPE -> {
                int padX = spotX + 12;
                int barW = spotW - 24;
                // 顶行状态徽标
                context.fill(padX, spotY + 9, padX + barW, spotY + 24, VanillaStyle.withAlpha(pal.success(), 0.85f));
                VanillaStyle.drawCenteredText(context, this.font, "自动逃逸 · 默认已开启", cx, spotY + 12, 0xFFFFFFFF);
                // 低血量阈值条示意
                int hpY = spotY + 30;
                context.fill(padX, hpY, padX + barW, hpY + 11, 0xCC1F242D);
                int dangerW = (int) (barW * (0.28f + 0.08f * pulse));
                context.fill(padX + 1, hpY + 1, padX + dangerW, hpY + 10, 0xFFEF4444);
                context.fill(padX + (int) (barW * 0.35f), hpY - 1, padX + (int) (barW * 0.35f) + 2, hpY + 12, 0xFFFDE68A);
                // 底部说明
                VanillaStyle.drawCenteredText(context, this.font, "跌入虚空 / 残血 → 自动发送逃逸命令", cx, spotY + 48, pal.textPrimary());
            }
            case EMOTE_WHEEL -> {
                String[] icons = {"\u263A", "\u2764", "\u2605", "\u266A", "\u2714", "!", "?", "\u2600"};
                int rad = 30;
                context.outline(cx - rad - 10, cy - rad - 10, (rad + 10) * 2, (rad + 10) * 2,
                        VanillaStyle.withAlpha(pal.textMuted(), 0.65f));
                for (int i = 0; i < icons.length; i++) {
                    double a = (Math.PI * 2.0 * i) / icons.length - Math.PI / 2.0;
                    int ex = cx + (int) Math.round(Math.cos(a) * rad);
                    int ey = cy + (int) Math.round(Math.sin(a) * rad);
                    boolean hi = i == (int) ((System.currentTimeMillis() / 550L) % icons.length);
                    context.fill(ex - 9, ey - 9, ex + 9, ey + 9, hi ? accent : VanillaStyle.withAlpha(pal.slotBgTop(), 0.85f));
                    VanillaStyle.drawCenteredText(context, this.font, icons[i], ex, ey - 4,
                            hi ? s.tabActiveText() : 0xFFFFFFFF);
                }
            }
            case TAB_AND_KEYMAP, FAQ -> {
                context.fill(spotX + 10, spotY + 8, spotX + spotW / 2 - 4, spotY + 29,
                        VanillaStyle.withAlpha(pal.success(), 0.45f));
                context.outline(spotX + 10, spotY + 8, spotW / 2 - 14, 21, pal.success());
                VanillaStyle.drawCenteredText(context, this.font, "玩家（在线）", spotX + spotW / 4 + 3, spotY + 14, 0xFFFFFFFF);

                context.fill(spotX + spotW / 2 + 4, spotY + 8, spotX + spotW - 10, spotY + 29,
                        VanillaStyle.withAlpha(pal.accent(), 0.45f));
                context.outline(spotX + spotW / 2 + 4, spotY + 8, spotW / 2 - 14, 21, accent);
                VanillaStyle.drawCenteredText(context, this.font, "假人 / 挂机", spotX + spotW * 3 / 4 - 3, spotY + 14, 0xFFFFFFFF);

                List<String> caps = TutorialSteps.keyCapLabels(this.keybinds);
                int capGap = 5;
                int capW = Math.min(48, (spotW - 24 - (caps.size() - 1) * capGap) / caps.size());
                int startX = cx - (caps.size() * (capW + capGap) - capGap) / 2;
                for (int i = 0; i < caps.size(); i++) {
                    int kx = startX + i * (capW + capGap);
                    int ky = spotY + 37;
                    context.fill(kx, ky, kx + capW, ky + 19, s.keyNormalBg());
                    context.outline(kx, ky, capW, 19, i == 0 ? s.keySelectedBorder() : accent);
                    String cap = caps.get(i);
                    VanillaStyle.drawSlotCenteredText(context, this.font, cap, kx + capW / 2, ky + 5, s.keyText());
                }
            }
            default -> {
            }
        }
    }

    private void drawMiniGroup(GuiGraphicsExtractor context, int x, int y, int w, String header, String row) {
        BlockThemeAssets.BlockThemeStyle s = BlockThemeRenderer.style();
        ThemePalette pal = VanillaStyle.palette();
        context.fill(x, y, x + w, y + 40, s.sheetTop());
        context.fill(x, y, x + w, y + 14, pal.headerBgTop());
        context.outline(x, y, w, 40, s.sheetBorder());
        VanillaStyle.drawText(context, this.font, header, x + 5, y + 3, pal.textPrimary());
        VanillaStyle.drawSlotText(context, this.font, row, x + 5, y + 22, s.sheetText());
    }

    /** 绘制连接气泡卡片与聚光灯区域的小三角箭头。 */
    private void drawBubblePointer(GuiGraphicsExtractor context) {
        int arrowColor = BlockThemeRenderer.style().headerAccentBar();
        int bubbleCx = bubbleX + bubbleW / 2;
        int spotCx = spotX + spotW / 2;
        if (bubbleY >= spotY + spotH) {
            int ax = Math.max(bubbleX + 20, Math.min(bubbleX + bubbleW - 20, spotCx));
            for (int i = 0; i < 6; i++) {
                context.fill(ax - i, bubbleY - 6 + i, ax + i + 1, bubbleY - 5 + i, arrowColor);
            }
        } else if (bubbleX + bubbleW <= spotX) {
            int ay = Math.max(bubbleY + 24, Math.min(bubbleY + bubbleH - 24, spotY + spotH / 2));
            for (int i = 0; i < 6; i++) {
                context.fill(bubbleX + bubbleW + 5 - i, ay - i, bubbleX + bubbleW + 6 - i, ay + i + 1, arrowColor);
            }
        } else if (bubbleX >= spotX + spotW) {
            int ay = Math.max(bubbleY + 24, Math.min(bubbleY + bubbleH - 24, spotY + spotH / 2));
            for (int i = 0; i < 6; i++) {
                context.fill(bubbleX - 6 + i, ay - i, bubbleX - 5 + i, ay + i + 1, arrowColor);
            }
        } else {
            context.fill(bubbleCx - 2, bubbleY - 4, bubbleCx + 2, bubbleY, arrowColor);
        }
    }

    private void drawBubbleCard(GuiGraphicsExtractor context, TutorialSteps.TutorialStep step, int mouseX, int mouseY) {
        BlockThemeAssets.BlockThemeStyle s = BlockThemeRenderer.style();
        ThemePalette pal = VanillaStyle.palette();

        // 外框与头带
        VanillaStyle.panel(context, bubbleX, bubbleY, bubbleW, bubbleH, 1.0f);
        VanillaStyle.headerBanner(context, bubbleX, bubbleY, bubbleW, HEADER_H, 1.0f);

        // 徽标 + 标题
        int badgeX = bubbleX + 10;
        int badgeW = this.font.width(step.badge()) + 10;
        int badgeY = bubbleY + (HEADER_H - 14) / 2;
        context.fill(badgeX, badgeY, badgeX + badgeW, badgeY + 14, pal.accent());
        context.outline(badgeX, badgeY, badgeW, 14, s.cornerMain());
        VanillaStyle.drawCenteredText(context, this.font, step.badge(),
                badgeX + badgeW / 2, badgeY + 3, 0xFFFFFFFF);

        String counter = (stepIndex + 1) + " / " + steps.size();
        int counterW = this.font.width(counter);
        VanillaStyle.drawText(context, this.font, counter,
                bubbleX + bubbleW - 12 - counterW, bubbleY + (HEADER_H - this.font.lineHeight) / 2,
                pal.textMuted());

        int titleX = badgeX + badgeW + 8;
        VanillaStyle.drawText(context, this.font, step.title(),
                titleX, bubbleY + (HEADER_H - this.font.lineHeight) / 2, pal.textPrimary());

        // 内容区底槽（橡木用羊皮纸，深板岩用古城暗石板）
        int bodyX = bubbleX + 8;
        int bodyY = bubbleY + HEADER_H + 6;
        int bodyW = bubbleW - 16;
        int bodyH = bubbleH - HEADER_H - (hasMiddleButton(step) ? 62 : 38);
        BlockThemeRenderer.drawSheetPanel(context, bodyX, bodyY, bodyW, bodyH, 1.0f);

        // 快捷键胶囊标签
        int pillY = bodyY + 7;
        String keyText = "快捷键：" + step.keybindLabel();
        int maxPillW = bodyW - 16;
        String renderedKeyText = this.font.width(keyText) + 14 > maxPillW
                ? this.font.plainSubstrByWidth(keyText, Math.max(16, maxPillW - 20)) + "…"
                : keyText;
        int pillW = Math.min(maxPillW, this.font.width(renderedKeyText) + 14);
        int pillX = bodyX + 8;
        context.fill(pillX, pillY, pillX + pillW, pillY + 15, VanillaStyle.withAlpha(pal.headerBgTop(), 0.96f));
        context.outline(pillX, pillY, pillW, 15, s.headerAccentBar());
        VanillaStyle.drawText(context, this.font, renderedKeyText,
                pillX + 7, pillY + 3, pal.textPrimary());

        // 说明正文行（自动折行防穿框，浅底主题自动禁用阴影防重影）
        int lineY = pillY + 21;
        int textColor = s.sheetText();
        int tipColor = s.sheetAccent();
        int maxTextW = Math.max(60, bodyW - 20);
        int tipReserve = (step.tip() != null && !step.tip().isBlank()) ? 16 : 4;
        int maxBodyBottom = bodyY + bodyH - tipReserve;
        for (String line : step.lines()) {
            List<FormattedCharSequence> wrapped = this.font.split(Component.literal(line), maxTextW);
            for (FormattedCharSequence seq : wrapped) {
                if (lineY + this.font.lineHeight > maxBodyBottom) {
                    break;
                }
                context.text(this.font, seq, bodyX + 10, lineY, textColor, s.sheetTextShadow());
                lineY += 12;
            }
        }

        // 底部小贴士（同样支持自动折行保护）
        if (step.tip() != null && !step.tip().isBlank() && lineY + 10 <= bodyY + bodyH - 2) {
            int tipY = Math.min(bodyY + bodyH - 13, lineY + 4);
            String tipText = "• " + step.tip();
            String fittedTip = this.font.width(tipText) > maxTextW
                    ? this.font.plainSubstrByWidth(tipText, Math.max(16, maxTextW - 8)) + "…"
                    : tipText;
            VanillaStyle.drawSlotText(context, this.font, fittedTip, bodyX + 10, tipY, tipColor);
        }

        // 可点击进度小圆点
        int hoveredDot = hitTestDot(mouseX, mouseY);
        for (int i = 0; i < steps.size(); i++) {
            int dx = dotStartX + i * dotGap;
            boolean current = (i == stepIndex);
            boolean hovered = (i == hoveredDot);
            int color = current ? s.headerAccentBar()
                    : (hovered ? pal.textPrimary()
                    : (i < stepIndex ? VanillaStyle.withAlpha(pal.success(), 0.78f) : 0x66808080));
            int dw = current ? 6 : 4;
            int dy = hovered && !current ? dotY - 1 : dotY;
            int dh = hovered && !current ? 6 : 4;
            context.fill(dx, dy, dx + dw, dy + dh, color);
        }
    }

    private int hitTestDot(double mouseX, double mouseY) {
        if (mouseY < dotY - 4 || mouseY > dotY + 8) {
            return -1;
        }
        for (int i = 0; i < steps.size(); i++) {
            int dx = dotStartX + i * dotGap;
            if (mouseX >= dx - 2 && mouseX <= dx + dotGap - 2) {
                return i;
            }
        }
        return -1;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            int clickedDot = hitTestDot(event.x(), event.y());
            if (clickedDot >= 0 && clickedDot < steps.size() && clickedDot != stepIndex) {
                stepIndex = clickedDot;
                rebuildStepWidgets();
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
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
        if (key == InputConstants.KEY_HOME && stepIndex != 0) {
            stepIndex = 0;
            rebuildStepWidgets();
            return true;
        }
        if (key == InputConstants.KEY_END && stepIndex != steps.size() - 1) {
            stepIndex = steps.size() - 1;
            rebuildStepWidgets();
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
