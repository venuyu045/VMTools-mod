package com.venus.tools.common.gui;

import com.mojang.blaze3d.platform.InputConstants;
import com.venus.tools.common.gui.component.SearchField;
import com.venus.tools.common.gui.component.ThemedButton;
import com.venus.tools.common.gui.component.ToastWidget;
import com.venus.tools.common.keybind.KeyboardLayout;
import com.venus.tools.common.keybind.KeyBindingNote;
import com.venus.tools.common.keybind.KeymapNoteStore;
import com.venus.tools.common.keybind.MalilibKeybindBridge;
import com.venus.tools.common.keybind.ToolsKeyMappings;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 全键盘键位记忆页（#8）：可视化全尺寸 104 键 + 5 键鼠标图，融合原版/Fabric、MaLiLib 体系模组绑定与用户自定义备忘，支持直接解绑。
 */
public final class KeymapMemoryScreen extends Screen {

    private static final int LEFT_BUTTON = 1;
    private static final int PAD = 10;
    private static final int HEADER_H = 26;
    private static final int TOOLBAR_H = 20;
    private static final int DETAIL_GAP = 6;
    private static final int DETAIL_ROW_H = 22;

    private record GameBindingInfo(
            String actionName,
            String categoryName,
            String comboLabel,
            String comboSignature,
            KeyMapping vanillaMapping,
            MalilibKeybindBridge.MalilibBinding malilibBinding,
            String vmtoolsBindingId
    ) {
        boolean isMalilib() {
            return malilibBinding != null;
        }

        boolean isVmtools() {
            return vmtoolsBindingId != null && !vmtoolsBindingId.isEmpty();
        }

        boolean isCombo() {
            return comboLabel != null && !comboLabel.isEmpty();
        }

        String displayLine() {
            String base = "[" + categoryName + "] " + actionName;
            return isCombo() ? base + " (" + comboLabel + ")" : base;
        }

        boolean matchesQuery(String lowerQuery) {
            return actionName.toLowerCase(Locale.ROOT).contains(lowerQuery)
                    || categoryName.toLowerCase(Locale.ROOT).contains(lowerQuery)
                    || (comboLabel != null && comboLabel.toLowerCase(Locale.ROOT).contains(lowerQuery))
                    || (isMalilib() && "malilib".contains(lowerQuery));
        }
    }

    private final Screen parent;
    private final KeymapNoteStore noteStore = KeymapNoteStore.getInstance();

    /** keyId -> 游戏内绑定列表（包含原版与第三方模组）。 */
    private final Map<String, List<GameBindingInfo>> gameBindingsByKey = new LinkedHashMap<>();
    /** 匹配当前搜索词的键位 ID 集合（支持闪烁高亮定位）。 */
    private final Set<String> searchMatchedKeyIds = new LinkedHashSet<>();

    private enum KeyFilterMode {
        ALL("全部"), CONFLICT("冲突"), NOTES("备忘"), MALILIB("MaLiLib");
        final String label;
        KeyFilterMode(String label) { this.label = label; }
        KeyFilterMode next() {
            KeyFilterMode[] vals = values();
            return vals[(ordinal() + 1) % vals.length];
        }
    }

    private String selectedKeyId = "key.keyboard.m";
    private String searchQuery = "";
    private KeyFilterMode filterMode = KeyFilterMode.ALL;
    private SearchField searchField;
    private boolean restoreSearchFocus = false;

    private int detailLeftScroll = 0;
    private int detailRightScroll = 0;

    // 布局几何
    private int panelX;
    private int panelY;
    private int panelW;
    private int panelH;
    private int kbOriginX;
    private int kbOriginY;
    private int kbAreaW;
    private int kbAreaH;
    private float unitPx;
    private int keyGapPx = 2;

    private int detailY;
    private int detailH;
    private int leftColX;
    private int leftColW;
    private int rightColX;
    private int rightColW;

    private boolean bindingsScanned = false;

    public KeymapMemoryScreen(Screen parent) {
        super(Component.literal("全键盘键位记忆本"));
        this.parent = parent;
    }

    public static Screen createScreen(Screen parent) {
        return new KeymapMemoryScreen(parent);
    }

    @Override
    protected void init() {
        boolean wasSearchFocused = restoreSearchFocus
                || (searchField != null && searchField.getWidget().isFocused());
        restoreSearchFocus = false;

        this.clearWidgets();
        if (!bindingsScanned) {
            scanGameBindings();
            bindingsScanned = true;
        }
        recomputeSearchMatches();

        this.panelW = Math.min(680, Math.max(200, this.width - 12));
        this.panelH = Math.min(420, Math.max(150, this.height - 12));
        this.panelX = Math.max(2, (this.width - panelW) / 2);
        this.panelY = Math.max(2, (this.height - panelH) / 2);

        int innerW = panelW - PAD * 2;

        // 1) 顶部右上角返回与统一设置快捷按钮
        int closeW = 56;
        int settingsW = 70;
        this.addRenderableWidget(ThemedButton.create(
                Component.literal(parent == null ? "关闭" : "返回"),
                b -> onClose(),
                panelX + panelW - PAD - closeW, panelY + 4, closeW, 18));
        this.addRenderableWidget(ThemedButton.create(
                Component.literal("统一设置"),
                b -> {
                    if (this.minecraft != null) {
                        // 从统一设置页修改键位后返回时需重新扫描
                        bindingsScanned = false;
                        this.minecraft.gui.setScreen(new UnifiedConfigScreen(this));
                    }
                },
                panelX + panelW - PAD - closeW - 4 - settingsW, panelY + 4, settingsW, 18));

        // 2) 工具栏：顶部搜索框 + 清除搜索 + 筛选模式切换芯片
        int toolbarY = panelY + HEADER_H + 5;
        int clearW = 36;
        int chipW = 62;
        int searchW = Math.min(220, Math.max(88, innerW - clearW - chipW - 156));
        BlockThemeAssets.BlockThemeStyle s = BlockThemeRenderer.style();
        int sfX = panelX + PAD + 4;
        int sfY = toolbarY + 5;
        int sfW = Math.max(40, searchW - 8);
        int sfH = Math.max(10, TOOLBAR_H - 6);
        this.searchField = new SearchField(this.font, sfX, sfY, sfW, sfH);
        this.searchField.getWidget().setBordered(false);
        this.searchField.getWidget().setTextColor(s.sheetText());
        this.searchField.getWidget().setTextShadow(s.sheetTextShadow());
        this.searchField.getWidget().setHint(Component.literal("搜索键位 / 模组名 / 备忘（如: 灵魂出窍 / 箱子 / tpa）")
                .withStyle(st -> st.withColor(s.sheetMuted())));
        this.searchField.getWidget().setValue(searchQuery);
        this.searchField.setOnSearchChanged(q -> {
            this.searchQuery = q == null ? "" : q;
            recomputeSearchMatches();
            this.restoreSearchFocus = true;
            rebuildWidgets();
        });
        this.addRenderableWidget(this.searchField.getWidget());

        ThemedButton clearBtn = ThemedButton.create(Component.literal("清空"), b -> {
            this.searchQuery = "";
            if (this.searchField != null) {
                this.searchField.clear();
            }
            recomputeSearchMatches();
            rebuildWidgets();
        }, panelX + PAD + searchW + 4, toolbarY, clearW, TOOLBAR_H);
        clearBtn.active = !searchQuery.isBlank();
        this.addRenderableWidget(clearBtn);

        ThemedButton filterBtn = ThemedButton.create(
                Component.literal("筛:" + filterMode.label),
                b -> {
                    filterMode = filterMode.next();
                    recomputeSearchMatches();
                    rebuildWidgets();
                },
                panelX + PAD + searchW + 4 + clearW + 4, toolbarY, chipW, TOOLBAR_H)
                .withAccented(filterMode != KeyFilterMode.ALL);
        this.addRenderableWidget(filterBtn);

        // 3) 可视化键盘区几何（按可用宽高自适应 unitPx）
        int kbBoxY = toolbarY + TOOLBAR_H + 6;
        int maxKbH = Math.max(82, (int) ((panelH - (kbBoxY - panelY) - PAD) * 0.50f));
        float unitByW = (innerW - 10f) / KeyboardLayout.TOTAL_UNITS_W;
        float unitByH = (maxKbH - 8f) / KeyboardLayout.TOTAL_UNITS_H;
        this.unitPx = Math.max(8f, Math.min(unitByW, unitByH));
        this.keyGapPx = unitPx >= 15f ? 2 : 1;

        this.kbAreaW = Math.round(KeyboardLayout.TOTAL_UNITS_W * unitPx) + 10;
        this.kbAreaH = Math.round(KeyboardLayout.TOTAL_UNITS_H * unitPx) + 10;
        int kbBoxX = panelX + (panelW - kbAreaW) / 2;
        this.kbOriginX = kbBoxX + 5;
        this.kbOriginY = kbBoxY + 5;

        // 4) 下方详情与编辑区（左：游戏/MaLiLib 内绑定；右：用户自定义备忘）
        this.detailY = kbBoxY + kbAreaH + DETAIL_GAP;
        this.detailH = Math.max(66, panelY + panelH - PAD - detailY);
        this.leftColW = (innerW - DETAIL_GAP) / 2;
        this.rightColW = innerW - DETAIL_GAP - leftColW;
        this.leftColX = panelX + PAD;
        this.rightColX = leftColX + leftColW + DETAIL_GAP;

        int listTop = detailY + 24;
        int listBottom = detailY + detailH - 4;
        int listViewH = listBottom - listTop;

        // 左侧「全部解绑」按钮与逐行「解绑」按钮
        List<GameBindingInfo> selectedBindings = gameBindingsByKey.getOrDefault(selectedKeyId, List.of());
        int maxLeftScroll = maxScroll(selectedBindings.size(), listViewH);
        this.detailLeftScroll = Math.max(0, Math.min(detailLeftScroll, maxLeftScroll));

        if (!selectedBindings.isEmpty()) {
            this.addRenderableWidget(ThemedButton.create(Component.literal("全部解绑"),
                    b -> confirmUnbindAll(selectedBindings),
                    leftColX + leftColW - 58, detailY + 3, 54, 16).withDanger(true));
        }

        for (int i = 0; i < selectedBindings.size(); i++) {
            int ry = listTop + i * DETAIL_ROW_H - detailLeftScroll;
            if (ry >= listTop && ry + 18 <= listBottom) {
                GameBindingInfo info = selectedBindings.get(i);
                int unbindW = 32;
                int bx = leftColX + leftColW - 6 - unbindW;
                this.addRenderableWidget(ThemedButton.create(Component.literal("解绑"),
                        b -> unbindSingle(info),
                        bx, ry + 1, unbindW, 18).withDanger(true));
            }
        }

        // 右侧「+ 新增备忘」按钮
        this.addRenderableWidget(ThemedButton.create(Component.literal("+ 新增备忘"), b -> openNoteEditor(null),
                rightColX + rightColW - 72, detailY + 3, 68, 16).withAccented(true));

        // 为可见自定义备忘条添加「编辑」与「删」小按钮
        List<KeyBindingNote> selectedNotes = noteStore.notesForKey(selectedKeyId);
        int maxRightScroll = maxScroll(selectedNotes.size(), listViewH);
        this.detailRightScroll = Math.max(0, Math.min(detailRightScroll, maxRightScroll));

        for (int i = 0; i < selectedNotes.size(); i++) {
            int ry = listTop + i * DETAIL_ROW_H - detailRightScroll;
            if (ry >= listTop && ry + 18 <= listBottom) {
                KeyBindingNote note = selectedNotes.get(i);
                int delW = 24;
                int editW = 32;
                int bx = rightColX + rightColW - 6 - delW;
                this.addRenderableWidget(ThemedButton.create(Component.literal("删"), b -> confirmDeleteNote(note),
                        bx, ry + 1, delW, 18).withDanger(true));
                this.addRenderableWidget(ThemedButton.create(Component.literal("编辑"), b -> openNoteEditor(note),
                        bx - editW - 2, ry + 1, editW, 18));
            }
        }

        if (wasSearchFocused && searchField != null) {
            searchField.setFocused(true);
            this.setFocused(searchField.getWidget());
        }
    }

    private void scanGameBindings() {
        gameBindingsByKey.clear();
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.options != null && mc.options.keyMappings != null) {
            for (KeyMapping mapping : mc.options.keyMappings) {
                if (mapping == null || mapping.isUnbound()) {
                    continue;
                }
                String keyId = KeyBindingNote.normalizeKeyId(mapping.saveString());
                if (keyId.isEmpty() || "key.keyboard.unknown".equals(keyId)) {
                    continue;
                }
                String actionName = Component.translatable(mapping.getName()).getString();
                String categoryName = mapping.getCategory() != null
                        ? mapping.getCategory().label().getString()
                        : "其他";
                gameBindingsByKey.computeIfAbsent(keyId, k -> new ArrayList<>())
                        .add(new GameBindingInfo(actionName, categoryName, "", keyId, mapping, null, null));
            }
        }

        // 追加扫描 VMTools 模组内置快捷键（含 V + M 组合键）
        for (ToolsKeyMappings.BindingDescriptor bd : ToolsKeyMappings.describeBindings()) {
            // 与原版/MaLiLib 共用规范化签名（无前缀、排序），确保跨模组同键/乱序组合冲突可检测
            String sig = MalilibKeybindBridge.buildComboSignature(bd.keyIds());
            GameBindingInfo info = new GameBindingInfo(
                    bd.actionName(),
                    "VMTools",
                    bd.displayCombo(),
                    sig,
                    null,
                    null,
                    bd.id()
            );
            for (String keyId : bd.keyIds()) {
                gameBindingsByKey.computeIfAbsent(keyId, k -> new ArrayList<>()).add(info);
            }
        }

        // 追加扫描 MaLiLib 体系模组（Litematica / Tweakeroo / MiniHUD / ItemScroller / TweakerMore 等）
        for (MalilibKeybindBridge.MalilibBinding mb : MalilibKeybindBridge.scanBindings()) {
            GameBindingInfo info = new GameBindingInfo(
                    mb.actionName(),
                    mb.categoryName(),
                    mb.comboLabel(),
                    mb.comboSignature(),
                    null,
                    mb,
                    null
            );
            for (String keyId : mb.keyIds()) {
                gameBindingsByKey.computeIfAbsent(keyId, k -> new ArrayList<>()).add(info);
            }
        }
    }

    private void unbindSingle(GameBindingInfo info) {
        if (info == null) {
            return;
        }
        boolean changed = false;
        if (info.vanillaMapping() != null) {
            info.vanillaMapping().setKey(InputConstants.UNKNOWN);
            KeyMapping.resetMapping();
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.options != null) {
                mc.options.save();
            }
            ToastWidget.showSuccess("已解绑：" + info.actionName());
            changed = true;
        } else if (info.malilibBinding() != null) {
            if (MalilibKeybindBridge.unbind(info.malilibBinding())) {
                String suffix = info.isCombo() ? " (" + info.comboLabel() + ")" : "";
                ToastWidget.showSuccess("已解绑：" + info.actionName() + suffix);
                changed = true;
            } else {
                ToastWidget.showError("解绑 MaLiLib 键位失败");
            }
        } else if (info.isVmtools()) {
            if (ToolsKeyMappings.unbindById(info.vmtoolsBindingId())) {
                ToastWidget.showSuccess("已解绑：" + info.actionName());
                changed = true;
            }
        }
        if (changed) {
            scanGameBindings();
            recomputeSearchMatches();
            rebuildWidgets();
        }
    }

    private void confirmUnbindAll(List<GameBindingInfo> bindings) {
        if (this.minecraft == null || bindings == null || bindings.isEmpty()) {
            return;
        }
        List<GameBindingInfo> snapshot = List.copyOf(bindings);
        KeyboardLayout.KeyDef def = KeyboardLayout.findById(selectedKeyId);
        String keyTitle = def != null ? def.label() : selectedKeyId;
        this.minecraft.gui.setScreen(new ConfirmScreen(
                this,
                Component.literal("解绑全部游戏键位"),
                Component.literal("确定解绑 [" + keyTitle + "] 的 " + snapshot.size() + " 项绑定？"),
                Component.literal("解绑"),
                () -> {
                    int vanillaCount = 0;
                    int vmtoolsCount = 0;
                    List<MalilibKeybindBridge.MalilibBinding> malilibTargets = new ArrayList<>();
                    for (GameBindingInfo info : snapshot) {
                        if (info.vanillaMapping() != null) {
                            info.vanillaMapping().setKey(InputConstants.UNKNOWN);
                            vanillaCount++;
                        } else if (info.malilibBinding() != null) {
                            malilibTargets.add(info.malilibBinding());
                        } else if (info.isVmtools()) {
                            if (ToolsKeyMappings.unbindById(info.vmtoolsBindingId())) {
                                vmtoolsCount++;
                            }
                        }
                    }
                    if (vanillaCount > 0) {
                        KeyMapping.resetMapping();
                        Minecraft mc = Minecraft.getInstance();
                        if (mc != null && mc.options != null) {
                            mc.options.save();
                        }
                    }
                    int malilibCount = malilibTargets.isEmpty()
                            ? 0
                            : MalilibKeybindBridge.unbindBatch(malilibTargets);
                    int total = vanillaCount + vmtoolsCount + malilibCount;
                    if (total > 0) {
                        bindingsScanned = false;
                        scanGameBindings();
                        bindingsScanned = true;
                        recomputeSearchMatches();
                        ToastWidget.showSuccess("已解绑 " + total + " 项键位绑定");
                    } else {
                        ToastWidget.showWarning("未解绑任何键位");
                    }
                },
                () -> {}
        ));
    }

    private static Set<String> findConflictingSignatures(List<GameBindingInfo> bindings) {
        if (bindings == null || bindings.size() < 2) {
            return Set.of();
        }
        Map<String, Integer> counts = new HashMap<>();
        Set<String> conflicts = new HashSet<>();
        for (GameBindingInfo info : bindings) {
            String sig = info.comboSignature();
            if (sig == null || sig.isEmpty()) {
                continue;
            }
            int next = counts.getOrDefault(sig, 0) + 1;
            counts.put(sig, next);
            if (next >= 2) {
                conflicts.add(sig);
            }
        }
        return conflicts;
    }

    private static boolean hasConflict(List<GameBindingInfo> bindings) {
        return !findConflictingSignatures(bindings).isEmpty();
    }

    private boolean isHighlightFilterActive() {
        return !searchQuery.isBlank() || filterMode != KeyFilterMode.ALL;
    }

    private void recomputeSearchMatches() {
        searchMatchedKeyIds.clear();
        boolean hasQuery = searchQuery != null && !searchQuery.isBlank();
        if (!hasQuery && filterMode == KeyFilterMode.ALL) {
            return;
        }
        String lower = hasQuery ? searchQuery.trim().toLowerCase(Locale.ROOT) : "";
        if (hasQuery) {
            searchMatchedKeyIds.addAll(noteStore.findMatchingKeyIds(lower));
            for (Map.Entry<String, List<GameBindingInfo>> e : gameBindingsByKey.entrySet()) {
                for (GameBindingInfo info : e.getValue()) {
                    if (info.matchesQuery(lower)) {
                        searchMatchedKeyIds.add(e.getKey());
                        break;
                    }
                }
            }
            for (KeyboardLayout.KeyDef def : KeyboardLayout.keys()) {
                if (def.label().toLowerCase(Locale.ROOT).contains(lower)
                        || def.fullName().toLowerCase(Locale.ROOT).contains(lower)
                        || def.keyId().contains(lower)) {
                    searchMatchedKeyIds.add(def.keyId());
                }
            }
        }
        if (filterMode != KeyFilterMode.ALL) {
            Set<String> modeMatches = new LinkedHashSet<>();
            for (KeyboardLayout.KeyDef def : KeyboardLayout.keys()) {
                String kid = def.keyId();
                List<GameBindingInfo> binds = gameBindingsByKey.getOrDefault(kid, List.of());
                boolean match = switch (filterMode) {
                    case CONFLICT -> hasConflict(binds);
                    case NOTES -> !noteStore.notesForKey(kid).isEmpty();
                    case MALILIB -> binds.stream().anyMatch(GameBindingInfo::isMalilib);
                    case ALL -> true;
                };
                if (match && (!hasQuery || searchMatchedKeyIds.contains(kid))) {
                    modeMatches.add(kid);
                }
            }
            searchMatchedKeyIds.clear();
            searchMatchedKeyIds.addAll(modeMatches);
        }
    }

    private void openNoteEditor(KeyBindingNote existing) {
        if (this.minecraft == null) {
            return;
        }
        KeyboardLayout.KeyDef def = KeyboardLayout.findById(selectedKeyId);
        String name = def != null ? def.fullName() : selectedKeyId;
        this.minecraft.gui.setScreen(new KeymapNoteEditScreen(this, selectedKeyId, name, existing, () -> {
            recomputeSearchMatches();
            rebuildWidgets();
        }));
    }

    private void confirmDeleteNote(KeyBindingNote note) {
        if (this.minecraft == null || note == null) {
            return;
        }
        this.minecraft.gui.setScreen(new ConfirmScreen(
                this,
                Component.literal("删除键位备忘"),
                Component.literal("确定删除「" + note.customTitle() + "」吗？"),
                Component.translatable("vmtools.gui.delete"),
                () -> {
                    noteStore.removeNote(note);
                    recomputeSearchMatches();
                    ToastWidget.showSuccess("已删除备忘");
                },
                () -> {}
        ));
    }

    private static int maxScroll(int count, int viewH) {
        return Math.max(0, count * DETAIL_ROW_H - Math.max(0, viewH));
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == LEFT_BUTTON) {
            double mx = event.x();
            double my = event.y();
            for (KeyboardLayout.KeyDef def : KeyboardLayout.keys()) {
                int[] rect = KeyboardLayout.toScreenRect(def, kbOriginX, kbOriginY, unitPx, keyGapPx);
                if (mx >= rect[0] && mx <= rect[0] + rect[2] && my >= rect[1] && my <= rect[1] + rect[3]) {
                    if (!def.keyId().equals(selectedKeyId)) {
                        selectedKeyId = def.keyId();
                        detailLeftScroll = 0;
                        detailRightScroll = 0;
                        rebuildWidgets();
                    }
                    return true;
                }
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.isEscape()) {
            onClose();
            return true;
        }
        if (event.hasControlDown() && event.key() == InputConstants.KEY_F && this.searchField != null) {
            this.setFocused(this.searchField.getWidget());
            this.searchField.setFocused(true);
            return true;
        }
        boolean searchFocused = searchField != null && searchField.getWidget().isFocused();
        if (!searchFocused) {
            InputConstants.Key pressed = InputConstants.getKey(event);
            String pressedId = KeyBindingNote.normalizeKeyId(pressed.getName());
            if (KeyboardLayout.findById(pressedId) != null) {
                selectedKeyId = pressedId;
                detailLeftScroll = 0;
                detailRightScroll = 0;
                rebuildWidgets();
                return true;
            }
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (super.mouseScrolled(mouseX, mouseY, scrollX, scrollY)) {
            return true;
        }
        int step = scrollY == 0 ? 0 : (int) Math.copySign(Math.max(1, Math.round(Math.abs(scrollY))), scrollY) * DETAIL_ROW_H;
        if (step == 0) {
            return false;
        }
        int listTop = detailY + 24;
        int viewH = detailH - 28;
        if (mouseX >= leftColX && mouseX <= leftColX + leftColW && mouseY >= listTop && mouseY <= detailY + detailH) {
            List<GameBindingInfo> list = gameBindingsByKey.getOrDefault(selectedKeyId, List.of());
            int max = maxScroll(list.size(), viewH);
            int next = Math.max(0, Math.min(max, detailLeftScroll - step));
            if (next != detailLeftScroll) {
                detailLeftScroll = next;
                rebuildWidgets();
                return true;
            }
        }
        if (mouseX >= rightColX && mouseX <= rightColX + rightColW && mouseY >= listTop && mouseY <= detailY + detailH) {
            List<KeyBindingNote> notes = noteStore.notesForKey(selectedKeyId);
            int max = maxScroll(notes.size(), viewH);
            int next = Math.max(0, Math.min(max, detailRightScroll - step));
            if (next != detailRightScroll) {
                detailRightScroll = next;
                rebuildWidgets();
                return true;
            }
        }
        return false;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        context.fill(0, 0, this.width, this.height, VanillaStyle.overlayColor());
        NineSliceRenderer.drawPanel(context, panelX, panelY, panelW, panelH, 1.0f);
        NineSliceRenderer.drawHeader(context, panelX, panelY, panelW, HEADER_H, 1.0f);

        VanillaStyle.drawText(context, this.font, "全键盘键位记忆本", panelX + PAD + 4,
                panelY + (HEADER_H - this.font.lineHeight) / 2, VanillaStyle.textColor());

        if (searchField != null) {
            int innerW = panelW - PAD * 2;
            int clearW = 36;
            int chipW = 62;
            int searchW = Math.min(220, Math.max(88, innerW - clearW - chipW - 156));
            BlockThemeRenderer.drawSheetField(context, panelX + PAD, panelY + HEADER_H + 5,
                    searchW, TOOLBAR_H, searchField.getWidget().isFocused(), 1.0f);
        }

        // 工具栏右侧图例与搜索计数
        drawLegendAndStats(context);

        // 键盘区底槽与独立鼠标区底框
        NineSliceRenderer.drawSlot(context, kbOriginX - 5, kbOriginY - 5, kbAreaW, kbAreaH, 1.0f);
        int mouseBoxX = kbOriginX + Math.round(KeyboardLayout.MOUSE_AREA_UX * unitPx);
        int mouseBoxY = kbOriginY + Math.round(KeyboardLayout.MOUSE_AREA_UY * unitPx);
        int mouseBoxW = Math.round(KeyboardLayout.MOUSE_AREA_UW * unitPx);
        int mouseBoxH = Math.round(KeyboardLayout.MOUSE_AREA_UH * unitPx);
        VanillaStyle.sectionCard(context, mouseBoxX, mouseBoxY, mouseBoxW, mouseBoxH, 0.85f);
        VanillaStyle.drawCenteredText(context, this.font, "鼠标按键",
                mouseBoxX + mouseBoxW / 2, mouseBoxY + mouseBoxH - this.font.lineHeight - 4,
                VanillaStyle.mutedTextColor());

        // 绘制所有键帽
        KeyboardLayout.KeyDef hoveredKey = drawKeyboardAndMouse(context, mouseX, mouseY);

        // 下方双栏详情面板
        drawDetailPanels(context, mouseX, mouseY);

        super.extractRenderState(context, mouseX, mouseY, delta);

        BlockThemeRenderer.drawKeymapDecor(context, panelX, panelY, panelW, panelH);

        if (hoveredKey != null) {
            queueKeyTooltip(context, hoveredKey, mouseX, mouseY);
        }
        ToastWidget.render(context);
    }

    private void drawLegendAndStats(GuiGraphicsExtractor context) {
        int toolbarY = panelY + HEADER_H + 5;
        String stats = searchQuery.isBlank()
                ? String.format("游戏绑键 %d 键 · 备忘 %d 条", gameBindingsByKey.size(), noteStore.size())
                : String.format("匹配 %d 个键位", searchMatchedKeyIds.size());
        int statsW = this.font.width(stats);
        int statsX = panelX + panelW - PAD - statsW;
        VanillaStyle.drawText(context, this.font, stats, statsX,
                toolbarY + (TOOLBAR_H - this.font.lineHeight) / 2, VanillaStyle.mutedTextColor());
    }

    private KeyboardLayout.KeyDef drawKeyboardAndMouse(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        ThemePalette p = VanillaStyle.palette();
        BlockThemeAssets.BlockThemeStyle s = BlockThemeRenderer.style();
        KeyboardLayout.KeyDef hoveredDef = null;
        boolean searchActive = isHighlightFilterActive();
        float pulse = 0.5f + 0.5f * (float) Math.sin(System.currentTimeMillis() / 160.0);

        for (KeyboardLayout.KeyDef def : KeyboardLayout.keys()) {
            int[] rect = KeyboardLayout.toScreenRect(def, kbOriginX, kbOriginY, unitPx, keyGapPx);
            int kx = rect[0], ky = rect[1], kw = rect[2], kh = rect[3];

            boolean hovered = mouseX >= kx && mouseX <= kx + kw && mouseY >= ky && mouseY <= ky + kh;
            if (hovered) {
                hoveredDef = def;
            }
            boolean selected = def.keyId().equals(selectedKeyId);
            List<GameBindingInfo> bindings = gameBindingsByKey.getOrDefault(def.keyId(), List.of());
            List<KeyBindingNote> notes = noteStore.notesForKey(def.keyId());

            boolean hasGameBind = !bindings.isEmpty();
            boolean hasConflict = hasConflict(bindings);
            boolean hasNotes = !notes.isEmpty();
            boolean searchMatch = searchActive && searchMatchedKeyIds.contains(def.keyId());

            // 键帽填充色
            int bgColor;
            int borderColor;
            int textColor;
            if (selected) {
                bgColor = s.keySelectedBg();
                borderColor = s.keySelectedBorder();
            } else if (hasConflict) {
                bgColor = s.keyConflictBg();
                borderColor = s.keyConflictBorder();
            } else if (hasGameBind || hasNotes) {
                bgColor = hovered ? s.keyBoundHoverBg() : s.keyBoundBg();
                borderColor = s.keyBoundBorder();
            } else if (hovered) {
                bgColor = s.keyHoverBg();
                borderColor = s.keyHoverBorder();
            } else {
                bgColor = s.keyNormalBg();
                borderColor = s.keyNormalBorder();
            }
            if (searchMatch) {
                borderColor = VanillaStyle.lerpColor(s.keySearchGlow(), 0xFFFFFFFF, pulse);
            }
            textColor = s.keyText();

            if (searchActive && !searchMatch && !selected) {
                bgColor = VanillaStyle.withAlpha(bgColor, 0.45f);
                borderColor = VanillaStyle.withAlpha(borderColor, 0.45f);
            }

            context.fill(kx, ky, kx + kw, ky + kh, bgColor);
            if (kw > 3 && kh > 3) {
                context.fill(kx + 1, ky + 1, kx + kw - 1, ky + 2, 0x35FFFFFF);
            }
            context.outline(kx, ky, kw, kh, borderColor);

            if (searchMatch) {
                int glowAlpha = Math.round((0.35f + 0.55f * pulse) * 255f);
                int glow = (glowAlpha << 24) | (s.keySearchGlow() & 0x00FFFFFF);
                context.outline(kx - 1, ky - 1, kw + 2, kh + 2, glow);
            }

            // 键帽标签文字
            if (searchActive && !searchMatch && !selected) {
                textColor = VanillaStyle.withAlpha(textColor, 0.5f);
            }
            String label = def.label();
            if (this.font.width(label) > kw - 2) {
                label = this.font.plainSubstrByWidth(label, Math.max(4, kw - 2));
            }
            int tx = kx + (kw - this.font.width(label)) / 2;
            int ty = ky + (kh - this.font.lineHeight) / 2;
            context.text(this.font, label, tx, ty, textColor, s.sheetTextShadow());

            // 自定义备忘角标点（右上角小色点）
            if (hasNotes && kw >= 8 && kh >= 8) {
                int dotColor = notes.get(0).colorHex();
                context.fill(kx + kw - 4, ky + 2, kx + kw - 1, ky + 5, dotColor);
            }
            // 同键冲突角标（左上角红点）
            if (hasConflict && kw >= 8 && kh >= 8) {
                context.fill(kx + 2, ky + 2, kx + 4, ky + 4, p.danger());
            }
        }
        return hoveredDef;
    }

    private void drawDetailPanels(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        KeyboardLayout.KeyDef selectedDef = KeyboardLayout.findById(selectedKeyId);
        String keyTitle = selectedDef != null ? selectedDef.fullName() : selectedKeyId;

        // 左栏：游戏内绑定（原版/Fabric + MaLiLib 体系模组）
        VanillaStyle.parchmentPanel(context, leftColX, detailY, leftColW, detailH, 1.0f);
        List<GameBindingInfo> bindings = gameBindingsByKey.getOrDefault(selectedKeyId, List.of());
        Set<String> conflictingSignatures = findConflictingSignatures(bindings);
        String leftTitle = "游戏绑键 [" + keyTitle + "] (" + bindings.size() + ")";
        int leftTitleColor = !conflictingSignatures.isEmpty() ? VanillaStyle.slotDangerColor() : VanillaStyle.slotAccentColor();
        int leftTitleMaxW = bindings.isEmpty() ? leftColW - 12 : leftColW - 68;
        VanillaStyle.drawSlotText(context, this.font, trimText(leftTitle, leftTitleMaxW),
                leftColX + 6, detailY + 6, leftTitleColor);
        context.fill(leftColX + 4, detailY + 20, leftColX + leftColW - 4, detailY + 21, BlockThemeRenderer.style().sheetDivider());

        int listTop = detailY + 24;
        int listBottom = detailY + detailH - 4;
        context.enableScissor(leftColX + 2, listTop, leftColX + leftColW - 2, listBottom);
        try {
            if (bindings.isEmpty()) {
                VanillaStyle.drawSlotCenteredText(context, this.font, "该键位暂无游戏或模组绑定",
                        leftColX + leftColW / 2, listTop + Math.max(8, (listBottom - listTop) / 2 - 4),
                        VanillaStyle.slotMutedTextColor());
            } else {
                for (int i = 0; i < bindings.size(); i++) {
                    int ry = listTop + i * DETAIL_ROW_H - detailLeftScroll;
                    if (ry + DETAIL_ROW_H < listTop || ry > listBottom) {
                        continue;
                    }
                    GameBindingInfo info = bindings.get(i);
                    boolean hovered = mouseX >= leftColX + 4 && mouseX <= leftColX + leftColW - 40
                            && mouseY >= listTop && mouseY <= listBottom
                            && mouseY >= ry && mouseY <= ry + 20;
                    boolean rowConflict = conflictingSignatures.contains(info.comboSignature());
                    int indicator = rowConflict
                            ? VanillaStyle.slotDangerColor()
                            : (info.isMalilib() ? 0xFF0284C7 : VanillaStyle.slotAccentColor());
                    VanillaStyle.listRow(context, leftColX + 2, ry, leftColW - 40, 20, hovered, false, indicator);
                    if (i > 0) {
                        context.fill(leftColX + 6, ry, leftColX + leftColW - 42, ry + 1, BlockThemeRenderer.style().sheetDivider());
                    }
                    String line = info.displayLine();
                    VanillaStyle.drawSlotText(context, this.font, trimText(line, leftColW - 48),
                            leftColX + 8, ry + 6, VanillaStyle.slotTextColor());

                    if (hovered) {
                        List<Component> tip = new ArrayList<>();
                        tip.add(Component.literal(info.actionName()).withStyle(ChatFormatting.WHITE, ChatFormatting.BOLD));
                        tip.add(Component.literal("来源: " + info.categoryName()
                                + (info.isMalilib() ? " (MaLiLib)" : " (游戏/Fabric)"))
                                .withStyle(info.isMalilib() ? ChatFormatting.AQUA : ChatFormatting.GREEN));
                        if (info.isCombo()) {
                            tip.add(Component.literal("组合键: " + info.comboLabel())
                                    .withStyle(ChatFormatting.YELLOW));
                        }
                        if (rowConflict) {
                            tip.add(Component.literal("⚠ 与同键其他绑定冲突").withStyle(ChatFormatting.RED));
                        }
                        context.setComponentTooltipForNextFrame(this.font, tip, mouseX, mouseY);
                    }
                }
            }
        } finally {
            context.disableScissor();
        }

        // 右栏：用户自定义备忘
        VanillaStyle.parchmentPanel(context, rightColX, detailY, rightColW, detailH, 1.0f);
        List<KeyBindingNote> notes = noteStore.notesForKey(selectedKeyId);
        VanillaStyle.drawSlotText(context, this.font, "自定义备忘 (" + notes.size() + ")",
                rightColX + 6, detailY + 6, VanillaStyle.slotAccentColor());
        context.fill(rightColX + 4, detailY + 20, rightColX + rightColW - 4, detailY + 21, BlockThemeRenderer.style().sheetDivider());

        context.enableScissor(rightColX + 2, listTop, rightColX + rightColW - 2, listBottom);
        try {
            if (notes.isEmpty()) {
                VanillaStyle.drawSlotCenteredText(context, this.font, "暂无自定义备忘，点击右上角新增",
                        rightColX + rightColW / 2, listTop + Math.max(8, (listBottom - listTop) / 2 - 4),
                        VanillaStyle.slotMutedTextColor());
            } else {
                for (int i = 0; i < notes.size(); i++) {
                    int ry = listTop + i * DETAIL_ROW_H - detailRightScroll;
                    if (ry + DETAIL_ROW_H < listTop || ry > listBottom) {
                        continue;
                    }
                    KeyBindingNote note = notes.get(i);
                    boolean hovered = mouseX >= rightColX + 4 && mouseX <= rightColX + rightColW - 66
                            && mouseY >= listTop && mouseY <= listBottom
                            && mouseY >= ry && mouseY <= ry + 20;
                    VanillaStyle.listRow(context, rightColX + 2, ry, rightColW - 68, 20,
                            hovered, false, note.colorHex());
                    if (i > 0) {
                        context.fill(rightColX + 6, ry, rightColX + rightColW - 70, ry + 1, BlockThemeRenderer.style().sheetDivider());
                    }

                    String prefix = note.formatModifiersPrefix();
                    String tag = note.categoryTag().isEmpty() ? "" : " [" + note.categoryTag() + "]";
                    String text = prefix + note.customTitle() + tag;
                    VanillaStyle.drawSlotText(context, this.font, trimText(text, rightColW - 78),
                            rightColX + 8, ry + 6, VanillaStyle.slotTextColor());

                    if (hovered && !note.description().isEmpty()) {
                        context.setTooltipForNextFrame(Component.literal(note.description()), mouseX, mouseY);
                    }
                }
            }
        } finally {
            context.disableScissor();
        }
    }

    private void queueKeyTooltip(GuiGraphicsExtractor context, KeyboardLayout.KeyDef def, int mouseX, int mouseY) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal(def.fullName() + " (" + def.keyId() + ")")
                .withStyle(ChatFormatting.WHITE, ChatFormatting.BOLD));
        List<GameBindingInfo> bindings = gameBindingsByKey.getOrDefault(def.keyId(), List.of());
        if (hasConflict(bindings)) {
            lines.add(Component.literal("⚠ 存在同键冲突绑定").withStyle(ChatFormatting.RED));
        }
        int shown = 0;
        for (GameBindingInfo b : bindings) {
            if (shown++ >= 5) {
                lines.add(Component.literal("… 其余 " + (bindings.size() - 5) + " 项请点击查看")
                        .withStyle(ChatFormatting.DARK_GRAY));
                break;
            }
            lines.add(Component.literal("• " + b.displayLine())
                    .withStyle(b.isMalilib() ? ChatFormatting.AQUA : ChatFormatting.GREEN));
        }
        List<KeyBindingNote> notes = noteStore.notesForKey(def.keyId());
        for (KeyBindingNote note : notes) {
            String combo = note.modifiers().isEmpty() ? "" : note.formatCombo(def.label()) + ": ";
            lines.add(Component.literal("★ " + combo + note.customTitle())
                    .withStyle(ChatFormatting.GREEN));
        }
        if (bindings.isEmpty() && notes.isEmpty()) {
            lines.add(Component.literal("未绑定（点击可添加自定义备忘）").withStyle(ChatFormatting.GRAY));
        }
        context.setComponentTooltipForNextFrame(this.font, lines, mouseX, mouseY);
    }

    private String trimText(String text, int maxW) {
        if (text == null || maxW <= 0 || this.font.width(text) <= maxW) {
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

    @Override
    public boolean isInGameUi() {
        return this.minecraft != null && this.minecraft.level != null;
    }
}
