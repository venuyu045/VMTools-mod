package com.venus.tools.emote;

import com.venus.tools.ToolsClient;
import com.venus.tools.common.config.ToolsConfig;
import com.venus.tools.fashion.ping.PingService;
import com.venus.tools.fashion.ping.core.ClientContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;

/**
 * 头顶表情子系统生命周期入口（#7）。
 */
public final class EmoteService {

    private static final EmoteService INSTANCE = new EmoteService();

    private final EmoteStore store = EmoteStore.getInstance();
    private final EmoteRelay relay = new EmoteRelay(PingService.getInstance().authBridge(), store);
    private volatile ToolsConfig config;

    private EmoteService() {
    }

    public static EmoteService getInstance() {
        return INSTANCE;
    }

    public EmoteStore store() {
        return store;
    }

    public EmoteRelay relay() {
        return relay;
    }

    public void initialize(ToolsConfig activeConfig) {
        this.config = activeConfig;
        EmoteRegistry.getInstance().reload();
        EmoteRegistry.getInstance().preloadAsync();
    }

    public void applyConfig(ToolsConfig newConfig) {
        this.config = newConfig;
        if (relay.isStarted()) {
            relay.stop();
            relay.start(newConfig);
        }
    }

    public void onJoin() {
        EmoteRegistry.getInstance().preloadAsync();
        ToolsConfig cfg = currentConfig();
        if (cfg != null) {
            relay.start(cfg);
        }
    }

    public void onDisconnect() {
        relay.stop();
    }

    public void shutdown() {
        relay.stop();
        EmoteRegistry.getInstance().invalidateTextures();
    }

    public void tick() {
        ToolsConfig cfg = currentConfig();
        if (cfg == null) {
            return;
        }
        if (!relay.isStarted() && cfg.getCommon().isEmotesEnabled()
                && Minecraft.getInstance().player != null
                && !ClientContext.roomId().isBlank()) {
            relay.start(cfg);
        }
        relay.tick(cfg);
    }

    /** 触发发送指定表情（含本地立即预览、后端转发与轻柔提示音）。 */
    public void sendEmote(EmoteRegistry.EmoteDef def) {
        if (def == null) {
            return;
        }
        ToolsConfig cfg = currentConfig();
        if (cfg != null && !cfg.getCommon().isEmotesEnabled()) {
            return;
        }
        int durationMs = cfg == null ? 3500 : cfg.getCommon().getEmoteDurationMs();
        relay.sendEmote(def.id(), durationMs);
        playSendSound(cfg);
    }

    /** 打开径向表情轮盘界面。 */
    public void openWheel() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.gui.screen() != null) {
            return;
        }
        ToolsConfig cfg = currentConfig();
        if (cfg != null && !cfg.getCommon().isEmotesEnabled()) {
            return;
        }
        mc.gui.setScreen(new EmoteWheelScreen());
    }

    private void playSendSound(ToolsConfig cfg) {
        if (cfg != null && (!cfg.getPing().isPlaySound() || cfg.getPing().getSoundVolume() <= 0f)) {
            return;
        }
        float volume = cfg == null ? 0.35f : Math.max(0f, Math.min(0.8f, cfg.getPing().getSoundVolume() * 0.55f));
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) {
            return;
        }
        mc.execute(() -> {
            try {
                mc.getSoundManager().play(SimpleSoundInstance.forUI(
                        SoundEvents.NOTE_BLOCK_CHIME.value(), 1.25f, volume));
            } catch (Throwable ignored) {
            }
        });
    }

    private ToolsConfig currentConfig() {
        ToolsConfig cfg = this.config;
        if (cfg != null) {
            return cfg;
        }
        ToolsClient client = ToolsClient.getInstance();
        return client == null ? null : client.getConfig();
    }
}
