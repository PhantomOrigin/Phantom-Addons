package com.phantomaddons.features.slayers;

import com.phantomaddons.PhantomConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.phys.Vec3;

import java.util.List;

public final class ChiefSolver {

    public static final int GLOW_ALPHA = 0xFC;
    public static final int HIDE_ALPHA = 0xFD;

    private static final double RISE_STEP       = 0.8;
    private static final double FLY_SPEED       = 0.3;   // blocks per tick
    private static final double HEADING_COS     = 0.9;
    private static final double HEADING_MARGIN  = 0.08;
    private static final int    HEADING_TICKS   = 2;
    private static final double COLOC_DIST      = 0.75;
    private static final double COLOC_GAP       = 0.8;
    private static final int    COLOC_TICKS     = 3;
    private static final int    VISIBLE_END     = 20;
    private static final int    ROUND_TIMEOUT   = 400;
    private static final int    MISSING_RESET   = 60;
    private static final int    INVISIBLE_START = 10;

    private static boolean active = false;
    private static int roundStart = 0;
    private static int lockedId = -1;
    private static boolean sawInvisible = false;
    private static int visibleTicks = 0;
    private static int invisibleTicks = 0;
    private static int riseTicks = 0;
    private static int headingId = -1, headingCount = 0;
    private static int colocId = -1, colocCount = 0;
    private static int missing = 0;
    private static int tickNow = 0;
    private static Vec3 lastBossPos = null;

    private static SlayerBosses.ChiefMob possessed = null;
    private static String reason = "";

    private ChiefSolver() {}

    public static SlayerBosses.ChiefMob possessed() { return possessed; }
    public static String reason() { return reason; }

    public static boolean shouldHide(net.minecraft.world.entity.Entity e) {
        SlayerBosses.ChiefMob keep = possessed;
        if (keep == null || !PhantomConfig.isSlayerChiefSolverEnabled() || !PhantomConfig.isSlayerChiefHideOthers()) return false;
        boolean isStand = e instanceof net.minecraft.world.entity.decoration.ArmorStand;
        for (SlayerBosses.ChiefMob c : SlayerBosses.chiefs()) {
            if (c.id() == keep.id()) continue;
            if (c.entity == e || c.stand == e) return true;
            if (isStand && near(e, c.stand) && !near(e, keep.stand)) return true;
        }
        return false;
    }

    private static boolean near(net.minecraft.world.entity.Entity a, net.minecraft.world.entity.Entity b) {
        double dx = a.getX() - b.getX(), dz = a.getZ() - b.getZ();
        return dx * dx + dz * dz <= 0.36 && Math.abs(a.getY() - b.getY()) <= 1.2;
    }

    public static void reset() {
        endRound();
        riseTicks = 0;
        invisibleTicks = 0;
        lastBossPos = null;
        missing = 0;
        possessed = null;
        reason = "";
    }

    private static void startRound(String why) {
        active = true;
        roundStart = tickNow;
        lockedId = -1;
        sawInvisible = false;
        visibleTicks = 0;
        headingId = -1; headingCount = 0;
        colocId = -1; colocCount = 0;
        possessed = null;
        reason = "";
    }

    private static void endRound() {
        active = false;
        lockedId = -1;
        possessed = null;
        reason = "";
    }

    public static void tick(Minecraft mc) {
        SlayerBosses.Boss boss = SlayerBosses.wolfBoss();
        List<SlayerBosses.ChiefMob> chiefs = SlayerBosses.chiefs();
        if (!PhantomConfig.isSlayerChiefSolverEnabled() || mc.player == null || mc.level == null) {
            if (active || possessed != null) reset();
            return;
        }
        if (boss == null || boss.entity == null || chiefs.isEmpty()) {
            // Briefly losing track of the boss must not drop a pick; only a long absence does.
            if (++missing > MISSING_RESET) reset();
            return;
        }
        missing = 0;
        tickNow++;

        if (boss.entity.getPose() == Pose.DYING || (boss.hpFraction >= 0 && boss.hpFraction <= 0.0)) {
            reset();
            return;
        }

        Vec3 pos = boss.entity.position();
        Vec3 prev = lastBossPos;
        lastBossPos = pos;
        double dy = prev == null ? 0 : pos.y - prev.y;
        double vx = prev == null ? 0 : pos.x - prev.x;
        double vz = prev == null ? 0 : pos.z - prev.z;

        boolean invisible = boss.entity.isInvisible();
        if (invisible) { invisibleTicks++; visibleTicks = 0; } else { invisibleTicks = 0; visibleTicks++; }

        riseTicks = dy >= RISE_STEP ? riseTicks + 1 : 0;
        if (riseTicks >= 2 && (!active || tickNow - roundStart > 10)) {
            startRound("boss flew up");
            riseTicks = 0;
        } else if (!active && invisibleTicks >= INVISIBLE_START) {
            startRound("boss invisible");
        }
        if (!active) return;

        if (invisible) sawInvisible = true;

        if (lockedId == -1) {
            trackHeading(chiefs, pos, vx, vz);
            if (lockedId == -1) trackColocation(chiefs, pos);
        }

        SlayerBosses.ChiefMob locked = null;
        if (lockedId != -1) {
            for (SlayerBosses.ChiefMob c : chiefs) if (c.id() == lockedId) locked = c;
            if (locked == null || locked.entity == null || locked.entity.isRemoved() || isDead(locked)) {
                endRound();
                return;
            }
        }

        if ((sawInvisible && visibleTicks >= VISIBLE_END) || tickNow - roundStart > ROUND_TIMEOUT) {
            endRound();
            return;
        }

        possessed = locked;
    }

    private static void trackHeading(List<SlayerBosses.ChiefMob> chiefs, Vec3 bp, double vx, double vz) {
        double speed = Math.sqrt(vx * vx + vz * vz);
        if (speed < FLY_SPEED) { headingId = -1; headingCount = 0; return; }

        SlayerBosses.ChiefMob best = null;
        double bestCos = -2, secondCos = -2;
        for (SlayerBosses.ChiefMob c : chiefs) {
            if (c.entity == null || isDead(c)) continue;
            double dx = c.entity.getX() - bp.x, dz = c.entity.getZ() - bp.z;
            double dist = Math.sqrt(dx * dx + dz * dz);
            if (dist < 1.5) continue;
            double cos = (vx * dx + vz * dz) / (speed * dist);
            if (cos > bestCos) { secondCos = bestCos; bestCos = cos; best = c; }
            else if (cos > secondCos) secondCos = cos;
        }
        if (best == null || bestCos < HEADING_COS || bestCos - secondCos < HEADING_MARGIN) {
            headingId = -1; headingCount = 0;
            return;
        }
        if (best.id() == headingId) headingCount++; else { headingId = best.id(); headingCount = 1; }
        if (headingCount >= HEADING_TICKS) {
            lockedId = best.id();
        }
    }

    private static void trackColocation(List<SlayerBosses.ChiefMob> chiefs, Vec3 bp) {
        SlayerBosses.ChiefMob nearest = null;
        double d1 = Double.MAX_VALUE, d2 = Double.MAX_VALUE;
        for (SlayerBosses.ChiefMob c : chiefs) {
            if (c.entity == null || isDead(c)) continue;
            double d = c.entity.position().distanceTo(bp);
            if (d < d1) { d2 = d1; d1 = d; nearest = c; }
            else if (d < d2) d2 = d;
        }
        if (nearest == null || d1 > COLOC_DIST || d2 - d1 < COLOC_GAP) { colocId = -1; colocCount = 0; return; }
        if (nearest.id() == colocId) colocCount++; else { colocId = nearest.id(); colocCount = 1; }
        if (colocCount >= COLOC_TICKS) {
            lockedId = nearest.id();
        }
    }

    private static boolean isDead(SlayerBosses.ChiefMob c) {
        return c.text.contains(" 0/");
    }
}
