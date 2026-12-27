package com.venus.tools.common.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class FuzzyMatcherTest {

    @Test
    void exactPrefixSubstringPriority() {
        int exact = FuzzyMatcher.matchAny("钻石块", "钻石块", "diamond_block");
        int prefix = FuzzyMatcher.matchAny("钻石", "钻石块", "diamond_block");
        int sub = FuzzyMatcher.matchAny("石", "钻石块", "diamond_block");
        assertTrue(exact > prefix);
        assertTrue(prefix > sub);
        assertTrue(sub > 0);
    }

    @Test
    void supportsChineseAndEnglishSubsequenceFuzzyMatch() {
        int zhScore = FuzzyMatcher.matchAny("钻块", "钻石块", "diamond_block");
        int enScore = FuzzyMatcher.matchAny("dore", "钻石矿石", "diamond_ore");
        assertTrue(zhScore > 0, "钻块应模糊匹配钻石块");
        assertTrue(enScore > 0, "dore 应模糊匹配 diamond_ore");
        assertEquals(FuzzyMatcher.NO_MATCH, FuzzyMatcher.matchAny("岩浆", "钻石块", "diamond_block"));
    }

    @Test
    void supportsMultiTokenCrossFieldMatch() {
        int score = FuzzyMatcher.matchAny("深层 ore", "深层钻石矿石", "deepslate_diamond_ore");
        assertTrue(score > 0);
    }

    @Test
    void supportsSingleCharTypoTolerance() {
        int score = FuzzyMatcher.matchAny("diamnd", "钻石", "diamond");
        assertTrue(score > 0);
    }

    @Test
    void extractsSmartSearchAnchor() {
        assertEquals("钻", FuzzyMatcher.extractSearchAnchor("钻块"));
        assertEquals("repeater", FuzzyMatcher.extractSearchAnchor("redstone repeater"));
        assertEquals("deep", FuzzyMatcher.extractSearchAnchor("deepslate"));
        assertEquals("石", FuzzyMatcher.extractSearchAnchor("石"));
    }
}
