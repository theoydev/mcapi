package com.techgamr.mcapi.server.controllers;

import com.mojang.authlib.GameProfile;
import com.techgamr.mcapi.chat.ChatHandler;
import com.techgamr.mcapi.server.ApiServer;
import com.techgamr.mcapi.server.ServerUtils;
import com.techgamr.mcapi.server.models.*;
import io.javalin.http.*;
import io.javalin.openapi.*;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.players.GameProfileCache;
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

public class GeneralController {
    @OpenApi(
            path = "/general/status",
            summary = "Get the server's status and player list",
            security = @OpenApiSecurity(name = "BearerAuth"),
            tags = {"General"},
            responses = {
                    @OpenApiResponse(status = "200", content = @OpenApiContent(from = InfoResponse.class))
            }
    )
    public static void status(Context ctx) {
        UUID callingUUID = ctx.attribute(ApiServer.ATTR_UUID_KEY);
        assert callingUUID != null;
        ctx.future(() -> ServerUtils.executeOnServer(ctx, srv -> {
            var pl = srv.getPlayerList();
            var callingPlayer = pl.getPlayer(callingUUID);
            // This player
            PlayerInfo callingPlayerData;
            if (callingPlayer != null) {
                callingPlayerData = new PlayerInfo(callingPlayer);
            } else {
                callingPlayerData = Optional.ofNullable(srv.getProfileCache())
                        .flatMap(c -> c.get(callingUUID))
                        .map(PlayerInfo::new)
                        .orElse(null);
            }
            // Online players
            var onlinePlayers = pl
                    .getPlayers()
                    .stream()
                    .map(PlayerInfo::new)
                    .toList();
            return new InfoResponse(
                    callingPlayerData,
                    srv.getMotd(),
                    onlinePlayers,
                    srv.getPlayerCount(),
                    srv.getMaxPlayers()
            );
        }).thenAccept(res -> ctx.status(HttpStatus.OK).json(res)));
    }

    @OpenApi(
            path = "/general/location",
            methods = HttpMethod.GET,
            security = @OpenApiSecurity(name = "BearerAuth"),
            summary = "Get your player's current location",
            tags = {"General"},
            responses = {
                    @OpenApiResponse(status = "200", content = @OpenApiContent(from = PlayerLocation.class)),
                    @OpenApiResponse(status = "400", description = "Your player is not currently online")
            }
    )
    public static void getLocation(Context ctx) {
        UUID callingUUID = ctx.attribute(ApiServer.ATTR_UUID_KEY);
        assert callingUUID != null;
        ctx.future(() -> ServerUtils.executeOnServer(ctx, server -> {
            var player = server.getPlayerList().getPlayer(callingUUID);
            if (player == null) {
                throw new BadRequestResponse("Your player is not currently online");
            }
            return new PlayerLocation(player);
        }).thenAccept(res -> ctx.status(HttpStatus.OK).json(res)));
    }

    @OpenApi(
            path = "/general/location",
            methods = HttpMethod.POST,
            security = @OpenApiSecurity(name = "BearerAuth"),
            summary = "Teleport your player to a given set of coordinates",
            tags = {"General"},
            queryParams = {
                    @OpenApiParam(name = "x", type = Integer.class, description = "X coordinate"),
                    @OpenApiParam(name = "y", type = Integer.class, description = "Y coordinate"),
                    @OpenApiParam(name = "z", type = Integer.class, description = "Z coordinate"),
                    @OpenApiParam(name = "yaw", type = Integer.class, description = "New yaw"),
                    @OpenApiParam(name = "pitch", type = Integer.class, description = "New pitch"),
                    @OpenApiParam(name = "dimension", description = "New dimension"),
            },
            responses = {
                    @OpenApiResponse(status = "200", content = @OpenApiContent(from = PlayerLocation.class)),
                    @OpenApiResponse(status = "400", description = "Your player is not currently online")
            }
    )
    public static void postLocation(Context ctx) {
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
                player.sendSystemMessage(
                        Component.literal("[mcapi: Teleported ")
                                .append(player.getDisplayName())
                                .append(" to ")
                                .append(String.format("%.6f, %.6f, %.6f", newCoords.x(), newCoords.y(), newCoords.z()))
                                .append("]")
                                .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC)
                );
            }
            return newCoords;
        }).thenAccept(res -> ctx.status(HttpStatus.OK).json(res)));
    }

    @OpenApi(
            path = "/general/kick",
            methods = HttpMethod.POST,
            security = @OpenApiSecurity(name = "BearerAuth"),
            summary = "Kick yourself from the server",
            tags = {"General"},
            queryParams = {
                    @OpenApiParam(name = "msg", description = "Kick message"),
            },
            responses = {
                    @OpenApiResponse(status = "204", description = "Your player kicked successfully"),
                    @OpenApiResponse(status = "400", description = "Your player is not currently online")
            }
    )
    public static void kick(Context ctx) {
        var msg = Optional.ofNullable(ctx.queryParam("msg"));
        UUID callingUUID = ctx.attribute(ApiServer.ATTR_UUID_KEY);
        assert callingUUID != null;
        ctx.future(() -> ServerUtils.executeOnServer(ctx, server -> {
            var player = server.getPlayerList().getPlayer(callingUUID);
            if (player == null) {
                throw new BadRequestResponse("Your player is not currently online");
            } else {
                player.connection.disconnect(msg.map(Component::literal).orElse(Component.literal("mcapi: Kicked your player").withStyle(ChatFormatting.YELLOW)));
            }
        }).thenAccept(res -> ctx.status(HttpStatus.NO_CONTENT)));
    }

    @OpenApi(
            path = "/general/mods",
            summary = "Get the server's mod info",
            security = @OpenApiSecurity(name = "BearerAuth"),
            tags = {"General"},
            responses = {
                    @OpenApiResponse(status = "200", content = @OpenApiContent(from = ModInfo[].class))
            }
    )
    public static void mods(Context ctx) {
        UUID callingUUID = ctx.attribute(ApiServer.ATTR_UUID_KEY);
        assert callingUUID != null;
        ctx.future(() -> ServerUtils.executeOnServer(ctx, srv -> {
            return ModList
                    .get()
                    .getMods()
                    .stream()
                    .map(ModInfo::new)
                    .toList();
        }).thenAccept(res -> ctx.status(HttpStatus.OK).json(res)));
    }

    @OpenApi(
            path = "/general/modIcon/{id}",
            methods = HttpMethod.GET,
            security = @OpenApiSecurity(name = "BearerAuth"),
            summary = "Get a mod icon as a PNG",
            tags = {"General"},
            pathParams = @OpenApiParam(name = "id", description = "The mod ID to request the icon for."),
            responses = {
                    @OpenApiResponse(status = "200", content = @OpenApiContent(type = "image/png")),
                    @OpenApiResponse(status = "404", description = "This mod doesn't have an icon")
            }
    )
    public static void modIcon(Context ctx) throws IOException {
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

    @OpenApi(
            path = "/general/serverIcon",
            methods = HttpMethod.GET,
            security = @OpenApiSecurity(name = "BearerAuth"),
            summary = "Get the server icon as a 64x64 PNG",
            tags = {"General"},
            responses = {
                    @OpenApiResponse(status = "200", content = @OpenApiContent(type = "image/png"))
            }
    )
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

    @OpenApi(
            path = "/general/chat",
            methods = HttpMethod.GET,
            security = @OpenApiSecurity(name = "BearerAuth"),
            summary = "Get last chat messages",
            tags = {"General"},
            queryParams = @OpenApiParam(
                    name = "l",
                    type = Integer.class,
                    description = "The number limit of messages to fetch"
            ),
            responses = {
                    @OpenApiResponse(status = "200", content = @OpenApiContent(from = ChatMessage[].class))
            }
    )
    public static void getChat(Context ctx) {
        var lenParam = ctx.queryParam("l");
        var requestedLength = -1;
        if (lenParam != null) {
            try {
                requestedLength = Integer.parseInt(lenParam);
            } catch (NumberFormatException e) {
                throw new BadRequestResponse("Length param l was not an integer");
            }
        }
        if (requestedLength > 200) {
            requestedLength = 200;
        }
        ctx.status(HttpStatus.OK).json(ChatHandler.getAllMessages(requestedLength));
    }

    @OpenApi(
            path = "/general/chat",
            methods = HttpMethod.POST,
            security = @OpenApiSecurity(name = "BearerAuth"),
            summary = "Send a chat message to all players",
            tags = {"General"},
            requestBody = @OpenApiRequestBody(
                    required = true,
                    content = {
                            @OpenApiContent(from = String.class, format = "Raw chat message")
                    },
                    description = "The chat message to send"
            ),
            responses = {
                    @OpenApiResponse(status = "204", description = "Chat message sent")
            }
    )
    public static void sendChatGlobal(Context ctx) {
        UUID callingUuid = ctx.attribute(ApiServer.ATTR_UUID_KEY);
        String message = ctx.body();
        ctx.future(() -> ServerUtils.executeOnServer(ctx, srv -> {
            Component messageComponent = Component.literal(message);
            String playerName = null;
            if (callingUuid != null) {
                String playerNameOrUuid = callingUuid.toString();
                GameProfileCache profileCache = srv.getProfileCache();
                if (profileCache != null) {
                    Optional<GameProfile> profile = profileCache.get(callingUuid);
                    if (profile.isPresent()) {
                        playerName = profile.get().getName();
                        playerNameOrUuid = playerName;
                    }
                }
                messageComponent = Component.literal("[").append(playerNameOrUuid).append("] ").append(messageComponent);
            }
            // add to the ChatHandler's list
            ChatHandler.addMessage(new ChatMessage(callingUuid, playerName, message, true));
            // broadcast to all players
            srv.getPlayerList().broadcastSystemMessage(messageComponent, false);
        }).thenAccept(res -> ctx.status(HttpStatus.NO_CONTENT)));
    }

    @OpenApi(
            path = "/general/chat/{player}",
            methods = HttpMethod.POST,
            security = @OpenApiSecurity(name = "BearerAuth"),
            summary = "Send a chat message to a single player",
            tags = {"General"},
            pathParams = @OpenApiParam(
                    name = "player",
                    required = true,
                    description = "Username or UUID of the player to send the message to"
            ),
            requestBody = @OpenApiRequestBody(
                    required = true,
                    content = @OpenApiContent(from = String.class),
                    description = "The chat message to send"
            ),
            responses = {
                    @OpenApiResponse(status = "204", description = "Chat message sent")
            }
    )
    public static void sendChatMessage(Context ctx) {
        UUID callingUuid = ctx.attribute(ApiServer.ATTR_UUID_KEY);
        String playerParam = ctx.pathParam("player");
        UUID uuid = null;
        try {
            uuid = UUID.fromString(playerParam);
        } catch (Exception e) {
            // do nothing
        }
        String message = ctx.body();
        UUID finalUuid = uuid;
        ctx.future(() -> ServerUtils.executeOnServer(ctx, srv -> {
            Component fullMessage = Component.literal(message);
            if (callingUuid != null) {
                String playerName = callingUuid.toString();
                GameProfileCache profileCache = srv.getProfileCache();
                if (profileCache != null) {
                    Optional<GameProfile> profile = profileCache.get(callingUuid);
                    if (profile.isPresent()) {
                        playerName = profile.get().getName();
                    }
                }
                fullMessage = Component.literal("[" + playerName + "] ").append(fullMessage);
            }
            if (finalUuid != null) {
                Objects.requireNonNull(srv.getPlayerList().getPlayer(finalUuid)).sendSystemMessage(fullMessage);
            } else {
                Objects.requireNonNull(srv.getPlayerList().getPlayerByName(playerParam)).sendSystemMessage(fullMessage);
            }
        }).thenAccept(pl -> ctx.status(HttpStatus.NO_CONTENT)));
    }
}
