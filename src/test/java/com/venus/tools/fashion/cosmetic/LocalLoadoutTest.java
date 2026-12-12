package com.venus.tools.fashion.cosmetic;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link LocalLoadout} 槽位规范化、版本号递增与穿脱逻辑的纯单元测试。
 */
class LocalLoadoutTest {

    private LocalLoadout loadout;

    @BeforeEach
    void setUp() {
        loadout = LocalLoadout.getInstance();
        loadout.clear();
    }

    @AfterEach
    void tearDown() {
        loadout.clear();
    }

    @Test
    void wearAndGetAndUnwearShouldNormalizeSlotCaseAndTrim() {
        long rev0 = loadout.revision();
        loadout.wear("  HAT ", "pack:crown");
        long rev1 = loadout.revision();
        assertTrue(rev1 > rev0, "穿戴成功应递增 revision");

        assertEquals("pack:crown", loadout.get("hat"));
        assertEquals("pack:crown", loadout.get("HAT"));
        assertEquals("pack:crown", loadout.get(" Hat "));

        String removed = loadout.unwear("HaT");
        assertEquals("pack:crown", removed);
        assertNull(loadout.get("hat"));
        assertTrue(loadout.revision() > rev1, "脱下存在槽位应递增 revision");
    }

    @Test
    void unwearMissingOrBlankShouldNotBumpRevision() {
        loadout.wear("wings", "pack:angel");
        long rev = loadout.revision();

        assertNull(loadout.unwear("cape"));
        assertNull(loadout.unwear("   "));
        assertNull(loadout.unwear(null));
        assertEquals(rev, loadout.revision(), "未实际移除任何装备时不应递增 revision");
    }

    @Test
    void clearAndReplaceAllShouldManageRevisionAndFilterInvalidEntries() {
        Map<String, String> dirty = new LinkedHashMap<>();
        dirty.put("  CAPE ", "pack:royal_cape");
        dirty.put("bad\nslot", "pack:illegal");
        dirty.put("wings", "pack:bad\u0000id");
        dirty.put("", "pack:empty_slot");

        long rev0 = loadout.revision();
        loadout.replaceAll(dirty);
        long rev1 = loadout.revision();
        assertTrue(rev1 > rev0, "replaceAll 写入有效穿戴应递增 revision");

        Map<String, String> snap = loadout.snapshot();
        assertEquals(1, snap.size());
        assertEquals("pack:royal_cape", snap.get("cape"));

        loadout.clear();
        long rev2 = loadout.revision();
        assertTrue(rev2 > rev1, "非空 clear 应递增 revision");

        loadout.clear();
        assertEquals(rev2, loadout.revision(), "空状态下再次 clear 不应重复递增 revision");
    }
}
