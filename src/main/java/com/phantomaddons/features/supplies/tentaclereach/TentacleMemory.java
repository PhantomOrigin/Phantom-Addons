package com.phantomaddons.features.supplies.tentaclereach;

import com.phantomaddons.PhantomConfig;
import com.phantomaddons.features.supplies.tentaclewarn.TentacleGrabWarning;
import com.phantomaddons.phase.KuudraPhaseTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
//? if <26.2 {
/*import net.minecraft.world.entity.monster.Slime;
*///?} else {
import net.minecraft.world.entity.monster.cubemob.AbstractCubeMob;
//?}
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class TentacleMemory {

    private static final int    KUUDRA_SIZE = 30;
    private static final double TRACK_DISTANCE = 60.0;
    private static final long   STALE_TICKS = 40;
    private static final double MOVE_EPS = 1.0e-3;
    private static final double LUNGE_EPS = 0.02;
    private static final double LUNGE_JUDGE_DISTANCE = 0.15;   // how far it must have gone before its direction is read
    private static final double AIM = 0.98;                    // cosine between its heading and the direction to a player
    private static final int    DOWN_TICKS_TO_LEAVE = 5;
    private static final int    STILL_TICKS = 2;   // this long without moving after rising and it's at its top

    private static final class Cube {
        final double x, z;          // where it first appeared, which is where its sphere stays
        Vec3 last, lungeFrom;
        long lastSeenTick;
        boolean rose, judged, leaving;
        int downTicks, stillTicks;

        Cube(Vec3 at, long tick) { x = at.x; z = at.z; last = at; lastSeenTick = tick; }
    }

    private static final Map<UUID, Cube> cubes = new HashMap<>();
    private static final Set<String> beats = new HashSet<>();   // "winner>loser"
    private static long tickCount;

    private TentacleMemory() {}

    public static boolean hasBeaten(double winnerX, double winnerZ, double loserX, double loserZ) {
        return beats.contains(key(winnerX, winnerZ, loserX, loserZ));
    }

    public static void reset() {
        cubes.clear();
        beats.clear();
    }

    public static void tick(Minecraft client) {
        tickCount++;
        if (!(PhantomConfig.isTentacleGrabWarningEnabled() || PhantomConfig.isCancelArrowsEnabled())
                || client.player == null || client.level == null || !KuudraPhaseTracker.isSupplyCollectionPhase()) {
            reset();
            return;
        }
        for (Entity e : client.level.entitiesForRendering()) {
            if (!(e instanceof AbstractCubeMob mob)) continue;
            if (mob.getSize() == KUUDRA_SIZE || !mob.isInvisible()) continue;
            if (mob.hasCustomName() && mob.getCustomName() != null && !mob.getCustomName().getString().isBlank()) continue;
            if (Math.hypot(mob.getX() - client.player.getX(), mob.getZ() - client.player.getZ()) > TRACK_DISTANCE) continue;
            update(client, mob);
        }
        Iterator<Cube> it = cubes.values().iterator();
        while (it.hasNext()) if (tickCount - it.next().lastSeenTick > STALE_TICKS) it.remove();
    }

    private static void update(Minecraft client, AbstractCubeMob mob) {
        Vec3 p = mob.position();
        Cube c = cubes.get(mob.getUUID());
        if (c == null) {
            if (!TentacleReach.isBridgeAnimation(p.x, p.z) && KnownTentacleSpots.isKnown(p.x, p.z)) cubes.put(mob.getUUID(), new Cube(p, tickCount));
            return;
        }
        c.lastSeenTick = tickCount;
        double horizontal = Math.hypot(p.x - c.last.x, p.z - c.last.z), dy = p.y - c.last.y;
        c.stillTicks = horizontal <= MOVE_EPS && Math.abs(dy) <= MOVE_EPS ? c.stillTicks + 1 : 0;
        if (horizontal > LUNGE_EPS) {
            if (c.lungeFrom == null) c.lungeFrom = c.last;
            c.downTicks = 0;
        } else if (dy > MOVE_EPS) {
            c.lungeFrom = null;               // rising again, so its next lunge is a new grab
            c.rose = true;
            c.judged = c.leaving = false;
            c.downTicks = 0;
        } else if (dy < -MOVE_EPS && ++c.downTicks >= DOWN_TICKS_TO_LEAVE) {
            c.leaving = true;
        }
        c.last = p;

        if (c.lungeFrom != null && !c.judged && Math.hypot(p.x - c.lungeFrom.x, p.z - c.lungeFrom.z) >= LUNGE_JUDGE_DISTANCE) {
            c.judged = true;
            judge(client, c, p.x - c.lungeFrom.x, p.z - c.lungeFrom.z);
        }
    }

    private static void judge(Minecraft client, Cube grabber, double headingX, double headingZ) {
        Player target = null;
        double best = AIM;
        for (Player player : client.level.players()) {
            if (player.getUUID().version() != 4) continue;   // the server's NPCs aren't real players
            double dx = player.getX() - grabber.lungeFrom.x, dz = player.getZ() - grabber.lungeFrom.z;
            double length = Math.hypot(dx, dz) * Math.hypot(headingX, headingZ);
            if (length < 1.0e-9) continue;
            double aim = (dx * headingX + dz * headingZ) / length;
            if (aim >= best && reaches(grabber, player)) {
                best = aim;
                target = player;
            }
        }
        if (target == null) return;
        for (Cube other : cubes.values()) {
            if (other == grabber || !couldGrab(other) || !reaches(other, target)) continue;
            if (Math.round(other.x) == Math.round(grabber.x) && Math.round(other.z) == Math.round(grabber.z)) continue;
            beats.add(key(grabber.x, grabber.z, other.x, other.z));
            beats.remove(key(other.x, other.z, grabber.x, grabber.z));
        }
    }

    private static boolean couldGrab(Cube c) {
        if (c.leaving) return false;
        return c.lungeFrom != null
                || c.stillTicks >= STILL_TICKS && (c.rose || TentacleGrabWarning.isRestOnlyHeight(c.last.y));
    }

    private static boolean reaches(Cube c, Player player) {
        double flat = Math.hypot(player.getX() - c.x, player.getZ() - c.z), up = player.getY() - TentacleReach.CENTER_Y;
        return flat * flat + up * up <= TentacleReach.RADIUS * TentacleReach.RADIUS;
    }

    private static String key(double winnerX, double winnerZ, double loserX, double loserZ) {
        return Math.round(winnerX) + "," + Math.round(winnerZ) + ">" + Math.round(loserX) + "," + Math.round(loserZ);
    }
}
