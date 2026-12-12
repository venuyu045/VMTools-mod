package com.venus.tools.common.keybind;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.venus.tools.common.path.ToolsPaths;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 全键盘键位记忆备忘持久化仓库（{@code config/toolsmod/keymap_notes.json}）。
 *
 * <p>采用原子写（临时文件 + {@code ATOMIC_MOVE} 降级替换）与写前备份，避免崩溃损坏用户备忘录。
 */
public final class KeymapNoteStore {

    private static final Logger LOGGER = LoggerFactory.getLogger("VMTools/KeymapNotes");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final int CURRENT_VERSION = 1;

    private static KeymapNoteStore instance;

    private final Path file;
    private final Path backupFile;
    private final List<KeyBindingNote> notes = new ArrayList<>();

    public KeymapNoteStore(Path file, Path backupFile) {
        this.file = file;
        this.backupFile = backupFile;
    }

    /** 获取全局单例（首次访问时从默认路径加载）。 */
    public static synchronized KeymapNoteStore getInstance() {
        if (instance == null) {
            instance = loadDefault();
        }
        return instance;
    }

    /** 从默认配置路径加载。 */
    public static KeymapNoteStore loadDefault() {
        return load(ToolsPaths.keymapNotes(), ToolsPaths.keymapNotesBackup());
    }

    /** 从指定路径加载（便于单测隔离文件系统）。 */
    public static KeymapNoteStore load(Path file, Path backupFile) {
        KeymapNoteStore store = new KeymapNoteStore(file, backupFile);
        store.reloadFromDisk();
        return store;
    }

    private static final class FilePayload {
        int version = CURRENT_VERSION;
        List<RawNote> notes = new ArrayList<>();
    }

    private static final class RawNote {
        String keyId;
        String modifiers;
        String customTitle;
        String description;
        String categoryTag;
        int colorHex = KeyBindingNote.DEFAULT_COLOR;
    }

    /** 从磁盘重载（若主文件损坏则尝试回退备份文件，不抛异常）。 */
    public synchronized void reloadFromDisk() {
        notes.clear();
        if (readInto(file)) {
            return;
        }
        if (backupFile != null && Files.exists(backupFile)) {
            LOGGER.warn("键位备忘主文件读取失败，尝试从备份恢复: {}", backupFile);
            readInto(backupFile);
        }
    }

    private boolean readInto(Path source) {
        if (source == null || !Files.exists(source)) {
            return true;
        }
        try {
            String json = Files.readString(source);
            FilePayload payload = GSON.fromJson(json, FilePayload.class);
            if (payload == null || payload.notes == null) {
                return true;
            }
            for (RawNote raw : payload.notes) {
                if (raw == null || raw.keyId == null || raw.keyId.isBlank()) {
                    continue;
                }
                notes.add(new KeyBindingNote(
                        raw.keyId,
                        raw.modifiers,
                        raw.customTitle,
                        raw.description,
                        raw.categoryTag,
                        raw.colorHex == 0 ? KeyBindingNote.DEFAULT_COLOR : raw.colorHex
                ));
            }
            return true;
        } catch (Exception e) {
            LOGGER.error("加载键位备忘失败: {}", source, e);
            backupBroken(source);
            return false;
        }
    }

    private static void backupBroken(Path source) {
        try {
            Path broken = source.resolveSibling(source.getFileName() + ".broken");
            Files.move(source, broken, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ignored) {
        }
    }

    /** 原子写保存（含写前备份）。 */
    public synchronized boolean save() {
        if (file == null) {
            return false;
        }
        Path tmp = null;
        try {
            Path parent = file.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            if (backupFile != null && Files.exists(file)) {
                try {
                    Files.copy(file, backupFile, StandardCopyOption.REPLACE_EXISTING);
                } catch (IOException copyErr) {
                    LOGGER.warn("备份旧键位备忘失败: {}", copyErr.toString());
                }
            }
            FilePayload payload = new FilePayload();
            payload.version = CURRENT_VERSION;
            for (KeyBindingNote note : notes) {
                RawNote raw = new RawNote();
                raw.keyId = note.keyId();
                raw.modifiers = note.modifiers();
                raw.customTitle = note.customTitle();
                raw.description = note.description();
                raw.categoryTag = note.categoryTag();
                raw.colorHex = note.colorHex();
                payload.notes.add(raw);
            }

            tmp = Files.createTempFile(parent != null ? parent : Path.of("."), "keymap_notes-", ".tmp");
            Files.writeString(tmp, GSON.toJson(payload));
            try {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException unsupported) {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
            }
            tmp = null;
            return true;
        } catch (IOException e) {
            LOGGER.error("保存键位备忘失败: {}", file, e);
            return false;
        } finally {
            if (tmp != null) {
                try {
                    Files.deleteIfExists(tmp);
                } catch (IOException ignored) {
                }
            }
        }
    }

    /** 返回所有备忘的只读快照。 */
    public synchronized List<KeyBindingNote> allNotes() {
        return Collections.unmodifiableList(new ArrayList<>(notes));
    }

    /** 返回指定按键 ID 的全部备忘（含不同修饰键组合）。 */
    public synchronized List<KeyBindingNote> notesForKey(String keyId) {
        String normalized = KeyBindingNote.normalizeKeyId(keyId);
        if (normalized.isEmpty()) {
            return List.of();
        }
        List<KeyBindingNote> out = new ArrayList<>();
        for (KeyBindingNote note : notes) {
            if (normalized.equals(note.keyId())) {
                out.add(note);
            }
        }
        return out;
    }

    /** 判断某按键是否存在至少一条自定义备忘。 */
    public synchronized boolean hasNotesForKey(String keyId) {
        String normalized = KeyBindingNote.normalizeKeyId(keyId);
        if (normalized.isEmpty()) {
            return false;
        }
        for (KeyBindingNote note : notes) {
            if (normalized.equals(note.keyId())) {
                return true;
            }
        }
        return false;
    }

    /** 新增一条备忘并立即保存。 */
    public synchronized boolean addNote(KeyBindingNote note) {
        if (note == null || note.keyId().isEmpty()) {
            return false;
        }
        notes.add(note);
        return save();
    }

    /** 更新指定旧条目并立即保存（若旧条目不存在则回退为新增）。 */
    public synchronized boolean updateNote(KeyBindingNote oldNote, KeyBindingNote newNote) {
        if (newNote == null || newNote.keyId().isEmpty()) {
            return false;
        }
        int idx = oldNote == null ? -1 : notes.indexOf(oldNote);
        if (idx >= 0) {
            notes.set(idx, newNote);
        } else {
            notes.add(newNote);
        }
        return save();
    }

    /** 删除一条备忘并立即保存。 */
    public synchronized boolean removeNote(KeyBindingNote note) {
        if (note == null) {
            return false;
        }
        boolean removed = notes.remove(note);
        if (removed) {
            return save();
        }
        return false;
    }

    /** 搜索匹配指定关键词的所有 keyId 集合。 */
    public synchronized Set<String> findMatchingKeyIds(String query) {
        if (query == null || query.isBlank()) {
            return Set.of();
        }
        String lower = query.trim().toLowerCase(Locale.ROOT);
        Set<String> ids = new LinkedHashSet<>();
        for (KeyBindingNote note : notes) {
            if (note.matchesQuery(lower)) {
                ids.add(note.keyId());
            }
        }
        return ids;
    }

    public synchronized int size() {
        return notes.size();
    }
}
