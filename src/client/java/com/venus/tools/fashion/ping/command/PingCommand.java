package com.venus.tools.fashion.ping.command;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.venus.tools.ToolsClient;
import com.venus.tools.common.config.ConfigEntry;
import com.venus.tools.common.config.PingSettings;
import com.venus.tools.common.config.ToolsConfig;
import com.venus.tools.common.gui.UnifiedConfigScreen;
import com.venus.tools.common.keybind.ToolsKeyMappings;
import com.venus.tools.common.util.ChatUtil;
import com.venus.tools.fashion.config.ConfigReloader;
import com.venus.tools.fashion.ping.PingService;
import com.venus.tools.fashion.ping.core.ClientContext;
import com.venus.tools.fashion.ping.core.PingAction;
import com.venus.tools.fashion.ping.core.PingData;
import com.venus.tools.fashion.ping.core.PingKind;
import com.venus.tools.fashion.ping.core.PingRaycast;
import com.venus.tools.fashion.ping.core.RoomKey;
import com.venus.tools.fashion.ping.net.PingRelay;
import com.venus.tools.fashion.ping.render.CameraCapture;
import com.venus.tools.fashion.ping.render.PingRenderer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 标点子命令 —— 挂在 {@code /vmfashion} 下（{@code /vmfashion ping ...}），只在本地执行，不会发给服务器。
 *
 * <p>子命令：
 * <ul>
 *   <li>{@code ping} —— 自动识别准星位置/实体直接标点；</li>
 *   <li>{@code ping <kind>} —— 指定类型标点（default / danger / item / go / help）；</li>
 *   <li>{@code clear} —— 清空当前本地屏幕上显示的全部标点；</li>
 *   <li>{@code status} —— 中继状态 / 房间 / 维度 / token / 标点数；</li>
 *   <li>{@code settings} —— 打开标点设置界面；</li>
 *   <li>{@code config reload} —— 重读 config.json 并重启中继；</li>
 *   <li>{@code debug} —— 打印诊断信息；</li>
 *   <li>{@code help} —— 帮助。</li>
 * </ul>
 */
public final class PingCommand {

    private PingCommand() {
    }

    public static void attach(LiteralArgumentBuilder<FabricClientCommandSource> parent) {
        parent.then(ClientCommands.literal("ping")
                .executes(ctx -> ping(null))
                .then(ClientCommands.literal("send")
                        .then(ClientCommands.argument("kind", StringArgumentType.word())
                                .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(
                                        java.util.Arrays.stream(PingKind.values()).map(PingKind::id), builder))
                                .executes(ctx -> pingByStrictKind(StringArgumentType.getString(ctx, "kind")))))
                .then(ClientCommands.literal("status").executes(ctx -> status()))
                .then(ClientCommands.literal("open").executes(ctx -> ping(null)))
                .then(ClientCommands.literal("clear").executes(ctx -> clear()))
                .then(ClientCommands.literal("settings").executes(ctx -> settings()))
                .then(ClientCommands.literal("help").executes(ctx -> help()))
                .then(ClientCommands.literal("debug").executes(ctx -> debug()))
                .then(ClientCommands.literal("mute")
                        .then(ClientCommands.argument("name", StringArgumentType.word())
                                .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(onlinePlayerNames(), builder))
                                .executes(ctx -> mute(StringArgumentType.getString(ctx, "name")))))
                .then(ClientCommands.literal("unmute")
                        .then(ClientCommands.argument("name", StringArgumentType.word())
                                .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(mutedDisplayNames(), builder))
                                .executes(ctx -> unmute(StringArgumentType.getString(ctx, "name")))))
                .then(ClientCommands.literal("muted").executes(ctx -> muted()))
                .then(ClientCommands.literal("config")
                        .then(ClientCommands.literal("reload").executes(ctx -> configReload())))
                .then(ClientCommands.argument("kind", StringArgumentType.word())
                        .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(
                                java.util.Arrays.stream(PingKind.values()).map(PingKind::id), builder))
                        .executes(ctx -> pingByStrictKind(StringArgumentType.getString(ctx, "kind")))));
    }

    private static int pingByStrictKind(String rawKind) {
        if (rawKind == null || rawKind.isBlank()) {
            return ping(null);
        }
        String lower = rawKind.trim().toLowerCase(java.util.Locale.ROOT);
        for (PingKind k : PingKind.values()) {
            if (k.id().equals(lower)) {
                return ping(k);
            }
        }
        ChatUtil.showLocalMessage(Component.literal("未知的标点子命令或类型: " + rawKind + "（输入 /vmtools ping help 查看帮助）"));
        return 0;
    }

    // ==================== 子命令 ====================

    private static int help() {
        ChatUtil.showLocalMessage(Component.translatable("vmfashion.ping.command.help.header"));
        ChatUtil.showLocalMessage(Component.translatable("vmfashion.ping.command.help.status"));
        ChatUtil.showLocalMessage(Component.translatable("vmfashion.ping.command.help.ping",
                ToolsKeyMappings.pingKeyName()));
        ChatUtil.showLocalMessage(Component.translatable("vmfashion.ping.command.help.clear"));
        ChatUtil.showLocalMessage(Component.translatable("vmfashion.ping.command.help.settings"));
        ChatUtil.showLocalMessage(Component.translatable("vmfashion.ping.command.help.mute"));
        ChatUtil.showLocalMessage(Component.translatable("vmfashion.ping.command.help.unmute"));
        ChatUtil.showLocalMessage(Component.translatable("vmfashion.ping.command.help.muted"));
        ChatUtil.showLocalMessage(Component.translatable("vmfashion.ping.command.help.config"));
        ChatUtil.showLocalMessage(Component.translatable("vmfashion.ping.command.help.debug"));
        return 1;
    }

    private static int mute(String rawName) {
        String trimmed = rawName == null ? "" : rawName.trim();
        if (trimmed.isEmpty()) {
            return 0;
        }
        PingSettings settings = PingService.getInstance().settings();
        UUID onlineUuid = null;
        String exactName = trimmed;
        Minecraft mc = Minecraft.getInstance();
        UUID selfUuid = com.venus.tools.fashion.ping.core.ClientContext.selfUuid();
        String selfName = mc != null && mc.player != null ? mc.player.getScoreboardName() : "";
        if (!selfName.isEmpty() && selfName.equalsIgnoreCase(trimmed)) {
            ChatUtil.showLocalMessage(Component.literal("不能屏蔽自己的标点"));
            return 0;
        }
        ClientPacketListener conn = mc == null ? null : mc.getConnection();
        if (conn != null) {
            for (PlayerInfo info : conn.getOnlinePlayers()) {
                if (info != null && info.getProfile() != null && info.getProfile().name() != null
                        && info.getProfile().name().equalsIgnoreCase(trimmed)) {
                    onlineUuid = info.getProfile().id();
                    exactName = info.getProfile().name();
                    break;
                }
            }
        }
        if (selfUuid != null && selfUuid.equals(onlineUuid)) {
            ChatUtil.showLocalMessage(Component.literal("不能屏蔽自己的标点"));
            return 0;
        }
        settings.mutePlayer(onlineUuid, exactName);
        saveToolsConfigQuietly();
        ChatUtil.showLocalMessage(Component.translatable("vmfashion.ping.command.muted.added", exactName));
        return 1;
    }

    private static int unmute(String rawName) {
        String trimmed = rawName == null ? "" : rawName.trim();
        if (trimmed.isEmpty()) {
            return 0;
        }
        PingSettings settings = PingService.getInstance().settings();
        boolean removed = settings.unmutePlayer(trimmed);
        if (removed) {
            saveToolsConfigQuietly();
            ChatUtil.showLocalMessage(Component.translatable("vmfashion.ping.command.muted.removed", trimmed));
            return 1;
        }
        ChatUtil.showLocalMessage(Component.translatable("vmfashion.ping.command.muted.not_found", trimmed));
        return 0;
    }

    private static int muted() {
        PingSettings settings = PingService.getInstance().settings();
        Map<String, String> map = settings.getMutedPlayers();
        if (map.isEmpty()) {
            ChatUtil.showLocalMessage(Component.translatable("vmfashion.ping.command.muted.empty"));
            return 1;
        }
        ChatUtil.showLocalMessage(Component.translatable("vmfashion.ping.command.muted.header", map.size()));
        for (Map.Entry<String, String> entry : map.entrySet()) {
            String key = entry.getKey();
            String val = entry.getValue();
            String line = key.equalsIgnoreCase(val) ? val : val + " (" + key + ")";
            ChatUtil.showLocalMessage(Component.literal("  - " + line));
        }
        return 1;
    }

    private static List<String> onlinePlayerNames() {
        List<String> names = new ArrayList<>();
        Minecraft mc = Minecraft.getInstance();
        ClientPacketListener conn = mc == null ? null : mc.getConnection();
        UUID self = ClientContext.selfUuid();
        if (conn != null) {
            for (PlayerInfo info : conn.getOnlinePlayers()) {
                if (info != null && info.getProfile() != null && info.getProfile().name() != null) {
                    if (self != null && self.equals(info.getProfile().id())) {
                        continue;
                    }
                    names.add(info.getProfile().name());
                }
            }
        }
        return names;
    }

    private static List<String> mutedDisplayNames() {
        PingSettings settings = PingService.getInstance().settings();
        return new ArrayList<>(settings.getMutedPlayers().values());
    }

    private static void saveToolsConfigQuietly() {
        ToolsClient client = ToolsClient.getInstance();
        if (client != null) {
            ToolsConfig cfg = client.getConfig();
            if (cfg != null) {
                cfg.save();
            }
        }
    }

    private static int status() {
        PingRelay relay = PingService.getInstance().relay();
        String backend = PingService.getInstance().authBridge().apiBaseUrl();
        String room = relay.roomId();
        ChatUtil.showLocalMessage(Component.translatable("vmfashion.ping.command.status.state",
                Component.translatable(stateKey(relay.state()))));
        ChatUtil.showLocalMessage(Component.translatable("vmfashion.ping.command.status.room",
                room.isBlank()
                        ? Component.translatable("vmfashion.ping.command.status.room.none")
                        : Component.literal(room)));
        ChatUtil.showLocalMessage(Component.translatable("vmfashion.ping.command.status.dimension",
                Component.literal(relay.dimension().isBlank() ? "-" : relay.dimension())));
        ChatUtil.showLocalMessage(Component.translatable("vmfashion.ping.command.status.pings",
                Component.literal(String.valueOf(relay.store().size()))));
        ChatUtil.showLocalMessage(Component.translatable("vmfashion.ping.command.status.backend",
                Component.literal(backend.isBlank()
                        ? Component.translatable("vmfashion.ping.command.status.backend.off").getString()
                        : backend)));
        if (!relay.lastErrorKey().isBlank()) {
            ChatUtil.showLocalMessage(Component.translatable("vmfashion.ping.command.status.last_error",
                    Component.translatable(relay.lastErrorKey())));
        }
        return 1;
    }

    private static int clear() {
        PingRelay relay = PingService.getInstance().relay();
        int count = relay.store().size();
        relay.store().clearKeepCursor();
        ChatUtil.showLocalMessage(Component.translatable("vmfashion.ping.command.cleared", count));
        return 1;
    }

    private static int settings() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft == null) {
            return 0;
        }
        minecraft.execute(() -> {
            var current = minecraft.gui.screen();
            var parent = current instanceof ChatScreen ? null : current;
            minecraft.gui.setScreen(new UnifiedConfigScreen(parent, ConfigEntry.TabCategory.PING));
        });
        return 1;
    }

    private static int ping(PingKind overrideKind) {
        PingRelay relay = PingService.getInstance().relay();
        PingSettings settings = PingService.getInstance().settings();
        if (!settings.isEnabled()) {
            ChatUtil.showLocalMessage(Component.translatable("vmfashion.ping.command.disabled"));
            return 0;
        }
        if (!relay.online() && !settings.isDegradeToLocal()) {
            ChatUtil.showLocalMessage(Component.translatable("vmfashion.ping.status.local_only"));
            return 0;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            return 0;
        }
        PingRaycast.Target target = PingRaycast.pick(minecraft, PingRaycast.resolvePickDistance(settings));
        if (target == null) {
            ChatUtil.showLocalMessage(Component.translatable("vmfashion.ping.command.no_target"));
            return 0;
        }
        PingKind kind = overrideKind != null ? overrideKind : target.kind();
        PingData ping = relay.sendPing(target, kind);
        if (ping == null) {
            ChatUtil.showLocalMessage(Component.translatable("vmfashion.ping.status.local_only"));
            return 0;
        }
        PingService.getInstance().onLocalPing(ping);
        return 1;
    }

    private static int configReload() {
        ConfigReloader.reload();
        java.nio.file.Path path = com.venus.tools.common.path.ToolsPaths.configFile();
        ChatUtil.showLocalMessage(Component.translatable("vmfashion.ping.command.config.reloaded",
                Component.literal(path.toString())));
        return 1;
    }

    private static int debug() {
        PingRelay relay = PingService.getInstance().relay();
        PingSettings settings = PingService.getInstance().settings();
        CameraCapture.Snapshot cam = CameraCapture.current();
        ChatUtil.showLocalMessage(Component.literal("state=" + relay.state()
                + " room=" + relay.roomId()
                + " dim=" + relay.dimension()
                + " pings=" + relay.store().size()
                + " lastSeq=" + relay.store().lastSeq()
                + " clockOffset=" + relay.store().clock().offsetMs() + "ms"
                + " errorKey=" + relay.lastErrorKey()
                + " error=" + relay.lastErrorDetail()));
        ChatUtil.showLocalMessage(Component.literal("enabled=" + settings.isEnabled()
                + " own=" + settings.isShowOwnPings()
                + " others=" + settings.isShowOthersPings()
                + " degrade=" + settings.isDegradeToLocal()
                + " key=" + ToolsKeyMappings.pingKeyName()
                + " camValid=" + (cam != null && cam.valid)
                + " [" + PingAction.diagnosticsSummary() + "]"
                + " [" + PingRenderer.diagnosticsSummary() + "]"));
        String renderErr = PingService.getInstance().lastRenderError();
        if (!renderErr.isEmpty()) {
            ChatUtil.showLocalMessage(Component.literal("renderErr=" + renderErr));
        }
        ChatUtil.showLocalMessage(Component.literal("rawServer=" + ClientContext.rawServerAddress()
                + " normalized=" + RoomKey.normalize(ClientContext.rawServerAddress())
                + " secure=" + PingService.getInstance().authBridge().secure()
                + " backend=" + PingService.getInstance().authBridge().apiBaseUrl()));
        return 1;
    }

    private static String stateKey(PingRelay.State state) {
        return switch (state) {
            case OFF -> "vmfashion.ping.state.off";
            case AUTHENTICATING -> "vmfashion.ping.state.authenticating";
            case ONLINE -> "vmfashion.ping.state.online";
            case DEGRADED -> "vmfashion.ping.state.degraded";
        };
    }
}
