package com.venus.tools.fashion.gui;

import com.venus.tools.fashion.resource.DefaultPackInstaller;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link WardrobeSourcePolicy} 的纯逻辑单测：R4 的核心约束——
 * 未绑定 / 未加载 / 开关关闭都不能再退回「本地全部时装包」。
 */
class WardrobeSourcePolicyTest {

    @Test
    void 已绑定且已加载才是FILTERED() {
        assertEquals(WardrobeSourcePolicy.Source.FILTERED,
                WardrobeSourcePolicy.resolve(true, true, true));
    }

    @Test
    void 已加载但未绑定必须是UNLINKED() {
        assertEquals(WardrobeSourcePolicy.Source.UNLINKED,
                WardrobeSourcePolicy.resolve(true, true, false));
    }

    @Test
    void 未加载优先于未绑定且不能误报未绑定() {
        assertEquals(WardrobeSourcePolicy.Source.NOT_LOADED,
                WardrobeSourcePolicy.resolve(true, false, false));
        assertEquals(WardrobeSourcePolicy.Source.NOT_LOADED,
                WardrobeSourcePolicy.resolve(true, false, true));
    }

    @Test
    void 配置开关关闭时一律DISABLED() {
        assertEquals(WardrobeSourcePolicy.Source.DISABLED,
                WardrobeSourcePolicy.resolve(false, true, true));
        assertEquals(WardrobeSourcePolicy.Source.DISABLED,
                WardrobeSourcePolicy.resolve(false, false, false));
    }

    @Test
    void 任何状态都不允许把本地全部时装包当可选列表() {
        for (WardrobeSourcePolicy.Source source : WardrobeSourcePolicy.Source.values()) {
            assertFalse(WardrobeSourcePolicy.allowsArbitraryLocalPacks(source),
                    "不能退回本地全量: " + source);
        }
    }

    @Test
    void 非FILTERED只允许内置官方演示包() {
        assertTrue(WardrobeSourcePolicy.allowsBundledDemoOnly(WardrobeSourcePolicy.Source.UNLINKED));
        assertTrue(WardrobeSourcePolicy.allowsBundledDemoOnly(WardrobeSourcePolicy.Source.NOT_LOADED));
        assertTrue(WardrobeSourcePolicy.allowsBundledDemoOnly(WardrobeSourcePolicy.Source.DISABLED));
        assertFalse(WardrobeSourcePolicy.allowsBundledDemoOnly(WardrobeSourcePolicy.Source.FILTERED));
    }

    @Test
    void 官方演示包按packId套装判断() {
        assertTrue(DefaultPackInstaller.isBundledPackId("official"));
        assertTrue(DefaultPackInstaller.isBundledPackId(" OFFICIAL "));
        assertFalse(DefaultPackInstaller.isBundledPackId("someone_else"));
        assertFalse(DefaultPackInstaller.isBundledPackId(""));
        assertFalse(DefaultPackInstaller.isBundledPackId(null));
    }
}
