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

    /** 是否在进服时自动检查模组新版本并提示网站更新链接。 */
    private boolean checkUpdates = true;

    /** 按下路径点/主菜单快捷键（默认 M）时是否优先打开 Xbox Game Bar 风格主页工作台。 */
    private boolean openHomeByDefault = true;

    /** 是否显示 Toast 通知。 */
    private boolean toastEnabled = true;

    /** 界面外观主题（{@code oak_wood} / {@code deepslate}）。 */
    private String uiTheme = UiTheme.OAK_WOOD.id();

    /** 是否启用 9-Slice 自定义皮肤贴图（Phase 4 换装预留；贴图不存在时自动回退矢量绘制）。 */
    private boolean customSkinEnabled = true;

    /** 是否启用 VMTools 增强 Tab 列表。 */
    private boolean enhancedTabEnabled = true;

    /** 增强 Tab 列表是否将真实玩家与 Bot 分组显示。 */
    private boolean tabGroupBots = true;

    /** 增强 Tab 列表是否显示在线/挂机/Bot 状态徽标。 */
    private boolean tabShowAfkStatus = true;

    /** 增强 Tab 列表服务器/组织前缀展示方案（右键详情显示全部 / 悬停显示服务器与组织）。 */
    private String tabPrefixMode = TabPrefixMode.RIGHT_CLICK_DETAIL.id();

    /** 玩家 Bot/挂机状态后端轮询间隔（秒，5~60）。 */
    private int tabPresencePollSeconds = 10;

    /** 是否启用表情托盘与头顶表情展示。 */
    private boolean emotesEnabled = true;

    /** 表情头顶展示时长（毫秒，1500~8000）。 */
    private int emoteDurationMs = 3500;

    /** 头顶表情最远可见距离（格，8~128）。 */
    private int emoteMaxDistance = 48;

    /**
     * 当前教程内容版本号（大版本新增核心功能引导时递增此值）。
     *
     * <p>v5.13.1 R2 + v5.25.0 合并升级：首次教程扩充为 16 步（含账号绑定 / 标记区 / 单分组导出 /
     * 颜色自定义 / 生电辅助与浮空放置 / 自动逃逸 / 设置同步 / 常见问题）。
     */
    public static final int CURRENT_TUTORIAL_VERSION = 2;

    /** 表情径向轮盘半径（像素，52~110）。 */
    private int emoteWheelRadius = 72;

    /** 是否已完成或跳过首次进世界的新手分步教程。 */
    private boolean tutorialCompleted = false;

    /** 已完成的新手教程版本号。 */
    private int tutorialVersion = 0;

    /** 把越界值拉回合法区间。 */
    void sanitize() {
        if (!Float.isFinite(uiScale)) {
            uiScale = 1.0f;
        } else {
            uiScale = Math.max(0.5f, Math.min(2.0f, uiScale));
        }
        animationDuration = Math.max(0, Math.min(1000, animationDuration));
        uiTheme = UiTheme.byId(uiTheme).id();
        tabPrefixMode = TabPrefixMode.byId(tabPrefixMode).id();
        tabPresencePollSeconds = Math.max(5, Math.min(60, tabPresencePollSeconds));
        emoteDurationMs = Math.max(1500, Math.min(8000, emoteDurationMs));
        emoteMaxDistance = Math.max(8, Math.min(128, emoteMaxDistance));
        emoteWheelRadius = Math.max(52, Math.min(110, emoteWheelRadius));
        tutorialVersion = Math.max(0, tutorialVersion);
    }

    public float getUiScale() {
        return uiScale;
    }

    public void setUiScale(float uiScale) {
        if (!Float.isFinite(uiScale)) {
            return;
        }
        this.uiScale = Math.max(0.5f, Math.min(2.0f, uiScale));
    }

    public int getAnimationDuration() {
        return animationDuration;
    }

    public void setAnimationDuration(int animationDuration) {
        this.animationDuration = Math.max(0, Math.min(1000, animationDuration));
    }

    public boolean isCheckUpdates() {
        return checkUpdates;
    }

    public void setCheckUpdates(boolean checkUpdates) {
        this.checkUpdates = checkUpdates;
    }

    public boolean isOpenHomeByDefault() {
        return openHomeByDefault;
    }

    public void setOpenHomeByDefault(boolean openHomeByDefault) {
        this.openHomeByDefault = openHomeByDefault;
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
        this.uiTheme = (theme == null ? UiTheme.OAK_WOOD : theme).id();
    }

    public boolean isCustomSkinEnabled() {
        return customSkinEnabled;
    }

    public void setCustomSkinEnabled(boolean customSkinEnabled) {
        this.customSkinEnabled = customSkinEnabled;
    }

    public boolean isEnhancedTabEnabled() {
        return enhancedTabEnabled;
    }

    public void setEnhancedTabEnabled(boolean enhancedTabEnabled) {
        this.enhancedTabEnabled = enhancedTabEnabled;
    }

    public boolean isEmotesEnabled() {
        return emotesEnabled;
    }

    public void setEmotesEnabled(boolean emotesEnabled) {
        this.emotesEnabled = emotesEnabled;
    }

    public boolean isTabGroupBots() {
        return tabGroupBots;
    }

    public void setTabGroupBots(boolean tabGroupBots) {
        this.tabGroupBots = tabGroupBots;
    }

    public boolean isTabShowAfkStatus() {
        return tabShowAfkStatus;
    }

    public void setTabShowAfkStatus(boolean tabShowAfkStatus) {
        this.tabShowAfkStatus = tabShowAfkStatus;
    }

    public TabPrefixMode getTabPrefixMode() {
        return TabPrefixMode.byId(tabPrefixMode);
    }

    public void setTabPrefixMode(TabPrefixMode mode) {
        this.tabPrefixMode = (mode == null ? TabPrefixMode.RIGHT_CLICK_DETAIL : mode).id();
    }

    public int getTabPresencePollSeconds() {
        return tabPresencePollSeconds;
    }

    public void setTabPresencePollSeconds(int tabPresencePollSeconds) {
        this.tabPresencePollSeconds = Math.max(5, Math.min(60, tabPresencePollSeconds));
    }

    public int getEmoteDurationMs() {
        return emoteDurationMs;
    }

    public void setEmoteDurationMs(int emoteDurationMs) {
        this.emoteDurationMs = Math.max(1500, Math.min(8000, emoteDurationMs));
    }

    public int getEmoteMaxDistance() {
        return emoteMaxDistance;
    }

    public void setEmoteMaxDistance(int emoteMaxDistance) {
        this.emoteMaxDistance = Math.max(8, Math.min(128, emoteMaxDistance));
    }

    public int getEmoteWheelRadius() {
        return emoteWheelRadius;
    }

    public void setEmoteWheelRadius(int emoteWheelRadius) {
        this.emoteWheelRadius = Math.max(52, Math.min(110, emoteWheelRadius));
    }

    public boolean isTutorialCompleted() {
        return tutorialCompleted;
    }

    public void setTutorialCompleted(boolean tutorialCompleted) {
        this.tutorialCompleted = tutorialCompleted;
    }

    public int getTutorialVersion() {
        return tutorialVersion;
    }

    public void setTutorialVersion(int tutorialVersion) {
        this.tutorialVersion = Math.max(0, tutorialVersion);
    }

    /** 是否需要在首次进入世界时自动弹出分步教程。 */
    public boolean shouldShowTutorial() {
        return !tutorialCompleted || tutorialVersion < CURRENT_TUTORIAL_VERSION;
    }

    /** 标记当前版本的新手教程已完成（或已跳过）。 */
    public void markTutorialCompleted() {
        this.tutorialCompleted = true;
        this.tutorialVersion = CURRENT_TUTORIAL_VERSION;
    }
}
