package com.techgamr.mcapi.server.models;

import com.fasterxml.jackson.databind.JsonNode;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.schedule.Schedule;
import com.simibubi.create.content.trains.schedule.ScheduleRuntime;
import com.techgamr.mcapi.ServerTickHandler;
import com.techgamr.mcapi.utils.Utils;
import io.javalin.openapi.OpenApiPropertyType;
import net.minecraft.core.HolderLookup;

import javax.annotation.Nullable;
import java.util.Arrays;

public record CreateTrainUpdate(
        @Nullable Integer[] updateOnEntry,
        @Nullable Boolean isAutoSchedule,
        @Nullable Boolean paused,
        @Nullable Integer currentEntry,
        @OpenApiPropertyType(definedBy = Object.class)
        @Nullable JsonNode schedule
) {
    public void apply(Train train, HolderLookup.Provider registries) {
        ServerTickHandler.registerCallback(e ->
                        // 1. Proceed if updateOnEntry not specified
                        updateOnEntry == null
                                // 2. Proceed if updateOnEntry empty
                                || updateOnEntry.length == 0
                                // 3. Proceed if train has no schedule
                                || train.runtime.schedule == null
                                // 4. Proceed if updateOnEntry is the current schedule entry, and train is stopped
                                || (Arrays.asList(updateOnEntry).contains(train.runtime.currentEntry) && train.runtime.state == ScheduleRuntime.State.POST_TRANSIT)
                , e -> {
                    // Schedule + Auto Schedule
                    if (schedule != null) {
                        if (schedule.isObject() && schedule.isEmpty()) {
                            // Resetting schedule to null
                            train.runtime.discardSchedule();
                        } else {
                            var s = Schedule.fromTag(registries, Utils.jsonToNbt(schedule.toString()));
                            // enable in-place schedule changes without changing progress when no updateOnEntry is specified and savedProgress == 0 (default)
                            if (updateOnEntry == null && s.savedProgress == 0) {
                                s.savedProgress = train.runtime.currentEntry;
                            }
                            train.runtime.setSchedule(s, isAutoSchedule != null ? isAutoSchedule : train.runtime.isAutoSchedule);
                        }
                    } else if (isAutoSchedule != null) {
                        train.runtime.isAutoSchedule = isAutoSchedule;
                    }
                    if (currentEntry != null) {
                        train.runtime.currentEntry = currentEntry;
                    }
                    if (paused != null) {
                        train.runtime.paused = paused;
                    }
                });
    }
}
