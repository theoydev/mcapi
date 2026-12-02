package com.techgamr.mcapi.server.controllers;

import com.techgamr.mcapi.server.ApiServer;
import com.techgamr.mcapi.server.ServerUtils;
import com.techgamr.mcapi.server.models.InfoResponse;
import com.techgamr.mcapi.server.models.ModInfo;
import com.techgamr.mcapi.server.models.PlayerInfo;
import com.techgamr.mcapi.server.models.PlayerLocation;
import io.javalin.http.*;
import io.javalin.openapi.OpenApi;
import io.javalin.openapi.OpenApiContent;
import io.javalin.openapi.OpenApiParam;
import io.javalin.openapi.OpenApiResponse;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.forgespi.language.IModInfo;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

public class InfoController {
    @OpenApi(path = "/info", summary = "Get general info about the server and your player", tags = {"General"}, responses = {@OpenApiResponse(status = "200", content = @OpenApiContent(from = InfoResponse.class))})
    public static void info(Context ctx) {
        UUID callingUUID = ctx.attribute(ApiServer.ATTR_UUID_KEY);
        assert callingUUID != null;
        ctx.future(() -> ServerUtils.executeOnServer(ctx, srv -> {
            // This player
            PlayerInfo callingPlayerData = Optional.ofNullable(srv.getProfileCache())
                    .flatMap(c -> c.get(callingUUID))
                    .map(PlayerInfo::new)
                    .orElse(null);
            // Online players
            var onlinePlayers = srv
                    .getPlayerList()
                    .getPlayers()
                    .stream()
                    .map(PlayerInfo::new)
                    .toList();
            // Mods
            var modList = ModList
                    .get()
                    .getMods()
                    .stream()
                    .map(ModInfo::new)
                    .toList();
            return new InfoResponse(
                    callingPlayerData,
                    srv.getMotd(),
                    modList,
                    onlinePlayers,
                    srv.getPlayerCount(),
                    srv.getMaxPlayers()
            );
        }).thenAccept(res -> ctx.status(HttpStatus.OK).json(res)));
    }

    @OpenApi(
            path = "/tp",
            summary = "Teleport your player to a given set of coordinates",
            tags = {"General"},
            pathParams = {
                    @OpenApiParam(name = "x", type = Integer.class, description = "X coordinate"),
                    @OpenApiParam(name = "y", type = Integer.class, description = "Y coordinate"),
                    @OpenApiParam(name = "z", type = Integer.class, description = "Z coordinate"),
                    @OpenApiParam(name = "yaw", type = Integer.class, description = "New yaw"),
                    @OpenApiParam(name = "pitch", type = Integer.class, description = "New pitch"),
                    @OpenApiParam(name = "dimension", type = Integer.class, description = "New dimension"),
            },
            responses = {
                    @OpenApiResponse(status = "200", content = @OpenApiContent(from = PlayerLocation.class)),
                    @OpenApiResponse(status = "400", description = "Your player is not currently online")
            }
    )
    public static void tp(Context ctx) {
        var x = Optional.ofNullable(ctx.queryParam("x")).map(Double::parseDouble);
        var y = Optional.ofNullable(ctx.queryParam("y")).map(Double::parseDouble);
        var z = Optional.ofNullable(ctx.queryParam("z")).map(Double::parseDouble);
        var yaw = Optional.ofNullable(ctx.queryParam("yaw")).map(Float::parseFloat);
        var pitch = Optional.ofNullable(ctx.queryParam("pitch")).map(Float::parseFloat);
        var dimensionString = Optional.ofNullable(ctx.queryParam("dimension"));

        UUID callingUUID = ctx.attribute(ApiServer.ATTR_UUID_KEY);
        assert callingUUID != null;
        ctx.future(() -> ServerUtils.executeOnServer(ctx, server -> {
            var player = server.getPlayerList().getPlayer(callingUUID);
            if (player == null) {
                throw new BadRequestResponse("Your player is not currently online");
            }
            var dimension = dimensionString
                    .map(ResourceLocation::tryParse)
                    .map(id -> server.getLevel(ResourceKey.create(Registries.DIMENSION, id)));
            var serverLevel = dimension.orElseGet(player::serverLevel);
            var newCoords = new PlayerLocation(
                    serverLevel.dimension().location().toString(),
                    x.orElseGet(player::getX),
                    y.orElseGet(player::getY),
                    z.orElseGet(player::getZ),
                    yaw.orElseGet(player::getYRot),
                    pitch.orElseGet(player::getXRot)
            );
            if (dimension.isPresent() || x.isPresent() || y.isPresent() || z.isPresent() || yaw.isPresent() || pitch.isPresent()) {
                player.teleportTo(
                        serverLevel,
                        newCoords.x(),
                        newCoords.y(),
                        newCoords.z(),
                        newCoords.yaw(),
                        newCoords.pitch()
                );
            }
            return newCoords;
        }).thenAccept(res -> ctx.status(HttpStatus.OK).json(res)));
    }

    public static void modLogo(Context ctx) throws IOException {
        var logoPath = ModList.get().getModContainerById(ctx.pathParam("modid")).flatMap(m -> {
            IModInfo mi = m.getModInfo();
            return mi.getLogoFile().map(lf -> mi.getOwningFile().getFile().findResource(lf));
        }).orElse(null);
        if (logoPath == null) {
            throw new NotFoundResponse();
        } else try {
            ctx
                    .header("Cache-Control", "public, max-age=86400") // 1 day
                    .contentType(Objects.requireNonNullElse(Files.probeContentType(logoPath), "application/octet-stream"))
                    .status(HttpStatus.OK).result(Files.newInputStream(logoPath));
        } catch (FileNotFoundException e) {
            throw new NotFoundResponse();
        }
    }

    public static void serverIcon(Context ctx) {
        InputStream s;
        String contentType;
        try {
            Path path = FMLPaths.GAMEDIR.get().resolve("server-icon.png");
            s = Files.newInputStream(path);
            contentType = Objects.requireNonNullElse(Files.probeContentType(path), "application/octet-stream");
        } catch (IOException e) {
            s = MinecraftServer.class.getResourceAsStream("/assets/minecraft/textures/misc/unknown_server.png");
            if (s == null) {
                throw new InternalServerErrorResponse();
            }
            contentType = "image/png";
        }
        ctx
                .header("Cache-Control", "public, max-age=86400") // 1 day
                .contentType(contentType)
                .status(HttpStatus.OK).result(s);
    }
}
