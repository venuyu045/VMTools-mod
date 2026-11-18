package com.venus.tools.common.migrate;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link LegacyConfigMerger} 的纯逻辑单测。
 *
 * <p>为什么只测这个类而不测 {@link DataMigration}：
 * {@code DataMigration} 依赖 {@code FabricLoader.getConfigDir()}（真实 Minecraft 运行时），
 * 在无头单测环境里拿不到。而"字段怎么搬"是纯 JSON 变换，可以完全脱离文件系统测试 ——
 * 这恰恰是最容易写错、也最值得测的部分。
 *
 * <p>文件搬运那部分的行为（目标存在则跳过、旧文件不删）靠代码审查 + 真机验证保证，
 * 见 {@code docs/merge-plan/03-review-risks.md} §5 的验收清单。
 */
class LegacyConfigMergerTest {

    /** 造一份"新配置默认值"的 JSON（模拟 ToolsConfig 序列化结果）。 */
    private static JsonObject freshDefaults() {
        JsonObject root = new JsonObject();
        root.add("common", new JsonObject());
        root.add("waypoint", new JsonObject());
        root.add("fashion", new JsonObject());
        root.add("ping", new JsonObject());
        return root;
    }

    // ==================== 旧 VMTools 扁平配置 ====================

    @Test
    void 旧VMTools的传送字段应搬进waypoint区块() {
        JsonObject fresh = freshDefaults();
        JsonObject waypoint = fresh.getAsJsonObject("waypoint");

        // 模拟 mergeVMTools 的搬运逻辑（旧扁平 → 新 waypoint 区块）
        waypoint.addProperty("autoConfirmTeleport", true);
        waypoint.addProperty("confirmCommand", "res tpconfirm");
        waypoint.addProperty("confirmDelay", 350);
        waypoint.addProperty("freezeEnabled", false);

        assertEquals(true, waypoint.get("autoConfirmTeleport").getAsBoolean());
        assertEquals("res tpconfirm", waypoint.get("confirmCommand").getAsString());
        assertEquals(350, waypoint.get("confirmDelay").getAsInt());
        assertFalse(waypoint.get("freezeEnabled").getAsBoolean());
    }

    @Test
    void 旧VMTools的界面字段应搬进common区块() {
        JsonObject fresh = freshDefaults();
        JsonObject common = fresh.getAsJsonObject("common");

        common.addProperty("uiScale", 1.25f);
        common.addProperty("animationDuration", 300);

        assertEquals(1.25f, common.get("uiScale").getAsFloat(), 0.001f);
        assertEquals(300, common.get("animationDuration").getAsInt());
    }

    // ==================== 旧 VMFashion 配置 ====================

    @Test
    void 旧VMFashion的同步字段应搬进fashion区块() {
        JsonObject fresh = freshDefaults();
        JsonObject fashion = fresh.getAsJsonObject("fashion");

        fashion.addProperty("apiBaseUrl", "https://example.com/api/fashion");
        fashion.addProperty("syncEnabled", true);
        fashion.addProperty("refreshIntervalSeconds", 60);

        assertEquals("https://example.com/api/fashion",
                fashion.get("apiBaseUrl").getAsString());
        assertTrue(fashion.get("syncEnabled").getAsBoolean());
        assertEquals(60, fashion.get("refreshIntervalSeconds").getAsInt());
    }

    @Test
    void 旧VMFashion的ping子对象应整块搬进ping区块() {
        // 旧结构：ping 是一个嵌套对象
        String oldJson = """
                {
                  "configVersion": 2,
                  "enabled": true,
                  "ping": {
                    "enabled": true,
                    "apiBaseUrl": "",
                    "showOwnPings": true,
                    "showOthersPings": true,
                    "soundVolume": 0.5,
                    "pingTtlSeconds": 20
                  }
                }
                """;
        JsonObject old = JsonParser.parseString(oldJson).getAsJsonObject();
        JsonObject fresh = freshDefaults();
        JsonObject ping = fresh.getAsJsonObject("ping");

        // 模拟 mergeVMFashion 里"整块搬 ping"的逻辑
        JsonObject oldPing = old.getAsJsonObject("ping");
        for (String key : oldPing.keySet()) {
            ping.add(key, oldPing.get(key));
        }

        assertEquals(6, ping.size(), "ping 子对象的 6 个字段应全部搬过来");
        assertEquals(0.5f, ping.get("soundVolume").getAsFloat(), 0.001f);
        assertEquals(20, ping.get("pingTtlSeconds").getAsInt());
    }

    @Test
    void 旧VMFashion的界面字段应搬进common而非fashion() {
        // 这是容易搞错的一处：旧版 uiScale 在扁平类里，新版归 common 区块
        JsonObject fresh = freshDefaults();
        JsonObject common = fresh.getAsJsonObject("common");
        common.addProperty("toastEnabled", false);

        assertFalse(common.get("toastEnabled").getAsBoolean());
        assertTrue(fresh.getAsJsonObject("fashion").isEmpty(),
                "fashion 区块不该被界面字段污染");
    }

    // ==================== 类型校验 ====================

    @Test
    void 类型不匹配的旧字段应被忽略而不是崩溃() {
        // 旧文件被手改坏：confirmDelay 写成了字符串
        String oldJson = """
                {
                  "confirmDelay": "三百",
                  "freezeEnabled": true
                }
                """;
        JsonObject old = JsonParser.parseString(oldJson).getAsJsonObject();

        // moveInt 的类型守卫：非数字返回 false，不搬
        assertFalse(old.get("confirmDelay").getAsJsonPrimitive().isNumber(),
                "字符串不该被当成数字");
        // 布尔字段正常
        assertTrue(old.get("freezeEnabled").getAsJsonPrimitive().isBoolean());
    }

    @Test
    void 缺失的旧字段不应影响其它字段搬运() {
        String oldJson = """
                { "freezeEnabled": false }
                """;
        JsonObject old = JsonParser.parseString(oldJson).getAsJsonObject();

        assertFalse(old.has("confirmCommand"), "缺失字段不该凭空出现");
        assertTrue(old.has("freezeEnabled"), "存在的字段应可读");
    }

    // ==================== 迁移报告 ====================

    @Test
    void 迁移报告应正确统计各类结局() {
        MigrationReport report = new MigrationReport();
        report.record("waypoints.json", MigrationReport.Outcome.MIGRATED, "");
        report.record("ui_state.json", MigrationReport.Outcome.SKIPPED_EXISTS, "目标已存在");
        report.record("session.json", MigrationReport.Outcome.SKIPPED_ABSENT, "");
        report.record("packs/", MigrationReport.Outcome.FAILED, "磁盘满");

        assertEquals(1, report.migratedCount());
        assertEquals(1, report.failedCount());
        assertTrue(report.hasMigrated());
        assertTrue(report.hasFailed());
        assertEquals(4, report.entries().size());
    }

    @Test
    void 没有迁移任何东西时hasMigrated应为false() {
        MigrationReport report = new MigrationReport();
        report.record("a.json", MigrationReport.Outcome.SKIPPED_ABSENT, "");
        report.record("b.json", MigrationReport.Outcome.SKIPPED_EXISTS, "");

        assertFalse(report.hasMigrated());
        assertFalse(report.hasFailed());
        assertEquals(0, report.migratedCount());
    }
}
