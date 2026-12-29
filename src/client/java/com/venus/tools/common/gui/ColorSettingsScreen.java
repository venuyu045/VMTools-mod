package com.venus.tools.common.gui;

import com.venus.tools.ToolsClient;
import com.venus.tools.common.config.ColorSettings;
import com.venus.tools.common.config.ColorValue;
import com.venus.tools.common.config.ToolsConfig;
import com.venus.tools.common.gui.component.ThemedButton;
import com.venus.tools.fashion.ping.core.PingKind;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * R11 颜色设置（v5.13.1 主题适配版）。
 *
 * <p>只列最常用的一批颜色键：输入 {@code #RRGGBB} / {@code #AARRGGBB}（留空 = 默认色），
 * 修改即调用 {@link ColorSettings#refreshCache()} 让 volatile int 缓存即时生效。
 * 其余颜色键在 config.json 的 {@code colors} 块里编辑（完整清单见
 * {@link ColorSettings#SYNC_KEYS} / docs/COLOR_SETTINGS_INVENTORY.md）。
 *
 * <p>外观完全走 v5.13.1 的 {@link ThemePalette}/{@link ThemedButton}：
 * 7 套主题（含橡木 OAK_WOOD）都会自动应用对应底色、描边与字色，橡木风下正文用无阴影绘制。
 */
public final class ColorSettingsScreen extends Screen {

    private static final int PANEL_W = 340;
    private static final int ROW_H = 20;
    private static final int HEADER_H = 26;

    private final Screen parent;
    private final ToolsConfig config;
    private final List<FieldRow> rows = new ArrayList<>();
    private final List<EditBox> boxes = new ArrayList<>();

    private int panelX;
    private int panelY;
    private int panelH;

    /** 一行可编辑的颜色键：显示名、JSON key 提示、读写函数、默认 ARGB（null = 无默认色显示）。 */
    private record FieldRow(String label, String hint, Supplier<String> get, Consumer<String> set, Integer defaultArgb) {
    }

    public ColorSettingsScreen(Screen parent) {
        super(Component.literal("颜色设置（R11）"));
        this.parent = parent;
        this.config = ToolsClient.getInstance() == null
                ? new ToolsConfig() : ToolsClient.getInstance().getConfig();
        buildRows();
    }

    /** UnifiedConfigScreen 的统一入口：只加一个按钮即可打开（见 docs/INTEGRATION_MOD_B.md）。 */
    public static void open(Screen parent) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft != null) {
            minecraft.gui.setScreen(new ColorSettingsScreen(parent));
        }
    }

    private void buildRows() {
        ColorSettings c = config.getColors();
        rows.add(new FieldRow("标点总色回退", "colors.ping.default",
                () -> c.getPing().defaultColor, v -> c.getPing().defaultColor = v, null));
        rows.add(new FieldRow("标点·危险类型色", "colors.ping.kind.danger",
                () -> c.getPing().kind.danger, v -> c.getPing().kind.danger = v, PingKind.DANGER.color()));
        rows.add(new FieldRow("标点·文字颜色", "colors.ping.marker.text",
                () -> c.getPing().marker.text, v -> c.getPing().marker.text = v,
                ColorSettings.DEFAULT_PING_MARKER_TEXT));
        rows.add(new FieldRow("标点·文字底衬", "colors.ping.marker.backdrop",
                () -> c.getPing().marker.backdrop, v -> c.getPing().marker.backdrop = v,
                ColorSettings.DEFAULT_PING_MARKER_BACKDROP));
        rows.add(new FieldRow("标点·玩家名", "colors.ping.marker.name",
                () -> c.getPing().marker.name, v -> c.getPing().marker.name = v,
                ColorSettings.DEFAULT_PING_MARKER_NAME));
        rows.add(new FieldRow("边缘箭头·文字", "colors.ping.edge.text",
                () -> c.getPing().edge.text, v -> c.getPing().edge.text = v,
                ColorSettings.DEFAULT_PING_EDGE_TEXT));
        rows.add(new FieldRow("边缘箭头·文字底衬", "colors.ping.edge.backdrop",
                () -> c.getPing().edge.backdrop, v -> c.getPing().edge.backdrop = v,
                ColorSettings.DEFAULT_PING_EDGE_BACKDROP));
        rows.add(new FieldRow("状态角标·待认证", "colors.ping.status.pending",
                () -> c.getPing().status.pending, v -> c.getPing().status.pending = v,
                ColorSettings.DEFAULT_PING_STATUS_PENDING));
        rows.add(new FieldRow("方块透视·轮廓线", "colors.worldHighlight.line",
                () -> c.getWorldHighlight().line, v -> c.getWorldHighlight().line = v, null));
        rows.add(new FieldRow("掉落物透视色", "technical.droppedItemColorHex",
                () -> config.getTechnical().getDroppedItemColorHex(),
                v -> config.getTechnical().setDroppedItemColorHex(v), null));
        rows.add(new FieldRow("船透视色", "technical.boatColorHex",
                () -> config.getTechnical().getBoatColorHex(),
                v -> config.getTechnical().setBoatColorHex(v), null));
        rows.add(new FieldRow("矿车透视色", "technical.minecartColorHex",
                () -> config.getTechnical().getMinecartColorHex(),
                v -> config.getTechnical().setMinecartColorHex(v), null));
        rows.add(new FieldRow("路径点·红色", "colors.waypoint.red",
                () -> c.getWaypoint().red, v -> c.getWaypoint().red = v, null));
    }

    @Override
    protected void init() {
        this.panelH = HEADER_H + 8 + rows.size() * ROW_H + 34;
        this.panelX = Math.max(4, (this.width - PANEL_W) / 2);
        this.panelY = Math.max(2, (this.height - panelH) / 2);
        this.boxes.clear();

        int fieldX = panelX + 116;
        int fieldW = PANEL_W - 124;
        int y = panelY + HEADER_H + 4;
        for (FieldRow row : rows) {
            EditBox box = new EditBox(this.font, fieldX, y, fieldW, 16, Component.literal(row.label()));
            String current = row.get().get();
            box.setValue(current == null ? "" : current);
            box.setHint(Component.literal(row.hint()));
            box.setResponder(text -> {
                row.set().accept(text == null || text.isBlank() ? null : text.trim());
                config.getColors().refreshCache();
            });
            this.addRenderableWidget(box);
            this.boxes.add(box);
            y += ROW_H;
        }

        int footerY = panelY + this.panelH - 24;
        this.addRenderableWidget(ThemedButton.create(Component.literal("恢复全部默认色"), b -> {
            config.getColors().resetAllOverrides();
            config.getTechnical().setDroppedItemColorHex(null);
            config.getTechnical().setBoatColorHex(null);
            config.getTechnical().setMinecartColorHex(null);
            for (int i = 0; i < rows.size(); i++) {
                String v = rows.get(i).get().get();
                boxes.get(i).setValue(v == null ? "" : v);
            }
        }, panelX + 10, footerY, 100, 20));
        this.addRenderableWidget(ThemedButton.create(Component.literal("完成"), b -> this.onClose(),
                panelX + PANEL_W - 70, footerY, 60, 20).withAccented(true));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        ThemePalette p = VanillaStyle.palette();
        context.fill(0, 0, this.width, this.height, VanillaStyle.overlayColor());
        VanillaStyle.panel(context, panelX, panelY, PANEL_W, panelH, 1.0f);
        VanillaStyle.drawText(context, this.font,
                "颜色设置（#RRGGBB / #AARRGGBB，留空=默认色）",
                panelX + 10, panelY + 8, p.textPrimary());

        int y = panelY + HEADER_H + 4;
        for (FieldRow row : rows) {
            VanillaStyle.drawText(context, this.font, row.label(), panelX + 8, y + 4, p.textPrimary());
            if (row.defaultArgb() != null) {
                VanillaStyle.drawText(context, this.font, "默认 " + ColorValue.toHex(row.defaultArgb()),
                        panelX + 8, y + 13, p.textMuted());
            }
            y += ROW_H;
        }
        VanillaStyle.drawText(context, this.font,
                "其余颜色键：config.json 的 colors 块 / ColorSettings.SYNC_KEYS",
                panelX + 10, panelY + panelH - 34, p.textMuted());
        super.extractRenderState(context, mouseX, mouseY, delta);
    }

    @Override
    public void onClose() {
        config.save();
        if (this.minecraft != null) {
            this.minecraft.gui.setScreen(parent);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
