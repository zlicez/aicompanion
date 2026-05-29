package com.mixan.aicompanion.event;

import com.mixan.aicompanion.CompanionMod;
import com.mixan.aicompanion.data.CompanionSavedData;
import com.mixan.aicompanion.net.OpenNamingScreenPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** Server-side game events: prompt for a companion name on first join. */
@EventBusSubscriber(modid = CompanionMod.MODID)
public final class CompanionServerEvents {

    @SubscribeEvent
    public static void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            if (!CompanionSavedData.get(player.server).isDecided()) {
                PacketDistributor.sendToPlayer(player, new OpenNamingScreenPayload(""));
            }
        }
    }

    private CompanionServerEvents() {
    }
}
