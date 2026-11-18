package com.venus.tools.common.migrate;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 一次数据迁移的结果报告。
 *
 * <p>为什么要单独一个类：迁移是"一次性、不可重放"的操作，出问题时玩家和开发者都需要知道
 * <b>到底搬了什么、跳过了什么、哪里失败了</b>。把这些信息塞进日志不方便汇总，
 * 所以收成一个对象，最后由 {@code ToolsClient} 一次性写日志 + 在聊天栏给玩家摘要。
 *
 * <p>本类不可变（构造后只读），避免调用方在半途修改导致报告与事实不符。
 */
public final class MigrationReport {

    /** 单条迁移记录。 */
    public record Entry(String item, Outcome outcome, String detail) {
    }

    /** 单条迁移的结局。 */
    public enum Outcome {
        /** 成功搬运。 */
        MIGRATED("已迁移"),
        /** 目标已存在，按铁律跳过（不覆盖玩家已改的值）。 */
        SKIPPED_EXISTS("目标已存在，跳过"),
        /** 旧文件不存在，无需迁移。 */
        SKIPPED_ABSENT("旧文件不存在"),
        /** 迁移失败（旧文件保留，玩家可手动处理）。 */
        FAILED("迁移失败");

        private final String label;

        Outcome(String label) {
            this.label = label;
        }

        /** 中文标签（日志与玩家提示用）。 */
        public String label() {
            return label;
        }
    }

    private final List<Entry> entries = new ArrayList<>();

    /** 记录一条迁移结果。 */
    public void record(String item, Outcome outcome, String detail) {
        entries.add(new Entry(item, outcome, detail == null ? "" : detail));
    }

    /** 全部记录（只读视图）。 */
    public List<Entry> entries() {
        return Collections.unmodifiableList(entries);
    }

    /** 是否真的搬了东西（用于决定是否给玩家弹提示）。 */
    public boolean hasMigrated() {
        return entries.stream().anyMatch(e -> e.outcome() == Outcome.MIGRATED);
    }

    /** 是否有失败项（用于决定是否在聊天栏警告）。 */
    public boolean hasFailed() {
        return entries.stream().anyMatch(e -> e.outcome() == Outcome.FAILED);
    }

    /** 成功迁移的条目数。 */
    public long migratedCount() {
        return entries.stream().filter(e -> e.outcome() == Outcome.MIGRATED).count();
    }

    /** 失败条目数。 */
    public long failedCount() {
        return entries.stream().filter(e -> e.outcome() == Outcome.FAILED).count();
    }

    /** 生成一行摘要（日志与玩家提示共用）。 */
    public String summary() {
        return String.format("迁移完成：成功 %d 项，失败 %d 项，共检查 %d 项",
                migratedCount(), failedCount(), entries.size());
    }
}
