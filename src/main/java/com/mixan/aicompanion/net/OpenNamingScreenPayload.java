package com.mixan.aicompanion.net;

import com.mixan.aicompanion.CompanionMod;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Clientbound: ask the client to open the companion-naming screen, prefilled with the current name. */
public record OpenNamingScreenPayload(String currentName) implements CustomPacketPayload {

    public static final Type<OpenNamingScreenPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CompanionMod.MODID, "open_naming_screen"));

    public static final StreamCodec<ByteBuf, OpenNamingScreenPayload> STREAM_CODEC =
            StreamCodec.composite(ByteBufCodecs.STRING_UTF8, OpenNamingScreenPayload::currentName, OpenNamingScreenPayload::new);

    @Override
    public Type<OpenNamingScreenPayload> type() {
        return TYPE;
    }
}
