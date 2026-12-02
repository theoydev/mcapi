package com.techgamr.mcapi.server.models;

import org.jetbrains.annotations.NotNull;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Info response type.
 *
 * @param callingPlayer PlayerInfo for the player who is calling and authenticated.
 * @param motd The server's MOTD.
 * @param mods The mods installed on the server.
 * @param onlinePlayers A list of PlayerInfo for all the players online currently.
 * @param onlinePlayerCount Count of online players.
 * @param maxPlayerCount Maximum amount of players allowed online at once.
 */
public record InfoResponse(
        @Nullable PlayerInfo callingPlayer,
        @NotNull String motd,
        @NotNull List<ModInfo> mods,
        @NotNull List<PlayerInfo> onlinePlayers,
        int onlinePlayerCount,
        int maxPlayerCount
) {}
