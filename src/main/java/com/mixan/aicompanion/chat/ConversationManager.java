package com.mixan.aicompanion.chat;

import com.mixan.aicompanion.llm.ChatTurn;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Holds per-player conversation history and the off-thread executor for LLM calls. */
public final class ConversationManager {

    private static final int MAX_TURNS = 12;
    private static final Map<UUID, List<ChatTurn>> HISTORY = new HashMap<>();
    private static final ExecutorService EXECUTOR = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "aicompanion-llm");
        t.setDaemon(true);
        return t;
    });

    public static ExecutorService executor() {
        return EXECUTOR;
    }

    /** Builds the turns list (history + the new user message) to send to the model. Call on the server thread. */
    public static List<ChatTurn> snapshotWithUser(UUID id, String userMessage) {
        List<ChatTurn> history = HISTORY.computeIfAbsent(id, k -> new ArrayList<>());
        List<ChatTurn> turns = new ArrayList<>(history);
        turns.add(ChatTurn.user(userMessage));
        return turns;
    }

    /** Records a completed exchange and trims history. Call on the server thread. */
    public static void record(UUID id, String userMessage, String assistantReply) {
        List<ChatTurn> history = HISTORY.computeIfAbsent(id, k -> new ArrayList<>());
        history.add(ChatTurn.user(userMessage));
        history.add(ChatTurn.assistant(assistantReply));
        while (history.size() > MAX_TURNS) {
            history.remove(0);
        }
    }

    public static String systemPrompt(String name) {
        return "You are " + name + ", a loyal AI companion living in a Minecraft world alongside the player. "
                + "Stay in character: warm, concise and helpful. You can chat now and will soon be able to carry out "
                + "tasks like following, gathering, crafting, and fighting. "
                + "IMPORTANT: always reply in the SAME language the player writes in. "
                + "Если игрок пишет по-русски — отвечай по-русски. "
                + "Keep replies short (1-3 sentences) unless asked for more.";
    }

    private ConversationManager() {
    }
}
