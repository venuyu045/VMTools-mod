package com.venus.tools.waypoint.gui;

import com.venus.tools.ToolsClient;
import com.venus.tools.common.gui.VanillaStyle;
import com.venus.tools.common.gui.component.ThemedButton;
import com.venus.tools.common.gui.component.ToastWidget;
import com.venus.tools.waypoint.Waypoint;
import com.venus.tools.waypoint.WaypointGroup;
import com.venus.tools.waypoint.WaypointManager;
import com.venus.tools.waypoint.WaypointImportStrategy;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * 导入确认界面 —— MC 原版容器风格，并展示前几条分组与命令摘要防止误导入。
 */
public class ImportConfirmScreen extends Screen {

    private static final int PANEL_WIDTH = 316;
    private static final int PANEL_HEIGHT = 236;
    private static final int HEADER_HEIGHT = 24;
    private static final int PADDING = 12;

    private final Screen parent;
    private final String fileName;
    private final List<WaypointGroup> importGroups;
    private final int totalWaypoints;
    private int panelX;
    private int panelY;
    private int importMode = 0; // 0 = 追加，1 = 替换
    /** 重名分组 / 路径点策略（R9：跳过 / 覆盖 / 新建副本，可选）。 */
    private WaypointImportStrategy importStrategy = WaypointImportStrategy.SKIP;

    public ImportConfirmScreen(Screen parent, List<WaypointGroup> importGroups) {
        this(parent, "", importGroups);
    }

    public ImportConfirmScreen(Screen parent, String fileName, List<WaypointGroup> importGroups) {
        super(Component.literal("确认导入路径点"));
        this.parent = parent;
        this.fileName = fileName == null ? "" : fileName;
        this.importGroups = importGroups == null ? List.of() : importGroups.stream()
                .filter(java.util.Objects::nonNull)
                .toList();
        this.totalWaypoints = this.importGroups.stream()
                .mapToInt(WaypointGroup::getWaypointCount)
                .sum();
    }

    @Override
    protected void init() {
        int centerX = this.width / 2;
        this.panelX = Math.max(4, centerX - PANEL_WIDTH / 2);
        this.panelY = Math.max(4, (this.height - PANEL_HEIGHT) / 2);

        int buttonY = panelY + PANEL_HEIGHT - 30;
        int btnW = 84;
        int gap = 8;
        int startX = panelX + (PANEL_WIDTH - (btnW * 3 + gap * 2)) / 2;

        // 追加导入
        this.addRenderableWidget(ThemedButton.create(
                Component.literal("追加导入"),
                button -> {
                    importMode = 0;
                    doImport();
                },
                startX, buttonY, btnW, 20));

        // 替换全部（二次确认防止误点清空全部路径点）
        this.addRenderableWidget(ThemedButton.create(
                Component.literal("替换全部"),
                button -> {
                    if (this.minecraft != null) {
                        this.minecraft.gui.setScreen(new com.venus.tools.common.gui.ConfirmScreen(
                                this,
                                Component.literal("确认替换全部路径点"),
                                Component.literal("此操作将清空现有全部路径点并替换为导入文件，确定继续吗？"),
                                Component.literal("确认替换"),
                                () -> {
                                    importMode = 1;
                                    doImport();
                                },
                                () -> {}
                        ));
                    }
                },
                startX + btnW + gap, buttonY, btnW, 20).withDanger(true));

        // 取消
        this.addRenderableWidget(ThemedButton.create(
                Component.literal("取消"),
                button -> onClose(),
                startX + (btnW + gap) * 2, buttonY, btnW, 20));

        // 重名策略选择（点击循环切换）
        this.addRenderableWidget(ThemedButton.create(
                getStrategyText(),
                button -> {
                    importStrategy = importStrategy.next();
                    button.setMessage(getStrategyText());
                },
                panelX + PANEL_WIDTH / 2 - 100, panelY + PANEL_HEIGHT - 52, 200, 14));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        context.fill(0, 0, this.width, this.height, VanillaStyle.overlayColor());
        VanillaStyle.panel(context, panelX, panelY, PANEL_WIDTH, PANEL_HEIGHT);
        VanillaStyle.headerBanner(context, panelX, panelY, PANEL_WIDTH, HEADER_HEIGHT, 1.0f);

        int centerX = panelX + PANEL_WIDTH / 2;
        drawCenteredText(context, "确认导入路径点", centerX, panelY + 8, VanillaStyle.textColor());

        // 统计概览行
        String summary = (fileName.isEmpty() ? "" : fileName + " · ")
                + "共 " + importGroups.size() + " 个分组 / " + totalWaypoints + " 个路径点";
        drawCenteredText(context, trimToWidth(summary, PANEL_WIDTH - PADDING * 2),
                centerX, panelY + 32, VanillaStyle.successColor());

        // 原版凹槽预览框（列出分组及示例命令，确保命令内容透明可见）
        int boxX = panelX + PADDING;
        int boxY = panelY + 46;
        int boxW = PANEL_WIDTH - PADDING * 2;
        int boxH = 110;
        VanillaStyle.slot(context, boxX, boxY, boxW, boxH);

        context.enableScissor(boxX + 2, boxY + 2, boxX + boxW - 2, boxY + boxH - 2);
        int maxContentBottom = boxY + boxH - 16;
        int rowY = boxY + 6;
        int shownRows = 0;
        for (WaypointGroup group : importGroups) {
            if (rowY > maxContentBottom - 10) {
                break;
            }
            VanillaStyle.colorBadge(context, boxX + 6, rowY + 1, 7,
                    (group.getColor() != null ? group.getColor() : com.venus.tools.waypoint.WaypointColor.WHITE).getARGB(), 1.0f);
            String gText = trimToWidth(group.getName() + " (" + group.getWaypointCount() + ")", boxW - 24);
            VanillaStyle.drawText(context, this.font, gText, boxX + 17, rowY, VanillaStyle.textColor());
            rowY += 13;
            shownRows++;

            // 每个分组展示前 2 条命令，方便玩家核对来源文件安全性
            List<Waypoint> wps = group.getWaypoints();
            if (wps == null) {
                continue;
            }
            for (int wi = 0; wi < Math.min(2, wps.size()) && rowY <= maxContentBottom - 8; wi++) {
                Waypoint wp = wps.get(wi);
                if (wp == null) {
                    continue;
                }
                String sample = "  - " + wp.getName() + "  (" + wp.getDisplayCommand() + ")";
                VanillaStyle.drawText(context, this.font, trimToWidth(sample, boxW - 18),
                        boxX + 10, rowY, VanillaStyle.mutedTextColor());
                rowY += 11;
            }
        }
        if (importGroups.size() > shownRows) {
            String more = "... 另有 " + (importGroups.size() - shownRows) + " 个分组";
            VanillaStyle.drawText(context, this.font, more, boxX + 8, boxY + boxH - 12, VanillaStyle.mutedTextColor());
        }
        context.disableScissor();

        // 导入模式说明
        int hintY = boxY + boxH + 7;
        drawCenteredText(context, "追加导入：保留现有数据并追加新路径点", centerX, hintY, VanillaStyle.textColor());
        drawCenteredText(context, "替换全部：清空当前全部路径点后再导入", centerX, hintY + 12, VanillaStyle.dangerColor());

        // 底部分隔线
        VanillaStyle.separator(context, panelX + 6, panelX + PANEL_WIDTH - 6, panelY + PANEL_HEIGHT - 38);

        super.extractRenderState(context, mouseX, mouseY, delta);
        ToastWidget.render(context);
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
        String clipped = this.font.plainSubstrByWidth(text, limit);
        return clipped + ellipsis;
    }

    private void doImport() {
        WaypointManager manager = ToolsClient.getInstance().getWaypointManager();
        if (importMode == 1) {
            manager.getGroups().clear();
        }
        // 导入数据
        int count = manager.importWaypoints(importGroups, importStrategy);
        ToastWidget.showSuccess("成功导入 " + count + " 个路径点（" + importStrategy.getDisplayName() + "）");
        onClose();
    }

    private Component getStrategyText() {
        return Component.literal("重名策略: " + importStrategy.getDisplayName());
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) {
            this.minecraft.gui.setScreen(parent);
        }
    }

    private void drawCenteredText(GuiGraphicsExtractor context, String text, int centerX, int y, int color) {
        VanillaStyle.drawCenteredText(context, this.font, text, centerX, y, color);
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
