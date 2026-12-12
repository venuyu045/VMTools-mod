package com.venus.tools.fashion.cosmetic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link CosmeticResourceId} 资源路径唯一性与安全字符校验测试。
 */
class CosmeticResourceIdTest {

    @Test
    void distinctSourcesShouldNotCollide() {
        String p1 = CosmeticResourceId.pathFor("packA", "item:1", "texture");
        String p2 = CosmeticResourceId.pathFor("packA", "item_1", "texture");
        String p3 = CosmeticResourceId.pathFor("PackA", "item:1", "texture");
        String p4 = CosmeticResourceId.pathFor("a/b", "c", "model");
        String p5 = CosmeticResourceId.pathFor("a", "b/c", "model");

        assertNotEquals(p1, p2);
        assertNotEquals(p1, p3);
        assertNotEquals(p4, p5);
    }

    @Test
    void pathShouldOnlyContainAllowedIdentifierCharsAndFallbackWhenEmpty() {
        String emptyPath = CosmeticResourceId.pathFor(null, "   ", null);
        assertTrue(emptyPath.startsWith("unknown."));
        assertFalse(emptyPath.contains("/"));

        String tricky = CosmeticResourceId.pathFor("../evil", "a\\b?c", "texture");
        assertTrue(tricky.matches("[a-z0-9/._-]+"));
        assertFalse(tricky.contains("../"), "段内斜杠不应拼成目录穿越");
        assertFalse(tricky.contains("..\\"), "反斜杠应被替换为下划线");
    }

    @Test
    void sameInputsShouldProduceDeterministicPath() {
        String a = CosmeticResourceId.pathFor("default", "wing_ice", "model");
        String b = CosmeticResourceId.pathFor("default", "wing_ice", "model");
        assertEquals(a, b);
    }
}
