package com.venus.tools.common.config;

import com.venus.tools.fashion.ping.core.PingKind;
import com.venus.tools.waypoint.WaypointColor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** R11 颜色配置缓存 / 缺省回退 / 子类 override 单测（v5.13.1 默认值版）。 */
class ColorSettingsTest {

    /** 每个用例后（无论断言成功与否）把 static volatile 缓存刷回默认，避免污染其它单测。 */
    @AfterEach
    void resetStaticCaches() {
        new ColorSettings().refreshCache();
    }

    @Test
    void defaults_equal_v5_13_1_hardcoded_values() {
        new ColorSettings().refreshCache();
        assertEquals(0xFFF4F6FA, ColorSettings.pingMarkerText());
        assertEquals(0x8C0D1017, ColorSettings.pingMarkerBackdrop());
        assertEquals(0xFFB8C0CC, ColorSettings.pingMarkerName());
        assertEquals(0xDC131720, ColorSettings.pingMarkerBadgeBg());
        assertEquals(0xFFFFFFFF, ColorSettings.pingMarkerCore());
        assertEquals(0xFF9BA5B4, ColorSettings.pingMarkerMuted());
        assertEquals(0xB80D1017, ColorSettings.pingMarkerPreviewBackdrop());
        assertEquals(0xFF8C96A6, ColorSettings.pingMarkerPreviewHint());
        assertEquals(0xFFF4F6FA, ColorSettings.pingEdgeText());
        assertEquals(0x800D1017, ColorSettings.pingEdgeBackdrop());
        assertEquals(0x66000000, ColorSettings.pingStatusBackdrop());
        assertEquals(0xFFFFD24D, ColorSettings.pingStatusPending());
        assertEquals(0xFFFF8A65, ColorSettings.pingStatusWarning());
        assertEquals(0xFFBBBBBB, ColorSettings.pingStatusMuted());
        assertEquals(0xFFFF4A3D, ColorSettings.redstoneActive());
        assertEquals(0xFFD97724, ColorSettings.redstoneInactive());
        assertEquals(PingKind.DEFAULT.color(), ColorSettings.pingKindColor(PingKind.DEFAULT));
        assertEquals(0xFF000000 | WaypointColor.RED.getColorValue(), ColorSettings.waypointColor(WaypointColor.RED));
        // 未设置 worldHighlight 覆盖时 = 跟随传入的类型色（原行为）
        assertEquals(0xFF123456, ColorSettings.worldHighlightLine(0xFF123456));
        assertEquals(0xFF123456, ColorSettings.worldHighlightFill(0xFF123456));
    }

    @Test
    void override_updates_volatile_cache_immediately() {
        ColorSettings settings = new ColorSettings();
        settings.refreshCache();
        settings.getPing().marker.text = "#00FF00";
        settings.refreshCache();
        assertEquals(0xFF00FF00, ColorSettings.pingMarkerText());

        settings.getPing().marker.text = "not-a-color";
        settings.refreshCache();
        assertEquals(0xFFF4F6FA, ColorSettings.pingMarkerText(), "非法值应回退默认色");
    }

    @Test
    void pingKind_specific_override_and_global_fallback() {
        ColorSettings settings = new ColorSettings();
        settings.refreshCache();
        settings.getPing().kind.danger = "#010203";
        settings.refreshCache();
        assertEquals(0xFF010203, ColorSettings.pingKindColor(PingKind.DANGER));
        assertEquals(PingKind.DEFAULT.color(), ColorSettings.pingKindColor(PingKind.DEFAULT));

        settings.getPing().defaultColor = "#112233";
        settings.refreshCache();
        assertEquals(0xFF112233, ColorSettings.pingKindColor(PingKind.DEFAULT), "未单独设置的子类应吃总色回退");
        assertEquals(0xFF010203, ColorSettings.pingKindColor(PingKind.DANGER), "子类改色优先于总色");

        settings.getPing().kind.danger = null;
        settings.refreshCache();
        assertEquals(0xFF112233, ColorSettings.pingKindColor(PingKind.DANGER));
    }

    @Test
    void waypoint_color_override_and_reset_all() {
        ColorSettings settings = new ColorSettings();
        settings.refreshCache();
        settings.getWaypoint().red = "#00000000";
        settings.refreshCache();
        assertEquals(0x00000000, ColorSettings.waypointColor(WaypointColor.RED));

        settings.resetAllOverrides();
        assertEquals(0xFF000000 | WaypointColor.RED.getColorValue(), ColorSettings.waypointColor(WaypointColor.RED));
        assertEquals(0xFFF4F6FA, ColorSettings.pingMarkerText());
    }

    @Test
    void worldHighlight_and_redstone_overrides() {
        ColorSettings settings = new ColorSettings();
        settings.refreshCache();
        settings.getWorldHighlight().line = "#112233";
        settings.getWorldHighlight().fill = "#44AABBCC";
        settings.getRedstone().active = "#FF0000";
        settings.refreshCache();
        assertEquals(0xFF112233, ColorSettings.worldHighlightLine(0xFF000000));
        assertEquals(0x44AABBCC, ColorSettings.worldHighlightFill(0xFFFFFFFF));
        assertEquals(0xFFFF0000, ColorSettings.redstoneColor(true));
        assertEquals(0xFFD97724, ColorSettings.redstoneColor(false));

        settings.resetAllOverrides();
        assertEquals(0xFF000000, ColorSettings.worldHighlightLine(0xFF000000));
    }

    @Test
    void sync_keys_cover_all_v5_13_1_color_modules() {
        assertEquals(36, ColorSettings.SYNC_KEYS.size());
        assertTrue(ColorSettings.SYNC_KEYS.contains("colors.ping.marker.text"));
        assertTrue(ColorSettings.SYNC_KEYS.contains("colors.worldHighlight.line"));
        assertTrue(ColorSettings.SYNC_KEYS.contains("colors.worldHighlight.fill"));
        assertTrue(ColorSettings.SYNC_KEYS.contains("technical.droppedItemColorHex"));
        assertTrue(ColorSettings.SYNC_KEYS.contains("technical.boatColorHex"));
        assertTrue(ColorSettings.SYNC_KEYS.contains("technical.minecartColorHex"));
        // v5.13.1 没有 PingWheelScreen：不该编造 wheel 死键
        assertFalse(ColorSettings.SYNC_KEYS.stream().anyMatch(k -> k.contains(".wheel.")));
    }
}
