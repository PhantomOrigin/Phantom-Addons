package com.phantomaddons.features.slayers;

import com.phantomaddons.PhantomConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class ClotgoyleHelper {

    public record Circle(Vec3 centre, double radius, boolean inside) {}

    private static final double FLYING = 5.0;       // blocks under the boss; its ordinary hops reach about 3
    private static final double NEAR = 14.0;
    private static final int LANDED = 10;
    private static final String LOCK_SOUND = "minecraft:block.note_block.pling";
    private static final float LOCK_VOLUME = 1.1f;
    private static final float LOCK_PITCH = 1.873f;  // the last of the three plings
    private static final double LOCK_NEAR = 4.0;     // it plays at you; anyone else's is further off
    private static final double REACH = 4.5;         // how far from the locked spot a skull can be
    private static final int MOST_SKULLS = 15;

    private static Vec3 takeoff;
    private static boolean locked;
    private static int down;
    private static Circle circle;

    private ClotgoyleHelper() {}

    public static Circle circle() { return circle; }

    public static void reset() {
        takeoff = null;
        locked = false;
        down = 0;
        circle = null;
    }

    public static void tick(Minecraft mc) {
        if (mc.level == null || mc.player == null || !PhantomConfig.isSlayerClotgoyleHelperEnabled()) {
            reset();
            return;
        }
        boolean flying = false;
        for (VampireFight.Boss boss : VampireFight.bosses()) flying |= height(mc.level, boss.position()) >= FLYING;
        if (flying) {
            down = 0;
            if (takeoff == null) takeoff = mc.player.position();
        } else if (takeoff == null || ++down > LANDED) {   // a boss lost for a moment keeps the lock
            reset();
            return;
        }
        circle = locked ? null : solve(mc.level, mc.player.position(), skulls(mc), REACH);
    }

    public static void onSound(String id, double x, double z, float volume, float pitch) {
        if (takeoff == null || locked || !LOCK_SOUND.equals(id)) return;
        if (Math.abs(volume - LOCK_VOLUME) > 0.01f || Math.abs(pitch - LOCK_PITCH) > 0.005f) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || Math.hypot(x - mc.player.getX(), z - mc.player.getZ()) > LOCK_NEAR) return;
        locked = true;
        circle = null;
        SlayerAlerts.show("locked", "Locked!", 0xFFFF55);
    }

    static double height(Level level, Vec3 at) {
        return at.y - BloodIchorLine.ground(level, at.x, at.y, at.z, 30);
    }

    private static List<Vec3> skulls(Minecraft mc) {
        List<Vec3> out = new ArrayList<>();
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof ArmorStand stand) || flat(stand.position(), takeoff) > NEAR) continue;
            if (KillerSprings.CLOTGOYLE_SKIN.equals(KillerSprings.skin(stand.getItemBySlot(EquipmentSlot.HEAD)))) {
                out.add(stand.position());
            }
        }
        out.sort(Comparator.comparingDouble(p -> flat(p, takeoff)));
        return out.size() > MOST_SKULLS ? out.subList(0, MOST_SKULLS) : out;
    }

    private static Circle solve(Level level, Vec3 player, List<Vec3> skulls, double reach) {
        if (skulls.isEmpty()) return null;
        Map<Integer, double[]> fits = new LinkedHashMap<>();   // the skulls held, as bits, to x, z and radius
        for (int i = 0; i < skulls.size(); i++) {
            Vec3 a = skulls.get(i);
            consider(fits, skulls, reach, a.x, a.z, 0);
            for (int j = i + 1; j < skulls.size(); j++) {
                Vec3 b = skulls.get(j);
                consider(fits, skulls, reach, (a.x + b.x) / 2, (a.z + b.z) / 2, flat(a, b) / 2);
                for (int k = j + 1; k < skulls.size(); k++) {
                    Vec3 c = skulls.get(k);
                    double d = 2 * (a.x * (b.z - c.z) + b.x * (c.z - a.z) + c.x * (a.z - b.z));
                    if (Math.abs(d) < 1.0e-9) continue;   // in a line, which a pair already covers
                    double a2 = a.x * a.x + a.z * a.z, b2 = b.x * b.x + b.z * b.z, c2 = c.x * c.x + c.z * c.z;
                    double x = (a2 * (b.z - c.z) + b2 * (c.z - a.z) + c2 * (a.z - b.z)) / d;
                    double z = (a2 * (c.x - b.x) + b2 * (a.x - c.x) + c2 * (b.x - a.x)) / d;
                    consider(fits, skulls, reach, x, z, Math.hypot(a.x - x, a.z - z));
                }
            }
        }

        double[] best = null;
        int most = 0;
        double walk = 0;
        for (Map.Entry<Integer, double[]> fit : fits.entrySet()) {
            int held = Integer.bitCount(fit.getKey());
            double[] c = fit.getValue();
            double far = Math.max(0, Math.hypot(player.x - c[0], player.z - c[1]) - (reach - c[2]));
            boolean better = best == null || held > most
                    || held == most && (far < walk || far == walk && c[2] < best[2]);
            if (better) {
                best = c;
                most = held;
                walk = far;
            }
        }
        double y = BloodIchorLine.ground(level, best[0], player.y + 1.0, best[1], 10);
        return new Circle(new Vec3(best[0], y, best[1]), Math.max(reach - best[2], 0.1), walk == 0);
    }

    private static void consider(Map<Integer, double[]> fits, List<Vec3> skulls, double reach,
                                 double x, double z, double radius) {
        if (radius > reach) return;
        int held = 0;
        for (int i = 0; i < skulls.size(); i++) {
            if (Math.hypot(skulls.get(i).x - x, skulls.get(i).z - z) <= radius + 1.0e-6) held |= 1 << i;
        }
        double[] known = fits.get(held);
        if (known == null || radius < known[2]) fits.put(held, new double[] { x, z, radius });
    }

    private static double flat(Vec3 a, Vec3 b) {
        return Math.hypot(a.x - b.x, a.z - b.z);
    }
}
