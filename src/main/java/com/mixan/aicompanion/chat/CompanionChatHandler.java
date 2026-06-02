package com.mixan.aicompanion.chat;

import com.mixan.aicompanion.CompanionMod;
import com.mixan.aicompanion.data.CompanionSavedData;
import com.mixan.aicompanion.entity.CompanionEntity;
import com.mixan.aicompanion.llm.ChatTurn;
import com.mixan.aicompanion.llm.LlmClient;
import com.mixan.aicompanion.world.ActionExecutor;
import com.mixan.aicompanion.world.WorldSnapshot;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.ServerChatEvent;

import java.util.List;
import java.util.UUID;

/** Intercepts player chat addressed to the companion and routes it through the LLM. */
@EventBusSubscriber(modid = CompanionMod.MODID)
public final class CompanionChatHandler {

    @SubscribeEvent
    public static void onServerChat(ServerChatEvent event) {
        ServerPlayer player = event.getPlayer();
        MinecraftServer server = player.server;
        String raw = event.getRawText().trim();

        String storedName = CompanionSavedData.get(server).getCompanionName();
        final String companionName = (storedName == null || storedName.isEmpty()) ? "Companion" : storedName;

        String message = extractMessageFor(raw, companionName);
        if (message == null || message.isEmpty()) {
            return; // not addressed to the companion
        }

        final String userMessage = message;
        final UUID id = player.getUUID();
        final LlmClient client = CompanionMod.currentClient();
        final List<ChatTurn> turns = ConversationManager.snapshotWithUser(id, userMessage);

        // Build the companion's "senses" snapshot on the server thread and feed it into the prompt.
        CompanionEntity companion = player.serverLevel().getEntitiesOfClass(CompanionEntity.class,
                player.getBoundingBox().inflate(256.0),
                c -> player.getUUID().equals(c.getOwnerUUID())).stream().findFirst().orElse(null);
        final String system = ConversationManager.actionSystemPrompt(companionName)
                + "\n\nCURRENT SITUATION (live game state — use it to choose your reply and action):\n"
                + WorldSnapshot.build(player, companion);

        player.displayClientMessage(Component.translatable("message.aicompanion.thinking", companionName), true);

        ConversationManager.executor().execute(() -> {
            String reply;
            try {
                reply = client.chat(system, turns);
            } catch (Exception e) {
                reply = null;
                CompanionMod.LOGGER.warn("[AI Companion] chat failed: {}", e.toString());
            }
            final boolean failed = (reply == null);
            final String rawReply = reply;
            final CompanionReply parsed = CompanionActionParser.parse(reply);
            server.execute(() -> {
                if (failed) {
                    player.sendSystemMessage(Component.translatable("message.aicompanion.chat_error"));
                    return;
                }
                CompanionMod.LOGGER.info("[AI Companion] raw reply: {}", rawReply);
                String say = parsed.say();
                if (say != null && !say.isBlank()) {
                    player.sendSystemMessage(Component.literal("<" + companionName + "> " + say));
                }
                // Store the raw reply (JSON) so the model keeps seeing its own format in history.
                ConversationManager.record(id, userMessage, rawReply);
                if (parsed.commands().isEmpty()) {
                    return;
                }
                // Re-find the companion on the server thread (it may have moved since the request).
                CompanionEntity live = player.serverLevel().getEntitiesOfClass(CompanionEntity.class,
                        player.getBoundingBox().inflate(256.0),
                        c -> player.getUUID().equals(c.getOwnerUUID())).stream().findFirst().orElse(null);
                for (CompanionCommand command : parsed.commands()) {
                    String result = ActionExecutor.execute(player, live, command);
                    CompanionMod.LOGGER.info("[AI Companion] verb='{}' args={} companion={} result={}",
                            command.normalizedVerb(), command.args(), live != null, result);
                }
            });
        });
    }

    /** Returns the message addressed to the companion, or null if the chat line is not for it. */
    private static String extractMessageFor(String raw, String name) {
        if (raw.startsWith("@")) {
            return raw.substring(1).trim();
        }
        if (raw.toLowerCase().startsWith(name.toLowerCase())) {
            String rest = raw.substring(name.length());
            rest = rest.replaceFirst("^[\\s,:;\\-]+", "");
            return rest.trim();
        }
        return null;
    }

    private CompanionChatHandler() {
    }
}
