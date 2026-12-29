package com.venus.tools.common.sync;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.venus.tools.common.config.ColorSettings;
import com.venus.tools.common.config.ToolsConfig;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * R10 设置多设备同步 —— <b>严格白名单</b>（纯逻辑，可单测）。
 *
 * <p>本类回答两个问题：
 * <ol>
 *   <li>哪些配置键<b>可以</b>跨设备同步（{@link #SYNC_WHITELIST}）；</li>
 *   <li>哪些配置键是设备强相关 / 敏感信息，<b>永远不能</b>出现在同步 payload
 *       （{@link #SYNC_BLACKLIST}）。</li>
 * </ol>
 *
 * <p><b>白名单是按 JSON 路径逐项枚举的，不是按前缀放行</b>：只有 {@link #SYNC_WHITELIST}
 * 里逐字相等的路径才允许进入 payload（默认拒绝）。以后给 {@link ToolsConfig} 加字段，
 * 不会自动被同步 —— 必须由人明确加进白名单（fail-closed）。
 *
 * <p><b>绝不整文件盲传</b>：{@link #collectWhitelisted(ToolsConfig)} 把配置转成 JSON 树后
 * 只摘取白名单叶子。{@code apiBaseUrl / authServer / token / session / deviceCode /
 * renderDistance / scale / refreshIntervalSeconds / maxPackCacheMb / uiScale ...}
 * 均不在白名单，且被 {@link #SYNC_BLACKLIST} 显式点名。
 *
 * <p><b>为什么颜色算安全</b>：{@code colors.*} + {@code technical.*ColorHex} 共 36 个键都来自
 * {@link ColorSettings#SYNC_KEYS}（v5.13.1 的「颜色配置键全集」，含 WorldHighlightRenderer
 * 方块透视色与 TechnicalSettings 掉落物 / 船 / 矿车透视色），只影响渲染颜色，
 * 不含任何机器 / 账号信息。
 */
public final class SettingsSyncPolicy {

    private static final Gson GSON = new GsonBuilder().create();

    /** 设置 payload 的 schema 版本（前后端约定；当前只有 1）。 */
    public static final int SCHEMA_VERSION = 1;

    /** 服务端 settings JSON 体积上限：256 KB（超过会被 413 拒绝）。 */
    public static final int MAX_SETTINGS_JSON_BYTES = 256 * 1024;

    /** 白名单里除颜色以外的叶子（颜色来自 {@link ColorSettings#SYNC_KEYS}）。 */
    private static final List<String> NON_COLOR_WHITELIST = List.of(
            // HUD / 显示偏好
            "common.toastEnabled",
            "common.animationDuration",
            // v5.13.1 新增：主题 / 皮肤 / 增强 Tab / 表情 的常用显示偏好
            "common.uiTheme",
            "common.customSkinEnabled",
            "common.enhancedTabEnabled",
            "common.tabGroupBots",
            "common.tabShowAfkStatus",
            "common.tabPrefixMode",
            "common.emotesEnabled",
            "common.emoteDurationMs",
            "common.emoteMaxDistance",
            "common.emoteWheelRadius",
            // 常规功能开关
            "waypoint.autoConfirmTeleport",
            "waypoint.freezeEnabled",
            "fashion.enabled",
            "fashion.renderOtherPlayers",
            "fashion.wardrobeFilterEnabled",
            // 标点显示 / 声音偏好
            "ping.enabled",
            "ping.showOwnPings",
            "ping.showOthersPings",
            "ping.showDistance",
            "ping.showPlayerNames",
            "ping.playSound",
            "ping.soundVolume",
            "ping.maxIconDistance",
            "ping.pingTtlSeconds",
            "ping.showEdgeIndicator",
            "ping.showStatus",
            "ping.degradeToLocal",
            // v5.13.1 新增：标点透视相关显示开关（高亮 / 实体图标 / 追踪 / 装饰叶）
            "ping.showEntityIcons",
            "ping.trackEntities",
            "ping.highlightTargets",
            "ping.entityBoxFallback",
            "ping.skipDecorativeFoliage",
            // v5.13.1 新增：生电辅助常用显示开关与渲染模式（颜色键在 ColorSettings.SYNC_KEYS）
            "technical.droppedItemHighlightEnabled",
            "technical.highlightDroppedItems",
            "technical.highlightBoats",
            "technical.highlightMinecarts",
            "technical.highlightRenderMode",
            "technical.noEntityPush",
            "technical.noFluidPush",
            "technical.droppedItemFillAlpha",
            "technical.droppedItemBoxSize"
    );

    /**
     * 允许跨设备同步的白名单（JSON 路径，逐项枚举）。
     *
     * <p>三类：
     * <ul>
     *   <li>{@code colors.*} + {@code technical.*ColorHex} —— {@link ColorSettings#SYNC_KEYS} 全部 36 个颜色键；</li>
     *   <li>HUD / 显示偏好 —— Toast、动画时长、主题 common.uiTheme、标点显示开关、音量等；</li>
     *   <li>无副作用的常规功能开关 —— autoConfirmTeleport / freezeEnabled / wardrobeFilterEnabled、
     *       technical.highlight* 等 v5.13.1 新增显示开关与渲染模式。</li>
     * </ul>
     */
    public static final List<String> SYNC_WHITELIST = buildWhitelist();

    /**
     * 黑名单：<b>绝不发送</b>的字段（完整路径 + 通用敏感词）。
     *
     * <p>两类条目：
     * <ul>
     *   <li>配置文件里的实际路径（如 {@code fashion.apiBaseUrl}）；</li>
     *   <li>通用敏感词：即使用户未来把字段改名，只要路径里含这些词也一律拒绝。</li>
     * </ul>
     *
     * <p>注意：黑名单只是「重点点名」。真正的判定仍然是白名单默认拒绝 ——
     * 不在 {@link #SYNC_WHITELIST} 里的任何键都进不了 payload。
     */
    public static final List<String> SYNC_BLACKLIST = List.of(
            // ---------- 配置文件里的设备强相关 / 凭据字段 ----------
            "common.uiScale",
            "waypoint.confirmCommand",
            "waypoint.confirmDelay",
            "fashion.apiBaseUrl",
            "fashion.authServer",
            "fashion.renderDistance",
            "fashion.scale",
            "fashion.refreshIntervalSeconds",
            "fashion.maxPackCacheMb",
            "fashion.syncEnabled",
            "fashion.downloadServerPacks",
            "ping.apiBaseUrl",
            "ping.pollTimeoutSeconds",
            "ping.debugLogging",
            // ---------- v5.13.1 新增：设备强相关 / 本地进度 / 快捷键负载（绝不发送） ----------
            "common.tutorialCompleted",
            "common.tutorialVersion",
            "common.tabPresencePollSeconds",
            "ping.markerScalePercent",
            "technical.droppedItemMaxDistance",
            "technical.droppedItemMaxCount",
            "technical.customCommands",
            "waypoint.quickTeleportCommand",
            "waypoint.enderchestCommand",
            "keybinds",
            // ---------- 通用敏感词（任意层级，大小写不敏感） ----------
            "token",
            "session",
            "accessToken",
            "refreshToken",
            "password",
            "secret",
            "apiKey",
            "apiBaseUrl",
            "api_base_url",
            "api_base",
            "api_url",
            "authServer",
            "deviceCode",
            "device_code",
            "userCode",
            "user_code",
            "cachePath",
            "cache_path",
            "cacheDir",
            "window",
            "windowWidth",
            "windowHeight",
            "windowSize",
            "vram",
            "renderDistance",
            "render_distance",
            "scale",
            "uiScale",
            "refreshIntervalSeconds",
            "maxPackCacheMb",
            "fps",
            "maxFps",
            "tickRate",
            "tickInterval",
            "performance",
            "keybind",
            "keyBinding",
            "keyBind"
    );

    private static final Set<String> WHITELIST_SET = new LinkedHashSet<>(SYNC_WHITELIST);
    private static final List<String> NORMALIZED_BLACKLIST = SYNC_BLACKLIST.stream()
            .map(SettingsSyncPolicy::normalizeKey)
            .toList();

    private SettingsSyncPolicy() {
    }

    private static List<String> buildWhitelist() {
        List<String> out = new ArrayList<>(ColorSettings.SYNC_KEYS.size() + NON_COLOR_WHITELIST.size());
        out.addAll(ColorSettings.SYNC_KEYS);
        for (String key : NON_COLOR_WHITELIST) {
            if (!out.contains(key)) {
                out.add(key);
            }
        }
        return List.copyOf(out);
    }

    // ==================== 白名单判定 ====================

    /**
     * 该 JSON 路径是否允许进入同步 payload。
     *
     * <p>双重门槛：必须<b>逐字命中</b> {@link #SYNC_WHITELIST}，且不能命中黑名单。
     * 不在白名单的 unknown 字段一律 {@code false}（默认拒绝，fail-closed）。
     */
    public static boolean isAllowedKey(String path) {
        if (path == null) {
            return false;
        }
        String trimmed = path.trim();
        if (isBlacklistedKey(trimmed)) {
            return false;
        }
        return WHITELIST_SET.contains(trimmed);
    }

    /** 该路径是否命中黑名单（大小写 / 下划线 / 连字符不敏感的子串匹配）。 */
    public static boolean isBlacklistedKey(String path) {
        if (path == null || path.isBlank()) {
            return false;
        }
        String normalized = normalizeKey(path);
        for (String blocked : NORMALIZED_BLACKLIST) {
            if (!blocked.isEmpty() && normalized.contains(blocked)) {
                return true;
            }
        }
        return false;
    }

    private static String normalizeKey(String key) {
        return key.toLowerCase(Locale.ROOT).replace("_", "").replace("-", "");
    }

    // ==================== 采集白名单 payload ====================

    /**
     * 从当前配置采集「白名单 payload」—— 设置同步唯一允许上传的形态。
     *
     * <p>返回的 JsonObject 只包含 {@link #SYNC_WHITELIST} 的叶子（缺省颜色字段保留为
     * {@code null}，语义 = 内置默认色）。<b>不会</b>包含 apiBaseUrl、token、
     * renderDistance 等任何非白名单字段。
     */
    public static JsonObject collectWhitelisted(ToolsConfig config) {
        ToolsConfig source = config == null ? new ToolsConfig() : config;
        JsonObject full = GSON.toJsonTree(source).getAsJsonObject();
        JsonObject out = new JsonObject();
        for (String path : SYNC_WHITELIST) {
            JsonElement value = getPath(full, path);
            putPath(out, path, value == null ? JsonNull.INSTANCE : value.deepCopy());
        }
        return out;
    }

    /** 按白名单过滤任意 JSON（只保留白名单里存在且非 null 的叶子；unknown 全部丢弃）。 */
    public static JsonObject whitelistOnly(JsonObject source) {
        JsonObject out = new JsonObject();
        if (source == null) {
            return out;
        }
        for (String path : SYNC_WHITELIST) {
            JsonElement value = getPath(source, path);
            if (value != null && !value.isJsonNull()) {
                putPath(out, path, value.deepCopy());
            }
        }
        return out;
    }

    /**
     * 把白名单设置应用到本地配置。
     *
     * <p>只读 {@link #SYNC_WHITELIST} 的叶子：unknown 字段忽略（升级兼容），缺失字段不动
     * （走当前本地默认值）。应用后刷新颜色静态缓存。
     *
     * @return 实际应用到的叶子数量（0 表示没有可应用的字段）
     */
    public static int applyToConfig(ToolsConfig config, JsonObject settings) {
        if (config == null || settings == null) {
            return 0;
        }
        JsonObject full = GSON.toJsonTree(config).getAsJsonObject();
        int applied = 0;
        for (String path : SYNC_WHITELIST) {
            JsonElement value = getPath(settings, path);
            if (value == null) {
                continue; // 缺失字段 → 保留原值（等价默认）
            }
            putPath(full, path, value.deepCopy());
            applied++;
        }
        ToolsConfig merged = GSON.fromJson(full, ToolsConfig.class);
        if (merged == null) {
            return 0;
        }
        config.setCommon(merged.getCommon());
        config.setWaypoint(merged.getWaypoint());
        config.setFashion(merged.getFashion());
        config.setPing(merged.getPing());
        config.setTechnical(merged.getTechnical());
        config.setColors(merged.getColors());
        config.getColors().refreshCache();
        return applied;
    }

    // ==================== 默认 / 相等 / 合并 ====================

    /** 默认配置的白名单 payload（用于判断「本地是不是默认值」）。 */
    public static JsonObject defaultSettings() {
        return collectWhitelisted(new ToolsConfig());
    }

    /**
     * 本地设置是否仍是「默认设置」。
     *
     * <p>缺失字段按默认值补齐；unknown 字段不参与判断。
     * 这是首次绑定防覆盖判定的关键输入：{@code 云端有设置 + 本地默认 → 不能自动上传}。
     */
    public static boolean isDefaultSettings(JsonObject local) {
        JsonObject defaults = defaultSettings();
        for (String path : SYNC_WHITELIST) {
            JsonElement a = getPath(defaults, path);
            JsonElement b = local == null ? null : getPath(local, path);
            if (b == null) {
                b = a; // 缺失 = 默认
            }
            if (!sameJsonValue(a, b)) {
                return false;
            }
        }
        return true;
    }

    /** 比较两份 settings（只看白名单字段；缺失按默认值补齐）。 */
    public static boolean sameSettings(JsonObject a, JsonObject b) {
        JsonObject defaults = defaultSettings();
        for (String path : SYNC_WHITELIST) {
            JsonElement va = a == null ? null : getPath(a, path);
            JsonElement vb = b == null ? null : getPath(b, path);
            if (va == null) {
                va = getPath(defaults, path);
            }
            if (vb == null) {
                vb = getPath(defaults, path);
            }
            if (!sameJsonValue(va, vb)) {
                return false;
            }
        }
        return true;
    }

    private static boolean sameJsonValue(JsonElement a, JsonElement b) {
        boolean aNull = a == null || a.isJsonNull();
        boolean bNull = b == null || b.isJsonNull();
        if (aNull && bNull) {
            return true;
        }
        if (aNull || bNull) {
            return false;
        }
        return a.equals(b);
    }

    /**
     * 字段级合并（「字段合并」选项的纯逻辑）。
     *
     * <p>规则（本地为底）：
     * <ul>
     *   <li>本地字段仍是默认值 → 用云端值（把云端改动带进来）；</li>
     *   <li>本地已改过 → 保留本地值（用户的本地修改优先）。</li>
     * </ul>
     * 合并结果始终包含全部白名单叶子。
     */
    public static JsonObject mergeFields(JsonObject local, JsonObject remote) {
        JsonObject defaults = defaultSettings();
        JsonObject out = new JsonObject();
        for (String path : SYNC_WHITELIST) {
            JsonElement localValue = local == null ? null : getPath(local, path);
            JsonElement defaultValue = getPath(defaults, path);
            JsonElement remoteValue = remote == null ? null : getPath(remote, path);
            JsonElement chosen;
            if (localValue == null && remoteValue == null) {
                chosen = defaultValue;
            } else if (localValue == null || sameJsonValue(localValue, defaultValue)) {
                chosen = remoteValue == null ? defaultValue : remoteValue;
            } else {
                chosen = localValue;
            }
            putPath(out, path, chosen == null ? JsonNull.INSTANCE : chosen.deepCopy());
        }
        return out;
    }

    // ==================== 升级兼容：未知字段保留 ====================

    /**
     * 把云端 settings 里「不是白名单字段」的未知叶子原样附加到 payload 上。
     *
     * <p>需求：「未知字段原样保留或忽略不崩溃」。这里选择<b>保留</b>：新版本加的字段，
     * 老客户端不认识但也不会丢；下次上传仍然带着它们回去。黑名单字段一律不保留
     * （就算云端塞了 token 也绝不回传）。
     */
    public static JsonObject withUnknownFields(JsonObject payload, JsonObject cloudSettings) {
        JsonObject out = payload == null ? new JsonObject() : payload.deepCopy();
        if (cloudSettings == null) {
            return out;
        }
        for (String path : flattenLeafPaths(cloudSettings)) {
            if (isAllowedKey(path) || isBlacklistedKey(path)) {
                continue;
            }
            JsonElement value = getPath(cloudSettings, path);
            if (value != null && getPath(out, path) == null) {
                putPath(out, path, value.deepCopy());
            }
        }
        return out;
    }

    /** 去掉 payload 里的未知字段（只要白名单叶子，用于发给服务端的规范化 payload）。 */
    public static JsonObject withoutUnknownFields(JsonObject payload) {
        return whitelistOnly(payload);
    }

    // ==================== 体积 ====================

    /** payload 的 UTF-8 JSON 字节数（服务端限制 256 KB）。 */
    public static int payloadBytes(JsonObject payload) {
        if (payload == null) {
            return 0;
        }
        return GSON.toJson(payload).getBytes(StandardCharsets.UTF_8).length;
    }

    /** payload 是否在服务端 256 KB 限制内。 */
    public static boolean isWithinServerLimit(JsonObject payload) {
        return payloadBytes(payload) <= MAX_SETTINGS_JSON_BYTES;
    }

    // ==================== JSON path 工具（public 便于测试） ====================

    /** 读 JSON path（点分）对应的元素；不存在返回 null。 */
    public static JsonElement getPath(JsonObject root, String path) {
        if (root == null || path == null || path.isEmpty()) {
            return null;
        }
        JsonElement current = root;
        for (String part : path.split("\\.")) {
            if (current == null || !current.isJsonObject()) {
                return null;
            }
            current = current.getAsJsonObject().get(part);
            if (current == null) {
                return null;
            }
        }
        return current;
    }

    /** 写 JSON path（点分）；中间对象不存在会创建。 */
    public static void putPath(JsonObject root, String path, JsonElement value) {
        String[] parts = path.split("\\.");
        JsonObject current = root;
        for (int i = 0; i < parts.length - 1; i++) {
            JsonElement next = current.get(parts[i]);
            if (next == null || !next.isJsonObject()) {
                JsonObject created = new JsonObject();
                current.add(parts[i], created);
                current = created;
            } else {
                current = next.getAsJsonObject();
            }
        }
        current.add(parts[parts.length - 1], value == null ? JsonNull.INSTANCE : value);
    }

    private static List<String> flattenLeafPaths(JsonObject root) {
        List<String> out = new ArrayList<>();
        flattenInto("", root, out);
        return out;
    }

    private static void flattenInto(String prefix, JsonElement element, List<String> out) {
        if (element == null) {
            return;
        }
        if (element.isJsonObject()) {
            for (var entry : element.getAsJsonObject().entrySet()) {
                String next = prefix.isEmpty() ? entry.getKey() : prefix + "." + entry.getKey();
                flattenInto(next, entry.getValue(), out);
            }
        } else if (element.isJsonArray()) {
            JsonArray array = element.getAsJsonArray();
            for (int i = 0; i < array.size(); i++) {
                flattenInto(prefix + "[" + i + "]", array.get(i), out);
            }
        } else if (!element.isJsonNull()) {
            out.add(prefix);
        }
    }
}
