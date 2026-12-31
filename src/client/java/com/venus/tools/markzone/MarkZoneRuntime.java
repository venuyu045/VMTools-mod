package com.venus.tools.markzone;

import com.venus.tools.ToolsClient;
import com.venus.tools.common.config.ToolsConfig;
import com.venus.tools.fashion.ping.net.PingAuthBridge;
import net.minecraft.client.gui.screens.Screen;

/**
 * 「标记区」模块的运行时入口（把单机存储 / 合作服务 / token 源接在一起）。
 *
 * <p>本类只做「接线」，业务逻辑都在 {@link MarkZoneStore} / {@link CoopRoomService} 里。
 * 接入点（ToolsClient / LevelRendererMixin / ToolsKeyMappings / UnifiedConfigScreen / lang）
 * 的精确代码片段见 {@code docs/MARKZONE_INTEGRATION.md}。
 *
 * <p>token 复用时装同步的会话（与 {@code PingAuthBridge#ensureSession()} 同一条路）：
 * 后端 {@code /api/coop-rooms} 接受 {@code aud ∈ {fashion, ping}} 的同一个 Bearer token。
 */
public final class MarkZoneRuntime {

    private static volatile CoopRoomService coopService;

    private MarkZoneRuntime() {
    }

    /** 进程启动时调一次（ToolsClient#onInitializeClient）：把两个存储都初始化出来。 */
    public static void initialize() {
        MarkZoneStore.shared();
        coop();
    }

    public static MarkZoneStore singleStore() {
        return MarkZoneStore.shared();
    }

    /** 合作房间服务（懒创建；apiBaseUrl 从当前配置的 fashion.apiBaseUrl 动态推导）。 */
    public static CoopRoomService coop() {
        CoopRoomService current = coopService;
        if (current == null) {
            synchronized (MarkZoneRuntime.class) {
                current = coopService;
                if (current == null) {
                    ToolsClient client = ToolsClient.getInstance();
                    ToolsConfig config = client == null ? null : client.getConfig();
                    String apiBase = config == null ? "" : config.getApiBaseUrl();
                    current = new CoopRoomService(new CoopRoomApi(apiBase), apiBase, MarkZonePaths.coopCacheFile());
                    PingAuthBridge authBridge = new PingAuthBridge();
                    current.setTokenSource(() -> authBridge.ensureSession()
                            .thenApply(session -> session == null ? "" : session.token()));
                    coopService = current;
                }
            }
        }
        return current;
    }

    /** 如果还没创建过合作服务，返回 null（渲染层不想因为渲染就触发创建）。 */
    public static CoopRoomService coopOrNull() {
        return coopService;
    }

    /** 进服（ClientPlayConnectionEvents.JOIN）：重新探测绑定状态。 */
    public static void onJoin() {
        try {
            coop().onJoin();
        } catch (Throwable ignored) {
            // 进服回调里任何异常都不能影响游戏
        }
    }

    /** 退服（ClientPlayConnectionEvents.DISCONNECT）：立刻清空活动房间缓存（防串房）。 */
    public static void onDisconnect() {
        CoopRoomService service = coopService;
        if (service != null) {
            try {
                service.onDisconnect();
            } catch (Throwable ignored) {
                // 忽略
            }
        }
    }

    /** 每 tick（ClientTickEvents.END_CLIENT_TICK）：合作房间的增量刷新节流。 */
    public static void tick() {
        CoopRoomService service = coopService;
        if (service != null) {
            try {
                service.tick();
            } catch (Throwable ignored) {
                // 忽略
            }
        }
    }

    /** 退出游戏（ClientLifecycleEvents.CLIENT_STOPPING）：单机标记区落盘。 */
    public static void saveAll() {
        try {
            MarkZoneStore store = MarkZoneStore.shared();
            if (store != null) {
                store.saveNow();
                store.flush();
            }
        } catch (Throwable ignored) {
            // 忽略
        }
    }

    /** 打开「标记区」主界面（快捷键动作用）。 */
    public static void openScreen(Screen parent) {
        com.venus.tools.markzone.gui.MarkZoneScreen.open(parent);
    }

    /** 配置热更新（apiBaseUrl 改了）后丢掉旧实例：下次访问按新地址重建。 */
    public static void reset() {
        CoopRoomService old = coopService;
        coopService = null;
        if (old != null) {
            old.clearActiveRoom();
        }
    }
}
