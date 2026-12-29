package com.venus.tools.markzone;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * 标记区坐标字符串的小工具（纯函数，不依赖 Minecraft）。
 *
 * <p>协议约定（与后端 {@code _parse_coord} 完全一致）：坐标用紧凑的 {@code "x,y,z"}
 * 字符串，三个整数用英文逗号分隔，两端可带空白；非法输入一律返回 {@code null}，
 * 由调用方决定丢弃还是提示。
 */
public final class MarkZoneCoords {

    /** 坐标分量的绝对上限（与后端 {@code _MAX_COORD_ABS} 对齐）。 */
    public static final int MAX_COORD_ABS = 30_000_000;
    /** y 的绝对上限（与后端 {@code _MAX_Y_ABS} 对齐）。 */
    public static final int MAX_Y_ABS = 4096;

    private MarkZoneCoords() {
    }

    /** 规范格式化：{@code x + "," + y + "," + z}，不含空格。 */
    public static String format(int x, int y, int z) {
        return x + "," + y + "," + z;
    }

    /**
     * 解析 {@code "x,y,z"}。
     *
     * @return 三个整数组成的数组 {@code [x, y, z]}；格式非法或越界返回 {@code null}
     */
    public static int[] parse(String raw) {
        if (raw == null) {
            return null;
        }
        String text = raw.trim();
        if (text.isEmpty()) {
            return null;
        }
        String[] parts = text.split(",");
        if (parts.length != 3) {
            return null;
        }
        try {
            int x = Integer.parseInt(parts[0].trim());
            int y = Integer.parseInt(parts[1].trim());
            int z = Integer.parseInt(parts[2].trim());
            if (Math.abs(x) > MAX_COORD_ABS || Math.abs(z) > MAX_COORD_ABS
                    || Math.abs(y) > MAX_Y_ABS) {
                return null;
            }
            return new int[]{x, y, z};
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** 解析并重新格式化；非法输入返回 {@code null}。 */
    public static String normalize(String raw) {
        int[] p = parse(raw);
        return p == null ? null : format(p[0], p[1], p[2]);
    }

    /** 坐标集合的 key：与 {@link #format} 同形，用于 {@code Set<String>} 去重。 */
    public static String key(int x, int y, int z) {
        return format(x, y, z);
    }

    /** 把一个坐标字符串批量规范化，非法项直接丢弃（不抛异常）。 */
    public static List<String> normalizeAll(Collection<String> rawCoords) {
        List<String> out = new ArrayList<>();
        if (rawCoords == null) {
            return out;
        }
        for (String raw : rawCoords) {
            String normalized = normalize(raw);
            if (normalized != null) {
                out.add(normalized);
            }
        }
        return out;
    }
}
