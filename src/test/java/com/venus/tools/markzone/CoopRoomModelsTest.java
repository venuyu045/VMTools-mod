package com.venus.tools.markzone;

import com.google.gson.Gson;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link CoopRoomModels} / {@link MarkZone} 的 JSON 编解码与模型转换单测。
 */
class CoopRoomModelsTest {

    private static final Gson GSON = new Gson();

    @Test
    void 房间列表与成员JSON能正确反序列化() {
        String json = "{\"rooms\":[{\"roomId\":\"abc123\",\"name\":\"测试房\",\"role\":\"owner\","
                + "\"ownerUserId\":\"user-1\",\"memberCount\":3,\"progressVersion\":7,"
                + "\"createdAt\":\"2026-01-01T00:00:00\",\"updatedAt\":\"2026-01-02T00:00:00\"}]}";
        CoopRoomModels.CoopRoomList list = GSON.fromJson(json, CoopRoomModels.CoopRoomList.class);
        assertNotNull(list);
        assertEquals(1, list.getRooms().size());
        CoopRoomModels.CoopRoomSummary summary = list.getRooms().get(0);
        assertEquals("abc123", summary.getRoomId());
        assertEquals("测试房", summary.getName());
        assertTrue(summary.isOwner());
        assertEquals("user-1", summary.getOwnerUserId());
        assertEquals(3, summary.getMemberCount());
        assertEquals(7L, summary.getProgressVersion());

        String members = "{\"members\":[{\"userId\":\"u1\",\"role\":\"owner\",\"joinedAt\":\"t\"},"
                + "{\"userId\":\"u2\",\"role\":\"member\"}]}";
        CoopRoomModels.CoopRoomMembers parsed = GSON.fromJson(members, CoopRoomModels.CoopRoomMembers.class);
        assertEquals(2, parsed.getMembers().size());
        assertEquals("owner", parsed.getMembers().get(0).getRole());
    }

    @Test
    void CoopZone能转换为可渲染的MarkZone() {
        String json = "{\"id\":\"z1\",\"roomId\":\"r1\",\"dimension\":\"minecraft:the_nether\","
                + "\"ownerUserId\":\"u1\",\"name\":\"矿洞区\",\"scopeMode\":\"RADIUS\","
                + "\"pos1\":\"10,20,30\",\"pos2\":null,\"radius\":8}";
        CoopRoomModels.CoopZone zone = GSON.fromJson(json, CoopRoomModels.CoopZone.class);
        assertEquals(MarkZoneScopeMode.RADIUS, zone.scopeModeEnum());
        assertEquals(8, zone.getRadius());

        MarkZone converted = zone.toMarkZone();
        assertEquals("z1", converted.getId());
        assertEquals("r1", converted.getRoomId());
        assertEquals("u1", converted.getOwnerUserId());
        assertEquals("minecraft:the_nether", converted.getDimension());
        assertEquals(MarkZoneScopeMode.RADIUS, converted.getScopeMode());
        assertEquals(10, converted.getPos1X());
        assertEquals(20, converted.getPos1Y());
        assertEquals(30, converted.getPos1Z());
        assertEquals(8, converted.getRadius());
        assertTrue(converted.isEnabled());
        assertEquals(CoopRoomModels.colorForOwner("u1"), converted.getColor());
    }

    @Test
    void 已完成List与OpsResult的JSON字段对齐后端() {
        String completed = "{\"roomId\":\"r1\",\"version\":12,\"changed\":true,\"count\":1,"
                + "\"entries\":[{\"zoneId\":\"z1\",\"dimension\":\"minecraft:overworld\","
                + "\"x\":1,\"y\":64,\"z\":3,\"completedBy\":\"u1\",\"updatedAt\":\"t\"}]}";
        CoopRoomModels.CoopCompletedList list = GSON.fromJson(completed, CoopRoomModels.CoopCompletedList.class);
        assertEquals("r1", list.getRoomId());
        assertEquals(12L, list.getVersion());
        assertTrue(list.isChanged());
        assertEquals(1, list.getEntries().size());
        assertEquals(1, list.getEntries().get(0).getX());
        assertEquals("1,64,3", list.getEntries().get(0).coordKey());

        CoopRoomModels.CoopCompletedOpsResult r = GSON.fromJson(
                "{\"roomId\":\"r1\",\"version\":13,\"changed\":true,\"applied\":2,\"count\":5}",
                CoopRoomModels.CoopCompletedOpsResult.class);
        assertEquals(13L, r.getVersion());
        assertEquals(2, r.getApplied());
        assertEquals(5, r.getCount());

        CoopRoomModels.CoopCompletedOp mark = CoopRoomModels.CoopCompletedOp.markCompleted("z1", List.of("1,2,3"));
        assertEquals("mark_completed", mark.getOp());
        assertEquals("z1", mark.getZoneId());
        CoopRoomModels.CoopCompletedOp clear = CoopRoomModels.CoopCompletedOp.clear("z1");
        assertEquals("clear", clear.getOp());
    }

    @Test
    void 范围模式枚举解析与循环() {
        assertEquals(MarkZoneScopeMode.RADIUS, MarkZoneScopeMode.fromString("radius"));
        assertEquals(MarkZoneScopeMode.BOX, MarkZoneScopeMode.fromString("BOX"));
        assertEquals(MarkZoneScopeMode.BOX, MarkZoneScopeMode.fromString("??"));
        assertEquals(MarkZoneScopeMode.RADIUS, MarkZoneScopeMode.BOX.next());
        assertEquals("RADIUS", MarkZoneScopeMode.RADIUS.apiValue());
        assertNotNull(MarkZoneScopeMode.RADIUS.displayName());
    }

    @Test
    void MarkZone_copy与setPos串() {
        MarkZone zone = new MarkZone("测试");
        assertTrue(zone.setPos1("1,2,3"));
        assertTrue(zone.setPos2("4,5,6"));
        zone.setScopeMode(MarkZoneScopeMode.BOX);
        assertTrue(zone.contains(4, 5, 6));
        MarkZone copy = zone.copy();
        copy.setName("改名");
        assertEquals("测试", zone.getName(), "copy 必须深拷贝互不影响");
        assertEquals("1,2,3", copy.pos1String());
        assertEquals("4,5,6", copy.pos2String());
    }
}
