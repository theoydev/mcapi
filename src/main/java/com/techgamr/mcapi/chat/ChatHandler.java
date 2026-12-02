package com.techgamr.mcapi.chat;

import com.techgamr.mcapi.McApi;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.ServerChatEvent;
import org.apache.commons.collections4.queue.CircularFifoQueue;

import java.util.ArrayList;
import java.util.List;

@EventBusSubscriber(modid = McApi.MODID)
public class ChatHandler {
    private static final CircularFifoQueue<StoredChatMessage> queue = new CircularFifoQueue<>(100);

    @SubscribeEvent
    public static void onServerChat(ServerChatEvent event) {
        addMessage(new StoredChatMessage(event));
    }

    public static void addMessage(StoredChatMessage message) {
        queue.add(message);
    }

    /**
     * Get the most recent (newest) element
     */
    public static StoredChatMessage getMostRecentMessage() {
        return queue.isEmpty() ? null : queue.peek();
    }

    /**
     * Get all elements as a list
     */
    public static List<StoredChatMessage> getAllMessages() {
        return getAllMessages(-1);
    }

    public static List<StoredChatMessage> getAllMessages(int limit) {
        List<StoredChatMessage> allElements = new ArrayList<>(queue);
        if (limit >= 0) {
            int startIndex = Math.max(0, allElements.size() - limit);
            return allElements.subList(startIndex, allElements.size());
        } else {
            return allElements;
        }
    }
}
