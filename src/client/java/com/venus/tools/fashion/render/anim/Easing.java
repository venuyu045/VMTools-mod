package com.venus.tools.fashion.render.anim;

import java.util.Locale;

/**
 * Bedrock / Blockbench 关键帧的内置 easing 曲线。
 *
 * <p><b>为什么需要</b>：Blockbench 导出 Bedrock 动画时，关键帧常写成
 * <pre>{@code "1.0": {"post": [0, 0, 90], "lerp_mode": "linear", "easing": "easeInOutSine"}}</pre>
 * 旧解析器只取 {@code post}，把 {@code easing} 完全忽略、段内一律线性插值；
 * 于是"缓入缓出"的扇翅 / 摆动在游戏里变成匀速，和编辑器里看到的不一致（audit-v1.1 M09）。
 *
 * <p><b>设计约束</b>：
 * <ul>
 *   <li>采样在渲染热路径上（每帧 × 每玩家 × 每时装 × 每骨骼 × 3 通道），
 *       所以用 {@code byte} 常量编码曲线、{@link #apply(byte, double)} 走 switch，零分配；</li>
 *   <li>只认 Bedrock 内置曲线名（quad / cubic / sine / expo / circ 的 in/out/inOut + linear）。
 *       molang 表达式形式的 easing、未知名称一律退回 {@link #LINEAR} —— 与仓库既有的
 *       「不是纯数字的关键帧跳过、绝不让包加载失败」口径一致；</li>
 *   <li>{@code lerp_mode: "catmullrom"} 仍按线性处理（需要前后四个关键帧，属于另一项改造），
 *       不会因为出现这个字段而改变 easing。</li>
 * </ul>
 *
 * <p>纯 JDK、不加载任何 Minecraft / GeckoLib 类，可直接单测（见 {@code EasingTest}）。
 */
public final class Easing {

    public static final byte LINEAR = 0;
    public static final byte EASE_IN_QUAD = 1;
    public static final byte EASE_OUT_QUAD = 2;
    public static final byte EASE_IN_OUT_QUAD = 3;
    public static final byte EASE_IN_CUBIC = 4;
    public static final byte EASE_OUT_CUBIC = 5;
    public static final byte EASE_IN_OUT_CUBIC = 6;
    public static final byte EASE_IN_SINE = 7;
    public static final byte EASE_OUT_SINE = 8;
    public static final byte EASE_IN_OUT_SINE = 9;
    public static final byte EASE_IN_EXPO = 10;
    public static final byte EASE_OUT_EXPO = 11;
    public static final byte EASE_IN_OUT_EXPO = 12;
    public static final byte EASE_IN_CIRC = 13;
    public static final byte EASE_OUT_CIRC = 14;
    public static final byte EASE_IN_OUT_CIRC = 15;

    /** 所有合法编码（诊断 / 遍历测试用）。 */
    public static final byte MAX_KIND = EASE_IN_OUT_CIRC;

    private Easing() {
    }

    /**
     * 解析 easing 名称（大小写 / 下划线 / 连字符 / 空格不敏感）。
     *
     * @return 曲线编码；{@code null} / 空白 / 未知名称 / molang 表达式一律返回 {@link #LINEAR}
     */
    public static byte parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return LINEAR;
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT)
                .replace("_", "").replace("-", "").replace(" ", "");
        return switch (normalized) {
            case "linear", "none" -> LINEAR;
            case "easeinquad" -> EASE_IN_QUAD;
            case "easeoutquad" -> EASE_OUT_QUAD;
            case "easeinoutquad" -> EASE_IN_OUT_QUAD;
            case "easeincubic" -> EASE_IN_CUBIC;
            case "easeoutcubic" -> EASE_OUT_CUBIC;
            case "easeinoutcubic" -> EASE_IN_OUT_CUBIC;
            case "easeinsine" -> EASE_IN_SINE;
            case "easeoutsine" -> EASE_OUT_SINE;
            case "easeinoutsine" -> EASE_IN_OUT_SINE;
            case "easeinexpo" -> EASE_IN_EXPO;
            case "easeoutexpo" -> EASE_OUT_EXPO;
            case "easeinoutexpo" -> EASE_IN_OUT_EXPO;
            case "easeincirc" -> EASE_IN_CIRC;
            case "easeoutcirc" -> EASE_OUT_CIRC;
            case "easeinoutcirc" -> EASE_IN_OUT_CIRC;
            // 未知 / molang 表达式（如 "math.sin(query.anim_time)"）：按线性，不让包加载失败
            default -> LINEAR;
        };
    }

    /**
     * 把段内的线性参数 {@code t ∈ [0,1]} 映射成 easing 后的参数。
     *
     * <p>所有曲线都保证 {@code apply(kind, 0) == 0}、{@code apply(kind, 1) == 1}，
     * 端点值不会被 easing 改变（关键帧本身的值仍然精确）。
     */
    public static float apply(byte kind, double t) {
        if (!(t > 0.0)) {
            return 0.0F;
        }
        if (t >= 1.0) {
            return 1.0F;
        }
        double v = t;
        double eased = switch (kind) {
            case EASE_IN_QUAD -> v * v;
            case EASE_OUT_QUAD -> v * (2.0 - v);
            case EASE_IN_OUT_QUAD -> v < 0.5
                    ? 2.0 * v * v
                    : 1.0 - sq(-2.0 * v + 2.0) / 2.0;
            case EASE_IN_CUBIC -> v * v * v;
            case EASE_OUT_CUBIC -> 1.0 - cube(1.0 - v);
            case EASE_IN_OUT_CUBIC -> v < 0.5
                    ? 4.0 * v * v * v
                    : 1.0 - cube(-2.0 * v + 2.0) / 2.0;
            case EASE_IN_SINE -> 1.0 - Math.cos(v * Math.PI / 2.0);
            case EASE_OUT_SINE -> Math.sin(v * Math.PI / 2.0);
            case EASE_IN_OUT_SINE -> -(Math.cos(Math.PI * v) - 1.0) / 2.0;
            case EASE_IN_EXPO -> v == 0.0 ? 0.0 : Math.pow(2.0, 10.0 * v - 10.0);
            case EASE_OUT_EXPO -> v == 1.0 ? 1.0 : 1.0 - Math.pow(2.0, -10.0 * v);
            case EASE_IN_OUT_EXPO -> v == 0.0 ? 0.0
                    : v == 1.0 ? 1.0
                    : v < 0.5 ? Math.pow(2.0, 20.0 * v - 10.0) / 2.0
                    : (2.0 - Math.pow(2.0, -20.0 * v + 10.0)) / 2.0;
            case EASE_IN_CIRC -> 1.0 - Math.sqrt(Math.max(0.0, 1.0 - v * v));
            case EASE_OUT_CIRC -> Math.sqrt(Math.max(0.0, 1.0 - sq(v - 1.0)));
            case EASE_IN_OUT_CIRC -> v < 0.5
                    ? (1.0 - Math.sqrt(Math.max(0.0, 1.0 - sq(2.0 * v)))) / 2.0
                    : (Math.sqrt(Math.max(0.0, 1.0 - sq(-2.0 * v + 2.0))) + 1.0) / 2.0;
            // LINEAR 与所有未知编码
            default -> v;
        };
        return (float) eased;
    }

    private static double sq(double x) {
        return x * x;
    }

    private static double cube(double x) {
        return x * x * x;
    }
}
