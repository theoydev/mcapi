package com.techgamr.mcapi.chat;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.databind.JsonNode;
import com.techgamr.mcapi.utils.Utils;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.event.ServerChatEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

public record StoredChatMessage(
        @Nullable UUID playerUuid,
        @Nullable String playerUsername,
        @NotNull
        @JsonIgnore
        Component messageComponent,
        JsonNode message,
        @NotNull String rawMessage,
        boolean isViaApi
) {
    public StoredChatMessage(@NotNull ServerChatEvent event) {
        this(event.getPlayer().getUUID(), event.getUsername(), event.getMessage(), Utils.componentToJson(event.getMessage(), event.getPlayer().registryAccess()), event.getRawText(), false);
    }
}
