package com.venus.tools.containerdebug;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.venus.tools.ToolsClient;
import com.venus.tools.common.path.ToolsPaths;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 容器调试进度与选区的磁盘持久化（{@code config/toolsmod/container_debug.json}）。
 *
 * <p>采用唯一临时文件 + 原子替换写入，避免崩溃时损坏历史调试进度。
 */
public final class ContainerDebugStore {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Object IO_LOCK = new Object();

    private static final class PersistedFile {
        int version = 1;
        Map<String, ContainerDebugState.DimensionData> dimensions = new LinkedHashMap<>();
    }

    private ContainerDebugStore() {
    }

    public static void loadInto(ContainerDebugState state) {
        if (state == null) {
            return;
        }
        loadInto(state, safeDefaultPath());
    }

    public static void loadInto(ContainerDebugState state, Path file) {
        if (state == null || file == null) {
            return;
        }
        synchronized (IO_LOCK) {
            if (!Files.exists(file)) {
                state.loadSnapshot(Map.of());
                return;
            }
            try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                PersistedFile parsed = GSON.fromJson(reader, PersistedFile.class);
                state.loadSnapshot(parsed == null ? Map.of() : parsed.dimensions);
            } catch (Throwable t) {
                ToolsClient.LOGGER.warn("读取容器调试进度文件失败（{}），使用空进度启动: {}", file, t.toString());
                state.loadSnapshot(Map.of());
            }
        }
    }

    public static boolean save(ContainerDebugState state) {
        return save(state, safeDefaultPath());
    }

    public static boolean save(ContainerDebugState state, Path file) {
        if (state == null || file == null) {
            return false;
        }
        PersistedFile payload = new PersistedFile();
        payload.dimensions = state.toSnapshot();
        String json = GSON.toJson(payload);

        synchronized (IO_LOCK) {
            Path tmp = null;
            try {
                Path parent = file.getParent();
                if (parent != null) {
                    Files.createDirectories(parent);
                }
                tmp = file.resolveSibling(file.getFileName() + "." + UUID.randomUUID() + ".tmp");
                Files.writeString(tmp, json, StandardCharsets.UTF_8);
                try {
                    Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                } catch (AtomicMoveNotSupportedException ignored) {
                    Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
                }
                return true;
            } catch (IOException e) {
                ToolsClient.LOGGER.warn("保存容器调试进度失败（{}）: {}", file, e.toString());
                if (tmp != null) {
                    try {
                        Files.deleteIfExists(tmp);
                    } catch (IOException ignored) {
                    }
                }
                return false;
            }
        }
    }

    private static Path safeDefaultPath() {
        try {
            return ToolsPaths.containerDebug();
        } catch (Throwable ignored) {
            return null;
        }
    }
}
