package com.venus.tools.technical.gui;

import com.mojang.blaze3d.platform.InputConstants;
import com.venus.tools.ToolsClient;
import com.venus.tools.common.config.TechnicalSettings;
import com.venus.tools.common.gui.NineSliceRenderer;
import com.venus.tools.common.gui.BlockThemeAssets;
import com.venus.tools.common.gui.BlockThemeRenderer;
import com.venus.tools.common.gui.VanillaStyle;
import com.venus.tools.common.gui.component.ThemedButton;
import com.venus.tools.common.gui.component.ToastWidget;
import com.venus.tools.common.keybind.KeyBindingNote;
import com.venus.tools.common.keybind.ModKeybind;
import com.venus.tools.technical.CustomCommandBind;
import com.venus.tools.technical.TechnicalAssistService;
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
 * 生电辅助：自定义快捷命令管理界面。
 *
 * <p>支持添加多条聊天框消息或斜杠指令（自动区分：{@code /} 开头走 {@code sendCommand}，
 * 其余如 MCDR {@code !!here} 或普通聊天走 {@code sendChat}），并为每条命令独立录制键盘/鼠标/组合快捷键。
 * 所有修改（新增、编辑、删除、开关、录制按键）均<b>即时落盘并热同步快捷键</b>。
 */
public final class CustomCommandsScreen extends Screen {

    private static final int PAD = 10;
    private static final int HEADER_H = 26;
    private static final int FOOTER_H = 30;
    private static final int ROW_H = 30;
    private static final int ROW_GAP = 4;
    private static final int ROW_STEP = ROW_H + ROW_GAP;
    private static final int SCROLL_BAR_W = 5;

    private final Screen parent;
    private final TechnicalSettings settings;

    private int panelX;
    private int panelY;
    private int panelW;
    private int panelH;
    private int listX;
    private int listY;
    private int listW;
    private int listH;
    private int scroll = 0;

    private String capturingId = null;
    private ThemedButton capturingButton = null;
    private final Set<String> captureHeldKeys = new LinkedHashSet<>();
    private final Set<String> capturePeakKeys = new LinkedHashSet<>();
    private final Map<String, ThemedButton> rowKeybindButtons = new LinkedHashMap<>();

    public CustomCommandsScreen(Screen parent) {
        super(Component.literal("自定义快捷命令"));
        this.parent = parent;
        ToolsClient client = ToolsClient.getInstance();
        this.settings = (client != null && client.getConfig() != null)
                ? client.getConfig().getTechnical()
                : new TechnicalSettings();
    }

    @Override
    protected void init() {
        this.clearWidgets();
        this.rowKeybindButtons.clear();
        this.capturingButton = null;

        this.panelW = Math.min(540, Math.max(290, this.width - 20));
        this.panelH = Math.min(340, Math.max(200, this.height - 20));
        this.panelX = Math.max(4, (this.width - panelW) / 2);
        this.panelY = Math.max(4, (this.height - panelH) / 2);

        this.listX = panelX + PAD;
        this.listY = panelY + HEADER_H + 8;
        this.listW = panelW - PAD * 2;
        this.listH = Math.max(60, panelY + panelH - FOOTER_H - 6 - listY);

        List<CustomCommandBind> commands = settings.getCustomCommands();
        int maxScroll = maxScroll(commands.size());
        this.scroll = Math.max(0, Math.min(this.scroll, maxScroll));

        int viewTop = listY + 3;
        int viewBottom = listY + listH - 3;
        for (int i = 0; i < commands.size(); i++) {
            int ry = viewTop + i * ROW_STEP - scroll;
            if (ry >= viewTop && ry + ROW_H <= viewBottom) {
                buildRowWidgets(commands.get(i), ry);
            }
        }

        int footerBtnY = panelY + panelH - FOOTER_H + 5;
        this.addRenderableWidget(ThemedButton.create(
                Component.literal("+ 添加命令"),
                b -> openEditor(null),
                panelX + PAD, footerBtnY, 84, 20).withAccented(true));

        this.addRenderableWidget(ThemedButton.create(
                Component.literal("返回"),
                b -> onClose(),
                panelX + panelW - PAD - 64, footerBtnY, 64, 20));
    }

    private void buildRowWidgets(CustomCommandBind cmd, int ry) {
        int btnH = 20;
        int by = ry + (ROW_H - btnH) / 2;
        int right = listX + listW - 10;

        int delW = 34;
        int editW = 34;
        int runW = 22;
        int toggleW = 24;
        int kbW = Math.min(96, Math.max(66, listW / 5));

        int delX = right - delW;
        this.addRenderableWidget(ThemedButton.create(Component.literal("删除"), b -> {
            settings.getCustomCommands().removeIf(c -> c.getId().equals(cmd.getId()));
            TechnicalAssistService.saveAndSyncKeybinds();
            ToastWidget.showInfo("已删除命令: " + cmd.displayName());
            rebuildWidgets();
        }, delX, by, delW, btnH).withDanger(true));

        int editX = delX - 3 - editW;
        this.addRenderableWidget(ThemedButton.create(Component.literal("编辑"), b -> openEditor(cmd),
                editX, by, editW, btnH));

        int runX = editX - 3 - runW;
        ThemedButton runBtn = ThemedButton.create(Component.literal("▶"), b -> {
            if (!cmd.isEnabled()) {
                ToastWidget.showWarning("该命令当前已停用，请先点击「启」启用");
                return;
            }
            TechnicalAssistService.executeCustomCommand(cmd);
        }, runX, by, runW, btnH);
        runBtn.active = cmd.isEnabled();
        this.addRenderableWidget(runBtn);

        int toggleX = runX - 3 - toggleW;
        boolean on = cmd.isEnabled();
        this.addRenderableWidget(ThemedButton.create(Component.literal(on ? "启" : "停"), b -> {
            cmd.setEnabled(!on);
            TechnicalAssistService.saveAndSyncKeybinds();
            ToastWidget.showInfo("「" + cmd.displayName() + "」已" + (!on ? "启用" : "停用"));
            rebuildWidgets();
        }, toggleX, by, toggleW, btnH).withAccented(on));

        int kbX = toggleX - 3 - kbW;
        boolean capturing = capturingId != null && capturingId.equals(cmd.getId());
        String kbText = capturing ? formatCapturePrompt() : ModKeybind.formatDisplay(cmd.getKeybind());
        ThemedButton kbBtn = ThemedButton.create(Component.literal(kbText), b -> beginCapture(cmd.getId()),
                kbX, by, kbW, btnH).withAccented(capturing);
        rowKeybindButtons.put(cmd.getId(), kbBtn);
        if (capturing) {
            this.capturingButton = kbBtn;
        }
        this.addRenderableWidget(kbBtn);
    }

    private void beginCapture(String id) {
        this.capturingId = id;
        this.captureHeldKeys.clear();
        this.capturePeakKeys.clear();
        rebuildWidgets();
    }

    private void commitCapture() {
        if (capturingId == null) {
            return;
        }
        CustomCommandBind cmd = findById(capturingId);
        if (cmd != null) {
            String normalized = ModKeybind.normalize(String.join("+", capturePeakKeys));
            cmd.setKeybind(normalized);
            TechnicalAssistService.saveAndSyncKeybinds();
            ToastWidget.showSuccess("已绑定「" + cmd.displayName() + "」→ " + ModKeybind.formatDisplay(normalized));
        }
        capturingId = null;
        capturingButton = null;
        captureHeldKeys.clear();
        capturePeakKeys.clear();
        rebuildWidgets();
    }

    private void cancelCapture() {
        capturingId = null;
        capturingButton = null;
        captureHeldKeys.clear();
        capturePeakKeys.clear();
        rebuildWidgets();
    }

    private String formatCapturePrompt() {
        if (capturePeakKeys.isEmpty()) {
            return "> 请按键 (Esc 取消) <";
        }
        return "> " + ModKeybind.formatDisplay(String.join("+", capturePeakKeys)) + " <";
    }

    private CustomCommandBind findById(String id) {
        for (CustomCommandBind cmd : settings.getCustomCommands()) {
            if (cmd.getId().equals(id)) {
                return cmd;
            }
        }
        return null;
    }

    private void openEditor(CustomCommandBind editing) {
        if (this.minecraft != null) {
            this.minecraft.gui.setScreen(new EditCustomCommandScreen(this, settings, editing));
        }
    }

    private int maxScroll(int count) {
        int totalH = count * ROW_STEP;
        return Math.max(0, totalH - (listH - 6));
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (super.mouseScrolled(mouseX, mouseY, scrollX, scrollY)) {
            return true;
        }
        int max = maxScroll(settings.getCustomCommands().size());
        if (max <= 0) {
            return false;
        }
        if (mouseX >= listX && mouseX <= listX + listW && mouseY >= listY && mouseY <= listY + listH) {
            int step = scrollY == 0 ? 0 : (int) Math.copySign(Math.max(1, Math.round(Math.abs(scrollY))), scrollY) * ROW_STEP;
            int next = Math.max(0, Math.min(max, scroll - step));
            if (next != scroll) {
                scroll = next;
                capturingId = null;
                capturingButton = null;
                captureHeldKeys.clear();
                capturePeakKeys.clear();
                rebuildWidgets();
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (capturingId != null) {
            // 若点击的是其他交互控件，取消录制而不误绑定鼠标左键
            if (event.button() == InputConstants.MOUSE_BUTTON_LEFT
                    && (capturingButton == null || !capturingButton.isMouseOver(event.x(), event.y()))) {
                for (var child : this.children()) {
                    if (child instanceof ThemedButton tb && tb != capturingButton
                            && tb.isMouseOver(event.x(), event.y())) {
                        cancelCapture();
                        return super.mouseClicked(event, doubleClick);
                    }
                }
            }
            InputConstants.Key key = InputConstants.Type.MOUSE.getOrCreate(event.button());
            String keyId = KeyBindingNote.normalizeKeyId(key.getName());
            if (!keyId.isEmpty() && capturePeakKeys.size() < ModKeybind.MAX_COMBO_KEYS) {
                captureHeldKeys.add(keyId);
                capturePeakKeys.add(keyId);
                if (capturingButton != null) {
                    capturingButton.setMessage(Component.literal(formatCapturePrompt()));
                }
            }
            return true;
        }
        if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
            for (Map.Entry<String, ThemedButton> e : rowKeybindButtons.entrySet()) {
                ThemedButton btn = e.getValue();
                if (btn != null && btn.isMouseOver(event.x(), event.y())) {
                    CustomCommandBind cmd = findById(e.getKey());
                    if (cmd != null) {
                        cmd.setKeybind("");
                        TechnicalAssistService.saveAndSyncKeybinds();
                        ToastWidget.showInfo("已清空「" + cmd.displayName() + "」的快捷键");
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
        if (capturingId != null) {
            InputConstants.Key key = InputConstants.Type.MOUSE.getOrCreate(event.button());
            String keyId = KeyBindingNote.normalizeKeyId(key.getName());
            captureHeldKeys.remove(keyId);
            if (captureHeldKeys.isEmpty() && !capturePeakKeys.isEmpty()) {
                commitCapture();
            }
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (capturingId != null) {
            if (event.isEscape()) {
                cancelCapture();
                return true;
            }
            InputConstants.Key key = InputConstants.getKey(event);
            String keyId = KeyBindingNote.normalizeKeyId(key.getName());
            if (!keyId.isEmpty() && !"key.keyboard.unknown".equals(keyId)
                    && capturePeakKeys.size() < ModKeybind.MAX_COMBO_KEYS) {
                captureHeldKeys.add(keyId);
                capturePeakKeys.add(keyId);
                if (capturingButton != null) {
                    capturingButton.setMessage(Component.literal(formatCapturePrompt()));
                }
            }
            return true;
        }
        if (event.isEscape()) {
            onClose();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean keyReleased(KeyEvent event) {
        if (capturingId != null) {
            InputConstants.Key key = InputConstants.getKey(event);
            String keyId = KeyBindingNote.normalizeKeyId(key.getName());
            captureHeldKeys.remove(keyId);
            if (captureHeldKeys.isEmpty() && !capturePeakKeys.isEmpty()) {
                commitCapture();
            }
            return true;
        }
        return super.keyReleased(event);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        context.fill(0, 0, this.width, this.height, VanillaStyle.overlayColor());
        NineSliceRenderer.drawPanel(context, panelX, panelY, panelW, panelH, 1.0f);
        NineSliceRenderer.drawHeader(context, panelX, panelY, panelW, HEADER_H, 1.0f);

        VanillaStyle.drawText(context, this.font, "自定义快捷命令", panelX + PAD + 2,
                panelY + (HEADER_H - this.font.lineHeight) / 2, VanillaStyle.textColor());
        String sub = "以 / 开头执行指令 · 其余发送到聊天框（含 !! MCDR）";
        int subW = this.font.width(sub);
        if (panelW >= subW + 130) {
            VanillaStyle.drawText(context, this.font, sub, panelX + panelW - PAD - subW,
                    panelY + (HEADER_H - this.font.lineHeight) / 2, VanillaStyle.mutedTextColor());
        }

        VanillaStyle.parchmentPanel(context, listX, listY, listW, listH, 1.0f);
        List<CustomCommandBind> commands = settings.getCustomCommands();

        context.enableScissor(listX + 2, listY + 2, listX + listW - 2, listY + listH - 2);
        try {
            if (commands.isEmpty()) {
                VanillaStyle.drawSlotCenteredText(context, this.font,
                        "暂无自定义命令，点击左下角「+ 添加命令」创建",
                        listX + listW / 2, listY + listH / 2 - 4, VanillaStyle.slotMutedTextColor());
            } else {
                int viewTop = listY + 3;
                int viewBottom = listY + listH - 3;
                int kbW = Math.min(96, Math.max(66, listW / 5));
                int controlsW = kbW + 24 + 22 + 34 + 34 + 12;
                int maxTextW = Math.max(60, listW - controlsW - 22);
                for (int i = 0; i < commands.size(); i++) {
                    CustomCommandBind cmd = commands.get(i);
                    int ry = viewTop + i * ROW_STEP - scroll;
                    if (ry + ROW_H < listY || ry > listY + listH) {
                        continue;
                    }
                    boolean hovered = mouseX >= listX + 3 && mouseX <= listX + listW - 10
                            && mouseY >= viewTop && mouseY <= viewBottom
                            && mouseY >= ry && mouseY <= ry + ROW_H;
                    int indicator = !cmd.isEnabled() ? VanillaStyle.slotMutedTextColor()
                            : (cmd.isSlashCommand() ? 0xFF4AA8FF : 0xFF55CC88);
                    VanillaStyle.listRow(context, listX + 3, ry, listW - 12, ROW_H, hovered, false, indicator);

                    String tag = (!cmd.isEnabled() ? "[停用] " : "") + (cmd.isSlashCommand() ? "[指令] " : "[聊天] ");
                    int nameColor = cmd.isEnabled() ? VanillaStyle.slotTextColor() : VanillaStyle.slotMutedTextColor();
                    VanillaStyle.drawSlotText(context, this.font,
                            trimText(tag + cmd.displayName(), maxTextW),
                            listX + 10, ry + 5, nameColor);
                    VanillaStyle.drawSlotText(context, this.font,
                            trimText(cmd.getCommand(), maxTextW),
                            listX + 10, ry + 17, VanillaStyle.slotMutedTextColor());
                }
            }
        } finally {
            context.disableScissor();
        }

        int max = maxScroll(commands.size());
        if (max > 0 && listH > 12) {
            int barX = listX + listW - SCROLL_BAR_W - 3;
            int trackY = listY + 3;
            int trackH = listH - 6;
            VanillaStyle.roundedFill(context, barX, trackY, SCROLL_BAR_W, trackH, 2, VanillaStyle.scrollbarBgColor());
            int thumbH = Math.min(trackH, Math.max(10, trackH * trackH / (trackH + max)));
            int thumbY = trackY + (trackH - thumbH) * scroll / max;
            VanillaStyle.roundedFill(context, barX, thumbY, SCROLL_BAR_W, thumbH, 2, VanillaStyle.scrollbarColor());
        }

        int footerTop = panelY + panelH - FOOTER_H;
        VanillaStyle.separator(context, panelX + 6, panelX + panelW - 6, footerTop);
        String hint = "左键录制（支持组合键）· Esc/右键清空 · 修改即时生效";
        int hintX = panelX + PAD + 92;
        int maxHintW = Math.max(40, panelX + panelW - PAD - 72 - hintX);
        VanillaStyle.drawText(context, this.font, trimText(hint, maxHintW), hintX,
                footerTop + (FOOTER_H - this.font.lineHeight) / 2, VanillaStyle.mutedTextColor());

        super.extractRenderState(context, mouseX, mouseY, delta);
        ToastWidget.render(context, this.width, this.height);
    }

    private String trimText(String text, int maxW) {
        if (text == null || this.font.width(text) <= maxW) {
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

    /** 新增 / 编辑单条自定义快捷命令弹窗。 */
    private static final class EditCustomCommandScreen extends Screen {
        private static final int PANEL_W = 316;
        private static final int PANEL_H = 186;
        private static final int HEADER_H = 24;
        private static final int PAD = 12;

        private final Screen parent;
        private final TechnicalSettings settings;
        private final CustomCommandBind editing;

        private int panelX;
        private int panelY;
        private EditBox nameField;
        private EditBox commandField;
        private String draftKeybind;
        private boolean capturing = false;
        private ThemedButton keybindBtn;
        private final Set<String> held = new LinkedHashSet<>();
        private final Set<String> peak = new LinkedHashSet<>();

        EditCustomCommandScreen(Screen parent, TechnicalSettings settings, CustomCommandBind editing) {
            super(Component.literal(editing == null ? "添加自定义命令" : "编辑自定义命令"));
            this.parent = parent;
            this.settings = settings;
            this.editing = editing;
            this.draftKeybind = editing == null ? "" : editing.getKeybind();
        }

        @Override
        protected void init() {
            this.clearWidgets();
            this.panelX = Math.max(4, (this.width - PANEL_W) / 2);
            this.panelY = Math.max(4, (this.height - PANEL_H) / 2);
            BlockThemeAssets.BlockThemeStyle s = BlockThemeRenderer.style();

            int labelW = 54;
            int fieldX = panelX + PAD + labelW;
            int fieldW = PANEL_W - PAD * 2 - labelW;

            String prevName = nameField != null ? nameField.getValue() : (editing == null ? "" : editing.getName());
            String prevCmd = commandField != null ? commandField.getValue() : (editing == null ? "" : editing.getCommand());

            this.nameField = new EditBox(this.font, fieldX + 4, panelY + 42,
                    fieldW - 8, 11, Component.literal("备注名称"));
            nameField.setBordered(false);
            nameField.setTextColor(s.sheetText());
            nameField.setTextShadow(s.sheetTextShadow());
            nameField.setMaxLength(CustomCommandBind.MAX_NAME_LENGTH);
            nameField.setValue(prevName);
            this.addRenderableWidget(nameField);

            this.commandField = new EditBox(this.font, fieldX + 4, panelY + 70,
                    fieldW - 8, 11, Component.literal("命令内容"));
            commandField.setBordered(false);
            commandField.setTextColor(s.sheetText());
            commandField.setTextShadow(s.sheetTextShadow());
            commandField.setMaxLength(CustomCommandBind.MAX_COMMAND_LENGTH);
            commandField.setValue(prevCmd);
            this.addRenderableWidget(commandField);

            String kbLabel = capturing ? formatPrompt() : ModKeybind.formatDisplay(draftKeybind);
            this.keybindBtn = ThemedButton.create(Component.literal(kbLabel), b -> {
                capturing = true;
                held.clear();
                peak.clear();
                nameField.setFocused(false);
                commandField.setFocused(false);
                rebuildWidgets();
            }, fieldX, panelY + 112, fieldW, 20).withAccented(capturing);
            this.addRenderableWidget(keybindBtn);

            int btnY = panelY + PANEL_H - 30;
            this.addRenderableWidget(ThemedButton.create(
                    Component.literal("保存"),
                    b -> save(),
                    panelX + PAD, btnY, 84, 20).withAccented(true));
            this.addRenderableWidget(ThemedButton.create(
                    Component.literal("取消"),
                    b -> onClose(),
                    panelX + PANEL_W - PAD - 68, btnY, 68, 20));
        }

        private void save() {
            String cmdText = commandField == null ? "" : commandField.getValue().trim();
            if (!CustomCommandBind.isValidCommandText(cmdText)) {
                ToastWidget.showError("命令内容不能为空且不能含非法控制字符");
                return;
            }
            String name = nameField == null ? "" : nameField.getValue().trim();
            if (editing != null) {
                editing.setName(name);
                editing.setCommand(cmdText);
                editing.setKeybind(draftKeybind);
                editing.sanitize();
            } else {
                CustomCommandBind created = new CustomCommandBind(null, name, cmdText, draftKeybind, true);
                created.sanitize();
                settings.getCustomCommands().add(created);
            }
            TechnicalAssistService.saveAndSyncKeybinds();
            ToastWidget.showSuccess("自定义命令已保存并生效");
            onClose();
        }

        private String formatPrompt() {
            if (peak.isEmpty()) {
                return "> 请按键 (Esc 清空) <";
            }
            return "> " + ModKeybind.formatDisplay(String.join("+", peak)) + " <";
        }

        @Override
        public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
            if (capturing) {
                InputConstants.Key key = InputConstants.Type.MOUSE.getOrCreate(event.button());
                String keyId = KeyBindingNote.normalizeKeyId(key.getName());
                if (!keyId.isEmpty() && peak.size() < ModKeybind.MAX_COMBO_KEYS) {
                    held.add(keyId);
                    peak.add(keyId);
                    if (keybindBtn != null) {
                        keybindBtn.setMessage(Component.literal(formatPrompt()));
                    }
                }
                return true;
            }
            if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT
                    && keybindBtn != null && keybindBtn.isMouseOver(event.x(), event.y())) {
                draftKeybind = "";
                rebuildWidgets();
                return true;
            }
            return super.mouseClicked(event, doubleClick);
        }

        @Override
        public boolean mouseReleased(MouseButtonEvent event) {
            if (capturing) {
                InputConstants.Key key = InputConstants.Type.MOUSE.getOrCreate(event.button());
                held.remove(KeyBindingNote.normalizeKeyId(key.getName()));
                if (held.isEmpty() && !peak.isEmpty()) {
                    draftKeybind = ModKeybind.normalize(String.join("+", peak));
                    capturing = false;
                    held.clear();
                    peak.clear();
                    rebuildWidgets();
                }
                return true;
            }
            return super.mouseReleased(event);
        }

        @Override
        public boolean keyPressed(KeyEvent event) {
            if (capturing) {
                if (event.isEscape()) {
                    draftKeybind = "";
                    capturing = false;
                    held.clear();
                    peak.clear();
                    rebuildWidgets();
                    return true;
                }
                InputConstants.Key key = InputConstants.getKey(event);
                String keyId = KeyBindingNote.normalizeKeyId(key.getName());
                if (!keyId.isEmpty() && !"key.keyboard.unknown".equals(keyId)
                        && peak.size() < ModKeybind.MAX_COMBO_KEYS) {
                    held.add(keyId);
                    peak.add(keyId);
                    if (keybindBtn != null) {
                        keybindBtn.setMessage(Component.literal(formatPrompt()));
                    }
                }
                return true;
            }
            if (event.isEscape()) {
                onClose();
                return true;
            }
            if (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER) {
                save();
                return true;
            }
            return super.keyPressed(event);
        }

        @Override
        public boolean keyReleased(KeyEvent event) {
            if (capturing) {
                InputConstants.Key key = InputConstants.getKey(event);
                held.remove(KeyBindingNote.normalizeKeyId(key.getName()));
                if (held.isEmpty() && !peak.isEmpty()) {
                    draftKeybind = ModKeybind.normalize(String.join("+", peak));
                    capturing = false;
                    held.clear();
                    peak.clear();
                    rebuildWidgets();
                }
                return true;
            }
            return super.keyReleased(event);
        }

        @Override
        public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
            context.fill(0, 0, this.width, this.height, VanillaStyle.overlayColor());
            NineSliceRenderer.drawPanel(context, panelX, panelY, PANEL_W, PANEL_H, 1.0f);
            NineSliceRenderer.drawHeader(context, panelX, panelY, PANEL_W, HEADER_H, 1.0f);
            VanillaStyle.drawCenteredText(context, this.font,
                    editing == null ? "添加自定义命令" : "编辑自定义命令",
                    panelX + PANEL_W / 2, panelY + 8, VanillaStyle.textColor());

            BlockThemeAssets.BlockThemeStyle s = BlockThemeRenderer.style();
            int labelW = 54;
            int fieldX = panelX + PAD + labelW;
            int fieldW = PANEL_W - PAD * 2 - labelW;
            BlockThemeRenderer.drawSheetField(context, fieldX, panelY + 37, fieldW, 18,
                    nameField != null && nameField.isFocused(), 1.0f);
            BlockThemeRenderer.drawSheetField(context, fieldX, panelY + 65, fieldW, 18,
                    commandField != null && commandField.isFocused(), 1.0f);

            VanillaStyle.drawText(context, this.font, "备注：", panelX + PAD, panelY + 42, VanillaStyle.textColor());
            VanillaStyle.drawText(context, this.font, "命令：", panelX + PAD, panelY + 70, VanillaStyle.textColor());
            VanillaStyle.drawText(context, this.font,
                    "提示：以 / 开头执行指令，其余直接发送到聊天框（如 !!here）",
                    panelX + PAD, panelY + 93, VanillaStyle.mutedTextColor());
            VanillaStyle.drawText(context, this.font, "快捷键：", panelX + PAD, panelY + 117, VanillaStyle.textColor());

            VanillaStyle.separator(context, panelX + 6, panelX + PANEL_W - 6, panelY + PANEL_H - 38);
            super.extractRenderState(context, mouseX, mouseY, delta);

            // 统一由当前主题无阴影/按底色绘制空输入框占位提示，规避 MC 26.3 EditBox.hint 硬编码投影重影
            if (nameField != null && nameField.getValue().isEmpty() && !nameField.isFocused()) {
                VanillaStyle.drawSlotText(context, this.font, "例如：快速备份 / 查坐标",
                        fieldX + 4, panelY + 42, s.sheetMuted());
            }
            if (commandField != null && commandField.getValue().isEmpty() && !commandField.isFocused()) {
                VanillaStyle.drawSlotText(context, this.font, "例如：!!here 或 /tick rate 20",
                        fieldX + 4, panelY + 70, s.sheetMuted());
            }

            ToastWidget.render(context, this.width, this.height);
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
}
