package com.venus.tools.common.migrate;

import com.venus.tools.ToolsClient;
import com.venus.tools.common.path.ToolsPaths;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * 旧数据目录迁移 —— 把三个旧 mod 的配置搬到 {@code config/toolsmod/}。
 *
 * <p>迁移源（全部只读，迁移后<b>永不删除</b>）：
 * <table border="1">
 *   <caption>三个旧目录</caption>
 *   <tr><th>旧路径</th><th>内容</th><th>去向</th></tr>
 *   <tr><td>{@code config/vmtools.json}</td><td>路径点配置（扁平文件）</td>
 *       <td>合并进 {@code config/toolsmod/config.json} 的 {@code waypoint} 区块</td></tr>
 *   <tr><td>{@code config/vmtools/}</td><td>waypoints.json / waypoints.backup.json /
 *       ui_state.json / auto_escape.json / health_monitor.json / tool_windows.json</td>
 *       <td>{@code config/toolsmod/} 同名文件</td></tr>
 *   <tr><td>{@code config/vmfashion/}</td><td>config.json（含 ping 子对象）/ session.json /
 *       loadout.json / wardrobe.json / ui_state.json / packs/ / trusted_keys.json</td>
 *       <td>{@code config/toolsmod/} 对应文件与目录</td></tr>
 *   <tr><td>{@code config/vmping/}</td><td>config.json / session.json</td>
 *       <td><b>丢弃</b>：其配置已被 vmfashion 的 ping 子对象覆盖</td></tr>
 * </table>
 *
 * <h2>三条铁律</h2>
 * <ol>
 *   <li><b>目标已存在 → 一个字段都不写</b>。玩家可能已经在新界面里改过值，
 *       迁移绝不能覆盖。</li>
 *   <li><b>旧文件永不删除</b>。迁移是单向的，保留回退可能。</li>
 *   <li><b>迁移失败不阻断启动</b>。旧数据还在原处，玩家手动处理即可。</li>
 * </ol>
 *
 * <h2>为什么幂等粒度是"每个文件"而不是"整个目录"</h2>
 * 如果用一个标记文件（如 {@code .migrated}）判断"迁移过就整体跳过"，
 * 会出现这个坑：{@code ToolsConfig.load()} 在配置不存在时会创建
 * {@code config/toolsmod/} 目录。若迁移跑在 load 之后，目录已存在 →
 * 标记判断为"已迁移" → <b>所有数据都不会搬</b>。
 *
 * <p>所以本类<b>每个文件单独判断目标是否存在</b>，且必须在任何 {@code load()} 之前调用
 * （见 {@code ToolsClient#migrateLegacyDataIfNeeded()} 的调用位置）。
 *
 * <h2>packs/ 目录的特殊处理（体积大头）</h2>
 * 时装包目录可能有几百 MB，分三档处理：
 * <ul>
 *   <li><b>用户包</b>（{@code packs/<packId>/}）：没有云端备份，丢了就是丢了 → <b>必须迁</b>；</li>
 *   <li><b>服务端包</b>（{@code packs/server/}）：可重新下载且是体积大头 → <b>不迁</b>；</li>
 *   <li>整目录优先 {@code Files.move(ATOMIC_MOVE)}（同分区瞬间完成）；
 *       跨分区失败则退化为逐文件 copy+delete。</li>
 * </ul>
 */
public final class DataMigration {

    private DataMigration() {
    }

    /**
     * 执行迁移。
     *
     * <p><b>必须在任何配置 {@code load()} 之前调用</b>，否则目录被提前创建会让幂等判断失效。
     *
     * @return 迁移报告（调用方据此写日志 / 提示玩家）
     */
    public static MigrationReport run() {
        MigrationReport report = new MigrationReport();

        // 1) 旧 VMTools 的扁平配置文件（在 config 根下，不在 vmtools/ 里）
        migrateFlatFile(report);

        // 2) 旧 VMTools 目录里的各个数据文件
        migrateVMToolsFiles(report);

        // 3) 旧 VMFashion 的文件
        migrateVMFashionFiles(report);

        // 4) 旧 VMPing：不迁移（配置已被 vmfashion 的 ping 子对象覆盖）
        if (Files.isDirectory(ToolsPaths.legacyVMPingDir())) {
            report.record("vmping/", MigrationReport.Outcome.SKIPPED_EXISTS,
                    "其配置已被 vmfashion 的 ping 子对象覆盖，无需迁移");
        }

        // 5) 时装包目录（体积大头，单独策略）
        migratePacks(report);

        // 汇总日志
        ToolsClient.LOGGER.info("[数据迁移] {}", report.summary());
        for (MigrationReport.Entry entry : report.entries()) {
            if (entry.outcome() == MigrationReport.Outcome.FAILED) {
                ToolsClient.LOGGER.warn("[数据迁移] {} → {}：{}",
                        entry.item(), entry.outcome().label(), entry.detail());
            } else {
                ToolsClient.LOGGER.debug("[数据迁移] {} → {}：{}",
                        entry.item(), entry.outcome().label(), entry.detail());
            }
        }
        return report;
    }

    // ==================== 1) 扁平配置文件 ====================

    /**
     * 迁移 {@code config/vmtools.json}。
     *
     * <p>它不是简单 copy —— 旧格式是扁平 JSON（顶层直接是 {@code autoConfirmTeleport} 等字段），
     * 新格式是 {@code {"waypoint": {...}}}。所以这里只做"搬运源文件"，
     * 真正的字段合并由 {@link LegacyConfigMerger} 在主配置加载时完成。
     *
     * <p>搬到一个中间位置 {@code config/toolsmod/legacy-vmtools.json}，保留给合并器读。
     */
    private static void migrateFlatFile(MigrationReport report) {
        Path src = ToolsPaths.legacyVMToolsFlatFile();
        if (!Files.isRegularFile(src)) {
            report.record("vmtools.json", MigrationReport.Outcome.SKIPPED_ABSENT, "");
            return;
        }
        Path dst = ToolsPaths.root().resolve("legacy-vmtools.json");
        copyIfAbsent(report, src, dst, "vmtools.json");
    }

    // ==================== 2) 旧 VMTools 目录 ====================

    /** 旧 VMTools 目录里要迁移的文件名（与 {@link ToolsPaths} 的新位置一一对应）。 */
    private static final String[] VMTOOLS_FILES = {
            "waypoints.json",
            "waypoints.backup.json",
            "ui_state.json",
            "auto_escape.json",
            "health_monitor.json",
            "tool_windows.json",
    };

    private static void migrateVMToolsFiles(MigrationReport report) {
        Path srcDir = ToolsPaths.legacyVMToolsDir();
        if (!Files.isDirectory(srcDir)) {
            report.record("vmtools/", MigrationReport.Outcome.SKIPPED_ABSENT, "");
            return;
        }
        for (String name : VMTOOLS_FILES) {
            Path src = srcDir.resolve(name);
            if (!Files.isRegularFile(src)) {
                continue;
            }
            Path dst = ToolsPaths.root().resolve(name);
            copyIfAbsent(report, src, dst, "vmtools/" + name);
        }
    }

    // ==================== 3) 旧 VMFashion ====================

    /** 旧 VMFashion 目录里要迁移的单个文件。 */
    private static final String[] VMFASHION_FILES = {
            "loadout.json",
            "wardrobe.json",
            "trusted_keys.json",
    };

    private static void migrateVMFashionFiles(MigrationReport report) {
        Path srcDir = ToolsPaths.legacyVMFashionDir();
        if (!Files.isDirectory(srcDir)) {
            report.record("vmfashion/", MigrationReport.Outcome.SKIPPED_ABSENT, "");
            return;
        }

        // 普通数据文件：copy 即可
        for (String name : VMFASHION_FILES) {
            Path src = srcDir.resolve(name);
            if (!Files.isRegularFile(src)) {
                continue;
            }
            Path dst = ToolsPaths.root().resolve(name);
            copyIfAbsent(report, src, dst, "vmfashion/" + name);
        }

        // config.json：不直接 copy —— 旧格式（扁平 + ping 子对象）要合并进新格式。
        // 搬到中间位置给 LegacyConfigMerger 读，避免与"目标存在则跳过"的铁律冲突。
        Path cfgSrc = srcDir.resolve("config.json");
        if (Files.isRegularFile(cfgSrc)) {
            Path cfgDst = ToolsPaths.root().resolve("legacy-vmfashion.json");
            copyIfAbsent(report, cfgSrc, cfgDst, "vmfashion/config.json");
        }

        // ui_state.json：字段名与 VMTools 版不同，但新 UIState 已用 @SerializedName 兼容，
        // 所以谁先到用谁。若 VMTools 的已经迁过，这里自然跳过。
        Path uiSrc = srcDir.resolve("ui_state.json");
        if (Files.isRegularFile(uiSrc)) {
            Path uiDst = ToolsPaths.uiState();
            copyIfAbsent(report, uiSrc, uiDst, "vmfashion/ui_state.json");
        }

        // session.json：⚠️ 用 move 而不是 copy —— copy 会留下明文 token 残骸。
        // 且 move 后要重设 POSIX 权限（跨文件系统 move 会丢权限位）。
        Path sessionSrc = srcDir.resolve("session.json");
        if (Files.isRegularFile(sessionSrc)) {
            moveSession(report, sessionSrc, ToolsPaths.session(), "vmfashion/session.json");
        }
    }

    // ==================== 4) 时装包目录 ====================

    /**
     * 迁移 {@code config/vmfashion/packs/} 里的<b>用户包</b>。
     *
     * <p>不迁 {@code server/} 子目录：那是服务端下发包，可重新下载且是体积大头。
     */
    private static void migratePacks(MigrationReport report) {
        Path srcPacks = ToolsPaths.legacyVMFashionDir().resolve("packs");
        if (!Files.isDirectory(srcPacks)) {
            report.record("vmfashion/packs/", MigrationReport.Outcome.SKIPPED_ABSENT, "");
            return;
        }
        Path dstPacks = ToolsPaths.packs();

        // 枚举用户包（跳过 server/）
        List<Path> userPacks = new ArrayList<>();
        try (Stream<Path> stream = Files.list(srcPacks)) {
            stream.filter(Files::isDirectory)
                    .filter(p -> !"server".equals(p.getFileName().toString()))
                    .forEach(userPacks::add);
        } catch (IOException e) {
            report.record("vmfashion/packs/", MigrationReport.Outcome.FAILED,
                    "无法列出旧包目录: " + e);
            return;
        }

        if (userPacks.isEmpty()) {
            report.record("vmfashion/packs/", MigrationReport.Outcome.SKIPPED_ABSENT,
                    "没有用户时装包");
            return;
        }

        int migrated = 0;
        int skipped = 0;
        int failed = 0;
        for (Path srcPack : userPacks) {
            String name = srcPack.getFileName().toString();
            Path dstPack = dstPacks.resolve(name);
            if (Files.exists(dstPack)) {
                skipped++;
                continue;
            }
            try {
                Files.createDirectories(dstPacks);
                moveDirectory(srcPack, dstPack);
                migrated++;
            } catch (IOException e) {
                failed++;
                ToolsClient.LOGGER.warn("[数据迁移] 时装包 {} 迁移失败: {}", name, e.toString());
            }
        }
        MigrationReport.Outcome outcome = failed > 0
                ? MigrationReport.Outcome.FAILED
                : (migrated > 0 ? MigrationReport.Outcome.MIGRATED : MigrationReport.Outcome.SKIPPED_EXISTS);
        report.record("vmfashion/packs/", outcome,
                String.format("用户包 %d 个：迁移 %d / 跳过 %d / 失败 %d（服务端包不迁，可重新下载）",
                        userPacks.size(), migrated, skipped, failed));
    }

    /** 优先原子移动整个目录；跨分区失败则退化为逐文件 copy+delete。 */
    private static void moveDirectory(Path src, Path dst) throws IOException {
        try {
            Files.move(src, dst, StandardCopyOption.ATOMIC_MOVE);
            return;
        } catch (IOException notAtomic) {
            // 跨分区（或文件系统不支持原子移动）：退化为逐文件搬
        }
        copyDirectoryRecursively(src, dst);
        deleteDirectoryRecursively(src);
    }

    private static void copyDirectoryRecursively(Path src, Path dst) throws IOException {
        Files.createDirectories(dst);
        try (Stream<Path> stream = Files.walk(src)) {
            for (Path path : (Iterable<Path>) stream::iterator) {
                Path target = dst.resolve(src.relativize(path).toString());
                if (Files.isDirectory(path)) {
                    Files.createDirectories(target);
                } else {
                    Files.copy(path, target, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
    }

    private static void deleteDirectoryRecursively(Path dir) {
        try (Stream<Path> stream = Files.walk(dir)) {
            // 先删文件再删目录：倒序即可（walk 是前序）
            List<Path> paths = stream.sorted((a, b) -> b.getNameCount() - a.getNameCount())
                    .toList();
            for (Path path : paths) {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignored) {
                    // 单个文件删不掉就留着，不影响已复制过去的数据
                }
            }
        } catch (IOException ignored) {
            // 清理失败无所谓：数据已经复制过去了
        }
    }

    // ==================== 通用工具 ====================

    /**
     * 复制文件（铁律 1：目标已存在则<b>一个字节都不写</b>）。
     *
     * @param item 报告里显示的条目名
     */
    private static void copyIfAbsent(MigrationReport report, Path src, Path dst, String item) {
        if (Files.exists(dst)) {
            report.record(item, MigrationReport.Outcome.SKIPPED_EXISTS, "目标已存在，不覆盖");
            return;
        }
        try {
            Files.createDirectories(dst.getParent());
            Files.copy(src, dst, StandardCopyOption.COPY_ATTRIBUTES);
            report.record(item, MigrationReport.Outcome.MIGRATED, "");
        } catch (IOException e) {
            report.record(item, MigrationReport.Outcome.FAILED, e.toString());
        }
    }

    /**
     * 迁移认证会话文件：用 move 而非 copy。
     *
     * <p>为什么必须 move：{@code session.json} 里是明文 Bearer token。
     * copy 会在旧目录留一份残骸，玩家删了新目录后 token 仍然暴露。
     *
     * <p>为什么 move 后要重设权限：跨文件系统 move 是"copy + delete"，
     * 会丢掉 POSIX 权限位（原本是 {@code rw-------}，即 600）。
     */
    private static void moveSession(MigrationReport report, Path src, Path dst, String item) {
        if (Files.exists(dst)) {
            report.record(item, MigrationReport.Outcome.SKIPPED_EXISTS, "目标已存在，不覆盖");
            return;
        }
        try {
            Files.createDirectories(dst.getParent());
            try {
                Files.move(src, dst, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException notAtomic) {
                Files.move(src, dst, StandardCopyOption.REPLACE_EXISTING);
            }
            restrictPermissions(dst);
            report.record(item, MigrationReport.Outcome.MIGRATED, "已移动（非复制，避免明文 token 残留）");
        } catch (IOException e) {
            report.record(item, MigrationReport.Outcome.FAILED, e.toString());
        }
    }

    /**
     * 把文件权限收紧到 {@code rw-------}（仅属主可读写）。
     *
     * <p>非 POSIX 文件系统（Windows）会抛 {@link UnsupportedOperationException}，忽略即可 ——
     * 那里本来也没有这个权限模型。
     */
    private static void restrictPermissions(Path file) {
        try {
            Files.setPosixFilePermissions(file,
                    java.nio.file.attribute.PosixFilePermissions.fromString("rw-------"));
        } catch (UnsupportedOperationException | IOException ignored) {
            // Windows / 非 POSIX 文件系统：忽略
        }
    }
}
