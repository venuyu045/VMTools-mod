package com.venus.tools.fashion.render.anim;

/**
 * 一条关键帧时间轴（某个骨骼的 rotation / position / scale 之一）。
 *
 * <p>用并行数组而不是 {@code List<Keyframe>}：采样发生在渲染热路径上
 * （每帧 × 每玩家 × 每件时装 × 每根骨骼），并行数组可以做到**零分配**。
 * easing 用 {@code byte[]} 按段存曲线编码（见 {@link Easing}），同样是零分配。
 *
 * <p>单位约定（与 Bedrock / GeckoLib 一致）：
 * <ul>
 *   <li>{@code rotation}：<b>弧度</b>（解析时已从 JSON 的度数转换）；</li>
 *   <li>{@code position}：Bedrock 的 1/16 格（{@code BoneSnapshot#translate} 自己会除以 16）；</li>
 *   <li>{@code scale}：倍率，1.0 = 原始大小。</li>
 * </ul>
 */
public final class AnimationTrack {

    /** 关键帧时间（秒），严格递增。 */
    private final double[] times;
    private final float[] x;
    private final float[] y;
    private final float[] z;
    /** 每段（i → i+1）的 easing 编码；长度 {@code max(0, times.length - 1)}。 */
    private final byte[] easings;

    AnimationTrack(double[] times, float[] x, float[] y, float[] z) {
        this(times, x, y, z, null);
    }

    AnimationTrack(double[] times, float[] x, float[] y, float[] z, byte[] easings) {
        this.times = times;
        this.x = x;
        this.y = y;
        this.z = z;
        int segments = Math.max(0, times.length - 1);
        byte[] normalized = new byte[segments];
        for (int i = 0; i < segments; i++) {
            normalized[i] = easings != null && i < easings.length ? easings[i] : Easing.LINEAR;
        }
        this.easings = normalized;
    }

    public int size() {
        return times.length;
    }

    /** 最后一个关键帧的时间（秒）。 */
    public double lastTime() {
        return times.length == 0 ? 0.0 : times[times.length - 1];
    }

    /**
     * 计算循环动画在 {@code [0, length]} 结束时相对于第 0 帧的可见脱节幅度（若需闭环）。
     *
     * <p>旋转轨道先按 {@code 2π} 取模求最短角差，确保类似 {@code 0 -> 360°/720°} 整圈自转
     * 不会误判为脱节。若该轨道本来首尾一致或仅有 0/1 个关键帧，返回 {@code 0}。
     */
    double loopMismatch(boolean isRotation, double threshold) {
        if (times.length < 2) {
            return 0.0;
        }
        int last = times.length - 1;
        double maxDiff = 0.0;
        for (int axis = 0; axis < 3; axis++) {
            float v0 = axisValue(0, axis);
            float v1 = axisValue(last, axis);
            double diff = isRotation ? Math.abs(wrapRadians(v1 - v0)) : Math.abs(v1 - v0);
            if (diff > maxDiff) {
                maxDiff = diff;
            }
        }
        return maxDiff > threshold ? maxDiff : 0.0;
    }

    /**
     * 为未闭合的循环轨道在 {@code length} 末尾追加一段 {@code easeInOutSine} 平滑归位过渡，
     * 返回延展到 {@code length + bridgeDuration} 的新轨道（原轨道不变，若只有 0/1 帧则直接返回自身）。
     */
    AnimationTrack appendLoopBridge(double length, double bridgeDuration, boolean isRotation) {
        if (times.length < 2 || bridgeDuration <= 0.0) {
            return this;
        }
        int count = times.length;
        double lastTime = times[count - 1];
        double effectiveLength = Math.max(length, lastTime);
        boolean padAtLength = lastTime < effectiveLength - 1.0e-4;
        int extra = padAtLength ? 2 : 1;

        double[] newTimes = new double[count + extra];
        float[] newX = new float[count + extra];
        float[] newY = new float[count + extra];
        float[] newZ = new float[count + extra];
        byte[] newEasings = new byte[count + extra - 1];

        System.arraycopy(times, 0, newTimes, 0, count);
        System.arraycopy(x, 0, newX, 0, count);
        System.arraycopy(y, 0, newY, 0, count);
        System.arraycopy(z, 0, newZ, 0, count);
        System.arraycopy(easings, 0, newEasings, 0, easings.length);

        float endX = x[count - 1];
        float endY = y[count - 1];
        float endZ = z[count - 1];
        int cursor = count;
        if (padAtLength) {
            newTimes[cursor] = effectiveLength;
            newX[cursor] = endX;
            newY[cursor] = endY;
            newZ[cursor] = endZ;
            newEasings[cursor - 1] = Easing.LINEAR;
            cursor++;
        }

        // 归位目标角：旋转通道取“从末尾姿态出发最短旋转路径即可与起点重合”的等效角，
        // 防止如 400° 直接倒转回 0° 而是平滑旋转至 360°（与 0° 同朝向）
        float targetX = isRotation ? endX - (float) wrapRadians(endX - x[0]) : x[0];
        float targetY = isRotation ? endY - (float) wrapRadians(endY - y[0]) : y[0];
        float targetZ = isRotation ? endZ - (float) wrapRadians(endZ - z[0]) : z[0];

        newTimes[cursor] = effectiveLength + bridgeDuration;
        newX[cursor] = targetX;
        newY[cursor] = targetY;
        newZ[cursor] = targetZ;
        newEasings[cursor - 1] = Easing.EASE_IN_OUT_SINE;
        return new AnimationTrack(newTimes, newX, newY, newZ, newEasings);
    }

    private float axisValue(int index, int axis) {
        return switch (axis) {
            case 0 -> x[index];
            case 1 -> y[index];
            default -> z[index];
        };
    }

    /** 将角度差折叠到 (-π, π] 区间，求最短方向角差。 */
    static double wrapRadians(double delta) {
        double twoPi = Math.PI * 2.0;
        double wrapped = ((delta + Math.PI) % twoPi);
        if (wrapped <= 0.0) {
            wrapped += twoPi;
        }
        return wrapped - Math.PI;
    }

    /**
     * 在 {@code time} 处采样，结果写进 {@code out[0..2]}。
     *
     * <p>段内先算线性参数 {@code t}，再按该段声明的 {@link Easing} 曲线映射
     * （缺省 / 未知曲线 = 线性）。Bedrock 的 {@code lerp_mode: "catmullrom"} 仍按线性处理
     * （需要前后四个关键帧，属于另一项改造）。
     * 时间超出两端时取端点值（循环由调用方先用 {@link #wrap(double, double, boolean)} 处理）。
     */
    public void sample(double time, float[] out) {
        int count = times.length;
        if (count == 0) {
            out[0] = 0.0F;
            out[1] = 0.0F;
            out[2] = 0.0F;
            return;
        }
        if (count == 1 || time <= times[0]) {
            out[0] = x[0];
            out[1] = y[0];
            out[2] = z[0];
            return;
        }
        if (time >= times[count - 1]) {
            out[0] = x[count - 1];
            out[1] = y[count - 1];
            out[2] = z[count - 1];
            return;
        }
        // 二分查找：找到最后一个 times[index] <= time 的下标（结果与线性扫描完全一致）。
        // 关键帧通常只有几个，线性扫描本来也不慢；但"烘焙过 / 恶意"的动画可能有上万个关键帧，
        // 那时线性扫描会让每帧采样退化成 O(n)（骨骼数 × 3 通道 × n），直接卡死一帧。
        // 二分是 O(log n)，对少量关键帧的额外开销也可以忽略。
        int lo = 0;
        int hi = count - 1;
        while (hi - lo > 1) {
            int mid = (lo + hi) >>> 1;
            if (times[mid] <= time) {
                lo = mid;
            } else {
                hi = mid;
            }
        }
        int index = lo;
        double span = times[index + 1] - times[index];
        double t = span <= 0.0 ? 0.0 : (time - times[index]) / span;
        float f = Easing.apply(index < easings.length ? easings[index] : Easing.LINEAR, t);
        out[0] = x[index] + (x[index + 1] - x[index]) * f;
        out[1] = y[index] + (y[index + 1] - y[index]) * f;
        out[2] = z[index] + (z[index + 1] - z[index]) * f;
    }

    /**
     * 把任意时间映射到 {@code [0, length)}（循环）或 {@code [0, length]}（不循环）。
     *
     * @param length 动画时长（秒），{@code <= 0} 时返回 0
     */
    public static double wrap(double time, double length, boolean loop) {
        if (!(length > 0.0) || !Double.isFinite(time)) {
            return 0.0;
        }
        if (loop) {
            double t = time % length;
            return t < 0.0 ? t + length : t;
        }
        if (time < 0.0) {
            return 0.0;
        }
        return Math.min(time, length);
    }
}
