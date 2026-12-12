package com.venus.tools.fashion.gui;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * UI 预览器用的 {@code SettingsScreen} 占位替身。
 */
public class SettingsScreen extends Screen {

    public SettingsScreen(Screen parent) {
        super(Component.literal("Fashion Settings"));
    }

    public static Screen createScreen(Screen parent) {
        return new SettingsScreen(parent);
    }
}
