package com.venus.tools.emote;

import com.mojang.blaze3d.platform.InputConstants;
import com.venus.tools.ToolsClient;
import com.venus.tools.common.config.ToolsConfig;
import com.venus.tools.common.gui.NineSliceRenderer;
import com.venus.tools.common.gui.ThemePalette;
import com.venus.tools.common.gui.VanillaStyle;
import com.venus.tools.common.gui.component.ThemedButton;
import com.venus.tools.common.gui.component.ToastWidget;
import com.venus.tools.common.keybind.ToolsKeyMappings;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * 径向表情托盘（#7）：
 * <ul>
 *   <li>半透明不遮挡视野，每页 8 个径向槽位，支持翻页与滚轮切换自定义表情页；</li>
 *   <li>支持「按住快捷键滑选松手即发」与「轻点打开后鼠标点击发送」双交互。</li>
 * </ul>
 */
public final class EmoteWheelScreen extends Screen {

    private static final int SLOTS_PER_PAGE = 8;
    private static final int HOLD_SEND_THRESHOLD_MS = 180;
    private static final int NODE_SIZE = 38;
    private static final int CENTER_DEAD_ZONE_SQ = 20 * 20;

    private final long openedAtMs = System.currentTimeMillis();
    private int page = 0;
    private int hoveredSlot = -1;
    private boolean releaseTracked = false;

    public EmoteWheelScreen() {
        super(Component.literal("表情托盘"));
    }

    @Override
    protected void init() {
        this.clearWidgets();
        List<EmoteRegistry.EmoteDef> all = EmoteRegistry.getInstance().all();
        int totalPages = Math.max(1, (all.size() + SLOTS_PER_PAGE - 1) / SLOTS_PER_PAGE);
        page = Math.max(0, Math.min(totalPages - 1, page));

        int cx = this.width / 2;
        int cy = this.height / 2;
        int radius = wheelRadius();
        int bottomY = Math.min(this.height - 42, cy + radius + 28);

        if (totalPages > 1) {
            this.addRenderableWidget(ThemedButton.create(Component.literal("◀"), b -> {
                page = (page - 1 + totalPages) % totalPages;
                rebuildWidgets();
            }, cx - 64, bottomY, 22, 18));

            this.addRenderableWidget(ThemedButton.create(Component.literal("▶"), b -> {
                page = (page + 1) % totalPages;
                rebuildWidgets();
            }, cx + 42, bottomY, 22, 18));
        }

        this.addRenderableWidget(ThemedButton.create(Component.literal("重载表情"), b -> {
            EmoteRegistry.getInstance().invalidateTextures();
            int count = EmoteRegistry.getInstance().reload();
            EmoteRegistry.getInstance().preloadAsync();
            ToastWidget.showSuccess("已加载 " + count + " 个表情");
            rebuildWidgets();
        }, cx - 34, Math.min(this.height - 20, bottomY + 21), 68, 16));
    }

    @Override
    public void tick() {
        super.tick();
        if (releaseTracked) {
            return;
        }
        boolean held = ToolsKeyMappings.isEmoteWheelDown();
        if (!held) {
            releaseTracked = true;
            long heldMs = System.currentTimeMillis() - openedAtMs;
            if (heldMs >= HOLD_SEND_THRESHOLD_MS && hoveredSlot >= 0) {
                sendSlotAndClose(hoveredSlot);
            }
        }
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        // 极轻度透明遮罩，保留游戏视野不被模糊遮挡
        graphics.fill(0, 0, this.width, this.height, 0x2A090C12);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        List<EmoteRegistry.EmoteDef> all = EmoteRegistry.getInstance().all();
        int totalPages = Math.max(1, (all.size() + SLOTS_PER_PAGE - 1) / SLOTS_PER_PAGE);
        page = Math.max(0, Math.min(totalPages - 1, page));
        int start = page * SLOTS_PER_PAGE;
        int end = Math.min(all.size(), start + SLOTS_PER_PAGE);
        List<EmoteRegistry.EmoteDef> pageItems = all.subList(start, end);

        int cx = this.width / 2;
        int cy = this.height / 2;
        int radius = wheelRadius();
        ThemePalette palette = VanillaStyle.palette();

        hoveredSlot = computeHoveredSlot(cx, cy, mouseX, mouseY, pageItems.size());

        // 外环半透明底盘
        int ringHalf = radius + NODE_SIZE / 2 + 10;
        NineSliceRenderer.drawPanel(graphics,
                cx - ringHalf, cy - ringHalf, ringHalf * 2, ringHalf * 2, 0.78f);

        // 中心预览圆盘
        int hubSize = 54;
        NineSliceRenderer.drawSlot(graphics,
                cx - hubSize / 2, cy - hubSize / 2, hubSize, hubSize, 0.92f);

        EmoteRegistry.EmoteDef hoveredDef = (hoveredSlot >= 0 && hoveredSlot < pageItems.size())
                ? pageItems.get(hoveredSlot) : null;

        // 8 方向槽位节点
        for (int i = 0; i < pageItems.size(); i++) {
            EmoteRegistry.EmoteDef def = pageItems.get(i);
            double angle = slotAngle(i, pageItems.size());
            int nx = (int) Math.round(cx + Math.cos(angle) * radius) - NODE_SIZE / 2;
            int ny = (int) Math.round(cy + Math.sin(angle) * radius) - NODE_SIZE / 2;
            boolean active = i == hoveredSlot;
            int bg = active ? palette.accentSoft() : palette.slotBgTop();
            int border = active ? def.accentColor() : palette.slotBorder();
            VanillaStyle.roundedPanel(graphics, nx, ny, NODE_SIZE, NODE_SIZE, 6, bg, bg, border);

            drawEmoteIcon(graphics, def, nx + 7, ny + 4, 24);
            String shortName = def.displayName();
            if (this.font.width(shortName) > NODE_SIZE - 4) {
                shortName = this.font.plainSubstrByWidth(shortName, NODE_SIZE - 10) + "…";
            }
            VanillaStyle.drawCenteredText(graphics, this.font, shortName,
                    nx + NODE_SIZE / 2, ny + NODE_SIZE - 10,
                    active ? palette.textPrimary() : palette.textMuted());
        }

        // 中心提示内容
        if (hoveredDef != null) {
            drawEmoteIcon(graphics, hoveredDef, cx - 12, cy - 17, 24);
            VanillaStyle.drawCenteredText(graphics, this.font, hoveredDef.displayName(),
                    cx, cy + 10, hoveredDef.accentColor());
        } else {
            VanillaStyle.drawCenteredText(graphics, this.font, "选择表情", cx, cy - 8, palette.textPrimary());
            VanillaStyle.drawCenteredText(graphics, this.font, "松手/点击发送", cx, cy + 3, palette.textMuted());
        }

        if (totalPages > 1) {
            int bottomY = Math.min(this.height - 42, cy + radius + 28);
            VanillaStyle.drawCenteredText(graphics, this.font,
                    (page + 1) + " / " + totalPages, cx, bottomY + 5, palette.textPrimary());
        }

        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        ToastWidget.render(graphics);
    }

    private void drawEmoteIcon(GuiGraphicsExtractor graphics, EmoteRegistry.EmoteDef def, int x, int y, int size) {
        EmoteRegistry.ResolvedTexture tex = EmoteRegistry.getInstance().ensureTexture(def.id());
        if (tex == null) {
            VanillaStyle.drawCenteredText(graphics, this.font, def.badgeSymbol(),
                    x + size / 2, y + size / 2 - 4, def.accentColor());
            return;
        }
        int frame = tex.frameIndex(System.currentTimeMillis() - openedAtMs);
        graphics.blit(RenderPipelines.GUI_TEXTURED, tex.textureId(),
                x, y,
                (float) tex.srcX(frame), (float) tex.srcY(frame),
                size, size,
                tex.cellSize(), tex.cellSize(),
                tex.atlasWidth(), tex.atlasHeight(),
                0xFFFFFFFF);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (super.mouseClicked(event, doubleClick)) {
            return true;
        }
        if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
            onClose();
            return true;
        }
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            int cx = this.width / 2;
            int cy = this.height / 2;
            double dx = event.x() - cx;
            double dy = event.y() - cy;
            double distSq = dx * dx + dy * dy;
            double outerLimit = wheelRadius() + NODE_SIZE;
            if (distSq <= 27.0 * 27.0 || distSq > outerLimit * outerLimit) {
                onClose();
                return true;
            }
            List<EmoteRegistry.EmoteDef> all = EmoteRegistry.getInstance().all();
            int start = page * SLOTS_PER_PAGE;
            int count = Math.max(0, Math.min(SLOTS_PER_PAGE, all.size() - start));
            int slot = computeHoveredSlot(cx, cy, event.x(), event.y(), count);
            if (slot >= 0) {
                sendSlotAndClose(slot);
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        List<EmoteRegistry.EmoteDef> all = EmoteRegistry.getInstance().all();
        int totalPages = Math.max(1, (all.size() + SLOTS_PER_PAGE - 1) / SLOTS_PER_PAGE);
        if (totalPages > 1 && scrollY != 0) {
            int dir = scrollY > 0 ? -1 : 1;
            page = (page + dir + totalPages) % totalPages;
            rebuildWidgets();
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.isEscape()) {
            onClose();
            return true;
        }
        // 数字键 1~8 快捷发送当前页表情（空槽不关闭）
        int num = event.key() - InputConstants.KEY_1;
        if (num >= 0 && num < SLOTS_PER_PAGE) {
            List<EmoteRegistry.EmoteDef> all = EmoteRegistry.getInstance().all();
            int start = page * SLOTS_PER_PAGE;
            if (start + num < all.size()) {
                sendSlotAndClose(num);
            }
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean keyReleased(KeyEvent event) {
        if (!releaseTracked && !ToolsKeyMappings.isEmoteWheelDown()) {
            releaseTracked = true;
            long heldMs = System.currentTimeMillis() - openedAtMs;
            int releaseSlot = hoveredSlot;
            if (this.minecraft != null && this.minecraft.mouseHandler != null && this.minecraft.getWindow() != null) {
                List<EmoteRegistry.EmoteDef> all = EmoteRegistry.getInstance().all();
                int count = Math.max(0, Math.min(SLOTS_PER_PAGE, all.size() - page * SLOTS_PER_PAGE));
                releaseSlot = computeHoveredSlot(this.width / 2, this.height / 2,
                        this.minecraft.mouseHandler.getScaledXPos(this.minecraft.getWindow()),
                        this.minecraft.mouseHandler.getScaledYPos(this.minecraft.getWindow()), count);
            }
            if (heldMs >= HOLD_SEND_THRESHOLD_MS && releaseSlot >= 0) {
                sendSlotAndClose(releaseSlot);
                return true;
            }
        }
        return super.keyReleased(event);
    }

    private void sendSlotAndClose(int slotIndex) {
        List<EmoteRegistry.EmoteDef> all = EmoteRegistry.getInstance().all();
        int idx = page * SLOTS_PER_PAGE + slotIndex;
        if (idx >= 0 && idx < all.size()) {
            EmoteService.getInstance().sendEmote(all.get(idx));
        }
        onClose();
    }

    private static int computeHoveredSlot(int cx, int cy, double mx, double my, int count) {
        if (count <= 0) {
            return -1;
        }
        double dx = mx - cx;
        double dy = my - cy;
        if (dx * dx + dy * dy <= CENTER_DEAD_ZONE_SQ) {
            return -1;
        }
        double rawAngle = Math.atan2(dy, dx);
        double bestDist = Double.MAX_VALUE;
        int bestIdx = -1;
        for (int i = 0; i < count; i++) {
            double slotA = slotAngle(i, count);
            double diff = Math.abs(normalizeAngle(rawAngle - slotA));
            if (diff < bestDist) {
                bestDist = diff;
                bestIdx = i;
            }
        }
        return bestIdx;
    }

    private static double slotAngle(int index, int count) {
        return -Math.PI / 2.0 + (2.0 * Math.PI * index) / Math.max(1, count);
    }

    private static double normalizeAngle(double angle) {
        while (angle > Math.PI) angle -= 2.0 * Math.PI;
        while (angle < -Math.PI) angle += 2.0 * Math.PI;
        return angle;
    }

    private int wheelRadius() {
        ToolsClient client = ToolsClient.getInstance();
        ToolsConfig cfg = client == null ? null : client.getConfig();
        return cfg == null ? 72 : cfg.getCommon().getEmoteWheelRadius();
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
