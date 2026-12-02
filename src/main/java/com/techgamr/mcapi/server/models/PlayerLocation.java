package com.techgamr.mcapi.server.models;

import net.minecraft.server.level.ServerPlayer;

public record PlayerLocation(String dimension, double x, double y, double z, float yaw, float pitch) {
    public PlayerLocation(ServerPlayer player) {
        this(player.serverLevel().dimension().location().toString(), player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot());
    }
}
