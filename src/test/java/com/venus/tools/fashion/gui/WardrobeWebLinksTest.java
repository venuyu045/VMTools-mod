package com.venus.tools.fashion.gui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link WardrobeWebLinks} 的纯逻辑单测：从 apiBaseUrl 动态推导站点根 / 时装中心外链，
 * 以及外链 scheme 白名单校验。
 */
class WardrobeWebLinksTest {

    @Test
    void 标准apiBaseUrl应取站点根并拼衣柜地址() {
        assertEquals("https://host", WardrobeWebLinks.siteRoot("https://host/api/fashion"));
        assertEquals("https://host/fashion/wardrobe",
                WardrobeWebLinks.wardrobeUrl("https://host/api/fashion"));
        assertEquals("https://host/fashion/store",
                WardrobeWebLinks.storeUrl("https://host/api/fashion"));
        assertEquals("https://host/fashion/bind",
                WardrobeWebLinks.bindUrl("https://host/api/fashion"));
    }

    @Test
    void api路径只到api也应得到同一站点根() {
        assertEquals("https://host", WardrobeWebLinks.siteRoot("https://host/api"));
        assertEquals("https://host/fashion/wardrobe",
                WardrobeWebLinks.wardrobeUrl("https://host/api"));
    }

    @Test
    void 末尾斜杠与首尾空白应被容忍() {
        assertEquals("https://host", WardrobeWebLinks.siteRoot("  https://host/api/fashion/  "));
        assertEquals("https://host/fashion/wardrobe",
                WardrobeWebLinks.wardrobeUrl("https://host/api/fashion/"));
        assertEquals("https://host/fashion/store",
                WardrobeWebLinks.storeUrl("https://host/api/"));
    }

    @Test
    void 端口应保留且scheme与host统一小写() {
        assertEquals("https://host.example:8443",
                WardrobeWebLinks.siteRoot("HTTPS://Host.Example:8443/api/fashion"));
        assertEquals("http://127.0.0.1:8000/fashion/wardrobe",
                WardrobeWebLinks.wardrobeUrl("http://127.0.0.1:8000/api/fashion"));
    }

    @Test
    void 缺省或非法输入应返回空串而不是抛异常() {
        assertEquals("", WardrobeWebLinks.siteRoot(null));
        assertEquals("", WardrobeWebLinks.siteRoot(""));
        assertEquals("", WardrobeWebLinks.siteRoot("   "));
        assertEquals("", WardrobeWebLinks.wardrobeUrl(null));
        assertEquals("", WardrobeWebLinks.siteRoot("not a url"));
        assertEquals("", WardrobeWebLinks.siteRoot("ftp://host/api/fashion"));
        assertEquals("", WardrobeWebLinks.siteRoot("/api/fashion"));
    }

    @Test
    void scheme白名单只允许http与https() {
        assertTrue(WardrobeWebLinks.isAllowedExternalUrl("http://host/fashion/wardrobe"));
        assertTrue(WardrobeWebLinks.isAllowedExternalUrl("https://host/fashion/wardrobe"));
        assertTrue(WardrobeWebLinks.isAllowedExternalUrl("HTTPS://Host/path"));

        assertFalse(WardrobeWebLinks.isAllowedExternalUrl(null));
        assertFalse(WardrobeWebLinks.isAllowedExternalUrl(""));
        assertFalse(WardrobeWebLinks.isAllowedExternalUrl("javascript:alert(1)"));
        assertFalse(WardrobeWebLinks.isAllowedExternalUrl("file:///etc/passwd"));
        assertFalse(WardrobeWebLinks.isAllowedExternalUrl("data:text/html,hi"));
        assertFalse(WardrobeWebLinks.isAllowedExternalUrl("ftp://host/x"));
        assertFalse(WardrobeWebLinks.isAllowedExternalUrl("/fashion/wardrobe"));
        assertFalse(WardrobeWebLinks.isAllowedExternalUrl("https://"));
    }
}
