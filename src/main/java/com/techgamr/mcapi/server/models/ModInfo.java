package com.techgamr.mcapi.server.models;

import net.minecraftforge.forgespi.language.IModInfo;
import org.jetbrains.annotations.NotNull;

import java.util.Optional;

/**
 * Info about a Minecraft mod.
 *
 * @param modid The mod's ID.
 * @param displayName The mod's display name.
 * @param description The mod's description.
 * @param displayURL The mod's homepage URL.
 * @param authors The mod's authors.
 * @param version The mod's version.
 */
public record ModInfo(
        @NotNull String modid,
        @NotNull String displayName,
        @NotNull String description,
        Optional<String> displayURL,
        Optional<String> authors,
        @NotNull String version
) {
    public ModInfo(IModInfo mod) {
        this(
                mod.getModId(),
                mod.getDisplayName(),
                mod.getDescription().trim(),
                mod.getConfig().getConfigElement("displayURL"),
                mod.getConfig().getConfigElement("authors"),
                mod.getVersion().toString()
        );
    }
}
