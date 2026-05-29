package com.mixan.aicompanion.net;

import com.mixan.aicompanion.CompanionMod;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Serverbound: the client submits the chosen companion name. */
public record SetCompanionNamePayload(String name) implements CustomPacketPayload {

    public static final Type<SetCompanionNamePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CompanionMod.MODID, "set_companion_name"));

    public static final StreamCodec<ByteBuf, SetCompanionNamePayload> STREAM_CODEC =
            StreamCodec.composite(ByteBufCodecs.STRING_UTF8, SetCompanionNamePayload::name, SetCompanionNamePayload::new);

    @Override
    public Type<SetCompanionNamePayload> type() {
        return TYPE;
    }
}
