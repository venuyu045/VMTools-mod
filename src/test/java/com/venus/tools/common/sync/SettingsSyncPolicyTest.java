package com.venus.tools.common.sync;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.venus.tools.common.config.ColorSettings;
import com.venus.tools.common.config.ToolsConfig;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** R10 设置同步白名单策略单测：黑名单永不出现在 payload；白名单键全在。 */
class SettingsSyncPolicyTest {

    @Test
    void whitelist_contains_all_36_color_keys_and_core_switches() {
        assertEquals(36, ColorSettings.SYNC_KEYS.size());
        assertEquals(79, SettingsSyncPolicy.SYNC_WHITELIST.size());
        assertTrue(SettingsSyncPolicy.SYNC_WHITELIST.containsAll(ColorSettings.SYNC_KEYS));
        assertTrue(SettingsSyncPolicy.SYNC_WHITELIST.contains("colors.ping.marker.text"));
        assertTrue(SettingsSyncPolicy.SYNC_WHITELIST.contains("colors.worldHighlight.line"));
        assertTrue(SettingsSyncPolicy.SYNC_WHITELIST.contains("common.toastEnabled"));
        assertTrue(SettingsSyncPolicy.SYNC_WHITELIST.contains("waypoint.autoConfirmTeleport"));
        assertTrue(SettingsSyncPolicy.SYNC_WHITELIST.contains("waypoint.freezeEnabled"));
        assertTrue(SettingsSyncPolicy.SYNC_WHITELIST.contains("fashion.wardrobeFilterEnabled"));
        assertTrue(SettingsSyncPolicy.SYNC_WHITELIST.contains("ping.enabled"));
        assertTrue(SettingsSyncPolicy.SYNC_WHITELIST.contains("common.uiTheme"));
        assertTrue(SettingsSyncPolicy.SYNC_WHITELIST.contains("technical.highlightDroppedItems"));
        assertTrue(SettingsSyncPolicy.SYNC_WHITELIST.contains("technical.highlightRenderMode"));
        assertTrue(SettingsSyncPolicy.SYNC_WHITELIST.contains("technical.droppedItemColorHex"));
        assertTrue(SettingsSyncPolicy.SYNC_WHITELIST.contains("ping.highlightTargets"));
        assertFalse(SettingsSyncPolicy.SYNC_WHITELIST.contains("fashion.apiBaseUrl"));
    }

    @Test
    void blacklist_names_apiBaseUrl_token_renderDistance_etc() {
        for (String key : new String[]{
                "fashion.apiBaseUrl", "fashion.authServer", "fashion.renderDistance", "fashion.scale",
                "fashion.refreshIntervalSeconds", "fashion.maxPackCacheMb", "common.uiScale",
                "waypoint.confirmCommand", "ping.apiBaseUrl", "ping.pollTimeoutSeconds"}) {
            assertTrue(SettingsSyncPolicy.SYNC_BLACKLIST.contains(key), "blacklist missing " + key);
            assertFalse(SettingsSyncPolicy.isAllowedKey(key), "must not allow " + key);
        }
        assertTrue(SettingsSyncPolicy.SYNC_BLACKLIST.contains("token"));
        assertTrue(SettingsSyncPolicy.SYNC_BLACKLIST.contains("technical.droppedItemMaxDistance"));
        assertTrue(SettingsSyncPolicy.SYNC_BLACKLIST.contains("technical.customCommands"));
        assertTrue(SettingsSyncPolicy.SYNC_BLACKLIST.contains("common.tutorialCompleted"));
        assertTrue(SettingsSyncPolicy.SYNC_BLACKLIST.contains("session"));
        assertTrue(SettingsSyncPolicy.SYNC_BLACKLIST.contains("deviceCode"));
        assertTrue(SettingsSyncPolicy.SYNC_BLACKLIST.contains("device_code"));
        assertTrue(SettingsSyncPolicy.SYNC_BLACKLIST.contains("renderDistance"));
        assertTrue(SettingsSyncPolicy.SYNC_BLACKLIST.contains("fps"));
        assertTrue(SettingsSyncPolicy.SYNC_BLACKLIST.contains("keybind"));
        assertTrue(SettingsSyncPolicy.isBlacklistedKey("fashion.apiBaseUrl"));
        assertTrue(SettingsSyncPolicy.isBlacklistedKey("some.nested.accessToken"));
        assertTrue(SettingsSyncPolicy.isBlacklistedKey("windowWidth"));
        assertFalse(SettingsSyncPolicy.isAllowedKey("some.unknown.field"), "default deny");
        assertFalse(SettingsSyncPolicy.isAllowedKey(null));
    }

    @Test
    void isAllowedKey_true_only_for_whitelist_paths() {
        for (String path : SettingsSyncPolicy.SYNC_WHITELIST) {
            assertTrue(SettingsSyncPolicy.isAllowedKey(path), path);
        }
        assertFalse(SettingsSyncPolicy.isAllowedKey("common.uiScale"));
        assertFalse(SettingsSyncPolicy.isAllowedKey("fashion.renderDistance"));
        assertFalse(SettingsSyncPolicy.isAllowedKey("newFieldNotRegistered"));
    }

    @Test
    void collectWhitelisted_never_leaks_blacklisted_fields() {
        ToolsConfig config = new ToolsConfig();
        config.setApiBaseUrl("https://secret.example/api/fashion");
        config.setAuthServer("https://auth.secret.example");
        config.getFashion().setRenderDistance(123.0);
        config.getFashion().setScale(2.5f);
        config.getFashion().setRefreshIntervalSeconds(99);
        config.getFashion().setMaxPackCacheMb(1024);
        config.getCommon().setUiScale(1.5f);
        config.getWaypoint().setConfirmCommand("res tpconfirm secret");
        config.getWaypoint().setConfirmDelay(999);
        config.getPing().setPollTimeoutSeconds(25);

        JsonObject payload = SettingsSyncPolicy.collectWhitelisted(config);
        String text = payload.toString();
        for (String forbidden : new String[]{"apiBaseUrl", "authServer", "renderDistance", "maxPackCacheMb",
                "refreshIntervalSeconds", "uiScale", "confirmCommand", "confirmDelay", "pollTimeoutSeconds",
                "secret.example"}) {
            assertFalse(text.contains(forbidden), "payload 泄露了黑名单字段: " + forbidden);
        }
        assertFalse(payload.has("token"));
        assertFalse(payload.has("session"));
        assertEquals(null, SettingsSyncPolicy.getPath(payload, "fashion.apiBaseUrl"));
        assertEquals(null, SettingsSyncPolicy.getPath(payload, "fashion.renderDistance"));
        assertEquals(null, SettingsSyncPolicy.getPath(payload, "common.uiScale"));
    }

    @Test
    void collectWhitelisted_includes_every_whitelist_leaf_and_values() {
        ToolsConfig config = new ToolsConfig();
        config.getCommon().setToastEnabled(false);
        config.setAutoConfirmTeleport(true);
        config.getFashion().setWardrobeFilterEnabled(false);
        config.getColors().getPing().marker.text = "#112233";
        config.getColors().getWaypoint().red = "#FF0000";
        config.getPing().setSoundVolume(0.25f);

        JsonObject payload = SettingsSyncPolicy.collectWhitelisted(config);
        for (String path : SettingsSyncPolicy.SYNC_WHITELIST) {
            assertNotNull(SettingsSyncPolicy.getPath(payload, path), "missing whitelist key " + path);
        }
        assertFalse(SettingsSyncPolicy.getPath(payload, "common.toastEnabled").getAsBoolean());
        assertTrue(SettingsSyncPolicy.getPath(payload, "waypoint.autoConfirmTeleport").getAsBoolean());
        assertEquals("#112233", SettingsSyncPolicy.getPath(payload, "colors.ping.marker.text").getAsString());
        assertEquals("#FF0000", SettingsSyncPolicy.getPath(payload, "colors.waypoint.red").getAsString());
        assertEquals(0.25f, SettingsSyncPolicy.getPath(payload, "ping.soundVolume").getAsFloat());
    }

    @Test
    void whitelistOnly_filters_candidate_and_unknown_is_default_denied() {
        JsonObject candidate = JsonParser.parseString("""
                {
                  "common": {"toastEnabled": false, "uiScale": 3.0, "unknown": "x"},
                  "fashion": {"apiBaseUrl": "https://evil.example", "scale": 9},
                  "token": "abc",
                  "colors": {"ping": {"marker": {"outline": "#000001"}}}
                }
                """).getAsJsonObject();
        JsonObject filtered = SettingsSyncPolicy.whitelistOnly(candidate);
        assertEquals(false, SettingsSyncPolicy.getPath(filtered, "common.toastEnabled").getAsBoolean());
        assertEquals("#000001", SettingsSyncPolicy.getPath(filtered, "colors.ping.marker.text").getAsString());
        assertEquals(null, SettingsSyncPolicy.getPath(filtered, "common.uiScale"));
        assertEquals(null, SettingsSyncPolicy.getPath(filtered, "fashion.apiBaseUrl"));
        assertFalse(sortedLeaves(filtered).contains("token"));
    }

    @Test
    void applyToConfig_applies_whitelist_only_and_ignores_unknown() {
        ToolsConfig config = new ToolsConfig();
        String originalApi = config.getApiBaseUrl();
        JsonObject settings = JsonParser.parseString("""
                {
                  "common": {"toastEnabled": false},
                  "colors": {"ping": {"marker": {"outline": "#010203"}}},
                  "fashion": {"apiBaseUrl": "https://evil.example"},
                  "futureUnknownField": {"a": 1}
                }
                """).getAsJsonObject();
        int applied = SettingsSyncPolicy.applyToConfig(config, settings);
        assertTrue(applied > 0);
        assertFalse(config.isToastEnabled());
        assertEquals("#010203", config.getColors().getPing().marker.text);
        assertEquals(originalApi, config.getApiBaseUrl(), "未知/黑名单字段不能改配置");
        // 缺失字段走默认值：未出现的 ping.showOwnPings 仍是 true
        assertTrue(config.getPing().isShowOwnPings());
    }

    @Test
    void isDefaultSettings_detects_pristine_and_modified() {
        assertTrue(SettingsSyncPolicy.isDefaultSettings(SettingsSyncPolicy.defaultSettings()));
        assertTrue(SettingsSyncPolicy.isDefaultSettings(new JsonObject()), "缺失字段 = 默认");

        JsonObject modified = SettingsSyncPolicy.defaultSettings();
        SettingsSyncPolicy.putPath(modified, "common.toastEnabled",
                new com.google.gson.JsonPrimitive(false));
        assertFalse(SettingsSyncPolicy.isDefaultSettings(modified));
    }

    @Test
    void mergeFields_keeps_local_edits_and_takes_remote_for_default_fields() {
        JsonObject local = SettingsSyncPolicy.defaultSettings();
        SettingsSyncPolicy.putPath(local, "common.toastEnabled", new com.google.gson.JsonPrimitive(false));
        JsonObject remote = SettingsSyncPolicy.defaultSettings();
        SettingsSyncPolicy.putPath(remote, "ping.soundVolume", new com.google.gson.JsonPrimitive(0.1));
        SettingsSyncPolicy.putPath(remote, "common.toastEnabled", new com.google.gson.JsonPrimitive(true));

        JsonObject merged = SettingsSyncPolicy.mergeFields(local, remote);
        assertFalse(SettingsSyncPolicy.getPath(merged, "common.toastEnabled").getAsBoolean(),
                "本地改过的字段保留本地");
        assertEquals(0.1f, SettingsSyncPolicy.getPath(merged, "ping.soundVolume").getAsFloat(),
                "本地默认的字段用云端");
    }

    @Test
    void unknown_fields_are_preserved_but_blacklisted_are_not() {
        JsonObject payload = SettingsSyncPolicy.defaultSettings();
        JsonObject cloud = JsonParser.parseString("""
                {"futureFeature": {"enabled": true}, "colors": {"ping": {"newColor": "#010101"}},
                 "fashion": {"apiBaseUrl": "https://evil.example"}, "token": "leak"}
                """).getAsJsonObject();
        JsonObject merged = SettingsSyncPolicy.withUnknownFields(payload, cloud);
        assertEquals(true, SettingsSyncPolicy.getPath(merged, "futureFeature.enabled").getAsBoolean());
        assertEquals("#010101", SettingsSyncPolicy.getPath(merged, "colors.ping.newColor").getAsString());
        assertEquals(null, SettingsSyncPolicy.getPath(merged, "fashion.apiBaseUrl"));
        assertEquals(null, SettingsSyncPolicy.getPath(merged, "token"));
    }

    @Test
    void payload_size_is_within_server_256kb_limit() {
        JsonObject payload = SettingsSyncPolicy.collectWhitelisted(new ToolsConfig());
        assertTrue(SettingsSyncPolicy.payloadBytes(payload) > 0);
        assertTrue(SettingsSyncPolicy.isWithinServerLimit(payload));
        assertTrue(SettingsSyncPolicy.payloadBytes(payload) < 256 * 1024);
    }

    private static Set<String> sortedLeaves(JsonObject object) {
        Set<String> out = new HashSet<>();
        collectLeaves("", object, out);
        return out;
    }

    private static void collectLeaves(String prefix, JsonObject object, Set<String> out) {
        for (var entry : object.entrySet()) {
            String path = prefix.isEmpty() ? entry.getKey() : prefix + "." + entry.getKey();
            if (entry.getValue().isJsonObject()) {
                collectLeaves(path, entry.getValue().getAsJsonObject(), out);
            } else {
                out.add(path);
            }
        }
    }
}
