package com.venus.tools.common.migrate;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.venus.tools.ToolsClient;
import com.venus.tools.common.path.ToolsPaths;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 旧配置字段合并器 —— 把旧的扁平 JSON 逐字段搬进新配置结构。
 *
 * <p>{@link DataMigration} 只负责<b>把文件搬到中间位置</b>
 * （{@code config/toolsmod/legacy-vmtools.json} 与 {@code legacy-vmfashion.json}），
 * 真正"旧字段 → 新区块"的映射在这里做。
 *
 * <p>为什么拆成两步：迁移要跑在任何 {@code load()} 之前（否则目录被提前创建会让幂等失效），
 * 但字段合并必须知道新配置的最终结构（{@code ToolsConfig} 加载完之后）。
 * 两步之间用中间文件传递，各自职责清晰。
 *
 * <h2>为什么用 {@code JsonObject} 逐字段搬，而不是反序列化到旧配置类</h2>
 * 旧配置类（{@code com.venus.vmtools.config.ModConfig}）已经不存在了 ——
 * 合并后它的字段被拆进 {@code CommonSettings} / {@code WaypointSettings}。
 * 为了迁移再保留一个"只用于迁移的旧类"是纯粹的技术债：字段一多就会与真实结构漂移。
 *
 * <p>用 {@code JsonObject} 直接搬，规则是"<b>旧文件里有什么字段，就搬到新位置；新结构里没有的字段自然被忽略</b>"，
 * 天然向前兼容。
 *
 * <h2>铁律 1 的落实</h2>
 * 如果新配置 {@code config/toolsmod/config.json} <b>已经存在</b>，本类<b>一个字段都不写</b> ——
 * 玩家可能已经在新界面里改过值，合并会覆盖掉。
 */
public final class LegacyConfigMerger {

    private static final Gson GSON = new Gson();

    /** 旧 VMTools 扁平配置搬到新位置后的中间文件名。 */
    public static final String LEGACY_VMTOOLS_JSON = "legacy-vmtools.json";
    /** 旧 VMFashion 配置搬到新位置后的中间文件名。 */
    public static final String LEGACY_VMFASHION_JSON = "legacy-vmfashion.json";

    private LegacyConfigMerger() {
    }

    /**
     * 把旧配置合并进新配置对象（若新配置文件已存在则什么都不做）。
     *
     * @param fresh 刚创建的默认配置（只有在没有旧配置时才保持原样）
     * @return 是否真的合并了旧配置
     */
    public static boolean mergeInto(JsonObject fresh) {
        // 铁律 1：新配置已存在 → 一个字段都不写
        if (Files.exists(ToolsPaths.configFile())) {
            return false;
        }

        boolean merged = false;
        merged |= mergeVMTools(fresh);
        merged |= mergeVMFashion(fresh);
        return merged;
    }

    // ==================== 旧 VMTools 扁平配置 ====================

    /**
     * 旧 {@code config/vmtools.json} 的结构是扁平的：
     * <pre>{@code
     * {
     *   "autoConfirmTeleport": false,
     *   "confirmCommand": "res tpconfirm",
     *   "confirmDelay": 200,
     *   "freezeEnabled": true,
     *   "uiScale": 1.0,
     *   "animationDuration": 200
     * }
     * }</pre>
     * 新结构把它们分到 {@code waypoint} 与 {@code common} 两个区块。
     */
    private static boolean mergeVMTools(JsonObject fresh) {
        Path legacy = ToolsPaths.root().resolve(LEGACY_VMTOOLS_JSON);
        JsonObject old = readJson(legacy);
        if (old == null) {
            return false;
        }
        JsonObject waypoint = ensureObject(fresh, "waypoint");
        JsonObject common = ensureObject(fresh, "common");

        boolean any = false;
        // 路径点/传送相关
        any |= moveBool(old, "autoConfirmTeleport", waypoint, "autoConfirmTeleport");
        any |= moveString(old, "confirmCommand", waypoint, "confirmCommand");
        any |= moveInt(old, "confirmDelay", waypoint, "confirmDelay");
        any |= moveBool(old, "freezeEnabled", waypoint, "freezeEnabled");
        // 界面相关（旧版放在扁平类里，新版归 common 区块）
        any |= moveFloat(old, "uiScale", common, "uiScale");
        any |= moveInt(old, "animationDuration", common, "animationDuration");

        if (any) {
            ToolsClient.LOGGER.info("[配置迁移] 已合并旧 vmtools.json 的字段");
        }
        return any;
    }

    // ==================== 旧 VMFashion 配置 ====================

    /**
     * 旧 {@code config/vmfashion/config.json} 的结构是：
     * <pre>{@code
     * {
     *   "configVersion": 2,
     *   "uiScale": 1.0,
     *   "animationDuration": 200,
     *   "toastEnabled": true,
     *   "enabled": true,
     *   "renderOtherPlayers": true,
     *   "renderDistance": 64.0,
     *   "scale": 1.0,
     *   "apiBaseUrl": "...",
     *   "syncEnabled": true,
     *   "authServer": "",
     *   "refreshIntervalSeconds": 45,
     *   "wardrobeFilterEnabled": true,
     *   "downloadServerPacks": true,
     *   "maxPackCacheMb": 512,
     *   "ping": { ... 15 个字段 ... }
     * }
     * }</pre>
     * 新结构把它们分到 {@code common} / {@code fashion} / {@code ping} 三个区块。
     */
    private static boolean mergeVMFashion(JsonObject fresh) {
        Path legacy = ToolsPaths.root().resolve(LEGACY_VMFASHION_JSON);
        JsonObject old = readJson(legacy);
        if (old == null) {
            return false;
        }
        JsonObject common = ensureObject(fresh, "common");
        JsonObject fashion = ensureObject(fresh, "fashion");
        JsonObject ping = ensureObject(fresh, "ping");

        boolean any = false;
        // 界面相关 → common
        any |= moveFloat(old, "uiScale", common, "uiScale");
        any |= moveInt(old, "animationDuration", common, "animationDuration");
        any |= moveBool(old, "toastEnabled", common, "toastEnabled");

        // 时装渲染 → fashion
        any |= moveInt(old, "configVersion", fashion, "configVersion");
        any |= moveBool(old, "enabled", fashion, "enabled");
        any |= moveBool(old, "renderOtherPlayers", fashion, "renderOtherPlayers");
        any |= moveDouble(old, "renderDistance", fashion, "renderDistance");
        any |= moveFloat(old, "scale", fashion, "scale");

        // 同步 → fashion
        any |= moveString(old, "apiBaseUrl", fashion, "apiBaseUrl");
        any |= moveBool(old, "syncEnabled", fashion, "syncEnabled");
        any |= moveString(old, "authServer", fashion, "authServer");
        any |= moveInt(old, "refreshIntervalSeconds", fashion, "refreshIntervalSeconds");
        any |= moveBool(old, "wardrobeFilterEnabled", fashion, "wardrobeFilterEnabled");

        // 资产下发 → fashion
        any |= moveBool(old, "downloadServerPacks", fashion, "downloadServerPacks");
        any |= moveInt(old, "maxPackCacheMb", fashion, "maxPackCacheMb");

        // 标点 → ping（旧版是嵌套对象，整块搬）
        JsonElement oldPing = old.get("ping");
        if (oldPing != null && oldPing.isJsonObject()) {
            JsonObject oldPingObj = oldPing.getAsJsonObject();
            for (String key : oldPingObj.keySet()) {
                ping.add(key, oldPingObj.get(key));
                any = true;
            }
        }

        if (any) {
            ToolsClient.LOGGER.info("[配置迁移] 已合并旧 vmfashion/config.json 的字段");
        }
        return any;
    }

    // ==================== 工具方法 ====================

    /** 读 JSON 文件；不存在或解析失败返回 {@code null}（迁移失败不该崩）。 */
    private static JsonObject readJson(Path file) {
        if (!Files.isRegularFile(file)) {
            return null;
        }
        try {
            String text = Files.readString(file);
            JsonElement element = JsonParser.parseString(text);
            return element.isJsonObject() ? element.getAsJsonObject() : null;
        } catch (Exception e) {
            ToolsClient.LOGGER.warn("[配置迁移] 读取旧配置 {} 失败: {}", file, e.toString());
            return null;
        }
    }

    /** 取（或创建）新区块对象。 */
    private static JsonObject ensureObject(JsonObject parent, String name) {
        JsonElement existing = parent.get(name);
        if (existing != null && existing.isJsonObject()) {
            return existing.getAsJsonObject();
        }
        JsonObject created = new JsonObject();
        parent.add(name, created);
        return created;
    }

    private static boolean moveBool(JsonObject from, String fromKey, JsonObject to, String toKey) {
        JsonElement e = from.get(fromKey);
        if (e == null || !e.isJsonPrimitive() || !e.getAsJsonPrimitive().isBoolean()) {
            return false;
        }
        to.add(toKey, e);
        return true;
    }

    private static boolean moveInt(JsonObject from, String fromKey, JsonObject to, String toKey) {
        JsonElement e = from.get(fromKey);
        if (e == null || !e.isJsonPrimitive() || !e.getAsJsonPrimitive().isNumber()) {
            return false;
        }
        to.add(toKey, e);
        return true;
    }

    private static boolean moveFloat(JsonObject from, String fromKey, JsonObject to, String toKey) {
        return moveInt(from, fromKey, to, toKey);
    }

    private static boolean moveDouble(JsonObject from, String fromKey, JsonObject to, String toKey) {
        return moveInt(from, fromKey, to, toKey);
    }

    private static boolean moveString(JsonObject from, String fromKey, JsonObject to, String toKey) {
        JsonElement e = from.get(fromKey);
        if (e == null || !e.isJsonPrimitive() || !e.getAsJsonPrimitive().isString()) {
            return false;
        }
        to.add(toKey, e);
        return true;
    }
}
