package com.venus.tools.common.util;

import com.venus.tools.ToolsClient;
import com.venus.tools.common.path.ToolsPaths;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 文件工具类。
 *
 * <p><b>合并说明</b>：合并前 VMTools 与 VMFashion 各有一份 {@code FileUtil}，
 * 7 个静态方法逐行同构（差异只有类名与目录名）。这里保留 VMFashion 版结构，
 * 但把目录名改走 {@link ToolsPaths}（{@code config/toolsmod/}），不再硬编码。
 */
public final class FileUtil {

    /** 备份文件名里的时间戳格式。 */
    private static final DateTimeFormatter TIMESTAMP = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");

    private FileUtil() {
    }

    /** 确保配置根目录存在。 */
    public static void ensureConfigDir() {
        try {
            Files.createDirectories(ToolsPaths.root());
        } catch (IOException e) {
            ToolsClient.LOGGER.error("创建配置目录失败", e);
        }
    }

    /** 获取配置根目录路径（调用即确保存在）。 */
    public static Path getConfigDir() {
        ensureConfigDir();
        return ToolsPaths.root();
    }

    /** 获取导出目录路径（调用即确保存在）。 */
    public static Path getExportDir() {
        Path exportDir = ToolsPaths.exports();
        try {
            Files.createDirectories(exportDir);
        } catch (IOException e) {
            ToolsClient.LOGGER.error("创建导出目录失败", e);
        }
        return exportDir;
    }

    /** 生成带时间戳的文件名，如 {@code waypoints_20261118_153000.json}。 */
    public static String generateTimestampFilename(String prefix, String extension) {
        String timestamp = LocalDateTime.now().format(TIMESTAMP);
        return String.format("%s_%s.%s", prefix, timestamp, extension);
    }

    /**
     * 备份文件到 {@code config/toolsmod/backups/}。
     *
     * @return 备份成功返回 {@code true}；源文件不存在或 IO 失败返回 {@code false}
     */
    public static boolean backupFile(Path source) {
        if (source == null || !Files.exists(source)) {
            return false;
        }
        try {
            Path backupDir = ToolsPaths.backups();
            Files.createDirectories(backupDir);

            String filename = source.getFileName().toString();
            String timestamp = LocalDateTime.now().format(TIMESTAMP);
            int dot = filename.lastIndexOf('.');
            String backupName = dot > 0
                    ? filename.substring(0, dot) + "_" + timestamp + filename.substring(dot)
                    : filename + "_" + timestamp;

            Path backupPath = backupDir.resolve(backupName);
            Files.copy(source, backupPath, StandardCopyOption.REPLACE_EXISTING);

            ToolsClient.LOGGER.info("已备份文件到: {}", backupPath);
            return true;
        } catch (IOException e) {
            ToolsClient.LOGGER.error("备份文件失败", e);
            return false;
        }
    }

    /** 检查文件是否可读（存在且可读）。 */
    public static boolean isReadable(Path path) {
        return path != null && Files.exists(path) && Files.isReadable(path);
    }

    /**
     * 检查文件是否可写。
     *
     * <p>文件不存在时检查父目录是否可写 —— 因为"能创建"也算可写。
     */
    public static boolean isWritable(Path path) {
        if (path == null) {
            return false;
        }
        if (Files.exists(path)) {
            return Files.isWritable(path);
        }
        Path parent = path.getParent();
        return parent != null && Files.isWritable(parent);
    }
}
