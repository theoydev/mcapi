package com.techgamr.mcapi.server.models;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.NullNode;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.schedule.Schedule;
import com.simibubi.create.content.trains.schedule.ScheduleRuntime;
import com.techgamr.mcapi.utils.Utils;
import io.javalin.openapi.OpenApiPropertyType;
import net.minecraft.core.HolderLookup;
import org.jetbrains.annotations.NotNull;

import javax.annotation.Nullable;
import java.util.UUID;

public record CreateTrain(
        @NotNull String name,
        @Nullable UUID owner,
        @Nullable UUID graph,
        boolean derailed,
        boolean currentlyBackwards,
        @NotNull String icon,
        @NotNull TrainRuntime runtime
) {
    public record TrainRuntime(
            @OpenApiPropertyType(definedBy = Object.class)
            @NotNull JsonNode schedule,
            boolean completed,
            int currentEntry,
            @NotNull String currentTitle,
            boolean paused,
            int ticksInTransit,
            boolean isAutoSchedule,
            @NotNull ScheduleRuntime.State state,
            @Nullable Destination destination
    ) {
        public record Destination(
                @NotNull UUID id,
                @NotNull String name,
                double distanceStartedAt,
                double distanceToDestination,
                double distanceToSignal
        ) {
            public Destination(Train train) {
                this(
                        train.navigation.destination.id,
                        train.navigation.destination.name,
                        train.navigation.distanceStartedAt,
                        train.navigation.distanceToDestination,
                        train.navigation.distanceToSignal
                );
            }
        }

        public TrainRuntime(Train train, HolderLookup.Provider registries) {
            this(
                    getSchedule(train, registries),
                    train.runtime.completed,
                    train.runtime.currentEntry,
                    train.runtime.currentTitle,
                    train.runtime.paused,
                    train.runtime.ticksInTransit,
                    train.runtime.isAutoSchedule,
                    train.runtime.state,
                    train.navigation.destination != null ? new Destination(train) : null
            );
        }

        private static JsonNode getSchedule(Train train, HolderLookup.Provider registries) {
            Schedule schedule = train.runtime.getSchedule();
            return schedule != null ? Utils.nbtToJson(schedule.write(registries)) : NullNode.instance;
        }
    }

    public CreateTrain(Train train, HolderLookup.Provider registries) {
        this(
                train.name.getString(),
                train.owner,
                train.graph.id,
                train.derailed,
                train.currentlyBackwards,
                train.icon.getId().toString(),
                new TrainRuntime(train, registries)
        );
    }
}
