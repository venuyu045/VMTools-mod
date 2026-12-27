package com.venus.tools.common.update;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VersionComparatorTest {

    @Test
    void comparesStandardAndPrefixedVersions() {
        assertTrue(VersionComparator.isNewer("5.22.0", "5.21.0"));
        assertTrue(VersionComparator.isNewer("v5.22.0", "5.21.9"));
        assertTrue(VersionComparator.isNewer("mc26.3-6.0.0", "5.99.9"));
        assertFalse(VersionComparator.isNewer("5.21.0", "5.21.0"));
        assertFalse(VersionComparator.isNewer("5.20.9", "5.21.0"));
        assertTrue(VersionComparator.isNewer("5.22.0", "5.22.0-beta.1"));
        assertFalse(VersionComparator.isNewer("5.22.0-beta.1", "5.22.0"));
        assertEquals(0, VersionComparator.compare("v5.21", "5.21.0"));
    }

    @Test
    void derivesCommunityUrlsFromFashionApi() {
        String api = "https://www.venusyu045.cn/api/fashion";
        assertEquals("https://www.venusyu045.cn", VersionComparator.deriveSiteOrigin(api));
        assertEquals("https://www.venusyu045.cn/api/community/mods",
                VersionComparator.deriveCommunityModsApiUrl(api));
        assertEquals("https://www.venusyu045.cn/api/community/mod-announcements?mod_id=abc123",
                VersionComparator.deriveModAnnouncementsApiUrl(api, "abc123"));
        assertEquals("https://www.venusyu045.cn/mods", VersionComparator.deriveModsPageUrl(api));
        assertEquals("", VersionComparator.deriveCommunityModsApiUrl(""));
        assertEquals("", VersionComparator.deriveCommunityModsApiUrl("javascript:alert(1)"));
    }

    @Test
    void parsesUpdateResponseAndResolvesRelativeDownloadUrl() {
        String json = """
                {
                  "items": [
                    {
                      "id": "other-1",
                      "name": "OtherMod",
                      "latest_version": "9.9.9",
                      "repo_url": "https://example.com/other"
                    },
                    {
                      "id": "dd96bbca75d8488eba456ecbd2af3507",
                      "name": "VMTools (Venus Mc Tools)",
                      "latest_version": "5.22.0",
                      "mc_version": "26.3",
                      "file_size": "1.32 MB",
                      "download_url": "/api/community/mods/download/vmtools-mc26.3-5.22.0.jar",
                      "repo_url": "https://github.com/venuyu045/VMTools-mod"
                    }
                  ]
                }
                """;
        VersionComparator.UpdateInfo update = VersionComparator.findVmtoolsUpdate(
                json, "5.21.0", "https://www.venusyu045.cn");
        assertNotNull(update);
        assertEquals("dd96bbca75d8488eba456ecbd2af3507", update.modId());
        assertEquals("5.22.0", update.latestVersion());
        assertEquals("5.21.0", update.currentVersion());
        assertEquals("26.3", update.mcVersion());
        assertEquals("https://www.venusyu045.cn/mods", update.pageUrl());
        assertEquals("https://www.venusyu045.cn/api/community/mods/download/vmtools-mc26.3-5.22.0.jar",
                update.downloadUrl());

        assertNull(VersionComparator.findVmtoolsUpdate(json, "5.22.0", "https://www.venusyu045.cn"));
        assertNull(VersionComparator.findVmtoolsUpdate(json, "5.23.0", "https://www.venusyu045.cn"));
    }

    @Test
    void extractsDiffSummaryWithinVersionRangeAndSkipsBoilerplate() {
        String anns = """
                {
                  "items": [
                    {
                      "version": "5.23.0",
                      "title": "VMTools 5.23.0 更新公告",
                      "pinned": true,
                      "content": "【新增 · 5.23.0】\\n• 新增更新差异摘要预览：自动汇总当前到最新版本的重要更新。\\n• 优化聊天栏排版与链接悬停提示。\\n\\n【前置依赖】\\nMinecraft 26.3 · Fabric API"
                    },
                    {
                      "version": "5.22.0",
                      "title": "VMTools 5.22.0 更新公告",
                      "pinned": false,
                      "content": "【新增 · 5.22.0】\\n• 新增自动更新检查与游戏内网站跳转提示：进服后后台静默检查。\\n• 检测到新版本后推送可点击链接。\\n• 统一设置页新增开关与手动检查按钮。"
                    },
                    {
                      "version": "5.21.0",
                      "title": "VMTools 5.21.0 更新公告",
                      "pinned": false,
                      "content": "【新增 · 5.21.0】\\n• 生电辅助新增「禁用灵魂沙减速」：踩在灵魂沙上不受减速影响。\\n\\n【近期重要更新】\\n• 5.20.2：瘦身 JAR。"
                    },
                    {
                      "version": "5.20.2",
                      "title": "VMTools 5.20.2 更新公告",
                      "pinned": false,
                      "content": "• 不应包含当前版本。"
                    }
                  ]
                }
                """;
        VersionComparator.DiffSummary diff = VersionComparator.extractDiffSummary(anns, "5.20.2", "5.23.0", 2, 4);
        assertFalse(diff.isEmpty());
        assertEquals(4, diff.entries().size());
        assertEquals("5.23.0", diff.entries().get(0).version());
        assertEquals("新增更新差异摘要预览", diff.entries().get(0).summary());
        assertEquals("5.22.0", diff.entries().get(2).version());
        assertEquals("新增自动更新检查与游戏内网站跳转提示", diff.entries().get(2).summary());
        assertEquals(2, diff.omittedCount()); // 5.22.0 的第 3 条 + 5.21.0 的 1 条
        assertTrue(diff.entries().stream().noneMatch(e -> e.summary().contains("Fabric API")));
        assertTrue(diff.entries().stream().noneMatch(e -> e.summary().contains("不应包含")));
        assertTrue(diff.entries().stream().noneMatch(e -> e.summary().contains("瘦身 JAR")));
    }

    @Test
    void rejectsUnsafeUrls() {
        assertEquals("", VersionComparator.resolveSafeUrl("https://www.venusyu045.cn", "javascript:alert(1)"));
        assertEquals("", VersionComparator.resolveSafeUrl("https://www.venusyu045.cn", "//evil.com/a.jar"));
        assertEquals("https://github.com/venuyu045/VMTools-mod",
                VersionComparator.resolveSafeUrl("https://www.venusyu045.cn", "https://github.com/venuyu045/VMTools-mod"));
    }
}
