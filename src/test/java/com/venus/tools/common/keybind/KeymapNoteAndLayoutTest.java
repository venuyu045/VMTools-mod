package com.venus.tools.common.keybind;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link KeyBindingNote}、{@link KeymapNoteStore} 与 {@link KeyboardLayout} 纯逻辑单元测试。
 */
class KeymapNoteAndLayoutTest {

    @Test
    void keyBindingNoteShouldNormalizeModifiersAndMatchQueries() {
        KeyBindingNote note = new KeyBindingNote(
                " KEY.KEYBOARD.M ",
                "shift + ctrl",
                "灵魂出窍",
                "Tweakeroo 灵魂出窍开关",
                "Tweakeroo",
                0x34D399
        );

        assertEquals("key.keyboard.m", note.keyId());
        assertEquals("CTRL+SHIFT", note.modifiers());
        assertTrue(note.hasCtrl());
        assertFalse(note.hasAlt());
        assertTrue(note.hasShift());
        assertEquals(0xFF34D399, note.colorHex());
        assertEquals("Ctrl + Shift + M", note.formatCombo("M"));
        assertEquals("Ctrl + Shift + ", note.formatModifiersPrefix());

        assertTrue(note.matchesQuery("灵魂出窍"));
        assertTrue(note.matchesQuery("tweakeroo"));
        assertTrue(note.matchesQuery("shift"));
        assertFalse(note.matchesQuery("箱子"));
    }

    @Test
    void keymapNoteStoreShouldPersistMultiModifierNotesAndRecoverFromBackup(@TempDir Path tempDir) throws Exception {
        Path file = tempDir.resolve("keymap_notes.json");
        Path backup = tempDir.resolve("keymap_notes.backup.json");

        KeymapNoteStore store = KeymapNoteStore.load(file, backup);
        assertEquals(0, store.size());

        KeyBindingNote single = new KeyBindingNote("key.keyboard.m", "", "路径点", "打开路径点管理", "VMTools", 0x34D399);
        KeyBindingNote combo = new KeyBindingNote("key.keyboard.m", "CTRL+ALT", "小地图", "切换全屏地图", "Xaero", 0x38BDF8);
        assertTrue(store.addNote(single));
        assertTrue(store.addNote(combo));

        assertTrue(Files.exists(file));
        assertTrue(Files.exists(backup));

        // 重新从磁盘加载，验证多组合备忘均完整保留
        KeymapNoteStore reloaded = KeymapNoteStore.load(file, backup);
        List<KeyBindingNote> mNotes = reloaded.notesForKey("key.keyboard.m");
        assertEquals(2, mNotes.size());
        assertTrue(reloaded.findMatchingKeyIds("小地图").contains("key.keyboard.m"));

        // 更新与删除
        KeyBindingNote edited = new KeyBindingNote("key.keyboard.m", "CTRL+ALT", "大地图", "已更新描述", "Xaero", 0xF59E0B);
        assertTrue(reloaded.updateNote(combo, edited));
        assertEquals("大地图", reloaded.notesForKey("key.keyboard.m").get(1).customTitle());

        assertTrue(reloaded.removeNote(single));
        assertEquals(1, reloaded.size());

        // 破坏主文件后应自动备份损坏文件并回退读取 backup
        Files.writeString(file, "{ broken json !!!");
        KeymapNoteStore recovered = KeymapNoteStore.load(file, backup);
        assertFalse(recovered.allNotes().isEmpty());
        assertTrue(Files.exists(tempDir.resolve("keymap_notes.json.broken")));
    }

    @Test
    void keyboardLayoutShouldCoverFullKeyboardAndMouseWithoutOverlap() {
        List<KeyboardLayout.KeyDef> keys = KeyboardLayout.keys();
        assertTrue(keys.size() >= 100);

        Set<String> seenIds = new HashSet<>();
        for (KeyboardLayout.KeyDef key : keys) {
            assertTrue(seenIds.add(key.keyId()), "重复键位 ID: " + key.keyId());
            assertTrue(key.ux() >= 0f && key.ux() + key.uw() <= KeyboardLayout.TOTAL_UNITS_W + 1e-4f,
                    "键位宽度越界: " + key.keyId());
            assertTrue(key.uy() >= 0f && key.uy() + key.uh() <= KeyboardLayout.TOTAL_UNITS_H + 1e-4f,
                    "键位高度越界: " + key.keyId());
        }

        // 关键原版/鼠标键位均必须存在
        assertNotNull(KeyboardLayout.findById("key.keyboard.escape"));
        assertNotNull(KeyboardLayout.findById("key.keyboard.f12"));
        assertNotNull(KeyboardLayout.findById("key.keyboard.print.screen"));
        assertNotNull(KeyboardLayout.findById("key.keyboard.keypad.enter"));
        assertNotNull(KeyboardLayout.findById("key.mouse.left"));
        assertNotNull(KeyboardLayout.findById("key.mouse.middle"));
        assertNotNull(KeyboardLayout.findById("key.mouse.right"));
        assertNotNull(KeyboardLayout.findById("key.mouse.4"));
        assertNotNull(KeyboardLayout.findById("key.mouse.5"));

        // 验证鼠标点击投影区域互不重叠
        for (int i = 0; i < keys.size(); i++) {
            int[] r1 = KeyboardLayout.toScreenRect(keys.get(i), 10, 10, 20f, 2);
            for (int j = i + 1; j < keys.size(); j++) {
                int[] r2 = KeyboardLayout.toScreenRect(keys.get(j), 10, 10, 20f, 2);
                boolean overlapX = r1[0] < r2[0] + r2[2] && r1[0] + r1[2] > r2[0];
                boolean overlapY = r1[1] < r2[1] + r2[3] && r1[1] + r1[3] > r2[1];
                assertFalse(overlapX && overlapY,
                        "键帽矩形重叠: " + keys.get(i).keyId() + " vs " + keys.get(j).keyId());
            }
        }
    }

    @Test
    void malilibBridgeHelpersShouldConvertMouseCodesAndBuildCombos() {
        assertEquals(1, MalilibKeybindBridge.scanCodeToMouseButton(-99));
        assertEquals(2, MalilibKeybindBridge.scanCodeToMouseButton(-98));
        assertEquals(3, MalilibKeybindBridge.scanCodeToMouseButton(-97));
        assertEquals(4, MalilibKeybindBridge.scanCodeToMouseButton(-96));
        assertEquals(5, MalilibKeybindBridge.scanCodeToMouseButton(-95));
        assertEquals(-1, MalilibKeybindBridge.scanCodeToMouseButton(16));
        assertEquals(-1, MalilibKeybindBridge.scanCodeToMouseButton(-201));

        assertEquals("key.keyboard.m",
                MalilibKeybindBridge.buildComboSignature(List.of("key.keyboard.m")));
        assertEquals("key.keyboard.a+key.keyboard.c",
                MalilibKeybindBridge.buildComboSignature(List.of("key.keyboard.c", "key.keyboard.a")));
        assertEquals("key.keyboard.f+key.keyboard.left.control",
                MalilibKeybindBridge.buildComboSignature(List.of("key.keyboard.left.control", "key.keyboard.f")));

        assertEquals("LCtrl + F",
                MalilibKeybindBridge.buildComboLabel(List.of("key.keyboard.left.control", "key.keyboard.f")));
        assertEquals("Tweakeroo · 通用热键",
                MalilibKeybindBridge.buildDisplayCategory("Tweakeroo", "通用热键"));
        assertEquals("MaLiLib",
                MalilibKeybindBridge.buildDisplayCategory("MaLiLib", "MaLiLib"));
    }
}
