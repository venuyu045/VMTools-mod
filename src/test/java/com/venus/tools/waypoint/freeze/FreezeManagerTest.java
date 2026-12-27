package com.venus.tools.waypoint.freeze;

import com.venus.tools.common.config.WaypointSettings;
import com.venus.tools.waypoint.TeleportService;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class FreezeManagerTest {

    @Test
    void shouldFreezeCommandCoversImmediateTeleportCommands() {
        assertTrue(TeleportService.shouldFreezeCommand("res tp main"));
        assertTrue(TeleportService.shouldFreezeCommand("res tpconfirm"));
        assertTrue(TeleportService.shouldFreezeCommand("residence tp base"));
        assertTrue(TeleportService.shouldFreezeCommand("home"));
        assertTrue(TeleportService.shouldFreezeCommand("home farm"));
        assertTrue(TeleportService.shouldFreezeCommand("back"));
        assertTrue(TeleportService.shouldFreezeCommand("warp spawn"));
        assertTrue(TeleportService.shouldFreezeCommand("spawn"));

        // tpa 需等对方接受，不应冻结发送者
        assertFalse(TeleportService.shouldFreezeCommand("tpa Steve"));
        assertFalse(TeleportService.shouldFreezeCommand("enderchest"));
        assertFalse(TeleportService.shouldFreezeCommand(""));
    }

    @Test
    void shouldReleaseOnTeleportRequiresMeaningfulDisplacementWhenAnchored() {
        assertTrue(FreezeManager.shouldReleaseOnTeleport(false, 0, 0, 0, 0, 0, 0));
        assertFalse(FreezeManager.shouldReleaseOnTeleport(true, 10, 64, 10, 10.5, 64, 10.5));
        assertTrue(FreezeManager.shouldReleaseOnTeleport(true, 10, 64, 10, 15, 64, 10));
    }

    @Test
    void extendAtLeastKeepsFreezeAlivePastConfirmDelay() {
        FreezeManager mgr = FreezeManager.getInstance();
        mgr.deactivate();
        mgr.activate(3000L);
        mgr.extendAtLeast(4500L);
        long remaining = mgr.getRemainingTime();
        assertTrue(remaining >= 4300L, "预期剩余时长 >= 4300ms，实际=" + remaining);

        // 较短的 activate 不应把更长的冻结窗口缩短
        mgr.activate(2000L);
        assertTrue(mgr.getRemainingTime() >= 4200L);
        mgr.deactivate();
        assertFalse(mgr.isFrozen());
    }

    @Test
    void waypointSettingsClampsFreezeDurationMs() {
        WaypointSettings wp = new WaypointSettings();
        assertEquals(4000, wp.getFreezeDurationMs());
        wp.setFreezeDurationMs(100);
        assertEquals(2000, wp.getFreezeDurationMs());
        wp.setFreezeDurationMs(99999);
        assertEquals(10000, wp.getFreezeDurationMs());
    }
}
