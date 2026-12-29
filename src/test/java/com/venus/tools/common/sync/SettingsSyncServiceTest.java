package com.venus.tools.common.sync;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.venus.tools.common.config.ToolsConfig;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** R10 设置同步服务 / 状态机单测（URL 推导、首次绑定防覆盖、409 冲突、防抖、状态）。 */
class SettingsSyncServiceTest {

    // ==================== buildEndpoint：纯函数 URL 推导 ====================

    @Test
    void buildEndpoint_derives_from_various_apiBaseUrl_shapes() {
        assertEquals("https://host/api/mod/settings",
                SettingsSyncService.buildEndpoint("https://host/api/fashion"));
        assertEquals("https://host/api/mod/settings",
                SettingsSyncService.buildEndpoint("https://host/api/fashion/"));
        assertEquals("https://host/api/mod/settings",
                SettingsSyncService.buildEndpoint("  https://host/api/fashion  "));
        assertEquals("https://host/api/mod/settings",
                SettingsSyncService.buildEndpoint("https://host"));
        assertEquals("https://host/api/mod/settings",
                SettingsSyncService.buildEndpoint("https://host/"));
        assertEquals("https://host:8443/api/mod/settings",
                SettingsSyncService.buildEndpoint("https://host:8443/api/fashion"));
        assertEquals("http://localhost:8080/api/mod/settings",
                SettingsSyncService.buildEndpoint("http://localhost:8080/api/fashion"));
        assertEquals("https://host/prefix/api/mod/settings",
                SettingsSyncService.buildEndpoint("https://host/prefix/api/fashion"));
        assertEquals("https://host/api/mod/settings",
                SettingsSyncService.buildEndpoint("https://host/fashion"));
        assertEquals("https://host/api/mod/settings",
                SettingsSyncService.buildEndpoint("https://host/api/fashion?x=1"));
    }

    @Test
    void buildEndpoint_empty_or_invalid_returns_empty_no_hardcoded_domain() {
        assertEquals("", SettingsSyncService.buildEndpoint(null));
        assertEquals("", SettingsSyncService.buildEndpoint(""));
        assertEquals("", SettingsSyncService.buildEndpoint("   "));
        assertEquals("", SettingsSyncService.buildEndpoint("not a url"));
        assertFalse(SettingsSyncService.buildEndpoint("https://any.example/api/fashion")
                .contains("venusyu045"), "不得写死官方域名");
    }

    // ==================== 首次绑定防覆盖 ====================

    private static JsonObject cloud(int version, JsonObject settings) {
        JsonObject c = new JsonObject();
        c.addProperty("schemaVersion", 1);
        c.addProperty("version", version);
        c.add("settings", settings);
        c.addProperty("updatedAt", "2026-12-28T00:00:00Z");
        c.addProperty("updatedByMcUuid", "uuid-other");
        return c;
    }

    @Test
    void onBindCompleted_cloud_has_settings_local_default_never_uploads_local() {
        JsonObject localDefault = SettingsSyncPolicy.defaultSettings();
        JsonObject cloudSettings = SettingsSyncPolicy.defaultSettings();
        SettingsSyncPolicy.putPath(cloudSettings, "common.toastEnabled",
                new com.google.gson.JsonPrimitive(false));

        // 核心防覆盖：云端有设置（version>0）+ 本地默认 → 必须 PULL_CLOUD，绝不允许 UPLOAD_LOCAL
        SettingsSyncService.SyncDecision decision =
                SettingsSyncService.onBindCompleted(localDefault, cloud(3, cloudSettings));
        assertEquals(SettingsSyncService.SyncDecision.PULL_CLOUD, decision);
    }

    @Test
    void onBindCompleted_no_cloud_local_default_is_no_action() {
        assertEquals(SettingsSyncService.SyncDecision.NO_ACTION,
                SettingsSyncService.onBindCompleted(SettingsSyncPolicy.defaultSettings(), null));
        assertEquals(SettingsSyncService.SyncDecision.NO_ACTION,
                SettingsSyncService.onBindCompleted(SettingsSyncPolicy.defaultSettings(), cloud(0, new JsonObject())));
    }

    @Test
    void onBindCompleted_no_cloud_local_modified_uploads_local() {
        JsonObject local = SettingsSyncPolicy.defaultSettings();
        SettingsSyncPolicy.putPath(local, "common.toastEnabled", new com.google.gson.JsonPrimitive(false));
        assertEquals(SettingsSyncService.SyncDecision.UPLOAD_LOCAL,
                SettingsSyncService.onBindCompleted(local, cloud(0, new JsonObject())));
    }

    @Test
    void onBindCompleted_both_modified_differ_returns_merge_not_upload() {
        JsonObject local = SettingsSyncPolicy.defaultSettings();
        SettingsSyncPolicy.putPath(local, "common.toastEnabled", new com.google.gson.JsonPrimitive(false));
        JsonObject remote = SettingsSyncPolicy.defaultSettings();
        SettingsSyncPolicy.putPath(remote, "ping.soundVolume", new com.google.gson.JsonPrimitive(0.1));
        assertEquals(SettingsSyncService.SyncDecision.MERGE,
                SettingsSyncService.onBindCompleted(local, cloud(2, remote)));
    }

    @Test
    void onBindCompleted_same_settings_is_no_action() {
        JsonObject local = SettingsSyncPolicy.defaultSettings();
        SettingsSyncPolicy.putPath(local, "common.toastEnabled", new com.google.gson.JsonPrimitive(false));
        JsonObject remote = local.deepCopy();
        assertEquals(SettingsSyncService.SyncDecision.NO_ACTION,
                SettingsSyncService.onBindCompleted(local, cloud(2, remote)));
    }

    @Test
    void onBindCompleted_newer_cloud_schema_pulls_not_uploads() {
        JsonObject local = SettingsSyncPolicy.defaultSettings();
        SettingsSyncPolicy.putPath(local, "common.toastEnabled", new com.google.gson.JsonPrimitive(false));
        JsonObject response = cloud(4, SettingsSyncPolicy.defaultSettings());
        response.add("schemaVersion", new com.google.gson.JsonPrimitive(2));
        assertEquals(SettingsSyncService.SyncDecision.PULL_CLOUD,
                SettingsSyncService.onBindCompleted(local, response));
    }

    @Test
    void decideOnFirstBind_integer_overload() {
        JsonObject local = SettingsSyncPolicy.defaultSettings();
        JsonObject remote = SettingsSyncPolicy.defaultSettings();
        SettingsSyncPolicy.putPath(remote, "common.toastEnabled", new com.google.gson.JsonPrimitive(false));
        assertEquals(SettingsSyncService.SyncDecision.PULL_CLOUD,
                SettingsSyncService.decideOnFirstBind(local, 2, remote));
        assertEquals(SettingsSyncService.SyncDecision.NO_ACTION,
                SettingsSyncService.decideOnFirstBind(local, 0, new JsonObject()));
    }

    // ==================== 409 冲突解析与处理 ====================

    private static final String CONFLICT_BODY = """
            {"detail":{"code":"version_conflict","message":"设置已被更新",
              "latest":{"schemaVersion":1,"version":4,
                "settings":{"common":{"toastEnabled":false},"ping":{"soundVolume":0.2}},
                "updatedAt":"2026-12-28T01:02:03Z","updatedByMcUuid":"uuid-remote"}}}
            """;

    @Test
    void parseConflict_extracts_code_message_and_latest() {
        SettingsSyncService.ConflictInfo info = SettingsSyncService.parseConflict(CONFLICT_BODY);
        assertEquals("version_conflict", info.code());
        assertEquals("设置已被更新", info.message());
        assertNotNull(info.latest());
        assertEquals(4, info.latest().version());
        assertEquals(1, info.latest().schemaVersion());
        assertEquals("uuid-remote", info.latest().updatedByMcUuid());
        assertFalse(info.latest().settings().getAsJsonObject("common").get("toastEnabled").getAsBoolean());
    }

    @Test
    void parseConflict_tolerates_malformed_body() {
        assertEquals("", SettingsSyncService.parseConflict((String) null).code());
        assertEquals("", SettingsSyncService.parseConflict("not-json").code());
        assertEquals("", SettingsSyncService.parseConflict(new JsonObject()).code());
    }

    @Test
    void handleConflict_keep_local_keeps_local_and_rebases_on_latest_version() {
        JsonObject local = SettingsSyncPolicy.defaultSettings();
        SettingsSyncPolicy.putPath(local, "common.toastEnabled", new com.google.gson.JsonPrimitive(false));
        SettingsSyncService.CloudSnapshot latest = SettingsSyncService.parseConflict(CONFLICT_BODY).latest();

        var resolution = SettingsSyncService.handleConflict(local, latest,
                SettingsSyncService.ConflictChoice.KEEP_LOCAL);
        assertEquals(4, resolution.baseVersion(), "重试必须用 latest.version 作 baseVersion");
        assertFalse(SettingsSyncPolicy.getPath(resolution.settings(), "common.toastEnabled").getAsBoolean());
    }

    @Test
    void handleConflict_accept_cloud_takes_remote_settings() {
        JsonObject local = SettingsSyncPolicy.defaultSettings();
        SettingsSyncService.CloudSnapshot latest = SettingsSyncService.parseConflict(CONFLICT_BODY).latest();
        var resolution = SettingsSyncService.handleConflict(local, latest,
                SettingsSyncService.ConflictChoice.ACCEPT_CLOUD);
        assertFalse(SettingsSyncPolicy.getPath(resolution.settings(), "common.toastEnabled").getAsBoolean());
        assertEquals(0.2f, SettingsSyncPolicy.getPath(resolution.settings(), "ping.soundVolume").getAsFloat());
        assertEquals(SettingsSyncService.ConflictChoice.ACCEPT_CLOUD, resolution.choice());
    }

    @Test
    void handleConflict_merge_fields_combines_local_and_cloud() {
        JsonObject local = SettingsSyncPolicy.defaultSettings();
        SettingsSyncPolicy.putPath(local, "common.animationDuration", new com.google.gson.JsonPrimitive(777));
        SettingsSyncService.CloudSnapshot latest = SettingsSyncService.parseConflict(CONFLICT_BODY).latest();
        var resolution = SettingsSyncService.handleConflict(local, latest,
                SettingsSyncService.ConflictChoice.MERGE_FIELDS);
        // 本地改过 animationDuration（777）→ 保留；云端 soundVolume → 本地默认 → 取 0.2
        assertEquals(777, SettingsSyncPolicy.getPath(resolution.settings(), "common.animationDuration").getAsInt());
        assertEquals(0.2f, SettingsSyncPolicy.getPath(resolution.settings(), "ping.soundVolume").getAsFloat());
    }

    @Test
    void handleConflict_default_choice_is_safe_accept_cloud() {
        JsonObject local = SettingsSyncPolicy.defaultSettings();
        var latest = SettingsSyncService.parseConflict(CONFLICT_BODY).latest();
        assertEquals(SettingsSyncService.ConflictChoice.ACCEPT_CLOUD,
                SettingsSyncService.handleConflict(local, latest).choice());
        assertEquals(3, SettingsSyncService.conflictChoices().size());
    }

    @Test
    void errorCode_reads_detail_code() {
        JsonObject body = JsonParser.parseString(
                "{\"detail\":{\"code\":\"account_not_linked\",\"message\":\"未绑定\"}}").getAsJsonObject();
        assertEquals("account_not_linked", SettingsSyncService.errorCode(body));
    }

    // ==================== 防抖 ====================

    @Test
    void debouncer_3s_delays_and_merges_multiple_changes() {
        SettingsSyncDebouncer debouncer = new SettingsSyncDebouncer();
        assertEquals(3000L, debouncer.delayMs());
        assertEquals(3000L, SettingsSyncDebouncer.DEFAULT_DELAY_MS);

        debouncer.noteChange(1000L);
        assertTrue(debouncer.isPending());
        assertFalse(debouncer.isDue(3999L));
        assertTrue(debouncer.isDue(4000L));
        assertEquals(4000L, debouncer.deadlineMillis());

        debouncer.noteChange(2000L); // 第二次变化把窗口重新推到 5000
        assertEquals(2, debouncer.changeCount(), "多次变更合并成一次待上传");
        assertFalse(debouncer.isDue(4999L));
        assertTrue(debouncer.isDue(5000L));

        debouncer.clear();
        assertFalse(debouncer.isPending());
        assertFalse(debouncer.isDue(9999L));
        assertEquals(0, debouncer.changeCount());
    }

    @Test
    void debouncer_static_isDue_helpers() {
        assertFalse(SettingsSyncDebouncer.isDueStatic(-1, 99999, 3000));
        assertFalse(SettingsSyncDebouncer.isDueStatic(1000, 3999, 3000));
        assertTrue(SettingsSyncDebouncer.isDueStatic(1000, 4000, 3000));
        SettingsSyncDebouncer d = new SettingsSyncDebouncer(3000);
        d.noteChange(500);
        assertEquals(2500L, d.remainingMillis(1000));
    }

    // ==================== 状态 / 备份 ====================

    @Test
    void state_recordSuccess_saves_backup_and_roundtrips_json() {
        SettingsSyncState state = new SettingsSyncState();
        assertFalse(state.hasBackup());
        JsonObject settings = SettingsSyncPolicy.defaultSettings();
        SettingsSyncPolicy.putPath(settings, "common.toastEnabled", new com.google.gson.JsonPrimitive(false));
        state.recordSuccess(7, 1, settings, 123456L);
        assertTrue(state.hasBackup());
        assertEquals(7, state.lastSyncedVersion);
        assertEquals(123456L, state.lastSyncedAtMillis);

        SettingsSyncState copy = SettingsSyncState.fromJson(state.toJson());
        assertEquals(7, copy.lastSyncedVersion);
        assertEquals(123456L, copy.lastSyncedAtMillis);
        assertTrue(copy.hasBackup());
        assertFalse(SettingsSyncPolicy.getPath(copy.lastSyncedSettings, "common.toastEnabled").getAsBoolean());
    }

    @Test
    void state_fromJson_missing_fields_uses_defaults_and_autoSync_respected() {
        SettingsSyncState state = SettingsSyncState.fromJson(new JsonObject());
        assertTrue(state.autoSync, "缺失 autoSync 默认开启");
        assertEquals(0, state.lastSyncedVersion);
        assertFalse(state.hasBackup());
        SettingsSyncState off = SettingsSyncState.fromJson(
                JsonParser.parseString("{\"autoSync\":false}").getAsJsonObject());
        assertFalse(off.autoSync);
    }

    @Test
    void state_restore_snapshot_is_deep_copy() {
        SettingsSyncState state = new SettingsSyncState();
        JsonObject settings = SettingsSyncPolicy.defaultSettings();
        state.recordSuccess(1, 1, settings, 1L);
        settings.addProperty("mutatedAfter", true);
        assertEquals(null, SettingsSyncPolicy.getPath(state.lastSyncedSettings, "mutatedAfter"));
    }
}
