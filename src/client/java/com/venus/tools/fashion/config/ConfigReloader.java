package com.venus.tools.fashion.config;

import com.venus.tools.ToolsClient;
import com.venus.tools.common.config.ToolsConfig;
import com.venus.tools.common.keybind.ToolsKeyMappings;
import com.venus.tools.emote.EmoteService;
import com.venus.tools.fashion.cosmetic.PackLoader;
import com.venus.tools.fashion.loadout.LoadoutService;
import com.venus.tools.fashion.ping.PingService;
import com.venus.tools.fashion.render.CosmeticAssets;
import com.venus.tools.fashion.sync.AssetSyncService;
import com.venus.tools.fashion.sync.SyncService;
import com.venus.tools.presence.PresenceService;

/**
 * 配置热更新：不重启游戏就能让 {@code config.json} 的改动生效。
 *
 * <p>为什么需要：{@code SyncService#initialize} 只在启动时跑一次，改 {@code apiBaseUrl}
 * 必须重启游戏，玩家体验很差（见 {@code 开发路线图.md} §4「配置热更新」）。
 *
 * <p>执行顺序有讲究：
 * <ol>
 *   <li>重新读文件（失败则保留旧配置）；</li>
 *   <li>重建同步层（换地址 / 换开关）；</li>
 *   <li>重扫时装包 + 清渲染缓存（包目录可能被用户改过）。</li>
 * </ol>
 * 所有调用都在主线程，可以安全触碰 {@code CosmeticAssets}（贴图上传需要 GL 上下文）。
 */
public final class ConfigReloader {

    private ConfigReloader() {
    }

    /**
     * 重新加载配置并应用。
     *
     * @return 时装包数量（用于命令输出）
     */
    public static int reload() {
        ToolsClient client = ToolsClient.getInstance();
        if (client == null) {
            return 0;
        }
        ToolsConfig fresh = ToolsConfig.load();
        client.replaceConfig(fresh);
        ToolsKeyMappings.syncFromConfig(fresh);

        SyncService.getInstance().initialize(fresh);
        AssetSyncService.getInstance().initialize(fresh);
        // 标点中继依赖同步层的新 FashionAuth 实例，必须在它重建之后再重启
        PingService.getInstance().applyConfig(fresh);
        PresenceService.getInstance().applyConfig(fresh);
        EmoteService.getInstance().applyConfig(fresh);
        // R10 设置同步：重读 apiBaseUrl / 状态
        com.venus.tools.common.sync.SettingsSyncService.getInstance().initialize(fresh);
        // R3 标记区：apiBaseUrl 可能变化，重置服务缓存以便下次按新地址构建
        com.venus.tools.markzone.MarkZoneRuntime.reset();

        PackLoader.LoadResult result = PackLoader.reload();
        LoadoutService.getInstance().invalidate();
        CosmeticAssets.invalidate();

        // 若玩家已在游戏世界/多人服内，立刻恢复网络会话，避免改完配置仍停留在未连接状态
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        if (mc != null && mc.getConnection() != null) {
            SyncService.getInstance().onJoin();
            AssetSyncService.getInstance().onJoin();
            PingService.getInstance().onJoin();
            PresenceService.getInstance().onJoin();
            EmoteService.getInstance().onJoin();
        }
        return result.cosmeticCount();
    }
}
