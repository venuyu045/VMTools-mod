package com.venus.tools.markzone.gui;

import com.venus.tools.common.gui.NineSliceRenderer;
import com.venus.tools.common.gui.OakThemeRenderer;
import com.venus.tools.common.gui.ThemePalette;
import com.venus.tools.common.gui.VanillaStyle;
import com.venus.tools.common.gui.component.ThemedButton;
import com.venus.tools.common.gui.component.ToastWidget;
import com.venus.tools.fashion.ping.core.PingRaycast;
import com.venus.tools.markzone.CoopRoomApi;
import com.venus.tools.markzone.CoopRoomModels;
import com.venus.tools.markzone.CoopRoomService;
import com.venus.tools.markzone.MarkZone;
import com.venus.tools.markzone.MarkZoneCoords;
import com.venus.tools.markzone.MarkZoneRenderer;
import com.venus.tools.markzone.MarkZoneRuntime;
import com.venus.tools.markzone.MarkZoneScopeMode;
import com.venus.tools.markzone.MarkZoneStore;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.sdl.SDLMisc;

import java.net.URI;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * 「标记区」主界面（页首两个清晰 Tab：单机 / 合作）。
 *
 * <p>单机 Tab：区域列表、新建/编辑（名称、维度、RADIUS/BOX、pos1/pos2/radius、颜色）、
 * 启用/停用、清空已完成、删除。
 *
 * <p>合作 Tab：未绑定提示 +「去绑定」按钮；创建房（名+密码）；roomId+密码加入；
 * 已加入房间切换 / 退出；房主管理（改密 / 踢人 / 解散）；成员列表；本房所有成员标记区
 * （标明归属人，仅自己那条可编辑/删除）；进度增量刷新与勾选操作。
 *
 * <p>主题：全部颜色/面板走 v5.13.1 的 {@link ThemePalette} / {@link OakThemeRenderer} /
 * {@link VanillaStyle} / {@link ThemedButton}，7 套主题（含橡木）自动适配。
 */
public final class MarkZoneScreen extends Screen {

    private static final int PAD = 10;
    private static final int HEADER_H = 26;
    private static final int TAB_H = 20;
    private static final int ROW_H = 22;
    private static final int PAGE_SIZE = 4;

    private final Screen parent;
    private final MarkZoneStore store;
    private final CoopRoomService coop;

    private int tab = 0; // 0 = 单机, 1 = 合作

    // 单机 tab 状态
    private int singlePage = 0;
    private String selectedSingleId = "";

    // 合作 tab 状态
    private int coopZonePage = 0;
    private String selectedCoopZoneId = "";
    private int roomPage = 0;
    private boolean roomsAutoRequested = false;
    private String coopMessage = "";

    private EditBox roomNameBox;
    private EditBox roomPasswordBox;
    private EditBox joinRoomIdBox;
    private EditBox joinPasswordBox;
    private String roomNameDraft = "";
    private String roomPasswordDraft = "";
    private String joinRoomIdDraft = "";
    private String joinPasswordDraft = "";

    // 几何
    private int panelX;
    private int panelY;
    private int panelW;
    private int panelH;
    private int contentX;
    private int contentW;
    private int bodyTop;

    public MarkZoneScreen(Screen parent) {
        super(Component.literal("标记区"));
        this.parent = parent;
        this.store = MarkZoneRuntime.singleStore();
        this.coop = MarkZoneRuntime.coop();
    }

    /** 打开主界面（快捷键动作用）。 */
    public static void open(Screen parent) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null) {
            mc.gui.setScreen(new MarkZoneScreen(parent));
        }
    }

    @Override
    protected void init() {
        this.clearWidgets();
        this.panelW = Math.min(560, Math.max(360, this.width - 16));
        this.panelH = Math.min(480, Math.max(320, this.height - 16));
        this.panelX = Math.max(4, (this.width - panelW) / 2);
        this.panelY = Math.max(4, (this.height - panelH) / 2);
        this.contentX = panelX + PAD;
        this.contentW = panelW - PAD * 2;

        int tabY = panelY + HEADER_H + 2;
        this.addRenderableWidget(ThemedButton.create(Component.literal("单机"), b -> {
            tab = 0;
            rebuildWidgets();
        }, contentX, tabY, 84, TAB_H).withTabStyle(true).withAccented(tab == 0));
        this.addRenderableWidget(ThemedButton.create(Component.literal("合作"), b -> {
            tab = 1;
            rebuildWidgets();
        }, contentX + 88, tabY, 84, TAB_H).withTabStyle(true).withAccented(tab == 1));

        this.bodyTop = tabY + TAB_H + 6;

        // 底部「关闭」
        this.addRenderableWidget(ThemedButton.create(Component.literal("关闭"), b -> onClose(),
                panelX + panelW - PAD - 56, panelY + panelH - 24, 56, 18));

        if (tab == 0) {
            initSingleTab();
        } else {
            initCoopTab();
        }
    }

    // ==================== 单机 Tab ====================

    private void initSingleTab() {
        List<MarkZone> zones = store.getZones();
        int totalPages = maxPage(zones.size());

        int y = bodyTop;
        this.addRenderableWidget(ThemedButton.create(Component.literal("＋ 新建标记区"), b -> {
            if (this.minecraft != null) {
                this.minecraft.gui.setScreen(new MarkZoneZoneEditScreen(this, store, null));
            }
        }, contentX, y, 90, 18).withAccented(true));

        this.addRenderableWidget(ThemedButton.create(Component.literal(
                        MarkZoneRenderer.isShowCompletedMarkers() ? "隐藏已完成点" : "显示已完成点"), b -> {
            MarkZoneRenderer.setShowCompletedMarkers(!MarkZoneRenderer.isShowCompletedMarkers());
            rebuildWidgets();
        }, contentX + contentW - 150, y, 82, 18));

        this.addRenderableWidget(ThemedButton.create(Component.literal("◀"), b -> {
            singlePage = (singlePage + totalPages - 1) % totalPages;
            rebuildWidgets();
        }, contentX + contentW - 60, y, 24, 18));
        this.addRenderableWidget(ThemedButton.create(Component.literal("▶"), b -> {
            singlePage = (singlePage + 1) % totalPages;
            rebuildWidgets();
        }, contentX + contentW - 32, y, 30, 18));

        if (singlePage >= totalPages) {
            singlePage = totalPages - 1;
        }
        if (singlePage < 0) {
            singlePage = 0;
        }

        // 选中修正：默认选第一个
        boolean found = false;
        for (MarkZone zone : zones) {
            if (zone.getId().equals(selectedSingleId)) {
                found = true;
                break;
            }
        }
        if (!found && !zones.isEmpty()) {
            selectedSingleId = zones.get(0).getId();
        }

        int rowStart = bodyTop + 24;
        int shown = 0;
        for (int i = 0; i < PAGE_SIZE; i++) {
            int index = singlePage * PAGE_SIZE + i;
            if (index >= zones.size()) {
                break;
            }
            MarkZone zone = zones.get(index);
            int rowY = rowStart + i * ROW_H;
            String label = (zone.isEnabled() ? "● " : "○ ") + zone.getName()
                    + "  [" + shortDim(zone.getDimension()) + " " + zone.getScopeMode().displayName()
                    + "]  完成 " + store.completedCount(zone.getId());
            this.addRenderableWidget(ThemedButton.create(Component.literal(label), b -> {
                selectedSingleId = zone.getId();
                rebuildWidgets();
            }, contentX, rowY, contentW - 90, 18)
                    .withSwatch(zone.getColor(), zone.getColor())
                    .withAccented(zone.getId().equals(selectedSingleId)));

            this.addRenderableWidget(ThemedButton.create(
                    Component.literal(zone.isEnabled() ? "停用" : "启用"), b -> {
                        store.setZoneEnabled(zone.getId(), !zone.isEnabled());
                        ToastWidget.showSuccess(zone.isEnabled() ? "已停用" : "已启用");
                        rebuildWidgets();
                    }, contentX + contentW - 86, rowY, 42, 18).withToggleState(zone.isEnabled()));

            this.addRenderableWidget(ThemedButton.create(Component.literal("编辑"), b -> {
                if (this.minecraft != null) {
                    this.minecraft.gui.setScreen(new MarkZoneZoneEditScreen(this, store, zone));
                }
            }, contentX + contentW - 42, rowY, 41, 18));
            shown++;
        }

        // 选中区的操作：清空已完成 / 删除
        MarkZone selected = null;
        for (MarkZone zone : zones) {
            if (zone.getId().equals(selectedSingleId)) {
                selected = zone;
                break;
            }
        }
        int detailY = rowStart + PAGE_SIZE * ROW_H + 2;
        if (selected != null) {
            final String selId = selected.getId();
            int count = store.completedCount(selId);
            this.addRenderableWidget(ThemedButton.create(
                    Component.literal("清空已完成 (" + count + ")"), b -> {
                        int cleared = store.clearCompleted(selId);
                        ToastWidget.showSuccess("已清空 " + cleared + " 条已完成坐标");
                        rebuildWidgets();
                    }, contentX, detailY, 104, 18).withAccented(count > 0));
            this.addRenderableWidget(ThemedButton.create(Component.literal("删除标记区"), b -> {
                if (store.deleteZone(selId)) {
                    ToastWidget.showSuccess("已删除标记区");
                    selectedSingleId = "";
                }
                rebuildWidgets();
            }, contentX + 108, detailY, 84, 18).withDanger(true));
        }
    }

    // ==================== 合作 Tab ====================

    private void initCoopTab() {
        if (coop.accountLinkState() == CoopRoomService.AccountLinkState.NOT_LINKED) {
            // 未绑定：明确提示 +「去绑定」（URL 从 apiBaseUrl 动态推导）
            this.addRenderableWidget(ThemedButton.create(Component.literal("去绑定"), b -> openBindUrl(),
                    contentX + contentW - 70, bodyTop, 70, 18).withAccented(true));
            this.addRenderableWidget(ThemedButton.create(Component.literal("重新检测"), b -> {
                runFuture(coop.refreshRooms(), "已重新检测绑定状态");
            }, contentX + contentW - 146, bodyTop, 70, 18));
            return;
        }

        int y = bodyTop;

        // 创建房间：房间名 + 密码 + 创建
        this.roomNameBox = new EditBox(this.font, contentX, y, 116, 16, Component.literal("房间名"));
        this.roomNameBox.setMaxLength(32);
        this.roomNameBox.setValue(roomNameDraft);
        this.roomNameBox.setResponder(v -> roomNameDraft = v == null ? "" : v);
        this.addRenderableWidget(this.roomNameBox);
        this.roomPasswordBox = new EditBox(this.font, contentX + 120, y, 96, 16, Component.literal("密码"));
        this.roomPasswordBox.setMaxLength(64);
        this.roomPasswordBox.setValue(roomPasswordDraft);
        this.roomPasswordBox.setResponder(v -> roomPasswordDraft = v == null ? "" : v);
        this.addRenderableWidget(this.roomPasswordBox);
        this.addRenderableWidget(ThemedButton.create(Component.literal("创建房间"), b -> {
            String name = roomNameDraft == null ? "" : roomNameDraft.trim();
            if (name.isEmpty()) {
                coopMessage = "请先填房间名";
                rebuildWidgets();
                return;
            }
            CompletableFuture<CoopRoomModels.CoopRoomSummary> f = coop.createRoom(name, roomPasswordDraft);
            f.whenComplete((summary, throwable) -> {
                Minecraft mc = Minecraft.getInstance();
                if (mc == null) {
                    return;
                }
                mc.execute(() -> {
                    if (throwable != null) {
                        coopMessage = CoopRoomApi.describeError(throwable);
                        rebuildWidgets();
                    } else if (summary != null) {
                        coopMessage = "已创建房间，正在进入…";
                        roomNameDraft = "";
                        roomPasswordDraft = "";
                        runFuture(coop.switchToRoom(summary.getRoomId()), "已进入房间 " + summary.getName());
                    }
                });
            });
        }, contentX + 220, y, 70, 16).withAccented(true));

        // 加入房间：roomId + 密码 + 加入
        this.joinRoomIdBox = new EditBox(this.font, contentX, y + 20, 116, 16, Component.literal("roomId"));
        this.joinRoomIdBox.setMaxLength(64);
        this.joinRoomIdBox.setValue(joinRoomIdDraft);
        this.joinRoomIdBox.setResponder(v -> joinRoomIdDraft = v == null ? "" : v);
        this.addRenderableWidget(this.joinRoomIdBox);
        this.joinPasswordBox = new EditBox(this.font, contentX + 120, y + 20, 96, 16, Component.literal("密码"));
        this.joinPasswordBox.setMaxLength(64);
        this.joinPasswordBox.setValue(joinPasswordDraft);
        this.joinPasswordBox.setResponder(v -> joinPasswordDraft = v == null ? "" : v);
        this.addRenderableWidget(this.joinPasswordBox);
        this.addRenderableWidget(ThemedButton.create(Component.literal("加入房间"), b -> {
            String roomId = joinRoomIdDraft == null ? "" : joinRoomIdDraft.trim();
            if (roomId.isEmpty()) {
                coopMessage = "请先填 roomId";
                rebuildWidgets();
                return;
            }
            CompletableFuture<CoopRoomModels.CoopRoomJoinResult> f = coop.joinRoom(roomId, joinPasswordDraft);
            f.whenComplete((joined, throwable) -> {
                Minecraft mc = Minecraft.getInstance();
                if (mc == null) {
                    return;
                }
                mc.execute(() -> {
                    if (throwable != null) {
                        coopMessage = CoopRoomApi.describeError(throwable);
                        rebuildWidgets();
                    } else if (joined != null) {
                        coopMessage = joined.isAlreadyMember() ? "你已是成员，正在进入…" : "已加入，正在进入…";
                        joinPasswordDraft = "";
                        runFuture(coop.switchToRoom(joined.getRoomId()), "已进入房间 " + joined.getName());
                    }
                });
            });
        }, contentX + 220, y + 20, 70, 16).withAccented(true));

        if (coop.activeRoom() == null) {
            initCoopRoomList(y + 46);
        } else {
            initCoopActiveRoom(y + 46);
        }

        if (!roomsAutoRequested) {
            roomsAutoRequested = true;
            runFuture(coop.refreshRooms(), null);
        }
    }

    /** 还没进房间：已加入房间列表（切换）。 */
    private void initCoopRoomList(int top) {
        List<CoopRoomModels.CoopRoomSummary> list = coop.rooms();
        int totalPages = Math.max(1, (list.size() + 2) / 3);
        if (roomPage >= totalPages) {
            roomPage = totalPages - 1;
        }
        if (roomPage < 0) {
            roomPage = 0;
        }
        this.addRenderableWidget(ThemedButton.create(Component.literal("刷新房间列表"), b -> {
            runFuture(coop.refreshRooms(), "已刷新房间列表");
        }, contentX, top, 88, 18));

        int y = top + 22;
        for (int i = 0; i < 3; i++) {
            int index = roomPage * 3 + i;
            if (index >= list.size()) {
                break;
            }
            CoopRoomModels.CoopRoomSummary room = list.get(index);
            this.addRenderableWidget(ThemedButton.create(Component.literal(
                            "进入：" + room.getName() + " (" + room.getRoomId() + ") · " + room.getRole()),
                    b -> runFuture(coop.switchToRoom(room.getRoomId()), "已进入 " + room.getName()),
                    contentX, y + i * ROW_H, contentW - 60, 18).withAccented(false));
        }
        if (list.size() > 3) {
            this.addRenderableWidget(ThemedButton.create(Component.literal("◀"), b -> {
                roomPage = (roomPage + totalPages - 1) % totalPages;
                rebuildWidgets();
            }, contentX + contentW - 56, top, 24, 18));
            this.addRenderableWidget(ThemedButton.create(Component.literal("▶"), b -> {
                roomPage = (roomPage + 1) % totalPages;
                rebuildWidgets();
            }, contentX + contentW - 30, top, 28, 18));
        }
    }

    /** 已进入房间：房间操作、成员、本房所有成员标记区、进度与勾选。 */
    private void initCoopActiveRoom(int top) {
        CoopRoomModels.CoopRoomSummary room = coop.activeRoom();
        if (room == null) {
            return;
        }
        String roomId = room.getRoomId();
        boolean owner = room.isOwner();

        int y = top;
        this.addRenderableWidget(ThemedButton.create(Component.literal("刷新进度"), b ->
                runFuture(coop.refreshAll(), "已刷新房间进度"), contentX, y, 60, 18).withAccented(true));
        this.addRenderableWidget(ThemedButton.create(Component.literal("刷新成员"), b ->
                runFuture(coop.refreshMembers(), "已刷新成员"), contentX + 64, y, 60, 18));
        this.addRenderableWidget(ThemedButton.create(Component.literal("退出房间"), b ->
                runFuture(coop.leaveRoom(roomId), "已退出房间"), contentX + 128, y, 60, 18).withDanger(true));
        if (owner) {
            this.addRenderableWidget(ThemedButton.create(Component.literal("改密"), b -> {
                if (this.minecraft != null) {
                    this.minecraft.gui.setScreen(new MarkZoneTextPromptScreen(this, "修改房间密码",
                            "输入新密码（4~64 位）", "", 64, pwd -> {
                                runFuture(coop.changePassword(roomId, pwd), "已修改房间密码");
                            }));
                }
            }, contentX + 192, y, 44, 18));
            this.addRenderableWidget(ThemedButton.create(Component.literal("解散房间"), b ->
                    runFuture(coop.deleteRoom(roomId), "已解散房间"), contentX + 240, y, 62, 18).withDanger(true));
        }
        y += 22;

        // 成员列表 + 房主踢人（跳过房主自己）
        List<CoopRoomModels.CoopRoomMember> members = coop.members();
        int kickShown = 0;
        for (CoopRoomModels.CoopRoomMember member : members) {
            if (member.getUserId().equals(room.getOwnerUserId())) {
                continue;
            }
            if (kickShown >= 3) {
                break;
            }
            final String uid = member.getUserId();
            this.addRenderableWidget(ThemedButton.create(
                    Component.literal("踢出 " + shortId(uid)), b ->
                            runFuture(coop.kickMember(roomId, uid), "已踢出成员"), 
                    contentX + kickShown * 128, y, 120, 18).withDanger(true));
            kickShown++;
        }
        if (kickShown > 0) {
            y += 22;
        }

        // 本房所有成员标记区（标归属人；仅自己那条可编辑/删除）
        List<CoopRoomModels.CoopZone> zones = coop.state().zones();
        int totalPages = Math.max(1, (zones.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        if (coopZonePage >= totalPages) {
            coopZonePage = totalPages - 1;
        }
        if (coopZonePage < 0) {
            coopZonePage = 0;
        }

        boolean selectedExists = false;
        for (CoopRoomModels.CoopZone zone : zones) {
            if (zone.getId().equals(selectedCoopZoneId)) {
                selectedExists = true;
                break;
            }
        }
        if (!selectedExists && !zones.isEmpty()) {
            selectedCoopZoneId = zones.get(0).getId();
        }

        this.addRenderableWidget(ThemedButton.create(Component.literal("◀"), b -> {
            coopZonePage = (coopZonePage + totalPages - 1) % totalPages;
            rebuildWidgets();
        }, contentX + contentW - 56, y, 24, 18));
        this.addRenderableWidget(ThemedButton.create(Component.literal("▶"), b -> {
            coopZonePage = (coopZonePage + 1) % totalPages;
            rebuildWidgets();
        }, contentX + contentW - 30, y, 28, 18));

        int rowStart = y + 4;
        for (int i = 0; i < PAGE_SIZE; i++) {
            int index = coopZonePage * PAGE_SIZE + i;
            if (index >= zones.size()) {
                break;
            }
            CoopRoomModels.CoopZone zone = zones.get(index);
            boolean mine = isMyZone(zone);
            int rowY = rowStart + i * ROW_H;
            String label = (mine ? "★ " : "") + zone.getName()
                    + " · 归属 " + shortId(zone.getOwnerUserId())
                    + " · " + zone.scopeModeEnum().displayName()
                    + " · 完成 " + coop.state().completedCount(zone.getId());
            int actionW = mine ? 82 : 0;
            this.addRenderableWidget(ThemedButton.create(Component.literal(label), b -> {
                selectedCoopZoneId = zone.getId();
                rebuildWidgets();
            }, contentX, rowY, contentW - actionW, 18)
                    .withSwatch(CoopRoomModels.colorForOwner(zone.getOwnerUserId()),
                            CoopRoomModels.colorForOwner(zone.getOwnerUserId()))
                    .withAccented(zone.getId().equals(selectedCoopZoneId)));
            if (mine) {
                this.addRenderableWidget(ThemedButton.create(Component.literal("编辑"), b -> {
                    if (this.minecraft != null) {
                        this.minecraft.gui.setScreen(new MarkZoneCoopZoneEditScreen(this, coop, zone));
                    }
                }, contentX + contentW - 82, rowY, 40, 18));
                this.addRenderableWidget(ThemedButton.create(Component.literal("删除"), b ->
                        runFuture(coop.deleteMyZone(zone.getId()), "已删除合作范围"),
                        contentX + contentW - 42, rowY, 40, 18).withDanger(true));
            }
        }

        // 选中合作区：进度勾选操作
        CoopRoomModels.CoopZone selected = null;
        for (CoopRoomModels.CoopZone zone : zones) {
            if (zone.getId().equals(selectedCoopZoneId)) {
                selected = zone;
                break;
            }
        }
        int actionY = rowStart + PAGE_SIZE * ROW_H + 2;
        if (selected != null) {
            final String sid = selected.getId();
            this.addRenderableWidget(ThemedButton.create(Component.literal("勾选准星方块"), b ->
                    markCrosshair(sid, true), contentX, actionY, 82, 18).withAccented(true));
            this.addRenderableWidget(ThemedButton.create(Component.literal("取消准星方块"), b ->
                    markCrosshair(sid, false), contentX + 86, actionY, 82, 18));
            this.addRenderableWidget(ThemedButton.create(Component.literal("输入坐标勾选"), b -> {
                if (this.minecraft != null) {
                    this.minecraft.gui.setScreen(new MarkZoneTextPromptScreen(this, "输入坐标勾选",
                            "x,y,z", "", 48, text -> {
                                if (MarkZoneCoords.parse(text) == null) {
                                    ToastWidget.showWarning("坐标格式应为 x,y,z（整数）");
                                    return;
                                }
                                runFuture(coop.markCompleted(sid, List.of(MarkZoneCoords.normalize(text))),
                                        "已勾选 " + text);
                            }));
                }
            }, contentX + 172, actionY, 82, 18));
            this.addRenderableWidget(ThemedButton.create(Component.literal("清空本区"), b ->
                    runFuture(coop.clearCompleted(sid), "已清空本区已完成"), contentX + 258, actionY, 56, 18)
                    .withDanger(true));
        }
    }

    private boolean isMyZone(CoopRoomModels.CoopZone zone) {
        String my = coop.myUserId();
        if (my != null && !my.isBlank()) {
            return my.equals(zone.getOwnerUserId());
        }
        CoopRoomModels.CoopRoomSummary room = coop.activeRoom();
        return room != null && room.isOwner() && room.getOwnerUserId().equals(zone.getOwnerUserId());
    }

    private void markCrosshair(String zoneId, boolean completed) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) {
            return;
        }
        PingRaycast.Target target = PingRaycast.pick(mc, 256.0d, true);
        if (target == null || target.blockPos() == null) {
            ToastWidget.showWarning("准星没有指向方块");
            return;
        }
        String coord = MarkZoneCoords.format(target.blockPos().getX(),
                target.blockPos().getY(), target.blockPos().getZ());
        if (completed) {
            runFuture(coop.markCompleted(zoneId, List.of(coord)), "已勾选 " + coord);
        } else {
            runFuture(coop.markIncomplete(zoneId, List.of(coord)), "已取消勾选 " + coord);
        }
    }

    // ==================== 通用 ====================

    private void runFuture(CompletableFuture<?> future, String successMessage) {
        if (future == null) {
            return;
        }
        future.whenComplete((value, throwable) -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc == null) {
                return;
            }
            mc.execute(() -> {
                if (throwable != null) {
                    coopMessage = CoopRoomApi.describeError(throwable);
                } else if (successMessage != null) {
                    coopMessage = successMessage;
                }
                if (mc.gui.screen() == this) {
                    rebuildWidgets();
                }
            });
        });
    }

    private void openBindUrl() {
        String url = coop.bindUrl();
        if (url == null || url.isBlank()) {
            ToastWidget.showWarning("未配置 apiBaseUrl，无法推导绑定地址");
            return;
        }
        if (!CoopRoomApi.isAllowedExternalUrl(url)) {
            ToastWidget.showError("绑定地址被拒绝（仅允许 http/https）");
            return;
        }
        try {
            URI uri = new URI(url);
            if (this.minecraft == null) {
                return;
            }
            this.minecraft.gui.setScreen(new ConfirmLinkScreen(accepted -> {
                if (accepted) {
                    boolean opened = false;
                    try {
                        opened = SDLMisc.SDL_OpenURL(url);
                    } catch (Throwable t) {
                        opened = false;
                    }
                    if (!opened) {
                        try {
                            this.minecraft.keyboardHandler.setClipboard(url);
                        } catch (Throwable ignored) {
                        }
                        ToastWidget.showWarning("浏览器打不开，已把绑定地址复制到剪贴板：" + url);
                    }
                }
                this.minecraft.gui.setScreen(MarkZoneScreen.this);
            }, uri, true));
        } catch (Exception e) {
            ToastWidget.showError("绑定地址不合法");
        }
    }

    private static int maxPage(int count) {
        return Math.max(1, (count + PAGE_SIZE - 1) / PAGE_SIZE);
    }

    private static String shortDim(String dimension) {
        if (dimension == null) {
            return "";
        }
        int colon = dimension.indexOf(':');
        return colon >= 0 ? dimension.substring(colon + 1) : dimension;
    }

    private static String shortId(String id) {
        if (id == null) {
            return "";
        }
        return id.length() <= 8 ? id : id.substring(0, 8);
    }

    // ==================== 绘制 ====================

    private void drawBackdrop(GuiGraphicsExtractor context) {
        context.fill(0, 0, this.width, this.height, VanillaStyle.overlayColor());
        if (VanillaStyle.isOakTheme()) {
            OakThemeRenderer.drawOakPanel(context, panelX, panelY, panelW, panelH, 1.0f);
            OakThemeRenderer.drawOakHeader(context, panelX, panelY, panelW, HEADER_H, 1.0f, true);
        } else {
            NineSliceRenderer.drawPanel(context, panelX, panelY, panelW, panelH, 1.0f);
            NineSliceRenderer.drawHeader(context, panelX, panelY, panelW, HEADER_H, 1.0f);
        }
        ThemePalette palette = VanillaStyle.palette();
        VanillaStyle.drawText(context, this.font, "标记区", panelX + PAD + 2,
                panelY + (HEADER_H - this.font.lineHeight) / 2, palette.textPrimary());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        drawBackdrop(context);
        if (tab == 0) {
            drawSingleText(context);
        } else {
            drawCoopText(context);
        }
        super.extractRenderState(context, mouseX, mouseY, delta);
        ToastWidget.render(context, this.width, this.height);
    }

    private void drawSingleText(GuiGraphicsExtractor context) {
        List<MarkZone> zones = store.getZones();
        ThemePalette palette = VanillaStyle.palette();
        String summary = "共 " + zones.size() + " 个标记区 · 已完成 " + store.totalCompletedCount()
                + " 条 · 单机模式无数量上限/无 4096 截断";
        VanillaStyle.drawText(context, this.font, summary, contentX + 96,
                bodyTop + 4, palette.textMuted());
        if (zones.isEmpty()) {
            VanillaStyle.drawText(context, this.font, "还没有标记区，点上面的「＋ 新建标记区」创建",
                    contentX, bodyTop + 28, palette.textMuted());
            return;
        }
        int totalPages = maxPage(zones.size());
        VanillaStyle.drawText(context, this.font, "第 " + (singlePage + 1) + " / " + totalPages + " 页",
                contentX + contentW - 200, bodyTop + 4, palette.textMuted());

        MarkZone selected = null;
        for (MarkZone zone : zones) {
            if (zone.getId().equals(selectedSingleId)) {
                selected = zone;
                break;
            }
        }
        int detailY = bodyTop + 24 + PAGE_SIZE * ROW_H + 24;
        if (selected != null) {
            VanillaStyle.drawText(context, this.font,
                    "选中：" + selected.getName() + " · " + selected.getDimension() + " · "
                            + selected.rangeSummary() + " · 完成 "
                            + store.completedCount(selected.getId()) + " 条",
                    contentX, detailY, palette.textPrimary());
        }
    }

    private void drawCoopText(GuiGraphicsExtractor context) {
        ThemePalette palette = VanillaStyle.palette();
        if (coop.accountLinkState() == CoopRoomService.AccountLinkState.NOT_LINKED) {
            VanillaStyle.drawText(context, this.font,
                    "未绑定网站账号：合作房间需要先绑定网站账号（403 account_not_linked）",
                    contentX, bodyTop + 4, palette.textPrimary());
            VanillaStyle.drawText(context, this.font, "去绑定地址：" + coop.bindUrl(),
                    contentX, bodyTop + 26, palette.textMuted());
            return;
        }
        VanillaStyle.drawText(context, this.font, "创建房间（房主）：", contentX, bodyTop - 10,
                palette.textMuted());
        VanillaStyle.drawText(context, this.font, "加入房间：", contentX, bodyTop + 10,
                palette.textMuted());

        if (!coopMessage.isEmpty()) {
            VanillaStyle.drawText(context, this.font, coopMessage, contentX,
                    panelY + panelH - 36, palette.accent());
        }

        CoopRoomModels.CoopRoomSummary room = coop.activeRoom();
        if (room == null) {
            VanillaStyle.drawText(context, this.font,
                    "已加入的房间（" + coop.rooms().size() + " 个）", contentX,
                    bodyTop + 46, palette.textMuted());
            if (coop.rooms().isEmpty()) {
                VanillaStyle.drawText(context, this.font,
                        "还没有加入任何合作房间：上面填房间名+密码创建，或填 roomId+密码加入。",
                        contentX, bodyTop + 70, palette.textMuted());
            }
            return;
        }

        int y = bodyTop + 46;
        VanillaStyle.drawText(context, this.font,
                "当前房间：" + room.getName() + "   roomId=" + room.getRoomId()
                        + "   角色=" + (room.isOwner() ? "房主" : "成员")
                        + "   版本 v" + coop.state().version(),
                contentX, y, palette.textPrimary());
        y += 22;

        StringBuilder memberText = new StringBuilder("成员(" + coop.members().size() + ")：");
        int shown = 0;
        for (CoopRoomModels.CoopRoomMember member : coop.members()) {
            if (shown >= 4) {
                memberText.append(" …");
                break;
            }
            memberText.append(shortId(member.getUserId())).append(member.getRole().equals("owner") ? "(房主)" : "")
                    .append("  ");
            shown++;
        }
        VanillaStyle.drawText(context, this.font, memberText.toString(), contentX, y, palette.textMuted());
        y += 22 + (coop.members().size() > 1 ? 22 : 0);

        List<CoopRoomModels.CoopZone> zones = coop.state().zones();
        VanillaStyle.drawText(context, this.font,
                "本房所有成员标记区（" + zones.size() + " 个）· 已完成 " + coop.state().completed().size() + " 条",
                contentX, y, palette.textMuted());
        if (zones.isEmpty()) {
            VanillaStyle.drawText(context, this.font, "本房还没有任何合作范围。", contentX,
                    y + 22, palette.textMuted());
        }

        CoopRoomModels.CoopZone selected = null;
        for (CoopRoomModels.CoopZone zone : zones) {
            if (zone.getId().equals(selectedCoopZoneId)) {
                selected = zone;
                break;
            }
        }
        int actionY = y + 4 + PAGE_SIZE * ROW_H + 24;
        if (selected != null) {
            VanillaStyle.drawText(context, this.font,
                    "选中：" + selected.getName() + " · 归属 " + selected.getOwnerUserId()
                            + " · 已完成 " + coop.state().completedCount(selected.getId()) + " 条",
                    contentX, actionY - 18, palette.textPrimary());
        }
    }

    // ==================== 屏幕生命周期 ====================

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
        return this.minecraft != null && this.minecraft.level != null;
    }
}
