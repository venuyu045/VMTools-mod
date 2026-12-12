package com.venus.tools.common.keybind;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 全尺寸可视化键盘 + 鼠标按键分区几何模型（标准 104 键 + 5 键鼠标）。
 *
 * <p>纯逻辑坐标系（单位：{@code u}，标准 1×1 键帽为 {@code 1.0u × 1.0u}），
 * 脱离 Minecraft 渲染类即可做几何命中、边界与键位覆盖率单元测试。
 */
public final class KeyboardLayout {

    /** 键盘区域分类。 */
    public enum Zone {
        FUNCTION,
        MAIN,
        NAVIGATION,
        NUMPAD,
        MOUSE
    }

    /** 单个键帽定义（单位坐标）。 */
    public record KeyDef(
            String keyId,
            String label,
            String fullName,
            Zone zone,
            float ux,
            float uy,
            float uw,
            float uh
    ) {
        public boolean isMouse() {
            return zone == Zone.MOUSE;
        }
    }

    /** 总逻辑宽度（单位 u）：主区 15 + 间隙 0.5 + 导航 3 + 间隙 0.5 + 小键盘 4 + 间隙 0.6 + 鼠标 3.2 = 26.8u。 */
    public static final float TOTAL_UNITS_W = 26.8f;
    /** 总逻辑高度（单位 u）：功能行 1 + 间距 0.35 + 主区 5 行 = 6.35u。 */
    public static final float TOTAL_UNITS_H = 6.35f;

    /** 鼠标主体背景框的逻辑坐标（供渲染绘制鼠标轮廓）。 */
    public static final float MOUSE_AREA_UX = 23.6f;
    public static final float MOUSE_AREA_UY = 1.15f;
    public static final float MOUSE_AREA_UW = 3.2f;
    public static final float MOUSE_AREA_UH = 5.2f;

    private static final List<KeyDef> KEYS = buildAllKeys();

    private KeyboardLayout() {
    }

    public static List<KeyDef> keys() {
        return KEYS;
    }

    public static KeyDef findById(String keyId) {
        String normalized = KeyBindingNote.normalizeKeyId(keyId);
        for (KeyDef def : KEYS) {
            if (def.keyId().equals(normalized)) {
                return def;
            }
        }
        return null;
    }

    /** 把归一化坐标投影到屏幕像素矩形（结果：{@code [px, py, pw, ph]}）。 */
    public static int[] toScreenRect(KeyDef def, int originX, int originY, float unitPx, int gapPx) {
        int x = originX + Math.round(def.ux() * unitPx);
        int y = originY + Math.round(def.uy() * unitPx);
        int x2 = originX + Math.round((def.ux() + def.uw()) * unitPx) - gapPx;
        int y2 = originY + Math.round((def.uy() + def.uh()) * unitPx) - gapPx;
        return new int[]{x, y, Math.max(4, x2 - x), Math.max(4, y2 - y)};
    }

    private static List<KeyDef> buildAllKeys() {
        List<KeyDef> list = new ArrayList<>(112);

        // ==================== 1. 功能区（Row 0, y = 0） ====================
        add(list, "key.keyboard.escape", "Esc", "Escape", Zone.FUNCTION, 0f, 0f, 1f, 1f);
        add(list, "key.keyboard.f1", "F1", "F1", Zone.FUNCTION, 2f, 0f, 1f, 1f);
        add(list, "key.keyboard.f2", "F2", "F2", Zone.FUNCTION, 3f, 0f, 1f, 1f);
        add(list, "key.keyboard.f3", "F3", "F3", Zone.FUNCTION, 4f, 0f, 1f, 1f);
        add(list, "key.keyboard.f4", "F4", "F4", Zone.FUNCTION, 5f, 0f, 1f, 1f);
        add(list, "key.keyboard.f5", "F5", "F5", Zone.FUNCTION, 6.5f, 0f, 1f, 1f);
        add(list, "key.keyboard.f6", "F6", "F6", Zone.FUNCTION, 7.5f, 0f, 1f, 1f);
        add(list, "key.keyboard.f7", "F7", "F7", Zone.FUNCTION, 8.5f, 0f, 1f, 1f);
        add(list, "key.keyboard.f8", "F8", "F8", Zone.FUNCTION, 9.5f, 0f, 1f, 1f);
        add(list, "key.keyboard.f9", "F9", "F9", Zone.FUNCTION, 11f, 0f, 1f, 1f);
        add(list, "key.keyboard.f10", "F10", "F10", Zone.FUNCTION, 12f, 0f, 1f, 1f);
        add(list, "key.keyboard.f11", "F11", "F11", Zone.FUNCTION, 13f, 0f, 1f, 1f);
        add(list, "key.keyboard.f12", "F12", "F12", Zone.FUNCTION, 14f, 0f, 1f, 1f);

        // 功能区右侧系统键（导航区上方）
        add(list, "key.keyboard.print.screen", "PrtSc", "Print Screen", Zone.FUNCTION, 15.5f, 0f, 1f, 1f);
        add(list, "key.keyboard.scroll.lock", "ScrLk", "Scroll Lock", Zone.FUNCTION, 16.5f, 0f, 1f, 1f);
        add(list, "key.keyboard.pause", "Pause", "Pause / Break", Zone.FUNCTION, 17.5f, 0f, 1f, 1f);

        // ==================== 2. 主键盘区（y = 1.35 ~ 5.35） ====================
        float y1 = 1.35f;
        add(list, "key.keyboard.grave.accent", "`", "` ~", Zone.MAIN, 0f, y1, 1f, 1f);
        for (int i = 1; i <= 9; i++) {
            add(list, "key.keyboard." + i, String.valueOf(i), "数字 " + i, Zone.MAIN, i, y1, 1f, 1f);
        }
        add(list, "key.keyboard.0", "0", "数字 0", Zone.MAIN, 10f, y1, 1f, 1f);
        add(list, "key.keyboard.minus", "-", "- _", Zone.MAIN, 11f, y1, 1f, 1f);
        add(list, "key.keyboard.equal", "=", "= +", Zone.MAIN, 12f, y1, 1f, 1f);
        add(list, "key.keyboard.backspace", "Bksp", "Backspace", Zone.MAIN, 13f, y1, 2f, 1f);

        float y2 = 2.35f;
        add(list, "key.keyboard.tab", "Tab", "Tab", Zone.MAIN, 0f, y2, 1.5f, 1f);
        String[] row2 = {"q", "w", "e", "r", "t", "y", "u", "i", "o", "p"};
        for (int i = 0; i < row2.length; i++) {
            add(list, "key.keyboard." + row2[i], row2[i].toUpperCase(), row2[i].toUpperCase(),
                    Zone.MAIN, 1.5f + i, y2, 1f, 1f);
        }
        add(list, "key.keyboard.left.bracket", "[", "[ {", Zone.MAIN, 11.5f, y2, 1f, 1f);
        add(list, "key.keyboard.right.bracket", "]", "] }", Zone.MAIN, 12.5f, y2, 1f, 1f);
        add(list, "key.keyboard.backslash", "\\", "\\ |", Zone.MAIN, 13.5f, y2, 1.5f, 1f);

        float y3 = 3.35f;
        add(list, "key.keyboard.caps.lock", "Caps", "Caps Lock", Zone.MAIN, 0f, y3, 1.75f, 1f);
        String[] row3 = {"a", "s", "d", "f", "g", "h", "j", "k", "l"};
        for (int i = 0; i < row3.length; i++) {
            add(list, "key.keyboard." + row3[i], row3[i].toUpperCase(), row3[i].toUpperCase(),
                    Zone.MAIN, 1.75f + i, y3, 1f, 1f);
        }
        add(list, "key.keyboard.semicolon", ";", "; :", Zone.MAIN, 10.75f, y3, 1f, 1f);
        add(list, "key.keyboard.apostrophe", "'", "' \"", Zone.MAIN, 11.75f, y3, 1f, 1f);
        add(list, "key.keyboard.enter", "Enter", "Enter", Zone.MAIN, 12.75f, y3, 2.25f, 1f);

        float y4 = 4.35f;
        add(list, "key.keyboard.left.shift", "LShift", "Left Shift", Zone.MAIN, 0f, y4, 2.25f, 1f);
        String[] row4 = {"z", "x", "c", "v", "b", "n", "m"};
        for (int i = 0; i < row4.length; i++) {
            add(list, "key.keyboard." + row4[i], row4[i].toUpperCase(), row4[i].toUpperCase(),
                    Zone.MAIN, 2.25f + i, y4, 1f, 1f);
        }
        add(list, "key.keyboard.comma", ",", ", <", Zone.MAIN, 9.25f, y4, 1f, 1f);
        add(list, "key.keyboard.period", ".", ". >", Zone.MAIN, 10.25f, y4, 1f, 1f);
        add(list, "key.keyboard.slash", "/", "/ ?", Zone.MAIN, 11.25f, y4, 1f, 1f);
        add(list, "key.keyboard.right.shift", "RShift", "Right Shift", Zone.MAIN, 12.25f, y4, 2.75f, 1f);

        float y5 = 5.35f;
        add(list, "key.keyboard.left.control", "LCtrl", "Left Control", Zone.MAIN, 0f, y5, 1.25f, 1f);
        add(list, "key.keyboard.left.win", "Win", "Left Win/Super", Zone.MAIN, 1.25f, y5, 1.25f, 1f);
        add(list, "key.keyboard.left.alt", "LAlt", "Left Alt", Zone.MAIN, 2.5f, y5, 1.25f, 1f);
        add(list, "key.keyboard.space", "Space", "Space", Zone.MAIN, 3.75f, y5, 6.25f, 1f);
        add(list, "key.keyboard.right.alt", "RAlt", "Right Alt", Zone.MAIN, 10.0f, y5, 1.25f, 1f);
        add(list, "key.keyboard.right.win", "RWin", "Right Win/Super", Zone.MAIN, 11.25f, y5, 1.25f, 1f);
        add(list, "key.keyboard.menu", "Menu", "Menu", Zone.MAIN, 12.5f, y5, 1.25f, 1f);
        add(list, "key.keyboard.right.control", "RCtrl", "Right Control", Zone.MAIN, 13.75f, y5, 1.25f, 1f);

        // ==================== 3. 导航编辑与方向区（x = 15.5） ====================
        float navX = 15.5f;
        add(list, "key.keyboard.insert", "Ins", "Insert", Zone.NAVIGATION, navX, y1, 1f, 1f);
        add(list, "key.keyboard.home", "Home", "Home", Zone.NAVIGATION, navX + 1f, y1, 1f, 1f);
        add(list, "key.keyboard.page.up", "PgUp", "Page Up", Zone.NAVIGATION, navX + 2f, y1, 1f, 1f);

        add(list, "key.keyboard.delete", "Del", "Delete", Zone.NAVIGATION, navX, y2, 1f, 1f);
        add(list, "key.keyboard.end", "End", "End", Zone.NAVIGATION, navX + 1f, y2, 1f, 1f);
        add(list, "key.keyboard.page.down", "PgDn", "Page Down", Zone.NAVIGATION, navX + 2f, y2, 1f, 1f);

        add(list, "key.keyboard.up", "↑", "方向键 上 (Up)", Zone.NAVIGATION, navX + 1f, y4, 1f, 1f);
        add(list, "key.keyboard.left", "←", "方向键 左 (Left)", Zone.NAVIGATION, navX, y5, 1f, 1f);
        add(list, "key.keyboard.down", "↓", "方向键 下 (Down)", Zone.NAVIGATION, navX + 1f, y5, 1f, 1f);
        add(list, "key.keyboard.right", "→", "方向键 右 (Right)", Zone.NAVIGATION, navX + 2f, y5, 1f, 1f);

        // ==================== 4. 小键盘区（x = 19.0） ====================
        float numX = 19.0f;
        add(list, "key.keyboard.num.lock", "Num", "Num Lock", Zone.NUMPAD, numX, y1, 1f, 1f);
        add(list, "key.keyboard.keypad.divide", "/", "小键盘 /", Zone.NUMPAD, numX + 1f, y1, 1f, 1f);
        add(list, "key.keyboard.keypad.multiply", "*", "小键盘 *", Zone.NUMPAD, numX + 2f, y1, 1f, 1f);
        add(list, "key.keyboard.keypad.subtract", "-", "小键盘 -", Zone.NUMPAD, numX + 3f, y1, 1f, 1f);

        add(list, "key.keyboard.keypad.7", "7", "小键盘 7", Zone.NUMPAD, numX, y2, 1f, 1f);
        add(list, "key.keyboard.keypad.8", "8", "小键盘 8", Zone.NUMPAD, numX + 1f, y2, 1f, 1f);
        add(list, "key.keyboard.keypad.9", "9", "小键盘 9", Zone.NUMPAD, numX + 2f, y2, 1f, 1f);
        add(list, "key.keyboard.keypad.add", "+", "小键盘 +", Zone.NUMPAD, numX + 3f, y2, 1f, 2f);

        add(list, "key.keyboard.keypad.4", "4", "小键盘 4", Zone.NUMPAD, numX, y3, 1f, 1f);
        add(list, "key.keyboard.keypad.5", "5", "小键盘 5", Zone.NUMPAD, numX + 1f, y3, 1f, 1f);
        add(list, "key.keyboard.keypad.6", "6", "小键盘 6", Zone.NUMPAD, numX + 2f, y3, 1f, 1f);

        add(list, "key.keyboard.keypad.1", "1", "小键盘 1", Zone.NUMPAD, numX, y4, 1f, 1f);
        add(list, "key.keyboard.keypad.2", "2", "小键盘 2", Zone.NUMPAD, numX + 1f, y4, 1f, 1f);
        add(list, "key.keyboard.keypad.3", "3", "小键盘 3", Zone.NUMPAD, numX + 2f, y4, 1f, 1f);
        add(list, "key.keyboard.keypad.enter", "Ent", "小键盘 Enter", Zone.NUMPAD, numX + 3f, y4, 1f, 2f);

        add(list, "key.keyboard.keypad.0", "0", "小键盘 0", Zone.NUMPAD, numX, y5, 2f, 1f);
        add(list, "key.keyboard.keypad.period", ".", "小键盘 .", Zone.NUMPAD, numX + 2f, y5, 1f, 1f);

        // ==================== 5. 独立鼠标区（x = 23.6 ~ 26.8） ====================
        float mx = MOUSE_AREA_UX + 0.15f;
        add(list, "key.mouse.left", "左键", "鼠标左键 (LMB)", Zone.MOUSE, mx, 1.35f, 1.0f, 2.0f);
        add(list, "key.mouse.middle", "中键", "鼠标中键 (MMB)", Zone.MOUSE, mx + 1.0f, 1.35f, 0.9f, 2.0f);
        add(list, "key.mouse.right", "右键", "鼠标右键 (RMB)", Zone.MOUSE, mx + 1.9f, 1.35f, 1.0f, 2.0f);

        add(list, "key.mouse.4", "侧键4", "鼠标侧键 4 (后退)", Zone.MOUSE, mx, 3.65f, 1.45f, 1.2f);
        add(list, "key.mouse.5", "侧键5", "鼠标侧键 5 (前进)", Zone.MOUSE, mx + 1.45f, 3.65f, 1.45f, 1.2f);

        return Collections.unmodifiableList(list);
    }

    private static void add(List<KeyDef> list, String id, String label, String fullName,
                            Zone zone, float ux, float uy, float uw, float uh) {
        list.add(new KeyDef(id, label, fullName, zone, ux, uy, uw, uh));
    }
}
