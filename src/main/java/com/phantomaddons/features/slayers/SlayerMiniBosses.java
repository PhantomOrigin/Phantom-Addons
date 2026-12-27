package com.phantomaddons.features.slayers;

import com.phantomaddons.PhantomConfig;
import com.phantomaddons.utils.TextUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class SlayerMiniBosses {

    private static final int LESSER = 0xFFFFFF55, STRONGER = 0xFFFF5555;
    private static final int CHECK_EVERY = 4;

    private static final Map<Integer, Integer> colors = new HashMap<>();   // by the mob's entity id
    private static int ticks;

    private SlayerMiniBosses() {}

    private static List<String> names(SlayerType type) {
        return switch (type) {
            case ZOMBIE -> List.of("Revenant Sycophant", "Revenant Champion", "Deformed Revenant",
                    "Atoned Champion", "Atoned Revenant");
            case SPIDER -> List.of("Tarantula Vermin", "Tarantula Beast", "Mutant Tarantula",
                    "Primordial Jockey", "Primordial Viscount");
            case WOLF -> List.of("Pack Enforcer", "Sven Follower", "Sven Alpha");
            case ENDERMAN -> List.of("Voidling Devotee", "Voidling Radical", "Voidcrazed Maniac");
            case BLAZE -> List.of("Flare Demon", "Kindleheart Demon", "Burningsoul Demon");
            case VAMPIRE -> List.of();
        };
    }

    public static void reset() {
        colors.clear();
    }

    public static int color(Entity entity) {
        Integer color = colors.get(entity.getId());
        return color == null ? 0 : color;
    }

    static void tick(Minecraft mc) {
        SlayerType type = SlayerQuest.type();
        if (mc.level == null || type == null || !PhantomConfig.isSlayerMinibossHighlight()) {
            colors.clear();
            return;
        }
        if (++ticks % CHECK_EVERY != 0) return;
        colors.clear();

        int tier = SlayerQuest.tier();
        int strongerFrom = tier >= 5 ? 4 : tier == 4 ? 2 : 1;
        List<String> names = names(type);
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof ArmorStand tag) || tag.getCustomName() == null) continue;
            String name = TextUtil.stripColor(tag.getCustomName().getString());
            for (int i = 0; i < names.size(); i++) {
                if (!name.contains(names.get(i))) continue;
                mark(mc, tag, i >= strongerFrom ? STRONGER : LESSER);
                break;
            }
        }
    }

    private static void mark(Minecraft mc, ArmorStand tag, int color) {
        LivingEntity mob = body(mc, tag);
        if (mob == null) return;
        colors.put(mob.getId(), color);
        if (isMob(mob.getVehicle())) colors.put(mob.getVehicle().getId(), color);
        for (Entity rider : mob.getPassengers()) if (isMob(rider)) colors.put(rider.getId(), color);
    }

    private static LivingEntity body(Minecraft mc, ArmorStand tag) {
        if (mc.level.getEntity(tag.getId() - 1) instanceof LivingEntity mob && isMob(mob) && under(mob, tag)) return mob;
        LivingEntity best = null;
        double bestSq = Double.MAX_VALUE;
        for (Entity e : mc.level.getEntities(tag, tag.getBoundingBox().inflate(1.5, 4.5, 1.5))) {
            if (!(e instanceof LivingEntity mob) || !isMob(mob) || !under(mob, tag)) continue;
            double sq = mob.distanceToSqr(tag);
            if (sq < bestSq) {
                bestSq = sq;
                best = mob;
            }
        }
        return best;
    }

    private static boolean isMob(Entity e) {
        return e instanceof LivingEntity mob && !(mob instanceof ArmorStand) && !(mob instanceof Player) && mob.isAlive();
    }

    private static boolean under(LivingEntity mob, ArmorStand tag) {
        double dx = mob.getX() - tag.getX(), dz = mob.getZ() - tag.getZ(), dy = tag.getY() - mob.getY();
        return dx * dx + dz * dz <= 4.0 && dy >= -1.5 && dy <= 4.5;
    }
}
