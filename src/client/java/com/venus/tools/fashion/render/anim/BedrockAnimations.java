package com.venus.tools.fashion.render.anim;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

/**
 * {@code anim.json}（Bedrock 动画格式）解析器。
 *
 * <p>纯逻辑：只吃 {@link JsonObject}，不碰任何 Minecraft / 文件 API，方便单测。
 *
 * <p>防御原则与包解析一致：<b>任何坏数据都只跳过</b>，绝不让一个畸形动画文件
 * 把整件时装变成加载失败。具体表现：
 * <ul>
 *   <li>时间不是有限非负数 → 跳过该关键帧；</li>
 *   <li>值不是长度 ≥3 的数字数组 → 跳过该关键帧；</li>
 *   <li>关键帧按时间排序后去重（同时间后者覆盖前者）；</li>
 *   <li>{@code pre}/{@code post}/{@code lerp_mode} 形式只取 {@code post}；</li>
 *   <li>整个文件没有任何可用动画 → 返回空表。</li>
 * </ul>
 */
public final class BedrockAnimations {

    /** Bedrock 的旋转单位是度，GeckoLib 内部用弧度。 */
    private static final float DEG_TO_RAD = (float) (Math.PI / 180.0);
    /**
     * 单条时间轴的关键帧上限。
     *
     * <p>正常时装动画一条轨道几十帧就够；这个上限是防"恶意/手滑生成的 anim.json"
     * 在首帧解析时用几十万个关键帧吃内存、并让采样退化（发布加固审查提出）。
     */
    private static final int MAX_KEYFRAMES_PER_TRACK = 20_000;

    private BedrockAnimations() {
    }

    /**
     * 解析一个 {@code anim.json}。
     *
     * @param root   文件根对象
     * @param warn   警告回调（可为 {@code null}），用于把"跳过了什么"记进日志
     * @return 动画名 → 动画；永远不为 {@code null}
     */
    public static Map<String, BedrockAnimation> parse(JsonObject root, Consumer<String> warn) {
        if (root == null || !root.has("animations") || !root.get("animations").isJsonObject()) {
            return Map.of();
        }
        Map<String, BedrockAnimation> result = new LinkedHashMap<>();
        for (Map.Entry<String, JsonElement> entry : root.getAsJsonObject("animations").entrySet()) {
            if (entry.getValue() == null || !entry.getValue().isJsonObject()) {
                continue;
            }
            try {
                BedrockAnimation animation = parseOne(entry.getKey(), entry.getValue().getAsJsonObject(), warn);
                if (animation != null && !animation.isEmpty()) {
                    result.put(entry.getKey(), animation);
                }
            } catch (Exception e) {
                if (warn != null) {
                    warn.accept("动画 " + entry.getKey() + " 解析失败，已跳过: " + e.getMessage());
                }
            }
        }
        // 保留 anim.json 里的声明顺序：AnimationCache 依赖"取第一个"作为默认动画
        return java.util.Collections.unmodifiableMap(new LinkedHashMap<>(result));
    }

    private static BedrockAnimation parseOne(String name, JsonObject object, Consumer<String> warn) {
        boolean loop = !object.has("loop") || object.get("loop").isJsonNull() || getBoolean(object, "loop", true);
        double length = optDouble(object, "animation_length", -1.0);

        Map<String, BedrockAnimation.BoneTracks> bones = new LinkedHashMap<>();
        double maxTime = 0.0;
        if (object.has("bones") && object.get("bones").isJsonObject()) {
            for (Map.Entry<String, JsonElement> boneEntry : object.getAsJsonObject("bones").entrySet()) {
                if (boneEntry.getValue() == null || !boneEntry.getValue().isJsonObject()) {
                    continue;
                }
                JsonObject bone = boneEntry.getValue().getAsJsonObject();
                AnimationTrack rotation = parseTrack(bone.get("rotation"), true, warn, name + "/" + boneEntry.getKey());
                AnimationTrack position = parseTrack(bone.get("position"), false, warn, name + "/" + boneEntry.getKey());
                AnimationTrack scale = parseTrack(bone.get("scale"), false, warn, name + "/" + boneEntry.getKey());
                BedrockAnimation.BoneTracks tracks = new BedrockAnimation.BoneTracks(rotation, position, scale);
                if (tracks.isEmpty()) {
                    continue;
                }
                maxTime = Math.max(maxTime, maxOf(rotation, position, scale));
                bones.put(boneEntry.getKey().toLowerCase(Locale.ROOT), tracks);
            }
        }
        if (!(length > 0.0)) {
            length = maxTime;
        }
        if (length <= 0.0) {
            // 没有时长 = 没有可播放的内容（常量姿态由 base rotation 表达，不需要动画）
            return null;
        }
        if (loop) {
            return closeOpenLoopIfNeeded(name, length, bones);
        }
        return new BedrockAnimation(name, false, length, Map.copyOf(bones));
    }

    private static final double ROTATION_MISMATCH_THRESHOLD_RAD = Math.toRadians(1.25);
    private static final double POSITION_MISMATCH_THRESHOLD = 0.04;
    private static final double SCALE_MISMATCH_THRESHOLD = 0.02;

    /**
     * 针对大量由固定时长截断烘焙导致的“loop 首尾不闭合”动画，自动在末尾追加自适应时长的
     * {@code easeInOutSine} 平滑归位桥接段，消除循环切换瞬间的抽搐/瞬移现象；
     * 若所有骨骼本来就首尾闭合（含 360° 整数倍连续自转），则保持原样零改动。
     */
    private static BedrockAnimation closeOpenLoopIfNeeded(String name, double length,
                                                            Map<String, BedrockAnimation.BoneTracks> bones) {
        double maxRotMismatch = 0.0;
        double maxPosMismatch = 0.0;
        double maxScaleMismatch = 0.0;

        for (BedrockAnimation.BoneTracks bt : bones.values()) {
            if (bt.rotation() != null) {
                maxRotMismatch = Math.max(maxRotMismatch,
                        bt.rotation().loopMismatch(true, ROTATION_MISMATCH_THRESHOLD_RAD));
            }
            if (bt.position() != null) {
                maxPosMismatch = Math.max(maxPosMismatch,
                        bt.position().loopMismatch(false, POSITION_MISMATCH_THRESHOLD));
            }
            if (bt.scale() != null) {
                maxScaleMismatch = Math.max(maxScaleMismatch,
                        bt.scale().loopMismatch(false, SCALE_MISMATCH_THRESHOLD));
            }
        }

        if (maxRotMismatch <= 0.0 && maxPosMismatch <= 0.0 && maxScaleMismatch <= 0.0) {
            return new BedrockAnimation(name, true, length, Map.copyOf(bones));
        }

        // 按脱节幅度计算最自然的过渡时长：小振幅约 0.25~0.35s，大振幅最多 0.65s
        double rotFactor = maxRotMismatch / Math.toRadians(55.0);
        double posFactor = maxPosMismatch / 1.5;
        double scaleFactor = maxScaleMismatch / 0.5;
        double ratio = Math.max(rotFactor, Math.max(posFactor, scaleFactor));
        double bridgeDuration = Math.max(0.24, Math.min(0.65, 0.22 + ratio * 0.24));

        Map<String, BedrockAnimation.BoneTracks> bridged = new LinkedHashMap<>(bones.size());
        for (Map.Entry<String, BedrockAnimation.BoneTracks> entry : bones.entrySet()) {
            BedrockAnimation.BoneTracks bt = entry.getValue();
            AnimationTrack rot = bt.rotation() == null ? null
                    : bt.rotation().appendLoopBridge(length, bridgeDuration, true);
            AnimationTrack pos = bt.position() == null ? null
                    : bt.position().appendLoopBridge(length, bridgeDuration, false);
            AnimationTrack scl = bt.scale() == null ? null
                    : bt.scale().appendLoopBridge(length, bridgeDuration, false);
            bridged.put(entry.getKey(), new BedrockAnimation.BoneTracks(rot, pos, scl));
        }
        return new BedrockAnimation(name, true, length + bridgeDuration, Map.copyOf(bridged));
    }

    private static double maxOf(AnimationTrack... tracks) {
        double max = 0.0;
        for (AnimationTrack track : tracks) {
            if (track != null) {
                max = Math.max(max, track.lastTime());
            }
        }
        return max;
    }

    /**
     * 解析一条时间轴。
     *
     * <p>JSON 里允许两种写法：
     * <pre>
     * "rotation": [0, 0, 0]                                  // 常量
     * "rotation": { "0.0": [0,0,0], "1.0": [0,0,10] }        // 关键帧表
     * "rotation": { "1.0": { "post": [...], "pre": [...], "easing": "easeInOutSine" } } // 带插值模式
     * </pre>
     */
    private static AnimationTrack parseTrack(JsonElement element, boolean degrees, Consumer<String> warn, String context) {
        if (element == null || element.isJsonNull()) {
            return null;
        }
        List<double[]> keyframes = new ArrayList<>(); // [time, x, y, z, easingCode]
        boolean truncated = false;

        if (element.isJsonArray()) {
            float[] value = readVec3(element, degrees);
            if (value == null) {
                if (warn != null) {
                    warn.accept(context + " 的值不是长度 3 的数字数组，已跳过");
                }
                return null;
            }
            keyframes.add(new double[]{0.0, value[0], value[1], value[2], Easing.LINEAR});
        } else if (element.isJsonObject()) {
            for (Map.Entry<String, JsonElement> entry : element.getAsJsonObject().entrySet()) {
                double time = parseTime(entry.getKey());
                if (Double.isNaN(time)) {
                    continue;
                }
                JsonElement valueElement = entry.getValue();
                byte easing = Easing.LINEAR;
                if (valueElement != null && valueElement.isJsonObject()) {
                    // {pre, post, lerp_mode, easing}：只取 post（没有 post 就退回 pre）。
                    // easing 写在目标关键帧上，作用于「上一帧 → 本帧」这一段；
                    // 未知名称 / molang 表达式由 Easing.parse 退回线性，绝不让包加载失败。
                    JsonObject keyframe = valueElement.getAsJsonObject();
                    easing = Easing.parse(readString(keyframe, "easing"));
                    valueElement = keyframe.has("post") ? keyframe.get("post") : keyframe.get("pre");
                }
                float[] value = readVec3(valueElement, degrees);
                if (value == null) {
                    if (warn != null) {
                        warn.accept(context + " 在 t=" + entry.getKey() + " 的关键帧无效，已跳过");
                    }
                    continue;
                }
                if (keyframes.size() >= MAX_KEYFRAMES_PER_TRACK) {
                    // 边解析边限流：先卡住，别等构建完几十万个再截断（那时内存已经爆了）
                    truncated = true;
                    continue;
                }
                keyframes.add(new double[]{time, value[0], value[1], value[2], easing});
            }
        } else {
            return null;
        }

        if (keyframes.isEmpty()) {
            return null;
        }
        if (truncated && warn != null) {
            warn.accept(context + " 的关键帧数量超过上限 " + MAX_KEYFRAMES_PER_TRACK
                    + "，已丢弃超出部分（防止恶意文件在解析期吃内存）");
        }
        keyframes.sort(Comparator.comparingDouble(a -> a[0]));
        // 同一时间点只保留最后一个（JSON 里重复 key 不可能出现，但 pre/post 形式可能撞）
        int unique = 0;
        for (int i = 0; i < keyframes.size(); i++) {
            if (unique == 0 || keyframes.get(i)[0] != keyframes.get(unique - 1)[0]) {
                keyframes.set(unique++, keyframes.get(i));
            } else {
                keyframes.set(unique - 1, keyframes.get(i));
            }
        }
        double[] times = new double[unique];
        float[] xs = new float[unique];
        float[] ys = new float[unique];
        float[] zs = new float[unique];
        byte[] segmentEasings = new byte[Math.max(0, unique - 1)];
        for (int i = 0; i < unique; i++) {
            double[] frame = keyframes.get(i);
            times[i] = frame[0];
            xs[i] = (float) frame[1];
            ys[i] = (float) frame[2];
            zs[i] = (float) frame[3];
            if (i > 0) {
                // 第 i 帧声明的 easing 用于段 [i-1, i]
                segmentEasings[i - 1] = (byte) frame[4];
            }
        }
        return new AnimationTrack(times, xs, ys, zs, segmentEasings);
    }

    /** 关键帧的时间 key 是字符串形式的秒数（{@code "0.5"}），非法值返回 NaN。 */
    private static double parseTime(String key) {
        if (key == null || key.isBlank()) {
            return Double.NaN;
        }
        try {
            double value = Double.parseDouble(key.trim());
            return Double.isFinite(value) && value >= 0.0 ? value : Double.NaN;
        } catch (NumberFormatException e) {
            return Double.NaN;
        }
    }

    private static float[] readVec3(JsonElement element, boolean degrees) {
        if (element == null || !element.isJsonArray() || element.getAsJsonArray().size() < 3) {
            return null;
        }
        float[] out = new float[3];
        for (int i = 0; i < 3; i++) {
            try {
                float value = element.getAsJsonArray().get(i).getAsFloat();
                if (!Float.isFinite(value)) {
                    return null;
                }
                out[i] = degrees ? value * DEG_TO_RAD : value;
            } catch (Exception e) {
                return null;
            }
        }
        return out;
    }

    private static boolean getBoolean(JsonObject object, String key, boolean fallback) {
        try {
            return object.get(key).getAsBoolean();
        } catch (Exception e) {
            return fallback;
        }
    }

    /** 读取字符串字段；缺失 / 类型不符返回 {@code null}（easing 是可选的）。 */
    private static String readString(JsonObject object, String key) {
        if (object == null || !object.has(key)) {
            return null;
        }
        JsonElement element = object.get(key);
        return element != null && element.isJsonPrimitive() && element.getAsJsonPrimitive().isString()
                ? element.getAsString() : null;
    }

    private static double optDouble(JsonObject object, String key, double fallback) {
        try {
            if (!object.has(key) || object.get(key).isJsonNull()) {
                return fallback;
            }
            double value = object.get(key).getAsDouble();
            return Double.isFinite(value) ? value : fallback;
        } catch (Exception e) {
            return fallback;
        }
    }
}
