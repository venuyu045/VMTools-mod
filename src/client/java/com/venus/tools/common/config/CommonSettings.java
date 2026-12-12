package com.venus.tools.common.config;

/**
 * 通用界面配置区块（合并前三份 ToolsConfig 里重复的 UI 缩放 / 动画 / Toast 开关）。
 *
 * <p>序列化在主配置 {@code config/toolsmod/config.json} 的 {@code "common"} 对象下。
 *
 * <p>设计原则（与 {@link PingSettings} 一致）：
 * <ul>
 *   <li><b>字段缺失 = 默认值</b>：老版本 config.json 没有该对象，读出来就是默认配置；</li>
 *   <li><b>越界值在 {@link #sanitize()} 里拉回</b>：玩家手改 JSON 写错也不会让界面炸掉。</li>
 * </ul>
 */
public final class CommonSettings {

    /** UI 缩放比例（0.5 ~ 2.0）。 */
    private float uiScale = 1.0f;

    /** 界面打开动画时长（毫秒，0 ~ 1000）。 */
    private int animationDuration = 200;

    /** 是否显示 Toast 通知。 */
    private boolean toastEnabled = true;

    /** 界面外观主题（{@code mc_vanilla} / {@code dark_green}）。 */
    private String uiTheme = UiTheme.MC_VANILLA.id();

    /** 把越界值拉回合法区间。 */
    void sanitize() {
        if (!Float.isFinite(uiScale)) {
            uiScale = 1.0f;
        } else {
            uiScale = Math.max(0.5f, Math.min(2.0f, uiScale));
        }
        animationDuration = Math.max(0, Math.min(1000, animationDuration));
        uiTheme = UiTheme.byId(uiTheme).id();
    }

    public float getUiScale() {
        return uiScale;
    }

    public void setUiScale(float uiScale) {
        this.uiScale = Math.max(0.5f, Math.min(2.0f, uiScale));
    }

    public int getAnimationDuration() {
        return animationDuration;
    }

    public void setAnimationDuration(int animationDuration) {
        this.animationDuration = Math.max(0, Math.min(1000, animationDuration));
    }

    public boolean isToastEnabled() {
        return toastEnabled;
    }

    public void setToastEnabled(boolean toastEnabled) {
        this.toastEnabled = toastEnabled;
    }

    public UiTheme getUiTheme() {
        return UiTheme.byId(uiTheme);
    }

    public void setUiTheme(UiTheme theme) {
        this.uiTheme = (theme == null ? UiTheme.MC_VANILLA : theme).id();
    }
}
