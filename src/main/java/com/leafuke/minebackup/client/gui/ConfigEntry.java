package com.leafuke.minebackup.client.gui;

import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import com.mojang.blaze3d.platform.InputConstants;

public final class ConfigEntry {
    private static ClientPacketListener requestedConnection;

    private ConfigEntry() {}

    public static void register() {
        KeyMapping open = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "minebackup.config.key", InputConstants.UNKNOWN.getValue(), KeyMapping.CATEGORY_MISC));
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registry) ->
                dispatcher.register(ClientCommandManager.literal("mbconfig").executes(context -> {
                    Minecraft client = context.getSource().getClient();
                    // Chat closes after dispatch. Open only after that screen has gone away.
                    requestedConnection = client.getConnection();
                    return 1;
                })));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            var connection = requestedConnection;
            requestedConnection = null;
            if (connection != null && connection == client.getConnection()) openInWorld(client);
            while (open.consumeClick()) openInWorld(client);
        });
    }

    private static void openInWorld(Minecraft client) {
        if (client.player != null && client.level != null && client.screen == null) {
            client.setScreen(new MineBackupConfigScreen(null));
        }
    }
}
