package com.techgamr.mcapi.utils;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import org.slf4j.Logger;

import java.util.Base64;
import java.util.UUID;

public class Utils {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    public static final UUID NULL_UUID = new UUID(0L, 0L);
    public static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    public static String btoa(byte[] data) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(data);
    }

    public static byte[] atob(String data) {
        return Base64.getUrlDecoder().decode(data);
    }

    public static JsonNode nbtToJson(CompoundTag tag) {
        try {
            return OBJECT_MAPPER
                    .readTree(
                            CompoundTag.CODEC
                                    .encodeStart(JsonOps.INSTANCE, tag)
                                    .getOrThrow()
                                    .toString()
                    );
        } catch (Exception e) {
            LOGGER.error("Error serialising NBT", e);
            throw new RuntimeException(e);
        }
    }

    public static CompoundTag jsonToNbt(String jsonString) {
        try {
            return CompoundTag.CODEC
                    .parse(JsonOps.INSTANCE, JsonParser.parseString(jsonString))
                    .getOrThrow();
        } catch (Exception e) {
            LOGGER.error("Error serialising NBT", e);
            throw new RuntimeException(e);
        }
    }

    public static Component jsonToComponent(String jsonString, HolderLookup.Provider registries) {
        try {
            JsonElement json = JsonParser.parseString(jsonString);
            return ComponentSerialization.CODEC
                    .parse(registries.createSerializationContext(JsonOps.INSTANCE), json)
                    .getOrThrow(error -> new IllegalArgumentException("Invalid component JSON: " + error));
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    public static JsonNode componentToJson(Component component, HolderLookup.Provider registries) {
        try {
            JsonElement json = ComponentSerialization.CODEC
                    .encodeStart(registries.createSerializationContext(JsonOps.INSTANCE), component)
                    .getOrThrow(error -> new IllegalStateException("Failed to encode component: " + error));
            return OBJECT_MAPPER.readTree(json.toString());
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
