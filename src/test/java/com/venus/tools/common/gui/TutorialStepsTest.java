package com.venus.tools.common.gui;

import com.venus.tools.common.config.CommonSettings;
import com.venus.tools.common.config.KeybindSettings;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TutorialStepsTest {

    @Test
    void defaultStepsContainEightWellFormedEntries() {
        List<TutorialSteps.TutorialStep> steps = TutorialSteps.buildSteps(new KeybindSettings());
        assertEquals(8, steps.size());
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
    void reflectsCustomizedAndUnboundKeybinds() {
        KeybindSettings kb = new KeybindSettings();
        kb.setOpenWaypoints("key.keyboard.n");
        kb.setOpenWardrobe("");
        List<TutorialSteps.TutorialStep> steps = TutorialSteps.buildSteps(kb);

        TutorialSteps.TutorialStep waypoint = steps.stream()
                .filter(s -> "waypoints".equals(s.id())).findFirst().orElseThrow();
        TutorialSteps.TutorialStep wardrobe = steps.stream()
                .filter(s -> "wardrobe".equals(s.id())).findFirst().orElseThrow();

        assertTrue(waypoint.keybindLabel().contains("N"));
        assertEquals("未绑定", wardrobe.keybindLabel());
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
