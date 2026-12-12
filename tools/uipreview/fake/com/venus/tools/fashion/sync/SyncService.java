package com.venus.tools.fashion.sync;

import com.venus.tools.common.config.ToolsConfig;
import net.minecraft.network.chat.Component;

/**
 * UI 预览器用的 {@link SyncService} 替身。
 */
public final class SyncService {

    private static final SyncService INSTANCE = new SyncService();
    private Component status = Component.literal("已登录 Venus_Yu (mojang) -> https://www.venusyu045.cn/api/fashion");

    public static SyncService getInstance() {
        return INSTANCE;
    }

    public void initialize(ToolsConfig config) {
    }

    public void setStatus(Component status) {
        this.status = status;
    }

    public void refreshWardrobeIfStale(long maxAgeMs) {
    }

    public void uploadLocalLoadout() {
    }

    public Component describeStatus() {
        return status;
    }
}
