package com.venus.tools.fashion.ping;

import com.google.gson.Gson;
import com.venus.tools.common.config.PingSettings;
import com.venus.tools.fashion.ping.core.PingData;
import com.venus.tools.fashion.ping.core.PingKind;
import com.venus.tools.fashion.ping.core.PingPreviewState;
import com.venus.tools.fashion.ping.render.MultiBlockResolver;
import com.venus.tools.fashion.ping.render.RedstoneBlockAnalyzer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Phase 2（5.5.0）纯逻辑单元测试：
 * 单玩家屏蔽、长按/短按预览状态机、多方块包围盒合并、红石解析辅助与 BlockPos 标点数据。
 */
class PingPhase2Test {

    @Test
    void pingSettingsShouldMuteUnmuteByUuidAndNameFallback() {
        PingSettings settings = new PingSettings();
        UUID aliceUuid = UUID.randomUUID();

        // 先按纯名字屏蔽，再按 UUID 屏蔽应自动升级覆盖旧 fallback 键
        settings.mutePlayer(null, "Alice");
        assertTrue(settings.isPlayerMuted(aliceUuid, "Alice"));
        assertTrue(settings.isPlayerMuted(null, "alice"));

        settings.mutePlayer(aliceUuid, "Alice");
        assertEquals(1, settings.getMutedPlayers().size());
        assertTrue(settings.isPlayerMuted(aliceUuid, "AliceRenamed"));
        assertTrue(settings.isPlayerMuted(UUID.randomUUID(), "alice"));
        assertFalse(settings.isPlayerMuted(UUID.randomUUID(), "Bob"));

        // 按名字或 UUID 均可解除屏蔽
        assertTrue(settings.unmutePlayer("ALICE"));
        assertFalse(settings.isPlayerMuted(aliceUuid, "Alice"));
        assertFalse(settings.unmutePlayer("NotExists"));

        // 旧版 JSON 缺省 Phase 2 字段时回退默认值
        PingSettings legacy = new Gson().fromJson("{\"enabled\":true}", PingSettings.class);
        legacy.sanitize();
        assertTrue(legacy.isHighlightTargets());
        assertFalse(legacy.isEntityBoxFallback());
        assertTrue(legacy.isSkipDecorativeFoliage());
        assertNotNull(legacy.getMutedPlayers());
    }

    @Test
    void previewStateMachineShouldHandleShortPressLongPressAndCancel() {
        PingPreviewState.StateMachine sm = new PingPreviewState.StateMachine(180L);

        // 1. 两 tick 之间极速点按 -> QUICK_PING
        assertEquals(PingPreviewState.TransitionAction.QUICK_PING,
                sm.update(false, true, false, 1_000L));
        assertEquals(PingPreviewState.Phase.IDLE, sm.phase());

        // 2. 短按（< 180ms 松开）-> QUICK_PING
        assertEquals(PingPreviewState.TransitionAction.NONE,
                sm.update(true, true, false, 2_000L));
        assertEquals(PingPreviewState.Phase.PENDING_PRESS, sm.phase());
        assertEquals(PingPreviewState.TransitionAction.QUICK_PING,
                sm.update(false, false, false, 2_120L));
        assertEquals(PingPreviewState.Phase.IDLE, sm.phase());

        // 3. 长按（>= 180ms）-> ENTER_PREVIEW -> UPDATE_PREVIEW -> CONFIRM_PREVIEW
        assertEquals(PingPreviewState.TransitionAction.NONE,
                sm.update(true, true, false, 3_000L));
        assertEquals(PingPreviewState.TransitionAction.ENTER_PREVIEW,
                sm.update(true, false, false, 3_200L));
        assertEquals(PingPreviewState.Phase.PREVIEWING, sm.phase());
        assertEquals(PingPreviewState.TransitionAction.UPDATE_PREVIEW,
                sm.update(true, false, false, 3_250L));
        assertEquals(PingPreviewState.TransitionAction.CONFIRM_PREVIEW,
                sm.update(false, false, false, 3_400L));
        assertEquals(PingPreviewState.Phase.IDLE, sm.phase());

        // 4. 长按预览中右键/Esc 取消 -> CANCELLED，松开后回到 IDLE 且不发送标点
        assertEquals(PingPreviewState.TransitionAction.NONE,
                sm.update(true, true, false, 4_000L));
        assertEquals(PingPreviewState.TransitionAction.ENTER_PREVIEW,
                sm.update(true, false, false, 4_200L));
        assertEquals(PingPreviewState.TransitionAction.CANCELLED,
                sm.update(true, false, true, 4_250L));
        assertEquals(PingPreviewState.Phase.CANCELLED, sm.phase());
        assertEquals(PingPreviewState.TransitionAction.NONE,
                sm.update(true, false, false, 4_300L));
        assertEquals(PingPreviewState.TransitionAction.NONE,
                sm.update(false, false, false, 4_350L));
        assertEquals(PingPreviewState.Phase.IDLE, sm.phase());
    }

    @Test
    void multiBlockResolverShouldMergeAdjacentChestsBedsAndDoorsWithoutSeam() {
        // 大箱子沿 X 轴邻接合并
        List<AABB> chest = MultiBlockResolver.mergeAlignedBoxes(List.of(
                new AABB(0.0625, 0.0, 0.0625, 1.0, 0.875, 0.9375),
                new AABB(1.0, 0.0, 0.0625, 1.9375, 0.875, 0.9375)
        ));
        assertEquals(1, chest.size());
        assertEquals(0.0625, chest.get(0).minX, 1e-6);
        assertEquals(1.9375, chest.get(0).maxX, 1e-6);

        // 双人床沿 Z 轴邻接合并
        List<AABB> bed = MultiBlockResolver.mergeAlignedBoxes(List.of(
                new AABB(0.0, 0.1875, 0.0, 1.0, 0.5625, 1.0),
                new AABB(0.0, 0.1875, 1.0, 1.0, 0.5625, 2.0)
        ));
        assertEquals(1, bed.size());
        assertEquals(2.0, bed.get(0).maxZ, 1e-6);

        // 门沿 Y 轴上下合并
        List<AABB> door = MultiBlockResolver.mergeAlignedBoxes(List.of(
                new AABB(0.0, 0.0, 0.0, 0.1875, 1.0, 1.0),
                new AABB(0.0, 1.0, 0.0, 0.1875, 2.0, 1.0)
        ));
        assertEquals(1, door.size());
        assertEquals(2.0, door.get(0).maxY, 1e-6);

        // 不相邻包围盒保持独立
        List<AABB> separated = MultiBlockResolver.mergeAlignedBoxes(List.of(
                new AABB(0.0, 0.0, 0.0, 1.0, 1.0, 1.0),
                new AABB(2.0, 0.0, 0.0, 3.0, 1.0, 1.0)
        ));
        assertEquals(2, separated.size());
    }

    @Test
    void redstoneAnalyzerHelpersAndPingBlockPosShouldBehavePredictably() {
        assertEquals(RedstoneBlockAnalyzer.COLOR_ACTIVE, RedstoneBlockAnalyzer.highlightColor(true));
        assertEquals(RedstoneBlockAnalyzer.COLOR_INACTIVE, RedstoneBlockAnalyzer.highlightColor(false));
        assertEquals("北", RedstoneBlockAnalyzer.directionLabel(Direction.NORTH));
        assertEquals("东", RedstoneBlockAnalyzer.directionLabel(Direction.EAST));
        assertEquals("下", RedstoneBlockAnalyzer.directionLabel(Direction.DOWN));

        BlockPos mutable = new BlockPos.MutableBlockPos(12, 65, -8);
        PingData blockPing = PingData.local(
                UUID.randomUUID(), "Steve", "minecraft:overworld",
                12.5, 65.1, -7.5, PingKind.DEFAULT,
                null, null, "", mutable, 1_000L, 20_000L);
        assertFalse(blockPing.hasEntityTarget());
        assertEquals(new BlockPos(12, 65, -8), blockPing.blockPos());
    }
}
