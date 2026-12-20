package com.venus.tools.technical.gui;

import com.venus.tools.ToolsClient;
import com.venus.tools.common.config.ConfigEntry;
import com.venus.tools.common.config.TechnicalSettings;
import com.venus.tools.common.config.UiTheme;
import com.venus.tools.common.gui.NineSliceRenderer;
import com.venus.tools.common.gui.OakThemeRenderer;
import com.venus.tools.common.gui.UnifiedConfigScreen;
import com.venus.tools.common.gui.VanillaStyle;
import com.venus.tools.common.gui.component.ThemedButton;
import com.venus.tools.common.gui.component.ToastWidget;
import com.venus.tools.technical.CustomCommandBind;
import com.venus.tools.technical.TechnicalAssistService;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

/**
 * 生电辅助快捷工作台（与路径点、时装衣柜同级）。
 *
 * <p>提供三项高频生电开关的一键切换（即时生效并自动落盘）：
 * <ol>
 *   <li>掉落物可透视方块渲染；</li>
 *   <li>禁止被实体（动物、僵尸、玩家等）推动；</li>
 *   <li>禁止被水流 / 岩浆流推动。</li>
 * </ol>
 * 更多精细参数（颜色、透明度、方块边长、距离上限与数量上限）可点击底部「详细设置」进入统一设置页调整。
 */
public final class TechnicalAssistScreen extends Screen {

    private static final int PAD = 12;
    private static final int HEADER_H = 26;
    private static final int FOOTER_H = 32;
    private static final int CARD_H = 54;
    private static final int CARD_FIRST_H = 74;
    private static final int CARD_GAP = 8;

    private final Screen parent;
    private final TechnicalSettings settings;

    private int panelX;
    private int panelY;
    private int panelW;
    private int panelH;
    private int contentX;
    private int contentY;
    private int contentW;

    private ThemedButton itemHighlightBtn;
    private ThemedButton subItemsBtn;
    private ThemedButton subBoatsBtn;
    private ThemedButton subMinecartsBtn;
    private ThemedButton renderModeBtn;
    private ThemedButton noEntityPushBtn;
    private ThemedButton noFluidPushBtn;

    public TechnicalAssistScreen(Screen parent) {
        super(Component.literal("生电辅助"));
        this.parent = parent;
        ToolsClient client = ToolsClient.getInstance();
        this.settings = (client != null && client.getConfig() != null)
                ? client.getConfig().getTechnical()
                : new TechnicalSettings();
    }

    @Override
    protected void init() {
        this.clearWidgets();
        this.panelW = Math.min(420, Math.max(320, this.width - 20));
        int cardsTotalH = CARD_FIRST_H + CARD_H * 3 + CARD_GAP * 3;
        int noteH = 22;
        this.panelH = HEADER_H + PAD + cardsTotalH + 6 + noteH + FOOTER_H + PAD;
        this.panelH = Math.min(this.panelH, Math.max(280, this.height - 16));
        this.panelX = Math.max(4, (this.width - panelW) / 2);
        this.panelY = Math.max(4, (this.height - panelH) / 2);
        this.contentX = panelX + PAD;
        this.contentY = panelY + HEADER_H + PAD;
        this.contentW = panelW - PAD * 2;

        int btnW = 68;
        int btnH = 20;
        int btnX = contentX + contentW - btnW - 8;

        this.itemHighlightBtn = createToggleButton(
                settings.isDroppedItemHighlightEnabled(),
                () -> {
                    boolean next = !settings.isDroppedItemHighlightEnabled();
                    settings.setDroppedItemHighlightEnabled(next);
                    TechnicalAssistService.saveConfig();
                    refreshToggleVisuals();
                    ToastWidget.showSuccess("物品/船/矿车透视渲染已" + (next ? "开启" : "关闭"));
                },
                btnX, cardY(0) + 14, btnW, btnH);
        this.addRenderableWidget(this.itemHighlightBtn);

        // 第一张卡片底部：三项透视类型子开关 + 渲染模式切换按钮（填充+线框 / 仅线框）
        int subY = cardY(0) + 49;
        int subGap = 5;
        int itemW = 62;
        int boatW = 64;
        int cartW = 54;
        int modeW = 70;
        int subX = contentX + 12;
        this.subItemsBtn = createChipButton("掉落物", settings.isHighlightDroppedItems(),
                settings.resolveDroppedItemRgb(), () -> {
                    settings.setHighlightDroppedItems(!settings.isHighlightDroppedItems());
                    TechnicalAssistService.saveConfig();
                    refreshToggleVisuals();
                }, subX, subY, itemW, 18);
        this.addRenderableWidget(this.subItemsBtn);
        subX += itemW + subGap;

        this.subBoatsBtn = createChipButton("船/竹筏", settings.isHighlightBoats(),
                settings.resolveBoatRgb(), () -> {
                    settings.setHighlightBoats(!settings.isHighlightBoats());
                    TechnicalAssistService.saveConfig();
                    refreshToggleVisuals();
                }, subX, subY, boatW, 18);
        this.addRenderableWidget(this.subBoatsBtn);
        subX += boatW + subGap;

        this.subMinecartsBtn = createChipButton("矿车", settings.isHighlightMinecarts(),
                settings.resolveMinecartRgb(), () -> {
                    settings.setHighlightMinecarts(!settings.isHighlightMinecarts());
                    TechnicalAssistService.saveConfig();
                    refreshToggleVisuals();
                }, subX, subY, cartW, 18);
        this.addRenderableWidget(this.subMinecartsBtn);

        int modeX = Math.max(subX + cartW + subGap, contentX + contentW - modeW - 8);
        this.renderModeBtn = ThemedButton.create(
                Component.literal(settings.getHighlightRenderMode().displayName()),
                b -> {
                    TechnicalSettings.HighlightRenderMode next = settings.getHighlightRenderMode().next();
                    settings.setHighlightRenderMode(next);
                    TechnicalAssistService.saveConfig();
                    refreshToggleVisuals();
                    ToastWidget.showInfo("透视渲染样式已切换为: " + next.displayName());
                }, modeX, subY, modeW, 18);
        this.addRenderableWidget(this.renderModeBtn);

        this.noEntityPushBtn = createToggleButton(
                settings.isNoEntityPush(),
                () -> {
                    boolean next = !settings.isNoEntityPush();
                    settings.setNoEntityPush(next);
                    TechnicalAssistService.saveConfig();
                    refreshToggleVisuals();
                    ToastWidget.showSuccess("禁止被实体推动已" + (next ? "开启" : "关闭"));
                },
                btnX, cardY(1) + (CARD_H - btnH) / 2, btnW, btnH);
        this.addRenderableWidget(this.noEntityPushBtn);

        this.noFluidPushBtn = createToggleButton(
                settings.isNoFluidPush(),
                () -> {
                    boolean next = !settings.isNoFluidPush();
                    settings.setNoFluidPush(next);
                    TechnicalAssistService.saveConfig();
                    refreshToggleVisuals();
                    ToastWidget.showSuccess("禁止被水流/岩浆流推动已" + (next ? "开启" : "关闭"));
                },
                btnX, cardY(2) + (CARD_H - btnH) / 2, btnW, btnH);
        this.addRenderableWidget(this.noFluidPushBtn);

        this.addRenderableWidget(ThemedButton.create(
                Component.literal("管理"),
                b -> openCustomCommands(),
                btnX, cardY(3) + (CARD_H - btnH) / 2, btnW, btnH).withAccented(true));

        int footerBtnY = panelY + panelH - FOOTER_H + 6;
        int detailW = 84;
        int closeW = 62;
        this.addRenderableWidget(ThemedButton.create(
                Component.literal("详细设置"),
                b -> openDetailSettings(),
                panelX + PAD, footerBtnY, detailW, 20).withAccented(true));
        this.addRenderableWidget(ThemedButton.create(
                Component.literal("关闭"),
                b -> onClose(),
                panelX + panelW - PAD - closeW, footerBtnY, closeW, 20));
    }

    private ThemedButton createToggleButton(boolean initialState, Runnable onToggle,
                                            int x, int y, int w, int h) {
        return ThemedButton.create(toggleLabel(initialState), b -> onToggle.run(), x, y, w, h)
                .withToggleState(initialState);
    }

    private ThemedButton createChipButton(String label, boolean enabled, int swatchRgb,
                                          Runnable onToggle, int x, int y, int w, int h) {
        int color = 0xFF000000 | (swatchRgb & 0x00FFFFFF);
        return ThemedButton.create(chipLabel(label, enabled), b -> onToggle.run(), x, y, w, h)
                .withSwatch(color, color)
                .withAccented(enabled)
                .withToggleState(enabled);
    }

    private Component chipLabel(String name, boolean enabled) {
        if (VanillaStyle.isOakTheme()) {
            return Component.literal((enabled ? "✓ " : "× ") + name);
        }
        boolean darkBg = VanillaStyle.currentTheme() != UiTheme.IVORY_LIGHT;
        String color = enabled ? (darkBg ? "§a" : "§2") : (darkBg ? "§c" : "§4");
        return Component.literal(color + (enabled ? "✓ " : "× ") + name);
    }

    private void refreshToggleVisuals() {
        if (itemHighlightBtn != null) {
            boolean on = settings.isDroppedItemHighlightEnabled();
            itemHighlightBtn.setMessage(toggleLabel(on));
            itemHighlightBtn.withToggleState(on);
        }
        if (subItemsBtn != null) {
            boolean on = settings.isHighlightDroppedItems();
            subItemsBtn.setMessage(chipLabel("掉落物", on));
            subItemsBtn.withAccented(on);
            subItemsBtn.withToggleState(on);
        }
        if (subBoatsBtn != null) {
            boolean on = settings.isHighlightBoats();
            subBoatsBtn.setMessage(chipLabel("船/竹筏", on));
            subBoatsBtn.withAccented(on);
            subBoatsBtn.withToggleState(on);
        }
        if (subMinecartsBtn != null) {
            boolean on = settings.isHighlightMinecarts();
            subMinecartsBtn.setMessage(chipLabel("矿车", on));
            subMinecartsBtn.withAccented(on);
            subMinecartsBtn.withToggleState(on);
        }
        if (renderModeBtn != null) {
            renderModeBtn.setMessage(Component.literal(settings.getHighlightRenderMode().displayName()));
        }
        if (noEntityPushBtn != null) {
            boolean on = settings.isNoEntityPush();
            noEntityPushBtn.setMessage(toggleLabel(on));
            noEntityPushBtn.withToggleState(on);
        }
        if (noFluidPushBtn != null) {
            boolean on = settings.isNoFluidPush();
            noFluidPushBtn.setMessage(toggleLabel(on));
            noFluidPushBtn.withToggleState(on);
        }
    }

    private Component toggleLabel(boolean enabled) {
        if (VanillaStyle.isOakTheme()) {
            return Component.literal(enabled ? "已开启" : "已关闭");
        }
        boolean darkBg = VanillaStyle.currentTheme() != UiTheme.IVORY_LIGHT;
        String color = enabled ? (darkBg ? "§a" : "§2") : (darkBg ? "§c" : "§4");
        return Component.literal(color + (enabled ? "已开启" : "已关闭"));
    }

    private int cardY(int index) {
        if (index == 0) {
            return contentY;
        }
        return contentY + CARD_FIRST_H + CARD_GAP + (index - 1) * (CARD_H + CARD_GAP);
    }

    private void openDetailSettings() {
        if (this.minecraft != null) {
            this.minecraft.gui.setScreen(new UnifiedConfigScreen(this, ConfigEntry.TabCategory.TECHNICAL));
        }
    }

    private void openCustomCommands() {
        if (this.minecraft != null) {
            this.minecraft.gui.setScreen(new CustomCommandsScreen(this));
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        context.fill(0, 0, this.width, this.height, VanillaStyle.overlayColor());
        NineSliceRenderer.drawPanel(context, panelX, panelY, panelW, panelH, 1.0f);
        NineSliceRenderer.drawHeader(context, panelX, panelY, panelW, HEADER_H, 1.0f);

        VanillaStyle.drawText(context, this.font, "生电辅助", panelX + PAD + 2,
                panelY + (HEADER_H - this.font.lineHeight) / 2, VanillaStyle.textColor());

        String summary = String.format("掉落物上限 %d 个 · %d 格",
                settings.getDroppedItemMaxCount(), settings.getDroppedItemMaxDistance());
        int sumW = this.font.width(summary);
        VanillaStyle.drawText(context, this.font, summary,
                panelX + panelW - PAD - sumW,
                panelY + (HEADER_H - this.font.lineHeight) / 2,
                VanillaStyle.mutedTextColor());

        drawFeatureCard(context, 0, CARD_FIRST_H,
                "物品 / 船 / 矿车透视渲染",
                "为渲染距离内的掉落物、船（含竹筏）与矿车绘制穿墙方框",
                "边长 " + String.format("%.2f", settings.getDroppedItemBoxSize()) + " 格（载具自动贴合碰撞箱）",
                settings.isDroppedItemHighlightEnabled(),
                settings.resolveDroppedItemRgb());

        drawFeatureCard(context, 1, CARD_H,
                "禁止被实体推动",
                "屏蔽动物、僵尸、玩家等对本地玩家的挤压推力",
                "不影响你推村民/矿车，也不影响正常击退",
                settings.isNoEntityPush(),
                0xFF55AA55);

        drawFeatureCard(context, 2, CARD_H,
                "禁止被水流 / 岩浆流推动",
                "忽略流动水与岩浆推力（保留游泳、浮力与水电梯）",
                "不会修改水中状态，避免丢失氧气或摔落免伤",
                settings.isNoFluidPush(),
                0xFF4AA8FF);

        int totalCmds = settings.getCustomCommands().size();
        int boundCmds = 0;
        for (CustomCommandBind cmd : settings.getCustomCommands()) {
            if (cmd != null && cmd.isEnabled() && !cmd.getKeybind().isEmpty()) {
                boundCmds++;
            }
        }
        drawFeatureCard(context, 3, CARD_H,
                "自定义快捷命令（聊天框 / 指令）",
                "自定义发送到服务器的命令或消息并绑定独立快捷键",
                String.format("已配置 %d 条 · 已绑定快捷键 %d 条（支持 / 指令与 !! 聊天）", totalCmds, boundCmds),
                boundCmds > 0,
                0xFFAA88FF);

        // 底部多人服风险提示条
        int noteY = cardY(3) + CARD_H + 6;
        VanillaStyle.drawText(context, this.font,
                trimToWidth("提示：在装有严格反作弊（如 GrimAC）的服务器中，防推动可能被服务端回拉。", contentW),
                contentX + 2, noteY + 4, VanillaStyle.mutedTextColor());

        int footerTop = panelY + panelH - FOOTER_H;
        VanillaStyle.separator(context, panelX + 6, panelX + panelW - 6, footerTop);

        super.extractRenderState(context, mouseX, mouseY, delta);
        ToastWidget.render(context, this.width, this.height);
    }

    private void drawFeatureCard(GuiGraphicsExtractor context, int index, int cardHeight,
                                 String title, String desc, String extra,
                                 boolean enabled, int badgeRgb) {
        int cy = cardY(index);
        VanillaStyle.parchmentPanel(context, contentX, cy, contentW, cardHeight, 1.0f);

        int barColor = enabled ? VanillaStyle.slotAccentColor() : (VanillaStyle.isOakTheme()
                ? OakThemeRenderer.PARCHMENT_DIVIDER : VanillaStyle.mutedTextColor());
        context.fill(contentX + 2, cy + 5, contentX + 5, cy + cardHeight - 5, barColor);

        int textX = contentX + 12;
        int maxTextW = Math.max(80, contentW - 102);

        if (index == 0) {
            VanillaStyle.colorBadge(context, textX, cy + 11, 7, 0xFF000000 | (badgeRgb & 0x00FFFFFF), 1.0f);
            VanillaStyle.drawSlotText(context, this.font, trimToWidth(title, maxTextW - 12),
                    textX + 11, cy + 9, VanillaStyle.slotTextColor());
        } else {
            VanillaStyle.drawSlotText(context, this.font, trimToWidth(title, maxTextW),
                    textX, cy + 9, VanillaStyle.slotTextColor());
        }

        VanillaStyle.drawSlotText(context, this.font, trimToWidth(desc, maxTextW),
                textX, cy + 24, VanillaStyle.slotMutedTextColor());
        VanillaStyle.drawSlotText(context, this.font, trimToWidth(extra, maxTextW),
                textX, cy + 37, VanillaStyle.slotMutedTextColor());
    }

    private String trimToWidth(String text, int maxW) {
        if (text == null || text.isEmpty() || this.font.width(text) <= maxW) {
            return text == null ? "" : text;
        }
        String ell = "...";
        int ew = this.font.width(ell);
        if (maxW <= ew) {
            return this.font.plainSubstrByWidth(text, maxW);
        }
        return this.font.plainSubstrByWidth(text, maxW - ew) + ell;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.isEscape()) {
            onClose();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) {
            this.minecraft.gui.setScreen(parent);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean isInGameUi() {
        return true;
    }
}
