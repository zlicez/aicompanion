package com.mixan.aicompanion.net;

import com.mixan.aicompanion.CompanionMod;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Serverbound: the player's choice on world load — play with an AI companion, or without. */
public record CompanionChoicePayload(boolean withCompanion) implements CustomPacketPayload {

    public static final Type<CompanionChoicePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CompanionMod.MODID, "companion_choice"));

    public static final StreamCodec<ByteBuf, CompanionChoicePayload> STREAM_CODEC =
            StreamCodec.composite(ByteBufCodecs.BOOL, CompanionChoicePayload::withCompanion, CompanionChoicePayload::new);

    @Override
    public Type<CompanionChoicePayload> type() {
        return TYPE;
    }
}
