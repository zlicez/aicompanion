package com.mixan.aicompanion.world;

import com.mixan.aicompanion.entity.CompanionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Builds a compact, human-readable snapshot of the companion's surroundings — its "senses".
 * The result is injected into the LLM prompt so the model can reason about the live game state.
 * Must be called on the server thread.
 */
public final class WorldSnapshot {

    private static final double SCAN_RADIUS = 64.0;
    private static final int MAX_LISTED_HOSTILES = 8;

    public static String build(ServerPlayer owner, @Nullable CompanionEntity companion) {
        ServerLevel level = owner.serverLevel();
        StringBuilder sb = new StringBuilder();

        if (companion != null) {
            BlockPos cp = companion.blockPosition();
            sb.append(String.format("You (the companion): position (%d, %d, %d), health %.0f/%.0f. ",
                    cp.getX(), cp.getY(), cp.getZ(), companion.getHealth(), companion.getMaxHealth()));
            sb.append(String.format("The player is %.0f blocks to your %s.%n",
                    companion.distanceTo(owner),
                    direction(companion.getX(), companion.getZ(), owner.getX(), owner.getZ())));
        } else {
            sb.append("You are not currently spawned in the world.").append(System.lineSeparator());
        }

        BlockPos pp = owner.blockPosition();
        ItemStack hand = owner.getMainHandItem();
        sb.append(String.format("Player: position (%d, %d, %d), health %.0f/%.0f, hunger %d/20, holding %s.%n",
                pp.getX(), pp.getY(), pp.getZ(),
                owner.getHealth(), owner.getMaxHealth(),
                owner.getFoodData().getFoodLevel(),
                hand.isEmpty() ? "nothing" : hand.getHoverName().getString()));

        String biome = level.getBiome(pp).unwrapKey().map(k -> k.location().getPath().replace('_', ' ')).orElse("unknown");
        String weather = level.isThundering() ? "thunderstorm" : (level.isRaining() ? "rain" : "clear");
        String time = level.isNight() ? "night" : "day";
        sb.append(String.format("Environment: biome %s, %s, weather %s, light level %d.%n",
                biome, time, weather, level.getMaxLocalRawBrightness(pp)));

        AABB area = owner.getBoundingBox().inflate(SCAN_RADIUS);
        List<Mob> mobs = level.getEntitiesOfClass(Mob.class, area, m -> m != companion && m.isAlive());
        StringBuilder hostiles = new StringBuilder();
        int hostileCount = 0;
        int passive = 0;
        for (Mob m : mobs) {
            if (m instanceof Enemy) {
                if (hostileCount < MAX_LISTED_HOSTILES) {
                    if (hostiles.length() > 0) {
                        hostiles.append(", ");
                    }
                    hostiles.append(String.format("%s (%.0fm to the %s)", m.getName().getString(),
                            m.distanceTo(owner), direction(owner.getX(), owner.getZ(), m.getX(), m.getZ())));
                }
                hostileCount++;
            } else {
                passive++;
            }
        }
        if (hostileCount > 0) {
            sb.append("Hostile mobs nearby: ").append(hostiles);
            if (hostileCount > MAX_LISTED_HOSTILES) {
                sb.append(", and more");
            }
            sb.append('.').append(System.lineSeparator());
        } else {
            sb.append("No hostile mobs nearby.").append(System.lineSeparator());
        }
        sb.append(String.format("Passive/other mobs within %.0f blocks: %d.", SCAN_RADIUS, passive));

        return sb.toString().trim();
    }

    /** 8-point compass direction from one point to another (+X=east, +Z=south). */
    private static String direction(double fromX, double fromZ, double toX, double toZ) {
        double dx = toX - fromX;
        double dz = toZ - fromZ;
        if (Math.abs(dx) < 0.5 && Math.abs(dz) < 0.5) {
            return "here";
        }
        double angle = Math.toDegrees(Math.atan2(dz, dx));
        if (angle < 0) {
            angle += 360;
        }
        String[] dirs = {"east", "south-east", "south", "south-west", "west", "north-west", "north", "north-east"};
        return dirs[(int) Math.round(angle / 45.0) % 8];
    }

    private WorldSnapshot() {
    }
}
