package com.techgamr.mcapi.server.controllers;

import com.mojang.logging.LogUtils;
import com.simibubi.create.Create;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.graph.TrackEdge;
import com.simibubi.create.content.trains.graph.TrackGraph;
import com.simibubi.create.content.trains.graph.TrackNode;
import com.simibubi.create.content.trains.graph.TrackNodeLocation;
import com.simibubi.create.content.trains.signal.TrackEdgePoint;
import com.simibubi.create.content.trains.station.GlobalStation;
import com.techgamr.mcapi.server.ApiServer;
import com.techgamr.mcapi.server.ServerUtils;
import com.techgamr.mcapi.server.models.CreateStation;
import com.techgamr.mcapi.server.models.CreateTrain;
import com.techgamr.mcapi.server.models.CreateTrainUpdate;
import io.javalin.http.*;
import io.javalin.openapi.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

public class CreateController {
    private static final Logger LOGGER = LogUtils.getLogger();

    @OpenApi(
            path = "/create/stations",
            methods = HttpMethod.GET,
            security = @OpenApiSecurity(name = "BearerAuth"),
            summary = "Get all Create stations",
            tags = {"Create"},
            responses = {
                    @OpenApiResponse(
                            status = "200",
                            content = @OpenApiContent(
                                    type = "object",
                                    additionalProperties = @OpenApiAdditionalContent(from = CreateStation.class)
                            )
                    )
            }
    )
    public static void createListStations(Context ctx) {
        ctx.future(() -> ServerUtils.executeOnServer(ctx, srv -> {
            Map<String, CreateStation> result = new HashMap<>();
            for (Map.Entry<UUID, TrackGraph> uuidTrackGraphEntry : Create.RAILWAYS.trackNetworks.entrySet()) {
                TrackGraph net = uuidTrackGraphEntry.getValue();
                for (TrackNodeLocation nodeLoc : net.getNodes()) {
                    TrackNode node = net.locateNode(nodeLoc);
                    for (TrackEdge edge : net.getConnectionsFrom(node).values()) {
                        for (TrackEdgePoint pt : edge.getEdgeData().getPoints()) {
                            if (pt instanceof GlobalStation) {
                                result.put(pt.id.toString(), new CreateStation((GlobalStation) pt, net));
                            }
                        }
                    }
                }
            }
            return result;
        }).thenAccept(result -> ctx.status(HttpStatus.OK).json(result)));
    }

    private static boolean filterUUID(@NotNull UUID callingUuid, Map.@NotNull Entry<UUID, Train> v) {
        Train train = v.getValue();
        return train.owner != null && train.owner.equals(callingUuid);
    }

    @OpenApi(
            path = "/create/train",
            methods = HttpMethod.GET,
            security = @OpenApiSecurity(name = "BearerAuth"),
            summary = "Get all Create trains",
            tags = {"Create"},
            responses = {
                    @OpenApiResponse(status = "200", content = @OpenApiContent(from = CreateTrain[].class))
            }
    )
    public static void createGetAllTrains(Context ctx) {
        var registries = ServerUtils.getRegistries(ctx);
        UUID callingUuid = ctx.attribute(ApiServer.ATTR_UUID_KEY);
        assert callingUuid != null;
        ctx.future(() -> ServerUtils.executeOnServer(ctx, srv -> {
            return Create.RAILWAYS.trains.entrySet().stream()
                    .filter(v -> filterUUID(callingUuid, v))
                    .collect(Collectors.toMap(Map.Entry::getKey, v -> new CreateTrain(v.getValue(), registries)));
        }).thenAccept(result -> ctx.status(HttpStatus.OK).json(result)));
    }

    @OpenApi(
            path = "/create/train/{id}",
            methods = HttpMethod.POST,
            security = @OpenApiSecurity(name = "BearerAuth"),
            summary = "Update a train's properties",
            tags = {"Create"},
            pathParams = {
                    @OpenApiParam(name = "id", description = "The UUID of the train to update", required = true)
            },
            requestBody = @OpenApiRequestBody(
                    required = true,
                    content = @OpenApiContent(from = CreateTrainUpdate.class)
            ),
            responses = {
                    @OpenApiResponse(status = "202", description = "Train update queued"),
                    @OpenApiResponse(status = "400", description = "Bad request formatting"),
                    @OpenApiResponse(status = "403", description = "You are not permitted to update this train"),
                    @OpenApiResponse(status = "404", description = "Train with ID specified not found")
            }
    )
    public static void createSetTrain(Context ctx) {
        CreateTrainUpdate request;
        try {
            request = ctx.bodyAsClass(CreateTrainUpdate.class);
            assert request != null;
        } catch (Exception e) {
            throw new BadRequestResponse("Invalid request body");
        }

        // fetch the path param UUID
        UUID trainUUID;
        try {
            trainUUID = UUID.fromString(ctx.pathParam("id"));
        } catch (IllegalArgumentException ignored) {
            throw new BadRequestResponse("Invalid UUID format");
        }

        var callingUuid = ctx.attribute(ApiServer.ATTR_UUID_KEY);
        assert callingUuid != null;

        var registries = ServerUtils.getRegistries(ctx);
        var train = Create.RAILWAYS.trains.get(trainUUID);
        // Check we are allowed to update this train
        if (train == null) {
            throw new NotFoundResponse("Train with uuid " + trainUUID + " doesn't exist!");
        }
        if (train.owner == null || !train.owner.equals(callingUuid)) {
            throw new ForbiddenResponse("Train with uuid " + trainUUID + " isn't owned by you!");
        }

        request.apply(train, registries);
        ctx.status(HttpStatus.ACCEPTED);
    }

    @OpenApi(
            path = "/create/train/{id}",
            methods = HttpMethod.GET,
            security = @OpenApiSecurity(name = "BearerAuth"),
            summary = "Get a train's details by UUID",
            tags = {"Create"},
            pathParams = {
                    @OpenApiParam(name = "id", type = UUID.class, required = true)
            },
            responses = {
                    @OpenApiResponse(status = "200", content = @OpenApiContent(from = CreateTrain[].class))
            }
    )
    public static void createGetTrain(Context ctx) {
        var registries = ServerUtils.getRegistries(ctx);
        UUID trainUuid;
        try {
            trainUuid = UUID.fromString(ctx.pathParam("id"));
        } catch (IllegalArgumentException e) {
            ctx.status(HttpStatus.BAD_REQUEST).json(Map.of("error", "Train UUID is not valid"));
            return;
        }

        UUID callingUuid = ctx.attribute(ApiServer.ATTR_UUID_KEY);
        assert callingUuid != null;
        ctx.future(() -> ServerUtils.<@Nullable CreateTrain>executeOnServer(ctx, srv -> {
            Optional<Train> train = Create.RAILWAYS.trains.entrySet().stream()
                    .filter(entry -> filterUUID(callingUuid, entry) && entry.getKey().equals(trainUuid))
                    .map(Map.Entry::getValue)
                    .findFirst();
            return train.map(t -> new CreateTrain(t, registries)).orElse(null);
        }).thenAccept(result -> {
            if (result != null) ctx.status(HttpStatus.OK).json(result);
            else ctx.status(HttpStatus.NOT_FOUND).json(Map.of("error", "Train with this uuid not found"));
        }).exceptionally(e -> {
            ctx.status(HttpStatus.INTERNAL_SERVER_ERROR).json(Map.of("error", e.getMessage()));
            LOGGER.error("Error in createmod trains api", e);
            return null;
        }));
    }

    @OpenApi(
            path = "/create/train/by-name/{name}",
            methods = HttpMethod.GET,
            security = @OpenApiSecurity(name = "BearerAuth"),
            summary = "List UUIDs of all your trains which have a given name",
            tags = {"Create"},
            pathParams = {
                    @OpenApiParam(name = "name", description = "Train name to search for.", required = true)
            },
            responses = {
                    @OpenApiResponse(status = "200", content = @OpenApiContent(from = UUID[].class))
            }
    )
    public static void createGetTrainByName(Context ctx) {
        String trainName = ctx.pathParam("name");
        UUID callingUuid = ctx.attribute(ApiServer.ATTR_UUID_KEY);
        assert callingUuid != null;
        ctx.future(() -> ServerUtils.executeOnServer(ctx, srv -> {
            return Create.RAILWAYS.trains.entrySet().stream()
                    .filter(entry -> filterUUID(callingUuid, entry) && entry.getValue().name.getString().equals(trainName))
                    .map(Map.Entry::getKey)
                    .toList();
        }).thenAccept(result -> ctx.status(HttpStatus.OK).json(result)));
    }
}
