package com.venus.tools.containerdebug.gui;

import com.mojang.blaze3d.platform.InputConstants;
import com.venus.tools.blocksearch.BlockSearchService;
import com.venus.tools.common.config.TechnicalSettings;
import com.venus.tools.common.gui.BlockThemeRenderer;
import com.venus.tools.common.gui.NineSliceRenderer;
import com.venus.tools.common.gui.VanillaStyle;
import com.venus.tools.common.gui.component.ThemedButton;
import com.venus.tools.common.gui.component.ToastWidget;
import com.venus.tools.common.keybind.ToolsKeyMappings;
import com.venus.tools.common.util.FuzzyMatcher;
import com.venus.tools.containerdebug.ContainerDebugService;
import com.venus.tools.containerdebug.ContainerDebugState;
import com.venus.tools.containerdebug.ContainerDebugSyncClient;
import com.venus.tools.technical.TechnicalAssistService;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 容器调试标记工作台（生电辅助子模块）。
 *
 * <p>用于追踪大型生电机器中待调试的容器/方块（如大量合成器）：
 * <ul>
 *   <li>支持「半径」与「Pos1 / Pos2 两点选区」两种范围模式；</li>
 *   <li>提供常用生电容器预设芯片（合成器默认勾选）+ 全方块模糊搜索添加；</li>
 *   <li>双模式标记完成：关箱自动完成（可开关）+ 准星快捷键手动切换；</li>
 *   <li>按世界/维度持久化保存完成进度，支持一键全标完成/重置/清空。</li>
 * </ul>
 */
public final class ContainerDebugScreen extends Screen {

    private static final int PAD = 10;
    private static final int HEADER_H = 26;
    private static final int FOOTER_H = 30;
    private static final int ROW_H = 24;
    private static final int PRESET_COLS = 5;

    private final Screen parent;
    private String query = "";
    private boolean selectedOnly = false;
    private List<BlockSearchService.BlockCatalogEntry> results = List.of();
    private int scrollPx = 0;

    private int panelX;
    private int panelY;
    private int panelW;
    private int panelH;
    private int scopeBarY;
    private int filterBarY;
    private int presetY;
    private int searchY;
    private int listX;
    private int listY;
    private int listW;
    private int listH;

    private ThemedButton enableBtn;
    private ThemedButton scopeModeBtn;
    private ThemedButton filterBtn;
    private ThemedButton renderModeBtn;
    private ThemedButton autoCompleteBtn;
    private ThemedButton syncBtn;
    private ThemedButton catalogFilterBtn;
    private final List<ThemedButton> presetBtns = new ArrayList<>();
    private EditBox searchBox;

    public ContainerDebugScreen(Screen parent) {
        super(Component.literal("容器调试标记"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        this.clearWidgets();
        this.presetBtns.clear();
        ContainerDebugService.ensureLoaded();

        this.panelW = Math.min(500, Math.max(320, this.width - 16));
        this.panelH = Math.min(392, Math.max(244, this.height - 12));
        this.panelX = Math.max(4, (this.width - panelW) / 2);
        this.panelY = Math.max(4, (this.height - panelH) / 2);

        int innerX = panelX + PAD;
        int innerW = panelW - PAD * 2;
        int gap = 4;

        TechnicalSettings cfg = ContainerDebugService.settings();
        ContainerDebugState.ScopeMode scopeMode = ContainerDebugService.currentScopeMode();

        // 顶栏右侧总开关
        this.enableBtn = ThemedButton.create(
                toggleLabel(cfg.isContainerDebugEnabled()),
                b -> {
                    boolean next = ContainerDebugService.toggleEnabled();
                    this.enableBtn.setMessage(toggleLabel(next));
                    this.enableBtn.withToggleState(next);
                    ToastWidget.showSuccess("容器调试标记已" + (next ? "开启" : "关闭"));
                },
                panelX + panelW - PAD - 56, panelY + 4, 56, 18)
                .withToggleState(cfg.isContainerDebugEnabled());
        this.addRenderableWidget(this.enableBtn);

        // 第 1 行：范围控制条（半径 / 两点选区）
        this.scopeBarY = panelY + HEADER_H + 6;
        int tx = innerX;
        this.scopeModeBtn = ThemedButton.create(
                Component.literal("模式: " + scopeMode.displayName()),
                b -> {
                    ContainerDebugState.ScopeMode next = ContainerDebugService.currentScopeMode().next();
                    ContainerDebugService.setScopeMode(next);
                    ToastWidget.showInfo("范围模式已切换为: " + next.displayName());
                    this.rebuildWidgets();
                },
                tx, scopeBarY, 72, 18).withAccented(scopeMode == ContainerDebugState.ScopeMode.BOX);
        this.addRenderableWidget(this.scopeModeBtn);
        tx += 72 + gap;

        if (scopeMode == ContainerDebugState.ScopeMode.RADIUS) {
            this.addRenderableWidget(ThemedButton.create(Component.literal("-8"), b -> adjustRadius(-8),
                    tx, scopeBarY, 26, 18));
            tx += 26 + 2;
            this.addRenderableWidget(ThemedButton.create(Component.literal("+8"), b -> adjustRadius(8),
                    tx, scopeBarY, 26, 18));
        } else {
            this.addRenderableWidget(ThemedButton.create(Component.literal("设Pos1"), b -> {
                ContainerDebugState.BlockCoord p = ContainerDebugService.setPos1FromPlayer();
                if (p != null) {
                    ToastWidget.showSuccess("已按摄像机位置设 Pos1: " + p.formatShort());
                }
            }, tx, scopeBarY, 46, 18).withAccented(ContainerDebugService.currentSelectionBox().pos1() != null));
            tx += 46 + 2;

            this.addRenderableWidget(ThemedButton.create(Component.literal("设Pos2"), b -> {
                ContainerDebugState.BlockCoord p = ContainerDebugService.setPos2FromPlayer();
                if (p != null) {
                    ToastWidget.showSuccess("已按摄像机位置设 Pos2: " + p.formatShort());
                }
            }, tx, scopeBarY, 46, 18).withAccented(ContainerDebugService.currentSelectionBox().pos2() != null));
            tx += 46 + 2;

            this.addRenderableWidget(ThemedButton.create(Component.literal("清选区"), b -> {
                ContainerDebugService.clearBox();
                ToastWidget.showInfo("已清空两点选区");
                this.rebuildWidgets();
            }, tx, scopeBarY, 44, 18));
        }

        // 第 2 行：过滤 + 样式 + 关箱自动完成 + 重扫
        this.filterBarY = scopeBarY + 23;
        int fx = innerX;
        int filterW = 86;
        this.filterBtn = ThemedButton.create(
                Component.literal("显示: " + cfg.getContainerDebugFilter().displayName()),
                b -> {
                    ContainerDebugState.DisplayFilter next = cfg.getContainerDebugFilter().next();
                    cfg.setContainerDebugFilter(next);
                    TechnicalAssistService.saveConfig();
                    this.filterBtn.setMessage(Component.literal("显示: " + next.displayName()));
                    ToastWidget.showInfo("显示过滤: " + next.displayName());
                },
                fx, filterBarY, filterW, 18);
        this.addRenderableWidget(this.filterBtn);
        fx += filterW + gap;

        int modeW = 68;
        this.renderModeBtn = ThemedButton.create(
                Component.literal(cfg.getContainerDebugRenderMode().displayName()),
                b -> {
                    TechnicalSettings.HighlightRenderMode next = cfg.getContainerDebugRenderMode().next();
                    cfg.setContainerDebugRenderMode(next);
                    TechnicalAssistService.saveConfig();
                    this.renderModeBtn.setMessage(Component.literal(next.displayName()));
                    ToastWidget.showInfo("渲染样式: " + next.displayName());
                },
                fx, filterBarY, modeW, 18);
        this.addRenderableWidget(this.renderModeBtn);
        fx += modeW + gap;

        int autoW = 84;
        boolean autoOn = cfg.isContainerDebugAutoCompleteOnClose();
        this.autoCompleteBtn = ThemedButton.create(
                Component.literal("关箱完成: " + (autoOn ? "开" : "关")),
                b -> {
                    boolean next = !cfg.isContainerDebugAutoCompleteOnClose();
                    cfg.setContainerDebugAutoCompleteOnClose(next);
                    TechnicalAssistService.saveConfig();
                    this.autoCompleteBtn.setMessage(Component.literal("关箱完成: " + (next ? "开" : "关")));
                    this.autoCompleteBtn.withAccented(next);
                    ToastWidget.showInfo("关闭容器自动标完成已" + (next ? "开启" : "关闭"));
                },
                fx, filterBarY, autoW, 18).withAccented(autoOn);
        this.addRenderableWidget(this.autoCompleteBtn);
        fx += autoW + gap;

        this.addRenderableWidget(ThemedButton.create(Component.literal("重扫"), b -> {
            if (!ContainerDebugService.isEnabled()) {
                ContainerDebugService.setEnabled(true);
                if (this.enableBtn != null) {
                    this.enableBtn.setMessage(toggleLabel(true));
                    this.enableBtn.withToggleState(true);
                }
            } else {
                ContainerDebugService.markDirty();
            }
            ToastWidget.showSuccess("已触发范围重新扫描");
        }, fx, filterBarY, 36, 18));
        fx += 36 + gap;

        boolean syncOn = cfg.isContainerDebugSyncEnabled();
        this.syncBtn = ThemedButton.create(
                Component.literal("同步: " + (syncOn ? "开" : "关")),
                b -> {
                    boolean next = !cfg.isContainerDebugSyncEnabled();
                    cfg.setContainerDebugSyncEnabled(next);
                    TechnicalAssistService.saveConfig();
                    this.syncBtn.setMessage(Component.literal("同步: " + (next ? "开" : "关")));
                    this.syncBtn.withAccented(next);
                    if (next) {
                        ContainerDebugSyncClient.getInstance().pullNow();
                        ToastWidget.showSuccess("已开启多端云同步（同服房间共享）");
                    } else {
                        ContainerDebugSyncClient.getInstance().onDisconnect();
                        ToastWidget.showInfo("已切换为纯本地模式");
                    }
                },
                fx, filterBarY, 56, 18).withAccented(syncOn);
        this.addRenderableWidget(this.syncBtn);

        // 第 3 行：常用生电容器预设芯片（2 行 × 5 列，适配小屏零重叠）
        this.presetY = filterBarY + 23;
        int chipGap = 3;
        int chipW = (innerW - chipGap * (PRESET_COLS - 1)) / PRESET_COLS;
        int chipH = 18;
        List<ContainerDebugState.PresetTarget> presets = ContainerDebugState.PRESETS;
        for (int i = 0; i < presets.size(); i++) {
            ContainerDebugState.PresetTarget preset = presets.get(i);
            int col = i % PRESET_COLS;
            int row = i / PRESET_COLS;
            int cx = innerX + col * (chipW + chipGap);
            int cy = presetY + row * (chipH + 2);
            int w = (col == PRESET_COLS - 1) ? (innerX + innerW - cx) : chipW;
            boolean selected = ContainerDebugService.isTargetSelected(preset.id());
            ThemedButton chip = ThemedButton.create(
                    Component.literal((selected ? "✓" : "") + preset.label()),
                    b -> {
                        boolean added = ContainerDebugService.toggleTarget(preset.id());
                        refreshPresetButtons();
                        if (selectedOnly) {
                            refreshResults();
                        }
                        ToastWidget.showInfo((added ? "已加入调试目标: " : "已移除调试目标: ") + preset.label());
                    },
                    cx, cy, w, chipH).withAccented(selected);
            this.presetBtns.add(chip);
            this.addRenderableWidget(chip);
        }

        // 第 4 行：自定义方块模糊搜索
        this.searchY = presetY + 42;
        int clearW = 20;
        int catFilterW = 60;
        int searchW = Math.max(80, innerW - clearW - catFilterW - gap * 2);
        this.searchBox = new EditBox(this.font, innerX, searchY, searchW, 20,
                Component.literal("搜索方块以添加到调试目标"));
        this.searchBox.setHint(Component.literal("模糊搜索任意方块添加 (如 合成器、crafter、中继器)")
                .withStyle(s -> s.withColor(0xFF9E9E9E)));
        this.searchBox.setMaxLength(64);
        this.searchBox.setValue(query);
        this.searchBox.setResponder(text -> {
            this.query = text == null ? "" : text;
            this.scrollPx = 0;
            refreshResults();
        });
        this.addRenderableWidget(this.searchBox);

        int bx = innerX + searchW + gap;
        this.addRenderableWidget(ThemedButton.create(Component.literal("X"), b -> {
            if (this.searchBox != null) {
                this.searchBox.setValue("");
            }
            this.query = "";
            this.scrollPx = 0;
            refreshResults();
        }, bx, searchY, clearW, 20));
        bx += clearW + gap;

        this.catalogFilterBtn = ThemedButton.create(
                Component.literal(selectedOnly ? "只看已选" : "全部方块"),
                b -> {
                    this.selectedOnly = !this.selectedOnly;
                    this.scrollPx = 0;
                    this.catalogFilterBtn.setMessage(Component.literal(selectedOnly ? "只看已选" : "全部方块"));
                    this.catalogFilterBtn.withAccented(this.selectedOnly);
                    refreshResults();
                },
                bx, searchY, catFilterW, 20).withAccented(this.selectedOnly);
        this.addRenderableWidget(this.catalogFilterBtn);

        // 列表区
        this.listX = innerX;
        this.listY = searchY + 24;
        int footerTop = panelY + panelH - FOOTER_H;
        this.listW = innerW;
        this.listH = Math.max(48, footerTop - this.listY - 4);

        // 底栏
        int fBtnY = footerTop + 6;
        int fxLeft = innerX;
        this.addRenderableWidget(ThemedButton.create(Component.literal("全标完成"), b -> {
            int n = ContainerDebugService.markAllInScopeCompleted();
            ToastWidget.showSuccess(n > 0 ? "已将 " + n + " 个容器标为完成" : "当前范围没有未完成容器");
        }, fxLeft, fBtnY, 60, 20));
        fxLeft += 60 + 4;

        this.addRenderableWidget(ThemedButton.create(Component.literal("重置本区"), b -> {
            int n = ContainerDebugService.markAllInScopeIncomplete();
            ToastWidget.showInfo(n > 0 ? "已重置 " + n + " 个容器为未完成" : "当前范围没有已完成容器");
        }, fxLeft, fBtnY, 60, 20));
        fxLeft += 60 + 4;

        this.addRenderableWidget(ThemedButton.create(Component.literal("清维度记录"), b -> {
            int n = ContainerDebugService.clearDimensionCompleted();
            ToastWidget.showInfo(n > 0 ? "已清空本维度 " + n + " 条完成记录" : "本维度暂无完成记录");
        }, fxLeft, fBtnY, 68, 20));

        this.addRenderableWidget(ThemedButton.create(Component.literal("关闭"), b -> onClose(),
                panelX + panelW - PAD - 56, fBtnY, 56, 20));

        refreshResults();
    }

    private Component toggleLabel(boolean enabled) {
        return Component.literal(enabled ? "已开启" : "已关闭");
    }

    private void adjustRadius(int delta) {
        TechnicalSettings cfg = ContainerDebugService.settings();
        cfg.setContainerDebugRadius(cfg.getContainerDebugRadius() + delta);
        TechnicalAssistService.saveConfig();
        ContainerDebugService.markDirty();
        ToastWidget.showInfo("调试扫描半径: " + cfg.getContainerDebugRadius() + " 格");
    }

    private void refreshPresetButtons() {
        List<ContainerDebugState.PresetTarget> presets = ContainerDebugState.PRESETS;
        for (int i = 0; i < Math.min(presetBtns.size(), presets.size()); i++) {
            ContainerDebugState.PresetTarget preset = presets.get(i);
            boolean selected = ContainerDebugService.isTargetSelected(preset.id());
            ThemedButton btn = presetBtns.get(i);
            btn.setMessage(Component.literal((selected ? "✓" : "") + preset.label()));
            btn.withAccented(selected);
        }
    }

    private void refreshResults() {
        Set<String> selectedSet = new HashSet<>(ContainerDebugService.settings().getContainerDebugTargetIds());
        List<BlockSearchService.BlockCatalogEntry> all = BlockSearchService.catalog();
        String q = FuzzyMatcher.normalize(this.query);
        record Scored(BlockSearchService.BlockCatalogEntry entry, int score, boolean selected) {
        }
        List<Scored> scored = new ArrayList<>();
        for (BlockSearchService.BlockCatalogEntry entry : all) {
            boolean selected = selectedSet.contains(entry.id());
            if (selectedOnly && !selected) {
                continue;
            }
            if (q.isEmpty()) {
                int presetBonus = ContainerDebugState.isPresetId(entry.id()) ? 1 : 0;
                scored.add(new Scored(entry, presetBonus, selected));
            } else {
                int s = FuzzyMatcher.matchAny(q, entry.displayName(), entry.normalizedPath(), entry.path(), entry.id());
                if (s >= 0) {
                    scored.add(new Scored(entry, s, selected));
                }
            }
        }
        scored.sort((a, b) -> {
            if (a.selected() != b.selected()) {
                return a.selected() ? -1 : 1;
            }
            int cmp = Integer.compare(b.score(), a.score());
            if (cmp != 0) {
                return cmp;
            }
            return a.entry().displayName().compareToIgnoreCase(b.entry().displayName());
        });
        List<BlockSearchService.BlockCatalogEntry> out = new ArrayList<>(scored.size());
        for (Scored s : scored) {
            out.add(s.entry());
        }
        this.results = out;
        clampScroll();
    }

    private int maxScroll() {
        return Math.max(0, results.size() * ROW_H - listH);
    }

    private void clampScroll() {
        scrollPx = Math.max(0, Math.min(maxScroll(), scrollPx));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        context.fill(0, 0, this.width, this.height, VanillaStyle.overlayColor());
        NineSliceRenderer.drawPanel(context, panelX, panelY, panelW, panelH, 1.0f);
        NineSliceRenderer.drawHeader(context, panelX, panelY, panelW, HEADER_H, 1.0f);

        VanillaStyle.drawText(context, this.font, "容器调试标记", panelX + PAD + 2,
                panelY + (HEADER_H - this.font.lineHeight) / 2, VanillaStyle.textColor());

        TechnicalSettings cfg = ContainerDebugService.settings();
        int done = ContainerDebugService.completedMatched();
        int total = ContainerDebugService.totalMatched();
        int undone = ContainerDebugService.incompleteMatched();
        String progressStr;
        if (!cfg.isContainerDebugEnabled()) {
            progressStr = "未启用";
        } else if (ContainerDebugService.isScanning()) {
            progressStr = "扫描中…";
        } else {
            progressStr = String.format("完成 %d/%d · 待调 %d", done, total, undone);
        }
        int pW = this.font.width(progressStr);
        int pColor = (cfg.isContainerDebugEnabled() && total > 0 && undone == 0)
                ? (0xFF000000 | cfg.resolveContainerDebugCompletedRgb())
                : (undone > 0 ? (0xFF000000 | cfg.resolveContainerDebugIncompleteRgb()) : VanillaStyle.mutedTextColor());
        VanillaStyle.drawText(context, this.font, progressStr,
                panelX + panelW - PAD - 62 - pW,
                panelY + (HEADER_H - this.font.lineHeight) / 2,
                pColor);

        // 范围栏右侧元数据
        ContainerDebugState.ScopeMode scopeMode = ContainerDebugService.currentScopeMode();
        String scopeMeta;
        if (scopeMode == ContainerDebugState.ScopeMode.RADIUS) {
            scopeMeta = "半径 " + cfg.getContainerDebugRadius() + " 格";
            BlockPos nearest = ContainerDebugService.nearestIncomplete();
            if (nearest != null && this.minecraft != null && this.minecraft.player != null) {
                double dist = Math.sqrt(this.minecraft.player.distanceToSqr(
                        nearest.getX() + 0.5d, nearest.getY() + 0.5d, nearest.getZ() + 0.5d));
                scopeMeta += String.format(" · 最近待调 %.0fm", dist);
            }
        } else {
            ContainerDebugState.SelectionBox box = ContainerDebugService.currentSelectionBox();
            if (box.isComplete()) {
                scopeMeta = String.format("%d×%d×%d (%d格)",
                        box.sizeX(), box.sizeY(), box.sizeZ(), box.volume());
            } else if (box.pos1() != null || box.pos2() != null) {
                scopeMeta = "已设1点，请再设另1点";
            } else {
                scopeMeta = "未设选区（按摄像机位置/支持灵魂出窍）";
            }
        }
        int smW = this.font.width(scopeMeta);
        if (smW < panelW - 220) {
            VanillaStyle.drawText(context, this.font, scopeMeta,
                    panelX + panelW - PAD - smW, scopeBarY + 5, VanillaStyle.mutedTextColor());
        }

        // 第 2 行右侧显示多端同步状态
        ContainerDebugSyncClient syncClient = ContainerDebugSyncClient.getInstance();
        String syncMeta = cfg.isContainerDebugSyncEnabled() ? syncClient.statusText() : "纯本地";
        int tmW = this.font.width(syncMeta);
        int syncColor = (cfg.isContainerDebugSyncEnabled() && syncClient.isOnline())
                ? (0xFF000000 | cfg.resolveContainerDebugCompletedRgb())
                : VanillaStyle.mutedTextColor();
        if (tmW < panelW - 365) {
            VanillaStyle.drawText(context, this.font, syncMeta,
                    panelX + panelW - PAD - tmW, filterBarY + 5, syncColor);
        }

        // 列表渲染
        VanillaStyle.parchmentPanel(context, listX, listY, listW, listH, 1.0f);
        Set<String> selectedSet = new HashSet<>(cfg.getContainerDebugTargetIds());
        int incompleteRgb = cfg.resolveContainerDebugIncompleteRgb();

        if (results.isEmpty()) {
            String emptyMsg = selectedOnly ? "还没有勾选任何调试目标" : "未找到匹配的方块";
            int ew = this.font.width(emptyMsg);
            VanillaStyle.drawSlotText(context, this.font, emptyMsg,
                    listX + (listW - ew) / 2, listY + (listH - this.font.lineHeight) / 2,
                    VanillaStyle.slotMutedTextColor());
        } else {
            context.enableScissor(listX + 2, listY + 2, listX + listW - 2, listY + listH - 2);
            try {
                int firstIdx = Math.max(0, scrollPx / ROW_H);
                int lastIdx = Math.min(results.size() - 1, (scrollPx + listH) / ROW_H + 1);
                boolean inList = mouseX >= listX + 2 && mouseX <= listX + listW - 8
                        && mouseY >= listY + 2 && mouseY <= listY + listH - 2;

                for (int i = firstIdx; i <= lastIdx; i++) {
                    BlockSearchService.BlockCatalogEntry entry = results.get(i);
                    int ry = listY + 2 + i * ROW_H - scrollPx;
                    boolean selected = selectedSet.contains(entry.id());
                    boolean hovered = inList && mouseY >= ry && mouseY < ry + ROW_H - 1;
                    int rowW = listW - 10;

                    if (selected) {
                        context.fill(listX + 3, ry + 1, listX + 3 + rowW, ry + ROW_H - 2,
                                VanillaStyle.withAlpha(incompleteRgb, hovered ? 0.24f : 0.14f));
                        context.fill(listX + 3, ry + 1, listX + 6, ry + ROW_H - 2,
                                0xFF000000 | incompleteRgb);
                    } else if (hovered) {
                        context.fill(listX + 3, ry + 1, listX + 3 + rowW, ry + ROW_H - 2,
                                VanillaStyle.withAlpha(VanillaStyle.accentColor(), 0.12f));
                    }

                    int textX = listX + 12;
                    Item iconItem = entry.block().asItem();
                    if (iconItem != Items.AIR) {
                        context.fakeItem(new ItemStack(iconItem), listX + 10, ry + 3);
                        textX = listX + 30;
                    }

                    int rightW = selected ? 44 : 30;
                    int maxNameW = Math.max(60, rowW - (textX - listX) - rightW);
                    VanillaStyle.drawSlotText(context, this.font,
                            trimToWidth(entry.displayName(), maxNameW),
                            textX, ry + 3, VanillaStyle.slotTextColor());
                    VanillaStyle.drawSlotText(context, this.font,
                            trimToWidth(entry.id(), maxNameW),
                            textX, ry + 13, VanillaStyle.slotMutedTextColor());

                    if (selected) {
                        VanillaStyle.drawSlotText(context, this.font, "已选",
                                listX + rowW - 28, ry + 7, 0xFF000000 | incompleteRgb);
                    } else if (hovered) {
                        VanillaStyle.drawSlotText(context, this.font, "添加",
                                listX + rowW - 28, ry + 7, VanillaStyle.slotMutedTextColor());
                    }

                    if (i < results.size() - 1) {
                        context.fill(listX + 8, ry + ROW_H - 1, listX + rowW, ry + ROW_H,
                                BlockThemeRenderer.style().sheetDivider());
                    }
                }
            } finally {
                context.disableScissor();
            }

            int maxS = maxScroll();
            if (maxS > 0) {
                int trackX = listX + listW - 6;
                int trackY = listY + 3;
                int trackH = listH - 6;
                context.fill(trackX, trackY, trackX + 3, trackY + trackH, VanillaStyle.scrollbarBgColor());
                int thumbH = Math.max(16, (int) ((long) trackH * listH / (results.size() * ROW_H)));
                int thumbY = trackY + (int) ((long) (trackH - thumbH) * scrollPx / maxS);
                context.fill(trackX, thumbY, trackX + 3, thumbY + thumbH, VanillaStyle.scrollbarColor());
            }
        }

        // 底栏分隔线 + 快捷键提示
        int footerTop = panelY + panelH - FOOTER_H;
        VanillaStyle.separator(context, panelX + 6, panelX + panelW - 6, footerTop);
        String keyName = ToolsKeyMappings.containerDebugToggleKeyName();
        String hint = keyName.isEmpty() || "未绑定".equals(keyName)
                ? "红=未完成 · 绿=已完成"
                : "切换键: " + keyName;
        int hintW = this.font.width(hint);
        int freeSpace = panelW - PAD * 2 - 260;
        if (hintW <= freeSpace) {
            VanillaStyle.drawText(context, this.font, hint,
                    panelX + PAD + 200 + (freeSpace - hintW) / 2,
                    footerTop + 11, VanillaStyle.mutedTextColor());
        }

        super.extractRenderState(context, mouseX, mouseY, delta);
        ToastWidget.render(context, this.width, this.height);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            double mx = event.x();
            double my = event.y();
            if (mx >= listX + 2 && mx <= listX + listW - 8 && my >= listY + 2 && my <= listY + listH - 2) {
                int idx = (int) ((my - (listY + 2) + scrollPx) / ROW_H);
                if (idx >= 0 && idx < results.size()) {
                    BlockSearchService.BlockCatalogEntry entry = results.get(idx);
                    boolean added = ContainerDebugService.toggleTarget(entry.id());
                    refreshPresetButtons();
                    if (selectedOnly) {
                        refreshResults();
                    }
                    ToastWidget.showInfo((added ? "已加入调试目标: " : "已移除调试目标: ") + entry.displayName());
                    return true;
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
                scrollPx -= (int) Math.copySign(ROW_H * 2, scrollY);
                clampScroll();
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.isEscape()) {
            onClose();
            return true;
        }
        if (event.hasControlDown() && event.key() == InputConstants.KEY_F && this.searchBox != null) {
            this.setFocused(this.searchBox);
            this.searchBox.setFocused(true);
            return true;
        }
        return super.keyPressed(event);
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
    public void onClose() {
        ContainerDebugService.saveNow();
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
