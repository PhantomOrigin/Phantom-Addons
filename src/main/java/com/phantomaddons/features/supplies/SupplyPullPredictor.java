package com.phantomaddons.features.supplies;

import com.phantomaddons.PhantomConfig;
import com.phantomaddons.phase.KuudraPhaseTracker;
import com.phantomaddons.utils.PingSource;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Giant;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class SupplyPullPredictor {

    private static final double ROD_RADIUS        = 5.0;
    private static final double BASE_PULL_LENGTH  = 2.0;
    private static final double WALL_CLEARANCE    = 1.85;
    private static final double ZOMBIE_HEIGHT     = 1.95;
    private static final double ZOMBIE_MATCH_SQ   = 4.0;     // same match as SupplyWaypointTracker
    private static final double GIANT_MAX_Y       = 67.0;    // same filter as SupplyWaypointTracker
    private static final double FAIL_SLACK        = 0.6;     // how far short of a pull the real supply may be at its deadline
    private static final double CATCH_UP_DIST     = 0.15;
    private static final int    DEADLINE_EXTRA_TICKS = 10;   // pulls show up 3 to 9 ticks plus the ping after the reel
    private static final int    STOPPED_TICKS     = 4;
    private static final int    MAX_PREDICT_TICKS = 100;
    private static final double EASE_TICKS        = 1.0;
    private static final double CORRECT_TICKS    = 3.0;
    private static final double PULL_GLIDE_TICKS = 4.0;   // the real supply takes about this long to travel a pull
    private static final String BLOCKED_TEXT      = "can't move any further in your direction";

    private static final class Pull {
        double qx, qz;     // where the giant should be once this pull has happened
        double cum;        // distance along the whole predicted path
        int deadline;      // tick by which the real supply should have moved this far
        boolean resolved;
        int horizonTick;   // when the server is expected to read the player's position for this pull
        boolean corrected; // whether the player's real position at that time has been used yet
    }

    private static final class Supply {
        final int id;
        Giant giant;
        double gx, gz;                   // the real giant, as of the last tick
        double ctrDX, ctrDZ, ctrY;       // the supply's centre relative to the giant (and its height)
        double prevGx, prevGz;
        int stationary;

        boolean predicting;
        double q0x, q0z;                 // where the real giant was when the first pull was made
        double predX, predZ;             // where the giant is predicted to end up
        final List<Pull> pulls = new ArrayList<>();
        int lastPullTick;

        boolean easing, easePending;
        double easeStart, easeOffX, easeOffZ;
        double lastFakeX, lastFakeZ;     // where the supply was last drawn, so an ease starts exactly there
        double corrX, corrZ, corrStart, corrDur = CORRECT_TICKS;  // the drawn spot trails the predicted one by this, fading out

        Supply(int id) { this.id = id; }
    }

    private static final Map<Integer, Supply> supplies = new HashMap<>();
    private static Map<Integer, Integer> zombieToGiant = new HashMap<>();
    private static int tickCounter = 0;

    private SupplyPullPredictor() {}

    public static void clear() {
        supplies.clear();
        zombieToGiant = new HashMap<>();
    }

    // -- per tick ------------------------------------------------------------------------------------------------

    public static void tick(Minecraft mc) {
        try {
            tickInner(mc);
        } catch (RuntimeException ex) {
            clear();
        }
    }

    private static void tickInner(Minecraft mc) {
        if (!PhantomConfig.isSupplyPullPredictionEnabled() || mc.level == null || mc.player == null
                || !KuudraPhaseTracker.isSupplyCollectionPhase()) {
            if (!supplies.isEmpty()) clear();
            return;
        }
        tickCounter++;

        List<Giant> giants = new ArrayList<>();
        List<Zombie> zombies = new ArrayList<>();
        for (Entity e : mc.level.entitiesForRendering()) {
            if (e instanceof Giant g) {
                if (g.getY() < GIANT_MAX_Y && !g.isRemoved()) giants.add(g);
            } else if (e instanceof Zombie z && z.isAlive()) {
                zombies.add(z);
            }
        }

        Set<Integer> seen = new HashSet<>();
        Map<Integer, Integer> z2g = new HashMap<>();
        for (Giant g : giants) {
            seen.add(g.getId());
            Supply s = supplies.computeIfAbsent(g.getId(), Supply::new);
            s.giant = g;
            s.gx = g.getX();
            s.gz = g.getZ();

            double angle = (g.getYRot() + 130.0) * Math.PI / 180.0;
            double rx = g.getX() + 0.5 + 3.7 * Math.cos(angle);
            double rz = g.getZ() + 0.5 + 3.7 * Math.sin(angle);
            double sx = 0, sy = 0, sz = 0;
            int count = 0;
            for (Zombie z : zombies) {
                double dx = z.getX() - rx, dz = z.getZ() - rz;
                if (dx * dx + dz * dz > ZOMBIE_MATCH_SQ) continue;
                sx += z.getX(); sy += z.getY(); sz += z.getZ();
                count++;
                z2g.put(z.getId(), g.getId());
            }
            double cx = count > 0 ? sx / count : rx;
            double cz = count > 0 ? sz / count : rz;
            if (count > 0) s.ctrY = sy / count; else if (s.ctrY == 0) s.ctrY = 75.85;
            s.ctrDX = cx - g.getX();
            s.ctrDZ = cz - g.getZ();
        }
        zombieToGiant = z2g;
        supplies.keySet().removeIf(id -> !seen.contains(id));

        for (Supply s : supplies.values()) {
            double moved = Math.hypot(s.gx - s.prevGx, s.gz - s.prevGz);
            s.stationary = moved < 0.005 ? s.stationary + 1 : 0;
            s.prevGx = s.gx;
            s.prevGz = s.gz;
            if (s.predicting) updatePrediction(s);
        }
    }

    private static void updatePrediction(Supply s) {
        correctPulls(s);
        double prog = progress(s, s.gx, s.gz);
        boolean allResolved = true;
        for (Pull p : s.pulls) {
            if (p.resolved) continue;
            if (tickCounter < p.deadline) { allResolved = false; break; }
            if (prog < p.cum - FAIL_SLACK) {   // the server did not carry this pull out
                beginEase(s, "missed_pull", p.cum - prog);
                return;
            }
            p.resolved = true;
        }
        if (Math.hypot(s.gx - s.predX, s.gz - s.predZ) < CATCH_UP_DIST) { beginEase(s, "caught_up", 0); return; }
        if (allResolved && s.stationary >= STOPPED_TICKS) { beginEase(s, "stopped_elsewhere", 0); return; }
        if (tickCounter - s.lastPullTick > MAX_PREDICT_TICKS) beginEase(s, "timeout", 0);
    }

    private static double progress(Supply s, double x, double z) {
        double best = Double.MAX_VALUE, bestArc = 0, arc = 0;
        double px = s.q0x, pz = s.q0z;
        for (Pull p : s.pulls) {
            double sx = p.qx - px, sz = p.qz - pz;
            double len2 = sx * sx + sz * sz;
            double t = len2 < 1e-9 ? 0 : Mth.clamp(((x - px) * sx + (z - pz) * sz) / len2, 0.0, 1.0);
            double cx = px + sx * t, cz = pz + sz * t;
            double d = Math.hypot(x - cx, z - cz);
            if (d < best) { best = d; bestArc = arc + t * Math.sqrt(len2); }
            arc += Math.sqrt(len2);
            px = p.qx; pz = p.qz;
        }
        return bestArc;
    }

    private static void beginEase(Supply s, String reason, double detail) {
        logEnd(s, reason, detail);
        s.predicting = false;
        s.pulls.clear();
        s.easing = true;
        s.easePending = true;
    }

    // -- events ---------------------------------------------------------------------------------------------------

    public static void onPull(Player player, Vec3 bobber) {
        try {
            pull(player, bobber);
        } catch (RuntimeException ignored) {
        }
    }

    private static void pull(Player player, Vec3 bobber) {
        if (!PhantomConfig.isSupplyPullPredictionEnabled()) return;
        if (bobber == null) { logClick("no_ghost", null, null, 0, null, null, 0, 0, null); return; }
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.level instanceof ClientLevel level) || supplies.isEmpty()) { logClick("no_supplies", bobber, null, 0, null, null, 0, 0, null); return; }
        if (!KuudraPhaseTracker.isSupplyCollectionPhase()) return;
        if (!inLava(level, bobber)) { logClick("not_in_lava", bobber, null, 0, null, null, 0, 0, null); return; }

        Supply target = null;
        double bestD = ROD_RADIUS;
        for (Supply s : supplies.values()) {
            double bx = s.predicting ? s.predX : s.gx;
            double bz = s.predicting ? s.predZ : s.gz;
            double d = Math.hypot(bobber.x - (bx + s.ctrDX), bobber.z - (bz + s.ctrDZ));
            if (d <= bestD) { bestD = d; target = s; }
        }
        if (target == null) { logClick("out_of_radius", bobber, null, 0, null, null, 0, 0, null); return; }

        Supply s = target;
        if (!s.predicting) {                       // start from the real supply, with no leftover glide
            s.easing = false;
            s.easePending = false;
            s.pulls.clear();
            s.corrX = s.corrZ = 0.0;
            s.corrDur = PULL_GLIDE_TICKS;
            s.q0x = s.predX = s.gx;
            s.q0z = s.predZ = s.gz;
        }

        double ahead = PhantomConfig.isSupplyPullPredictMovementEnabled()
                ? Mth.clamp(PingSource.get(), 0, 1000) / 2.0 / 50.0 : 0.0;
        Vec3 predictedEyeCache = predictedEye(player, ahead);
        double[] move = pullMove(s, s.predX, s.predZ, predictedEyeCache);
        if (move == null) { logClick("too_close", bobber, s, bestD, player.getEyePosition(), null, ahead, 0, null); return; }
        double step = move[0];
        double nx = move[1];
        double nz = move[2];

        if (wallTooClose(level, nx + s.ctrDX, nz + s.ctrDZ, s.ctrY)) {          // the server will refuse this pull
            logClick("wall", bobber, s, bestD, player.getEyePosition(), predictedEyeCache, ahead, step, new double[]{nx, nz});
            return;
        }

        double prevCum = s.pulls.isEmpty() ? 0.0 : s.pulls.get(s.pulls.size() - 1).cum;
        Pull p = new Pull();
        p.qx = nx;
        p.qz = nz;
        p.cum = prevCum + step;
        p.horizonTick = tickCounter + (int) Math.round(ahead);
        p.corrected = ahead < 0.5;
        int pingTicks = (int) Math.ceil(Mth.clamp(PingSource.get(), 0, 1000) / 50.0);
        p.deadline = tickCounter + pingTicks + DEADLINE_EXTRA_TICKS;
        logClick("predicted", bobber, s, bestD, player.getEyePosition(), predictedEyeCache, ahead, step, new double[]{nx, nz});
        s.pulls.add(p);
        double kGlide = 1.0 - Mth.clamp((tickCounter - s.corrStart) / s.corrDur, 0.0, 1.0);
        s.corrX = s.corrX * kGlide - (nx - s.predX);
        s.corrZ = s.corrZ * kGlide - (nz - s.predZ);
        s.corrStart = tickCounter;
        s.corrDur = PULL_GLIDE_TICKS;
        s.predX = nx;
        s.predZ = nz;
        s.lastPullTick = tickCounter;
        s.predicting = true;
    }

    private static double[] pullMove(Supply s, double bx, double bz, Vec3 eye) {
        double hx = eye.x - (bx + s.ctrDX), hz = eye.z - (bz + s.ctrDZ);
        double hd = Math.hypot(hx, hz);
        if (hd < 0.05) return null;
        double dy = s.ctrY - eye.y;
        double d3 = Math.hypot(hd, dy);
        double length = BASE_PULL_LENGTH * (1.0 + PhantomConfig.getSupplyStrongarmBonusPercent() / 100.0);
        double step = length * hd / d3;            // length * cos(elevation)
        return new double[]{step, bx + hx / hd * step, bz + hz / hd * step};
    }

    private static Vec3 predictedEye(Player player, double ticksAhead) {
        Vec3 eye = player.getEyePosition();
        if (ticksAhead <= 0.0) return eye;
        Minecraft mc = Minecraft.getInstance();
        boolean keys = mc.options.keyUp.isDown() || mc.options.keyDown.isDown()
                || mc.options.keyLeft.isDown() || mc.options.keyRight.isDown();
        Vec3 v = player.getDeltaMovement();
        double vx = v.x, vy = Math.min(v.y, 0.0), vz = v.z;
        boolean ground = player.onGround(), lava = player.isInLava();
        double dx = 0, dy = 0, dz = 0, left = ticksAhead;
        while (left > 1e-6) {
            double f = Math.min(1.0, left);
            left -= f;
            dx += vx * f; dy += vy * f; dz += vz * f;
            if (!keys) {
                double drag = lava ? 0.5 : ground ? 0.546 : 0.91;
                vx *= drag; vz *= drag;
            }
            if (lava) vy = vy * 0.5 - 0.02;
            else if (ground && vy <= 0.0) vy = 0.0;
            else vy = (vy - 0.08) * 0.98;
        }
        return eye.add(dx, dy, dz);
    }

    private static void correctPulls(Supply s) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        Vec3 eye = mc.player.getEyePosition();
        for (int i = 0; i < s.pulls.size(); i++) {
            Pull p = s.pulls.get(i);
            if (p.corrected || tickCounter < p.horizonTick) continue;
            p.corrected = true;
            double bx = i == 0 ? s.q0x : s.pulls.get(i - 1).qx;
            double bz = i == 0 ? s.q0z : s.pulls.get(i - 1).qz;
            double[] move = pullMove(s, bx, bz, eye);
            if (move == null) continue;
            double ddx = move[1] - p.qx, ddz = move[2] - p.qz;
            final int pi = i;
            com.phantomaddons.logging.SupplyInteractionLogger.predictorEvent("pp_corr", o -> {
                o.addProperty("giant", s.id);
                o.addProperty("pull", pi);
                o.addProperty("dx", Math.round(ddx * 1000) / 1000.0);
                o.addProperty("dz", Math.round(ddz * 1000) / 1000.0);
            });
            double k = 1.0 - Mth.clamp((tickCounter - s.corrStart) / s.corrDur, 0.0, 1.0);
            s.corrX = s.corrX * k - ddx;
            s.corrZ = s.corrZ * k - ddz;
            s.corrStart = tickCounter;
            s.corrDur = CORRECT_TICKS;
            for (int j = i; j < s.pulls.size(); j++) {
                s.pulls.get(j).qx += ddx;
                s.pulls.get(j).qz += ddz;
            }
            s.predX += ddx;
            s.predZ += ddz;
            double arc = 0, px = s.q0x, pz = s.q0z;
            for (Pull q : s.pulls) {
                arc += Math.hypot(q.qx - px, q.qz - pz);
                q.cum = arc;
                px = q.qx; pz = q.qz;
            }
        }
    }

    public static void onCast() {
        com.phantomaddons.logging.SupplyInteractionLogger.predictorEvent("pp_click", o -> o.addProperty("reason", "cast_click"));
    }

    private static void logClick(String reason, Vec3 bobber, Supply s, double dist, Vec3 eye, Vec3 eyePred,
                                 double ahead, double step, double[] dest) {
        com.phantomaddons.logging.SupplyInteractionLogger.predictorEvent("pp_click", o -> {
            o.addProperty("reason", reason);
            if (bobber != null) o.add("ghost", com.phantomaddons.logging.SupplyInteractionLogger.vecOf(bobber.x, bobber.y, bobber.z));
            if (s != null) {
                o.addProperty("giant", s.id);
                o.addProperty("dist", Math.round(dist * 1000) / 1000.0);
                o.addProperty("wasPredicting", s.predicting);
                o.add("real", com.phantomaddons.logging.SupplyInteractionLogger.vecOf(s.gx + s.ctrDX, s.ctrY, s.gz + s.ctrDZ));
                o.add("pred", com.phantomaddons.logging.SupplyInteractionLogger.vecOf(s.predX + s.ctrDX, s.ctrY, s.predZ + s.ctrDZ));
            }
            if (eye != null) o.add("eye", com.phantomaddons.logging.SupplyInteractionLogger.vecOf(eye.x, eye.y, eye.z));
            if (eyePred != null) o.add("eyePred", com.phantomaddons.logging.SupplyInteractionLogger.vecOf(eyePred.x, eyePred.y, eyePred.z));
            o.addProperty("ahead", Math.round(ahead * 100) / 100.0);
            o.addProperty("step", Math.round(step * 1000) / 1000.0);
            if (dest != null) o.add("dest", com.phantomaddons.logging.SupplyInteractionLogger.vecOf(dest[0] + s.ctrDX, s.ctrY, dest[1] + s.ctrDZ));
        });
    }

    private static void logEnd(Supply s, String reason, double detail) {
        int pullCount = s.pulls.size();
        com.phantomaddons.logging.SupplyInteractionLogger.predictorEvent("pp_end", o -> {
            o.addProperty("reason", reason);
            o.addProperty("detail", Math.round(detail * 1000) / 1000.0);
            o.addProperty("giant", s.id);
            o.addProperty("pulls", pullCount);
            o.addProperty("age", tickCounter - s.lastPullTick);
            o.add("real", com.phantomaddons.logging.SupplyInteractionLogger.vecOf(s.gx + s.ctrDX, s.ctrY, s.gz + s.ctrDZ));
            o.add("pred", com.phantomaddons.logging.SupplyInteractionLogger.vecOf(s.predX + s.ctrDX, s.ctrY, s.predZ + s.ctrDZ));
            o.addProperty("error", Math.round(Math.hypot(s.gx - s.predX, s.gz - s.predZ) * 1000) / 1000.0);
        });
    }

    public static void onChat(String raw) {
        if (supplies.isEmpty() || raw == null) return;
        if (!raw.toLowerCase(java.util.Locale.ROOT).contains(BLOCKED_TEXT)) return;
        for (Supply s : supplies.values()) {
            if (s.predicting) beginEase(s, "blocked_message", 0);
        }
    }

    private static boolean inLava(ClientLevel level, Vec3 pos) {
        BlockPos bp = BlockPos.containing(pos.x, pos.y, pos.z);
        for (int dy = 0; dy >= -2; dy--) {
            if (level.getFluidState(bp.offset(0, dy, 0)).is(FluidTags.LAVA)) return true;
        }
        return false;
    }

    private static boolean wallTooClose(ClientLevel level, double cx, double cz, double y0) {
        int r = (int) Math.ceil(WALL_CLEARANCE);
        int yLo = Mth.floor(y0), yHi = (int) Math.ceil(y0 + ZOMBIE_HEIGHT) - 1;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int x = Mth.floor(cx) - r; x <= Mth.floor(cx) + r; x++) {
            for (int z = Mth.floor(cz) - r; z <= Mth.floor(cz) + r; z++) {
                double dx = Math.max(Math.max(x - cx, 0), cx - (x + 1));
                double dz = Math.max(Math.max(z - cz, 0), cz - (z + 1));
                if (Math.hypot(dx, dz) >= WALL_CLEARANCE) continue;
                for (int y = yLo; y <= yHi; y++) {
                    pos.set(x, y, z);
                    if (!level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()) return true;
                }
            }
        }
        return false;
    }

    public static double[] pendingShift(Giant g) {
        if (supplies.isEmpty()) return null;
        Supply s = supplies.get(g.getId());
        if (s == null || !s.predicting) return null;
        return new double[]{s.predX - s.gx, s.predZ - s.gz};
    }

    // -- drawing --------------------------------------------------------------------------------------------------

    public static double[] renderOffset(Entity e, float partial) {
        if (supplies.isEmpty()) return null;
        try {
            Integer gid = e instanceof Giant ? Integer.valueOf(e.getId())
                    : e instanceof Zombie ? zombieToGiant.get(e.getId()) : null;
            if (gid == null) return null;
            Supply s = supplies.get(gid);
            if (s == null || s.giant == null) return null;
            Vec3 at = s.giant.getPosition(partial);
            return offset(s, partial, at.x, at.z, true);
        } catch (RuntimeException ex) {
            return null;
        }
    }

    public static AABB shiftBox(Zombie z, AABB box, float partial) {
        double[] off = tickOffset(z, partial);
        return off == null ? box : box.move(off[0], 0.0, off[1]);
    }

    public static Vec3 shiftPos(Zombie z, Vec3 pos, float partial) {
        double[] off = tickOffset(z, partial);
        return off == null ? pos : pos.add(off[0], 0.0, off[1]);
    }

    private static double[] tickOffset(Zombie z, float partial) {
        if (supplies.isEmpty()) return null;
        try {
            Integer gid = zombieToGiant.get(z.getId());
            Supply s = gid == null ? null : supplies.get(gid);
            if (s == null) return null;
            return offset(s, partial, s.gx, s.gz, false);
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private static double[] offset(Supply s, float partial, double ix, double iz, boolean commit) {
        double now = tickCounter + partial;
        if (s.predicting) {
            double k = 1.0 - Mth.clamp((now - s.corrStart) / s.corrDur, 0.0, 1.0);
            double fx = s.predX + s.corrX * k, fz = s.predZ + s.corrZ * k;
            if (commit) { s.lastFakeX = fx; s.lastFakeZ = fz; }
            return new double[]{fx - ix, fz - iz};
        }
        if (!s.easing) return null;
        if (s.easePending) {
            if (!commit) return new double[]{s.lastFakeX - ix, s.lastFakeZ - iz};
            s.easeOffX = s.lastFakeX - ix;
            s.easeOffZ = s.lastFakeZ - iz;
            s.easeStart = now;
            s.easePending = false;
        }
        double e = Mth.clamp((now - s.easeStart) / EASE_TICKS, 0.0, 1.0);
        if (e >= 1.0) {
            if (commit) s.easing = false;
            return null;
        }
        double k = 1.0 - e * e * (3.0 - 2.0 * e);   // smoothstep, so it starts and stops softly
        double ox = s.easeOffX * k, oz = s.easeOffZ * k;
        if (commit) { s.lastFakeX = ix + ox; s.lastFakeZ = iz + oz; }
        return new double[]{ox, oz};
    }
}
