package com.mixan.aicompanion.world;

import com.mixan.aicompanion.chat.CompanionCommand;
import com.mixan.aicompanion.entity.CompanionEntity;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.phys.AABB;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Maps a parsed {@link CompanionCommand} onto real companion behavior. Reuses the entity's goals:
 * sitting (stay), following, {@code MeleeAttackGoal} (once a target is set) and {@code CompanionMineGoal}
 * (once a mining job is set). Must be called on the server thread.
 */
public final class ActionExecutor {

    /** How far the companion can spot a creature to attack/defend against. */
    private static final double HOSTILE_SCAN = 48.0;
    private static final int MAX_MINE_COUNT = 128;

    /** Russian words the model may leak into "target", mapped to the English name used for matching. */
    private static final Map<String, String> MOB_ALIASES = Map.of(
            "зомби", "zombie",
            "скелет", "skeleton",
            "паук", "spider",
            "крипер", "creeper",
            "криппер", "creeper",
            "ведьма", "witch",
            "странник", "enderman",
            "эндермен", "enderman");

    private static final Map<String, String> BLOCK_ALIASES = Map.ofEntries(
            Map.entry("камень", "stone"),
            Map.entry("дерево", "log"),
            Map.entry("дрова", "log"),
            Map.entry("бревно", "log"),
            Map.entry("земля", "dirt"),
            Map.entry("песок", "sand"),
            Map.entry("уголь", "coal_ore"),
            Map.entry("железо", "iron_ore"),
            Map.entry("золото", "gold_ore"),
            Map.entry("алмаз", "diamond_ore"));

    /**
     * Executes one parsed command. Returns a short status keyword, or {@code null} if nothing
     * actionable happened (e.g. "none", or no matching target found).
     */
    @Nullable
    public static String execute(ServerPlayer owner, @Nullable CompanionEntity companion, CompanionCommand command) {
        if (companion == null) {
            return null;
        }
        String verb = command.normalizedVerb();
        if (verb.equals("mine")) {
            String token = normalize(command.firstArg("block", "target", "item"), BLOCK_ALIASES);
            if (token.isEmpty()) {
                return null;
            }
            int count = Math.max(1, Math.min(command.intArg("count", 1), MAX_MINE_COUNT));
            companion.setCommandedTarget(null);
            companion.setOrderedToSit(false);
            companion.startMining(token, count);
            return "mine";
        }
        return execute(owner, companion, verb, command.firstArg("target", "name"));
    }

    /**
     * Executes the action by verb + a single target string. Returns a short status keyword or
     * {@code null} if nothing actionable happened.
     */
    @Nullable
    public static String execute(ServerPlayer owner, @Nullable CompanionEntity companion, String type, String target) {
        if (companion == null) {
            return null;
        }
        String action = type == null ? "none" : type.trim().toLowerCase(Locale.ROOT);
        switch (action) {
            case "follow":
                companion.clearMiningTarget();
                companion.setCommandedTarget(null);
                companion.setOrderedToSit(false);
                return "follow";
            case "stay":
            case "sit":
            case "wait":
                companion.clearMiningTarget();
                companion.setCommandedTarget(null);
                companion.setOrderedToSit(true);
                companion.getNavigation().stop();
                return "stay";
            case "come":
                companion.clearMiningTarget();
                companion.setCommandedTarget(null);
                companion.setOrderedToSit(false);
                companion.getNavigation().moveTo(owner.getX(), owner.getY(), owner.getZ(), 1.3);
                return "come";
            case "attack": {
                LivingEntity foe = findTarget(owner, companion, target);
                if (foe != null) {
                    companion.clearMiningTarget();
                    companion.setOrderedToSit(false);
                    companion.setCommandedTarget(foe);
                    return "attack";
                }
                return null;
            }
            case "defend": {
                companion.clearMiningTarget();
                companion.setOrderedToSit(false);
                companion.setCommandedTarget(findTarget(owner, companion, null));
                return "defend";
            }
            case "mine": {
                String token = normalize(target, BLOCK_ALIASES);
                if (token.isEmpty()) {
                    return null;
                }
                companion.setCommandedTarget(null);
                companion.setOrderedToSit(false);
                companion.startMining(token, 1);
                return "mine";
            }
            case "none":
            default:
                return null;
        }
    }

    /**
     * Nearest attackable mob to the companion. When a specific name is given (e.g. "pig", "zombie"),
     * any matching mob — hostile or passive — is eligible; with no name, only hostiles (defend / "attack
     * the nearest enemy"). Null if nothing matches.
     */
    @Nullable
    private static LivingEntity findTarget(ServerPlayer owner, CompanionEntity companion, @Nullable String target) {
        ServerLevel level = owner.serverLevel();
        String token = normalize(target, MOB_ALIASES);
        boolean named = !token.isEmpty();
        AABB box = companion.getBoundingBox().inflate(HOSTILE_SCAN);
        List<Mob> mobs = level.getEntitiesOfClass(Mob.class, box,
                m -> m != companion && m.isAlive() && (named || m instanceof Enemy));
        Mob best = null;
        double bestSq = Double.MAX_VALUE;
        for (Mob m : mobs) {
            if (named) {
                String path = BuiltInRegistries.ENTITY_TYPE.getKey(m.getType()).getPath();
                if (!path.contains(token)) {
                    continue;
                }
            }
            double d = companion.distanceToSqr(m);
            if (d < bestSq) {
                bestSq = d;
                best = m;
            }
        }
        return best;
    }

    /** Lowercase/trim, resolve a RU alias, and turn spaces into underscores. "nearest"/"any" -> "" (no filter). */
    static String normalize(@Nullable String s, Map<String, String> aliases) {
        if (s == null) {
            return "";
        }
        String n = s.trim().toLowerCase(Locale.ROOT);
        if (n.isEmpty() || n.equals("nearest") || n.equals("any") || n.equals("ближайший") || n.equals("любой")) {
            return "";
        }
        if (aliases.containsKey(n)) {
            return aliases.get(n);
        }
        return n.replace(' ', '_');
    }

    private ActionExecutor() {
    }
}
