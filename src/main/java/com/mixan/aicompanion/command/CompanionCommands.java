package com.mixan.aicompanion.command;

import com.mixan.aicompanion.CompanionMod;
import com.mixan.aicompanion.data.CompanionSavedData;
import com.mixan.aicompanion.entity.CompanionEntity;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.List;

/** Registers the /companion command (summon, dismiss, come, rename). */
@EventBusSubscriber(modid = CompanionMod.MODID)
public final class CompanionCommands {

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        CommandDispatcher<CommandSourceStack> dispatcher = event.getDispatcher();
        dispatcher.register(Commands.literal("companion")
                .then(Commands.literal("summon").executes(ctx -> summon(ctx.getSource())))
                .then(Commands.literal("dismiss").executes(ctx -> dismiss(ctx.getSource())))
                .then(Commands.literal("come").executes(ctx -> come(ctx.getSource())))
                .then(Commands.literal("rename")
                        .then(Commands.argument("name", StringArgumentType.greedyString())
                                .executes(ctx -> rename(ctx.getSource(), StringArgumentType.getString(ctx, "name"))))));
    }

    private static List<CompanionEntity> ownedCompanions(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        return level.getEntitiesOfClass(CompanionEntity.class,
                player.getBoundingBox().inflate(256.0),
                c -> player.getUUID().equals(c.getOwnerUUID()));
    }

    private static int summon(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        ServerLevel level = player.serverLevel();
        CompanionEntity companion = CompanionMod.COMPANION.get().create(level);
        if (companion != null) {
            companion.moveTo(player.getX(), player.getY(), player.getZ(), player.getYRot(), 0.0F);
            companion.tame(player);
            companion.setPersistenceRequired();
            String savedName = CompanionSavedData.get(player.server).getCompanionName();
            if (!savedName.isEmpty()) {
                companion.setCustomName(Component.literal(savedName));
                companion.setCustomNameVisible(true);
            }
            level.addFreshEntity(companion);
            source.sendSuccess(() -> Component.translatable("message.aicompanion.summoned"), false);
        }
        return 1;
    }

    private static int dismiss(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        List<CompanionEntity> list = ownedCompanions(player);
        list.forEach(c -> c.discard());
        source.sendSuccess(() -> Component.translatable("message.aicompanion.dismissed"), false);
        return list.size();
    }

    private static int come(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        List<CompanionEntity> list = ownedCompanions(player);
        for (CompanionEntity c : list) {
            c.setOrderedToSit(false);
            c.teleportTo(player.getX(), player.getY(), player.getZ());
        }
        source.sendSuccess(() -> Component.translatable("message.aicompanion.come"), false);
        return list.size();
    }

    private static int rename(CommandSourceStack source, String name) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        List<CompanionEntity> list = ownedCompanions(player);
        if (list.isEmpty()) {
            source.sendFailure(Component.translatable("message.aicompanion.none"));
            return 0;
        }
        CompanionEntity companion = list.get(0);
        companion.setCustomName(Component.literal(name));
        companion.setCustomNameVisible(true);
        source.sendSuccess(() -> Component.translatable("message.aicompanion.renamed"), false);
        return 1;
    }

    private CompanionCommands() {
    }
}
