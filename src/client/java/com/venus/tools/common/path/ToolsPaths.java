package com.venus.tools.common.path;

import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Path;

/**
 * 全模组的磁盘路径常量 —— <b>唯一</b>的路径定义处。
 *
 * <p>合并前三份代码各自 {@code FabricLoader.getConfigDir().resolve("<字面量>")}，
 * 散落在 20 多个文件里。合并后全部收敛到这里，好处：
 * <ul>
 *   <li>改根目录只改一处；</li>
 *   <li>数据迁移层（{@code common.migrate.DataMigration}）可以对着这份清单逐项搬，不会漏；</li>
 *   <li>单测可以替换根目录，不碰真实玩家数据。</li>
 * </ul>
 *
 * <p><b>为什么新根目录叫 {@code config/toolsmod/} 而不是 {@code config/vmtools/}</b>：
 * 旧的配置目录就是 {@code config/vmtools/}。如果新目录同名，迁移就变成"把文件搬到它自己"，
 * 既无法用"目标是否存在"做幂等判断，也无法在失败时保留旧数据。用 {@code toolsmod} 做新根，
 * 旧 {@code config/vmtools/} 原样留作迁移源与回退点，语义清晰。
 *
 * <p><b>注意</b>：这里的目录名与 mod id（{@code vmtools}）不同名是刻意的，见上。
 */
public final class ToolsPaths {

    /** 配置根目录名（{@code config/toolsmod/}）。 */
    public static final String ROOT_DIR_NAME = "toolsmod";

    // ==================== 旧目录名（迁移源，只读不写） ====================

    /** 旧 VMTools 的配置目录名。 */
    public static final String LEGACY_VMTOOLS_DIR = "vmtools";
    /** 旧 VMFashion 的配置目录名。 */
    public static final String LEGACY_VMFASHION_DIR = "vmfashion";
    /** 旧 VMPing 的配置目录名。 */
    public static final String LEGACY_VMPING_DIR = "vmping";
    /** 旧 VMTools 的扁平配置文件（注意在 config 根下，不在 vmtools/ 里）。 */
    public static final String LEGACY_VMTOOLS_FLAT_FILE = "vmtools.json";

    /** 迁移前的备份目录名（相对 {@link #root()}）。 */
    public static final String LEGACY_BACKUP_DIR = "legacy-backup";

    private ToolsPaths() {
    }

    // ==================== 根路径 ====================

    /** Minecraft 的 {@code config/} 目录。 */
    public static Path configDir() {
        return FabricLoader.getInstance().getConfigDir();
    }

    /** 本模组的配置根目录 {@code config/toolsmod/}。 */
    public static Path root() {
        return configDir().resolve(ROOT_DIR_NAME);
    }

    /** 主配置文件 {@code config/toolsmod/config.json}。 */
    public static Path configFile() {
        return root().resolve("config.json");
    }

    // ==================== 路径点 ====================

    /** 路径点数据 {@code config/toolsmod/waypoints.json}。 */
    public static Path waypoints() {
        return root().resolve("waypoints.json");
    }

    /** 路径点备份 {@code config/toolsmod/waypoints.backup.json}。 */
    public static Path waypointsBackup() {
        return root().resolve("waypoints.backup.json");
    }

    // ==================== 自动逃逸 / 血量监控 ====================
    // 这两个保持独立文件：它们的 Manager 在构造函数里读盘，而 Manager 是懒加载单例，
    // 并进主配置会形成"主配置必须先加载才能构造 Manager"的顺序耦合。

    /** 自动逃逸配置 {@code config/toolsmod/auto_escape.json}。 */
    public static Path autoEscapeConfig() {
        return root().resolve("auto_escape.json");
    }

    /** 血量监控配置 {@code config/toolsmod/health_monitor.json}。 */
    public static Path healthMonitorConfig() {
        return root().resolve("health_monitor.json");
    }

    /** 工具窗口位置 {@code config/toolsmod/tool_windows.json}。 */
    public static Path toolWindows() {
        return root().resolve("tool_windows.json");
    }

    /** 容器调试标记进度与选区数据 {@code config/toolsmod/container_debug.json}。 */
    public static Path containerDebug() {
        return root().resolve("container_debug.json");
    }

    // ==================== UI 状态 ====================

    /** UI 状态 {@code config/toolsmod/ui_state.json}。 */
    public static Path uiState() {
        return root().resolve("ui_state.json");
    }

    /** Xbox Game Bar 主页浮动小窗布局 {@code config/toolsmod/gamebar_layout.json}。 */
    public static Path gameBarLayout() {
        return root().resolve("gamebar_layout.json");
    }

    /** R10 设置同步本地状态（含最后一次成功同步的 settings 快照）{@code config/toolsmod/settings_sync.json}。 */
    public static Path settingsSyncState() {
        return root().resolve("settings_sync.json");
    }

    /** 全键盘键位记忆备忘 {@code config/toolsmod/keymap_notes.json}。 */
    public static Path keymapNotes() {
        return root().resolve("keymap_notes.json");
    }

    /** 键位记忆备忘备份 {@code config/toolsmod/keymap_notes.backup.json}。 */
    public static Path keymapNotesBackup() {
        return root().resolve("keymap_notes.backup.json");
    }

    // ==================== 认证与同步 ====================

    /** 认证会话 {@code config/toolsmod/session.json}（权限 600）。 */
    public static Path session() {
        return root().resolve("session.json");
    }

    /** 本地穿戴 {@code config/toolsmod/loadout.json}。 */
    public static Path loadout() {
        return root().resolve("loadout.json");
    }

    /** 衣柜收藏缓存 {@code config/toolsmod/wardrobe.json}。 */
    public static Path wardrobe() {
        return root().resolve("wardrobe.json");
    }

    /** 时装包信任公钥 {@code config/toolsmod/trusted_keys.json}。 */
    public static Path trustedKeys() {
        return root().resolve("trusted_keys.json");
    }

    // ==================== 时装包与缓存 ====================

    /** 时装包根目录 {@code config/toolsmod/packs/}。 */
    public static Path packs() {
        return root().resolve("packs");
    }

    /** 服务端下发的时装包 {@code config/toolsmod/packs/server/}。 */
    public static Path serverPacks() {
        return packs().resolve("server");
    }

    /** 下载缓存根目录 {@code config/toolsmod/cache/}。 */
    public static Path cache() {
        return root().resolve("cache");
    }

    /** 时装包清单缓存 {@code config/toolsmod/cache/pack-catalog.json}。 */
    public static Path packCatalogCache() {
        return cache().resolve("pack-catalog.json");
    }

    // ==================== 导出与备份 ====================

    /** 导出目录 {@code config/toolsmod/exports/}。 */
    public static Path exports() {
        return root().resolve("exports");
    }

    /** 备份目录 {@code config/toolsmod/backups/}。 */
    public static Path backups() {
        return root().resolve("backups");
    }

    /** 诊断导出目录 {@code config/toolsmod/diag/}。 */
    public static Path diag() {
        return root().resolve("diag");
    }

    /** 自定义表情 PNG 目录 {@code config/toolsmod/emotes/}。 */
    public static Path emotesDir() {
        return root().resolve("emotes");
    }

    // ==================== 迁移相关 ====================

    /** 旧 VMTools 配置目录 {@code config/vmtools/}。 */
    public static Path legacyVMToolsDir() {
        return configDir().resolve(LEGACY_VMTOOLS_DIR);
    }

    /** 旧 VMTools 扁平配置文件 {@code config/vmtools.json}。 */
    public static Path legacyVMToolsFlatFile() {
        return configDir().resolve(LEGACY_VMTOOLS_FLAT_FILE);
    }

    /** 旧 VMFashion 配置目录 {@code config/vmfashion/}。 */
    public static Path legacyVMFashionDir() {
        return configDir().resolve(LEGACY_VMFASHION_DIR);
    }

    /** 旧 VMPing 配置目录 {@code config/vmping/}。 */
    public static Path legacyVMPingDir() {
        return configDir().resolve(LEGACY_VMPING_DIR);
    }

    /** 迁移备份目录 {@code config/toolsmod/legacy-backup/}。 */
    public static Path legacyBackupDir() {
        return root().resolve(LEGACY_BACKUP_DIR);
    }
}
