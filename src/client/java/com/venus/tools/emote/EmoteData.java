package com.venus.tools.emote;

import java.util.UUID;

/**
 * 头顶表情数据模型与动画曲线（#7）。
 */
public final class EmoteData {

    private static final long POP_IN_MS = 240L;
    private static final long FADE_IN_MS = 120L;
    private static final long FADE_OUT_MS = 450L;

    private EmoteData() {
    }

    /** 一条正在头顶展示的表情实例。 */
    public record ActiveEmote(
            String id,
            UUID playerUuid,
            String playerName,
            String dimension,
            String emoteId,
            long startedAtMs,
            long expiresAtMs
    ) {
        public ActiveEmote {
            id = id == null ? "" : id;
            playerName = playerName == null ? "" : playerName;
            dimension = dimension == null ? "" : dimension;
            emoteId = emoteId == null ? "" : emoteId;
        }

        public boolean isExpired(long nowMs) {
            return nowMs >= expiresAtMs;
        }

        public long ageMs(long nowMs) {
            return Math.max(0L, nowMs - startedAtMs);
        }

        /** 弹出弹性缩放（0..240ms 回弹，末尾 450ms 收尾缩小）。 */
        public float popScale(long nowMs) {
            long age = ageMs(nowMs);
            long remaining = Math.max(0L, expiresAtMs - nowMs);
            if (remaining < FADE_OUT_MS) {
                float t = remaining / (float) FADE_OUT_MS;
                return 0.25f + 0.75f * t;
            }
            if (age < POP_IN_MS) {
                float t = age / (float) POP_IN_MS;
                // 弹性过冲：0.3 -> 1.16 -> 1.0
                if (t < 0.65f) {
                    float u = t / 0.65f;
                    return 0.30f + 0.86f * (1f - (1f - u) * (1f - u));
                }
                float u = (t - 0.65f) / 0.35f;
                return 1.16f - 0.16f * u;
            }
            return 1.0f;
        }

        /** 透明度（起始 120ms 淡入，末尾 450ms 平滑淡出）。 */
        public float fadeAlpha(long nowMs) {
            long age = ageMs(nowMs);
            long remaining = Math.max(0L, expiresAtMs - nowMs);
            float inAlpha = age < FADE_IN_MS ? (age / (float) FADE_IN_MS) : 1.0f;
            float outAlpha = remaining < FADE_OUT_MS ? (remaining / (float) FADE_OUT_MS) : 1.0f;
            return Math.max(0f, Math.min(1f, Math.min(inAlpha, outAlpha)));
        }

        /** 轻微上下浮动（世界坐标格）。 */
        public float bobOffsetY(long nowMs) {
            return 0.045f * (float) Math.sin(ageMs(nowMs) * 0.006d);
        }
    }
}
