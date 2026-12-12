package com.venus.tools.fashion.sync;

import net.minecraft.network.chat.Component;

/**
 * UI 预览器用的 {@link AssetSyncService} 替身。
 */
public final class AssetSyncService {

    private static final AssetSyncService INSTANCE = new AssetSyncService();
    private Component status = Component.literal("资源: 4 个包 / 153 KB | 清单 1305");

    public static AssetSyncService getInstance() {
        return INSTANCE;
    }

    public void setStatus(Component status) {
        this.status = status;
    }

    public void requestMissing(String packId) {
    }

    public boolean isPackPending(String packId) {
        return false;
    }

    public Component describeStatus() {
        return status;
    }
}
