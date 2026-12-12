package com.venus.tools.common.config;

/**
 * UI 预览器用的 {@link ToolsConfig} 内存替身，避免触发 Fabric 配置盘读写。
 */
public final class ToolsConfig {

    private CommonSettings common = new CommonSettings();
    private WaypointSettings waypoint = new WaypointSettings();
    private FashionSettings fashion = new FashionSettings();
    private PingSettings ping = new PingSettings();

    public static ToolsConfig load() {
        return new ToolsConfig();
    }

    public void save() {
    }

    public CommonSettings getCommon() {
        return common;
    }

    public void setCommon(CommonSettings common) {
        this.common = common == null ? new CommonSettings() : common;
    }

    public WaypointSettings getWaypoint() {
        return waypoint;
    }

    public void setWaypoint(WaypointSettings waypoint) {
        this.waypoint = waypoint == null ? new WaypointSettings() : waypoint;
    }

    public FashionSettings getFashion() {
        return fashion;
    }

    public void setFashion(FashionSettings fashion) {
        this.fashion = fashion == null ? new FashionSettings() : fashion;
    }

    public PingSettings getPing() {
        return ping;
    }

    public void setPing(PingSettings ping) {
        this.ping = ping == null ? new PingSettings() : ping;
    }

    public boolean isAutoConfirmTeleport() {
        return waypoint.isAutoConfirmTeleport();
    }

    public void setAutoConfirmTeleport(boolean value) {
        waypoint.setAutoConfirmTeleport(value);
    }

    public String getConfirmCommand() {
        return waypoint.getConfirmCommand();
    }

    public void setConfirmCommand(String value) {
        waypoint.setConfirmCommand(value);
    }

    public int getConfirmDelay() {
        return waypoint.getConfirmDelay();
    }

    public void setConfirmDelay(int value) {
        waypoint.setConfirmDelay(value);
    }

    public boolean isFreezeEnabled() {
        return waypoint.isFreezeEnabled();
    }

    public void setFreezeEnabled(boolean value) {
        waypoint.setFreezeEnabled(value);
    }

    public float getUiScale() {
        return common.getUiScale();
    }

    public void setUiScale(float value) {
        common.setUiScale(value);
    }

    public int getAnimationDuration() {
        return common.getAnimationDuration();
    }

    public void setAnimationDuration(int value) {
        common.setAnimationDuration(value);
    }

    public boolean isEnabled() {
        return fashion.isEnabled();
    }

    public void setEnabled(boolean value) {
        fashion.setEnabled(value);
    }

    public boolean isRenderOtherPlayers() {
        return fashion.isRenderOtherPlayers();
    }

    public void setRenderOtherPlayers(boolean value) {
        fashion.setRenderOtherPlayers(value);
    }

    public double getRenderDistance() {
        return fashion.getRenderDistance();
    }

    public void setRenderDistance(double value) {
        fashion.setRenderDistance(value);
    }

    public float getScale() {
        return fashion.getScale();
    }

    public void setScale(float value) {
        fashion.setScale(value);
    }

    public String getApiBaseUrl() {
        return fashion.getApiBaseUrl();
    }

    public void setApiBaseUrl(String value) {
        fashion.setApiBaseUrl(value);
    }

    public boolean isSyncEnabled() {
        return fashion.isSyncEnabled();
    }

    public void setSyncEnabled(boolean value) {
        fashion.setSyncEnabled(value);
    }

    public String getAuthServer() {
        return fashion.getAuthServer();
    }

    public void setAuthServer(String value) {
        fashion.setAuthServer(value);
    }

    public int getRefreshIntervalSeconds() {
        return fashion.getRefreshIntervalSeconds();
    }

    public void setRefreshIntervalSeconds(int value) {
        fashion.setRefreshIntervalSeconds(value);
    }

    public boolean isWardrobeFilterEnabled() {
        return fashion.isWardrobeFilterEnabled();
    }

    public void setWardrobeFilterEnabled(boolean value) {
        fashion.setWardrobeFilterEnabled(value);
    }

    public boolean isDownloadServerPacks() {
        return fashion.isDownloadServerPacks();
    }

    public void setDownloadServerPacks(boolean value) {
        fashion.setDownloadServerPacks(value);
    }

    public int getMaxPackCacheMb() {
        return fashion.getMaxPackCacheMb();
    }

    public void setMaxPackCacheMb(int value) {
        fashion.setMaxPackCacheMb(value);
    }

    public boolean canSync() {
        return fashion.canSync();
    }

    public boolean isLocalOnly() {
        return fashion.isLocalOnly();
    }

    public boolean isToastEnabled() {
        return common.isToastEnabled();
    }

    public void setToastEnabled(boolean value) {
        common.setToastEnabled(value);
    }

    public UiTheme getUiTheme() {
        return common.getUiTheme();
    }

    public void setUiTheme(UiTheme theme) {
        common.setUiTheme(theme);
    }
}
