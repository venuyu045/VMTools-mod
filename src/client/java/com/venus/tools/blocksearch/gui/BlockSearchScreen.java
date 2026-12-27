package com.venus.tools.blocksearch.gui;

import com.mojang.blaze3d.platform.InputConstants;
import com.venus.tools.blocksearch.BlockSearchService;
import com.venus.tools.blocksearch.BlockSearchState;
import com.venus.tools.common.config.TechnicalSettings;
import com.venus.tools.common.gui.BlockThemeRenderer;
import com.venus.tools.common.gui.NineSliceRenderer;
import com.venus.tools.common.gui.VanillaStyle;
import com.venus.tools.common.gui.component.ThemedButton;
import com.venus.tools.common.gui.component.ToastWidget;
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

import java.util.List;

/**
 * 方块搜索与透视高亮工作台。
 *
 * <p>支持中文名 / 英文名 / 注册 ID / 跨字模糊匹配，点击任意条目即可多选勾选并实时透视高亮，
 * 支持切换「填充+线框 / 仅线框」模式、快速调节扫描半径以及一键清空选中方块。
 */
public final class BlockSearchScreen extends Screen {

    private static final int PAD = 10;
    private static final int HEADER_H = 26;
    private static final int TOOLBAR_H = 24;
    private static final int FOOTER_H = 30;
    private static final int ROW_H = 26;

    private final Screen parent;
    private String query;
    private boolean selectedOnly = false;
    private List<BlockSearchService.BlockCatalogEntry> results = List.of();
    private int scrollPx = 0;

    private int panelX;
    private int panelY;
    private int panelW;
    private int panelH;
    private int listX;
    private int listY;
    private int listW;
    private int listH;

    private EditBox searchBox;
    private ThemedButton filterBtn;
    private ThemedButton modeBtn;
    private ThemedButton clearBtn;

    public BlockSearchScreen(Screen parent, String initialQuery) {
        super(Component.literal("方块透视搜索"));
        this.parent = parent;
        this.query = initialQuery == null ? "" : initialQuery.trim();
    }

    @Override
    protected void init() {
        this.clearWidgets();
        this.panelW = Math.min(480, Math.max(300, this.width - 20));
        this.panelH = Math.min(360, Math.max(220, this.height - 20));
        this.panelX = Math.max(4, (this.width - panelW) / 2);
        this.panelY = Math.max(4, (this.height - panelH) / 2);

        int innerX = panelX + PAD;
        int innerW = panelW - PAD * 2;
        int searchY = panelY + HEADER_H + 8;

        int clearSearchW = 20;
        int filterW = 60;
        int gap = 4;
        int searchW = Math.max(90, innerW - clearSearchW - filterW - gap * 2);

        this.searchBox = new EditBox(this.font, innerX, searchY, searchW, 20,
                Component.literal("搜索方块名或 ID"));
        this.searchBox.setHint(Component.literal("输入方块中文/英文/模糊词 (如 钻矿、diamond_ore)")
                .withStyle(s -> s.withColor(0xFF9E9E9E)));
        this.searchBox.setMaxLength(64);
        this.searchBox.setValue(query);
        this.searchBox.setResponder(text -> {
            this.query = text == null ? "" : text;
            this.scrollPx = 0;
            refreshResults();
        });
        this.addRenderableWidget(this.searchBox);
        this.setFocused(this.searchBox);
        this.searchBox.setFocused(true);

        int btnX = innerX + searchW + gap;
        this.addRenderableWidget(ThemedButton.create(Component.literal("X"), b -> {
            if (this.searchBox != null) {
                this.searchBox.setValue("");
            }
            this.query = "";
            this.scrollPx = 0;
            refreshResults();
        }, btnX, searchY, clearSearchW, 20));

        btnX += clearSearchW + gap;
        this.filterBtn = ThemedButton.create(Component.literal(filterLabel()), b -> {
            this.selectedOnly = !this.selectedOnly;
            this.scrollPx = 0;
            this.filterBtn.setMessage(Component.literal(filterLabel()));
            this.filterBtn.withAccented(this.selectedOnly);
            refreshResults();
        }, btnX, searchY, filterW, 20).withAccented(this.selectedOnly);
        this.addRenderableWidget(this.filterBtn);

        // 第二行工具条：渲染样式、半径 -/+、重新扫描、清空
        int barY = searchY + 25;
        TechnicalSettings cfg = BlockSearchService.settings();
        int tx = innerX;
        int modeW = 72;
        this.modeBtn = ThemedButton.create(
                Component.literal(cfg.getBlockSearchRenderMode().displayName()),
                b -> {
                    TechnicalSettings.HighlightRenderMode next = cfg.getBlockSearchRenderMode().next();
                    cfg.setBlockSearchRenderMode(next);
                    TechnicalAssistService.saveConfig();
                    this.modeBtn.setMessage(Component.literal(next.displayName()));
                    ToastWidget.showInfo("方块透视样式: " + next.displayName());
                }, tx, barY, modeW, 18);
        this.addRenderableWidget(this.modeBtn);
        tx += modeW + gap;

        this.addRenderableWidget(ThemedButton.create(Component.literal("-16"), b -> adjustRadius(-16),
                tx, barY, 30, 18));
        tx += 30 + 2;
        this.addRenderableWidget(ThemedButton.create(Component.literal("+16"), b -> adjustRadius(16),
                tx, barY, 30, 18));
        tx += 30 + gap;

        this.addRenderableWidget(ThemedButton.create(Component.literal("重扫"), b -> {
            if (BlockSearchService.state().isEmpty()) {
                ToastWidget.showInfo("请先在下方列表勾选要透视的方块");
                return;
            }
            BlockSearchService.markDirty();
            ToastWidget.showSuccess("已触发周围区块重新扫描");
        }, tx, barY, 38, 18));
        tx += 38 + gap;

        this.addRenderableWidget(ThemedButton.create(Component.literal("容器调试"), b -> {
            if (this.minecraft != null) {
                this.minecraft.gui.setScreen(
                        new com.venus.tools.containerdebug.gui.ContainerDebugScreen(this));
            }
        }, tx, barY, 56, 18).withAccented(true));

        // 列表区域
        this.listX = innerX;
        this.listY = barY + TOOLBAR_H;
        this.listW = innerW;
        this.listH = Math.max(60, panelY + panelH - FOOTER_H - this.listY - 4);

        // 底栏
        int footerBtnY = panelY + panelH - FOOTER_H + 6;
        this.clearBtn = ThemedButton.create(Component.literal("清空已选"), b -> {
            BlockSearchService.clearAll();
            updateClearBtn();
            refreshResults();
            ToastWidget.showInfo("已清空全部方块透视高亮");
        }, innerX, footerBtnY, 68, 20);
        this.addRenderableWidget(this.clearBtn);

        this.addRenderableWidget(ThemedButton.create(Component.literal("关闭"), b -> onClose(),
                panelX + panelW - PAD - 60, footerBtnY, 60, 20));

        refreshResults();
        updateClearBtn();
    }

    private void adjustRadius(int delta) {
        TechnicalSettings cfg = BlockSearchService.settings();
        int next = cfg.getBlockSearchRadius() + delta;
        cfg.setBlockSearchRadius(next);
        TechnicalAssistService.saveConfig();
        BlockSearchService.markDirty();
        ToastWidget.showInfo("方块扫描半径: " + cfg.getBlockSearchRadius() + " 格");
    }

    private String filterLabel() {
        return selectedOnly ? "只看已选" : "全部方块";
    }

    private void refreshResults() {
        this.results = BlockSearchService.search(this.query, this.selectedOnly);
        clampScroll();
    }

    private void updateClearBtn() {
        if (this.clearBtn != null) {
            int n = BlockSearchService.state().selectedCount();
            this.clearBtn.active = n > 0;
            this.clearBtn.setMessage(Component.literal(n > 0 ? "清空(" + n + ")" : "清空已选"));
        }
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

        VanillaStyle.drawText(context, this.font, "方块透视搜索", panelX + PAD + 2,
                panelY + (HEADER_H - this.font.lineHeight) / 2, VanillaStyle.textColor());

        BlockSearchState state = BlockSearchService.state();
        BlockSearchService.HighlightedBlock[] snap = BlockSearchService.snapshot();
        String status;
        if (state.isEmpty()) {
            status = "未选中方块";
        } else if (BlockSearchService.isScanning()) {
            status = String.format("已选 %d 种 · 扫描中…", state.selectedCount());
        } else {
            status = String.format("已选 %d 种 · 命中 %d/%d",
                    state.selectedCount(), snap.length, BlockSearchService.lastTotalMatched());
        }
        int statusW = this.font.width(status);
        VanillaStyle.drawText(context, this.font, status,
                panelX + panelW - PAD - statusW,
                panelY + (HEADER_H - this.font.lineHeight) / 2,
                VanillaStyle.mutedTextColor());

        // 工具条右侧显示当前半径与最近目标距离
        TechnicalSettings cfg = BlockSearchService.settings();
        int barY = panelY + HEADER_H + 8 + 25;
        String meta = "半径 " + cfg.getBlockSearchRadius() + " 格";
        BlockPos nearest = BlockSearchService.nearestMatch();
        if (nearest != null && this.minecraft != null && this.minecraft.player != null) {
            double dist = Math.sqrt(this.minecraft.player.distanceToSqr(
                    nearest.getX() + 0.5d, nearest.getY() + 0.5d, nearest.getZ() + 0.5d));
            meta += String.format(" · 最近 %.0fm", dist);
        }
        int metaW = this.font.width(meta);
        if (metaW < panelW - 280) {
            VanillaStyle.drawText(context, this.font, meta,
                    panelX + panelW - PAD - metaW, barY + 5, VanillaStyle.mutedTextColor());
        }

        // 列表背景
        VanillaStyle.parchmentPanel(context, listX, listY, listW, listH, 1.0f);

        if (results.isEmpty()) {
            String emptyMsg = selectedOnly ? "还没有勾选任何方块" : "未找到匹配的方块";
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
                    boolean selected = state.isSelected(entry.id());
                    boolean hovered = inList && mouseY >= ry && mouseY < ry + ROW_H - 1;
                    int rowW = listW - 10;

                    if (selected) {
                        context.fill(listX + 3, ry + 1, listX + 3 + rowW, ry + ROW_H - 2,
                                VanillaStyle.withAlpha(state.colorOf(entry.id()), hovered ? 0.28f : 0.16f));
                        context.fill(listX + 3, ry + 1, listX + 6, ry + ROW_H - 2,
                                0xFF000000 | state.colorOf(entry.id()));
                    } else if (hovered) {
                        context.fill(listX + 3, ry + 1, listX + 3 + rowW, ry + ROW_H - 2,
                                VanillaStyle.withAlpha(VanillaStyle.accentColor(), 0.12f));
                    }

                    // 物品图标（无对应物品的方块跳过）
                    int textX = listX + 12;
                    Item iconItem = entry.block().asItem();
                    if (iconItem != Items.AIR) {
                        context.fakeItem(new ItemStack(iconItem), listX + 10, ry + 4);
                        textX = listX + 30;
                    } else if (selected) {
                        VanillaStyle.colorBadge(context, listX + 12, ry + 8, 8,
                                0xFF000000 | state.colorOf(entry.id()), 1.0f);
                        textX = listX + 26;
                    }

                    int rightBadgeW = selected ? 52 : 34;
                    int maxNameW = Math.max(60, rowW - (textX - listX) - rightBadgeW);
                    VanillaStyle.drawSlotText(context, this.font,
                            trimToWidth(entry.displayName(), maxNameW),
                            textX, ry + 4, VanillaStyle.slotTextColor());
                    VanillaStyle.drawSlotText(context, this.font,
                            trimToWidth(entry.id(), maxNameW),
                            textX, ry + 14, VanillaStyle.slotMutedTextColor());

                    // 右侧选中色块与状态文字
                    if (selected) {
                        int badgeX = listX + rowW - 44;
                        VanillaStyle.colorBadge(context, badgeX, ry + 9, 7,
                                0xFF000000 | state.colorOf(entry.id()), 1.0f);
                        VanillaStyle.drawSlotText(context, this.font, "已选",
                                badgeX + 11, ry + 8, VanillaStyle.slotAccentColor());
                    } else if (hovered) {
                        VanillaStyle.drawSlotText(context, this.font, "勾选",
                                listX + rowW - 26, ry + 8, VanillaStyle.slotMutedTextColor());
                    }

                    if (i < results.size() - 1) {
                        context.fill(listX + 8, ry + ROW_H - 1, listX + rowW, ry + ROW_H,
                                BlockThemeRenderer.style().sheetDivider());
                    }
                }
            } finally {
                context.disableScissor();
            }

            // 滚动条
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

        // 底栏分隔线 + 提示文案
        int footerTop = panelY + panelH - FOOTER_H;
        VanillaStyle.separator(context, panelX + 6, panelX + panelW - 6, footerTop);
        String hint = "点击勾选多选透视 · 仅扫描已加载区块";
        int hintW = this.font.width(hint);
        if (hintW < panelW - 150) {
            VanillaStyle.drawText(context, this.font, hint,
                    panelX + (panelW - hintW) / 2, footerTop + 11, VanillaStyle.mutedTextColor());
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
                    boolean nowSelected = BlockSearchService.toggleBlock(entry.id());
                    updateClearBtn();
                    if (selectedOnly) {
                        refreshResults();
                    }
                    ToastWidget.showInfo((nowSelected ? "已添加透视: " : "已移除透视: ") + entry.displayName());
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
