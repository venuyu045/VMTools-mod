package com.venus.tools.markzone;

import com.venus.tools.common.path.ToolsPaths;

import java.nio.file.Path;

/**
 * 「标记区」模块的文件路径（唯一出处，全部落在 {@code config/toolsmod/} 下）。
 *
 * <p>单机模式与合作模式是<b>两个完全独立的文件</b>：
 * <ul>
 *   <li>{@code config/toolsmod/markzones_single.json} —— 单机标记区（权威数据，唯一写入者
 *       {@link MarkZoneStore}）；</li>
 *   <li>{@code config/toolsmod/markzones_coop_cache.json} —— 合作房间的本地缓存（仅缓存，
 *       以服务端为准，切房 / 退房即清空，唯一写入者 {@link CoopRoomService}）。</li>
 * </ul>
 * 两者绝不共用同一个文件、也绝不共享一个内存对象 —— 防止「串房」。
 */
public final class MarkZonePaths {

    /** 合作房间本地缓存文件名（相对 {@code config/toolsmod/}）。 */
    public static final String COOP_CACHE_FILE_NAME = "markzones_coop_cache.json";

    private MarkZonePaths() {
    }

    /** 单机标记区文件 {@code config/toolsmod/markzones_single.json}。 */
    public static Path singleFile() {
        return ToolsPaths.root().resolve(MarkZoneStore.SINGLE_FILE_NAME);
    }

    /** 合作房间本地缓存文件 {@code config/toolsmod/markzones_coop_cache.json}。 */
    public static Path coopCacheFile() {
        return ToolsPaths.root().resolve(COOP_CACHE_FILE_NAME);
    }
}
