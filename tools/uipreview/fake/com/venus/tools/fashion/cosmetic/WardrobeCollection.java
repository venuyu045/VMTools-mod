package com.venus.tools.fashion.cosmetic;

import java.util.ArrayList;
import java.util.List;

/**
 * UI 预览器用的 {@link WardrobeCollection} 可控替身。
 */
public final class WardrobeCollection {

    private static final WardrobeCollection INSTANCE = new WardrobeCollection();

    private boolean linked = true;
    private boolean loaded = true;
    private final List<Entry> entries = new ArrayList<>();

    public static WardrobeCollection getInstance() {
        return INSTANCE;
    }

    public void setFixtures(boolean linked, boolean loaded, List<Entry> list) {
        this.linked = linked;
        this.loaded = loaded;
        this.entries.clear();
        if (list != null) {
            this.entries.addAll(list);
        }
    }

    public boolean linked() {
        return linked;
    }

    public boolean loaded() {
        return loaded;
    }

    public List<Entry> entries() {
        return entries;
    }

    public int size() {
        return entries.size();
    }

    public int missingCount() {
        int count = 0;
        for (Entry e : entries) {
            if (e.missing()) {
                count++;
            }
        }
        return count;
    }

    public boolean usable() {
        return linked && loaded;
    }

    public boolean contains(String cosmeticId) {
        return findEntry(cosmeticId) != null;
    }

    public boolean isMissing(String cosmeticId) {
        Entry e = findEntry(cosmeticId);
        return e != null && e.missing();
    }

    public Entry findEntry(String cosmeticId) {
        if (cosmeticId == null) {
            return null;
        }
        for (Entry e : entries) {
            if (e.cosmeticId().equalsIgnoreCase(cosmeticId)) {
                return e;
            }
        }
        return null;
    }

    public void clear() {
        entries.clear();
    }

    public record Entry(String cosmeticId, String name, String categoryKey, String packId, boolean missing) {
        public Entry(String cosmeticId, String name, String categoryKey, String packId) {
            this(cosmeticId, name, categoryKey, packId, false);
        }
    }
}
