package com.venus.tools.fashion.gui;

/**
 * 衣柜「数据来源」的纯逻辑判定（不依赖任何 Minecraft 类，可单测）。
 *
 * <p>核心约束（R4）：<b>只有 FILTERED（已绑定 + 已加载）才显示网站衣柜收藏。</b>
 * 其余三种状态都不能回退到「显示本地全部时装包」——
 * 本地 {@code packs/} 里很多包是别人穿戴时触发整包下载的，那只是渲染用的，
 * 不代表「我可选」。非 FILTERED 状态下唯一允许显示的是内置官方免费演示包
 * （{@code DefaultPackInstaller} 的 BUNDLED target = {@code official}，按包判断）。
 */
public final class WardrobeSourcePolicy {

    /**
     * 衣柜列表的数据来源，决定列表内容与状态文案。
     *
     * <p>这个枚举存在的意义：让"为什么我的衣柜变了"这件事在界面上自己解释清楚，
     * 而不是让玩家去猜 / 去翻日志。
     */
    public enum Source {
        /** 已绑定 + 已加载：只显示网站衣柜收藏。 */
        FILTERED,
        /** 服务端明确说该身份没绑定网站账号：只显示官方免费演示包 + 绑定引导。 */
        UNLINKED,
        /** 收藏还没成功加载过（断网 / 纯本地模式）：只显示官方免费演示包 + 重试提示。 */
        NOT_LOADED,
        /** 配置里关掉了「只显示衣柜收藏」：只显示官方免费演示包 + 开关关闭提示。 */
        DISABLED
    }

    private WardrobeSourcePolicy() {
    }

    /**
     * 由配置开关 / 加载状态 / 绑定状态推出数据来源。
     *
     * <p>优先级和原实现保持一致：配置开关 &gt; 是否加载过 &gt; 是否绑定。
     * 先判「加载过」再判「绑定」：没加载过时 {@code linked} 一定是 {@code false}，
     * 不能把「还没拉到」误报成「未绑定」。
     */
    public static Source resolve(boolean filterEnabled, boolean loaded, boolean linked) {
        if (!filterEnabled) {
            return Source.DISABLED;
        }
        if (!loaded) {
            return Source.NOT_LOADED;
        }
        return linked ? Source.FILTERED : Source.UNLINKED;
    }

    /**
     * 这个来源下，能否把「本地已安装的任意时装包」列进衣柜。
     *
     * <p>永远只有 FILTERED（走网站收藏列表）不是「本地包全列」；其余状态一律不要
     * 「本地全部」，只能走 {@link #allowsBundledDemoOnly(Source)} 的官方演示包白名单。
     */
    public static boolean allowsArbitraryLocalPacks(Source source) {
        return false;
    }

    /** 非 FILTERED 状态只允许内置官方免费演示包（按包 / 套装判断）。 */
    public static boolean allowsBundledDemoOnly(Source source) {
        return source != null && source != Source.FILTERED;
    }
}
