package com.venus.tools.markzone;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link MarkZoneStore} 的纯逻辑单测：
 * 单机无上限 / 超过 4096 条完成坐标不截断 / 维度隔离 / CRUD / 异步原子写盘 / JSON 往返。
 */
class MarkZoneStoreTest {

    private static MarkZone makeBox(String name, String dim, int x1, int y1, int z1, int x2, int y2, int z2) {
        MarkZone zone = new MarkZone(name);
        zone.setDimension(dim);
        zone.setScopeMode(MarkZoneScopeMode.BOX);
        zone.setPos1X(x1);
        zone.setPos1Y(y1);
        zone.setPos1Z(z1);
        zone.setPos2X(x2);
        zone.setPos2Y(y2);
        zone.setPos2Z(z2);
        return zone;
    }

    @Test
    void 单机已完成坐标超过4096条不截断_落盘重载后仍完整(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("markzones_single.json");
        MarkZoneStore store = new MarkZoneStore(file);
        MarkZone zone = store.createZone(makeBox("大厅储物", MarkZone.DEFAULT_DIMENSION, 0, 64, 0, 9, 70, 9));

        // 5000 > 4096：如果实现里还留着 4096 截断，这里会立刻露馅
        List<String> coords = new ArrayList<>();
        for (int i = 0; i < 5000; i++) {
            coords.add(MarkZoneCoords.format(1000 + i, 64, 0));
        }
        int added = store.markCompletedBatch(zone.getId(), coords);
        assertEquals(5000, added);
        assertEquals(5000, store.completedCount(zone.getId()));
        assertEquals(5000, store.totalCompletedCount());
        assertTrue(store.isCompleted(zone.getId(), 5999, 64, 0));
        assertFalse(store.isCompleted(zone.getId(), 999, 64, 0));

        store.scheduleSave();
        store.flush();
        assertTrue(Files.exists(file), "异步写盘后文件应存在");
        assertFalse(Files.exists(dir.resolve("markzones_single.json.tmp")), "原子写不应残留 .tmp");

        MarkZoneStore reloaded = new MarkZoneStore(file);
        assertEquals(1, reloaded.zoneCount());
        assertEquals(5000, reloaded.completedCount(zone.getId()));
        assertTrue(reloaded.isCompleted(zone.getId(), 1000, 64, 0));
        assertTrue(reloaded.isCompleted(zone.getId(), 5999, 64, 0));
        reloaded.close();
        store.close();
    }

    @Test
    void 单机多标记区可新建编辑删除并支持启停重命名改色(@TempDir Path dir) {
        MarkZoneStore store = new MarkZoneStore(dir.resolve("markzones_single.json"));
        MarkZone first = store.createZone(makeBox("甲区", MarkZone.DEFAULT_DIMENSION, 0, 0, 0, 2, 2, 2));
        MarkZone second = store.createZone(makeBox("乙区", "minecraft:the_nether", 10, 20, 30, 12, 22, 32));
        assertNotNull(first.getId());
        assertFalse(first.getId().isBlank());
        assertEquals(2, store.zoneCount());
        assertEquals(2, store.getZones().size());

        assertTrue(store.setZoneEnabled(first.getId(), false));
        assertFalse(store.getZone(first.getId()).isEnabled());
        assertTrue(store.renameZone(first.getId(), "甲区改名"));
        assertEquals("甲区改名", store.getZone(first.getId()).getName());
        assertTrue(store.setZoneColor(first.getId(), 0x00FF00FF));
        assertEquals(0xFFFF00FF, store.getZone(first.getId()).getColor(), "缺 alpha 时应自动补 0xFF");

        MarkZone patch = store.getZone(first.getId());
        patch.setRadius(33);
        patch.setScopeMode(MarkZoneScopeMode.RADIUS);
        patch.setPos1X(5);
        assertTrue(store.updateZone(first.getId(), patch));
        assertEquals(33, store.getZone(first.getId()).getRadius());
        assertEquals(MarkZoneScopeMode.RADIUS, store.getZone(first.getId()).getScopeMode());

        assertTrue(store.deleteZone(second.getId()));
        assertEquals(1, store.zoneCount());
        assertNull(store.getZone(second.getId()));
        assertFalse(store.deleteZone("not-exist"));
        store.close();
    }

    @Test
    void 维度隔离与BOX_RADIUS范围判定() {
        MarkZone box = makeBox("盒子", "minecraft:overworld", 0, 60, 0, 2, 62, 2);
        assertTrue(box.contains(0, 60, 0));
        assertTrue(box.contains(2, 62, 2));
        assertTrue(box.contains(1, 61, 1));
        assertFalse(box.contains(3, 61, 1));
        assertFalse(box.contains(1, 59, 1));

        MarkZone sphere = new MarkZone("球");
        sphere.setDimension("other:dim");
        sphere.setScopeMode(MarkZoneScopeMode.RADIUS);
        sphere.setPos1X(10);
        sphere.setPos1Y(64);
        sphere.setPos1Z(10);
        sphere.setRadius(3);
        assertTrue(sphere.contains(10, 64, 10));
        assertTrue(sphere.contains(13, 64, 10));
        assertFalse(sphere.contains(14, 64, 10));
        assertFalse(sphere.contains(10, 68, 10));

        MarkZoneStore store = new MarkZoneStore(null);
        store.createZone(box);
        store.createZone(sphere);
        assertEquals(1, store.getZonesInDimension("minecraft:overworld").size());
        assertEquals(1, store.getZonesInDimension("other:dim").size());
        store.setZoneEnabled(sphere.getId(), false);
        assertEquals(1, store.getEnabledZonesInDimension("minecraft:overworld").size());
        store.close();
    }

    @Test
    void 已完成坐标markCompleted_markIncomplete_clearCompleted(@TempDir Path dir) {
        MarkZoneStore store = new MarkZoneStore(dir.resolve("markzones_single.json"));
        MarkZone zone = store.createZone(makeBox("区", MarkZone.DEFAULT_DIMENSION, 0, 0, 0, 1, 1, 1));
        assertTrue(store.markCompleted(zone.getId(), 1, 2, 3));
        assertTrue(store.isCompleted(zone.getId(), 1, 2, 3));
        assertTrue(store.markIncomplete(zone.getId(), 1, 2, 3));
        assertFalse(store.isCompleted(zone.getId(), 1, 2, 3));

        store.markCompleted(zone.getId(), 1, 2, 3);
        store.markCompleted(zone.getId(), 4, 5, 6);
        assertEquals(2, store.clearCompleted(zone.getId()));
        assertEquals(0, store.completedCount(zone.getId()));
        assertFalse(store.markCompleted("missing-zone", 0, 0, 0));
        store.close();
    }

    @Test
    void JSON编解码往返保留所有字段并容忍损坏文件(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("markzones_single.json");
        MarkZoneStore store = new MarkZoneStore(file);
        MarkZone zone = makeBox("往返区", "minecraft:overworld", 1, 2, 3, 4, 5, 6);
        zone.setColor(0xFF112233);
        zone.setEnabled(false);
        zone.setRadius(9);
        zone = store.createZone(zone);
        store.markCompleted(zone.getId(), 7, 8, 9);
        store.saveNow();

        String json = Files.readString(file, StandardCharsets.UTF_8);
        assertTrue(json.contains("往返区"));
        assertTrue(json.contains("7,8,9"));

        MarkZoneStore reloaded = new MarkZoneStore(file);
        MarkZone got = reloaded.getZone(zone.getId());
        assertNotNull(got);
        assertEquals("往返区", got.getName());
        assertEquals("minecraft:overworld", got.getDimension());
        assertEquals(MarkZoneScopeMode.BOX, got.getScopeMode());
        assertEquals(1, got.getPos1X());
        assertEquals(6, got.getPos2Z());
        assertEquals(0xFF112233, got.getColor());
        assertFalse(got.isEnabled());
        assertEquals(9, got.getRadius());
        assertEquals(1, reloaded.completedCount(zone.getId()));

        // 损坏文件不能抛异常（按空存储处理）
        Files.writeString(file, "{ not valid json", StandardCharsets.UTF_8);
        MarkZoneStore broken = new MarkZoneStore(file);
        assertEquals(0, broken.zoneCount());
        broken.close();
        reloaded.close();
        store.close();
    }

    @Test
    void 单机与合作是两套独立文件与独立状态(@TempDir Path dir) {
        // 两个文件名固定且必须不同 —— 任何“共享缓存”都可能串房
        assertEquals("markzones_single.json", MarkZoneStore.SINGLE_FILE_NAME);
        assertEquals("markzones_coop_cache.json", MarkZonePaths.COOP_CACHE_FILE_NAME);

        MarkZoneStore single = new MarkZoneStore(dir.resolve(MarkZoneStore.SINGLE_FILE_NAME));
        single.createZone(makeBox("只有单机有", MarkZone.DEFAULT_DIMENSION, 0, 0, 0, 1, 1, 1));
        single.saveNow();

        CoopRoomModels.CoopRoomState coopState = new CoopRoomModels.CoopRoomState();
        coopState.beginRoom("room-x");
        assertTrue(coopState.zones().isEmpty());
        assertTrue(coopState.completed().isEmpty());
        assertEquals(0L, coopState.version());
        assertEquals(1, single.zoneCount());
        assertEquals(1, single.getZonesInDimension(MarkZone.DEFAULT_DIMENSION).size());

        // 另起一个 MarkZoneStore 指向 coop 文件名：它读不到单机文件里的数据
        MarkZoneStore fakeCoopFileStore = new MarkZoneStore(dir.resolve(MarkZonePaths.COOP_CACHE_FILE_NAME));
        assertEquals(0, fakeCoopFileStore.zoneCount());
        single.close();
        fakeCoopFileStore.close();
    }

    @Test
    void 坐标解析格式化与越界容错() {
        assertEquals("1,2,3", MarkZoneCoords.format(1, 2, 3));
        assertEquals(1, MarkZoneCoords.parse(" 1 , 2 ,3 ")[0]);
        assertNull(MarkZoneCoords.parse("1,2"));
        assertNull(MarkZoneCoords.parse("a,b,c"));
        assertNull(MarkZoneCoords.parse(""));
        assertNull(MarkZoneCoords.parse(null));
        assertNull(MarkZoneCoords.parse("99999999,0,0"));
        assertEquals("4,5,6", MarkZoneCoords.normalize("4,5,6"));
        assertEquals(2, MarkZoneCoords.normalizeAll(List.of("1,2,3", "bad", "4,5,6")).size());
    }
}
