package com.venus.tools.fashion.cosmetic;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link WardrobeCollection} 的归属键 / boundUserId 纯逻辑单测（不依赖 Minecraft 类）。
 *
 * <p>覆盖 R4 的「归属键补 boundUserId」：响应里的 boundUserId 要接得住（缺省安全），
 * 拼进 owner key 后解绑 / 换绑（boundUserId 变化）必须让旧缓存作废。
 */
class WardrobeCollectionOwnerTest {

    @Test
    void 解析应接住boundUserId() {
        JsonObject json = JsonParser.parseString(
                "{\"linked\":true,\"boundUserId\":\"user-9\",\"items\":[]}").getAsJsonObject();
        WardrobeCollection.Parsed parsed = WardrobeCollection.parse(json);
        assertEquals("user-9", parsed.boundUserId());
        assertTrue(parsed.linked());
    }

    @Test
    void 缺省boundUserId应安全为空串() {
        JsonObject json = JsonParser.parseString(
                "{\"linked\":true,\"items\":[]}").getAsJsonObject();
        WardrobeCollection.Parsed parsed = WardrobeCollection.parse(json);
        assertEquals("", parsed.boundUserId());
        assertEquals("", WardrobeCollection.parse(null).boundUserId());
    }

    @Test
    void 未绑定时不采信boundUserId() {
        JsonObject json = JsonParser.parseString(
                "{\"linked\":false,\"boundUserId\":\"stale-user\",\"items\":[]}").getAsJsonObject();
        assertEquals("", WardrobeCollection.parse(json).boundUserId());
    }

    @Test
    void ownerKey顺序固定且全部小写() {
        assertEquals("aaaa-1111|https://host/api/fashion|user-9",
                WardrobeCollection.ownerKey("AAAA-1111", "HTTPS://Host/API/Fashion", "User-9"));
        assertEquals("aaaa-1111|https://host/api/fashion|",
                WardrobeCollection.ownerKey("AAAA-1111", "https://host/api/fashion/", null));
    }

    @Test
    void boundUserId不同的ownerKey应判为换号并丢弃旧缓存() {
        String oldKey = WardrobeCollection.ownerKey("mc-uuid", "https://host/api/fashion", "user-1");
        String newKey = WardrobeCollection.ownerKey("mc-uuid", "https://host/api/fashion", "user-2");
        assertTrue(WardrobeCollection.shouldDiscardForOwner(oldKey, newKey),
                "换绑网站账号（boundUserId 变化）→ 旧衣柜缓存必须作废");
        assertTrue(WardrobeCollection.shouldDiscardForOwner(oldKey,
                        WardrobeCollection.ownerKey("mc-uuid", "https://host/api/fashion", "")),
                "解绑 → boundUserId 变空 → 旧缓存必须作废");
        assertFalse(WardrobeCollection.shouldDiscardForOwner(oldKey, oldKey));
    }

    @Test
    void 无旧owner或新owner未知时不应误丢() {
        String key = WardrobeCollection.ownerKey("mc-uuid", "https://host/api/fashion", "user-1");
        assertFalse(WardrobeCollection.shouldDiscardForOwner("", key));
        assertFalse(WardrobeCollection.shouldDiscardForOwner(null, key));
        assertFalse(WardrobeCollection.shouldDiscardForOwner(key, ""));
        assertFalse(WardrobeCollection.shouldDiscardForOwner(key, null));
    }

    @Test
    void replaceAll应保存boundUserId且clear应清空() {
        WardrobeCollection collection = WardrobeCollection.getInstance();
        collection.clear();
        collection.replaceAll(true, "user-9", List.of());
        assertEquals("user-9", collection.boundUserId());
        collection.clear();
        assertEquals("", collection.boundUserId());
    }
}
