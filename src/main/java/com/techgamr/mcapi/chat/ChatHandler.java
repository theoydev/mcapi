package com.techgamr.mcapi.chat;

import com.techgamr.mcapi.McApi;
import com.techgamr.mcapi.server.models.ChatMessage;
import net.minecraftforge.event.ServerChatEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.apache.commons.collections4.queue.CircularFifoQueue;

import java.util.ArrayList;
import java.util.List;

@Mod.EventBusSubscriber(modid = McApi.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public class ChatHandler {
    private static final CircularFifoQueue<ChatMessage> queue = new CircularFifoQueue<>(100);

    @SubscribeEvent
    public static void onServerChat(ServerChatEvent event) {
        addMessage(new ChatMessage(event));
    }

    public static void addMessage(ChatMessage message) {
        queue.add(message);
    }

    /**
     * Get the most recent (newest) element
     */
    public static ChatMessage getMostRecentMessage() {
        return queue.isEmpty() ? null : queue.peek();
    }

    /**
     * Get all elements as a list
     */
    public static List<ChatMessage> getAllMessages() {
        return getAllMessages(-1);
    }

    public static List<ChatMessage> getAllMessages(int limit) {
        List<ChatMessage> allElements = new ArrayList<>(queue);
        if (limit >= 0) {
            int startIndex = Math.max(0, allElements.size() - limit);
            return allElements.subList(startIndex, allElements.size());
        } else {
            return allElements;
        }
    }
}
