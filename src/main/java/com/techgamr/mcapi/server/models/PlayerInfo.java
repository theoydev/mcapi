package com.techgamr.mcapi.server.models;

import com.mojang.authlib.GameProfile;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.NotNull;

import java.util.UUID;

/**
 * Info about a Minecraft player.
 *
 * @param uuid The player's UUID.
 * @param name The player's username.
 */
public record PlayerInfo(
        UUID uuid,
        String name
) {
    public PlayerInfo(@NotNull GameProfile profile) {
        this(profile.getId(), profile.getName());
    }

    public PlayerInfo(@NotNull ServerPlayer player) {
        this(player.getUUID(), player.getName().getString());
    }
}
