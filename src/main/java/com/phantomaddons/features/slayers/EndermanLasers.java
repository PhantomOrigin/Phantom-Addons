package com.phantomaddons.features.slayers;

import com.phantomaddons.PhantomConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.List;

public final class EndermanLasers {

    public static final long  SHOW_MS    = 2000;
    public static final int   LAYERS     = 4;
    public static final double LENGTH    = 20.0;
    private static final long RETRIGGER_MS = 4000;

    public record Laser(double x, double minY, double z, long expiresAt) {}

    private static final List<Laser> lasers = new ArrayList<>();
    private static boolean wasSitting = false;
    private static int     bossId     = Integer.MIN_VALUE;
    private static long    lastTrigger = 0;

    private EndermanLasers() {}

    public static void tick(Minecraft mc) {
        long now = System.currentTimeMillis();
        lasers.removeIf(l -> l.expiresAt() <= now);

        SlayerBosses.Boss boss = SlayerBosses.endermanBoss();
        if (!PhantomConfig.isSlayerLaserPredictionEnabled() || boss == null || boss.entity == null) {
            wasSitting = false;
            bossId = Integer.MIN_VALUE;
            if (boss == null) lasers.clear();
            return;
        }

        if (boss.entity.getId() != bossId) {   // a new boss
            bossId = boss.entity.getId();
            wasSitting = false;
            lasers.clear();
        }

        boolean sitting = isSitting(boss.entity);
        if (sitting && !wasSitting && now - lastTrigger >= RETRIGGER_MS) {
            AABB bb = boss.entity.getBoundingBox();
            lasers.add(new Laser((bb.minX + bb.maxX) / 2.0, bb.minY, (bb.minZ + bb.maxZ) / 2.0, now + SHOW_MS));
            lastTrigger = now;
        }
        wasSitting = sitting;
    }

    public static boolean isSitting(LivingEntity e) {
        return e.getPose() == Pose.SITTING || e.isPassenger();
    }

    public static List<Laser> active() {
        return lasers;
    }

    public static void reset() {
        lasers.clear();
        wasSitting = false;
        bossId = Integer.MIN_VALUE;
    }
}
