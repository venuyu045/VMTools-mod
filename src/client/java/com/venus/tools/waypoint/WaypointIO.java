package com.venus.tools.waypoint;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonDeserializer;
import com.google.gson.JsonSerializer;
import com.venus.tools.ToolsClient;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 路径点数据导入导出工具
 *
 * <p>两种导出文件共用同一套顶层字段：
 * <ul>
 *   <li><b>全量文件（旧版，仍完全兼容）</b>：{@code version="1.0"} + {@code groups=[...]}；</li>
 *   <li><b>单分组文件（新增）</b>：带 {@code format="vmtools-waypoint-export"}、
 *       {@code formatVersion=2}、{@code exportType="group"}、{@code group={...}}，
 *       {@code group} 里带分组元信息（名称 / 颜色 / 排序 / 展开）与路径点。</li>
 * </ul>
 * 导入器不靠文件名/扩展名判断：{@code group} 非空就是单分组文件，否则读 {@code groups} 列表。
 * 所以旧版本导出的全量文件（没有 format 字段）也照常能导入。
 */
public class WaypointIO {

    /** 导出格式标识（新格式顶层字段）。 */
    public static final String FORMAT_ID = "vmtools-waypoint-export";
    /** 导出格式版本：旧版全量文件无此字段（按 1 处理），新版为 2。 */
    public static final int FORMAT_VERSION = 2;
    /** 导出范围：全部 / 单个分组。 */
    public static final String EXPORT_TYPE_ALL = "all";
    public static final String EXPORT_TYPE_GROUP = "group";

    private static final Gson GSON = new GsonBuilder()
            .setPrettyPrinting()
            .registerTypeAdapter(LocalDateTime.class, (JsonSerializer<LocalDateTime>) (src, typeOfSrc, context) ->
                    context.serialize(src.format(DateTimeFormatter.ISO_LOCAL_DATE_TIME)))
            .registerTypeAdapter(LocalDateTime.class, (JsonDeserializer<LocalDateTime>) (json, typeOfT, context) -> {
                if (json == null || json.isJsonNull()) {
                    return null;
                }
                try {
                    String raw = json.getAsString();
                    if (raw == null || raw.isBlank()) {
                        return null;
                    }
                    return LocalDateTime.parse(raw.trim(), DateTimeFormatter.ISO_LOCAL_DATE_TIME);
                } catch (Exception ignored) {
                    return null;
                }
            })
            .create();

    /** 系统文件名非法字符（Windows 最严；跨平台统一处理）：\ / : * ? " < > | 以及控制字符。 */
    private static final Pattern ILLEGAL_FILENAME_CHARS = Pattern.compile("[\\\\/:*?\"<>|\\p{Cntrl}]");
    /** 文件名最大长度（不含扩展名），给时间戳留余量。 */
    private static final int MAX_FILE_NAME_LENGTH = 80;
    /** Windows 保留设备名（大小写不敏感）。 */
    private static final Set<String> RESERVED_WINDOWS_NAMES = Set.of(
            "CON", "PRN", "AUX", "NUL",
            "COM1", "COM2", "COM3", "COM4", "COM5", "COM6", "COM7", "COM8", "COM9",
            "LPT1", "LPT2", "LPT3", "LPT4", "LPT5", "LPT6", "LPT7", "LPT8", "LPT9");

    /**
     * 导出数据结构
     */
    public static class ExportData {
        /** 新格式标识；旧文件没有这个字段（Gson 读出来是 null），不影响导入。 */
        public String format = FORMAT_ID;
        /** 新格式版本；旧文件没有（按旧格式处理）。 */
        public int formatVersion = FORMAT_VERSION;
        /** 导出范围：all / group。 */
        public String exportType = EXPORT_TYPE_ALL;
        /** 旧版字段，保留：老导入器还能读全量文件。 */
        public String version = "1.0";
        public String exportDate;
        public String modVersion = "1.0.0";
        /** 全量导出时的分组列表。 */
        public List<GroupData> groups = new ArrayList<>();
        /** 单分组导出时的唯一分组（分组元信息在 GroupData 里）。 */
        public GroupData group;

        public ExportData() {
            this.exportDate = LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME);
        }
    }

    public static class GroupData {
        public String name;
        public String color;
        /** 分组排序字段（数值越小越靠前）。 */
        public Integer sortOrder;
        /** 分组展开/折叠状态。 */
        public Boolean expanded;
        public List<WaypointData> waypoints = new ArrayList<>();
    }

    public static class WaypointData {
        public String name;
        public String command;
        public String color;
        public String createdAt;
        public Boolean autoConfirm;
        public Integer useCount;
        public String lastUsedAt;
    }

    /**
     * 导出所有分组到 JSON 文件（原子替换写入）
     */
    public static boolean exportToFile(Path filePath, List<WaypointGroup> groups) {
        try {
            ExportData data = convertToExportData(groups);
            String json = GSON.toJson(data);
            Path parent = filePath.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Path tmp = parent != null
                    ? Files.createTempFile(parent, "waypoints_export_", ".tmp")
                    : filePath.resolveSibling(filePath.getFileName() + ".tmp");
            try {
                Files.writeString(tmp, json);
                try {
                    Files.move(tmp, filePath,
                            java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                            java.nio.file.StandardCopyOption.ATOMIC_MOVE);
                } catch (java.nio.file.AtomicMoveNotSupportedException ignored) {
                    Files.move(tmp, filePath, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                }
            } finally {
                Files.deleteIfExists(tmp);
            }
            ToolsClient.LOGGER.info("成功导出路径点到: {}", filePath);
            return true;
        } catch (Exception e) {
            ToolsClient.LOGGER.error("导出路径点失败", e);
            return false;
        }
    }

    /**
     * 导出单个分组到 JSON 文件（R9 新增入口）。
     *
     * <p>空分组不生成文件（返回 false，由调用方给出提示）：没有路径点的导出没有意义。
     */
    public static boolean exportGroupToFile(Path filePath, WaypointGroup group) {
        if (group == null || group.getWaypointCount() == 0) {
            return false;
        }
        try {
            String json = exportGroupToJson(group);
            if (json == null) {
                return false;
            }
            Files.createDirectories(filePath.getParent());
            Files.writeString(filePath, json);
            ToolsClient.LOGGER.info("成功导出分组 {} 到: {}", group.getName(), filePath);
            return true;
        } catch (IOException e) {
            ToolsClient.LOGGER.error("导出分组失败", e);
            return false;
        }
    }

    /** 兼容别名：名字更显眼，GUI 入口用这个名字。 */
    public static boolean exportSingleGroupToFile(Path filePath, WaypointGroup group) {
        return exportGroupToFile(filePath, group);
    }

    /**
     * 把单个分组导出为 JSON 字符串（纯函数，无文件名/磁盘依赖）。
     *
     * @return JSON；分组为空或 null 时返回 null（调用方负责提示）
     */
    public static String exportGroupToJson(WaypointGroup group) {
        if (group == null || group.getWaypointCount() == 0) {
            return null;
        }
        ExportData data = new ExportData();
        data.exportType = EXPORT_TYPE_GROUP;
        data.groups = null;
        data.group = convertGroup(group);
        return GSON.toJson(data);
    }

    /** 把所有分组导出为 JSON 字符串（全量文件，旧格式兼容）。 */
    public static String exportAllToJson(List<WaypointGroup> groups) {
        return GSON.toJson(convertToExportData(groups));
    }

    /**
     * 从 JSON 字符串导入路径点。
     *
     * <p>同时接受旧全量文件（{@code groups} 列表）与新的单分组文件（{@code group}）。
     *
     * @return 分组列表；JSON 不是合法格式时返回 null（与旧的 importFromFile 语义一致）
     */
    public static List<WaypointGroup> importFromJson(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            ExportData data = GSON.fromJson(json, ExportData.class);
            if (data == null) {
                return null;
            }
            List<WaypointGroup> groups = convertFromExportData(data);
            ToolsClient.LOGGER.info("成功导入 {} 个分组", groups.size());
            return groups;
        } catch (Exception e) {
            ToolsClient.LOGGER.warn("解析路径点导出数据失败", e);
            return null;
        }
    }

    /**
     * 从 JSON 文件导入路径点
     */
    public static List<WaypointGroup> importFromFile(Path filePath) {
        try {
            if (filePath == null || !Files.exists(filePath)) {
                ToolsClient.LOGGER.warn("导入文件不存在: {}", filePath);
                return null;
            }
            String json = Files.readString(filePath);
            return importFromJson(json);
        } catch (Exception e) {
            ToolsClient.LOGGER.error("导入路径点失败", e);
            return null;
        }
    }

    // ==================== 文件名清洗 ====================

    /**
     * 清洗分组名作为文件名：系统非法字符 {@code \ / : * ? " < > |} 与控制字符 → {@code _}。
     *
     * <p>同时处理 Windows 的尾随点/空格与保留设备名（CON/PRN/NUL/COM1…），
     * 空名回退为“未命名分组”。纯函数、不碰文件系统，可单测。
     */
    public static String sanitizeFileName(String rawName) {
        if (rawName == null) {
            return "未命名分组";
        }
        String name = ILLEGAL_FILENAME_CHARS.matcher(rawName).replaceAll("_").trim();
        // Windows 不允许文件名以点或空格结尾（资源管理器会吞掉）
        while (name.endsWith(".") || name.endsWith(" ")) {
            name = name.substring(0, name.length() - 1);
        }
        if (name.isEmpty() || name.equals(".") || name.equals("..")) {
            return "未命名分组";
        }
        if (RESERVED_WINDOWS_NAMES.contains(name.toUpperCase(Locale.ROOT))) {
            name = "_" + name;
        }
        if (name.length() > MAX_FILE_NAME_LENGTH) {
            name = name.substring(0, MAX_FILE_NAME_LENGTH).trim();
        }
        return name;
    }

    /**
     * 生成单分组导出文件名：{@code vmtools-waypoint-<清洗后的分组名>-<yyyyMMdd-HHmmss>.json}。
     */
    public static String buildSingleGroupFileName(String groupName, LocalDateTime at) {
        LocalDateTime time = at == null ? LocalDateTime.now() : at;
        String timestamp = time.format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
        return "vmtools-waypoint-" + sanitizeFileName(groupName) + "-" + timestamp + ".json";
    }

    /** 空分组（没有可导出路径点）判断，GUI 提示用。 */
    public static boolean isEmptyGroup(WaypointGroup group) {
        return group == null || group.getWaypointCount() == 0;
    }

    // ==================== 转换 ====================

    /**
     * 将分组列表转换为导出数据
     */
    private static ExportData convertToExportData(List<WaypointGroup> groups) {
        ExportData data = new ExportData();
        data.exportType = EXPORT_TYPE_ALL;
        if (groups != null) {
            for (WaypointGroup group : groups) {
                if (group != null) {
                    data.groups.add(convertGroup(group));
                }
            }
        }
        return data;
    }

    private static GroupData convertGroup(WaypointGroup group) {
        GroupData groupData = new GroupData();
        groupData.name = group.getName();
        groupData.color = group.getColor() == null ? WaypointColor.BLUE.name() : group.getColor().name();
        groupData.sortOrder = group.getSortOrder();
        groupData.expanded = group.isExpanded();
        for (Waypoint wp : group.getWaypoints()) {
            groupData.waypoints.add(convertWaypoint(wp));
        }
        return groupData;
    }

    private static WaypointData convertWaypoint(Waypoint wp) {
        WaypointData wpData = new WaypointData();
        wpData.name = wp.getName();
        wpData.command = wp.getCommand();
        wpData.color = wp.getColor() == null ? WaypointColor.GREEN.name() : wp.getColor().name();
        wpData.createdAt = wp.getCreatedAt() != null ?
                wp.getCreatedAt().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME) : null;
        wpData.autoConfirm = wp.getAutoConfirm();
        wpData.useCount = wp.getUseCount();
        wpData.lastUsedAt = wp.getLastUsedAt() != null ?
                wp.getLastUsedAt().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME) : null;
        return wpData;
    }

    /**
     * 将导出数据转换为分组列表
     */
    private static List<WaypointGroup> convertFromExportData(ExportData data) {
        List<WaypointGroup> groups = new ArrayList<>();
        if (data == null) {
            return groups;
        }
        List<GroupData> groupDataList = new ArrayList<>();
        // 单分组文件：group 字段；旧全量文件：groups 数组。两者都支持。
        if (data.group != null) {
            groupDataList.add(data.group);
        }
        if (data.groups != null) {
            groupDataList.addAll(data.groups);
        }
        for (GroupData groupData : groupDataList) {
            if (groupData == null || groupData.name == null || groupData.name.isBlank()) {
                continue;
            }
            WaypointGroup group = new WaypointGroup(groupData.name.trim());
            if (groupData.color != null) {
                group.setColor(WaypointColor.fromName(groupData.color));
            }
            if (groupData.sortOrder != null) {
                group.setSortOrder(groupData.sortOrder);
            }
            if (groupData.expanded != null) {
                group.setExpanded(groupData.expanded);
            }
            if (groupData.waypoints != null) {
                for (WaypointData wpData : groupData.waypoints) {
                    if (wpData == null || wpData.name == null || wpData.name.isBlank()
                            || wpData.command == null || wpData.command.isBlank()) {
                        continue;
                    }
                    Waypoint wp = new Waypoint(wpData.name.trim(), wpData.command.trim(), group.getId());
                    if (wpData.color != null) {
                        wp.setColor(WaypointColor.fromName(wpData.color));
                    }
                    if (wpData.createdAt != null) {
                        LocalDateTime createdAt = parseDateTime(wpData.createdAt);
                        if (createdAt != null) {
                            wp.setCreatedAt(createdAt);
                        }
                    }
                    wp.setAutoConfirm(wpData.autoConfirm);
                    if (wpData.useCount != null) {
                        wp.setUseCount(wpData.useCount);
                    }
                    if (wpData.lastUsedAt != null) {
                        LocalDateTime lastUsedAt = parseDateTime(wpData.lastUsedAt);
                        if (lastUsedAt != null) {
                            wp.setLastUsedAt(lastUsedAt);
                        }
                    }
                    group.addWaypoint(wp);
                }
            }
            groups.add(group);
        }
        return groups;
    }

    private static LocalDateTime parseDateTime(String text) {
        try {
            return LocalDateTime.parse(text, DateTimeFormatter.ISO_LOCAL_DATE_TIME);
        } catch (Exception ignored) {
            return null;
        }
    }
}
