package com.venus.tools.common.gui;

import com.venus.tools.common.config.CommonSettings;
import com.venus.tools.common.config.KeybindSettings;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class TutorialStepsTest {

    @Test
    void defaultStepsContainTenWellFormedUniqueEntries() {
        List<TutorialSteps.TutorialStep> steps = TutorialSteps.buildSteps(new KeybindSettings());
        assertEquals(10, steps.size());
        assertTrue(steps.get(0).isWelcome());
        assertEquals(TutorialSteps.FocusRegion.FINISH_CARD, steps.get(steps.size() - 1).focusRegion());

        Set<String> seenIds = new HashSet<>();
        for (TutorialSteps.TutorialStep step : steps) {
            assertNotNull(step.id());
            assertFalse(step.id().isBlank());
            assertTrue(seenIds.add(step.id()), "Duplicate tutorial step id: " + step.id());
            assertFalse(step.title().isBlank());
            assertFalse(step.badge().isBlank());
            assertFalse(step.keybindLabel().isBlank());
            assertNotNull(step.lines());
            assertFalse(step.lines().isEmpty());
            assertNotNull(step.focusRegion());
            assertNotNull(step.quickAction());
            if (step.hasQuickAction()) {
                assertFalse(step.actionLabel().isBlank());
            }
        }
        assertTrue(seenIds.contains("technical"));
        assertTrue(seenIds.contains("escape"));
    }

    @Test
    void reflectsCustomizedAndUnboundKeybindsAcrossSteps() {
        KeybindSettings kb = new KeybindSettings();
        kb.setOpenWaypoints("key.keyboard.n");
        kb.setEnderchest("key.keyboard.e");
        kb.setOpenWardrobe("");
        kb.setOpenTechnical("key.keyboard.j");
        kb.setToggleAirPlace("key.keyboard.b");
        kb.setOpenKeymapMemory("key.keyboard.h");

        List<TutorialSteps.TutorialStep> steps = TutorialSteps.buildSteps(kb);

        TutorialSteps.TutorialStep waypoint = findStep(steps, "waypoints");
        TutorialSteps.TutorialStep wardrobe = findStep(steps, "wardrobe");
        TutorialSteps.TutorialStep technical = findStep(steps, "technical");
        TutorialSteps.TutorialStep tabKeymap = findStep(steps, "tab_keymap");

        assertTrue(waypoint.keybindLabel().contains("N"));
        assertTrue(waypoint.keybindLabel().contains("E"));
        assertEquals("未绑定", wardrobe.keybindLabel());
        assertTrue(technical.keybindLabel().contains("J"));
        assertTrue(technical.keybindLabel().contains("B"));
        assertTrue(tabKeymap.keybindLabel().contains("H"));
    }

    @Test
    void keyCapLabelsReflectLiveKeybinds() {
        KeybindSettings kb = new KeybindSettings();
        kb.setOpenSettings("key.keyboard.f8");
        kb.setOpenWaypoints("key.keyboard.n");
        kb.setOpenWardrobe("");

        List<String> caps = TutorialSteps.keyCapLabels(kb);
        assertEquals(5, caps.size());
        assertTrue(caps.get(0).contains("F8"));
        assertEquals("N", caps.get(1));
        assertEquals("K", caps.get(2));
        assertEquals("Tab", caps.get(4));
    }

    @Test
    void commonSettingsTutorialStateLifecycleAndVersionUpgrade() {
        CommonSettings common = new CommonSettings();
        assertTrue(common.shouldShowTutorial());

        common.markTutorialCompleted();
        assertTrue(common.isTutorialCompleted());
        assertEquals(CommonSettings.CURRENT_TUTORIAL_VERSION, common.getTutorialVersion());
        assertEquals(2, CommonSettings.CURRENT_TUTORIAL_VERSION);
        assertFalse(common.shouldShowTutorial());

        // 从旧版教程（v1）升级上来应当再次触发引导
        common.setTutorialVersion(1);
        assertTrue(common.shouldShowTutorial());

        common.setTutorialVersion(0);
        assertTrue(common.shouldShowTutorial());
    }

    private static TutorialSteps.TutorialStep findStep(List<TutorialSteps.TutorialStep> steps, String id) {
        return steps.stream()
                .filter(s -> id.equals(s.id()))
                .findFirst()
                .orElseThrow();
    }
}
