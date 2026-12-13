package com.techgamr.mcapi.server.models;

import net.neoforged.neoforge.event.ServerChatEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

public record ChatMessage(
        @Nullable UUID playerUuid,
        @Nullable String playerUsername,
        @NotNull String rawMessage,
        boolean isViaApi
) {
    public ChatMessage(@NotNull ServerChatEvent event) {
        this(event.getPlayer().getUUID(), event.getUsername(), event.getRawText(), false);
    }
}
