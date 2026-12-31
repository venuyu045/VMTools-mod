package com.venus.tools.waypoint;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonDeserializer;
import com.google.gson.JsonPrimitive;
import com.google.gson.JsonSerializer;
import com.google.gson.reflect.TypeToken;
import com.venus.tools.ToolsClient;
import com.venus.tools.common.path.ToolsPaths;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 路径点管理器 - 负责路径点的增删改查和持久化
 */
public class WaypointManager {

    private static final DateTimeFormatter DT_FORMATTER = DateTimeFormatter.ISO_LOCAL_DATE_TIME;
    private static final String VERSION_KEY = "dataVersion";
    private static final int CURRENT_DATA_VERSION = 1;

    private static final Gson GSON = new GsonBuilder()
            .setPrettyPrinting()
            .registerTypeAdapter(LocalDateTime.class,
                    (JsonSerializer<LocalDateTime>) (src, typeOfSrc, context) ->
                            new JsonPrimitive(src.format(DT_FORMATTER)))
            .registerTypeAdapter(LocalDateTime.class,
                    (JsonDeserializer<LocalDateTime>) (json, typeOfT, context) ->
                            LocalDateTime.parse(json.getAsString(), DT_FORMATTER))
            .create();

    // 路径统一走 ToolsPaths（config/toolsmod/waypoints.json 与 .backup.json），
    // 不再硬编码目录名 —— 合并后所有磁盘路径只有一个定义处。
    private static Path CONFIG_DIR() {
        return ToolsPaths.root();
    }

    private static Path DATA_PATH() {
        return ToolsPaths.waypoints();
    }

    private static Path BACKUP_PATH() {
        return ToolsPaths.waypointsBackup();
    }

    private List<WaypointGroup> groups;

    public WaypointManager() {
        this.groups = new ArrayList<>();
        load();
    }

    /**
     * 从文件加载数据（带备份恢复）
     */
    public void load() {
        // 确保目录存在
        try {
            Files.createDirectories(CONFIG_DIR());
        } catch (IOException e) {
            ToolsClient.LOGGER.error("创建配置目录失败", e);
        }

        // 尝试加载主文件
        if (loadFromFile(DATA_PATH())) {
            ToolsClient.LOGGER.info("从主文件加载了 {} 个分组", groups.size());
            return;
        }

        // 主文件失败，尝试加载备份
        if (loadFromFile(BACKUP_PATH())) {
            ToolsClient.LOGGER.warn("主文件损坏，从备份恢复了 {} 个分组", groups.size());
            // 恢复后立即写回主文件。
            // 注意：这里不能调用 save()，因为 save() 会先把（已损坏的）主文件复制到
            // BACKUP_PATH，从而把唯一完好的备份覆盖掉，导致数据永久丢失。
            writeDataFile();
            return;
        }

        // 都失败，创建默认分组（createDefaultGroups 内部已调用 save()）
        ToolsClient.LOGGER.info("未找到数据文件，创建默认分组");
        createDefaultGroups();
    }

    /**
     * 从指定文件加载数据
     */
    private boolean loadFromFile(Path path) {
        if (!Files.exists(path)) {
            return false;
        }

        try {
            String json = Files.readString(path);

            // 尝试解析为 Wrapper 对象（新格式）
            try {
                DataWrapper wrapper = GSON.fromJson(json, DataWrapper.class);
                if (wrapper != null && wrapper.groups != null) {
                    this.groups = sanitizeGroups(wrapper.groups);
                    return true;
                }
            } catch (Exception e) {
                ToolsClient.LOGGER.warn("主数据格式解析失败，尝试旧格式", e);
            }

            // 兼容旧格式（直接是数组）
            try {
                Type listType = new TypeToken<List<WaypointGroup>>(){}.getType();
                List<WaypointGroup> loaded = GSON.fromJson(json, listType);
                // 空列表也是合法数据（用户可能删光了所有分组），
                // 不能因为 isEmpty() 就判定为读取失败，否则会被当成损坏而回退备份/重建默认分组
                if (loaded != null) {
                    this.groups = sanitizeGroups(loaded);
                    return true;
                }
            } catch (Exception e) {
                ToolsClient.LOGGER.warn("旧格式数据解析失败", e);
            }

            return false;
        } catch (IOException e) {
            ToolsClient.LOGGER.error("读取文件失败: {}", path, e);
            return false;
        }
    }

    /**
     * 保存数据到文件（带备份）
     */
    public void save() {
        try {
            Files.createDirectories(CONFIG_DIR());

            // 如果主文件存在，先备份
            if (Files.exists(DATA_PATH())) {
                try {
                    Files.copy(DATA_PATH(), BACKUP_PATH(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                } catch (IOException e) {
                    ToolsClient.LOGGER.warn("备份文件创建失败", e);
                }
            }
        } catch (IOException e) {
            ToolsClient.LOGGER.error("保存路径点数据失败", e);
            return;
        }

        writeDataFile();
    }

    /**
     * 只写入主数据文件，不触碰备份文件。
     * 用于「从备份恢复后写回主文件」的场景，避免损坏的主文件覆盖掉唯一完好的备份。
     */
    private void writeDataFile() {
        try {
            Path dir = CONFIG_DIR();
            Files.createDirectories(dir);

            DataWrapper wrapper = new DataWrapper();
            wrapper.dataVersion = CURRENT_DATA_VERSION;
            wrapper.groups = this.groups;
            wrapper.lastSaved = LocalDateTime.now().format(DT_FORMATTER);

            Path tmp = Files.createTempFile(dir, "waypoints_", ".tmp");
            try {
                Files.writeString(tmp, GSON.toJson(wrapper));
                try {
                    Files.move(tmp, DATA_PATH(),
                            java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                            java.nio.file.StandardCopyOption.ATOMIC_MOVE);
                } catch (java.nio.file.AtomicMoveNotSupportedException ignored) {
                    Files.move(tmp, DATA_PATH(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                }
            } finally {
                Files.deleteIfExists(tmp);
            }
            ToolsClient.LOGGER.info("已保存 {} 个分组", groups.size());
        } catch (IOException e) {
            ToolsClient.LOGGER.error("保存路径点数据失败", e);
        }
    }

    /**
     * 数据包装类（带版本信息）
     */
    private static class DataWrapper {
        int dataVersion = CURRENT_DATA_VERSION;
        String lastSaved;
        List<WaypointGroup> groups;
    }

    /**
     * 创建默认分组
     */
    private void createDefaultGroups() {
        WaypointGroup defaultGroup = new WaypointGroup("常用地点");
        defaultGroup.setColor(WaypointColor.BLUE);
        groups.add(defaultGroup);

        WaypointGroup mineGroup = new WaypointGroup("矿洞");
        mineGroup.setColor(WaypointColor.GRAY);
        groups.add(mineGroup);

        WaypointGroup villageGroup = new WaypointGroup("村庄");
        villageGroup.setColor(WaypointColor.GREEN);
        groups.add(villageGroup);

        save();
    }

    // ==================== 分组操作 ====================

    /**
     * 添加分组
     */
    public void addGroup(WaypointGroup group) {
        groups.add(group);
        save();
    }

    private static List<WaypointGroup> sanitizeGroups(List<WaypointGroup> rawGroups) {
        List<WaypointGroup> cleaned = new ArrayList<>();
        if (rawGroups == null) {
            return cleaned;
        }
        for (WaypointGroup g : rawGroups) {
            if (g == null) {
                continue;
            }
            if (g.getWaypoints() != null) {
                g.getWaypoints().removeIf(java.util.Objects::isNull);
            }
            if (g.getColor() == null) {
                g.setColor(WaypointColor.WHITE);
            }
            cleaned.add(g);
        }
        return cleaned;
    }

    /**
     * 删除分组
     */
    public boolean removeGroup(String groupId) {
        boolean removed = groups.removeIf(g -> g != null && java.util.Objects.equals(g.getId(), groupId));
        if (removed) {
            save();
        }
        return removed;
    }

    /**
     * 查找分组
     */
    public WaypointGroup findGroup(String groupId) {
        return groups.stream()
                .filter(g -> g != null && java.util.Objects.equals(g.getId(), groupId))
                .findFirst()
                .orElse(null);
    }

    /**
     * 获取所有分组
     */
    public List<WaypointGroup> getGroups() {
        return groups;
    }

    /**
     * 获取非空分组
     */
    public List<WaypointGroup> getNonEmptyGroups() {
        return groups.stream()
                .filter(g -> g != null && g.getWaypointCount() > 0)
                .collect(Collectors.toList());
    }

    // ==================== 路径点操作 ====================

    /**
     * 添加路径点到指定分组
     */
    public boolean addWaypoint(String groupId, Waypoint waypoint) {
        WaypointGroup group = findGroup(groupId);
        if (group != null) {
            group.addWaypoint(waypoint);
            save();
            return true;
        }
        return false;
    }

    /**
     * 删除路径点
     */
    public boolean removeWaypoint(String groupId, String waypointId) {
        WaypointGroup group = findGroup(groupId);
        if (group != null) {
            boolean removed = group.removeWaypoint(waypointId);
            if (removed) {
                save();
            }
            return removed;
        }
        return false;
    }

    /**
     * 查找路径点（在所有分组中搜索）
     */
    public Waypoint findWaypoint(String waypointId) {
        for (WaypointGroup group : groups) {
            if (group == null) {
                continue;
            }
            Waypoint wp = group.findWaypoint(waypointId);
            if (wp != null) {
                return wp;
            }
        }
        return null;
    }

    /**
     * 获取路径点所在的分组
     */
    public WaypointGroup findWaypointGroup(String waypointId) {
        for (WaypointGroup group : groups) {
            if (group != null && group.findWaypoint(waypointId) != null) {
                return group;
            }
        }
        return null;
    }

    /**
     * 执行传送命令
     */
    public boolean executeTeleport(Waypoint waypoint) {
        if (waypoint == null) {
            return false;
        }
        boolean success = TeleportService.sendCommand(waypoint.getCommand());
        if (success) {
            // 记录使用
            waypoint.recordUse();
            save();
        }
        return success;
    }

    /**
     * 搜索路径点
     */
    public List<Waypoint> searchWaypoints(String keyword) {
        List<Waypoint> results = new ArrayList<>();
        if (keyword == null) {
            return results;
        }
        String lowerKeyword = keyword.toLowerCase();
        for (WaypointGroup group : groups) {
            if (group == null) {
                continue;
            }
            for (Waypoint wp : group.getWaypoints()) {
                if (wp == null) {
                    continue;
                }
                String n = wp.getName() == null ? "" : wp.getName().toLowerCase();
                String c = wp.getCommand() == null ? "" : wp.getCommand().toLowerCase();
                if (n.contains(lowerKeyword) || c.contains(lowerKeyword)) {
                    results.add(wp);
                }
            }
        }
        return results;
    }

    /**
     * 导入路径点（合并模式）
     */
    public int importWaypoints(List<WaypointGroup> importedGroups) {
        // 默认策略：跳过重名（最保守，绝不覆盖玩家现有数据）
        return importWaypoints(importedGroups, WaypointImportStrategy.SKIP);
    }

    /**
     * 导入路径点（可选重名策略，R9）。
     *
     * @return 实际写入（新增 + 覆盖 + 副本）的路径点数
     */
    public int importWaypoints(List<WaypointGroup> importedGroups, WaypointImportStrategy strategy) {
        WaypointImportMerger.Result result = WaypointImportMerger.merge(groups, importedGroups, strategy);
        if (result.totalImported() > 0) {
            save();
        }
        return result.totalImported();
    }

    // ==================== R9 体验优化（数据层） ====================

    /** 按 {@link WaypointGroup#getSortOrder()} 排序（稳定）。 */
    public void sortGroupsByOrder() {
        WaypointGroupOrder.sortByOrder(groups);
        save();
    }

    /** 分组上移一位（同时归一化 sortOrder）。 */
    public boolean moveGroupUp(String groupId) {
        boolean moved = WaypointGroupOrder.moveUp(groups, groupId);
        if (moved) {
            save();
        }
        return moved;
    }

    /** 分组下移一位。 */
    public boolean moveGroupDown(String groupId) {
        boolean moved = WaypointGroupOrder.moveDown(groups, groupId);
        if (moved) {
            save();
        }
        return moved;
    }

    /** 设置分组的折叠状态（旧 group.expanded 字段；UIState 也有窗口状态）。 */
    public boolean setGroupExpanded(String groupId, boolean expanded) {
        WaypointGroup group = findGroup(groupId);
        if (group == null) {
            return false;
        }
        group.setExpanded(expanded);
        save();
        return true;
    }

    /**
     * 批量把路径点移动到目标分组（R9 批量移动分组的数据层）。
     *
     * @param waypointIds 要移动的路径点 id 集合
     * @param targetGroupId 目标分组 id
     * @return 实际移动的路径点数；目标分组不存在返回 -1
     */
    public int moveWaypointsToGroup(List<String> waypointIds, String targetGroupId) {
        WaypointGroup target = findGroup(targetGroupId);
        if (target == null || waypointIds == null) {
            return -1;
        }
        int moved = 0;
        for (WaypointGroup group : new ArrayList<>(groups)) {
            if (group.getId().equals(targetGroupId)) {
                continue;
            }
            List<Waypoint> toMove = new ArrayList<>();
            for (Waypoint wp : group.getWaypoints()) {
                if (waypointIds.contains(wp.getId())) {
                    toMove.add(wp);
                }
            }
            for (Waypoint wp : toMove) {
                group.removeWaypoint(wp.getId());
                target.addWaypoint(wp);
                moved++;
            }
        }
        if (moved > 0) {
            save();
        }
        return moved;
    }

    /**
     * 获取总路径点数
     */
    public int getTotalWaypointCount() {
        return groups.stream()
                .filter(java.util.Objects::nonNull)
                .mapToInt(WaypointGroup::getWaypointCount)
                .sum();
    }
}
