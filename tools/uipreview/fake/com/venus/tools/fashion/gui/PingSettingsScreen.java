package com.venus.tools.fashion.gui;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * UI 预览器用的 {@code PingSettingsScreen} 占位替身。
 */
public class PingSettingsScreen extends Screen {

    public PingSettingsScreen(Screen parent) {
        super(Component.literal("Ping Settings"));
    }
}
