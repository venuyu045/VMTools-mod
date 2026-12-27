package com.venus.tools.common.update;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 模组版本号比较、网站更新接口地址推导与差异公告解析（纯 Java，便于单元测试）。
 */
public final class VersionComparator {

    private static final int DEFAULT_MAX_SUMMARY_LEN = 46;

    private VersionComparator() {
    }

    /** 检查到的新版本信息。 */
    public record UpdateInfo(
            String modId,
            String modName,
            String currentVersion,
            String latestVersion,
            String mcVersion,
            String fileSize,
            String pageUrl,
            String downloadUrl,
            String repoUrl
    ) {
    }

    /** 单条跨版本重要更新摘要。 */
    public record DiffEntry(String version, String summary) {
    }

    /** 当前版本 → 最新版本区间的差异公告摘要。 */
    public record DiffSummary(List<DiffEntry> entries, int omittedCount) {
        public static final DiffSummary EMPTY = new DiffSummary(List.of(), 0);

        public boolean isEmpty() {
            return entries == null || entries.isEmpty();
        }
    }

    /** 规整版本号文本：去除空白、前导 {@code v/V} 与可选的 {@code mc26.3-} 前缀。 */
    public static String normalize(String raw) {
        if (raw == null) {
            return "";
        }
        String s = raw.trim();
        if (s.startsWith("v") || s.startsWith("V")) {
            s = s.substring(1).trim();
        }
        if (s.toLowerCase(Locale.ROOT).startsWith("mc")) {
            int dash = s.indexOf('-');
            if (dash > 2 && dash + 1 < s.length()) {
                s = s.substring(dash + 1).trim();
            }
        }
        if (s.startsWith("v") || s.startsWith("V")) {
            s = s.substring(1).trim();
        }
        return s;
    }

    /**
     * 比较两个版本号：{@code > 0} 表示 {@code a > b}，{@code 0} 表示相等，{@code < 0} 表示 {@code a < b}。
     */
    public static int compare(String a, String b) {
        String na = normalize(a);
        String nb = normalize(b);
        if (na.equals(nb)) {
            return 0;
        }
        if (na.isEmpty()) {
            return -1;
        }
        if (nb.isEmpty()) {
            return 1;
        }

        String coreA = stripMeta(na);
        String coreB = stripMeta(nb);
        String preA = extractPrerelease(na);
        String preB = extractPrerelease(nb);

        String[] pa = coreA.split("\\.");
        String[] pb = coreB.split("\\.");
        int len = Math.max(pa.length, pb.length);
        for (int i = 0; i < len; i++) {
            long va = i < pa.length ? parseLongPrefix(pa[i]) : 0L;
            long vb = i < pb.length ? parseLongPrefix(pb[i]) : 0L;
            if (va != vb) {
                return Long.compare(va, vb);
            }
        }

        // 核心数字相同：正式版 > 预发布版
        if (preA.isEmpty() && !preB.isEmpty()) {
            return 1;
        }
        if (!preA.isEmpty() && preB.isEmpty()) {
            return -1;
        }
        return comparePrerelease(preA, preB);
    }

    /** 远端版本是否严格高于当前版本。 */
    public static boolean isNewer(String remote, String current) {
        String r = normalize(remote);
        if (r.isEmpty()) {
            return false;
        }
        return compare(r, current) > 0;
    }

    /** 从时装后端地址推导网站 origin（例如 {@code https://www.venusyu045.cn}）。 */
    public static String deriveSiteOrigin(String fashionApiBaseUrl) {
        String base = trimTrailingSlashes(fashionApiBaseUrl);
        if (base.isEmpty()) {
            return "";
        }
        try {
            URI uri = URI.create(base);
            String scheme = uri.getScheme();
            String authority = uri.getRawAuthority();
            if (scheme == null || authority == null || authority.isBlank()) {
                return "";
            }
            String lower = scheme.toLowerCase(Locale.ROOT);
            if (!lower.equals("http") && !lower.equals("https")) {
                return "";
            }
            return lower + "://" + authority;
        } catch (Exception ignored) {
            return "";
        }
    }

    /** 从时装后端地址推导公开 Mod 列表 API 地址。 */
    public static String deriveCommunityModsApiUrl(String fashionApiBaseUrl) {
        String origin = deriveSiteOrigin(fashionApiBaseUrl);
        if (origin.isEmpty()) {
            return "";
        }
        return origin + "/api/community/mods";
    }

    /** 从时装后端地址推导指定 Mod 的更新公告 API 地址。 */
    public static String deriveModAnnouncementsApiUrl(String fashionApiBaseUrl, String modId) {
        String origin = deriveSiteOrigin(fashionApiBaseUrl);
        if (origin.isEmpty()) {
            return "";
        }
        String base = origin + "/api/community/mod-announcements";
        if (modId == null || modId.isBlank()) {
            return base;
        }
        return base + "?mod_id=" + URLEncoder.encode(modId.trim(), StandardCharsets.UTF_8);
    }

    /** 从时装后端地址推导网站「我的 Mod」页面 URL。 */
    public static String deriveModsPageUrl(String fashionApiBaseUrl) {
        String origin = deriveSiteOrigin(fashionApiBaseUrl);
        if (origin.isEmpty()) {
            return "";
        }
        return origin + "/mods";
    }

    /** 将站内相对路径转换为完整的 http(s) URL；非法协议返回空串。 */
    public static String resolveSafeUrl(String siteOrigin, String rawUrl) {
        if (rawUrl == null) {
            return "";
        }
        String u = rawUrl.trim();
        if (u.isEmpty()) {
            return "";
        }
        if (u.startsWith("/")) {
            if (u.startsWith("//")) {
                return "";
            }
            String origin = trimTrailingSlashes(siteOrigin);
            return origin.isEmpty() ? "" : origin + u;
        }
        String lower = u.toLowerCase(Locale.ROOT);
        if (lower.startsWith("https://") || lower.startsWith("http://")) {
            return u;
        }
        return "";
    }

    /**
     * 解析 {@code GET /api/community/mods} 响应体并查找 VMTools 的新版本。
     *
     * @return 若存在更新则返回 {@link UpdateInfo}；否则返回 {@code null}。
     */
    public static UpdateInfo findVmtoolsUpdate(String jsonBody, String currentVersion, String siteOrigin) {
        JsonArray items = parseItemsArray(jsonBody);
        if (items == null) {
            return null;
        }

        String cleanOrigin = trimTrailingSlashes(siteOrigin);
        String pageUrl = cleanOrigin.isEmpty() ? "" : cleanOrigin + "/mods";
        for (JsonElement el : items) {
            if (!el.isJsonObject()) {
                continue;
            }
            JsonObject obj = el.getAsJsonObject();
            String name = getString(obj, "name");
            String repoUrl = resolveSafeUrl(cleanOrigin, getString(obj, "repo_url"));
            if (!isVmtoolsEntry(name, repoUrl)) {
                continue;
            }
            String latest = normalize(getString(obj, "latest_version"));
            if (!isNewer(latest, currentVersion)) {
                continue;
            }
            String modId = getString(obj, "id");
            String mcVersion = getString(obj, "mc_version");
            String fileSize = getString(obj, "file_size");
            String downloadUrl = resolveSafeUrl(cleanOrigin, getString(obj, "download_url"));
            return new UpdateInfo(
                    modId,
                    name.isEmpty() ? "VMTools" : name,
                    normalize(currentVersion),
                    latest,
                    mcVersion,
                    fileSize,
                    pageUrl,
                    downloadUrl,
                    repoUrl
            );
        }
        return null;
    }

    /**
     * 解析 {@code GET /api/community/mod-announcements} 响应，提取
     * {@code currentVersion < ann.version <= latestVersion} 区间内的重要更新摘要（新版本在前）。
     */
    public static DiffSummary extractDiffSummary(
            String announcementsJson,
            String currentVersion,
            String latestVersion,
            int maxPerVersion,
            int maxTotal
    ) {
        if (maxTotal <= 0 || maxPerVersion <= 0) {
            return DiffSummary.EMPTY;
        }
        JsonArray items = parseItemsArray(announcementsJson);
        if (items == null || items.isEmpty()) {
            return DiffSummary.EMPTY;
        }

        String cur = normalize(currentVersion);
        String lat = normalize(latestVersion);
        record AnnItem(String version, String title, String content, boolean pinned) {}

        Map<String, AnnItem> byVersion = new LinkedHashMap<>();
        for (JsonElement el : items) {
            if (!el.isJsonObject()) {
                continue;
            }
            JsonObject obj = el.getAsJsonObject();
            String ver = normalize(getString(obj, "version"));
            if (ver.isEmpty()) {
                continue;
            }
            if (compare(ver, cur) <= 0 || (!lat.isEmpty() && compare(ver, lat) > 0)) {
                continue;
            }
            boolean pinned = obj.has("pinned") && obj.get("pinned").isJsonPrimitive()
                    && obj.get("pinned").getAsBoolean();
            AnnItem existing = byVersion.get(ver);
            if (existing == null || (pinned && !existing.pinned())) {
                byVersion.put(ver, new AnnItem(ver, getString(obj, "title"), getString(obj, "content"), pinned));
            }
        }

        if (byVersion.isEmpty()) {
            return DiffSummary.EMPTY;
        }

        List<AnnItem> sorted = new ArrayList<>(byVersion.values());
        sorted.sort(Comparator.comparing(AnnItem::version, (a, b) -> compare(b, a)));

        List<DiffEntry> allCandidates = new ArrayList<>();
        int totalDiscovered = 0;
        for (AnnItem ann : sorted) {
            List<String> highlights = extractHighlights(ann.content(), ann.title());
            totalDiscovered += highlights.size();
            int take = Math.min(maxPerVersion, highlights.size());
            for (int i = 0; i < take; i++) {
                allCandidates.add(new DiffEntry(ann.version(), highlights.get(i)));
            }
        }

        if (allCandidates.isEmpty()) {
            return DiffSummary.EMPTY;
        }

        int shown = Math.min(maxTotal, allCandidates.size());
        List<DiffEntry> entries = new ArrayList<>(allCandidates.subList(0, shown));
        int omitted = Math.max(0, totalDiscovered - shown);
        return new DiffSummary(entries, omitted);
    }

    /** 从单条公告正文中提取简要重要变更条目（忽略「近期重要更新」「前置依赖」等非当期段落）。 */
    static List<String> extractHighlights(String content, String title) {
        List<String> result = new ArrayList<>();
        if (content != null && !content.isBlank()) {
            String[] lines = content.split("\\r?\\n");
            for (String raw : lines) {
                String line = raw.trim();
                if (line.isEmpty()) {
                    continue;
                }
                if (isStopSectionHeading(line)) {
                    break;
                }
                if (isSectionHeading(line)) {
                    continue;
                }
                String bullet = stripBulletPrefix(line);
                if (bullet == null) {
                    continue;
                }
                String compact = compactSummaryLine(bullet);
                if (!compact.isEmpty()) {
                    result.add(compact);
                }
            }
        }

        if (result.isEmpty() && title != null && !title.isBlank()) {
            String cleanedTitle = stripMarkdownNoise(title.trim());
            if (!cleanedTitle.isEmpty()) {
                result.add(truncate(cleanedTitle, DEFAULT_MAX_SUMMARY_LEN));
            }
        }
        return result;
    }

    private static boolean isStopSectionHeading(String line) {
        String s = stripHeadingDecor(line);
        if (s.isEmpty()) {
            return false;
        }
        return s.contains("近期重要更新")
                || s.contains("近期更新")
                || s.contains("历史更新")
                || s.contains("前置依赖")
                || s.contains("运行依赖")
                || s.contains("安装说明")
                || s.equals("依赖")
                || s.equalsIgnoreCase("dependencies");
    }

    private static boolean isSectionHeading(String line) {
        return (line.startsWith("【") && line.contains("】")) || line.startsWith("#");
    }

    private static String stripHeadingDecor(String line) {
        if (line.startsWith("【") && line.contains("】")) {
            return line.substring(1, line.indexOf('】')).trim();
        }
        if (line.startsWith("#")) {
            int i = 0;
            while (i < line.length() && line.charAt(i) == '#') {
                i++;
            }
            return line.substring(i).trim();
        }
        return "";
    }

    private static String stripBulletPrefix(String line) {
        if (line.startsWith("•")) {
            return line.substring(1).trim();
        }
        if (line.startsWith("·")) {
            return line.substring(1).trim();
        }
        if (line.startsWith("- ") || line.startsWith("* ")) {
            return line.substring(2).trim();
        }
        return null;
    }

    private static String compactSummaryLine(String raw) {
        String s = stripMarkdownNoise(raw);
        if (s.isEmpty()) {
            return "";
        }
        // 优先取冒号前的核心标题（如果足够长且表达完整，避免长段解释刷屏）
        int cnColon = s.indexOf('：');
        int enColon = s.indexOf(": ");
        int colon = cnColon > 0 ? cnColon : enColon;
        if (colon >= 6 && colon <= DEFAULT_MAX_SUMMARY_LEN) {
            return s.substring(0, colon).trim();
        }
        int period = s.indexOf('。');
        if (period > 0 && period <= DEFAULT_MAX_SUMMARY_LEN) {
            return s.substring(0, period).trim();
        }
        return truncate(s, DEFAULT_MAX_SUMMARY_LEN);
    }

    private static String stripMarkdownNoise(String raw) {
        return raw.replace("**", "")
                .replace("`", "")
                .replaceAll("\\s+", " ")
                .trim();
    }

    private static String truncate(String s, int maxLen) {
        if (s.length() <= maxLen) {
            return s;
        }
        return s.substring(0, maxLen - 1).trim() + "…";
    }

    private static JsonArray parseItemsArray(String jsonBody) {
        if (jsonBody == null || jsonBody.isBlank()) {
            return null;
        }
        JsonElement root = JsonParser.parseString(jsonBody);
        if (root.isJsonArray()) {
            return root.getAsJsonArray();
        }
        if (root.isJsonObject() && root.getAsJsonObject().has("items")
                && root.getAsJsonObject().get("items").isJsonArray()) {
            return root.getAsJsonObject().getAsJsonArray("items");
        }
        return null;
    }

    private static boolean isVmtoolsEntry(String name, String repoUrl) {
        String n = name == null ? "" : name.toLowerCase(Locale.ROOT);
        String r = repoUrl == null ? "" : repoUrl.toLowerCase(Locale.ROOT);
        return n.contains("vmtools")
                || n.contains("venus mc tools")
                || r.contains("vmtools-mod");
    }

    private static String getString(JsonObject obj, String key) {
        if (!obj.has(key) || !obj.get(key).isJsonPrimitive()) {
            return "";
        }
        return obj.get(key).getAsString().trim();
    }

    private static String stripMeta(String v) {
        int plus = v.indexOf('+');
        if (plus >= 0) {
            v = v.substring(0, plus);
        }
        int dash = v.indexOf('-');
        if (dash >= 0) {
            v = v.substring(0, dash);
        }
        return v;
    }

    private static String extractPrerelease(String v) {
        int plus = v.indexOf('+');
        if (plus >= 0) {
            v = v.substring(0, plus);
        }
        int dash = v.indexOf('-');
        if (dash >= 0 && dash + 1 < v.length()) {
            return v.substring(dash + 1);
        }
        return "";
    }

    private static long parseLongPrefix(String seg) {
        long value = 0L;
        boolean hasDigit = false;
        for (int i = 0; i < seg.length(); i++) {
            char c = seg.charAt(i);
            if (c >= '0' && c <= '9') {
                hasDigit = true;
                if (value < Long.MAX_VALUE / 10L) {
                    value = value * 10L + (c - '0');
                } else {
                    value = Long.MAX_VALUE;
                }
            } else {
                break;
            }
        }
        return hasDigit ? value : 0L;
    }

    private static int comparePrerelease(String preA, String preB) {
        String[] pa = preA.split("\\.");
        String[] pb = preB.split("\\.");
        int len = Math.max(pa.length, pb.length);
        for (int i = 0; i < len; i++) {
            if (i >= pa.length) {
                return -1;
            }
            if (i >= pb.length) {
                return 1;
            }
            boolean na = isAllDigits(pa[i]);
            boolean nb = isAllDigits(pb[i]);
            if (na && nb) {
                int cmp = Long.compare(parseLongPrefix(pa[i]), parseLongPrefix(pb[i]));
                if (cmp != 0) {
                    return cmp;
                }
            } else if (na) {
                return -1;
            } else if (nb) {
                return 1;
            } else {
                int cmp = pa[i].compareToIgnoreCase(pb[i]);
                if (cmp != 0) {
                    return cmp;
                }
            }
        }
        return 0;
    }

    private static boolean isAllDigits(String s) {
        if (s.isEmpty()) {
            return false;
        }
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        return true;
    }

    private static String trimTrailingSlashes(String raw) {
        String s = raw == null ? "" : raw.trim();
        while (s.endsWith("/")) {
            s = s.substring(0, s.length() - 1);
        }
        return s;
    }
}
