package com.venus.tools.common.gui;

import com.venus.tools.common.config.CommonSettings;
import com.venus.tools.common.config.KeybindSettings;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TutorialStepsTest {

    @Test
    void defaultStepsContainFifteenWellFormedEntries() {
        List<TutorialSteps.TutorialStep> steps = TutorialSteps.buildSteps(new KeybindSettings());
        assertEquals(15, steps.size());
        assertTrue(steps.get(0).isWelcome());
        for (TutorialSteps.TutorialStep step : steps) {
            assertNotNull(step.id());
            assertFalse(step.id().isBlank());
            assertFalse(step.title().isBlank());
            assertFalse(step.badge().isBlank());
            assertFalse(step.keybindLabel().isBlank());
            assertNotNull(step.lines());
            assertFalse(step.lines().isEmpty());
            assertNotNull(step.focusRegion());
        }
    }

    @Test
    void coversAllRequestedV5_13_1Topics() {
        List<TutorialSteps.TutorialStep> steps = TutorialSteps.buildSteps(new KeybindSettings());
        List<String> ids = steps.stream().map(TutorialSteps.TutorialStep::id).toList();
        for (String id : new String[]{"account_bind", "mark_zone", "waypoint_export",
                "color_settings", "settings_sync", "faq", "technical"}) {
            assertTrue(ids.contains(id), "缺少教程步骤: " + id);
        }
        String joined = steps.stream()
                .map(s -> s.title() + " " + String.join(" ", s.lines()) + " " + s.tip())
                .reduce("", (a, b) -> a + "\n" + b);
        for (String keyword : new String[]{"账号绑定", "合作房间", "导出此组", "颜色设置",
                "设置同步", "常见问题", "标记区"}) {
            assertTrue(joined.contains(keyword), "教程未覆盖关键词: " + keyword);
        }
    }

    @Test
    void reflectsCustomizedAndUnboundKeybinds() {
        KeybindSettings kb = new KeybindSettings();
        kb.setOpenWaypoints("key.keyboard.n");
        kb.setOpenWardrobe("");
        kb.setOpenTechnical("key.keyboard.u");
        List<TutorialSteps.TutorialStep> steps = TutorialSteps.buildSteps(kb);

        TutorialSteps.TutorialStep waypoint = steps.stream()
                .filter(s -> "waypoints".equals(s.id())).findFirst().orElseThrow();
        TutorialSteps.TutorialStep wardrobe = steps.stream()
                .filter(s -> "wardrobe".equals(s.id())).findFirst().orElseThrow();
        TutorialSteps.TutorialStep technical = steps.stream()
                .filter(s -> "technical".equals(s.id())).findFirst().orElseThrow();

        assertTrue(waypoint.keybindLabel().contains("N"));
        assertEquals("未绑定", wardrobe.keybindLabel());
        assertTrue(technical.keybindLabel().contains("U"));
    }

    @Test
    void commonSettingsTutorialStateLifecycle() {
        CommonSettings common = new CommonSettings();
        assertTrue(common.shouldShowTutorial());

        common.markTutorialCompleted();
        assertTrue(common.isTutorialCompleted());
        assertEquals(CommonSettings.CURRENT_TUTORIAL_VERSION, common.getTutorialVersion());
        assertFalse(common.shouldShowTutorial());

        common.setTutorialVersion(0);
        assertTrue(common.shouldShowTutorial());
    }
}
