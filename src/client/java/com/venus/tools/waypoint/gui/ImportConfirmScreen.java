package com.venus.tools.waypoint.gui;

import com.venus.tools.ToolsClient;
import com.venus.tools.common.gui.VanillaStyle;
import com.venus.tools.waypoint.WaypointGroup;
import com.venus.tools.waypoint.WaypointIO;
import com.venus.tools.waypoint.WaypointManager;
import com.venus.tools.common.gui.component.ToastWidget;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * 导入确认界面
 */
public class ImportConfirmScreen extends Screen {

    private static final int PANEL_WIDTH = 280;
    private static final int PANEL_HEIGHT = 180;

    // 颜色
    private static final int PANEL_COLOR = VanillaStyle.PANEL_COLOR;
    private static final int HEADER_COLOR = VanillaStyle.PANEL_COLOR;
    private static final int TEXT_COLOR = VanillaStyle.TEXT_COLOR;
    private static final int ACCENT_COLOR = VanillaStyle.ACCENT_COLOR;
    private static final int SUCCESS_COLOR = VanillaStyle.SUCCESS_COLOR;
    private static final int WARNING_COLOR = VanillaStyle.ACCENT_COLOR;
    private static final int DANGER_COLOR = VanillaStyle.DANGER_COLOR;

    private final Screen parent;
    private final List<WaypointGroup> importGroups;
    private final int totalWaypoints;
    private int importMode = 0; // 0=追加, 1=替换

    public ImportConfirmScreen(Screen parent, List<WaypointGroup> importGroups) {
        super(Component.literal("确认导入"));
        this.parent = parent;
        this.importGroups = importGroups;
        this.totalWaypoints = importGroups.stream()
                .mapToInt(WaypointGroup::getWaypointCount)
                .sum();
    }

    @Override
    protected void init() {
        int centerX = this.width / 2;
        int centerY = this.height / 2;
        int panelX = centerX - PANEL_WIDTH / 2;
        int panelY = centerY - PANEL_HEIGHT / 2;

        int buttonY = panelY + PANEL_HEIGHT - 35;
        int buttonWidth = 80;

        // 追加模式按钮
        this.addRenderableWidget(Button.builder(
                Component.literal("追加导入"),
                button -> {
                    importMode = 0;
                    doImport();
                }
        ).bounds(centerX - buttonWidth - 10, buttonY, buttonWidth, 25).build());

        // 替换模式按钮
        this.addRenderableWidget(Button.builder(
                Component.literal("替换全部"),
                button -> {
                    importMode = 1;
                    doImport();
                }
        ).bounds(centerX + 10, buttonY, buttonWidth, 25).build());

        // 取消按钮
        this.addRenderableWidget(Button.builder(
                Component.literal("取消"),
                button -> onClose()
        ).bounds(centerX - 30, buttonY + 30, 60, 20).build());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        // 半透明背景
        context.fill(0, 0, this.width, this.height, 0x80000000);

        int centerX = this.width / 2;
        int centerY = this.height / 2;
        int panelX = centerX - PANEL_WIDTH / 2;
        int panelY = centerY - PANEL_HEIGHT / 2;

        // 面板背景
        VanillaStyle.panel(context, panelX, panelY, PANEL_WIDTH, PANEL_HEIGHT);

        // 头部
        VanillaStyle.bevel(context, panelX, panelY, PANEL_WIDTH, 25, HEADER_COLOR, false);
        drawCenteredText(context, "确认导入", centerX, panelY + 7, TEXT_COLOR);

        int contentY = panelY + 35;

        // 导入预览
        drawCenteredText(context, "检测到以下数据：", centerX, contentY, TEXT_COLOR);
        contentY += 25;

        // 统计信息
        drawCenteredText(context, "分组数量: " + importGroups.size(), centerX, contentY, SUCCESS_COLOR);
        contentY += 18;
        drawCenteredText(context, "路径点数量: " + totalWaypoints, centerX, contentY, SUCCESS_COLOR);
        contentY += 25;

        // 分组列表
        drawCenteredText(context, "分组列表:", centerX, contentY, WARNING_COLOR);
        contentY += 18;

        for (int i = 0; i < Math.min(importGroups.size(), 3); i++) {
            WaypointGroup group = importGroups.get(i);
            String text = "  " + group.getColor().getEmoji() + " " + group.getName() +
                    " (" + group.getWaypointCount() + "个)";
            drawCenteredText(context, text, centerX, contentY, TEXT_COLOR);
            contentY += 15;
        }

        if (importGroups.size() > 3) {
            drawCenteredText(context, "... 还有 " + (importGroups.size() - 3) + " 个分组",
                    centerX, contentY, VanillaStyle.MUTED_COLOR);
            contentY += 15;
        }

        contentY += 10;

        // 导入模式说明
        drawCenteredText(context, "追加导入: 保留现有数据，添加新路径点", centerX, contentY, VanillaStyle.MUTED_COLOR);
        contentY += 15;
        drawCenteredText(context, "替换全部: 清空现有数据，只保留导入的数据", centerX, contentY, DANGER_COLOR);

        // 渲染子组件
        super.extractRenderState(context, mouseX, mouseY, delta);

        // 全局 Toast 提示（保存/删除/校验失败的反馈）
        ToastWidget.render(context);
    }

    private void doImport() {
        WaypointManager manager = ToolsClient.getInstance().getWaypointManager();

        if (importMode == 1) {
            // 替换模式：清空现有数据
            manager.getGroups().clear();
        }

        // 导入数据
        int count = manager.importWaypoints(importGroups);

        ToastWidget.showSuccess("成功导入 " + count + " 个路径点");
        onClose();
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) {
            this.minecraft.gui.setScreen(parent);
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        return super.mouseClicked(event, doubleClick);
    }

    // 绘制工具
    private void drawCenteredText(GuiGraphicsExtractor context, String text, int centerX, int y, int color) {
        int textWidth = this.font.width(text);
        context.text(this.font, text, centerX - textWidth / 2, y, color, false);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
