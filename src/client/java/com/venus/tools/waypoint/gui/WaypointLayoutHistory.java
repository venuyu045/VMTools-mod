package com.venus.tools.waypoint.gui;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 路径点分组浮窗布局多级撤回历史与新建分组防重叠摆放算法。
 *
 * <p>纯 Java 实现（不依赖 Minecraft GUI 类），便于脱离游戏环境进行完整单元测试：
 * <ul>
 *   <li>会话级保存最近 {@link #MAX_STEPS} 步布局快照（支持重排前、手动拖拽完成前压栈）；</li>
 *   <li>自动与栈顶快照去重，避免未发生位移的点击/重排污染撤回栈；</li>
 *   <li>新建分组时扫描工作区寻找与所有已有浮窗 AABB 零交集的空位，满屏时按阶梯错开并夹紧在可视区域内。</li>
 * </ul>
 */
public final class WaypointLayoutHistory {

    /** 默认最大保留撤回步数。 */
    public static final int MAX_STEPS = 10;

    /** 满屏无空位时的阶梯错开偏移（像素）。 */
    private static final int CASCADE_STEP_PX = 14;

    /** 会话级全局历史实例（关闭并重新打开路径点界面仍可撤回）。 */
    private static final WaypointLayoutHistory SESSION = new WaypointLayoutHistory(MAX_STEPS);

    /** 单个浮窗在快照中的几何与展开状态。 */
    public record WindowRect(int x, int y, boolean expanded, int width, int maxHeight) {
    }

    /** 用于防重叠检测的只读矩形。 */
    public record Bounds(int x, int y, int width, int height) {
        public boolean intersects(int ox, int oy, int ow, int oh, int gapX, int gapY) {
            int left = x - gapX;
            int top = y - gapY;
            int right = x + width + gapX;
            int bottom = y + height + gapY;
            return ox < right && ox + ow > left && oy < bottom && oy + oh > top;
        }
    }

    /** 一次完整的浮窗布局快照（坐标字典 + Z-order 渲染顺序）。 */
    public record LayoutSnapshot(Map<String, WindowRect> states, List<String> renderOrder) {
        public LayoutSnapshot {
            states = states == null ? Map.of() : Map.copyOf(new LinkedHashMap<>(states));
            renderOrder = renderOrder == null ? List.of() : List.copyOf(renderOrder);
        }
    }

    private final int maxSteps;
    private final Deque<LayoutSnapshot> stack = new ArrayDeque<>();

    public WaypointLayoutHistory(int maxSteps) {
        this.maxSteps = Math.max(1, maxSteps);
    }

    /** 返回会话级共享撤回历史实例。 */
    public static WaypointLayoutHistory session() {
        return SESSION;
    }

    /**
     * 压入一份布局快照。
     * 若快照为空或与当前栈顶完全一致，则跳过压栈。
     */
    public boolean push(LayoutSnapshot snapshot) {
        if (snapshot == null || snapshot.states().isEmpty()) {
            return false;
        }
        if (!stack.isEmpty() && Objects.equals(stack.peekLast(), snapshot)) {
            return false;
        }
        if (stack.size() >= maxSteps) {
            stack.removeFirst();
        }
        stack.addLast(snapshot);
        return true;
    }

    /**
     * 弹出最近一次布局快照。
     * 若当前栈为空则返回 {@code null}。
     */
    public LayoutSnapshot undo() {
        return stack.isEmpty() ? null : stack.removeLast();
    }

    /** 当前是否还有可撤回的布局步骤。 */
    public boolean canUndo() {
        return !stack.isEmpty();
    }

    /** 当前可撤回步数。 */
    public int size() {
        return stack.size();
    }

    /** 清空全部撤回历史。 */
    public void clear() {
        stack.clear();
    }

    /**
     * 为新建浮窗寻找尽量不与已有浮窗重叠的初始坐标。
     *
     * <p>策略：
     * <ol>
     *   <li>优先按常规列网格（{@code startX + col * (winW + gapX)}）逐列、自上而下扫描与所有已有窗口 AABB 零交集的位置；</li>
     *   <li>若列网格均被自由拖放的老窗口阻挡，再进行细步长（12px）全画布扫描寻找空位；</li>
     *   <li>若整个视口确实塞满无法零重叠，则基于最后一个已有窗口向右下阶梯错开 {@link #CASCADE_STEP_PX}px，并夹紧在可视范围内（保证标题栏始终可见可拖）。</li>
     * </ol>
     *
     * @param existing   已有窗口的实际占用矩形列表（包含标题栏与展开体）
     * @param winW       新窗口宽度
     * @param winH       新窗口预期高度（至少包含标题栏 + 初始空分组体）
     * @param startX     左侧起始基准 X
     * @param minX       允许的最小 X
     * @param minY       允许的最小 Y（工作区顶部）
     * @param maxX       允许的最大 X（已扣除新窗口宽度）
     * @param maxY       允许的最大 Y（已扣除标题栏高度）
     * @param workBottom 工作区底部 Y（尽量让整个新窗口完全落在 {@code workBottom} 之上）
     * @param gapX       横向最小间距
     * @param gapY       纵向最小间距
     * @return 新窗口左上角 {@code [x, y]}
     */
    public static int[] findNonOverlappingPosition(
            List<Bounds> existing,
            int winW,
            int winH,
            int startX,
            int minX,
            int minY,
            int maxX,
            int maxY,
            int workBottom,
            int gapX,
            int gapY
    ) {
        int clampedMinX = Math.max(0, minX);
        int clampedMaxX = Math.max(clampedMinX, maxX);
        int clampedMinY = Math.max(0, minY);
        int clampedMaxY = Math.max(clampedMinY, maxY);

        if (existing == null || existing.isEmpty()) {
            int ix = clamp(startX, clampedMinX, clampedMaxX);
            return new int[]{ix, clampedMinY};
        }

        int fullFitMaxY = Math.max(clampedMinY, Math.min(clampedMaxY, workBottom - winH - 2));
        int stepX = Math.max(16, winW + gapX);
        int baseX = clamp(startX, clampedMinX, clampedMaxX);

        // 第一阶段：按常规列宽优先对齐排布，寻找与所有已有窗口零交集且完整可见的空位
        int rowStep = 12;
        for (int cx = baseX; cx <= clampedMaxX; cx += stepX) {
            for (int cy = clampedMinY; cy <= fullFitMaxY; cy += rowStep) {
                if (!overlapsAny(existing, cx, cy, winW, winH, gapX, gapY)) {
                    return new int[]{cx, cy};
                }
            }
        }

        // 第二阶段：网格列被任意拖放的老窗口卡住时，使用细步长全工作区扫描空位
        int fineStepX = 12;
        int fineStepY = 12;
        for (int cy = clampedMinY; cy <= fullFitMaxY; cy += fineStepY) {
            for (int cx = clampedMinX; cx <= clampedMaxX; cx += fineStepX) {
                if (!overlapsAny(existing, cx, cy, winW, winH, gapX, gapY)) {
                    return new int[]{cx, cy};
                }
            }
        }

        // 第三阶段：放宽间距（仅检查标题栏与矩形零间距不重叠）
        for (int cy = clampedMinY; cy <= fullFitMaxY; cy += fineStepY) {
            for (int cx = clampedMinX; cx <= clampedMaxX; cx += fineStepX) {
                if (!overlapsAny(existing, cx, cy, winW, winH, 0, 0)) {
                    return new int[]{cx, cy};
                }
            }
        }

        // 第四阶段：视口确实已满，相对最顶层/最后一个窗口阶梯错开，确保标题栏不完全重叠
        Bounds anchor = existing.get(existing.size() - 1);
        int cascadeX = anchor.x() + CASCADE_STEP_PX;
        int cascadeY = anchor.y() + CASCADE_STEP_PX;
        if (cascadeX > clampedMaxX) {
            cascadeX = clampedMinX + ((existing.size() * CASCADE_STEP_PX) % Math.max(1, clampedMaxX - clampedMinX + 1));
        }
        if (cascadeY > clampedMaxY) {
            cascadeY = clampedMinY + ((existing.size() * CASCADE_STEP_PX) % Math.max(1, clampedMaxY - clampedMinY + 1));
        }
        return new int[]{
                clamp(cascadeX, clampedMinX, clampedMaxX),
                clamp(cascadeY, clampedMinY, clampedMaxY)
        };
    }

    /** 把窗口矩形列表做成不可变快照方便测试与复制。 */
    public static List<Bounds> copyBounds(List<Bounds> source) {
        return source == null ? List.of() : new ArrayList<>(source);
    }

    private static boolean overlapsAny(List<Bounds> existing, int x, int y, int w, int h, int gapX, int gapY) {
        for (Bounds b : existing) {
            if (b.intersects(x, y, w, h, gapX, gapY)) {
                return true;
            }
        }
        return false;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
