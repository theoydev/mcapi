package com.techgamr.mcapi.server.controllers;

import com.techgamr.mcapi.server.ApiServer;
import com.techgamr.mcapi.server.ServerUtils;
import com.techgamr.mcapi.server.models.InfoResponse;
import com.techgamr.mcapi.server.models.ModInfo;
import com.techgamr.mcapi.server.models.PlayerInfo;
import io.javalin.http.Context;
import io.javalin.http.HttpStatus;
import io.javalin.http.InternalServerErrorResponse;
import io.javalin.http.NotFoundResponse;
import io.javalin.openapi.OpenApi;
import io.javalin.openapi.OpenApiContent;
import io.javalin.openapi.OpenApiResponse;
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
    @OpenApi(path = "/info", summary = "Get general info about the server and your player", tags = {"Info"}, responses = {@OpenApiResponse(status = "200", content = @OpenApiContent(from = InfoResponse.class))})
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
