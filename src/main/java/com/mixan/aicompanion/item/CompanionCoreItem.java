package com.mixan.aicompanion.item;

import com.mixan.aicompanion.CompanionMod;
import com.mixan.aicompanion.data.CompanionSavedData;
import com.mixan.aicompanion.entity.CompanionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;

/** Right-click a block with this item to summon a tamed companion above that block. */
public class CompanionCoreItem extends Item {

    public CompanionCoreItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        if (context.getLevel() instanceof ServerLevel server && context.getPlayer() != null) {
            Player player = context.getPlayer();
            BlockPos pos = context.getClickedPos().above();
            CompanionEntity companion = CompanionMod.COMPANION.get().create(server);
            if (companion != null) {
                companion.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, player.getYRot(), 0.0F);
                companion.tame(player);
                companion.setPersistenceRequired();
                String savedName = CompanionSavedData.get(server.getServer()).getCompanionName();
                if (!savedName.isEmpty()) {
                    companion.setCustomName(Component.literal(savedName));
                    companion.setCustomNameVisible(true);
                }
                server.addFreshEntity(companion);
                player.displayClientMessage(Component.translatable("message.aicompanion.summoned"), true);
            }
        }
        return InteractionResult.sidedSuccess(context.getLevel().isClientSide);
    }
}
