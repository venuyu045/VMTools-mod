package com.venus.tools.common.gui;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.annotations.SerializedName;
import com.venus.tools.ToolsClient;
import com.venus.tools.common.path.ToolsPaths;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * UI 状态持久化 —— 保存窗口位置、展开状态与渲染顺序。
 *
 * <p>落盘位置：{@code config/toolsmod/ui_state.json}
 *
 * <p><b>合并说明（关键）</b>：合并前两份实现的 Gson 字段名不同：
 * <table border="1">
 *   <caption>字段名差异</caption>
 *   <tr><th></th><th>VMTools 版</th><th>VMFashion 版</th></tr>
 *   <tr><td>渲染顺序</td><td>{@code groupRenderOrder}</td><td>{@code renderOrder}</td></tr>
 * </table>
 * 直接换类会让老玩家的分组层级顺序被重置（读不到旧字段 → 用默认值）。
 * 所以这里用 {@link SerializedName} 的 {@code alternate} 同时接受两个名字：
 * 读取时任一存在都能识别，写出时统一用新名 {@code renderOrder}。
 */
public class UIState {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    // 窗口状态（key 为窗口标识）
    private Map<String, WindowState> windowStates = new HashMap<>();

    /**
     * 窗口渲染顺序（最后 = 最上层）。
     *
     * <p>{@code alternate = "groupRenderOrder"} 是兼容旧 VMTools 数据的关键：
     * 老文件里叫 {@code groupRenderOrder}，新文件写出 {@code renderOrder}。
     */
    @SerializedName(value = "renderOrder", alternate = {"groupRenderOrder"})
    private List<String> renderOrder = new ArrayList<>();

    /**
     * 衣柜上次选中的分类 key（{@code "all"} 或某个分类的 {@code key()}）。
     *
     * <p>衣柜界面是玩家最常开的面板，每次都回到「全部」等于每次都要再点一次分类，
     * 因此把上次的分类记在这里（和其它窗口状态一起落盘）。
     */
    private String wardrobeCategory = "all";

    /** 单个窗口的位置 / 展开 / 尺寸。 */
    public static class WindowState {
        /** 窗口左上角 x。 */
        public int x;
        /** 窗口左上角 y。 */
        public int y;
        /** 是否展开。 */
        public boolean expanded;
        /** 宽度；{@code -1} 表示使用默认动态宽度。 */
        public int width = -1;
        /** 最大高度；{@code -1} 表示使用默认高度。 */
        public int maxHeight = -1;

        public WindowState() {
        }

        public WindowState(int x, int y, boolean expanded) {
            this.x = x;
            this.y = y;
            this.expanded = expanded;
        }
    }

    /** 加载 UI 状态（文件不存在 / 损坏时返回全默认实例，不抛异常）。 */
    public static UIState load() {
        Path statePath = ToolsPaths.uiState();
        if (Files.exists(statePath)) {
            try {
                String json = Files.readString(statePath);
                UIState state = GSON.fromJson(json, UIState.class);
                if (state != null) {
                    // 兼容旧版本数据里可能缺失的字段
                    if (state.windowStates == null) {
                        state.windowStates = new HashMap<>();
                    }
                    if (state.renderOrder == null) {
                        state.renderOrder = new ArrayList<>();
                    }
                    return state;
                }
            } catch (Exception e) {
                ToolsClient.LOGGER.warn("加载 UI 状态失败", e);
            }
        }
        return new UIState();
    }

    /**
     * 保存 UI 状态。
     *
     * <p>先写同目录的临时文件再原子替换：{@code ui_state.json} 是在衣柜里切一次分类就写一次，
     * 直接 {@code writeString} 覆盖的话，写到一半崩溃 / 断电会留下一个截断的 JSON，
     * 下次启动读失败就退化成"不记忆分类"（而且玩家无法察觉原因）。
     *
     * <p>整段 {@code synchronized} 且临时文件用 {@code createTempFile} 取唯一名字：
     * 若用固定名 {@code ui_state.json.tmp} 又不加锁，两个线程并发 save 会共写同一个临时文件、
     * 互相覆盖，甚至把半截 JSON move 到目标文件。
     */
    public synchronized void save() {
        Path statePath = ToolsPaths.uiState();
        Path tmp = null;
        try {
            Files.createDirectories(statePath.getParent());
            tmp = Files.createTempFile(statePath.getParent(), "ui_state-", ".tmp");
            Files.writeString(tmp, GSON.toJson(this));
            try {
                Files.move(tmp, statePath, StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException notAtomic) {
                // 部分文件系统（网络盘 / 部分容器 overlay）不支持原子移动：退化成普通替换
                Files.move(tmp, statePath, StandardCopyOption.REPLACE_EXISTING);
            }
            tmp = null;
        } catch (IOException e) {
            ToolsClient.LOGGER.error("保存 UI 状态失败", e);
        } finally {
            if (tmp != null) {
                try {
                    Files.deleteIfExists(tmp);
                } catch (IOException ignored) {
                    // 清理临时文件失败无所谓，下次写入会用新的唯一名字
                }
            }
        }
    }

    /** 获取某个窗口的状态；没有记录时返回 {@code null}。 */
    public WindowState getWindowState(String windowId) {
        return windowStates.get(windowId);
    }

    /** 设置某个窗口的状态。 */
    public void setWindowState(String windowId, int x, int y, boolean expanded, int width, int maxHeight) {
        WindowState ws = new WindowState(x, y, expanded);
        ws.width = width;
        ws.maxHeight = maxHeight;
        windowStates.put(windowId, ws);
    }

    /** 删除某个窗口的状态。 */
    public void removeWindowState(String windowId) {
        windowStates.remove(windowId);
    }

    public Map<String, WindowState> getWindowStates() {
        return windowStates;
    }

    /** 获取窗口渲染顺序（最后 = 最上层）。 */
    public List<String> getRenderOrder() {
        return renderOrder;
    }

    /** 设置窗口渲染顺序。 */
    public void setRenderOrder(List<String> renderOrder) {
        this.renderOrder = renderOrder == null ? new ArrayList<>() : renderOrder;
    }

    // ==================== 旧方法名别名（VMTools 侧调用点兼容） ====================

    /**
     * {@link #getRenderOrder()} 的旧名。
     *
     * <p>原 VMTools 的 UIState 用 {@code groupRenderOrder} 命名，路径点界面有调用点。
     * 保留别名避免改多处调用，同时 Gson 侧也用 {@code @SerializedName} 兼容了旧字段名。
     */
    public List<String> getGroupRenderOrder() {
        return getRenderOrder();
    }

    /** {@link #setRenderOrder(List)} 的旧名。 */
    public void setGroupRenderOrder(List<String> order) {
        setRenderOrder(order);
    }

    /** 衣柜上次选中的分类 key；{@code "all"} 表示「全部」。 */
    public String getWardrobeCategory() {
        return wardrobeCategory;
    }

    /** 记录衣柜当前分类（{@code "all"} 或分类 key）。 */
    public void setWardrobeCategory(String wardrobeCategory) {
        this.wardrobeCategory = wardrobeCategory == null || wardrobeCategory.isBlank()
                ? "all" : wardrobeCategory.trim();
    }
}
