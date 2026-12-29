package com.venus.tools.markzone;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 「标记区」单机模式的全部状态与磁盘存储。
 *
 * <p><b>与「合作模式」完全隔离</b>：本类只读写
 * {@code config/toolsmod/markzones_single.json}；合作模式的活动房间缓存
 * （{@code markzones_coop_cache.json}）由 {@link CoopRoomService} 自己管理，
 * 两者不共享任何内存集合，也不共享文件。
 *
 * <p><b>单机模式无硬编码上限</b>：
 * <ul>
 *   <li>标记区个数无上限（列表用 {@link ArrayList}，不做截断）；</li>
 *   <li>已完成坐标集合无 4096 条截断——用 {@link LinkedHashSet} 全量保存，
 *       哪怕 1 万条也照存不误；</li>
 *   <li>写盘是「异步 + 原子」：{@link #scheduleSave()} 把多次修改合并成一次快照，
 *       在后台单线程里「先写 .tmp 再 ATOMIC_MOVE」，主线程不会被磁盘 IO 卡住。</li>
 * </ul>
 *
 * <p>线程安全：所有内存修改都在 {@code lock} 内完成；渲染线程读的是 {@link #getZones()}
 * 的副本（{@link MarkZone#copy()}），不会看到半路状态。
 *
 * <p>不引用任何 Minecraft 类，单测可直接用 {@link java.nio.file.Path} 临时目录构造。
 */
public final class MarkZoneStore implements AutoCloseable {

    /** 单机模式数据文件名（相对 {@code config/toolsmod/}）。 */
    public static final String SINGLE_FILE_NAME = "markzones_single.json";

    /** 落盘格式版本。 */
    public static final int FORMAT_VERSION = 1;

    private static final Logger LOG = LoggerFactory.getLogger("vmtools.markzone");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private static volatile MarkZoneStore shared;

    private final Path file;
    private final Object lock = new Object();

    /** 标记区列表（无上限）。 */
    private final List<MarkZone> zones = new ArrayList<>();

    /** 每个标记区的已完成坐标集合：zoneId -> {"x,y,z", ...}（无 4096 截断）。 */
    private final Map<String, LinkedHashSet<String>> completed = new LinkedHashMap<>();

    // ---- 异步写盘 ----
    private final ExecutorService saveExecutor = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "vmtools-markzone-save");
        thread.setDaemon(true);
        return thread;
    });
    private final AtomicBoolean dirty = new AtomicBoolean(false);
    private final AtomicBoolean draining = new AtomicBoolean(false);
    private volatile boolean closed = false;

    public MarkZoneStore(Path file) {
        this.file = file;
        reload();
    }

    /** 加载指定文件（不存在则返回空存储）。 */
    public static MarkZoneStore load(Path file) {
        return new MarkZoneStore(file);
    }

    /**
     * 进程内共享的单机存储（路径由 {@link MarkZoneRuntime} 提供）。
     *
     * <p>用 volatile + 双重检查：渲染线程和 GUI 线程可能同时首次访问。
     */
    public static MarkZoneStore shared() {
        MarkZoneStore current = shared;
        if (current == null) {
            synchronized (MarkZoneStore.class) {
                current = shared;
                if (current == null) {
                    current = new MarkZoneStore(MarkZonePaths.singleFile());
                    shared = current;
                }
            }
        }
        return current;
    }

    /** 测试 / 集成时替换共享实例。 */
    public static void setShared(MarkZoneStore store) {
        shared = store;
    }

    public Path filePath() {
        return file;
    }

    // ==================== 读盘 ====================

    /** 从磁盘重新读取（覆盖当前内存状态）。 */
    public void reload() {
        synchronized (lock) {
            zones.clear();
            completed.clear();
            if (file == null || !Files.exists(file)) {
                return;
            }
            try {
                String text = Files.readString(file, StandardCharsets.UTF_8);
                PersistedState data = GSON.fromJson(text, PersistedState.class);
                if (data == null) {
                    return;
                }
                if (data.zones != null) {
                    for (MarkZone zone : data.zones) {
                        if (zone != null) {
                            zones.add(zone);
                        }
                    }
                }
                if (data.completed != null) {
                    for (CompletedBucket bucket : data.completed) {
                        if (bucket == null || bucket.zoneId == null || bucket.zoneId.isBlank()) {
                            continue;
                        }
                        LinkedHashSet<String> set = new LinkedHashSet<>();
                        if (bucket.coords != null) {
                            for (String coord : bucket.coords) {
                                String normalized = MarkZoneCoords.normalize(coord);
                                if (normalized != null) {
                                    set.add(normalized);
                                }
                            }
                        }
                        if (!set.isEmpty()) {
                            completed.put(bucket.zoneId, set);
                        }
                    }
                }
            } catch (Exception e) {
                // 损坏文件不能阻断启动或让界面崩掉：记日志后当作空存储
                LOG.warn("读取标记区单机存储失败（按空存储处理）: {}", e.toString());
            }
        }
    }

    // ==================== 标记区 CRUD ====================

    /** 全部标记区的副本（按创建顺序）。 */
    public List<MarkZone> getZones() {
        synchronized (lock) {
            List<MarkZone> copy = new ArrayList<>(zones.size());
            for (MarkZone zone : zones) {
                copy.add(zone.copy());
            }
            return copy;
        }
    }

    /** 指定维度下的全部标记区（单机维度隔离）。 */
    public List<MarkZone> getZonesInDimension(String dimension) {
        List<MarkZone> out = new ArrayList<>();
        for (MarkZone zone : getZones()) {
            if (zone.getDimension().equals(dimension)) {
                out.add(zone);
            }
        }
        return out;
    }

    /** 指定维度下、处于启用状态的全部标记区（渲染只用这份）。 */
    public List<MarkZone> getEnabledZonesInDimension(String dimension) {
        List<MarkZone> out = new ArrayList<>();
        for (MarkZone zone : getZones()) {
            if (zone.isEnabled() && zone.getDimension().equals(dimension)) {
                out.add(zone);
            }
        }
        return out;
    }

    /** 按 id 获取一份副本；找不到返回 null。 */
    public MarkZone getZone(String id) {
        if (id == null) {
            return null;
        }
        synchronized (lock) {
            for (MarkZone zone : zones) {
                if (id.equals(zone.getId())) {
                    return zone.copy();
                }
            }
        }
        return null;
    }

    public int zoneCount() {
        synchronized (lock) {
            return zones.size();
        }
    }

    /**
     * 新建标记区。{@code draft.id} 为空时自动生成 id。
     *
     * @return 实际写入的标记区（含 id / 时间戳）
     */
    public MarkZone createZone(MarkZone draft) {
        if (draft == null) {
            throw new IllegalArgumentException("draft 不能为空");
        }
        MarkZone zone = draft.copy();
        long now = System.currentTimeMillis();
        synchronized (lock) {
            if (zone.getId().isBlank()) {
                zone.setId(newZoneId());
            } else {
                // 防止 id 撞车：已有同 id 就重新生成
                boolean exists = false;
                for (MarkZone existing : zones) {
                    if (existing.getId().equals(zone.getId())) {
                        exists = true;
                        break;
                    }
                }
                if (exists) {
                    zone.setId(newZoneId());
                }
            }
            if (zone.getCreatedAt() <= 0L) {
                zone.setCreatedAt(now);
            }
            zone.setUpdatedAt(now);
            zones.add(zone);
        }
        scheduleSave();
        return zone.copy();
    }

    /** 整体更新（除 id 外，所有可编辑字段都从 draft 覆盖）。 */
    public boolean updateZone(String id, MarkZone draft) {
        if (id == null || draft == null) {
            return false;
        }
        synchronized (lock) {
            MarkZone target = findRef(id);
            if (target == null) {
                return false;
            }
            target.setName(draft.getName());
            target.setDimension(draft.getDimension());
            target.setScopeMode(draft.getScopeMode());
            target.setPos1X(draft.getPos1X());
            target.setPos1Y(draft.getPos1Y());
            target.setPos1Z(draft.getPos1Z());
            target.setPos2X(draft.getPos2X());
            target.setPos2Y(draft.getPos2Y());
            target.setPos2Z(draft.getPos2Z());
            target.setRadius(draft.getRadius());
            target.setColor(draft.getColor());
            target.setEnabled(draft.isEnabled());
            target.setUpdatedAt(System.currentTimeMillis());
        }
        scheduleSave();
        return true;
    }

    public boolean deleteZone(String id) {
        if (id == null) {
            return false;
        }
        boolean removed;
        synchronized (lock) {
            removed = zones.removeIf(zone -> zone.getId().equals(id));
            completed.remove(id);
        }
        if (removed) {
            scheduleSave();
        }
        return removed;
    }

    public boolean setZoneEnabled(String id, boolean enabled) {
        synchronized (lock) {
            MarkZone target = findRef(id);
            if (target == null) {
                return false;
            }
            target.setEnabled(enabled);
            target.setUpdatedAt(System.currentTimeMillis());
        }
        scheduleSave();
        return true;
    }

    public boolean renameZone(String id, String name) {
        synchronized (lock) {
            MarkZone target = findRef(id);
            if (target == null) {
                return false;
            }
            target.setName(name == null ? "" : name.trim());
            target.setUpdatedAt(System.currentTimeMillis());
        }
        scheduleSave();
        return true;
    }

    public boolean setZoneColor(String id, int color) {
        synchronized (lock) {
            MarkZone target = findRef(id);
            if (target == null) {
                return false;
            }
            target.setColor(color);
            target.setUpdatedAt(System.currentTimeMillis());
        }
        scheduleSave();
        return true;
    }

    private MarkZone findRef(String id) {
        if (id == null) {
            return null;
        }
        for (MarkZone zone : zones) {
            if (id.equals(zone.getId())) {
                return zone;
            }
        }
        return null;
    }

    private static String newZoneId() {
        return UUID.randomUUID().toString().replace("-", "");
    }

    // ==================== 已完成坐标 ====================

    /**
     * 标记一个坐标为已完成。**没有任何数量上限或 4096 截断。**
     *
     * @return 是否新增成功（zone 不存在返回 false；已存在也返回 true，幂等）
     */
    public boolean markCompleted(String zoneId, int x, int y, int z) {
        if (zoneId == null) {
            return false;
        }
        String key = MarkZoneCoords.format(x, y, z);
        boolean added = false;
        synchronized (lock) {
            if (findRef(zoneId) == null) {
                return false;
            }
            LinkedHashSet<String> set = completed.computeIfAbsent(zoneId, ignored -> new LinkedHashSet<>());
            added = set.add(key);
        }
        if (added) {
            scheduleSave();
        }
        return true;
    }

    /**
     * 批量标记完成（列表里的坐标串先规范化，非法项丢弃）。
     *
     * @return 本次新增的条数
     */
    public int markCompletedBatch(String zoneId, Collection<String> coords) {
        if (zoneId == null || coords == null || coords.isEmpty()) {
            return 0;
        }
        int added = 0;
        synchronized (lock) {
            if (findRef(zoneId) == null) {
                return 0;
            }
            LinkedHashSet<String> set = completed.computeIfAbsent(zoneId, ignored -> new LinkedHashSet<>());
            for (String raw : coords) {
                String normalized = MarkZoneCoords.normalize(raw);
                if (normalized != null && set.add(normalized)) {
                    added++;
                }
            }
        }
        if (added > 0) {
            scheduleSave();
        }
        return added;
    }

    public boolean markIncomplete(String zoneId, int x, int y, int z) {
        if (zoneId == null) {
            return false;
        }
        boolean removed;
        synchronized (lock) {
            LinkedHashSet<String> set = completed.get(zoneId);
            if (set == null) {
                return false;
            }
            removed = set.remove(MarkZoneCoords.format(x, y, z));
            if (set.isEmpty()) {
                completed.remove(zoneId);
            }
        }
        if (removed) {
            scheduleSave();
        }
        return removed;
    }

    /** 清空某标记区的全部已完成坐标，返回清掉的条数。 */
    public int clearCompleted(String zoneId) {
        if (zoneId == null) {
            return 0;
        }
        int cleared;
        synchronized (lock) {
            LinkedHashSet<String> set = completed.remove(zoneId);
            cleared = set == null ? 0 : set.size();
        }
        if (cleared > 0) {
            scheduleSave();
        }
        return cleared;
    }

    /** 清空全部标记区的已完成坐标，返回清掉的条数。 */
    public int clearAllCompleted() {
        int cleared;
        synchronized (lock) {
            cleared = totalCompletedCountLocked();
            completed.clear();
        }
        if (cleared > 0) {
            scheduleSave();
        }
        return cleared;
    }

    public boolean isCompleted(String zoneId, int x, int y, int z) {
        synchronized (lock) {
            LinkedHashSet<String> set = completed.get(zoneId);
            return set != null && set.contains(MarkZoneCoords.format(x, y, z));
        }
    }

    /** 返回某标记区已完成坐标的只读副本。 */
    public Set<String> getCompleted(String zoneId) {
        synchronized (lock) {
            LinkedHashSet<String> set = completed.get(zoneId);
            if (set == null) {
                return Set.of();
            }
            return new LinkedHashSet<>(set);
        }
    }

    public int completedCount(String zoneId) {
        synchronized (lock) {
            LinkedHashSet<String> set = completed.get(zoneId);
            return set == null ? 0 : set.size();
        }
    }

    public int totalCompletedCount() {
        synchronized (lock) {
            return totalCompletedCountLocked();
        }
    }

    private int totalCompletedCountLocked() {
        int total = 0;
        for (LinkedHashSet<String> set : completed.values()) {
            total += set.size();
        }
        return total;
    }

    // ==================== 落盘 ====================

    /** 请求异步写盘（多次调用会合并成一次快照，不阻塞调用线程）。 */
    public void scheduleSave() {
        if (closed) {
            return;
        }
        dirty.set(true);
        if (draining.compareAndSet(false, true)) {
            try {
                saveExecutor.execute(this::drainLoop);
            } catch (RejectedExecutionException e) {
                draining.set(false);
            }
        }
    }

    private void drainLoop() {
        try {
            while (dirty.getAndSet(false)) {
                writeSnapshot();
            }
        } catch (Throwable t) {
            LOG.warn("标记区单机存储异步写盘失败: {}", t.toString());
        } finally {
            draining.set(false);
            if (dirty.get() && !closed && draining.compareAndSet(false, true)) {
                try {
                    saveExecutor.execute(this::drainLoop);
                } catch (RejectedExecutionException ignored) {
                    // 已关闭
                }
            }
        }
    }

    /** 同步立即写盘（退出游戏 / 单测用）。写入走「.tmp → ATOMIC_MOVE」。 */
    public boolean saveNow() {
        if (file == null) {
            return false;
        }
        try {
            writeSnapshot();
            return true;
        } catch (Throwable t) {
            LOG.warn("标记区单机存储写盘失败: {}", t.toString());
            return false;
        }
    }

    private void writeSnapshot() {
        String json = toJson();
        try {
            Path parent = file.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(tmp, json, StandardCharsets.UTF_8);
            try {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** 序列化当前完整状态（深拷贝快照，避免并发修改）。 */
    public String toJson() {
        PersistedState data = new PersistedState();
        data.formatVersion = FORMAT_VERSION;
        data.zones = new ArrayList<>();
        data.completed = new ArrayList<>();
        synchronized (lock) {
            for (MarkZone zone : zones) {
                data.zones.add(zone.copy());
            }
            for (Map.Entry<String, LinkedHashSet<String>> entry : completed.entrySet()) {
                CompletedBucket bucket = new CompletedBucket();
                bucket.zoneId = entry.getKey();
                bucket.coords = new ArrayList<>(entry.getValue());
                data.completed.add(bucket);
            }
        }
        return GSON.toJson(data);
    }

    /** 等待此前所有 {@link #scheduleSave()} 的写盘全部落完（最多等 5 秒）。 */
    public void flush() {
        try {
            Future<?> future = saveExecutor.submit(() -> {
                // 只做一个排队栅栏：单线程 FIFO，轮到它时前面的写盘一定结束
            });
            future.get(5, TimeUnit.SECONDS);
        } catch (Exception e) {
            LOG.debug("等待标记区写盘完成超时（忽略）: {}", e.toString());
        }
    }

    @Override
    public void close() {
        flush();
        closed = true;
        saveExecutor.shutdownNow();
    }

    // ==================== 落盘结构 ====================

    private static final class PersistedState {
        int formatVersion = FORMAT_VERSION;
        List<MarkZone> zones = new ArrayList<>();
        List<CompletedBucket> completed = new ArrayList<>();
    }

    private static final class CompletedBucket {
        String zoneId = "";
        List<String> coords = new ArrayList<>();
    }
}
