package com.venus.tools.common.sync;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * R10 设置同步的本地状态（{@code config/toolsmod/settings_sync.json}）。
 *
 * <p>保存「最后一次成功同步的 settings 快照」→ 供设置同步界面的
 * <b>「恢复上次备份」</b> 使用；同时保存 autoSync 开关与最后一次成功同步的版本。
 * <b>不进同步白名单</b>：这份状态只在本地，绝不上传。
 */
public final class SettingsSyncState {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    /** 是否自动同步（本地开关）。默认开启。 */
    public boolean autoSync = true;

    /** 最后一次成功同步的云端 version（也用于下一次 PUT 的 baseVersion）。 */
    public int lastSyncedVersion = 0;

    /** 最后一次成功同步的 schemaVersion。 */
    public int lastSyncedSchemaVersion = SettingsSyncPolicy.SCHEMA_VERSION;

    /** 最后一次成功同步的时间（epoch ms）。 */
    public long lastSyncedAtMillis = 0L;

    /** 最后一次成功同步的 settings 快照 ← 「恢复上次备份」的数据源。null=还没有成功过。 */
    public JsonObject lastSyncedSettings;

    /** 云端未知字段（升级兼容：原样保留，下次上传带上）。 */
    public JsonObject unknownFields = new JsonObject();

    /** 最近一次操作结果（给人看的短文案，仅本地）。 */
    public String lastStatus = "";

    /** 最近一次尝试时间（epoch ms）。 */
    public long lastAttemptAtMillis = 0L;

    public SettingsSyncState() {
    }

    /** 是否已有可恢复的备份快照。 */
    public boolean hasBackup() {
        return lastSyncedSettings != null && lastSyncedSettings.size() > 0;
    }

    /** 记录一次成功同步：更新版本并保存快照。 */
    public void recordSuccess(int version, int schemaVersion, JsonObject settings, long nowMillis) {
        this.lastSyncedVersion = Math.max(0, version);
        this.lastSyncedSchemaVersion = schemaVersion > 0 ? schemaVersion : SettingsSyncPolicy.SCHEMA_VERSION;
        this.lastSyncedAtMillis = nowMillis;
        this.lastSyncedSettings = settings == null ? new JsonObject() : settings.deepCopy();
        this.lastStatus = "同步成功（v" + version + "）";
    }

    /** 反序列化（缺失字段用字段默认值，未知字段忽略）。 */
    public static SettingsSyncState fromJson(JsonObject json) {
        SettingsSyncState state = new SettingsSyncState();
        if (json == null) {
            return state;
        }
        try {
            state.autoSync = !json.has("autoSync") || json.get("autoSync").isJsonNull()
                    || json.get("autoSync").getAsBoolean();
            state.lastSyncedVersion = json.has("lastSyncedVersion") && !json.get("lastSyncedVersion").isJsonNull()
                    ? json.get("lastSyncedVersion").getAsInt() : 0;
            state.lastSyncedSchemaVersion = json.has("lastSyncedSchemaVersion")
                    && !json.get("lastSyncedSchemaVersion").isJsonNull()
                    ? json.get("lastSyncedSchemaVersion").getAsInt() : SettingsSyncPolicy.SCHEMA_VERSION;
            state.lastSyncedAtMillis = json.has("lastSyncedAtMillis")
                    && !json.get("lastSyncedAtMillis").isJsonNull()
                    ? json.get("lastSyncedAtMillis").getAsLong() : 0L;
            if (json.has("lastSyncedSettings") && json.get("lastSyncedSettings").isJsonObject()) {
                state.lastSyncedSettings = json.getAsJsonObject("lastSyncedSettings").deepCopy();
            }
            if (json.has("unknownFields") && json.get("unknownFields").isJsonObject()) {
                state.unknownFields = json.getAsJsonObject("unknownFields").deepCopy();
            }
            state.lastStatus = json.has("lastStatus") && !json.get("lastStatus").isJsonNull()
                    ? json.get("lastStatus").getAsString() : "";
            state.lastAttemptAtMillis = json.has("lastAttemptAtMillis")
                    && !json.get("lastAttemptAtMillis").isJsonNull()
                    ? json.get("lastAttemptAtMillis").getAsLong() : 0L;
        } catch (Exception ignored) {
            return new SettingsSyncState(); // 坏文件 → 全默认，不崩
        }
        return state;
    }

    public JsonObject toJson() {
        return GSON.toJsonTree(this).getAsJsonObject();
    }

    /** 从磁盘读；文件不存在 / 损坏 → 返回默认状态。 */
    public static SettingsSyncState load(Path file) {
        if (file == null || !Files.exists(file)) {
            return new SettingsSyncState();
        }
        try {
            JsonObject json = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
            return fromJson(json);
        } catch (Exception e) {
            return new SettingsSyncState();
        }
    }

    /** 原子写盘。失败不抛（同步状态丢了只是不能恢复备份，不能影响游戏）。 */
    public boolean save(Path file) {
        if (file == null) {
            return false;
        }
        Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(tmp, GSON.toJson(toJson()), StandardCharsets.UTF_8);
            try {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException atomicUnsupported) {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
            }
            return true;
        } catch (IOException e) {
            try {
                Files.deleteIfExists(tmp);
            } catch (IOException ignored) {
                // ignore
            }
            return false;
        }
    }
}
