package com.venus.tools.technical.gui;

import com.mojang.blaze3d.platform.InputConstants;
import com.venus.tools.ToolsClient;
import com.venus.tools.blocksearch.BlockSearchService;
import com.venus.tools.common.config.ConfigEntry;
import com.venus.tools.common.config.TechnicalSettings;
import com.venus.tools.common.gui.BlockThemeRenderer;
import com.venus.tools.common.gui.NineSliceRenderer;
import com.venus.tools.common.gui.UnifiedConfigScreen;
import com.venus.tools.common.gui.VanillaStyle;
import com.venus.tools.common.gui.component.ThemedButton;
import com.venus.tools.common.gui.component.ToastWidget;
import com.venus.tools.common.keybind.ToolsKeyMappings;
import com.venus.tools.containerdebug.ContainerDebugService;
import com.venus.tools.technical.CustomCommandBind;
import com.venus.tools.technical.TechnicalAssistService;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * 生电辅助工作台 —— 统一分组滚动大列表布局。
 *
 * <p>将全部生电辅助功能按「透视与定位 / 物理与建造辅助 / 快捷指令」分组呈现为等宽信息卡片：
 * 每张卡片均展示功能标题、启用状态指示条、详细说明、实时参数/快捷键/风险提示与右侧快捷操作按钮。
 */
public final class TechnicalAssistScreen extends Screen {

    private static final int PAD = 10;
    private static final int HEADER_H = 26;
    private static final int FOOTER_H = 32;
    private static final int SECTION_H = 18;
    private static final int CARD_STD_H = 54;
    private static final int CARD_TALL_H = 74;
    private static final int CARD_GAP = 6;
    private static final int SCROLLBAR_AREA_W = 8;

    private record ListButton(ThemedButton button, int contentY) {
    }

    private sealed interface ListItem {
        int height();
    }

    private record SectionItem(String label, int height) implements ListItem {
    }

    private record FeatureItem(
            String id,
            int height,
            boolean showSwatch,
            int swatchRgb,
            String title,
            String desc,
            Supplier<String> detailSupplier,
            BooleanSupplier activeSupplier,
            boolean isWarningDetail
    ) implements ListItem {
    }

    private final Screen parent;
    private final TechnicalSettings settings;

    private int panelX;
    private int panelY;
    private int panelW;
    private int panelH;
    private int listX;
    private int listY;
    private int listW;
    private int listH;
    private int cardW;
    private int scrollPx = 0;
    private int totalContentH = 0;

    private final List<ListItem> items = new ArrayList<>();
    private final List<Integer> itemTopOffsets = new ArrayList<>();
    private final List<ListButton> listButtons = new ArrayList<>();

    private ThemedButton itemHighlightBtn;
    private ThemedButton subItemsBtn;
    private ThemedButton subBoatsBtn;
    private ThemedButton subMinecartsBtn;
    private ThemedButton renderModeBtn;
    private ThemedButton containerDebugToggleBtn;
    private ThemedButton noEntityPushBtn;
    private ThemedButton noFluidPushBtn;
    private ThemedButton noSoulSandSlowBtn;
    private ThemedButton airPlaceBtn;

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
        this.items.clear();
        this.itemTopOffsets.clear();
        this.listButtons.clear();

        this.panelW = Math.min(488, Math.max(336, this.width - 24));
        this.panelH = Math.min(408, Math.max(248, this.height - 24));
        this.panelX = Math.max(4, (this.width - panelW) / 2);
        this.panelY = Math.max(4, (this.height - panelH) / 2);

        this.listX = panelX + PAD;
        this.listY = panelY + HEADER_H + 8;
        this.listW = panelW - PAD * 2;
        this.listH = Math.max(96, panelY + panelH - FOOTER_H - this.listY - 6);
        this.cardW = this.listW - SCROLLBAR_AREA_W;

        buildListItems();
        clampScroll();
        syncListButtonPositions();

        int footerTop = panelY + panelH - FOOTER_H;
        int footerBtnY = footerTop + 6;
        this.addRenderableWidget(ThemedButton.create(
                Component.literal("详细设置"),
                b -> openDetailSettings(),
                panelX + PAD, footerBtnY, 82, 20).withAccented(true));
        this.addRenderableWidget(ThemedButton.create(
                Component.literal("关闭"),
                b -> onClose(),
                panelX + panelW - PAD - 62, footerBtnY, 62, 20));
    }

    private void buildListItems() {
        int y = 0;

        // ── 分组 1：透视与定位 ──
        y = addSection("透视与定位", y);

        int itemCardY = y;
        y = addFeature(new FeatureItem(
                "entity_highlight", CARD_TALL_H,
                true, settings.resolveDroppedItemRgb(),
                "物品 / 船 / 矿车透视渲染",
                "为渲染距离内的掉落物、船（含竹筏）与矿车绘制穿墙方框",
                () -> String.format("边长 %.2f 格 · 上限 %d 个 · 范围 %d 格（载具自动贴合碰撞箱）",
                        settings.getDroppedItemBoxSize(),
                        settings.getDroppedItemMaxCount(),
                        settings.getDroppedItemMaxDistance()),
                settings::isDroppedItemHighlightEnabled,
                false), y);

        int toggleW = 64;
        int toggleH = 20;
        int rightBtnX = listX + cardW - toggleW - 8;
        this.itemHighlightBtn = createToggleButton(
                settings.isDroppedItemHighlightEnabled(),
                () -> {
                    boolean next = !settings.isDroppedItemHighlightEnabled();
                    settings.setDroppedItemHighlightEnabled(next);
                    TechnicalAssistService.saveConfig();
                    refreshToggleVisuals();
                    ToastWidget.showSuccess("物品/船/矿车透视渲染已" + (next ? "开启" : "关闭"));
                },
                rightBtnX, 0, toggleW, toggleH);
        addListButton(this.itemHighlightBtn, itemCardY + 12);

        // 子控制条：芯片留足宽度，避免文字与色块拥挤
        int subRelY = itemCardY + 49;
        int subGap = 5;
        int modeW = 74;
        int chipsAvail = cardW - 20 - modeW - subGap;
        int chipItemW = Math.min(78, Math.max(62, (chipsAvail - subGap * 2) * 32 / 100));
        int chipBoatW = Math.min(88, Math.max(68, (chipsAvail - subGap * 2) * 38 / 100));
        int chipCartW = Math.min(72, Math.max(56, chipsAvail - subGap * 2 - chipItemW - chipBoatW));

        int sx = listX + 12;
        this.subItemsBtn = createChipButton("掉落物", settings.isHighlightDroppedItems(),
                settings.resolveDroppedItemRgb(), () -> {
                    settings.setHighlightDroppedItems(!settings.isHighlightDroppedItems());
                    TechnicalAssistService.saveConfig();
                    refreshToggleVisuals();
                }, sx, 0, chipItemW, 18);
        addListButton(this.subItemsBtn, subRelY);
        sx += chipItemW + subGap;

        this.subBoatsBtn = createChipButton("船/竹筏", settings.isHighlightBoats(),
                settings.resolveBoatRgb(), () -> {
                    settings.setHighlightBoats(!settings.isHighlightBoats());
                    TechnicalAssistService.saveConfig();
                    refreshToggleVisuals();
                }, sx, 0, chipBoatW, 18);
        addListButton(this.subBoatsBtn, subRelY);
        sx += chipBoatW + subGap;

        this.subMinecartsBtn = createChipButton("矿车", settings.isHighlightMinecarts(),
                settings.resolveMinecartRgb(), () -> {
                    settings.setHighlightMinecarts(!settings.isHighlightMinecarts());
                    TechnicalAssistService.saveConfig();
                    refreshToggleVisuals();
                }, sx, 0, chipCartW, 18);
        addListButton(this.subMinecartsBtn, subRelY);

        this.renderModeBtn = ThemedButton.create(
                Component.literal(settings.getHighlightRenderMode().displayName()),
                b -> {
                    TechnicalSettings.HighlightRenderMode next = settings.getHighlightRenderMode().next();
                    settings.setHighlightRenderMode(next);
                    TechnicalAssistService.saveConfig();
                    refreshToggleVisuals();
                    ToastWidget.showInfo("透视渲染样式已切换为: " + next.displayName());
                }, listX + cardW - modeW - 8, 0, modeW, 18);
        addListButton(this.renderModeBtn, subRelY);

        // 2. 方块透视搜索
        int blockSearchY = y;
        y = addFeature(new FeatureItem(
                "block_search", CARD_STD_H,
                true, 0x38BDF8,
                "方块透视搜索",
                "模糊搜索方块中文/英文/注册 ID，多选勾选并穿墙透视高亮",
                () -> {
                    int selected = BlockSearchService.state().selectedCount();
                    String key = ToolsKeyMappings.blockSearchKeyName();
                    if (selected > 0) {
                        return String.format("已选 %d 种 · 命中 %d 个 · 半径 %d 格 · 键：%s",
                                selected, BlockSearchService.snapshot().length,
                                settings.getBlockSearchRadius(), key);
                    }
                    return String.format("未选中方块 · 扫描半径 %d 格 · 快捷键：%s",
                            settings.getBlockSearchRadius(), key);
                },
                () -> !BlockSearchService.state().isEmpty(),
                false), y);
        addListButton(ThemedButton.create(
                Component.literal("打开"),
                b -> {
                    if (this.minecraft != null) {
                        this.minecraft.gui.setScreen(
                                new com.venus.tools.blocksearch.gui.BlockSearchScreen(this, null));
                    }
                },
                rightBtnX, 0, toggleW, toggleH).withAccented(true),
                blockSearchY + (CARD_STD_H - toggleH) / 2);

        // 3. 容器调试标记（支持行内一键开关 + 打开工作台）
        int containerDebugY = y;
        y = addFeature(new FeatureItem(
                "container_debug", CARD_STD_H,
                true, settings.resolveContainerDebugIncompleteRgb(),
                "容器调试标记",
                "标记范围内合成器等容器，关箱自动标完成或快捷键手动切换",
                () -> {
                    int targets = settings.getContainerDebugTargetIds().size();
                    String scopeLabel = ContainerDebugService.currentScopeMode().displayName();
                    String syncTag = settings.isContainerDebugSyncEnabled()
                            ? com.venus.tools.containerdebug.ContainerDebugSyncClient.getInstance().statusText()
                            : "纯本地";
                    if (settings.isContainerDebugEnabled()) {
                        return String.format("完成 %d/%d（待调 %d）· %s · %s",
                                ContainerDebugService.completedMatched(),
                                ContainerDebugService.totalMatched(),
                                ContainerDebugService.incompleteMatched(),
                                scopeLabel, syncTag);
                    }
                    return String.format("未启用 · 目标 %d 种 · %s · 切换键：%s",
                            targets, syncTag, ToolsKeyMappings.containerDebugToggleKeyName());
                },
                settings::isContainerDebugEnabled,
                false), y);

        int openSmallW = 46;
        this.containerDebugToggleBtn = createToggleButton(
                settings.isContainerDebugEnabled(),
                () -> {
                    boolean next = ContainerDebugService.toggleEnabled();
                    refreshToggleVisuals();
                    ToastWidget.showSuccess("容器调试标记已" + (next ? "开启" : "关闭"));
                },
                listX + cardW - toggleW - 8 - openSmallW - 4, 0, toggleW, toggleH);
        addListButton(this.containerDebugToggleBtn, containerDebugY + (CARD_STD_H - toggleH) / 2);

        addListButton(ThemedButton.create(
                Component.literal("打开"),
                b -> {
                    if (this.minecraft != null) {
                        this.minecraft.gui.setScreen(
                                new com.venus.tools.containerdebug.gui.ContainerDebugScreen(this));
                    }
                },
                listX + cardW - openSmallW - 8, 0, openSmallW, toggleH).withAccented(true),
                containerDebugY + (CARD_STD_H - toggleH) / 2);

        // 4. 仓库物品搜索
        int warehouseY = y;
        y = addFeature(new FeatureItem(
                "warehouse_search", CARD_STD_H,
                true, 0xF59E0B,
                "仓库物品搜索",
                "直连 VMTools 网站模糊查询物品所在仓库与箱子坐标并穿墙高亮",
                () -> String.format("开箱自动同步库存：%s · 快捷键：%s",
                        settings.isWarehouseAutoReportEnabled() ? "已开启" : "已关闭",
                        ToolsKeyMappings.warehouseSearchKeyName()),
                settings::isWarehouseAutoReportEnabled,
                false), y);
        addListButton(ThemedButton.create(
                Component.literal("打开"),
                b -> {
                    if (this.minecraft != null) {
                        this.minecraft.gui.setScreen(
                                new com.venus.tools.warehouse.gui.WarehouseSearchScreen(this, null));
                    }
                },
                rightBtnX, 0, toggleW, toggleH).withAccented(true),
                warehouseY + (CARD_STD_H - toggleH) / 2);

        // ── 分组 2：物理与建造辅助 ──
        y = addSection("物理与建造辅助", y + 4);

        // 5. 禁止被实体推动
        int entityPushY = y;
        y = addFeature(new FeatureItem(
                "no_entity_push", CARD_STD_H,
                false, 0,
                "禁止被实体推动",
                "屏蔽动物、僵尸、玩家等实体挤压碰撞（保留攻击击退与伤害）",
                () -> "提示：在严格反作弊服（如 GrimAC）中可能被回拉",
                settings::isNoEntityPush,
                true), y);
        this.noEntityPushBtn = createToggleButton(
                settings.isNoEntityPush(),
                () -> {
                    boolean next = !settings.isNoEntityPush();
                    settings.setNoEntityPush(next);
                    TechnicalAssistService.saveConfig();
                    refreshToggleVisuals();
                    ToastWidget.showSuccess("禁止被实体推动已" + (next ? "开启" : "关闭"));
                },
                rightBtnX, 0, toggleW, toggleH);
        addListButton(this.noEntityPushBtn, entityPushY + (CARD_STD_H - toggleH) / 2);

        // 6. 禁止被流体推动
        int fluidPushY = y;
        y = addFeature(new FeatureItem(
                "no_fluid_push", CARD_STD_H,
                false, 0,
                "禁止被流体推动",
                "免疫水流与岩浆流的水平推力，完整保留正常游泳与气泡柱升降",
                () -> "提示：在严格反作弊服（如 GrimAC）中可能被回拉",
                settings::isNoFluidPush,
                true), y);
        this.noFluidPushBtn = createToggleButton(
                settings.isNoFluidPush(),
                () -> {
                    boolean next = !settings.isNoFluidPush();
                    settings.setNoFluidPush(next);
                    TechnicalAssistService.saveConfig();
                    refreshToggleVisuals();
                    ToastWidget.showSuccess("禁止被水流/岩浆流推动已" + (next ? "开启" : "关闭"));
                },
                rightBtnX, 0, toggleW, toggleH);
        addListButton(this.noFluidPushBtn, fluidPushY + (CARD_STD_H - toggleH) / 2);

        // 7. 禁用灵魂沙减速
        int soulSandY = y;
        y = addFeature(new FeatureItem(
                "no_soul_sand_slow", CARD_STD_H,
                false, 0,
                "禁用灵魂沙减速",
                "踩在灵魂沙上不受减速影响，保留灵魂疾行附魔加速与碰撞箱高度",
                () -> "提示：在严格反作弊服（如 GrimAC）中可能被回拉",
                settings::isNoSoulSandSlow,
                true), y);
        this.noSoulSandSlowBtn = createToggleButton(
                settings.isNoSoulSandSlow(),
                () -> {
                    boolean next = !settings.isNoSoulSandSlow();
                    settings.setNoSoulSandSlow(next);
                    TechnicalAssistService.saveConfig();
                    refreshToggleVisuals();
                    ToastWidget.showSuccess("禁用灵魂沙减速已" + (next ? "开启" : "关闭"));
                },
                rightBtnX, 0, toggleW, toggleH);
        addListButton(this.noSoulSandSlowBtn, soulSandY + (CARD_STD_H - toggleH) / 2);

        // 8. 浮空放置
        int airPlaceY = y;
        y = addFeature(new FeatureItem(
                "air_place", CARD_STD_H,
                true, settings.resolveAirPlaceRgb(),
                "浮空放置（凭空放方块）",
                "对准空气渲染候选框，手持方块右键即可直接在空中放置",
                () -> String.format("距离 %.1f 格 · 快捷键：%s（详细设置可改距离与颜色）",
                        settings.getAirPlaceDistance(), ToolsKeyMappings.airPlaceToggleKeyName()),
                settings::isAirPlaceEnabled,
                false), y);
        int airCenterRelY = airPlaceY + (CARD_STD_H - toggleH) / 2;
        addListButton(ThemedButton.create(
                Component.literal("-"),
                b -> {
                    double next = Math.max(TechnicalSettings.MIN_AIR_PLACE_DISTANCE,
                            Math.round((settings.getAirPlaceDistance() - 0.5) * 2.0) / 2.0);
                    settings.setAirPlaceDistance((float) next);
                    TechnicalAssistService.saveConfig();
                    ToastWidget.showInfo(String.format("浮空放置距离: %.1f 格", next));
                },
                rightBtnX - 46, 0, 20, toggleH), airCenterRelY);
        addListButton(ThemedButton.create(
                Component.literal("+"),
                b -> {
                    double next = Math.min(TechnicalSettings.MAX_AIR_PLACE_DISTANCE,
                            Math.round((settings.getAirPlaceDistance() + 0.5) * 2.0) / 2.0);
                    settings.setAirPlaceDistance((float) next);
                    TechnicalAssistService.saveConfig();
                    ToastWidget.showInfo(String.format("浮空放置距离: %.1f 格", next));
                },
                rightBtnX - 24, 0, 20, toggleH), airCenterRelY);
        this.airPlaceBtn = createToggleButton(
                settings.isAirPlaceEnabled(),
                () -> {
                    boolean next = !settings.isAirPlaceEnabled();
                    settings.setAirPlaceEnabled(next);
                    TechnicalAssistService.saveConfig();
                    refreshToggleVisuals();
                    ToastWidget.showSuccess("浮空放置已" + (next ? "开启" : "关闭"));
                },
                rightBtnX, 0, toggleW, toggleH);
        addListButton(this.airPlaceBtn, airCenterRelY);

        // ── 分组 3：快捷指令 ──
        y = addSection("快捷指令", y + 4);

        // 9. 自定义快捷命令
        int cmdY = y;
        y = addFeature(new FeatureItem(
                "custom_commands", CARD_STD_H,
                true, 0xAA88FF,
                "自定义快捷命令（聊天 / 指令）",
                "自定义发送至服务器的 / 指令或 !! 聊天消息并绑定独立快捷键",
                () -> {
                    int totalCmds = settings.getCustomCommands().size();
                    int boundCmds = 0;
                    for (CustomCommandBind cmd : settings.getCustomCommands()) {
                        if (cmd != null && cmd.isEnabled() && !cmd.getKeybind().isEmpty()) {
                            boundCmds++;
                        }
                    }
                    return String.format("已配置 %d 条 · 已绑定快捷键 %d 条（支持启停与页内测试）", totalCmds, boundCmds);
                },
                () -> settings.getCustomCommands().stream()
                        .anyMatch(c -> c != null && c.isEnabled() && !c.getKeybind().isEmpty()),
                false), y);
        addListButton(ThemedButton.create(
                Component.literal("管理"),
                b -> openCustomCommands(),
                rightBtnX, 0, toggleW, toggleH).withAccented(true),
                cmdY + (CARD_STD_H - toggleH) / 2);

        this.totalContentH = Math.max(0, y - CARD_GAP);
    }

    private int addSection(String label, int y) {
        this.itemTopOffsets.add(y);
        this.items.add(new SectionItem(label, SECTION_H));
        return y + SECTION_H + 2;
    }

    private int addFeature(FeatureItem item, int y) {
        this.itemTopOffsets.add(y);
        this.items.add(item);
        return y + item.height() + CARD_GAP;
    }

    private void addListButton(ThemedButton button, int contentY) {
        this.listButtons.add(new ListButton(button, contentY));
    }

    private void syncListButtonPositions() {
        for (ListButton lb : listButtons) {
            lb.button().setY(listY + lb.contentY() - scrollPx);
        }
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
                .withAccented(enabled);
    }

    private Component chipLabel(String name, boolean enabled) {
        return Component.literal((enabled ? "✓" : "×") + name);
    }

    private Component toggleLabel(boolean enabled) {
        return Component.literal(enabled ? "已开启" : "已关闭");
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
        }
        if (subBoatsBtn != null) {
            boolean on = settings.isHighlightBoats();
            subBoatsBtn.setMessage(chipLabel("船/竹筏", on));
            subBoatsBtn.withAccented(on);
        }
        if (subMinecartsBtn != null) {
            boolean on = settings.isHighlightMinecarts();
            subMinecartsBtn.setMessage(chipLabel("矿车", on));
            subMinecartsBtn.withAccented(on);
        }
        if (renderModeBtn != null) {
            renderModeBtn.setMessage(Component.literal(settings.getHighlightRenderMode().displayName()));
        }
        if (containerDebugToggleBtn != null) {
            boolean on = settings.isContainerDebugEnabled();
            containerDebugToggleBtn.setMessage(toggleLabel(on));
            containerDebugToggleBtn.withToggleState(on);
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
        if (noSoulSandSlowBtn != null) {
            boolean on = settings.isNoSoulSandSlow();
            noSoulSandSlowBtn.setMessage(toggleLabel(on));
            noSoulSandSlowBtn.withToggleState(on);
        }
        if (airPlaceBtn != null) {
            boolean on = settings.isAirPlaceEnabled();
            airPlaceBtn.setMessage(toggleLabel(on));
            airPlaceBtn.withToggleState(on);
        }
    }

    private int maxScroll() {
        return Math.max(0, totalContentH - listH);
    }

    private void clampScroll() {
        scrollPx = Math.max(0, Math.min(maxScroll(), scrollPx));
    }

    private int countEnabledFeatures() {
        int n = 0;
        if (settings.isDroppedItemHighlightEnabled()) n++;
        if (!BlockSearchService.state().isEmpty()) n++;
        if (settings.isContainerDebugEnabled()) n++;
        if (settings.isWarehouseAutoReportEnabled()) n++;
        if (settings.isNoEntityPush()) n++;
        if (settings.isNoFluidPush()) n++;
        if (settings.isNoSoulSandSlow()) n++;
        if (settings.isAirPlaceEnabled()) n++;
        return n;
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
        syncListButtonPositions();

        context.fill(0, 0, this.width, this.height, VanillaStyle.overlayColor());
        NineSliceRenderer.drawPanel(context, panelX, panelY, panelW, panelH, 1.0f);
        NineSliceRenderer.drawHeader(context, panelX, panelY, panelW, HEADER_H, 1.0f);

        VanillaStyle.drawText(context, this.font, "生电辅助", panelX + PAD + 2,
                panelY + (HEADER_H - this.font.lineHeight) / 2, VanillaStyle.textColor());

        String summary = String.format("已启用 %d 项 · 共 9 项功能", countEnabledFeatures());
        int sumW = this.font.width(summary);
        VanillaStyle.drawText(context, this.font, summary,
                panelX + panelW - PAD - sumW,
                panelY + (HEADER_H - this.font.lineHeight) / 2,
                VanillaStyle.mutedTextColor());

        // 裁剪绘制滚动大列表（卡片与内部按钮均严格受 scissor 裁剪）
        boolean mouseInList = mouseX >= listX && mouseX <= listX + cardW
                && mouseY >= listY && mouseY <= listY + listH;
        int listMouseX = mouseInList ? mouseX : -1;
        int listMouseY = mouseInList ? mouseY : -1;

        context.enableScissor(listX, listY, listX + listW, listY + listH);
        try {
            for (int i = 0; i < items.size(); i++) {
                ListItem item = items.get(i);
                int topY = listY + itemTopOffsets.get(i) - scrollPx;
                int botY = topY + item.height();
                if (botY < listY - 4 || topY > listY + listH + 4) {
                    continue;
                }
                if (item instanceof SectionItem section) {
                    drawSectionHeader(context, listX, topY, cardW, section.label());
                } else if (item instanceof FeatureItem feature) {
                    drawFeatureCard(context, listX, topY, cardW, feature);
                }
            }
            for (ListButton lb : listButtons) {
                ThemedButton btn = lb.button();
                int by = btn.getY();
                if (by + btn.getHeight() < listY || by > listY + listH) {
                    continue;
                }
                btn.extractRenderState(context, listMouseX, listMouseY, delta);
            }
        } finally {
            context.disableScissor();
        }

        // 右侧滚动条
        int maxS = maxScroll();
        if (maxS > 0) {
            int trackX = listX + listW - 4;
            int trackY = listY + 2;
            int trackH = listH - 4;
            context.fill(trackX, trackY, trackX + 3, trackY + trackH, VanillaStyle.scrollbarBgColor());
            int thumbH = Math.max(20, (int) ((long) trackH * listH / totalContentH));
            int thumbY = trackY + (int) ((long) (trackH - thumbH) * scrollPx / maxS);
            context.fill(trackX, thumbY, trackX + 3, thumbY + thumbH, VanillaStyle.scrollbarColor());
        }

        int footerTop = panelY + panelH - FOOTER_H;
        VanillaStyle.separator(context, panelX + 6, panelX + panelW - 6, footerTop);
        String hint = maxS > 0 ? "滚轮浏览全部功能详情" : "点击右侧开关即时生效";
        int hintW = this.font.width(hint);
        if (hintW < panelW - 180) {
            VanillaStyle.drawText(context, this.font, hint,
                    panelX + (panelW - hintW) / 2, footerTop + 12, VanillaStyle.mutedTextColor());
        }

        super.extractRenderState(context, mouseX, mouseY, delta);
        ToastWidget.render(context, this.width, this.height);
    }

    private void drawSectionHeader(GuiGraphicsExtractor context, int x, int y, int w, String label) {
        int ty = y + (SECTION_H - this.font.lineHeight) / 2;
        VanillaStyle.drawText(context, this.font, label, x + 2, ty, VanillaStyle.accentColor());
        int lw = this.font.width(label);
        int lineStart = x + lw + 10;
        int lineEnd = x + w - 2;
        if (lineEnd > lineStart) {
            int midY = ty + this.font.lineHeight / 2;
            context.fill(lineStart, midY, lineEnd, midY + 1,
                    VanillaStyle.withAlpha(VanillaStyle.accentColor(), 0.28f));
        }
    }

    private void drawFeatureCard(GuiGraphicsExtractor context, int x, int y, int w, FeatureItem feature) {
        boolean active = feature.activeSupplier().getAsBoolean();
        int h = feature.height();
        VanillaStyle.parchmentPanel(context, x, y, w, h, 1.0f);

        int barColor = active ? VanillaStyle.slotAccentColor() : BlockThemeRenderer.style().sheetDivider();
        context.fill(x + 2, y + 5, x + 5, y + h - 5, barColor);

        int rightReserve = switch (feature.id()) {
            case "container_debug" -> 128;
            case "air_place" -> 126;
            default -> 84;
        };
        int textX = x + 12;
        int maxTextW = Math.max(90, w - rightReserve - 16);

        int titleX = textX;
        if (feature.showSwatch()) {
            VanillaStyle.colorBadge(context, textX, y + 9, 7,
                    0xFF000000 | (feature.swatchRgb() & 0x00FFFFFF), 1.0f);
            titleX += 11;
        }
        VanillaStyle.drawSlotText(context, this.font,
                trimToWidth(feature.title(), maxTextW - (titleX - textX)),
                titleX, y + 8, VanillaStyle.slotTextColor());

        VanillaStyle.drawSlotText(context, this.font,
                trimToWidth(feature.desc(), maxTextW),
                textX, y + 22, VanillaStyle.slotMutedTextColor());

        String detail = feature.detailSupplier().get();
        int warningColor = BlockThemeRenderer.style().sheetTextShadow() ? 0xFFFBBF24 : 0xFF9A3412;
        int detailColor = feature.isWarningDetail() ? warningColor : VanillaStyle.slotMutedTextColor();
        VanillaStyle.drawSlotText(context, this.font,
                trimToWidth(detail, maxTextW),
                textX, y + 34, detailColor);

        if (h >= CARD_TALL_H) {
            context.fill(x + 10, y + 45, x + w - 8, y + 46,
                    BlockThemeRenderer.style().sheetDivider());
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            double mx = event.x();
            double my = event.y();
            if (mx >= listX && mx <= listX + cardW && my >= listY && my <= listY + listH) {
                syncListButtonPositions();
                for (ListButton lb : listButtons) {
                    ThemedButton btn = lb.button();
                    if (btn.active && btn.visible && btn.isMouseOver(mx, my)) {
                        return btn.mouseClicked(event, doubleClick);
                    }
                }
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (mouseX >= listX && mouseX <= listX + listW && mouseY >= listY && mouseY <= listY + listH) {
            int maxS = maxScroll();
            if (maxS > 0 && scrollY != 0) {
                scrollPx -= (int) Math.copySign(28, scrollY);
                clampScroll();
                syncListButtonPositions();
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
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
