package com.venus.tools.home;

/**
 * 单个 Game Bar 主页浮动小窗口的持久化状态。
 */
public final class GameBarWindowState {

    public String id;
    public int x;
    public int y;
    public int width;
    public int height;
    public boolean visible;
    public boolean collapsed;
    public boolean favorite;

    public GameBarWindowState() {
    }

    public GameBarWindowState(String id, int x, int y, int width, int height,
                              boolean visible, boolean collapsed, boolean favorite) {
        this.id = id;
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        this.visible = visible;
        this.collapsed = collapsed;
        this.favorite = favorite;
    }

    public GameBarWindowState copy() {
        return new GameBarWindowState(id, x, y, width, height, visible, collapsed, favorite);
    }

    public void sanitize(int minW, int minH) {
        if (id == null) {
            id = "";
        }
        if (width < minW) {
            width = minW;
        }
        if (height < minH) {
            height = minH;
        }
    }
}
