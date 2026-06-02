package com.mixan.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.FollowOwnerGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.SitWhenOrderedToGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.OwnerHurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.OwnerHurtTargetGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.EnumSet;

/** The AI companion entity. Tamable so it follows and obeys its owner. */
public class CompanionEntity extends TamableAnimal {

    /** Current block the mine goal is walking to and breaking, or null (the goal acquires it). */
    @Nullable
    private BlockPos miningTarget;
    /** Normalized block name the companion is gathering (e.g. "stone", "oak_log"); empty = not mining. */
    private String miningBlock = "";
    /** How many more matching blocks to break. */
    private int miningRemaining;
    /** A target the player explicitly commanded the companion to attack; re-asserted each tick. */
    @Nullable
    private LivingEntity commandedTarget;

    public CompanionEntity(EntityType<? extends CompanionEntity> entityType, Level level) {
        super(entityType, level);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 20.0)
                .add(Attributes.MOVEMENT_SPEED, 0.32)
                .add(Attributes.ATTACK_DAMAGE, 3.0)
                // Wide awareness so the companion notices and can path to distant mobs/blocks
                // (also bounds pathfinding range: ~FOLLOW_RANGE blocks per moveTo).
                .add(Attributes.FOLLOW_RANGE, 64.0);
    }

    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(1, new FloatGoal(this));
        this.goalSelector.addGoal(2, new SitWhenOrderedToGoal(this));
        // Mining and combat own the MOVE flag, so they outrank (suppress) following/strolling.
        this.goalSelector.addGoal(3, new CompanionMineGoal(this, 1.0));
        this.goalSelector.addGoal(4, new MeleeAttackGoal(this, 1.2, true));
        this.goalSelector.addGoal(5, new FollowOwnerGoal(this, 1.0, 10.0F, 2.0F));
        this.goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 1.0));
        this.goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 8.0F));
        this.goalSelector.addGoal(8, new RandomLookAroundGoal(this));

        // Highest-priority target goal: keep re-asserting a player-commanded attack target so that
        // MeleeAttackGoal.stop() (which nulls the target) cannot permanently drop it.
        this.targetSelector.addGoal(0, new Goal() {
            {
                this.setFlags(EnumSet.of(Goal.Flag.TARGET));
            }

            @Override
            public boolean canUse() {
                LivingEntity t = CompanionEntity.this.commandedTarget;
                if (t == null || !t.isAlive() || t == CompanionEntity.this) {
                    CompanionEntity.this.commandedTarget = null;
                    return false;
                }
                return true;
            }

            @Override
            public boolean canContinueToUse() {
                return canUse();
            }

            @Override
            public boolean requiresUpdateEveryTick() {
                return true;
            }

            @Override
            public void start() {
                CompanionEntity.this.setTarget(CompanionEntity.this.commandedTarget);
            }

            @Override
            public void tick() {
                CompanionEntity.this.setTarget(CompanionEntity.this.commandedTarget);
            }
        });

        // Defend the owner and itself (vanilla Wolf pattern).
        this.targetSelector.addGoal(1, new OwnerHurtByTargetGoal(this));
        this.targetSelector.addGoal(2, new OwnerHurtTargetGoal(this));
        this.targetSelector.addGoal(3, new HurtByTargetGoal(this));
    }

    /** Start a mining job: gather up to {@code count} blocks whose name matches {@code blockToken}. */
    public void startMining(String blockToken, int count) {
        this.miningBlock = blockToken == null ? "" : blockToken;
        this.miningRemaining = Math.max(1, count);
        this.miningTarget = null;
    }

    /** Cancel any mining job (used when switching to another action). */
    public void clearMiningTarget() {
        this.miningTarget = null;
        this.miningBlock = "";
        this.miningRemaining = 0;
    }

    /** Normalized block name being gathered, or empty if not mining. */
    public String getMiningBlock() {
        return this.miningBlock;
    }

    /** Blocks still to break. */
    public int getMiningRemaining() {
        return this.miningRemaining;
    }

    public void setMiningTarget(@Nullable BlockPos pos) {
        this.miningTarget = pos;
    }

    @Nullable
    public BlockPos getMiningTarget() {
        return this.miningTarget;
    }

    /** Called by the mine goal after a block is broken: count down and clear the current target. */
    public void onBlockMined() {
        if (this.miningRemaining > 0) {
            this.miningRemaining--;
        }
        this.miningTarget = null;
        if (this.miningRemaining <= 0) {
            this.miningBlock = "";
        }
    }

    /** Command the companion to attack a chosen entity (re-asserted each tick). Pass null to clear. */
    public void setCommandedTarget(@Nullable LivingEntity target) {
        this.commandedTarget = (target != null && target.isAlive() && target != this) ? target : null;
        this.setTarget(this.commandedTarget);
    }

    @Override
    public InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (this.isOwnedBy(player) && player.getItemInHand(hand).isEmpty()) {
            if (!this.level().isClientSide) {
                boolean sitting = !this.isOrderedToSit();
                this.setOrderedToSit(sitting);
                this.jumping = false;
                this.navigation.stop();
                this.playSound(SoundEvents.NOTE_BLOCK_PLING.value(), 0.6F, sitting ? 0.9F : 1.3F);
                player.displayClientMessage(Component.translatable(
                        sitting ? "message.aicompanion.sit" : "message.aicompanion.follow"), true);
            }
            return InteractionResult.sidedSuccess(this.level().isClientSide);
        }
        return super.mobInteract(player, hand);
    }

    @Nullable
    @Override
    public AgeableMob getBreedOffspring(ServerLevel level, AgeableMob otherParent) {
        return null;
    }

    @Override
    public boolean isFood(ItemStack stack) {
        return false;
    }

    @Override
    public boolean removeWhenFarAway(double distanceToClosestPlayer) {
        return false;
    }
}
