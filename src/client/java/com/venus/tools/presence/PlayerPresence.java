package com.venus.tools.presence;

import java.util.UUID;

/**
 * 单个在线玩家的后端状态快照（Bot / 挂机 / 归属）。
 */
public record PlayerPresence(
        UUID uuid,
        String name,
        String world,
        boolean afk,
        Long afkSinceMs,
        boolean bot,
        String botOwner
) {
    public static final PlayerPresence UNKNOWN =
            new PlayerPresence(null, "", "", false, null, false, "");

    public PlayerPresence {
        name = name == null ? "" : name;
        world = world == null ? "" : world;
        botOwner = botOwner == null ? "" : botOwner;
    }

    public boolean isKnown() {
        return uuid != null || !name.isEmpty() || bot || afk;
    }

    /** 格式化挂机时长（如 {@code "12m"} / {@code "1h05m"}）；未知时返回空串。 */
    public String formatAfkDuration(long nowMs) {
        if (!afk || afkSinceMs == null || afkSinceMs <= 0L || nowMs <= afkSinceMs) {
            return "";
        }
        long sec = Math.max(0L, (nowMs - afkSinceMs) / 1000L);
        long min = sec / 60L;
        if (min < 60L) {
            return Math.max(1L, min) + "m";
        }
        long hours = min / 60L;
        long remMin = min % 60L;
        return hours + "h" + (remMin < 10 ? "0" : "") + remMin + "m";
    }
}
