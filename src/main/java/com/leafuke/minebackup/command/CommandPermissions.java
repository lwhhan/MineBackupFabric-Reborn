package com.leafuke.minebackup.command;

import net.minecraft.server.MinecraftServer;
import net.minecraft.commands.CommandSourceStack;
import com.mojang.authlib.GameProfile;
import net.minecraft.server.level.ServerPlayer;

public final class CommandPermissions {
    private static final int REQUIRED_OP_LEVEL = 2;

    private CommandPermissions() {
    }

    public static boolean canUse(CommandSourceStack source, CommandCapability capability) {
        MinecraftServer server = source.getServer();
        if (server == null) {
            return false;
        }
        if (server.isDedicatedServer()) {
            return source.hasPermission(REQUIRED_OP_LEVEL);
        }
        return canUsePlayer(server, source.getPlayer());
    }

    public static boolean canUsePlayer(MinecraftServer server, ServerPlayer player) {
        if (player == null) {
            return false;
        }
        if (server.isDedicatedServer()) {
            return server.getProfilePermissions(player.getGameProfile()) >= REQUIRED_OP_LEVEL;
        }
        GameProfile owner = server.getSingleplayerProfile();
        return owner != null && owner.getId().equals(player.getGameProfile().getId());
    }

    static boolean canUseCurrent(CommandSourceStack source, CommandCapability capability) {
        ServerPlayer player = source.getPlayer();
        return player == null ? canUse(source, capability) : canUsePlayer(source.getServer(), player);
    }

    public static boolean hasAnyAccess(CommandSourceStack source) {
        for (CommandCapability capability : CommandCapability.values()) {
            if (canUse(source, capability)) {
                return true;
            }
        }
        return false;
    }
}
