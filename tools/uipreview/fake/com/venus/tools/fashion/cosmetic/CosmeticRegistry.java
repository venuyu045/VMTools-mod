package com.venus.tools.fashion.cosmetic;

import java.util.ArrayList;
import java.util.List;

/**
 * UI 预览器用的 {@link CosmeticRegistry} 可控替身。
 */
public final class CosmeticRegistry {

    private static final CosmeticRegistry INSTANCE = new CosmeticRegistry();

    private final List<CosmeticPack> packs = new ArrayList<>();
    private final List<CosmeticDefinition> all = new ArrayList<>();

    public static CosmeticRegistry getInstance() {
        return INSTANCE;
    }

    public void setFixtures(List<CosmeticPack> newPacks) {
        packs.clear();
        all.clear();
        if (newPacks != null) {
            for (CosmeticPack pack : newPacks) {
                packs.add(pack);
                if (pack.cosmetics() != null) {
                    all.addAll(pack.cosmetics());
                }
            }
        }
    }

    public List<CosmeticPack> packs() {
        return packs;
    }

    public List<CosmeticDefinition> all() {
        return all;
    }

    public int size() {
        return all.size();
    }

    public CosmeticDefinition find(String id) {
        if (id == null) {
            return null;
        }
        for (CosmeticDefinition def : all) {
            if (def.id().equals(id)) {
                return def;
            }
        }
        return null;
    }

    public List<CosmeticDefinition> byCategory(CosmeticCategory category) {
        return all.stream().filter(d -> d.category() == category).toList();
    }
}
