package com.techgamr.mcapi.server.models;

import com.simibubi.create.content.trains.graph.TrackGraph;
import com.simibubi.create.content.trains.station.GlobalStation;

import java.util.UUID;

public record CreateStation(String name, UUID id, UUID graphId) {
    public CreateStation(GlobalStation station, TrackGraph net) {
        this(station.name, station.id, net.id);
    }
}
