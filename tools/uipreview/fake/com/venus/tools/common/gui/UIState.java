package com.venus.tools.common.gui;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * UI 预览器用的 {@link UIState} 内存替身。
 */
public class UIState {

    private static UIState current = new UIState();

    private final Map<String, WindowState> windowStates = new LinkedHashMap<>();
    private List<String> renderOrder = new ArrayList<>();
    private List<String> groupRenderOrder = new ArrayList<>();
    private String wardrobeCategory = "all";

    public static UIState load() {
        return current;
    }

    public static void reset() {
        current = new UIState();
    }

    public synchronized void save() {
    }

    public WindowState getWindowState(String id) {
        return windowStates.get(id);
    }

    public void setWindowState(String id, int x, int y, boolean expanded, int width, int maxHeight) {
        WindowState state = new WindowState(x, y, expanded);
        state.width = width;
        state.maxHeight = maxHeight;
        windowStates.put(id, state);
    }

    public void removeWindowState(String id) {
        windowStates.remove(id);
    }

    public Map<String, WindowState> getWindowStates() {
        return windowStates;
    }

    public List<String> getRenderOrder() {
        return renderOrder;
    }

    public void setRenderOrder(List<String> order) {
        this.renderOrder = order == null ? new ArrayList<>() : new ArrayList<>(order);
    }

    public List<String> getGroupRenderOrder() {
        return groupRenderOrder;
    }

    public void setGroupRenderOrder(List<String> order) {
        this.groupRenderOrder = order == null ? new ArrayList<>() : new ArrayList<>(order);
    }

    public String getWardrobeCategory() {
        return wardrobeCategory;
    }

    public void setWardrobeCategory(String category) {
        this.wardrobeCategory = category == null || category.isBlank() ? "all" : category;
    }

    public static class WindowState {
        public int x;
        public int y;
        public boolean expanded = true;
        public int width;
        public int maxHeight;

        public WindowState() {
        }

        public WindowState(int x, int y, boolean expanded) {
            this.x = x;
            this.y = y;
            this.expanded = expanded;
        }
    }
}
