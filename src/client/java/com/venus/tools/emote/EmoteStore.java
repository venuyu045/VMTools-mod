package com.venus.tools.emote;

import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 头顶表情内存仓库：每位玩家同一时刻保留最新一条有效表情。
 */
public final class EmoteStore {

    private static final EmoteStore INSTANCE = new EmoteStore();

    private final Map<UUID, EmoteData.ActiveEmote> byPlayer = new ConcurrentHashMap<>();
    private final AtomicLong version = new AtomicLong(0L);

    public EmoteStore() {
    }

    public static EmoteStore getInstance() {
        return INSTANCE;
    }

    public void put(EmoteData.ActiveEmote emote) {
        if (emote == null || emote.playerUuid() == null || emote.emoteId().isEmpty()) {
            return;
        }
        byPlayer.put(emote.playerUuid(), emote);
        version.incrementAndGet();
    }

    public EmoteData.ActiveEmote getActive(UUID playerUuid, long nowMs) {
        if (playerUuid == null) {
            return null;
        }
        EmoteData.ActiveEmote emote = byPlayer.get(playerUuid);
        if (emote == null) {
            return null;
        }
        if (emote.isExpired(nowMs)) {
            byPlayer.remove(playerUuid, emote);
            version.incrementAndGet();
            return null;
        }
        return emote;
    }

    public int pruneExpired(long nowMs) {
        int removed = 0;
        Iterator<Map.Entry<UUID, EmoteData.ActiveEmote>> it = byPlayer.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, EmoteData.ActiveEmote> entry = it.next();
            if (entry.getValue().isExpired(nowMs)) {
                it.remove();
                removed++;
            }
        }
        if (removed > 0) {
            version.incrementAndGet();
        }
        return removed;
    }

    public void clear() {
        if (!byPlayer.isEmpty()) {
            byPlayer.clear();
            version.incrementAndGet();
        }
    }

    public int size() {
        return byPlayer.size();
    }

    public long version() {
        return version.get();
    }
}
