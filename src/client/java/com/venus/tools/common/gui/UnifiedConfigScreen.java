package com.venus.tools.common.gui;

import com.mojang.blaze3d.platform.InputConstants;
import com.venus.tools.ToolsClient;
import com.venus.tools.common.config.ConfigEntry;
import com.venus.tools.common.config.ConfigSession;
import com.venus.tools.common.config.ToolsConfig;
import com.venus.tools.common.config.ToolsConfigModel;
import com.venus.tools.common.config.UiTheme;
import com.venus.tools.common.gui.component.SearchField;
import com.venus.tools.common.gui.component.ThemedButton;
import com.venus.tools.common.gui.component.ToastWidget;
import com.venus.tools.common.gui.component.ValueSlider;
import com.venus.tools.common.keybind.KeyBindingNote;
import com.venus.tools.common.keybind.ModKeybind;
import com.venus.tools.escape.AutoEscapeConfig;
import com.venus.tools.escape.AutoEscapeManager;
import com.venus.tools.escape.HealthMonitorConfig;
import com.venus.tools.escape.HealthMonitorManager;
import com.venus.tools.escape.gui.AutoEscapeScreen;
import com.venus.tools.fashion.config.ConfigReloader;
import com.venus.tools.fashion.gui.WardrobeScreen;
import com.venus.tools.waypoint.gui.WaypointScreen;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 仿 malilib {@code GuiConfigsBase} 风格的统一设置界面（#1）。
 *
 * <p>整合原分散在 4 个界面与 3 份配置文件中的全部设置项：
 * <ul>
 *   <li>顶部 6 个分类标签页：通用与外观 / 路径点与传送 / 标点与高亮 / 时装与同步 / 自动逃逸 / Tab 与表情；</li>
 *   <li>工具栏：实时搜索（非空时跨全标签页匹配）、仅显示已修改、全部恢复默认、快捷功能页跳转；</li>
 *   <li>核心双栏可滚动列表：{@code [配置名（悬浮详细 Tooltip）] | [统一控件] | [Reset 按钮]}；</li>
 *   <li>底部操作栏：保存并生效（落盘 + {@link ConfigReloader#reload()}）与取消返回。</li>
 * </ul>
 */
public final class UnifiedConfigScreen extends Screen {

    private static final int PAD = 10;
    private static final int HEADER_H = 26;
    private static final int TAB_H = 20;
    private static final int TOOLBAR_H = 20;
    private static final int FOOTER_H = 30;
    private static final int ROW_H = 22;
    private static final int ROW_GAP = 4;
    private static final int ROW_STEP = ROW_H + ROW_GAP;
    private static final int SCROLL_BAR_W = 5;

    private final Screen parent;
    private final ToolsConfig toolsConfig;
    private final AutoEscapeConfig escapeConfig;
    private final HealthMonitorConfig healthConfig;
    private final ConfigSession session;

    private ConfigEntry.TabCategory activeTab = null;
    private String searchQuery = "";
    private boolean onlyModified = false;
    private int scroll = 0;

    private SearchField searchField;
    private boolean restoreSearchFocus = false;
    private final java.util.EnumSet<ConfigEntry.TabCategory> pendingReloadCategories =
            java.util.EnumSet.noneOf(ConfigEntry.TabCategory.class);
    private boolean bypassUnsavedConfirm = false;

    // 面板及子区域几何坐标
    private int panelX;
    private int panelY;
    private int panelW;
    private int panelH;
    private int tabRowY;
    private int tabRowCount = 1;
    private int toolbarY;
    private int listX;
    private int listY;
    private int listW;
    private int listH;
    private int labelColW;
    private int controlColX;
    private int controlColW;
    private int resetColX;
    private int resetColW = 42;

    /** 当前筛选后的可见条目快照与各行顶部 Y（每帧绘制和 Tooltip 复用）。 */
    private List<ConfigEntry<?>> filteredEntries = List.of();
    private final Map<String, ThemedButton> rowResetButtons = new LinkedHashMap<>();
    private final Map<String, ThemedButton> rowKeybindButtons = new LinkedHashMap<>();
    private record StringFieldRect(int x, int y, int w, int h, EditBox box) {}
    private final List<StringFieldRect> oakStringFieldRects = new ArrayList<>();
    private int searchBoxX;
    private int searchBoxY;
    private int searchBoxW;

    private ConfigEntry<String> capturingKeybindEntry = null;
    private ThemedButton capturingKeybindButton = null;
    private final Set<String> captureHeldKeys = new LinkedHashSet<>();
    private final Set<String> capturePeakKeys = new LinkedHashSet<>();

    public UnifiedConfigScreen(Screen parent) {
        this(parent, null);
    }

    public UnifiedConfigScreen(Screen parent, ConfigEntry.TabCategory initialTab) {
        super(Component.literal("VMTools 全部设置"));
        this.parent = parent;
        this.activeTab = initialTab;
        this.toolsConfig = ToolsClient.getInstance() != null
                ? ToolsClient.getInstance().getConfig()
                : new ToolsConfig();
        this.escapeConfig = AutoEscapeManager.getInstance().getConfig();
        this.healthConfig = HealthMonitorManager.getInstance().getConfig();

        List<ConfigEntry<?>> entries = ToolsConfigModel.buildEntries(
                this.toolsConfig,
                this.escapeConfig,
                this.healthConfig,
                new ToolsConfigModel.NavigationActions() {
                    @Override
                    public void openHome() {
                        openSubScreen(new com.venus.tools.home.gui.GameBarHomeScreen(UnifiedConfigScreen.this));
                    }

                    @Override
                    public void openKeymapMemory() {
                        pendingReloadCategories.add(ConfigEntry.TabCategory.KEYBINDS);
                        openSubScreen(new KeymapMemoryScreen(UnifiedConfigScreen.this));
                    }

                    @Override
                    public void openWaypoints() {
                        openSubScreen(new WaypointScreen(UnifiedConfigScreen.this));
                    }

                    @Override
                    public void openWardrobe() {
                        openSubScreen(WardrobeScreen.createScreen(UnifiedConfigScreen.this));
                    }

                    @Override
                    public void openTechnical() {
                        pendingReloadCategories.add(ConfigEntry.TabCategory.TECHNICAL);
                        pendingReloadCategories.add(ConfigEntry.TabCategory.KEYBINDS);
                        openSubScreen(new com.venus.tools.technical.gui.TechnicalAssistScreen(UnifiedConfigScreen.this));
                    }

                    @Override
                    public void openMarkZone() {
                        openSubScreen(new com.venus.tools.markzone.gui.MarkZoneScreen(UnifiedConfigScreen.this));
                    }

                    @Override
                    public void openColorSettings() {
                        openSubScreen(new ColorSettingsScreen(UnifiedConfigScreen.this));
                    }

                    @Override
                    public void openSettingsSync() {
                        openSubScreen(new SettingsSyncScreen(UnifiedConfigScreen.this));
                    }

                    @Override
                    public void openCustomCommands() {
                        pendingReloadCategories.add(ConfigEntry.TabCategory.TECHNICAL);
                        pendingReloadCategories.add(ConfigEntry.TabCategory.KEYBINDS);
                        openSubScreen(new com.venus.tools.technical.gui.CustomCommandsScreen(UnifiedConfigScreen.this));
                    }

                    @Override
                    public void openBlockSearch() {
                        pendingReloadCategories.add(ConfigEntry.TabCategory.TECHNICAL);
                        openSubScreen(new com.venus.tools.blocksearch.gui.BlockSearchScreen(UnifiedConfigScreen.this, null));
                    }

                    @Override
                    public void openContainerDebug() {
                        pendingReloadCategories.add(ConfigEntry.TabCategory.TECHNICAL);
                        pendingReloadCategories.add(ConfigEntry.TabCategory.KEYBINDS);
                        openSubScreen(new com.venus.tools.containerdebug.gui.ContainerDebugScreen(UnifiedConfigScreen.this));
                    }

                    @Override
                    public void openWarehouseSearch() {
                        openSubScreen(new com.venus.tools.warehouse.gui.WarehouseSearchScreen(UnifiedConfigScreen.this, null));
                    }

                    @Override
                    public void checkUpdatesNow() {
                        com.venus.tools.common.update.ModUpdateChecker.getInstance().checkManually();
                    }

                    @Override
                    public void openEscapeLogs() {
                        if (session.hasUnsavedChangesInCategory(ConfigEntry.TabCategory.ESCAPE)) {
                            if (!session.applyCategory(ConfigEntry.TabCategory.ESCAPE)) {
                                ToastWidget.showError("逃逸配置存在无效输入，请修正红色标记行后再打开监控面板");
                                return;
                            }
                            AutoEscapeManager.getInstance().saveConfig();
                            HealthMonitorManager.getInstance().saveConfig();
                            ToastWidget.showInfo("已先保存并同步逃逸设置");
                        }
                        pendingReloadCategories.add(ConfigEntry.TabCategory.ESCAPE);
                        openSubScreen(new AutoEscapeScreen(UnifiedConfigScreen.this));
                    }

                    @Override
                    public void replayTutorial() {
                        openSubScreen(new TutorialScreen(UnifiedConfigScreen.this, false));
                    }
                }
        );
        this.session = new ConfigSession(entries);
    }

    public static Screen createScreen(Screen parent) {
        return new UnifiedConfigScreen(parent);
    }

    @Override
    protected void init() {
        boolean wasSearchFocused = restoreSearchFocus
                || (searchField != null && searchField.getWidget().isFocused());
        restoreSearchFocus = false;
        if (!pendingReloadCategories.isEmpty()) {
            for (ConfigEntry.TabCategory cat : pendingReloadCategories) {
                session.reloadCategory(cat);
            }
            pendingReloadCategories.clear();
        }

        this.clearWidgets();
        this.rowResetButtons.clear();
        this.rowKeybindButtons.clear();
        this.oakStringFieldRects.clear();
        this.capturingKeybindButton = null;

        this.panelW = Math.min(640, Math.max(120, this.width - 12));
        this.panelH = Math.min(400, Math.max(110, this.height - 12));
        this.panelX = Math.max(2, (this.width - panelW) / 2);
        this.panelY = Math.max(2, (this.height - panelH) / 2);

        // 1) 顶部快捷功能入口按钮（路径点 / 衣柜 / 生电 / 键位记忆本）
        int headerBtnY = panelY + 4;
        int quickGap = 4;
        int keymapBtnW = 64;
        int techBtnW = 42;
        int wardrobeBtnW = 42;
        int waypointBtnW = 46;
        int rightEdge = panelX + panelW - PAD;
        if (panelW >= 360) {
            this.addRenderableWidget(ThemedButton.create(Component.literal("键位记忆本"),
                    b -> {
                        pendingReloadCategories.add(ConfigEntry.TabCategory.KEYBINDS);
                        openSubScreen(new KeymapMemoryScreen(this));
                    },
                    rightEdge - keymapBtnW, headerBtnY, keymapBtnW, 18));
            rightEdge -= keymapBtnW + quickGap;

            this.addRenderableWidget(ThemedButton.create(Component.literal("生电"),
                    b -> {
                        pendingReloadCategories.add(ConfigEntry.TabCategory.TECHNICAL);
                        pendingReloadCategories.add(ConfigEntry.TabCategory.KEYBINDS);
                        openSubScreen(new com.venus.tools.technical.gui.TechnicalAssistScreen(this));
                    },
                    rightEdge - techBtnW, headerBtnY, techBtnW, 18));
            rightEdge -= techBtnW + quickGap;

            this.addRenderableWidget(ThemedButton.create(Component.literal("衣柜"),
                    b -> openSubScreen(WardrobeScreen.createScreen(this)),
                    rightEdge - wardrobeBtnW, headerBtnY, wardrobeBtnW, 18));
            rightEdge -= wardrobeBtnW + quickGap;

            if (panelW >= 500) {
                int markZoneBtnW = 46;
                this.addRenderableWidget(ThemedButton.create(Component.literal("标记区"),
                        b -> openSubScreen(new com.venus.tools.markzone.gui.MarkZoneScreen(this)),
                        rightEdge - markZoneBtnW, headerBtnY, markZoneBtnW, 18));
                rightEdge -= markZoneBtnW + quickGap;

                int colorBtnW = 36;
                this.addRenderableWidget(ThemedButton.create(Component.literal("颜色"),
                        b -> openSubScreen(new ColorSettingsScreen(this)),
                        rightEdge - colorBtnW, headerBtnY, colorBtnW, 18));
                rightEdge -= colorBtnW + quickGap;

                int syncBtnW = 36;
                this.addRenderableWidget(ThemedButton.create(Component.literal("同步"),
                        b -> openSubScreen(new SettingsSyncScreen(this)),
                        rightEdge - syncBtnW, headerBtnY, syncBtnW, 18));
                rightEdge -= syncBtnW + quickGap;
            }

            this.addRenderableWidget(ThemedButton.create(Component.literal("路径点"),
                    b -> openSubScreen(new WaypointScreen(this)),
                    rightEdge - waypointBtnW, headerBtnY, waypointBtnW, 18));
        }

        // 2) 横向标签页栏（首项为「全部」，其余为各功能单独分类；按总数量动态计算折行行数，避免新增分类覆盖工具栏）
        this.tabRowY = panelY + HEADER_H + 5;
        ConfigEntry.TabCategory[] cats = ConfigEntry.TabCategory.values();
        int totalTabs = cats.length + 1;
        int innerW = panelW - PAD * 2;
        boolean singleRow = innerW >= totalTabs * 66;
        int cols = singleRow ? totalTabs : Math.min(totalTabs, innerW >= 360 ? 5 : 3);
        this.tabRowCount = (totalTabs + cols - 1) / cols;
        int tabGap = 4;
        int tabW = Math.max(40, (innerW - tabGap * (cols - 1)) / cols);
        for (int i = 0; i < totalTabs; i++) {
            ConfigEntry.TabCategory tab = (i == 0) ? null : cats[i - 1];
            String title = (tab == null) ? "全部" : tab.defaultTitle();
            int row = i / cols;
            int col = i % cols;
            int tx = panelX + PAD + col * (tabW + tabGap);
            int ty = tabRowY + row * (TAB_H + 3);
            boolean selected = tab == activeTab && searchQuery.isBlank();
            ThemedButton tabBtn = ThemedButton.create(
                    Component.literal(title),
                    b -> {
                        this.activeTab = tab;
                        this.searchQuery = "";
                        this.scroll = 0;
                        this.restoreSearchFocus = false;
                        rebuildWidgets();
                    },
                    tx, ty, tabW, TAB_H).withTabStyle(true).withAccented(selected);
            this.addRenderableWidget(tabBtn);
        }

        // 3) 搜索与过滤工具栏
        this.toolbarY = tabRowY + tabRowCount * TAB_H + Math.max(0, tabRowCount - 1) * 3 + 5;
        int resetAllW = 78;
        int onlyModW = 86;
        int searchW = Math.max(80, innerW - resetAllW - onlyModW - 8);
        BlockThemeAssets.BlockThemeStyle s = BlockThemeRenderer.style();
        this.searchBoxX = panelX + PAD;
        this.searchBoxY = toolbarY;
        this.searchBoxW = searchW;

        int sfX = searchBoxX + 4;
        int sfY = searchBoxY + 5;
        int sfW = Math.max(40, searchW - 8);
        int sfH = Math.max(10, TOOLBAR_H - 6);
        this.searchField = new SearchField(this.font, sfX, sfY, sfW, sfH);
        this.searchField.getWidget().setBordered(false);
        this.searchField.getWidget().setTextColor(s.sheetText());
        this.searchField.getWidget().setTextShadow(s.sheetTextShadow());
        this.searchField.getWidget().setHint(Component.literal("搜索设置项 / 说明...")
                .withStyle(st -> st.withColor(s.sheetMuted())));
        this.searchField.getWidget().setValue(searchQuery);
        this.searchField.setOnSearchChanged(query -> {
            this.searchQuery = query == null ? "" : query;
            this.scroll = 0;
            this.restoreSearchFocus = true;
            rebuildWidgets();
        });
        this.addRenderableWidget(this.searchField.getWidget());

        int onlyModX = panelX + PAD + searchW + 4;
        ThemedButton onlyModBtn = ThemedButton.create(
                Component.literal(onlyModified ? "仅已改: 开" : "仅已改: 关"),
                b -> {
                    this.onlyModified = !this.onlyModified;
                    this.scroll = 0;
                    rebuildWidgets();
                },
                onlyModX, toolbarY, onlyModW, TOOLBAR_H).withAccented(onlyModified);
        this.addRenderableWidget(onlyModBtn);

        this.addRenderableWidget(ThemedButton.create(
                Component.literal("全部恢复默认"),
                b -> confirmResetAll(),
                onlyModX + onlyModW + 4, toolbarY, resetAllW, TOOLBAR_H));

        // 4) 核心双栏列表视口几何
        this.listX = panelX + PAD;
        this.listY = toolbarY + TOOLBAR_H + 6;
        this.listW = innerW;
        this.listH = Math.max(40, panelY + panelH - FOOTER_H - 6 - listY);

        int contentW = listW - 14; // 留出左右内边距与右侧滚动条空间
        this.resetColW = 42;
        this.resetColX = listX + 6 + contentW - resetColW;
        this.labelColW = Math.max(85, (int) (contentW * 0.44f));
        this.controlColX = listX + 6 + labelColW + 6;
        this.controlColW = Math.max(70, resetColX - 6 - controlColX);

        // 5) 过滤条目与滚动夹紧
        this.filteredEntries = session.filter(activeTab, searchQuery, onlyModified);
        int maxScroll = maxScroll();
        this.scroll = Math.max(0, Math.min(this.scroll, maxScroll));

        int viewTop = listY + 3;
        int viewBottom = listY + listH - 3;
        for (int i = 0; i < filteredEntries.size(); i++) {
            int ry = viewTop + i * ROW_STEP - scroll;
            if (ry >= viewTop && ry + ROW_H <= viewBottom) {
                buildRowWidgets(filteredEntries.get(i), ry);
            }
        }

        // 6) 底部操作栏（保存并生效 / 取消返回）
        int footerBtnY = panelY + panelH - FOOTER_H + 5;
        int cancelW = 74;
        int saveW = 88;
        this.addRenderableWidget(ThemedButton.create(
                Component.literal("保存并生效"),
                b -> saveAndClose(),
                panelX + panelW - PAD - saveW - cancelW - 6, footerBtnY, saveW, 20).withAccented(true));
        this.addRenderableWidget(ThemedButton.create(
                Component.literal("取消 / 返回"),
                b -> onClose(),
                panelX + panelW - PAD - cancelW, footerBtnY, cancelW, 20));

        if (wasSearchFocused && searchField != null) {
            searchField.setFocused(true);
            this.setFocused(searchField.getWidget());
        }
    }

    @SuppressWarnings("unchecked")
    private <T> void buildRowWidgets(ConfigEntry<T> rawEntry, int ry) {
        int ctrlY = ry + 1;
        int ctrlH = ROW_H - 2;

        switch (rawEntry.type()) {
            case BOOLEAN -> {
                ConfigEntry<Boolean> entry = (ConfigEntry<Boolean>) rawEntry;
                boolean cur = Boolean.TRUE.equals(session.getDraft(entry));
                ThemedButton[] btnHolder = new ThemedButton[1];
                btnHolder[0] = ThemedButton.create(booleanText(cur), b -> {
                    boolean next = !Boolean.TRUE.equals(session.getDraft(entry));
                    session.setDraft(entry, next);
                    btnHolder[0].setMessage(booleanText(next));
                    btnHolder[0].withToggleState(next);
                    refreshRowReset(entry);
                }, controlColX, ctrlY, controlColW, ctrlH).withToggleState(cur);
                this.addRenderableWidget(btnHolder[0]);
            }
            case ENUM_CYCLE -> {
                ConfigEntry<T> entry = rawEntry;
                T cur = session.getDraft(entry);
                ThemedButton[] btnHolder = new ThemedButton[1];
                btnHolder[0] = ThemedButton.create(Component.literal(entry.formatValue(cur)), b -> {
                    T current = session.getDraft(entry);
                    T next = entry.nextEnum(current);
                    session.setDraft(entry, next);
                    btnHolder[0].setMessage(Component.literal(entry.formatValue(next)));
                    if (next instanceof UiTheme theme) {
                        ThemePalette pal = ThemePalette.of(theme);
                        btnHolder[0].withSwatch(pal.swatchPrimary(), pal.swatchSecondary());
                    }
                    refreshRowReset(entry);
                }, controlColX, ctrlY, controlColW, ctrlH);
                if (cur instanceof UiTheme theme) {
                    ThemePalette pal = ThemePalette.of(theme);
                    btnHolder[0].withSwatch(pal.swatchPrimary(), pal.swatchSecondary());
                }
                this.addRenderableWidget(btnHolder[0]);
            }
            case INTEGER_SLIDER -> {
                ConfigEntry<Integer> entry = (ConfigEntry<Integer>) rawEntry;
                int cur = session.getDraft(entry);
                Component suffix = entry.unit().isEmpty() ? null : Component.literal(entry.unit());
                ValueSlider slider = ValueSlider.valueOnly(controlColX, ctrlY, controlColW, ctrlH,
                        entry.min(), entry.max(), cur, entry.step(), 0, suffix, val -> {
                            session.setDraft(entry, (int) Math.round(val));
                            refreshRowReset(entry);
                        });
                this.addRenderableWidget(slider);
            }
            case FLOAT_SLIDER -> {
                ConfigEntry<Float> entry = (ConfigEntry<Float>) rawEntry;
                float cur = session.getDraft(entry);
                Component suffix = entry.unit().isEmpty() ? null : Component.literal(entry.unit());
                ValueSlider slider = ValueSlider.valueOnly(controlColX, ctrlY, controlColW, ctrlH,
                        entry.min(), entry.max(), cur, entry.step(), entry.decimals(), suffix, val -> {
                            session.setDraft(entry, (float) val);
                            refreshRowReset(entry);
                        });
                this.addRenderableWidget(slider);
            }
            case STRING -> {
                ConfigEntry<String> entry = (ConfigEntry<String>) rawEntry;
                String cur = session.getDraft(entry);
                BlockThemeAssets.BlockThemeStyle s = BlockThemeRenderer.style();
                int bx = controlColX + 4;
                int by = ctrlY + 6;
                int bw = Math.max(40, controlColW - 8);
                int bh = Math.max(10, ctrlH - 6);
                EditBox box = new EditBox(this.font, bx, by, bw, bh,
                        Component.literal(entry.label()));
                box.setBordered(false);
                box.setTextColor(s.sheetText());
                box.setTextShadow(s.sheetTextShadow());
                oakStringFieldRects.add(new StringFieldRect(controlColX, ctrlY + 1, controlColW, ctrlH - 2, box));
                box.setMaxLength(entry.maxLength());
                box.setValue(cur == null ? "" : cur);
                box.setResponder(text -> {
                    session.setDraft(entry, text == null ? "" : text);
                    refreshRowReset(entry);
                });
                this.addRenderableWidget(box);
            }
            case KEYBIND -> {
                ConfigEntry<String> entry = (ConfigEntry<String>) rawEntry;
                String cur = session.getDraft(entry);
                boolean capturing = capturingKeybindEntry != null && capturingKeybindEntry.id().equals(entry.id());
                String label = capturing ? formatCapturePrompt() : ModKeybind.formatDisplay(cur);
                ThemedButton kbBtn = ThemedButton.create(
                        Component.literal(label),
                        b -> beginKeybindCapture(entry),
                        controlColX, ctrlY, controlColW, ctrlH).withAccented(capturing);
                rowKeybindButtons.put(entry.id(), kbBtn);
                this.addRenderableWidget(kbBtn);
                if (capturing) {
                    this.capturingKeybindButton = kbBtn;
                }
            }
            case STRING_LIST -> {
                ConfigEntry<List<String>> entry = (ConfigEntry<List<String>>) rawEntry;
                List<String> cur = session.getDraft(entry);
                int count = cur == null ? 0 : cur.size();
                this.addRenderableWidget(ThemedButton.create(
                        Component.literal("共 " + count + " 项（点击管理）"),
                        b -> {
                            List<String> current = session.getDraft(entry);
                            Screen subScreen = "ping.muted_players".equals(entry.id())
                                    ? new MutedPlayersScreen(this, current, updated -> {
                                        session.setDraft(entry, updated);
                                        rebuildWidgets();
                                    })
                                    : new StringListConfigScreen(this, entry.label(), current, updated -> {
                                        session.setDraft(entry, updated);
                                        rebuildWidgets();
                                    });
                            openSubScreen(subScreen);
                        },
                        controlColX, ctrlY, controlColW, ctrlH));
            }
            case ACTION_LINK -> {
                String text = rawEntry.formatValue(null);
                this.addRenderableWidget(ThemedButton.create(
                        Component.literal(text == null || text.isBlank() ? "打开…" : text),
                        b -> rawEntry.triggerAction(),
                        controlColX, ctrlY, controlColW, ctrlH).withAccented(true));
            }
        }

        // 右侧 Reset 按钮（动作链接不显示重置，或置灰）
        if (rawEntry.type() != ConfigEntry.Type.ACTION_LINK) {
            boolean modified = session.isModifiedFromDefault(rawEntry);
            ThemedButton resetBtn = ThemedButton.create(
                    Component.literal("重置"),
                    b -> {
                        session.resetEntry(rawEntry);
                        rebuildWidgets();
                    },
                    resetColX, ctrlY, resetColW, ctrlH);
            resetBtn.active = modified;
            rowResetButtons.put(rawEntry.id(), resetBtn);
            this.addRenderableWidget(resetBtn);
        }
    }

    private void refreshRowReset(ConfigEntry<?> entry) {
        ThemedButton btn = rowResetButtons.get(entry.id());
        if (btn != null) {
            btn.active = session.isModifiedFromDefault(entry);
        }
    }

    private Component booleanText(boolean enabled) {
        return Component.literal(enabled ? "开启" : "关闭");
    }

    private void beginKeybindCapture(ConfigEntry<String> entry) {
        this.capturingKeybindEntry = entry;
        this.captureHeldKeys.clear();
        this.capturePeakKeys.clear();
        if (this.searchField != null) {
            this.searchField.setFocused(false);
        }
        rebuildWidgets();
    }

    private void clearAndFinishKeybindCapture() {
        if (capturingKeybindEntry != null) {
            session.setDraft(capturingKeybindEntry, "");
        }
        this.capturingKeybindEntry = null;
        this.capturingKeybindButton = null;
        this.captureHeldKeys.clear();
        this.capturePeakKeys.clear();
        rebuildWidgets();
    }

    private void commitKeybindCapture() {
        if (capturingKeybindEntry == null) {
            return;
        }
        String raw = String.join("+", capturePeakKeys);
        String normalized = ModKeybind.normalize(raw);
        session.setDraft(capturingKeybindEntry, normalized);
        this.capturingKeybindEntry = null;
        this.capturingKeybindButton = null;
        this.captureHeldKeys.clear();
        this.capturePeakKeys.clear();
        rebuildWidgets();
        ToastWidget.showInfo("已录制「" + ModKeybind.formatDisplay(normalized) + "」，请点击「保存并生效」启用");
    }

    private String formatCapturePrompt() {
        if (capturePeakKeys.isEmpty()) {
            return "> 请按按键 (Esc 清空) <";
        }
        return "> " + ModKeybind.formatDisplay(String.join("+", capturePeakKeys)) + " <";
    }

    private void confirmResetAll() {
        openSubScreen(new ConfirmScreen(
                this,
                Component.literal("全部恢复默认"),
                Component.literal("确定将所有分类下的配置重置为默认值吗？"),
                Component.literal("恢复默认"),
                () -> {
                    session.resetAllToDefaults();
                    ToastWidget.showInfo("已恢复全部默认配置（点击保存并生效后落盘）");
                },
                () -> {}
        ));
    }

    private void saveAndClose() {
        if (!session.applyAll()) {
            ToastWidget.showError("存在格式无效的配置项，请检查红色标记行");
            return;
        }
        try {
            toolsConfig.save();
            AutoEscapeManager.getInstance().saveConfig();
            HealthMonitorManager.getInstance().saveConfig();
            ConfigReloader.reload();
            ToastWidget.showSuccess("设置已保存并热生效");
        } catch (Throwable t) {
            ToolsClient.LOGGER.error("保存统一设置失败", t);
            ToastWidget.showError("保存配置失败：" + t.getMessage());
            return;
        }
        onClose(true);
    }

    private void openSubScreen(Screen screen) {
        if (this.minecraft != null && screen != null) {
            this.minecraft.gui.setScreen(screen);
        }
    }

    private int maxScroll() {
        int totalH = filteredEntries.size() * ROW_STEP;
        return Math.max(0, totalH - (listH - 6));
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (super.mouseScrolled(mouseX, mouseY, scrollX, scrollY)) {
            return true;
        }
        int max = maxScroll();
        if (max <= 0) {
            return false;
        }
        if (mouseX >= listX && mouseX <= listX + listW && mouseY >= listY && mouseY <= listY + listH) {
            int step = scrollY == 0 ? 0 : (int) Math.copySign(Math.max(1, Math.round(Math.abs(scrollY))), scrollY) * ROW_STEP;
            int next = Math.max(0, Math.min(max, scroll - step));
            if (next != scroll) {
                scroll = next;
                rebuildWidgets();
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (capturingKeybindEntry != null) {
            InputConstants.Key key = InputConstants.Type.MOUSE.getOrCreate(event.button());
            String keyId = KeyBindingNote.normalizeKeyId(key.getName());
            if (!keyId.isEmpty() && capturePeakKeys.size() < ModKeybind.MAX_COMBO_KEYS) {
                captureHeldKeys.add(keyId);
                capturePeakKeys.add(keyId);
                if (capturingKeybindButton != null) {
                    capturingKeybindButton.setMessage(Component.literal(formatCapturePrompt()));
                }
            }
            return true;
        }
        if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
            for (Map.Entry<String, ThemedButton> e : rowKeybindButtons.entrySet()) {
                ThemedButton btn = e.getValue();
                if (btn != null && btn.isMouseOver(event.x(), event.y())) {
                    ConfigEntry<String> entry = findStringEntryById(e.getKey());
                    if (entry != null) {
                        session.setDraft(entry, "");
                        refreshRowReset(entry);
                        rebuildWidgets();
                        return true;
                    }
                }
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (capturingKeybindEntry != null) {
            InputConstants.Key key = InputConstants.Type.MOUSE.getOrCreate(event.button());
            String keyId = KeyBindingNote.normalizeKeyId(key.getName());
            captureHeldKeys.remove(keyId);
            if (captureHeldKeys.isEmpty() && !capturePeakKeys.isEmpty()) {
                commitKeybindCapture();
            }
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (capturingKeybindEntry != null) {
            if (event.isEscape()) {
                clearAndFinishKeybindCapture();
                return true;
            }
            InputConstants.Key key = InputConstants.getKey(event);
            String keyId = KeyBindingNote.normalizeKeyId(key.getName());
            if (!keyId.isEmpty() && !"key.keyboard.unknown".equals(keyId)
                    && capturePeakKeys.size() < ModKeybind.MAX_COMBO_KEYS) {
                captureHeldKeys.add(keyId);
                capturePeakKeys.add(keyId);
                if (capturingKeybindButton != null) {
                    capturingKeybindButton.setMessage(Component.literal(formatCapturePrompt()));
                }
            }
            return true;
        }
        if (event.isEscape()) {
            onClose();
            return true;
        }
        if (event.hasControlDown()) {
            if (event.key() == InputConstants.KEY_F && this.searchField != null) {
                this.setFocused(this.searchField.getWidget());
                this.searchField.setFocused(true);
                return true;
            }
            if (event.key() == InputConstants.KEY_S) {
                saveAndClose();
                return true;
            }
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean keyReleased(KeyEvent event) {
        if (capturingKeybindEntry != null) {
            InputConstants.Key key = InputConstants.getKey(event);
            String keyId = KeyBindingNote.normalizeKeyId(key.getName());
            captureHeldKeys.remove(keyId);
            if (captureHeldKeys.isEmpty() && !capturePeakKeys.isEmpty()) {
                commitKeybindCapture();
            }
            return true;
        }
        return super.keyReleased(event);
    }

    @SuppressWarnings("unchecked")
    private ConfigEntry<String> findStringEntryById(String id) {
        for (ConfigEntry<?> e : filteredEntries) {
            if (e.id().equals(id) && e.type() == ConfigEntry.Type.KEYBIND) {
                return (ConfigEntry<String>) e;
            }
        }
        return null;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        BlockThemeAssets.BlockThemeStyle s = BlockThemeRenderer.style();
        context.fill(0, 0, this.width, this.height, VanillaStyle.overlayColor());
        NineSliceRenderer.drawPanel(context, panelX, panelY, panelW, panelH, 1.0f);
        NineSliceRenderer.drawHeader(context, panelX, panelY, panelW, HEADER_H, 1.0f);

        VanillaStyle.drawText(context, this.font, "VMTools 全部设置", panelX + PAD + 4,
                panelY + (HEADER_H - this.font.lineHeight) / 2, VanillaStyle.textColor());

        if (searchField != null) {
            BlockThemeRenderer.drawSheetField(context, searchBoxX, searchBoxY, searchBoxW, TOOLBAR_H,
                    searchField.getWidget().isFocused(), 1.0f);
        }

        // 列表容器背景槽（当前主题内页材质）
        VanillaStyle.parchmentPanel(context, listX, listY, listW, listH, 1.0f);

        ConfigEntry<?> hoveredEntry = null;
        int viewTop = listY + 3;
        int viewBottom = listY + listH - 3;
        boolean showCategoryPrefix = activeTab == null || !searchQuery.isBlank();

        context.enableScissor(listX + 2, listY + 2, listX + listW - 2, listY + listH - 2);
        try {
            for (StringFieldRect r : oakStringFieldRects) {
                boolean boxFocused = r.box() != null && r.box().isFocused();
                BlockThemeRenderer.drawSheetField(context, r.x(), r.y(), r.w(), r.h(), boxFocused, 1.0f);
            }
            if (filteredEntries.isEmpty()) {
                String emptyMsg = onlyModified ? "当前条件下没有偏离默认值的配置项" : "没有找到匹配的配置项";
                VanillaStyle.drawSlotCenteredText(context, this.font, emptyMsg,
                        listX + listW / 2, listY + listH / 2 - 4, VanillaStyle.slotMutedTextColor());
            } else {
                for (int i = 0; i < filteredEntries.size(); i++) {
                    ConfigEntry<?> entry = filteredEntries.get(i);
                    int ry = viewTop + i * ROW_STEP - scroll;
                    if (ry + ROW_H < listY || ry > listY + listH) {
                        continue;
                    }
                    boolean visibleRow = ry >= viewTop && ry + ROW_H <= viewBottom;
                    boolean hovered = visibleRow && mouseX >= listX + 3 && mouseX <= listX + listW - 10
                            && mouseY >= ry && mouseY <= ry + ROW_H;
                    boolean modified = session.isModifiedFromDefault(entry);
                    boolean invalid = !session.isValid(entry);

                    int indicator = invalid ? VanillaStyle.slotDangerColor()
                            : (modified ? VanillaStyle.slotAccentColor() : 0);
                    VanillaStyle.listRow(context, listX + 3, ry, listW - 12, ROW_H,
                            hovered, false, indicator);
                    if (i > 0) {
                        context.fill(listX + 8, ry - 2, listX + listW - 10, ry - 1, s.sheetDivider());
                    }

                    String title = showCategoryPrefix
                            ? "[" + entry.category().defaultTitle() + "] " + entry.label()
                            : entry.label();
                    if (modified) {
                        title = "* " + title;
                    }
                    int labelX = listX + 10;
                    int labelMaxW = Math.max(40, labelColW - 6);
                    String shown = trimText(title, labelMaxW);
                    int titleColor = invalid ? VanillaStyle.slotDangerColor()
                            : (modified ? VanillaStyle.slotAccentColor() : VanillaStyle.slotTextColor());
                    VanillaStyle.drawSlotText(context, this.font, shown, labelX,
                            ry + (ROW_H - this.font.lineHeight) / 2, titleColor);

                    if (hovered && mouseX <= controlColX - 4) {
                        hoveredEntry = entry;
                    }
                }
            }
        } finally {
            context.disableScissor();
        }

        drawListScrollbar(context);

        // 底部分隔线与状态计数
        int footerTop = panelY + panelH - FOOTER_H;
        VanillaStyle.separator(context, panelX + 6, panelX + panelW - 6, footerTop);
        String statusText;
        int statusColor;
        if (session.hasInvalidEntries()) {
            statusText = "存在无效配置输入，请修正红色标记行后保存";
            statusColor = VanillaStyle.slotDangerColor();
        } else if (hasUnsavedChanges()) {
            statusText = "● 有未保存修改，请点击「保存并生效」或 Ctrl+S 保存";
            statusColor = VanillaStyle.accentColor();
        } else {
            statusText = String.format("当前显示 %d 项 · 共 %d 项 · 已修改 %d 项",
                    filteredEntries.size(), session.entries().size(), session.modifiedCount());
            statusColor = VanillaStyle.mutedTextColor();
        }
        int statusX = panelX + PAD + (panelH >= 160 ? 62 : 2);
        int saveBtnLeft = panelX + panelW - PAD - 88 - 74 - 12;
        String shownStatus = trimText(statusText, Math.max(40, saveBtnLeft - statusX));
        VanillaStyle.drawText(context, this.font, shownStatus, statusX,
                footerTop + (FOOTER_H - this.font.lineHeight) / 2, statusColor);

        super.extractRenderState(context, mouseX, mouseY, delta);

        BlockThemeRenderer.drawSettingsDecor(context, panelX, panelY, panelW, panelH);

        // 悬浮配置名显示详细 Tooltip
        if (hoveredEntry != null) {
            queueEntryTooltip(context, hoveredEntry, mouseX, mouseY);
        }
        ToastWidget.render(context);
    }

    private void drawListScrollbar(GuiGraphicsExtractor context) {
        int max = maxScroll();
        if (max <= 0 || listH <= 12) {
            return;
        }
        int barX = listX + listW - SCROLL_BAR_W - 3;
        int trackY = listY + 3;
        int trackH = listH - 6;
        VanillaStyle.roundedFill(context, barX, trackY, SCROLL_BAR_W, trackH,
                VanillaStyle.palette().vanillaWidgets() ? 0 : 2, VanillaStyle.scrollbarBgColor());
        int thumbH = Math.max(10, trackH * trackH / (trackH + max));
        thumbH = Math.min(thumbH, trackH);
        int thumbY = trackY + (trackH - thumbH) * scroll / max;
        VanillaStyle.roundedFill(context, barX, thumbY, SCROLL_BAR_W, thumbH,
                VanillaStyle.palette().vanillaWidgets() ? 0 : 2, VanillaStyle.scrollbarColor());
    }

    private void queueEntryTooltip(GuiGraphicsExtractor context, ConfigEntry<?> entry, int mouseX, int mouseY) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal(entry.label()).withStyle(ChatFormatting.WHITE, ChatFormatting.BOLD));
        if (!entry.tooltip().isEmpty()) {
            lines.add(Component.literal(entry.tooltip()).withStyle(ChatFormatting.GRAY));
        }
        if (entry.type() == ConfigEntry.Type.KEYBIND) {
            lines.add(Component.literal("左键点击录制（支持 V + M 组合键）· Esc / 右键设为未绑定").withStyle(ChatFormatting.YELLOW));
        }
        if (entry.type() != ConfigEntry.Type.ACTION_LINK) {
            String defStr = formatDefaultValue(entry);
            lines.add(Component.literal("默认值: " + defStr).withStyle(ChatFormatting.DARK_GRAY));
        }
        if (!session.isValid(entry)) {
            lines.add(Component.literal("当前输入格式无效").withStyle(ChatFormatting.RED));
        }
        context.setComponentTooltipForNextFrame(this.font, lines, mouseX, mouseY);
    }

    private static <T> String formatDefaultValue(ConfigEntry<T> entry) {
        return entry.formatValue(entry.defaultValue());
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

    @SuppressWarnings("unchecked")
    private <T> boolean hasUnsavedChanges() {
        for (ConfigEntry<?> raw : session.entries()) {
            if (raw.type() == ConfigEntry.Type.ACTION_LINK) {
                continue;
            }
            ConfigEntry<T> entry = (ConfigEntry<T>) raw;
            if (!java.util.Objects.equals(session.getDraft(entry), entry.read())) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void onClose() {
        onClose(false);
    }

    private void onClose(boolean skipUnsavedConfirm) {
        if (!skipUnsavedConfirm && !bypassUnsavedConfirm && hasUnsavedChanges()) {
            openSubScreen(new ConfirmScreen(
                    this,
                    Component.literal("未保存的修改"),
                    Component.literal("有未保存的设置修改，确定放弃修改并返回吗？"),
                    Component.literal("放弃修改"),
                    () -> {
                        bypassUnsavedConfirm = true;
                        onClose(true);
                    },
                    () -> {}
            ));
            return;
        }
        bypassUnsavedConfirm = false;
        if (this.minecraft != null) {
            this.minecraft.gui.setScreen(parent);
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (capturingKeybindEntry != null && this.minecraft != null && !this.minecraft.isWindowActive()) {
            captureHeldKeys.clear();
            capturePeakKeys.clear();
            if (capturingKeybindButton != null) {
                capturingKeybindButton.setMessage(Component.literal(formatCapturePrompt()));
            }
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
