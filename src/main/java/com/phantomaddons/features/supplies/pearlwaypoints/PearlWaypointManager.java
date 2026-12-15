package com.phantomaddons.features.supplies.pearlwaypoints;

import com.phantomaddons.PhantomConfig;
import com.phantomaddons.PhantomAddons;
import com.phantomaddons.features.supplies.SupplyTracker;
import com.phantomaddons.features.supplies.TrajectorySolver;
import com.phantomaddons.features.supplies.doublepearl.DoublePearlCoords;
import com.phantomaddons.features.supplies.nopre.NoPre;
import com.phantomaddons.features.supplies.waypointlines.WaypointLines;
import com.phantomaddons.phase.KuudraPhaseTracker;
import com.phantomaddons.phase.KuudraPhaseTracker.Phase;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

public final class PearlWaypointManager {

    public  static final double WAYPOINT_DIST       = 50.0;
    private static final double CORNER_OFFSET       = 0.9;
    private static final double RECOMPUTE_THRESHOLD = 0.0025000000000000005;

    private static volatile List<PearlWaypointState> snapshot       = Collections.emptyList();
    private static volatile boolean                  trackingPickup = false;
    private static volatile long                     pickupStartMs  = -1L;
    private static          Vec3                     lastPearlSpawn = null;

    private static final long                        PICKUP_STEP_MS = 250L;
    private static volatile long                     pickupBaseMs   = -1L;
    private static volatile long                     pickupBaseAtMs = -1L;

    private static final Map<PickupLocation, Vec3> doublePearlLandings = new EnumMap<>(PickupLocation.class);

    private PearlWaypointManager() {}

    public static List<PearlWaypointState> getSnapshot()      { return snapshot; }
    public static boolean                  isTrackingPickup() { return trackingPickup; }

    public static long getPickupElapsedMs() {
        long start = pickupStartMs;
        return trackingPickup && start >= 0L ? System.currentTimeMillis() - start : -1L;
    }

    public static void onPickupProgress(int percent) {
        long duration = PhantomConfig.getPickupDurationMs();
        double raw    = Math.max(0, Math.min(100, percent)) / 100.0 * duration;
        pickupBaseMs   = duration % PICKUP_STEP_MS == 0
                ? Math.round(raw / PICKUP_STEP_MS) * PICKUP_STEP_MS
                : Math.round(raw);
        pickupBaseAtMs = System.currentTimeMillis();
    }

    private static long serverElapsedMs(long now) {
        long base = pickupBaseMs;
        long at   = pickupBaseAtMs;
        if (base < 0L || at < 0L) return now - pickupStartMs;
        return base + Math.max(0L, Math.min(PICKUP_STEP_MS, now - at));
    }

    public static void onPickupStart(int percent) {
        if (!trackingPickup) {
            trackingPickup = true;
            pickupStartMs  = System.currentTimeMillis();
            pickupBaseMs   = -1L;
            pickupBaseAtMs = -1L;
            WaypointLines.resetPearlThrowCount();
            PhantomAddons.LOGGER.info("[PearlWaypoint] Pickup started ({}%)", percent);
        }
    }

    public static void onPickupEnd() {
        trackingPickup = false;
        pickupStartMs  = -1L;
        pickupBaseMs   = -1L;
        pickupBaseAtMs = -1L;
        PhantomAddons.LOGGER.info("[PearlWaypoint] Pickup ended");
    }

    public static void reset() {
        snapshot       = Collections.emptyList();
        trackingPickup = false;
        pickupStartMs  = -1L;
        pickupBaseMs   = -1L;
        pickupBaseAtMs = -1L;
        lastPearlSpawn = null;
        NoPre.reset();
        SupplyTracker.reset();
        DoublePearlCoords.reset();
        doublePearlLandings.clear();
    }

    public static void tickUpdate() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        if (!KuudraPhaseTracker.isSupplyCollectionPhase()) {
            snapshot = Collections.emptyList();
            return;
        }
        if (KuudraPhaseTracker.getPhase() == Phase.SUPPLIES) SupplyTracker.tick();
        Vec3 spawn     = pearlSpawnPos(mc);
        lastPearlSpawn = spawn;
        rebuildSnapshot(spawn, mc.player.getEyePosition());
    }

    public static void frameUpdate() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        if (!KuudraPhaseTracker.isSupplyCollectionPhase()) return;
        Vec3 spawn = pearlSpawnPos(mc);
        if (lastPearlSpawn != null
                && lastPearlSpawn.distanceToSqr(spawn) < RECOMPUTE_THRESHOLD) {
            refreshTimers();
        } else {
            lastPearlSpawn = spawn;
            rebuildSnapshot(spawn, mc.player.getEyePosition());
        }
    }

    public static long computeThrowForFlight(long flightMs) {
        return computeThrowIn(flightMs);
    }

    public static Vec3 pearlSpawnPos(Minecraft mc) {
        return new Vec3(mc.player.getX(), mc.player.getY() + 1.6, mc.player.getZ());
    }

    private static void rebuildSnapshot(Vec3 spawn, Vec3 eye) {
        if (KuudraPhaseTracker.isBallistaSupplyPhase()) {
            rebuildBallistaSnapshot(spawn, eye);
            return;
        }
        PickupLocation myPickup   = PickupLocation.closest(eye);
        PearlLocation  myTarget   = resolveMyTarget(myPickup);
        boolean        hasMyTarget = myTarget != null && !SupplyTracker.isCompleted(myTarget);

        List<PearlWaypointState> next = new ArrayList<>();

        for (PearlLocation loc : PearlLocation.values()) {
            if (SupplyTracker.isCompleted(loc)) continue;
            boolean isMyTarget = (loc == myTarget);
            if (isMyTarget || PhantomConfig.isShowAllWaypoints() || !hasMyTarget)
                addLocationEntries(loc, loc.landingPos, loc.targetPos, spawn, isMyTarget, next);
        }

        if (PhantomConfig.isPearlDoubleEnabled()) {
            rebuildDoublePearls(myPickup, spawn, next);
        }

        snapshot = Collections.unmodifiableList(next);
    }

    private static void rebuildBallistaSnapshot(Vec3 spawn, Vec3 eye) {
        Vec3 landing = BallistaTarget.closestLanding(eye);
        List<PearlWaypointState> next = new ArrayList<>();
        addLocationEntries(null, landing, landing.add(0, 0.2, 0), spawn, true, next);
        snapshot = Collections.unmodifiableList(next);
    }

    private static void addLocationEntries(PearlLocation loc, Vec3 landing, Vec3 aim, Vec3 spawn,
                                           boolean isMyTarget, List<PearlWaypointState> out) {
        TrajectorySolver.SolveResult flatResult = null;
        int sizeBefore = out.size();

        if (PhantomConfig.isPearlFlatEnabled()) {
            flatResult = TrajectorySolver.solveFlat(spawn, aim);
            if (flatResult == null && PhantomConfig.isPearlSkyEnabled()) {
                TrajectorySolver.SolveResult fallback =
                        TrajectorySolver.solveSky(spawn, aim);
                if (fallback != null) out.add(buildState(loc, landing, aim, spawn, fallback, false, isMyTarget));
            } else if (flatResult != null) {
                out.add(buildState(loc, landing, aim, spawn, flatResult, false, isMyTarget));
            }
        }

        if (PhantomConfig.isPearlSkyEnabled()) {
            TrajectorySolver.SolveResult skyResult =
                    TrajectorySolver.solveSky(spawn, aim);
            if (skyResult != null && skyResult.isSky()
                    && !(flatResult == null && PhantomConfig.isPearlFlatEnabled())) {
                out.add(buildState(loc, landing, aim, spawn, skyResult, false, isMyTarget));
            }
        }

        if (out.size() == sizeBefore) {
            Vec3 fallDir = directionalFallbackAim(spawn, aim);
            if (fallDir != null) {
                long flightMs = TrajectorySolver.estimateFlightMs(spawn, fallDir, aim);
                long throwIn  = computeThrowIn(flightMs > 0 ? flightMs : 0);
                out.add(new PearlWaypointState(loc, landing, aim, fallDir, new Vec3[4],
                        false, false, isMyTarget, flightMs, throwIn));
            }
        }
    }

    private static Vec3 directionalFallbackAim(Vec3 spawn, Vec3 target) {
        double dx    = target.x - spawn.x;
        double dz    = target.z - spawn.z;
        double horiz = Math.hypot(dx, dz);
        if (horiz < 0.001) return null;
        double cos45 = Math.sqrt(0.5);
        return new Vec3(cos45 * dx / horiz, cos45, cos45 * dz / horiz);
    }

    private static PearlWaypointState buildState(PearlLocation loc, Vec3 landing, Vec3 aim, Vec3 spawn,
                                                 TrajectorySolver.SolveResult result,
                                                 boolean isDouble, boolean isMyTarget) {
        Vec3   centre  = aim;
        Vec3[] corners = {
                centre.add(-CORNER_OFFSET, 0, -CORNER_OFFSET),
                centre.add( CORNER_OFFSET, 0, -CORNER_OFFSET),
                centre.add( CORNER_OFFSET, 0,  CORNER_OFFSET),
                centre.add(-CORNER_OFFSET, 0,  CORNER_OFFSET),
        };
        Vec3[] cornerAimDirs = new Vec3[4];
        for (int i = 0; i < 4; i++) {
            TrajectorySolver.SolveResult r = result.isSky()
                    ? TrajectorySolver.solveSky (spawn, corners[i])
                    : TrajectorySolver.solveFlat(spawn, corners[i]);
            if (r != null) cornerAimDirs[i] = r.aimDir();
        }
        long flight  = isDouble
                ? result.flightMs() + Math.round(PhantomConfig.getDoublePearlDelayS() * 1000L)
                : result.flightMs();
        long throwIn = computeThrowIn(flight);
        return new PearlWaypointState(loc, landing, aim, result.aimDir(), cornerAimDirs,
                result.isSky(), isDouble, isMyTarget, flight, throwIn);
    }

    private static void rebuildDoublePearls(PickupLocation pickup, Vec3 spawn,
                                            List<PearlWaypointState> out) {
        if (pickup == PickupLocation.SLASH) {
            addDoublePearlToPosition(
                    PickupLocation.SQUARE,
                    findDisplayLocForPickup(PickupLocation.SQUARE),
                    spawn, out, true);

            if (!SupplyTracker.isCompleted(PearlLocation.X_CANNON)) {
                addDoublePearlToPosition(
                        PickupLocation.X_CANNON,
                        PearlLocation.X_CANNON,
                        spawn, out, false);
            }
        } else if (pickup == PickupLocation.EQUALS) {
            if (!SupplyTracker.isCompleted(PearlLocation.SHOP)) {
                addDoublePearlToPosition(
                        PickupLocation.SHOP,
                        PearlLocation.SHOP,
                        spawn, out, true);
            }
        }
    }

    private static PearlLocation findDisplayLocForPickup(PickupLocation pickup) {
        Vec3          pos      = pickup.position;
        PearlLocation best     = PearlLocation.values()[0];
        double        bestDist = Double.MAX_VALUE;
        for (PearlLocation loc : PearlLocation.values()) {
            double d = loc.landingPos.distanceToSqr(pos);
            if (d < bestDist) { bestDist = d; best = loc; }
        }
        return best;
    }

    private static void addDoublePearlToPosition(PickupLocation targetPickup,
                                                 PearlLocation  displayLoc,
                                                 Vec3 spawn,
                                                 List<PearlWaypointState> out,
                                                 boolean isHighlighted) {
        Vec3 target = doublePearlLandings.computeIfAbsent(targetPickup,
                p -> DoublePearlCoords.findValidLandingNear(p.position));

        TrajectorySolver.SolveResult r = TrajectorySolver.solveSky(spawn, target);
        boolean isSky = true;
        if (r == null) {
            r = TrajectorySolver.solveFlat(spawn, target);
            isSky = false;
        }

        long delayMs = Math.round(PhantomConfig.getDoublePearlDelayS() * 1000L);

        if (r == null) {
            Vec3 fallDir = directionalFallbackAim(spawn, target);
            if (fallDir == null) return;
            long flightMs = TrajectorySolver.estimateFlightMs(spawn, fallDir, target);
            long flight   = (flightMs > 0 ? flightMs : 0) + delayMs;
            long throwIn  = computeThrowIn(flight);
            out.add(new PearlWaypointState(displayLoc, displayLoc.landingPos, displayLoc.targetPos, fallDir, new Vec3[4],
                    false, true, isHighlighted, flight, throwIn));
            return;
        }

        Vec3[] corners = {
                target.add(-CORNER_OFFSET, 0, -CORNER_OFFSET),
                target.add( CORNER_OFFSET, 0, -CORNER_OFFSET),
                target.add( CORNER_OFFSET, 0,  CORNER_OFFSET),
                target.add(-CORNER_OFFSET, 0,  CORNER_OFFSET),
        };
        Vec3[] cornerAimDirs = new Vec3[4];
        for (int i = 0; i < 4; i++) {
            TrajectorySolver.SolveResult cr = isSky
                    ? TrajectorySolver.solveSky (spawn, corners[i])
                    : TrajectorySolver.solveFlat(spawn, corners[i]);
            if (cr != null) cornerAimDirs[i] = cr.aimDir();
        }

        long flight  = r.flightMs() + delayMs;
        long throwIn = computeThrowIn(flight);
        out.add(new PearlWaypointState(displayLoc, displayLoc.landingPos, displayLoc.targetPos, r.aimDir(), cornerAimDirs,
                isSky, true, isHighlighted, flight, throwIn));
    }

    private static void refreshTimers() {
        List<PearlWaypointState> cur = snapshot;
        if (cur.isEmpty()) return;
        List<PearlWaypointState> updated = new ArrayList<>(cur.size());
        for (PearlWaypointState s : cur) {
            long throwIn = computeThrowIn(s.optimalFlightMs());
            updated.add(new PearlWaypointState(
                    s.target(), s.landingPos(), s.aimPos(), s.centerAimDir(), s.cornerAimDirs(),
                    s.isSky(), s.isDouble(), s.isMyTarget(),
                    s.optimalFlightMs(), throwIn));
        }
        snapshot = Collections.unmodifiableList(updated);
    }

    private static long computeThrowIn(long flightMs) {
        if (flightMs < 0L) return Long.MAX_VALUE;
        long pickupDuration = PhantomConfig.getPickupDurationMs();
        long ping           = com.phantomaddons.utils.PingSource.get();
        if (trackingPickup && pickupStartMs >= 0L) {
            return pickupDuration - serverElapsedMs(System.currentTimeMillis()) - flightMs - ping;
        }
        return Math.min(pickupDuration - flightMs - ping, Long.MAX_VALUE - 1);
    }

    private static PearlLocation resolveMyTarget(PickupLocation pickup) {
        return pickup == PickupLocation.SQUARE
                ? NoPre.getMissingLocation()
                : pickup.pearlTarget;
    }

    private static PearlLocation closestPearlLocation(Vec3 pos) {
        PearlLocation best     = null;
        double        bestDist = Double.MAX_VALUE;
        for (PearlLocation loc : PearlLocation.values()) {
            double d = loc.landingPos.distanceToSqr(pos);
            if (d < bestDist) { bestDist = d; best = loc; }
        }
        return best;
    }
}