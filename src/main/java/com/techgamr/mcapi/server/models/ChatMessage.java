package com.techgamr.mcapi.server.models;

import com.fasterxml.jackson.databind.JsonNode;
import com.techgamr.mcapi.utils.Utils;
import net.neoforged.neoforge.event.ServerChatEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

public record ChatMessage(
        @Nullable UUID playerUuid,
        @Nullable String playerUsername,
        @NotNull JsonNode message,
        @NotNull String rawMessage,
        boolean isViaApi
) {
    public ChatMessage(@NotNull ServerChatEvent event) {
        this(event.getPlayer().getUUID(), event.getUsername(), Utils.componentToJson(event.getMessage(), event.getPlayer().registryAccess()), event.getRawText(), false);
    }
}
