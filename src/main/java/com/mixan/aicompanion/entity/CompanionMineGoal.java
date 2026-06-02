package com.mixan.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.goal.Goal;

import java.util.EnumSet;

/**
 * Gathers blocks for a mining job set via {@link CompanionEntity#startMining(String, int)}: repeatedly
 * finds the nearest matching block, walks to it, and breaks it, until the requested count is reached or
 * no more are found nearby. Implemented as a registered {@link Goal} that owns {@link Goal.Flag#MOVE}
 * so the {@code GoalSelector} suppresses lower-priority movement goals (FollowOwner/stroll) while mining.
 */
public class CompanionMineGoal extends Goal {

    private static final double REACH_SQR = 6.25;  // ~2.5 blocks
    private static final int GIVE_UP_TICKS = 200;  // ~10s to reach one block before abandoning the job
    private static final int DIG_TICKS = 10;       // short "digging" delay once in reach
    private static final int SEARCH_HORIZONTAL = 24;
    private static final int SEARCH_VERTICAL = 6;

    private final CompanionEntity mob;
    private final double speed;
    private int tryTicks;
    private int reachedTicks;

    public CompanionMineGoal(CompanionEntity mob, double speed) {
        this.mob = mob;
        this.speed = speed;
        this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.JUMP, Goal.Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        return this.mob.getMiningRemaining() > 0 && !this.mob.getMiningBlock().isEmpty();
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
        this.tryTicks = 0;
        this.reachedTicks = 0;
        acquireTarget();
    }

    @Override
    public void stop() {
        this.mob.getNavigation().stop();
        // Leave the mining job state intact; it is cleared explicitly when finished or when another action runs.
    }

    @Override
    public void tick() {
        BlockPos pos = this.mob.getMiningTarget();
        if (pos == null) {
            if (!acquireTarget()) {
                this.mob.clearMiningTarget(); // nothing matching nearby — end the job
                return;
            }
            pos = this.mob.getMiningTarget();
        }
        if (pos == null) {
            return;
        }

        // Block disappeared (e.g. fell, was removed) — re-acquire next tick.
        if (this.mob.level().getBlockState(pos).isAir()) {
            this.mob.setMiningTarget(null);
            this.reachedTicks = 0;
            return;
        }

        if (++this.tryTicks > GIVE_UP_TICKS) {
            this.mob.clearMiningTarget(); // can't reach it in time — give up the job
            return;
        }

        double cx = pos.getX() + 0.5;
        double cy = pos.getY() + 0.5;
        double cz = pos.getZ() + 0.5;
        this.mob.getLookControl().setLookAt(cx, cy, cz);

        if (this.mob.distanceToSqr(cx, cy, cz) <= REACH_SQR) {
            this.mob.getNavigation().stop();
            if (this.reachedTicks++ == 0) {
                this.mob.swing(InteractionHand.MAIN_HAND);
            }
            if (this.reachedTicks >= DIG_TICKS) {
                this.mob.level().destroyBlock(pos, true, this.mob); // drops items
                this.mob.onBlockMined();
                this.reachedTicks = 0;
                this.tryTicks = 0;
                if (this.mob.getMiningRemaining() > 0) {
                    acquireTarget(); // line up the next block immediately
                }
            }
        } else {
            this.reachedTicks = 0;
            if (this.tryTicks % 10 == 0 || this.mob.getNavigation().isDone()) {
                this.mob.getNavigation().moveTo(cx, cy, cz, this.speed);
            }
        }
    }

    /** Find the nearest block matching the job's name; store it as the current target. Returns true if found. */
    private boolean acquireTarget() {
        String token = this.mob.getMiningBlock();
        if (token.isEmpty()) {
            return false;
        }
        BlockPos center = this.mob.blockPosition();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        BlockPos best = null;
        double bestSq = Double.MAX_VALUE;
        for (int dx = -SEARCH_HORIZONTAL; dx <= SEARCH_HORIZONTAL; dx++) {
            for (int dz = -SEARCH_HORIZONTAL; dz <= SEARCH_HORIZONTAL; dz++) {
                for (int dy = -SEARCH_VERTICAL; dy <= SEARCH_VERTICAL; dy++) {
                    cursor.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
                    if (this.mob.level().getBlockState(cursor).isAir()) {
                        continue;
                    }
                    String path = BuiltInRegistries.BLOCK.getKey(this.mob.level().getBlockState(cursor).getBlock()).getPath();
                    if (path.equals(token) || path.contains(token)) {
                        double d = this.mob.distanceToSqr(cursor.getX() + 0.5, cursor.getY() + 0.5, cursor.getZ() + 0.5);
                        if (d < bestSq) {
                            bestSq = d;
                            best = cursor.immutable();
                        }
                    }
                }
            }
        }
        if (best != null) {
            this.mob.setMiningTarget(best);
            return true;
        }
        return false;
    }
}
