package com.venus.tools.common.gui;

import com.venus.tools.common.config.PingSettings;
import com.venus.tools.common.config.ToolsConfigModel;
import com.venus.tools.common.gui.component.ThemedButton;
import com.venus.tools.common.gui.component.ToastWidget;
import com.venus.tools.fashion.ping.core.ClientContext;
import com.venus.tools.fashion.ping.net.PingCodec;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * 单玩家标点屏蔽名单管理界面（#2）。
 *
 * <p>同时展示「当前在线玩家（一键屏蔽/解封）」与「已屏蔽历史/手工条目（支持按玩家名或 UUID=展示名添加）」，
 * 确认后回写给 {@link UnifiedConfigScreen} 的配置草稿列表。
 */
public final class MutedPlayersScreen extends Screen {

    private static final int PANEL_W = 420;
    private static final int PANEL_H = 300;
    private static final int HEADER_H = 24;
    private static final int PADDING = 10;
    private static final int ROW_H = 22;

    private final Screen parent;
    private final PingSettings workingSettings = new PingSettings();
    private final Consumer<List<String>> onConfirm;

    private int panelW = PANEL_W;
    private int panelH = PANEL_H;
    private int panelX;
    private int panelY;
    private int listX;
    private int listY;
    private int listW;
    private int listH;
    private int scroll;
    private EditBox addBox;
    private List<RowItem> rows = List.of();

    private sealed interface RowItem permits SectionHeader, OnlinePlayerRow, MutedEntryRow {
    }

    private record SectionHeader(String title) implements RowItem {
    }

    private record OnlinePlayerRow(UUID uuid, String name) implements RowItem {
    }

    private record MutedEntryRow(String key, String displayName) implements RowItem {
    }

    public MutedPlayersScreen(Screen parent, List<String> initialEncoded, Consumer<List<String>> onConfirm) {
        super(Component.literal("单玩家标点屏蔽名单"));
        this.parent = parent;
        this.workingSettings.setMutedPlayers(ToolsConfigModel.decodeMutedMap(initialEncoded));
        this.onConfirm = onConfirm;
    }

    @Override
    protected void init() {
        this.clearWidgets();
        this.panelW = Math.min(PANEL_W, Math.max(160, this.width - 12));
        this.panelH = Math.min(PANEL_H, Math.max(120, this.height - 12));
        this.panelX = Math.max(2, (this.width - panelW) / 2);
        this.panelY = Math.max(2, (this.height - panelH) / 2);

        this.listX = panelX + PADDING;
        this.listY = panelY + HEADER_H + 34;
        this.listW = panelW - PADDING * 2;
        this.listH = Math.max(24, panelH - HEADER_H - 72);

        // 顶部手工输入行
        int addBtnW = 68;
        int boxW = Math.max(60, listW - addBtnW - 4);
        String prevInput = addBox != null ? addBox.getValue() : "";
        this.addBox = new EditBox(this.font, listX, panelY + HEADER_H + 8, boxW, 20, Component.literal("输入玩家名"));
        this.addBox.setMaxLength(128);
        this.addBox.setHint(Component.literal("输入玩家名或 UUID=展示名…")
                .withStyle(s -> s.withColor(0xFF9E9E9E)));
        this.addBox.setValue(prevInput);
        this.addRenderableWidget(this.addBox);

        this.addRenderableWidget(ThemedButton.create(Component.literal("添加屏蔽"), b -> addFromInput(),
                listX + boxW + 4, panelY + HEADER_H + 8, addBtnW, 20).withAccented(true));

        this.rows = buildRows();
        int maxScroll = maxScroll();
        this.scroll = Math.max(0, Math.min(this.scroll, maxScroll));

        int visibleTop = listY + 3;
        int visibleBottom = listY + listH - 3;
        for (int i = 0; i < rows.size(); i++) {
            int ry = visibleTop + i * ROW_H - scroll;
            if (ry < visibleTop || ry + 18 > visibleBottom) {
                continue;
            }
            RowItem item = rows.get(i);
            if (item instanceof OnlinePlayerRow online) {
                boolean muted = workingSettings.isPlayerMuted(online.uuid(), online.name());
                Component btnLabel = Component.literal(muted ? "解封" : "屏蔽");
                this.addRenderableWidget(ThemedButton.create(btnLabel, b -> {
                    if (workingSettings.isPlayerMuted(online.uuid(), online.name())) {
                        if (online.uuid() != null) {
                            workingSettings.unmutePlayer(online.uuid().toString());
                        }
                        workingSettings.unmutePlayer(online.name());
                    } else {
                        workingSettings.mutePlayer(online.uuid(), online.name());
                    }
                    rebuildWidgets();
                }, listX + listW - 58, ry + 1, 48, 18).withAccented(muted));
            } else if (item instanceof MutedEntryRow mutedRow) {
                this.addRenderableWidget(ThemedButton.create(Component.literal("移除"), b -> {
                    workingSettings.unmutePlayer(mutedRow.key());
                    rebuildWidgets();
                }, listX + listW - 58, ry + 1, 48, 18));
            }
        }

        // 底部保存 / 取消
        int btnY = panelY + panelH - 28;
        int btnW = Math.min(90, (panelW - 28) / 2);
        this.addRenderableWidget(ThemedButton.create(Component.literal("确定"), b -> {
            if (onConfirm != null) {
                onConfirm.accept(ToolsConfigModel.encodeMutedMap(workingSettings.getMutedPlayers()));
            }
            onClose();
        }, panelX + panelW / 2 - btnW - 6, btnY, btnW, 20).withAccented(true));

        this.addRenderableWidget(ThemedButton.create(Component.literal("取消"), b -> onClose(),
                panelX + panelW / 2 + 6, btnY, btnW, 20));
    }

    private List<RowItem> buildRows() {
        List<RowItem> out = new ArrayList<>();
        List<OnlinePlayerRow> onlinePlayers = collectOnlinePlayers();
        if (!onlinePlayers.isEmpty()) {
            out.add(new SectionHeader("当前服务器在线玩家 (" + onlinePlayers.size() + ")"));
            out.addAll(onlinePlayers);
        }
        Map<String, String> mutedMap = workingSettings.getMutedPlayers();
        out.add(new SectionHeader("已屏蔽名单 (" + mutedMap.size() + ")"));
        for (Map.Entry<String, String> entry : mutedMap.entrySet()) {
            out.add(new MutedEntryRow(entry.getKey(), entry.getValue()));
        }
        return out;
    }

    private List<OnlinePlayerRow> collectOnlinePlayers() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) {
            return List.of();
        }
        ClientPacketListener connection = mc.getConnection();
        if (connection == null) {
            return List.of();
        }
        UUID self = ClientContext.selfUuid();
        List<OnlinePlayerRow> out = new ArrayList<>();
        for (PlayerInfo info : connection.getOnlinePlayers()) {
            if (info == null || info.getProfile() == null) {
                continue;
            }
            UUID uuid = info.getProfile().id();
            String name = info.getProfile().name();
            if (name == null || name.isBlank()) {
                continue;
            }
            if (self != null && self.equals(uuid)) {
                continue;
            }
            out.add(new OnlinePlayerRow(uuid, name));
        }
        out.sort(Comparator.comparing(OnlinePlayerRow::name, String.CASE_INSENSITIVE_ORDER));
        return out;
    }

    private void addFromInput() {
        if (addBox == null) {
            return;
        }
        String raw = addBox.getValue().trim();
        if (raw.isEmpty()) {
            ToastWidget.showWarning("请输入玩家名或 UUID=展示名");
            return;
        }
        int eq = raw.indexOf('=');
        if (eq > 0) {
            String keyPart = raw.substring(0, eq).trim();
            String namePart = raw.substring(eq + 1).trim();
            UUID parsedUuid = PingCodec.parseUuid(keyPart);
            if (parsedUuid != null) {
                workingSettings.mutePlayer(parsedUuid, namePart);
            } else {
                Map<String, String> map = workingSettings.getMutedPlayers();
                map.put(PingSettings.normalizeMuteKey(keyPart), namePart.isEmpty() ? keyPart : namePart);
                workingSettings.setMutedPlayers(map);
            }
        } else {
            UUID parsedUuid = PingCodec.parseUuid(raw);
            if (parsedUuid != null) {
                workingSettings.mutePlayer(parsedUuid, raw);
            } else {
                OnlinePlayerRow matchedOnline = findOnlineByName(raw);
                if (matchedOnline != null) {
                    workingSettings.mutePlayer(matchedOnline.uuid(), matchedOnline.name());
                } else {
                    workingSettings.mutePlayer(null, raw);
                }
            }
        }
        addBox.setValue("");
        rebuildWidgets();
    }

    private OnlinePlayerRow findOnlineByName(String name) {
        for (OnlinePlayerRow row : collectOnlinePlayers()) {
            if (row.name().equalsIgnoreCase(name)) {
                return row;
            }
        }
        return null;
    }

    private int maxScroll() {
        return Math.max(0, rows.size() * ROW_H - (listH - 6));
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (super.mouseScrolled(mouseX, mouseY, scrollX, scrollY)) {
            return true;
        }
        int max = maxScroll();
        if (max <= 0 || mouseX < listX || mouseX > listX + listW || mouseY < listY || mouseY > listY + listH) {
            return false;
        }
        int step = scrollY == 0 ? 0 : (int) Math.copySign(Math.max(1, Math.round(Math.abs(scrollY))), scrollY) * ROW_H;
        int next = Math.max(0, Math.min(max, scroll - step));
        if (next != scroll) {
            scroll = next;
            rebuildWidgets();
            return true;
        }
        return false;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.isEscape()) {
            onClose();
            return true;
        }
        if (addBox != null && addBox.isFocused()
                && (event.key() == com.mojang.blaze3d.platform.InputConstants.KEY_RETURN
                    || event.key() == com.mojang.blaze3d.platform.InputConstants.KEY_NUMPADENTER)) {
            addFromInput();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        context.fill(0, 0, this.width, this.height, VanillaStyle.overlayColor());
        NineSliceRenderer.drawPanel(context, panelX, panelY, panelW, panelH, 1.0f);
        NineSliceRenderer.drawHeader(context, panelX, panelY, panelW, HEADER_H, 1.0f);
        VanillaStyle.drawCenteredText(context, this.font, "单玩家标点屏蔽名单", panelX + panelW / 2,
                panelY + (HEADER_H - this.font.lineHeight) / 2, VanillaStyle.textColor());

        NineSliceRenderer.drawSlot(context, listX, listY, listW, listH, 1.0f);
        context.enableScissor(listX + 2, listY + 2, listX + listW - 2, listY + listH - 2);
        try {
            int visibleTop = listY + 3;
            int visibleBottom = listY + listH - 3;
            boolean inViewport = mouseX >= listX + 4 && mouseX <= listX + listW - 64
                    && mouseY >= visibleTop && mouseY <= visibleBottom;
            for (int i = 0; i < rows.size(); i++) {
                int ry = visibleTop + i * ROW_H - scroll;
                if (ry + ROW_H < listY || ry > listY + listH) {
                    continue;
                }
                RowItem item = rows.get(i);
                if (item instanceof SectionHeader header) {
                    VanillaStyle.drawText(context, this.font, header.title(), listX + 6, ry + 6,
                            VanillaStyle.accentColor());
                } else if (item instanceof OnlinePlayerRow online) {
                    boolean muted = workingSettings.isPlayerMuted(online.uuid(), online.name());
                    boolean hovered = inViewport && mouseY >= ry && mouseY <= ry + 20;
                    VanillaStyle.listRow(context, listX + 2, ry, listW - 64, 20, hovered, false,
                            muted ? VanillaStyle.dangerColor() : 0);
                    String label = muted ? "[已屏蔽] " + online.name() : "[在线] " + online.name();
                    VanillaStyle.drawText(context, this.font, trimText(label, listW - 76),
                            listX + 8, ry + 6, muted ? VanillaStyle.mutedTextColor() : VanillaStyle.textColor());
                } else if (item instanceof MutedEntryRow mutedRow) {
                    boolean hovered = inViewport && mouseY >= ry && mouseY <= ry + 20;
                    VanillaStyle.listRow(context, listX + 2, ry, listW - 64, 20, hovered, false,
                            VanillaStyle.dangerColor());
                    String label = mutedRow.displayName();
                    if (!mutedRow.key().equalsIgnoreCase(mutedRow.displayName())) {
                        String shortKey = mutedRow.key().length() > 13
                                ? mutedRow.key().substring(0, 8) + "…"
                                : mutedRow.key();
                        label = mutedRow.displayName() + " (" + shortKey + ")";
                    }
                    VanillaStyle.drawText(context, this.font, trimText(label, listW - 76),
                            listX + 8, ry + 6, VanillaStyle.textColor());
                }
            }
        } finally {
            context.disableScissor();
        }

        super.extractRenderState(context, mouseX, mouseY, delta);
        ToastWidget.render(context);
    }

    private String trimText(String text, int maxW) {
        if (text == null || this.font.width(text) <= maxW) {
            return text == null ? "" : text;
        }
        String ell = "...";
        int ellW = this.font.width(ell);
        if (maxW <= ellW) {
            return this.font.plainSubstrByWidth(text, maxW);
        }
        return this.font.plainSubstrByWidth(text, maxW - ellW) + ell;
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
}
