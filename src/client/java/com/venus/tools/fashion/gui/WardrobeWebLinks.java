package com.venus.tools.fashion.gui;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;

/**
 * 网站「时装中心」外链的纯函数推导（不依赖任何 Minecraft 类，可单测）。
 *
 * <p>站点地址不写死：始终从玩家配置的 {@code apiBaseUrl} 动态推导。后端地址通常长这样：
 * <ul>
 *   <li>{@code https://host/api/fashion} → 站点根 {@code https://host}</li>
 *   <li>{@code https://host/api} → 站点根 {@code https://host}</li>
 *   <li>{@code https://host:8443/api/fashion/} → 站点根 {@code https://host:8443}</li>
 * </ul>
 * 然后拼上网站前端的固定路由 {@code /fashion/wardrobe}（我的衣柜）、{@code /fashion/store}
 * （时装商店）与 {@code /fashion/bind}（时装绑定）。
 *
 * <p>外链在真正打开前还要过 {@link #isAllowedExternalUrl(String)}：<b>只允许 http / https</b>。
 * 其它 scheme（{@code javascript:} / {@code file:} / {@code data:} …）一律拒绝。
 */
public final class WardrobeWebLinks {

    /** 我的衣柜（时装中心）页面路径。 */
    public static final String WARDROBE_PATH = "/fashion/wardrobe";
    /** 时装商店页面路径。 */
    public static final String STORE_PATH = "/fashion/store";
    /** 时装绑定页面路径。 */
    public static final String BIND_PATH = "/fashion/bind";

    private WardrobeWebLinks() {
    }

    /**
     * 从 {@code apiBaseUrl} 取站点根：{@code scheme://host[:port]}（不含路径、userinfo、查询串）。
     *
     * @return 站点根；入参为空 / 不是合法 http(s) 地址时返回空串（调用方据此隐藏或提示）
     */
    public static String siteRoot(String apiBaseUrl) {
        if (apiBaseUrl == null) {
            return "";
        }
        String raw = apiBaseUrl.trim();
        if (raw.isEmpty()) {
            return "";
        }
        try {
            URI uri = new URI(raw);
            String scheme = uri.getScheme();
            String host = uri.getHost();
            if (scheme == null || host == null || host.isBlank()) {
                return "";
            }
            scheme = scheme.toLowerCase(Locale.ROOT);
            if (!"http".equals(scheme) && !"https".equals(scheme)) {
                return "";
            }
            String root = scheme + "://" + host.toLowerCase(Locale.ROOT);
            int port = uri.getPort();
            return port >= 0 ? root + ":" + port : root;
        } catch (URISyntaxException e) {
            return "";
        }
    }

    /** 「我的衣柜 / 时装中心」外链；推导不出站点根时返回空串。 */
    public static String wardrobeUrl(String apiBaseUrl) {
        return withPath(apiBaseUrl, WARDROBE_PATH);
    }

    /** 「时装商店」外链；推导不出站点根时返回空串。 */
    public static String storeUrl(String apiBaseUrl) {
        return withPath(apiBaseUrl, STORE_PATH);
    }

    /** 「时装绑定」外链；推导不出站点根时返回空串。 */
    public static String bindUrl(String apiBaseUrl) {
        return withPath(apiBaseUrl, BIND_PATH);
    }

    private static String withPath(String apiBaseUrl, String path) {
        String root = siteRoot(apiBaseUrl);
        return root.isEmpty() ? "" : root + path;
    }

    /**
     * 外链 scheme 白名单校验：只允许 http:// 与 https://（且必须有主机名）。
     *
     * <p>纯函数：按钮点击后、弹确认框前先过这一关 —— 即使配置被手改成
     * {@code javascript:...} 或 {@code file:...} 也绝不会交给浏览器 / 系统！
     */
    public static boolean isAllowedExternalUrl(String url) {
        if (url == null || url.isBlank()) {
            return false;
        }
        try {
            URI uri = new URI(url.trim());
            String scheme = uri.getScheme();
            if (scheme == null) {
                return false;
            }
            scheme = scheme.toLowerCase(Locale.ROOT);
            if (!"http".equals(scheme) && !"https".equals(scheme)) {
                return false;
            }
            String host = uri.getHost();
            return host != null && !host.isBlank();
        } catch (URISyntaxException e) {
            return false;
        }
    }
}
