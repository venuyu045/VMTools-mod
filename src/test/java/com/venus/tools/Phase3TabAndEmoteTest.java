package com.venus.tools;

import com.google.gson.JsonParser;
import com.venus.tools.common.config.CommonSettings;
import com.venus.tools.common.config.ConfigEntry;
import com.venus.tools.common.config.TabPrefixMode;
import com.venus.tools.common.config.ToolsConfig;
import com.venus.tools.common.config.ToolsConfigModel;
import com.venus.tools.emote.EmoteData;
import com.venus.tools.emote.EmoteRegistry;
import com.venus.tools.emote.EmoteRelay;
import com.venus.tools.emote.EmoteStore;
import com.venus.tools.presence.PlayerPresence;
import com.venus.tools.presence.PresenceService;
import com.venus.tools.tab.EnhancedTabOverlay;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Phase 3（5.6.0）纯逻辑单元测试：
 * 在线玩家 Bot/AFK 解析、增强 Tab 分组排序与命令模板、表情存储/动画/自定义精灵图与中继解码。
 */
class Phase3TabAndEmoteTest {

    @Test
    void presenceUrlDerivationShouldHandleFashionAndPingUrls() {
        assertEquals("https://www.venusyu045.cn/api/bluemap/players",
                PresenceService.derivePlayersUrl("https://www.venusyu045.cn/api/fashion", ""));
        assertEquals("https://example.com/api/bluemap/players",
                PresenceService.derivePlayersUrl("", "https://example.com/api/ping/"));
        assertEquals("", PresenceService.derivePlayersUrl("", ""));
    }

    @Test
    void presenceResponseShouldParseBotsAndAfk() {
        String json = """
                {
                  "players": [
                    {
                      "uuid": "11111111-1111-1111-1111-111111111111",
                      "name": "VenusYu",
                      "world": "world",
                      "afk": true,
                      "afkSince": 1000000,
                      "isBot": false,
                      "botOwner": null
                    },
                    {
                      "uuid": "22222222-2222-2222-2222-222222222222",
                      "name": "mf-001",
                      "world": "world",
                      "afk": false,
                      "isBot": true,
                      "botOwner": "venus"
                    }
                  ],
                  "botOwners": {
                    "mf-001": "venus",
                    "mf-002": "gxko"
                  }
                }
                """;
        PresenceService.Snapshot snap = PresenceService.parsePresenceResponse(json, 2000000L);
        assertNotNull(snap);
        PlayerPresence human = snap.byLowerName().get("venusyu");
        assertNotNull(human);
        assertTrue(human.afk());
        assertFalse(human.bot());
        assertEquals("16m", human.formatAfkDuration(1000000L + 16 * 60_000L));

        PlayerPresence bot = snap.byUuid().get(UUID.fromString("22222222-2222-2222-2222-222222222222"));
        assertNotNull(bot);
        assertTrue(bot.bot());
        assertEquals("venus", bot.botOwner());
        assertEquals("gxko", snap.botOwnersByLowerName().get("mf-002"));
    }

    @Test
    void enhancedTabShouldGroupBotsAndFormatTeleportCommand() {
        assertEquals("/tpa Steve", EnhancedTabOverlay.formatQuickTeleportCommand("/tpa {player}", "Steve"));
        assertEquals("/tp Steve", EnhancedTabOverlay.formatQuickTeleportCommand("/tp", "Steve"));
        assertEquals("/tpa Alice", EnhancedTabOverlay.formatQuickTeleportCommand("", "Alice"));

        EnhancedTabOverlay.EntryModel afkHuman = new EnhancedTabOverlay.EntryModel(
                UUID.randomUUID(), "Bob", Component.literal("Bob"), 40, null,
                new PlayerPresence(null, "Bob", "world", true, 1000L, false, ""));
        EnhancedTabOverlay.EntryModel activeHuman = new EnhancedTabOverlay.EntryModel(
                UUID.randomUUID(), "Alice", Component.literal("Alice"), 20, null,
                new PlayerPresence(null, "Alice", "world", false, null, false, ""));
        EnhancedTabOverlay.EntryModel bot = new EnhancedTabOverlay.EntryModel(
                UUID.randomUUID(), "mf-001", Component.literal("mf-001"), 5, null,
                new PlayerPresence(null, "mf-001", "world", false, null, true, "venus"));

        EnhancedTabOverlay.ClassifiedLists grouped =
                EnhancedTabOverlay.classifyAndSort(List.of(afkHuman, bot, activeHuman), true);
        assertEquals(2, grouped.humans().size());
        assertEquals("Alice", grouped.humans().get(0).name());
        assertEquals("Bob", grouped.humans().get(1).name());
        assertEquals(1, grouped.bots().size());
        assertEquals("mf-001", grouped.bots().get(0).name());
    }

    @Test
    void emoteStoreAndRelayDecoderShouldTrackExpirationAndPopAnimation() {
        EmoteStore store = new EmoteStore();
        UUID uuid = UUID.fromString("11111111-1111-1111-1111-111111111111");
        EmoteData.ActiveEmote active = new EmoteData.ActiveEmote(
                "e1", uuid, "Alice", "minecraft:overworld", "wave", 1000L, 4500L);
        store.put(active);

        assertNotNull(store.getActive(uuid, 2000L));
        assertTrue(active.popScale(1100L) > 0.3f);
        assertEquals(1.0f, active.fadeAlpha(2000L), 0.001f);
        assertTrue(active.fadeAlpha(4400L) < 0.3f);
        assertNull(store.getActive(uuid, 4600L));

        String json = """
                {
                  "seq": 3,
                  "serverTime": 5000,
                  "emotes": [
                    {
                      "seq": 3,
                      "id": "abc",
                      "player": { "uuid": "11111111-1111-1111-1111-111111111111", "name": "Alice" },
                      "dimension": "minecraft:overworld",
                      "emoteId": "heart",
                      "durationMs": 3500,
                      "serverTime": 5000,
                      "expiresAt": 8500
                    }
                  ]
                }
                """;
        List<EmoteData.ActiveEmote> decoded =
                EmoteRelay.decodeEmotes(JsonParser.parseString(json).getAsJsonObject(), 0L);
        assertEquals(1, decoded.size());
        assertEquals("heart", decoded.get(0).emoteId());
        assertEquals(uuid, decoded.get(0).playerUuid());
    }

    @Test
    void emoteRegistryShouldDetectCustomPngAndSpriteSheets(@TempDir Path tempDir) throws IOException {
        Path staticPng = tempDir.resolve("party.png");
        Files.write(staticPng, minimalPngHeader(64, 64));

        Path spritePng = tempDir.resolve("wave.png");
        Files.write(spritePng, minimalPngHeader(64, 256)); // 4 vertical frames

        assertEquals(1, EmoteRegistry.detectVerticalFrames(staticPng));
        assertEquals(4, EmoteRegistry.detectVerticalFrames(spritePng));

        int total = EmoteRegistry.getInstance().reloadFromDir(tempDir);
        assertEquals(10, total);
        assertNotNull(EmoteRegistry.getInstance().find("party"));
        // 与内置重名的自定义文件自动加 custom_ 前缀避免覆盖内置
        EmoteRegistry.EmoteDef customWave = EmoteRegistry.getInstance().find("custom_wave");
        assertNotNull(customWave);
        assertEquals(4, customWave.frameCount());
    }

    @Test
    void commonSettingsAndConfigModelShouldExposePhase3Entries() {
        CommonSettings common = new CommonSettings();
        common.setTabPresencePollSeconds(2);
        assertEquals(5, common.getTabPresencePollSeconds());
        common.setEmoteDurationMs(99999);
        assertEquals(8000, common.getEmoteDurationMs());

        List<ConfigEntry<?>> entries = ToolsConfigModel.buildEntries(new ToolsConfig(), null, null, null);
        long tabEmoteCount = entries.stream()
                .filter(e -> e.category() == ConfigEntry.TabCategory.TAB_EMOTE)
                .count();
        assertTrue(tabEmoteCount >= 9);
        assertTrue(entries.stream().anyMatch(e -> e.id().equals("tab.prefix_mode")));
    }

    @Test
    void enhancedTabShouldParseMangoServerAndOrgPrefixTags() {
        EnhancedTabOverlay.ParsedTabName parsed = EnhancedTabOverlay.parseTabDisplayName(
                "[main][理想乡]Venus_Yu", "Venus_Yu");
        assertEquals("Venus_Yu", parsed.cleanName());
        assertEquals("main", parsed.serverTag());
        assertEquals("理想乡", parsed.orgTag());
        assertEquals("[main][理想乡]Venus_Yu", parsed.fullDisplay());
        assertEquals(List.of("main", "理想乡"), parsed.tags());

        EnhancedTabOverlay.ParsedTabName colored = EnhancedTabOverlay.parseTabDisplayName(
                "§7[§atest§7] [§b星辰阁§7] §fAlice", "Alice");
        assertEquals("Alice", colored.cleanName());
        assertEquals("test", colored.serverTag());
        assertEquals("星辰阁", colored.orgTag());

        EnhancedTabOverlay.ParsedTabName plain = EnhancedTabOverlay.parseTabDisplayName("Steve", "Steve");
        assertEquals("Steve", plain.cleanName());
        assertEquals("", plain.serverTag());
        assertEquals("", plain.orgTag());
        assertFalse(plain.hasTags());

        assertEquals(TabPrefixMode.HOVER_TOOLTIP, TabPrefixMode.RIGHT_CLICK_DETAIL.next());
        assertEquals(TabPrefixMode.RIGHT_CLICK_DETAIL, TabPrefixMode.HOVER_TOOLTIP.next());
    }

    private static byte[] minimalPngHeader(int width, int height) {
        ByteBuffer buf = ByteBuffer.allocate(24);
        buf.put(new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A});
        buf.putInt(13); // IHDR length
        buf.put(new byte[]{'I', 'H', 'D', 'R'});
        buf.putInt(width);
        buf.putInt(height);
        return buf.array();
    }
}
