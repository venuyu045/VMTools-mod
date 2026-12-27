package com.venus.tools.common.update;

import com.venus.tools.ToolsClient;
import com.venus.tools.common.config.ToolsConfig;
import com.venus.tools.common.gui.component.ToastWidget;
import com.venus.tools.common.util.ChatUtil;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 模组自动更新检查器。
 *
 * <p>进服时后台静默查询网站 {@code GET /api/community/mods}（公开只读接口，复用时装后端域名），
 * 若检测到更高版本则继续拉取 {@code GET /api/community/mod-announcements?mod_id=...} 汇总
 * 当前版本 → 最新版本之间的简要重要更新差异，并在聊天栏推送带可点击跳转链接（打开 {@code /mods} 页面）
 * 的更新提示与轻量 Toast。
 * <ul>
 *   <li>每次启动会话最多自动检查一次，绝不刷屏；</li>
 *   <li>用户清空后端地址（纯本地离线模式）或关闭「启动时自动检查更新」时静默跳过；</li>
 *   <li>公告差异拉取失败时优雅降级为普通版本更新提示；</li>
 *   <li>网络异常/超时仅记录 debug 日志，不影响游玩。</li>
 * </ul>
 */
public final class ModUpdateChecker {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(6);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(8);
    private static final int MAX_HIGHLIGHTS_PER_VERSION = 2;
    private static final int MAX_TOTAL_HIGHLIGHTS = 5;

    private static final ModUpdateChecker INSTANCE = new ModUpdateChecker();

    /** 完整更新通知载荷（版本元数据 + 区间差异摘要）。 */
    public record UpdateNotice(VersionComparator.UpdateInfo info, VersionComparator.DiffSummary diff) {
    }

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(CONNECT_TIMEOUT)
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    private final AtomicBoolean checkedThisSession = new AtomicBoolean(false);
    private final AtomicBoolean checkInFlight = new AtomicBoolean(false);
    private final AtomicReference<UpdateNotice> pendingUpdate = new AtomicReference<>();
    private final AtomicReference<UpdateNotice> latestFound = new AtomicReference<>();

    private ModUpdateChecker() {
    }

    public static ModUpdateChecker getInstance() {
        return INSTANCE;
    }

    /** 获取最近一次检查发现的新版本信息（无更新时为 {@code null}）。 */
    public VersionComparator.UpdateInfo getLatestFound() {
        UpdateNotice notice = latestFound.get();
        return notice == null ? null : notice.info();
    }

    /** 获取最近一次检查发现的完整更新通知（含差异摘要）。 */
    public UpdateNotice getLatestNotice() {
        return latestFound.get();
    }

    /** 进服时自动检查（每次游戏启动仅自动触发一次）。 */
    public void checkOnJoin() {
        ToolsClient client = ToolsClient.getInstance();
        ToolsConfig cfg = client == null ? null : client.getConfig();
        if (cfg == null || !cfg.getCommon().isCheckUpdates()) {
            return;
        }
        String fashionApi = cfg.getFashion().getApiBaseUrl();
        if (VersionComparator.deriveSiteOrigin(fashionApi).isEmpty()) {
            return;
        }
        if (!checkedThisSession.compareAndSet(false, true)) {
            return;
        }
        doCheck(fashionApi, false);
    }

    /** 手动立即检查更新（设置页按钮触发，无论是否有更新都会给出反馈）。 */
    public void checkManually() {
        ToolsClient client = ToolsClient.getInstance();
        ToolsConfig cfg = client == null ? null : client.getConfig();
        String fashionApi = cfg == null ? "" : cfg.getFashion().getApiBaseUrl();
        if (VersionComparator.deriveSiteOrigin(fashionApi).isEmpty()) {
            ToastWidget.showWarning("当前为纯本地模式，未配置网站后端地址");
            return;
        }
        if (checkInFlight.get()) {
            ToastWidget.showInfo("正在检查更新，请稍候…");
            return;
        }
        ToastWidget.showInfo("正在检查 VMTools 新版本…");
        doCheck(fashionApi, true);
    }

    private void doCheck(String fashionApi, boolean manual) {
        if (!checkInFlight.compareAndSet(false, true)) {
            return;
        }
        String origin = VersionComparator.deriveSiteOrigin(fashionApi);
        String apiUrl = VersionComparator.deriveCommunityModsApiUrl(fashionApi);
        String currentVersion = ToolsClient.version();

        URI uri;
        try {
            uri = URI.create(apiUrl);
        } catch (Exception e) {
            checkInFlight.set(false);
            if (manual) {
                ToastWidget.showError("更新检查地址无效");
            }
            return;
        }

        HttpRequest req = HttpRequest.newBuilder(uri)
                .timeout(REQUEST_TIMEOUT)
                .header("Accept", "application/json")
                .header("User-Agent", "VMTools/" + currentVersion)
                .GET()
                .build();

        http.sendAsync(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
                .thenCompose(resp -> {
                    if (resp.statusCode() / 100 != 2) {
                        ToolsClient.LOGGER.debug("检查模组更新返回 HTTP {}", resp.statusCode());
                        if (manual) {
                            ToastWidget.showWarning("检查更新失败（HTTP " + resp.statusCode() + "）");
                        }
                        return CompletableFuture.completedFuture((UpdateNotice) null);
                    }
                    VersionComparator.UpdateInfo info;
                    try {
                        info = VersionComparator.findVmtoolsUpdate(resp.body(), currentVersion, origin);
                    } catch (Throwable t) {
                        ToolsClient.LOGGER.debug("解析模组更新响应失败（忽略）: {}", t.toString());
                        if (manual) {
                            ToastWidget.showWarning("解析更新信息失败");
                        }
                        return CompletableFuture.completedFuture((UpdateNotice) null);
                    }
                    if (info == null) {
                        if (manual) {
                            ToastWidget.showSuccess("当前已是最新版本 v" + VersionComparator.normalize(currentVersion));
                        }
                        return CompletableFuture.completedFuture((UpdateNotice) null);
                    }
                    return fetchDiffSummary(fashionApi, info, currentVersion)
                            .thenApply(diff -> new UpdateNotice(info, diff));
                })
                .whenComplete((notice, err) -> {
                    checkInFlight.set(false);
                    if (err != null) {
                        ToolsClient.LOGGER.debug("检查模组更新失败（忽略）: {}", err.toString());
                        if (manual) {
                            ToastWidget.showWarning("检查更新失败：网络不可达");
                        }
                        return;
                    }
                    if (notice != null) {
                        latestFound.set(notice);
                        pendingUpdate.set(notice);
                        ToolsClient.LOGGER.info("[更新检查] 发现 VMTools 新版本 v{}（当前 v{}，差异摘要 {} 条）: {}",
                                notice.info().latestVersion(),
                                notice.info().currentVersion(),
                                notice.diff().entries().size(),
                                notice.info().pageUrl());
                        if (manual) {
                            Minecraft mc = Minecraft.getInstance();
                            if (mc == null || mc.player == null || mc.level == null) {
                                ToastWidget.showInfo("发现新版本 v" + notice.info().latestVersion() + "，进入游戏后可在聊天栏跳转更新");
                            }
                        }
                    }
                });
    }

    private CompletableFuture<VersionComparator.DiffSummary> fetchDiffSummary(
            String fashionApi,
            VersionComparator.UpdateInfo info,
            String currentVersion
    ) {
        String annUrl = VersionComparator.deriveModAnnouncementsApiUrl(fashionApi, info.modId());
        if (annUrl.isEmpty()) {
            return CompletableFuture.completedFuture(VersionComparator.DiffSummary.EMPTY);
        }
        URI uri;
        try {
            uri = URI.create(annUrl);
        } catch (Exception ignored) {
            return CompletableFuture.completedFuture(VersionComparator.DiffSummary.EMPTY);
        }
        HttpRequest req = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(6))
                .header("Accept", "application/json")
                .header("User-Agent", "VMTools/" + currentVersion)
                .GET()
                .build();
        return http.sendAsync(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
                .thenApply(resp -> {
                    if (resp.statusCode() / 100 != 2) {
                        return VersionComparator.DiffSummary.EMPTY;
                    }
                    return VersionComparator.extractDiffSummary(
                            resp.body(),
                            info.currentVersion(),
                            info.latestVersion(),
                            MAX_HIGHLIGHTS_PER_VERSION,
                            MAX_TOTAL_HIGHLIGHTS
                    );
                })
                .exceptionally(err -> {
                    ToolsClient.LOGGER.debug("拉取版本差异公告失败（忽略）: {}", err.toString());
                    return VersionComparator.DiffSummary.EMPTY;
                });
    }

    /** 在客户端 tick 中安全地将更新提示投递到聊天栏（保证 player / level 已就绪）。 */
    public void tick(Minecraft client) {
        if (client == null || client.player == null || client.level == null) {
            return;
        }
        UpdateNotice notice = pendingUpdate.getAndSet(null);
        if (notice == null) {
            return;
        }
        sendUpdateChatNotice(notice);
        ToastWidget.showInfo("VMTools 发现新版本 v" + notice.info().latestVersion() + "，查看聊天栏点击链接更新");
    }

    private void sendUpdateChatNotice(UpdateNotice notice) {
        VersionComparator.UpdateInfo info = notice.info();
        VersionComparator.DiffSummary diff = notice.diff() == null ? VersionComparator.DiffSummary.EMPTY : notice.diff();

        MutableComponent line = Component.literal("发现新版本 ")
                .withStyle(ChatFormatting.YELLOW)
                .append(Component.literal("v" + info.latestVersion()).withStyle(ChatFormatting.GREEN, ChatFormatting.BOLD))
                .append(Component.literal("（当前 v" + info.currentVersion() + "）").withStyle(ChatFormatting.GRAY));

        StringBuilder meta = new StringBuilder();
        if (!info.mcVersion().isEmpty()) {
            meta.append("MC ").append(info.mcVersion());
        }
        if (!info.fileSize().isEmpty()) {
            if (meta.length() > 0) {
                meta.append(" · ");
            }
            meta.append(info.fileSize());
        }
        if (meta.length() > 0) {
            line.append(Component.literal(" [" + meta + "]").withStyle(ChatFormatting.DARK_GRAY));
        }

        ChatUtil.showLocalMessage(line);

        if (!diff.isEmpty()) {
            ChatUtil.showLocalMessage(Component.literal("重要更新差异：").withStyle(ChatFormatting.GOLD));
            for (VersionComparator.DiffEntry entry : diff.entries()) {
                MutableComponent bullet = Component.literal("  • ").withStyle(ChatFormatting.DARK_GRAY)
                        .append(Component.literal("v" + entry.version() + " ").withStyle(ChatFormatting.AQUA))
                        .append(Component.literal(entry.summary()).withStyle(ChatFormatting.WHITE));
                ChatUtil.showLocalMessage(bullet);
            }
            if (diff.omittedCount() > 0) {
                ChatUtil.showLocalMessage(Component.literal("  … 另有 " + diff.omittedCount() + " 条更新，点击下方链接查看完整公告")
                        .withStyle(ChatFormatting.GRAY));
            }
        }

        MutableComponent actionLine = Component.literal("  ");
        MutableComponent siteBtn = createLinkButton(
                "[点击前往网站更新]",
                info.pageUrl(),
                "点击在浏览器打开：" + info.pageUrl() + "\n查看完整更新公告并下载最新版本",
                ChatFormatting.AQUA
        );
        if (siteBtn != null) {
            actionLine.append(siteBtn);
        }

        if (!info.repoUrl().isEmpty() && !info.repoUrl().equals(info.pageUrl())) {
            MutableComponent repoBtn = createLinkButton(
                    " [GitHub]",
                    info.repoUrl(),
                    "点击打开仓库：" + info.repoUrl(),
                    ChatFormatting.GRAY
            );
            if (repoBtn != null) {
                actionLine.append(repoBtn);
            }
        }

        ChatUtil.showLocalMessage(actionLine);
    }

    private static MutableComponent createLinkButton(
            String label,
            String url,
            String hoverText,
            ChatFormatting color
    ) {
        URI uri;
        try {
            uri = URI.create(url);
        } catch (Exception ignored) {
            return null;
        }
        return Component.literal(label).withStyle(style -> style
                .withColor(color)
                .withUnderlined(true)
                .withClickEvent(new ClickEvent.OpenUrl(uri))
                .withHoverEvent(new HoverEvent.ShowText(Component.literal(hoverText))));
    }

    public void close() {
        try {
            http.shutdownNow();
        } catch (Throwable t) {
            ToolsClient.LOGGER.debug("关闭更新检查 HttpClient 失败（忽略）: {}", t.toString());
        }
    }
}
