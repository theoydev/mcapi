package com.techgamr.mcapi;

import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;

@EventBusSubscriber(modid = McApi.MODID)
public class ServerTickHandler {
    private record TickCallback(Predicate<ServerTickEvent> filter, Consumer<ServerTickEvent> action) {}

    private static final List<TickCallback> callbacks = new ArrayList<>();

    public static void registerCallback(Predicate<ServerTickEvent> filter, Consumer<ServerTickEvent> action) {
        callbacks.add(new TickCallback(filter, action));
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        for (int i = callbacks.size() - 1; i >= 0; i--) {
            TickCallback callback = callbacks.get(i);
            if (callback.filter.test(event)) {
                callback.action.accept(event);
                callbacks.remove(i);
            }
        }
    }
}
