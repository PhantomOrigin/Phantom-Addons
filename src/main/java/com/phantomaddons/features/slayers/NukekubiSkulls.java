package com.phantomaddons.features.slayers;

import com.phantomaddons.PhantomConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

public final class NukekubiSkulls {

    private static final String SKIN = "eb07594e2df273921a77c101d0bfdfa1115abed5b9b2029eb496ceba9bdbb4b3";
    private static final double RANGE = 20.0;

    private record Skull(ArmorStand stand, EquipmentSlot slot) {}

    private static List<Skull> skulls = List.of();

    private NukekubiSkulls() {}

    public static boolean any() { return !skulls.isEmpty(); }

    public static void reset() {
        skulls = List.of();
    }

    static void tick(Minecraft mc) {
        if (mc.level == null || mc.player == null
                || !(PhantomConfig.isSlayerSkullHighlight() || PhantomConfig.isSlayerSkullTracer())
                || !SlayerQuest.fighting(SlayerType.ENDERMAN)) {
            reset();
            return;
        }
        List<Skull> found = new ArrayList<>();
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof ArmorStand stand) || stand.distanceToSqr(mc.player) > RANGE * RANGE) continue;
            for (EquipmentSlot slot : new EquipmentSlot[] { EquipmentSlot.HEAD, EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND }) {
                if (!SKIN.equals(KillerSprings.skin(stand.getItemBySlot(slot)))) continue;
                found.add(new Skull(stand, slot));
                break;
            }
        }
        skulls = found;
    }

    static List<AABB> boxes(float tickDelta) {
        List<AABB> out = new ArrayList<>(skulls.size());
        for (Skull skull : skulls) {
            if (skull.stand().isRemoved()) continue;
            Vec3 at = skull.stand().getPosition(tickDelta).add(0, KillerSprings.skullHeight(skull.stand(), skull.slot()), 0);
            out.add(new AABB(at.x - 0.35, at.y - 0.35, at.z - 0.35, at.x + 0.35, at.y + 0.35, at.z + 0.35));
        }
        return out;
    }
}
