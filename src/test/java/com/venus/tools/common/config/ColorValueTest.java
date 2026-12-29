package com.venus.tools.common.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** R11 颜色解析纯函数单测。 */
class ColorValueTest {

    @Test
    void parse_rrggbb_and_aarrggbb() {
        assertEquals(0xFFFF0000, ColorValue.parse("#FF0000"));
        assertEquals(0x80FF0000, ColorValue.parse("#80FF0000"));
        assertEquals(0xFFFF0000, ColorValue.parse("FF0000"));
        assertEquals(0x80FF0000, ColorValue.parse("80FF0000"));
        assertEquals(0xFF00ff00, ColorValue.parse("#00ff00"));
        assertTrue(ColorValue.isValid("#12345678"));
    }

    @Test
    void parse_rejects_invalid() {
        assertEquals(ColorValue.INVALID, ColorValue.parse(null));
        assertEquals(ColorValue.INVALID, ColorValue.parse(""));
        assertEquals(ColorValue.INVALID, ColorValue.parse("   "));
        assertEquals(ColorValue.INVALID, ColorValue.parse("#12345"));
        assertEquals(ColorValue.INVALID, ColorValue.parse("#GGGGGG"));
        assertEquals(ColorValue.INVALID, ColorValue.parse("not-a-color"));
        assertEquals(ColorValue.INVALID, ColorValue.parse("#123456789"));
        assertFalse(ColorValue.isValid("xyz"));
    }

    @Test
    void alpha_helpers() {
        assertEquals(0x80223344, ColorValue.withAlpha(0x11223344, 0x80));
        assertEquals(0x40FFFFFF, ColorValue.multiplyAlpha(0x80FFFFFF, 0.5f));
        assertEquals(0x80FFFFFF, ColorValue.multiplyAlpha(0x80FFFFFF, 1f));
        assertEquals(0x00FFFFFF, ColorValue.multiplyAlpha(0x80FFFFFF, 0f));
        assertEquals(0x80, ColorValue.alphaOf(0x80FFFFFF));
    }

    @Test
    void default_fallback() {
        assertEquals(0x12345678, ColorValue.parseOrDefault(null, 0x12345678));
        assertEquals(0x12345678, ColorValue.parseOrDefault("bad", 0x12345678));
        assertEquals(0xFFFF0000, ColorValue.parseOrDefault("#FF0000", 0x12345678));
        assertNull(ColorValue.normalize("bad"));
        assertEquals("#FFFF0000", ColorValue.normalize("ff0000"));
    }

    @Test
    void preset_colors() {
        assertFalse(ColorValue.presetColors().isEmpty());
        assertTrue(ColorValue.presetColors().stream().anyMatch(p -> "红色".equals(p.name()) && p.argb() == 0xFFFF5555));
        assertTrue(ColorValue.presetColors().stream().anyMatch(p -> "白色".equals(p.name()) && p.argb() == 0xFFFFFFFF));
        assertNotNull(ColorValue.presetColors().get(0).hex());
    }
}
