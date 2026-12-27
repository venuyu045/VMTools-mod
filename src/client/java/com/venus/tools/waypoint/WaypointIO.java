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

/**
 * 路径点数据导入导出工具
 */
public class WaypointIO {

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

    /**
     * 导出数据结构
     */
    public static class ExportData {
        public String version = "1.0";
        public String exportDate;
        public String modVersion = "1.0.0";
        public List<GroupData> groups = new ArrayList<>();

        public ExportData() {
            this.exportDate = LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME);
        }
    }

    public static class GroupData {
        public String name;
        public String color;
        public List<WaypointData> waypoints = new ArrayList<>();
    }

    public static class WaypointData {
        public String name;
        public String command;
        public String color;
        public Boolean autoConfirm;
        public String createdAt;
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
     * 从 JSON 文件导入路径点
     */
    public static List<WaypointGroup> importFromFile(Path filePath) {
        try {
            if (filePath == null || !Files.exists(filePath)) {
                ToolsClient.LOGGER.warn("导入文件不存在: {}", filePath);
                return null;
            }
            String json = Files.readString(filePath);
            ExportData data = GSON.fromJson(json, ExportData.class);
            List<WaypointGroup> groups = convertFromExportData(data);
            ToolsClient.LOGGER.info("成功导入 {} 个分组", groups.size());
            return groups;
        } catch (Exception e) {
            ToolsClient.LOGGER.error("导入路径点失败", e);
            return null;
        }
    }

    /**
     * 将分组列表转换为导出数据
     */
    private static ExportData convertToExportData(List<WaypointGroup> groups) {
        ExportData data = new ExportData();
        for (WaypointGroup group : groups) {
            if (group == null) {
                continue;
            }
            GroupData groupData = new GroupData();
            groupData.name = group.getName();
            groupData.color = (group.getColor() != null ? group.getColor() : WaypointColor.WHITE).name();
            for (Waypoint wp : group.getWaypoints()) {
                if (wp == null) {
                    continue;
                }
                WaypointData wpData = new WaypointData();
                wpData.name = wp.getName();
                wpData.command = wp.getCommand();
                wpData.color = (wp.getColor() != null ? wp.getColor() : WaypointColor.WHITE).name();
                wpData.autoConfirm = wp.getAutoConfirm();
                wpData.createdAt = wp.getCreatedAt() != null ?
                        wp.getCreatedAt().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME) : null;
                groupData.waypoints.add(wpData);
            }
            data.groups.add(groupData);
        }
        return data;
    }

    /**
     * 将导出数据转换为分组列表
     */
    private static List<WaypointGroup> convertFromExportData(ExportData data) {
        List<WaypointGroup> groups = new ArrayList<>();
        if (data == null || data.groups == null) {
            return groups;
        }
        for (GroupData groupData : data.groups) {
            if (groupData == null || groupData.name == null || groupData.name.isBlank()) {
                continue;
            }
            WaypointGroup group = new WaypointGroup(groupData.name.trim());
            if (groupData.color != null) {
                group.setColor(WaypointColor.fromName(groupData.color));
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
                    if (wpData.autoConfirm != null) {
                        wp.setAutoConfirm(wpData.autoConfirm);
                    }
                    group.addWaypoint(wp);
                }
            }
            groups.add(group);
        }
        return groups;
    }
}
