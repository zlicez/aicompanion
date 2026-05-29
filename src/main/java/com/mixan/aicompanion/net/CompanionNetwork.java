package com.mixan.aicompanion.net;

import com.mixan.aicompanion.CompanionMod;
import com.mixan.aicompanion.client.CompanionClientNetwork;
import com.mixan.aicompanion.data.CompanionSavedData;
import com.mixan.aicompanion.entity.CompanionEntity;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.List;

/** Registers the mod's network payloads and their handlers. */
@EventBusSubscriber(modid = CompanionMod.MODID, bus = EventBusSubscriber.Bus.MOD)
public final class CompanionNetwork {

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToClient(OpenNamingScreenPayload.TYPE, OpenNamingScreenPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(CompanionClientNetwork::openChoiceScreen));
        registrar.playToServer(SetCompanionNamePayload.TYPE, SetCompanionNamePayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> handleSetName(payload, context)));
        registrar.playToServer(CompanionChoicePayload.TYPE, CompanionChoicePayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> handleChoice(payload, context)));
    }

    private static void handleSetName(SetCompanionNamePayload payload, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)) {
            return;
        }
        String name = payload.name().trim();
        if (name.isEmpty()) {
            return;
        }
        MinecraftServer server = player.server;
        CompanionSavedData data = CompanionSavedData.get(server);
        data.setCompanionName(name);
        data.setDecided(true);

        ServerLevel level = player.serverLevel();
        List<CompanionEntity> owned = level.getEntitiesOfClass(CompanionEntity.class,
                player.getBoundingBox().inflate(256.0),
                c -> player.getUUID().equals(c.getOwnerUUID()));
        if (owned.isEmpty()) {
            // First time the player commits to a companion: spawn one right away.
            CompanionEntity companion = CompanionMod.COMPANION.get().create(level);
            if (companion != null) {
                companion.moveTo(player.getX(), player.getY(), player.getZ(), player.getYRot(), 0.0F);
                companion.tame(player);
                companion.setPersistenceRequired();
                companion.setCustomName(Component.literal(name));
                companion.setCustomNameVisible(true);
                level.addFreshEntity(companion);
            }
        } else {
            owned.forEach(c -> {
                c.setCustomName(Component.literal(name));
                c.setCustomNameVisible(true);
            });
        }

        player.displayClientMessage(Component.translatable("message.aicompanion.named", name), false);
    }

    private static void handleChoice(CompanionChoicePayload payload, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)) {
            return;
        }
        CompanionSavedData data = CompanionSavedData.get(player.server);
        data.setDecided(true);
        if (!payload.withCompanion()) {
            // "Without companion": remember the choice and never prompt again.
            data.setCompanionName("");
        }
    }

    private CompanionNetwork() {
    }
}
