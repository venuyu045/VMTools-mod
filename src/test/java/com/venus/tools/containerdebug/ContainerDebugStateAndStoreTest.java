package com.venus.tools.containerdebug;

import com.venus.tools.common.config.KeybindSettings;
import com.venus.tools.common.config.TechnicalSettings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ContainerDebugStateAndStoreTest {

    @Test
    void blockCoordParseAndSelectionBoxGeometry() {
        ContainerDebugState.BlockCoord a = new ContainerDebugState.BlockCoord(10, 64, -5);
        assertEquals("10,64,-5", a.toKey());
        assertEquals(a, ContainerDebugState.BlockCoord.parseKey("10, 64, -5"));
        assertNull(ContainerDebugState.BlockCoord.parseKey("bad"));
        assertNull(ContainerDebugState.BlockCoord.parseKey("1,2"));
        assertNull(ContainerDebugState.BlockCoord.parseKey(null));

        ContainerDebugState.BlockCoord b = new ContainerDebugState.BlockCoord(6, 70, 3);
        ContainerDebugState.SelectionBox box = new ContainerDebugState.SelectionBox(a, b);
        assertTrue(box.isComplete());
        assertEquals(6, box.minX());
        assertEquals(10, box.maxX());
        assertEquals(5, box.sizeX());
        assertEquals(7, box.sizeY());
        assertEquals(9, box.sizeZ());
        assertEquals(5L * 7L * 9L, box.volume());
        assertTrue(box.contains(8, 66, 0));
        assertFalse(box.contains(11, 66, 0));
        assertTrue(box.intersectsChunkSection(0, 64, 0));
        assertFalse(box.intersectsChunkSection(32, 64, 0));
        assertTrue(box.intersectsChunk(0, 0));
        assertFalse(box.intersectsChunk(2, 0));
    }

    @Test
    void completionStateIsIsolatedPerWorldAndDimension() {
        ContainerDebugState state = new ContainerDebugState();
        String spOverworld = ContainerDebugState.makeScopeKey("sp:test", "minecraft:overworld");
        String spNether = ContainerDebugState.makeScopeKey("sp:test", "minecraft:the_nether");
        String mpOverworld = ContainerDebugState.makeScopeKey("mp:play.example.com", "minecraft:overworld");

        assertTrue(state.markCompleted(spOverworld, 1, 2, 3));
        assertFalse(state.markCompleted(spOverworld, 1, 2, 3));
        assertTrue(state.isCompleted(spOverworld, 1, 2, 3));
        assertFalse(state.isCompleted(spNether, 1, 2, 3));
        assertFalse(state.isCompleted(mpOverworld, 1, 2, 3));

        // 切换
        assertFalse(state.toggleCompleted(spOverworld, 1, 2, 3));
        assertFalse(state.isCompleted(spOverworld, 1, 2, 3));
        assertTrue(state.toggleCompleted(spOverworld, 1, 2, 3));
        assertTrue(state.isCompleted(spOverworld, 1, 2, 3));
    }

    @Test
    void chestPartnerPairUpdatesTogether() {
        ContainerDebugState state = new ContainerDebugState();
        String scope = ContainerDebugState.makeScopeKey("sp:w", "minecraft:overworld");
        ContainerDebugState.BlockCoord left = new ContainerDebugState.BlockCoord(10, 64, 10);
        ContainerDebugState.BlockCoord right = new ContainerDebugState.BlockCoord(11, 64, 10);

        assertFalse(state.isAnyCompleted(scope, left, right));
        assertTrue(state.setCompletedWithPartner(scope, left, right, true));
        assertTrue(state.isCompleted(scope, 10, 64, 10));
        assertTrue(state.isCompleted(scope, 11, 64, 10));
        assertTrue(state.isAnyCompleted(scope, left, right));

        assertTrue(state.setCompletedWithPartner(scope, left, right, false));
        assertFalse(state.isAnyCompleted(scope, left, right));
    }

    @Test
    void markAllCompletedAndIncompleteAndClear() {
        ContainerDebugState state = new ContainerDebugState();
        String scope = ContainerDebugState.makeScopeKey("sp:w", "minecraft:overworld");
        List<ContainerDebugState.BlockCoord> coords = List.of(
                new ContainerDebugState.BlockCoord(0, 0, 0),
                new ContainerDebugState.BlockCoord(1, 0, 0),
                new ContainerDebugState.BlockCoord(2, 0, 0)
        );
        assertEquals(3, state.markAllCompleted(scope, coords));
        assertEquals(0, state.markAllCompleted(scope, coords));
        assertEquals(3, state.completedCount(scope));
        assertEquals(3, state.markAllIncomplete(scope, coords));
        assertEquals(0, state.completedCount(scope));

        state.markCompleted(scope, 5, 5, 5);
        assertEquals(1, state.clearCompleted(scope));
        assertEquals(0, state.completedCount(scope));
    }

    @Test
    void capacityLimitEvictsOldestEntries() {
        ContainerDebugState state = new ContainerDebugState();
        String scope = ContainerDebugState.makeScopeKey("sp:cap", "minecraft:overworld");
        for (int i = 0; i < ContainerDebugState.MAX_COMPLETED_PER_DIM + 25; i++) {
            state.markCompleted(scope, i, 64, 0);
        }
        assertEquals(ContainerDebugState.MAX_COMPLETED_PER_DIM, state.completedCount(scope));
        assertFalse(state.isCompleted(scope, 0, 64, 0));
        assertTrue(state.isCompleted(scope, ContainerDebugState.MAX_COMPLETED_PER_DIM + 24, 64, 0));
    }

    @Test
    void sanitizeTargetIdsNormalizesAndDeduplicates() {
        List<String> out = ContainerDebugState.sanitizeTargetIds(
                Arrays.asList("crafter", "minecraft:crafter", " ", null, "hopper"), false);
        assertEquals(List.of("minecraft:crafter", "minecraft:hopper"), out);

        assertEquals(List.of(ContainerDebugState.DEFAULT_TARGET_ID),
                ContainerDebugState.sanitizeTargetIds(List.of(), true));
        assertTrue(ContainerDebugState.sanitizeTargetIds(List.of(), false).isEmpty());
        assertTrue(ContainerDebugState.isPresetId("minecraft:crafter"));
        assertFalse(ContainerDebugState.isPresetId("minecraft:stone"));
    }

    @Test
    void storeRoundTripAndCorruptFileRecovery(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("container_debug.json");
        ContainerDebugState original = new ContainerDebugState();
        String scope = ContainerDebugState.makeScopeKey("sp:machine", "minecraft:overworld");
        original.setScopeMode(scope, ContainerDebugState.ScopeMode.BOX);
        original.setPos1(scope, new ContainerDebugState.BlockCoord(1, 2, 3));
        original.setPos2(scope, new ContainerDebugState.BlockCoord(9, 8, 7));
        original.markCompleted(scope, 4, 5, 6);

        assertTrue(ContainerDebugStore.save(original, file));
        assertTrue(Files.exists(file));

        ContainerDebugState loaded = new ContainerDebugState();
        ContainerDebugStore.loadInto(loaded, file);
        assertEquals(ContainerDebugState.ScopeMode.BOX, loaded.getScopeMode(scope));
        assertEquals(new ContainerDebugState.BlockCoord(1, 2, 3), loaded.getPos1(scope));
        assertEquals(new ContainerDebugState.BlockCoord(9, 8, 7), loaded.getPos2(scope));
        assertTrue(loaded.isCompleted(scope, 4, 5, 6));

        // 损坏文件回退为空状态而不抛异常
        Files.writeString(file, "{not-valid-json");
        ContainerDebugState recovered = new ContainerDebugState();
        ContainerDebugStore.loadInto(recovered, file);
        assertEquals(0, recovered.completedCount(scope));
        assertNotNull(recovered.getSelectionBox(scope));
    }

    @Test
    void technicalAndKeybindSettingsSanitizeContainerDebugFields() {
        TechnicalSettings s = new TechnicalSettings();
        assertFalse(s.isContainerDebugEnabled());
        assertTrue(s.isContainerDebugAutoCompleteOnClose());
        assertEquals(List.of(ContainerDebugState.DEFAULT_TARGET_ID), s.getContainerDebugTargetIds());

        s.setContainerDebugRadius(999);
        assertEquals(TechnicalSettings.MAX_CONTAINER_DEBUG_RADIUS, s.getContainerDebugRadius());
        s.setContainerDebugRadius(1);
        assertEquals(TechnicalSettings.MIN_CONTAINER_DEBUG_RADIUS, s.getContainerDebugRadius());

        s.setContainerDebugIncompleteColorHex("nothex");
        assertEquals(TechnicalSettings.DEFAULT_CONTAINER_DEBUG_INCOMPLETE_COLOR,
                s.getContainerDebugIncompleteColorHex());
        s.setContainerDebugCompletedColorHex("#00ff88");
        assertEquals("#00FF88", s.getContainerDebugCompletedColorHex());
        assertEquals(0x00FF88, s.resolveContainerDebugCompletedRgb());

        s.setContainerDebugFilter(null);
        s.setContainerDebugRenderMode(null);
        s.setContainerDebugTargetIds(List.of("crafter", "minecraft:crafter", "barrel"));
        s.sanitize();
        assertEquals(ContainerDebugState.DisplayFilter.ALL, s.getContainerDebugFilter());
        assertEquals(TechnicalSettings.HighlightRenderMode.FILLED_AND_OUTLINE, s.getContainerDebugRenderMode());
        assertEquals(List.of("minecraft:crafter", "minecraft:barrel"), s.getContainerDebugTargetIds());

        KeybindSettings kb = new KeybindSettings();
        kb.setOpenContainerDebug("key.keyboard.c");
        kb.setToggleContainerDebug("key.keyboard.x");
        kb.setSetContainerDebugPos1("key.keyboard.left_bracket");
        kb.setSetContainerDebugPos2("key.keyboard.right_bracket");
        kb.sanitize();
        assertEquals("key.keyboard.c", kb.getOpenContainerDebug());
        assertEquals("key.keyboard.x", kb.getToggleContainerDebug());
        assertEquals("key.keyboard.left_bracket", kb.getSetContainerDebugPos1());
        assertEquals("key.keyboard.right_bracket", kb.getSetContainerDebugPos2());

        assertTrue(s.isContainerDebugSyncEnabled());
        s.setContainerDebugSyncEnabled(false);
        assertFalse(s.isContainerDebugSyncEnabled());
    }

    @Test
    void floorCameraCoordAndApplyRemoteSnapshotWorkCorrectly() {
        assertEquals(new ContainerDebugState.BlockCoord(-1, 63, 10),
                ContainerDebugState.floorCameraCoord(-0.2, 63.9, 10.0));
        assertNull(ContainerDebugState.floorCameraCoord(Double.NaN, 64.0, 0.0));
        assertNull(ContainerDebugState.floorCameraCoord(0.0, Double.POSITIVE_INFINITY, 0.0));

        ContainerDebugState state = new ContainerDebugState();
        String scope = ContainerDebugState.makeScopeKey("mp:test", "minecraft:overworld");
        state.markCompleted(scope, 99, 99, 99);
        state.applyRemoteSnapshot(
                scope,
                ContainerDebugState.ScopeMode.BOX,
                new ContainerDebugState.BlockCoord(1, 2, 3),
                new ContainerDebugState.BlockCoord(10, 20, 30),
                List.of("2,3,4", "bad", "5,6,7", "2,3,4")
        );
        assertEquals(ContainerDebugState.ScopeMode.BOX, state.getScopeMode(scope));
        assertEquals(new ContainerDebugState.BlockCoord(1, 2, 3), state.getPos1(scope));
        assertEquals(new ContainerDebugState.BlockCoord(10, 20, 30), state.getPos2(scope));
        assertFalse(state.isCompleted(scope, 99, 99, 99));
        assertTrue(state.isCompleted(scope, 2, 3, 4));
        assertTrue(state.isCompleted(scope, 5, 6, 7));
        assertEquals(2, state.completedCount(scope));
    }
}
