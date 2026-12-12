package com.venus.tools.common.integration;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import com.venus.tools.common.gui.UnifiedConfigScreen;
import net.minecraft.client.gui.screens.Screen;

/**
 * Mod Menu 集成：在 Mod Menu 的模组列表里给 VMTools 一个「配置」按钮，点开进统一设置页。
 *
 * <p><b>为什么单独一个类</b>：Mod Menu 是<b>可选</b>依赖（{@code compileOnly}），
 * 玩家不装也能正常玩。只有装了 Mod Menu 时，它才会按 {@code fabric.mod.json} 的
 * {@code modmenu} entrypoint 加载本类；如果把这个类写进主入口，没装 Mod Menu 的玩家
 * 会直接 {@code NoClassDefFoundError}。
 *
 * <p>同理，{@code fabric.mod.json} 里用 {@code suggests} 声明而不是 {@code depends}。
 *
 * <p><b>合并说明</b>：原 VMTools 完全没有 ModMenu 集成（玩家在模组列表里看不到它的配置入口），
 * 原 VMFashion 的入口直接跳衣柜。5.0 起统一指向 {@link ToolsSettingsScreen} 导航页 ——
 * 因为现在一个 mod 里有五个子系统的设置，直接跳衣柜会让路径点/标点/逃逸的设置"看起来不存在"。
 */
public final class ModMenuIntegration implements ModMenuApi {

    @Override
    public ConfigScreenFactory<?> getModConfigScreenFactory() {
        // Mod Menu 点「配置」时打开仿 malilib 统一设置界面，ESC 后回到 Mod 列表
        return (ConfigScreenFactory<Screen>) UnifiedConfigScreen::createScreen;
    }
}
