package com.venus.tools.warehouse.gui;

import com.mojang.blaze3d.platform.InputConstants;
import com.venus.tools.common.gui.BlockThemeRenderer;
import com.venus.tools.common.gui.NineSliceRenderer;
import com.venus.tools.common.gui.VanillaStyle;
import com.venus.tools.common.gui.component.ThemedButton;
import com.venus.tools.common.gui.component.ToastWidget;
import com.venus.tools.warehouse.WarehouseHighlightStore;
import com.venus.tools.warehouse.WarehouseSearchClient;
import com.venus.tools.warehouse.WarehouseSearchModels;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 仓库物品搜索界面（数据实时拉取自 VMTools 网站 {@code /api/warehouses/items/search}）。
 *
 * <p>交互：
 * <ul>
 *   <li>支持中英文与跨字模糊匹配（250ms 自动防抖，回车立即查询）；</li>
 *   <li>结果按「物品 → 仓库 → 箱子坐标与数量」树形展开；</li>
 *   <li>点击任意箱子坐标行即可在世界中开启/关闭该箱子的穿墙呼吸高亮。</li>
 * </ul>
 */
public final class WarehouseSearchScreen extends Screen {

    private static final int PAD = 10;
    private static final int HEADER_H = 26;
    private static final int FOOTER_H = 30;
    private static final int ROW_H = 24;
    private static final long DEBOUNCE_MS = 260L;

    private enum RowKind {
        ITEM,
        WAREHOUSE,
        CHEST,
        EMPTY_CHEST_HINT
    }

    private record TreeRow(
            RowKind kind,
            String key,
            WarehouseSearchModels.ItemResult item,
            WarehouseSearchModels.WarehouseEntry warehouse,
            WarehouseSearchModels.ContainerLoc chest
    ) {
    }

    private final Screen parent;
    private final AtomicInteger requestGen = new AtomicInteger(0);
    private final Set<String> expandedItems = new HashSet<>();
    private final Set<String> expandedWarehouses = new HashSet<>();

    private String query;
    private long pendingSearchAtMs = 0L;
    private boolean loading = false;
    private boolean usedFallback = false;
    private String statusText = "输入物品名称开始搜索（支持中文 / 英文 / 跨字模糊）";
    private List<WarehouseSearchModels.ItemResult> items = List.of();
    private List<TreeRow> rows = List.of();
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
    private ThemedButton clearHighlightBtn;

    public WarehouseSearchScreen(Screen parent, String initialQuery) {
        super(Component.literal("仓库物品搜索"));
        this.parent = parent;
        this.query = initialQuery == null ? "" : initialQuery.trim();
    }

    public static void open(String initialQuery) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.gui != null) {
            mc.gui.setScreen(new WarehouseSearchScreen(mc.gui.screen(), initialQuery));
        }
    }

    @Override
    protected void init() {
        this.clearWidgets();
        this.panelW = Math.min(500, Math.max(310, this.width - 20));
        this.panelH = Math.min(370, Math.max(220, this.height - 20));
        this.panelX = Math.max(4, (this.width - panelW) / 2);
        this.panelY = Math.max(4, (this.height - panelH) / 2);

        int innerX = panelX + PAD;
        int innerW = panelW - PAD * 2;
        int searchY = panelY + HEADER_H + 8;
        int gap = 4;
        int clearW = 20;
        int searchBtnW = 46;
        int searchW = Math.max(90, innerW - clearW - searchBtnW - gap * 2);

        this.searchBox = new EditBox(this.font, innerX, searchY, searchW, 20,
                Component.literal("搜索仓库物品"));
        this.searchBox.setHint(Component.literal("输入物品名查询仓库 (如 钻块、红石、iron_ingot)")
                .withStyle(s -> s.withColor(0xFF9E9E9E)));
        this.searchBox.setMaxLength(64);
        this.searchBox.setValue(query);
        this.searchBox.setResponder(text -> {
            String next = text == null ? "" : text;
            if (!next.equals(this.query)) {
                this.query = next;
                if (this.query.trim().isEmpty()) {
                    this.pendingSearchAtMs = 0L;
                    requestGen.incrementAndGet();
                    this.loading = false;
                    this.usedFallback = false;
                    this.items = List.of();
                    this.rows = List.of();
                    this.scrollPx = 0;
                    this.statusText = "输入物品名称开始搜索（支持中文 / 英文 / 跨字模糊）";
                } else {
                    this.pendingSearchAtMs = System.currentTimeMillis() + DEBOUNCE_MS;
                }
            }
        });
        this.addRenderableWidget(this.searchBox);
        this.setFocused(this.searchBox);
        this.searchBox.setFocused(true);

        int bx = innerX + searchW + gap;
        this.addRenderableWidget(ThemedButton.create(Component.literal("X"), b -> {
            if (this.searchBox != null) {
                this.searchBox.setValue("");
            }
            this.query = "";
            this.pendingSearchAtMs = 0L;
            requestGen.incrementAndGet();
            this.loading = false;
            this.items = List.of();
            this.rows = List.of();
            this.scrollPx = 0;
            this.statusText = "输入物品名称开始搜索（支持中文 / 英文 / 跨字模糊）";
        }, bx, searchY, clearW, 20));
        bx += clearW + gap;

        this.addRenderableWidget(ThemedButton.create(Component.literal("搜索"), b -> triggerSearchNow(),
                bx, searchY, searchBtnW, 20).withAccented(true));

        this.listX = innerX;
        this.listY = searchY + 38;
        this.listW = innerW;
        this.listH = Math.max(60, panelY + panelH - FOOTER_H - this.listY - 4);

        int footerBtnY = panelY + panelH - FOOTER_H + 6;
        this.clearHighlightBtn = ThemedButton.create(Component.literal("清除高亮"), b -> {
            WarehouseHighlightStore.getInstance().clear();
            updateClearHighlightBtn();
            ToastWidget.showInfo("已清除全部仓库箱子高亮");
        }, innerX, footerBtnY, 76, 20);
        this.addRenderableWidget(this.clearHighlightBtn);

        this.addRenderableWidget(ThemedButton.create(Component.literal("关闭"), b -> onClose(),
                panelX + panelW - PAD - 60, footerBtnY, 60, 20));

        updateClearHighlightBtn();

        if (!this.query.trim().isEmpty() && this.items.isEmpty() && !this.loading) {
            triggerSearchNow();
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (pendingSearchAtMs > 0L && System.currentTimeMillis() >= pendingSearchAtMs) {
            pendingSearchAtMs = 0L;
            triggerSearchNow();
        }
    }

    private void triggerSearchNow() {
        pendingSearchAtMs = 0L;
        String q = query == null ? "" : query.trim();
        if (q.isEmpty()) {
            return;
        }
        final int gen = requestGen.incrementAndGet();
        this.loading = true;
        this.usedFallback = false;
        this.statusText = "正在从 VMTools 网站查询「" + q + "」…";

        WarehouseSearchClient.getInstance().search(q).whenComplete((resp, err) -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc == null) {
                return;
            }
            mc.execute(() -> {
                if (gen != requestGen.get()) {
                    return;
                }
                this.loading = false;
                if (err != null) {
                    Throwable cause = err.getCause() != null ? err.getCause() : err;
                    this.items = List.of();
                    this.rows = List.of();
                    this.statusText = "查询失败：" + (cause.getMessage() == null ? cause.toString() : cause.getMessage());
                    return;
                }
                this.items = resp.items();
                this.usedFallback = resp.usedAnchorFallback();
                this.scrollPx = 0;
                autoExpandTopResults();
                rebuildRows();
                if (this.items.isEmpty()) {
                    this.statusText = "未在仓库中找到匹配「" + q + "」的物品";
                } else {
                    String suffix = this.usedFallback ? "（已启用跨字模糊匹配）" : "";
                    this.statusText = "共找到 " + this.items.size() + " 种物品" + suffix + " · 点击箱子坐标透视定位";
                }
            });
        });
    }

    private void autoExpandTopResults() {
        expandedItems.clear();
        expandedWarehouses.clear();
        int expandItemLimit = Math.min(2, items.size());
        for (int i = 0; i < expandItemLimit; i++) {
            WarehouseSearchModels.ItemResult item = items.get(i);
            expandedItems.add(itemKey(item));
            if (i == 0 && !item.warehouses().isEmpty()) {
                expandedWarehouses.add(warehouseKey(item, item.warehouses().get(0)));
            }
        }
    }

    private void rebuildRows() {
        List<TreeRow> built = new ArrayList<>();
        for (WarehouseSearchModels.ItemResult item : items) {
            String ik = itemKey(item);
            built.add(new TreeRow(RowKind.ITEM, ik, item, null, null));
            if (!expandedItems.contains(ik)) {
                continue;
            }
            for (WarehouseSearchModels.WarehouseEntry wh : item.warehouses()) {
                String wk = warehouseKey(item, wh);
                built.add(new TreeRow(RowKind.WAREHOUSE, wk, item, wh, null));
                if (!expandedWarehouses.contains(wk)) {
                    continue;
                }
                if (wh.containers().isEmpty()) {
                    built.add(new TreeRow(RowKind.EMPTY_CHEST_HINT, wk + ":empty", item, wh, null));
                } else {
                    for (int ci = 0; ci < wh.containers().size(); ci++) {
                        WarehouseSearchModels.ContainerLoc loc = wh.containers().get(ci);
                        built.add(new TreeRow(RowKind.CHEST, wk + ":" + ci, item, wh, loc));
                    }
                }
            }
        }
        this.rows = built;
        clampScroll();
    }

    private static String itemKey(WarehouseSearchModels.ItemResult item) {
        return item.itemId() + "|" + item.preferredName();
    }

    private static String warehouseKey(WarehouseSearchModels.ItemResult item,
                                       WarehouseSearchModels.WarehouseEntry wh) {
        return itemKey(item) + "@" + wh.warehouseId() + "|" + wh.warehouseName();
    }

    private void updateClearHighlightBtn() {
        if (this.clearHighlightBtn != null) {
            int n = WarehouseHighlightStore.getInstance().count();
            this.clearHighlightBtn.active = n > 0;
            this.clearHighlightBtn.setMessage(Component.literal(n > 0 ? "清除高亮(" + n + ")" : "清除高亮"));
        }
    }

    private int maxScroll() {
        return Math.max(0, rows.size() * ROW_H - listH);
    }

    private void clampScroll() {
        scrollPx = Math.max(0, Math.min(maxScroll(), scrollPx));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        context.fill(0, 0, this.width, this.height, VanillaStyle.overlayColor());
        NineSliceRenderer.drawPanel(context, panelX, panelY, panelW, panelH, 1.0f);
        NineSliceRenderer.drawHeader(context, panelX, panelY, panelW, HEADER_H, 1.0f);

        VanillaStyle.drawText(context, this.font, "仓库物品搜索", panelX + PAD + 2,
                panelY + (HEADER_H - this.font.lineHeight) / 2, VanillaStyle.textColor());

        int hlCount = WarehouseHighlightStore.getInstance().count();
        String topMeta = hlCount > 0 ? ("已高亮 " + hlCount + " 个箱子") : "数据源: VMTools 网站";
        int topMetaW = this.font.width(topMeta);
        VanillaStyle.drawText(context, this.font, topMeta,
                panelX + panelW - PAD - topMetaW,
                panelY + (HEADER_H - this.font.lineHeight) / 2,
                VanillaStyle.mutedTextColor());

        // 状态栏
        int statusY = panelY + HEADER_H + 32;
        VanillaStyle.drawText(context, this.font, trimToWidth(statusText, panelW - PAD * 2),
                panelX + PAD, statusY, VanillaStyle.mutedTextColor());

        // 结果树容器
        VanillaStyle.parchmentPanel(context, listX, listY, listW, listH, 1.0f);
        if (rows.isEmpty()) {
            String empty = loading ? "正在查询网站仓库数据…" : "暂无搜索结果";
            int ew = this.font.width(empty);
            VanillaStyle.drawSlotText(context, this.font, empty,
                    listX + (listW - ew) / 2, listY + (listH - this.font.lineHeight) / 2,
                    VanillaStyle.slotMutedTextColor());
        } else {
            WarehouseHighlightStore store = WarehouseHighlightStore.getInstance();
            context.enableScissor(listX + 2, listY + 2, listX + listW - 2, listY + listH - 2);
            try {
                int firstIdx = Math.max(0, scrollPx / ROW_H);
                int lastIdx = Math.min(rows.size() - 1, (scrollPx + listH) / ROW_H + 1);
                boolean inList = mouseX >= listX + 2 && mouseX <= listX + listW - 8
                        && mouseY >= listY + 2 && mouseY <= listY + listH - 2;
                int rowW = listW - 10;

                for (int i = firstIdx; i <= lastIdx; i++) {
                    TreeRow row = rows.get(i);
                    int ry = listY + 2 + i * ROW_H - scrollPx;
                    boolean hovered = inList && mouseY >= ry && mouseY < ry + ROW_H - 1;
                    switch (row.kind()) {
                        case ITEM -> drawItemRow(context, row, ry, rowW, hovered);
                        case WAREHOUSE -> drawWarehouseRow(context, row, ry, rowW, hovered);
                        case CHEST -> drawChestRow(context, row, ry, rowW, hovered, store);
                        case EMPTY_CHEST_HINT -> drawEmptyHintRow(context, ry, rowW);
                    }
                    if (i < rows.size() - 1) {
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
                int thumbH = Math.max(16, (int) ((long) trackH * listH / (rows.size() * ROW_H)));
                int thumbY = trackY + (int) ((long) (trackH - thumbH) * scrollPx / maxS);
                context.fill(trackX, thumbY, trackX + 3, thumbY + thumbH, VanillaStyle.scrollbarColor());
            }
        }

        int footerTop = panelY + panelH - FOOTER_H;
        VanillaStyle.separator(context, panelX + 6, panelX + panelW - 6, footerTop);
        String hint = "单击箱子坐标可穿墙透视高亮该箱子";
        int hintW = this.font.width(hint);
        if (hintW < panelW - 160) {
            VanillaStyle.drawText(context, this.font, hint,
                    panelX + (panelW - hintW) / 2, footerTop + 11, VanillaStyle.mutedTextColor());
        }

        super.extractRenderState(context, mouseX, mouseY, delta);
        ToastWidget.render(context, this.width, this.height);
    }

    private void drawItemRow(GuiGraphicsExtractor context, TreeRow row, int ry, int rowW, boolean hovered) {
        if (hovered) {
            context.fill(listX + 3, ry + 1, listX + 3 + rowW, ry + ROW_H - 2,
                    VanillaStyle.withAlpha(VanillaStyle.accentColor(), 0.14f));
        }
        boolean expanded = expandedItems.contains(row.key());
        VanillaStyle.drawSlotText(context, this.font, expanded ? "▼" : "▶",
                listX + 8, ry + 8, VanillaStyle.slotAccentColor());

        int textX = listX + 20;
        Item item = resolveIconItem(row.item().itemId());
        if (item != Items.AIR) {
            context.fakeItem(new ItemStack(item), listX + 18, ry + 4);
            textX = listX + 38;
        }

        String totalLabel = "共 " + formatCount(row.item().totalCount());
        int totalW = this.font.width(totalLabel);
        VanillaStyle.drawSlotText(context, this.font, totalLabel,
                listX + rowW - totalW - 4, ry + 8, VanillaStyle.slotAccentColor());

        int maxNameW = Math.max(60, rowW - (textX - listX) - totalW - 12);
        String sec = row.item().secondaryLabel();
        if (sec.isEmpty()) {
            VanillaStyle.drawSlotText(context, this.font,
                    trimToWidth(row.item().preferredName(), maxNameW),
                    textX, ry + 8, VanillaStyle.slotTextColor());
        } else {
            VanillaStyle.drawSlotText(context, this.font,
                    trimToWidth(row.item().preferredName(), maxNameW),
                    textX, ry + 3, VanillaStyle.slotTextColor());
            VanillaStyle.drawSlotText(context, this.font,
                    trimToWidth(sec, maxNameW),
                    textX, ry + 13, VanillaStyle.slotMutedTextColor());
        }
    }

    private void drawWarehouseRow(GuiGraphicsExtractor context, TreeRow row, int ry, int rowW, boolean hovered) {
        if (hovered) {
            context.fill(listX + 14, ry + 1, listX + 3 + rowW, ry + ROW_H - 2,
                    VanillaStyle.withAlpha(VanillaStyle.accentColor(), 0.12f));
        }
        boolean expanded = expandedWarehouses.contains(row.key());
        VanillaStyle.drawSlotText(context, this.font, expanded ? "▾" : "▸",
                listX + 20, ry + 8, VanillaStyle.slotMutedTextColor());

        int chestCount = row.warehouse().containers().size();
        String right = formatCount(row.warehouse().count()) + " · " + chestCount + "箱";
        int rw = this.font.width(right);
        VanillaStyle.drawSlotText(context, this.font, right,
                listX + rowW - rw - 4, ry + 8, VanillaStyle.slotMutedTextColor());

        int maxW = Math.max(60, rowW - 36 - rw - 10);
        VanillaStyle.drawSlotText(context, this.font,
                trimToWidth("仓库：" + row.warehouse().warehouseName(), maxW),
                listX + 32, ry + 8, VanillaStyle.slotTextColor());
    }

    private void drawChestRow(GuiGraphicsExtractor context, TreeRow row, int ry, int rowW,
                              boolean hovered, WarehouseHighlightStore store) {
        WarehouseSearchModels.ContainerLoc loc = row.chest();
        boolean highlighted = store.isHighlighted(loc.x(), loc.y(), loc.z());
        if (highlighted) {
            context.fill(listX + 26, ry + 1, listX + 3 + rowW, ry + ROW_H - 2,
                    VanillaStyle.withAlpha(VanillaStyle.accentColor(), hovered ? 0.30f : 0.20f));
            context.fill(listX + 26, ry + 1, listX + 29, ry + ROW_H - 2, VanillaStyle.slotAccentColor());
        } else if (hovered) {
            context.fill(listX + 26, ry + 1, listX + 3 + rowW, ry + ROW_H - 2,
                    VanillaStyle.withAlpha(VanillaStyle.accentColor(), 0.12f));
        }

        String action = highlighted ? "[透视中]" : "[高亮]";
        int actionW = this.font.width(action);
        VanillaStyle.drawSlotText(context, this.font, action,
                listX + rowW - actionW - 4, ry + 8,
                highlighted ? VanillaStyle.slotAccentColor() : VanillaStyle.slotMutedTextColor());

        String distText = "";
        if (this.minecraft != null && this.minecraft.player != null) {
            double dist = Math.sqrt(this.minecraft.player.distanceToSqr(
                    loc.x() + 0.5d, loc.y() + 0.5d, loc.z() + 0.5d));
            distText = String.format(" · %.0fm", dist);
        }
        String freshness = loc.freshnessLabel();
        String freshPart = freshness.isEmpty() ? "" : (" · " + freshness);
        String label = "箱子 (" + loc.coordText() + ")  ×" + formatCount(loc.count()) + distText + freshPart;
        int maxW = Math.max(60, rowW - 38 - actionW - 8);
        VanillaStyle.drawSlotText(context, this.font, trimToWidth(label, maxW),
                listX + 36, ry + 8, VanillaStyle.slotTextColor());
    }

    private void drawEmptyHintRow(GuiGraphicsExtractor context, int ry, int rowW) {
        VanillaStyle.drawSlotText(context, this.font,
                trimToWidth("该仓库暂无箱子坐标明细（需网站重新扫描容器）", Math.max(60, rowW - 40)),
                listX + 36, ry + 8, VanillaStyle.slotMutedTextColor());
    }

    private static Item resolveIconItem(String rawId) {
        if (rawId == null || rawId.isBlank()) {
            return Items.AIR;
        }
        Identifier id = Identifier.tryParse(rawId.contains(":") ? rawId : "minecraft:" + rawId);
        if (id == null) {
            return Items.AIR;
        }
        Item item = BuiltInRegistries.ITEM.getValue(id);
        return item == null ? Items.AIR : item;
    }

    private static String formatCount(int count) {
        if (count >= 10000) {
            return String.format("%.1fw", count / 10000.0);
        }
        return String.valueOf(count);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            double mx = event.x();
            double my = event.y();
            if (mx >= listX + 2 && mx <= listX + listW - 8 && my >= listY + 2 && my <= listY + listH - 2) {
                int idx = (int) ((my - (listY + 2) + scrollPx) / ROW_H);
                if (idx >= 0 && idx < rows.size()) {
                    handleRowClick(rows.get(idx));
                    return true;
                }
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    private void handleRowClick(TreeRow row) {
        switch (row.kind()) {
            case ITEM -> {
                if (!expandedItems.remove(row.key())) {
                    expandedItems.add(row.key());
                    // 展开时如果只有一个仓库，顺便自动展开它省一次点击
                    if (row.item().warehouses().size() == 1) {
                        expandedWarehouses.add(warehouseKey(row.item(), row.item().warehouses().get(0)));
                    }
                }
                rebuildRows();
            }
            case WAREHOUSE -> {
                if (!expandedWarehouses.remove(row.key())) {
                    expandedWarehouses.add(row.key());
                }
                rebuildRows();
            }
            case CHEST -> {
                WarehouseSearchModels.ContainerLoc loc = row.chest();
                boolean on = WarehouseHighlightStore.getInstance().toggle(
                        loc.x(), loc.y(), loc.z(),
                        row.item().preferredName(),
                        row.warehouse().warehouseName(),
                        loc.count());
                updateClearHighlightBtn();
                if (on) {
                    ToastWidget.showSuccess("已透视高亮箱子 (" + loc.coordText() + ")");
                } else {
                    ToastWidget.showInfo("已取消箱子高亮 (" + loc.coordText() + ")");
                }
            }
            case EMPTY_CHEST_HINT -> {
            }
        }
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
        if (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER) {
            triggerSearchNow();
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
