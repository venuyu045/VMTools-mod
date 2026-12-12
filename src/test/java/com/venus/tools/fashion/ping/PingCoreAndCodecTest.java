package com.venus.tools.fashion.ping;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.venus.tools.common.config.PingSettings;
import com.venus.tools.fashion.ping.core.PingData;
import com.venus.tools.fashion.ping.core.PingKind;
import com.venus.tools.fashion.ping.core.PingRaycast;
import com.venus.tools.fashion.ping.core.PingStore;
import com.venus.tools.fashion.ping.net.PingCodec;
import com.venus.tools.fashion.ping.render.EntityIconResolver;
import com.venus.tools.fashion.ping.render.WorldProjector;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 标点数据模型、编解码、仓库实体去重与配置兼容性单元测试。
 */
class PingCoreAndCodecTest {

    @Test
    void pingDataShouldTrackEntityFlagAndAge() {
        UUID player = UUID.randomUUID();
        UUID entity = UUID.randomUUID();

        PingData entityPing = PingData.local(player, "Alice", "minecraft:overworld",
                10.0, 65.0, -4.0, PingKind.DANGER,
                entity, "苦力怕", "minecraft:creeper", 1_000L, 20_000L);
        assertTrue(entityPing.hasEntityTarget());
        assertEquals("minecraft:creeper", entityPing.targetType());
        assertEquals(250L, entityPing.ageMs(1_250L));
        assertEquals(1.0f, entityPing.fadeAlpha(15_000L, 3_000L), 1e-4f);
        assertEquals(0.5f, entityPing.fadeAlpha(19_500L, 3_000L), 1e-4f);

        PingData blockPing = PingData.local(player, "Alice", "minecraft:overworld",
                1.0, 64.0, 2.0, PingKind.DEFAULT, null, null, 1_000L, 20_000L);
        assertFalse(blockPing.hasEntityTarget());
        assertEquals("", blockPing.targetType());
    }

    @Test
    void pingCodecShouldEncodeTargetTypeAndDecodeGracefully() {
        UUID entity = UUID.randomUUID();
        String longName = "A".repeat(80);
        JsonObject encoded = PingCodec.encodeSend(
                "minecraft:overworld", 12.5, 70.0, -8.25,
                PingKind.DANGER, entity, longName, "minecraft:creeper", 123456L);

        assertEquals("minecraft:creeper", encoded.get("targetType").getAsString());
        assertEquals(64, encoded.get("targetName").getAsString().length());

        // 模拟旧版服务端返回（不含 targetType 字段）
        JsonObject serverObj = new JsonObject();
        serverObj.addProperty("id", "srv-1");
        serverObj.addProperty("seq", 9L);
        serverObj.addProperty("dimension", "minecraft:overworld");
        serverObj.addProperty("x", 12.5);
        serverObj.addProperty("y", 70.0);
        serverObj.addProperty("z", -8.25);
        serverObj.addProperty("kind", "danger");
        serverObj.addProperty("targetUuid", entity.toString());
        serverObj.addProperty("targetName", "苦力怕");
        serverObj.addProperty("serverTime", 1000L);
        serverObj.addProperty("expiresAt", 21000L);

        PingData decoded = PingCodec.decodePing(serverObj);
        assertNotNull(decoded);
        assertEquals("苦力怕", decoded.targetName());
        assertEquals("", decoded.targetType());
        assertEquals(PingKind.DANGER, decoded.kind());
        assertTrue(decoded.hasEntityTarget());

        // 坐标 NaN 必须被拒绝
        serverObj.addProperty("x", Double.NaN);
        assertNull(PingCodec.decodePing(serverObj));
    }

    @Test
    void pingStoreShouldDeduplicateOwnTargetEntityOnly() {
        PingStore store = new PingStore();
        UUID self = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        UUID creeper = UUID.randomUUID();
        UUID skeleton = UUID.randomUUID();

        PingData selfOld = new PingData("p1", 1L, self, "Me", "minecraft:overworld",
                0, 64, 0, PingKind.DANGER, creeper, "苦力怕", "minecraft:creeper", 1000L, 50000L, false);
        PingData otherSameTarget = new PingData("p2", 2L, other, "Bob", "minecraft:overworld",
                0, 64, 0, PingKind.DANGER, creeper, "苦力怕", "minecraft:creeper", 1000L, 50000L, false);
        PingData selfOtherTarget = new PingData("p3", 3L, self, "Me", "minecraft:overworld",
                5, 64, 5, PingKind.DANGER, skeleton, "骷髅", "minecraft:skeleton", 1000L, 50000L, false);

        store.put(selfOld);
        store.put(otherSameTarget);
        store.put(selfOtherTarget);
        assertEquals(3, store.size());

        store.removeByTarget(self, creeper);
        assertEquals(2, store.size());
        var remainingIds = store.snapshot(2000L).stream().map(PingData::id).toList();
        assertFalse(remainingIds.contains("p1"));
        assertTrue(remainingIds.contains("p2"));
        assertTrue(remainingIds.contains("p3"));
    }

    @Test
    void pingSettingsShouldPreserveDefaultsAndClampScale() {
        // 旧版 JSON 缺省新增字段时必须回退为默认值
        PingSettings legacy = new Gson().fromJson("{\"enabled\":true}", PingSettings.class);
        legacy.sanitize();
        assertTrue(legacy.isShowEntityIcons());
        assertTrue(legacy.isTrackEntities());
        assertEquals(100, legacy.getMarkerScalePercent());

        legacy.setMarkerScalePercent(999);
        assertEquals(160, legacy.getMarkerScalePercent());
        legacy.setMarkerScalePercent(10);
        assertEquals(60, legacy.getMarkerScalePercent());
    }

    @Test
    void pingRaycastPickDistanceShouldRespectMinimumAndLargerUserSetting() {
        PingSettings settings = new PingSettings();
        settings.setMaxIconDistance(32);
        assertEquals(PingRaycast.MIN_PICK_DISTANCE, PingRaycast.resolvePickDistance(settings), 1e-6);

        settings.setMaxIconDistance(512);
        assertEquals(512.0d, PingRaycast.resolvePickDistance(settings), 1e-6);
        assertEquals(PingRaycast.MIN_PICK_DISTANCE, PingRaycast.resolvePickDistance(null), 1e-6);
    }

    @Test
    void entityIconResolverInvalidateCachesShouldNotTouchUnboundItemComponents() {
        // 首次资源重载早于 Item DataComponents 绑定；类初始化与缓存清空绝不能构造 ItemStack
        EntityIconResolver.invalidateCaches();
    }

    @Test
    void worldProjectorShouldPreserveContinuousDirectionAcrossNinetyDegreePlane() {
        WorldProjector projector = new WorldProjector();
        // 单位视图矩阵（相机朝向 -Z），标准 90° FOV 透视矩阵（16:9 近似）
        float[] identityView = {
                1f, 0f, 0f, 0f,
                0f, 1f, 0f, 0f,
                0f, 0f, 1f, 0f,
                0f, 0f, 0f, 1f
        };
        float[] perspectiveProj = {
                0.5625f, 0f, 0f, 0f,
                0f, 1f, 0f, 0f,
                0f, 0f, -1.0001f, -1f,
                0f, 0f, -0.1f, 0f
        };
        projector.setView(identityView, perspectiveProj, 0d, 0d, 0d, 1920, 1080);

        // 1. 正好落在相机 90° 侧平面（z = 0 => pw = 0）：仍应产出有效投影方向供边缘箭头连续过渡
        WorldProjector.Projected side = projector.project(10d, 2d, 0d);
        assertTrue(side.projected);
        assertTrue(side.behindCamera);
        assertTrue(side.edgeDirectionX(1920) > 0f);
        assertTrue(side.edgeDirectionY(1080) < 0f);

        // 2. 极小 pw（z = -1e-7 => 屏幕坐标触发 MAX_SCREEN_COORD 钳制）时，边缘方向比例仍不应扭曲成 45°
        WorldProjector.Projected nearPlane = projector.project(10d, 2d, -1.0e-7d);
        assertTrue(nearPlane.projected);
        float dirX = nearPlane.edgeDirectionX(1920);
        float dirY = nearPlane.edgeDirectionY(1080);
        float expectedRatio = (10f * 0.5625f * 1920f) / (-2f * 1.0f * 1080f);
        assertEquals(expectedRatio, dirX / dirY, 1e-3f);

        // 3. 转到相机背后（z = +5）后方向仍然连续指向右上方
        WorldProjector.Projected behind = projector.project(10d, 2d, 5d);
        assertTrue(behind.projected);
        assertTrue(behind.behindCamera);
        assertTrue(behind.edgeDirectionX(1920) > 0f);
        assertTrue(behind.edgeDirectionY(1080) < 0f);

        // 4. 与相机原点完全重合时安全退化为无效投影且无 NaN
        WorldProjector.Projected degenerate = projector.project(0d, 0d, 0d);
        assertFalse(degenerate.projected);
        assertFalse(Float.isNaN(degenerate.x));
        assertFalse(Float.isNaN(degenerate.y));
    }

    @Test
    void pingStoreShouldIncrementVersionAndReuseCachedSortedSnapshot() {
        PingStore store = new PingStore();
        assertEquals(0L, store.version());

        UUID alice = UUID.randomUUID();
        PingData p1 = new PingData("id-1", 1L, alice, "Alice", "minecraft:overworld",
                1.0, 64.0, 1.0, PingKind.DEFAULT, null, null, "", 1_000L, 10_000L, false);
        PingData p2 = new PingData("id-2", 2L, alice, "Alice", "minecraft:overworld",
                2.0, 64.0, 2.0, PingKind.DANGER, null, null, "", 2_000L, 20_000L, false);

        store.put(p1);
        long v1 = store.version();
        assertTrue(v1 > 0L);

        // 版本与维度不变且未到最近过期时间时，直接复用同一个缓存快照引用
        var snapA = store.snapshot("minecraft:overworld", 5_000L);
        var snapB = store.snapshot("minecraft:overworld", 6_000L);
        assertSame(snapA, snapB);
        assertEquals(1, snapA.size());

        // 插入新标点后版本递增，快照刷新
        store.put(p2);
        assertTrue(store.version() > v1);
        var snapC = store.snapshot("minecraft:overworld", 6_500L);
        assertNotSame(snapB, snapC);
        assertEquals(2, snapC.size());

        // 跨越 p1 的过期时间 10_000L 时自动剔除过期标点并刷新缓存
        var snapExpired = store.snapshot("minecraft:overworld", 10_500L);
        assertEquals(1, snapExpired.size());
        assertEquals("id-2", snapExpired.get(0).id());
    }
}
