package com.phantomaddons.features.supplies.cancelarrows;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.phantomaddons.PhantomConfig;
import com.phantomaddons.features.supplies.pearlwaypoints.PearlWaypointManager;
import com.phantomaddons.features.supplies.tentaclereach.KnownTentacleSpots;
import com.phantomaddons.features.supplies.tentaclereach.TentacleMemory;
import com.phantomaddons.features.supplies.tentaclereach.TentacleReach;
import com.phantomaddons.features.supplies.tentaclewarn.TentacleGrabWarning;
import com.phantomaddons.phase.KuudraPhaseTracker;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
//? if <26.2 {
/*import net.minecraft.client.renderer.MultiBufferSource;
*///?} else {
import net.minecraft.client.renderer.SubmitNodeCollector;
import com.phantomaddons.utils.WorldRenderCollector;
//?}
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
//? if <26.2 {
/*import net.minecraft.world.entity.monster.Slime;
*///?} else {
import net.minecraft.world.entity.monster.cubemob.AbstractCubeMob;
//?}
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class CancelArrowOverlay {

    private static final int    KUUDRA_SIZE = 30;
    private static final double TRACK_DISTANCE = 60.0;
    private static final double MOVE_EPS = 1.0e-3, LUNGE_EPS = 0.02;
    private static final int    DOWN_TICKS_TO_LEAVE = 5;
    private static final int    STALE_TICKS = 40;
    private static final double RISE_SPEED = 2.21;
    private static final double WAITING_READY_TICKS = 40;    // a tentacle that hasn't started rising
    private static final double READY_MARGIN_TICKS = 2;      // a tentacle ready this much later than another can't be the one to grab
    private static final int    STILL_TICKS = 3;             // this long without moving and it has stopped rising
    private static final int    GROUND_TOP = 80, GROUND_BOTTOM = 55;
    private static final long   GROUND_REFRESH_MS = 2000;
    private static final double FACE_AWAY = 180, FACE_AWAY_BONUS = 1.07;

    private static final class Cube {
        final double x, z, startY;
        double lastX, lastY, lastZ;
        boolean rose, lunged, leaving;
        int downTicks, stillTicks, lastSeen;

        Cube(Vec3 at, int tick) {
            x = lastX = at.x; z = lastZ = at.z; startY = lastY = at.y; lastSeen = tick;
        }
    }

    private record Arrow(double x, double y, double z, double dirX, double dirZ, int r, int g, int b) {}

    private static final Map<UUID, Cube> cubes = new HashMap<>();
    private static final Map<Long, double[]> ground = new HashMap<>();   // column -> {standing height or NaN, when looked up}
    private static Map<String, int[]> cancels;                            // "x z y bx bz" -> {facing, chance in thousandths, attempts}
    private static Map<String, Map<Integer, Integer>> grabs;              // "x z bx bz" -> rest height -> grabs
    private static List<Arrow> arrows = List.of();
    private static int lastTick = -1;

    private CancelArrowOverlay() {}

    public static void render(PoseStack matrices, Camera camera) {
        Minecraft mc = Minecraft.getInstance();
        if (!PhantomConfig.isCancelArrowsEnabled() || mc.level == null || mc.player == null
                || !KuudraPhaseTracker.isSupplyCollectionPhase()) {
            cubes.clear();
            ground.clear();
            arrows = List.of();
            lastTick = -1;
            return;
        }
        if (mc.player.tickCount != lastTick) {   // once a tick is enough
            lastTick = mc.player.tickCount;
            track(mc);
            if (PearlWaypointManager.getPickupElapsedMs() < 0) arrows = arrowsAround(mc);
        }
        if (arrows.isEmpty()) return;

        Vec3 cam = camera.position();
        Matrix4f m = new Matrix4f(matrices.last().pose());
        List<Arrow> now = arrows;

        //? if <26.2 {
        /*MultiBufferSource.BufferSource imm = mc.renderBuffers().bufferSource();
        draw(imm.getBuffer(RenderTypes.debugQuads()), m, cam, now);
        imm.endBatch();
        *///?} else {
        SubmitNodeCollector collector = WorldRenderCollector.get();
        if (collector == null) return;
        matrices.pushPose();
        matrices.translate(now.get(0).x() - cam.x, now.get(0).y() - cam.y, now.get(0).z() - cam.z);
        collector.submitCustomGeometry(matrices, RenderTypes.debugQuads(), (pose, vc) -> draw(vc, m, cam, now));
        matrices.popPose();
        //?}
    }

    // ── The tentacles around you ──────────────────────────────────────────────

    private static void track(Minecraft mc) {
        int tick = mc.player.tickCount;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof AbstractCubeMob mob)) continue;
            if (mob.getSize() == KUUDRA_SIZE || !mob.isInvisible()) continue;
            if (mob.hasCustomName() && mob.getCustomName() != null && !mob.getCustomName().getString().isBlank()) continue;
            if (Math.hypot(mob.getX() - mc.player.getX(), mob.getZ() - mc.player.getZ()) > TRACK_DISTANCE) continue;

            Cube c = cubes.get(mob.getUUID());
            if (c == null) {
                if (!TentacleReach.isBridgeAnimation(mob.getX(), mob.getZ()) && KnownTentacleSpots.isKnown(mob.getX(), mob.getZ())) cubes.put(mob.getUUID(), new Cube(mob.position(), tick));
                continue;
            }
            c.lastSeen = tick;
            double horizontal = Math.hypot(mob.getX() - c.lastX, mob.getZ() - c.lastZ), dy = mob.getY() - c.lastY;
            c.stillTicks = horizontal <= MOVE_EPS && Math.abs(dy) <= MOVE_EPS ? c.stillTicks + 1 : 0;
            if (horizontal > LUNGE_EPS) {
                c.lunged = true;
                c.downTicks = 0;                        // moving sideways: its arrows stay where the tentacle is
            } else if (dy > MOVE_EPS) {
                c.rose = true;
                c.lunged = c.leaving = false;
                c.downTicks = 0;
            } else if (dy < -MOVE_EPS && ++c.downTicks >= DOWN_TICKS_TO_LEAVE) {
                c.leaving = true;                       // sinking straight down on the spot
            }
            c.lastX = mob.getX(); c.lastY = mob.getY(); c.lastZ = mob.getZ();
        }
        Iterator<Cube> it = cubes.values().iterator();
        while (it.hasNext()) if (tick - it.next().lastSeen > STALE_TICKS) it.remove();
    }

    private static double restHeight(Cube c) {
        double rest = TentacleGrabWarning.restHeightFor(c.startY);
        if (Double.isNaN(rest) && c.rose) rest = TentacleGrabWarning.restHeightAbove(c.lastY);
        if (Double.isNaN(rest) && TentacleGrabWarning.isRestOnlyHeight(c.lastY)) rest = c.lastY;
        return rest;
    }

    private static double readyIn(Cube c) {
        if (c.lunged) return 0;
        if (c.rose) {
            double rest = restHeight(c);
            return c.stillTicks >= STILL_TICKS || Double.isNaN(rest) ? 0 : Math.max(0, rest - c.lastY) / RISE_SPEED;
        }
        return TentacleGrabWarning.isRestOnlyHeight(c.lastY) ? 0 : WAITING_READY_TICKS;
    }

    // ── Which arrow goes where ────────────────────────────────────────────────

    private static List<Arrow> arrowsAround(Minecraft mc) {
        load();
        List<Arrow> out = new ArrayList<>();
        if (cubes.isEmpty()) return out;
        int px = (int) Math.floor(mc.player.getX()), pz = (int) Math.floor(mc.player.getZ());
        int radius = PhantomConfig.getCancelArrowsRange();   // arrows are drawn this far around you
        for (int bx = px - radius; bx <= px + radius; bx++) {
            for (int bz = pz - radius; bz <= pz + radius; bz++) {
                if ((bx - px) * (bx - px) + (bz - pz) * (bz - pz) > radius * radius) continue;
                double top = standingHeight(mc.level, bx, bz);
                if (Double.isNaN(top)) continue;
                Cube threat = mostLikely(bx, top, bz);
                if (threat != null) out.add(arrow(threat, bx, top, bz));
            }
        }
        return out;
    }

    private static Cube mostLikely(int bx, double top, int bz) {
        List<Cube> inReach = new ArrayList<>();
        double earliest = Double.MAX_VALUE;
        for (Cube c : cubes.values()) {
            if (c.leaving) continue;
            double flat = Math.hypot(bx + 0.5 - c.x, bz + 0.5 - c.z), up = top - TentacleReach.CENTER_Y;
            if (flat * flat + up * up > TentacleReach.RADIUS * TentacleReach.RADIUS) continue;
            inReach.add(c);
            earliest = Math.min(earliest, readyIn(c));
        }
        double latest = earliest + READY_MARGIN_TICKS;
        inReach.removeIf(c -> readyIn(c) > latest);
        Cube best = null;
        double[] bestRank = null;
        for (Cube c : inReach) {
            int passedOver = 0, chosen = 0;
            for (Cube o : inReach) {
                if (TentacleMemory.hasBeaten(o.x, o.z, c.x, c.z)) passedOver++;
                if (TentacleMemory.hasBeaten(c.x, c.z, o.x, o.z)) chosen++;
            }
            // smaller is better, compared left to right
            double[] rank = { passedOver, -chosen, -grabsAround(c, bx, bz), Math.hypot(bx + 0.5 - c.x, bz + 0.5 - c.z) };
            if (best == null || Arrays.compare(rank, bestRank) < 0) {
                best = c;
                bestRank = rank;
            }
        }
        return best;
    }

    private static int grabsAround(Cube c, int bx, int bz) {
        double rest = restHeight(c);
        int total = 0;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                Map<Integer, Integer> byHeight = grabs.get(Math.round(c.x) + " " + Math.round(c.z) + " " + (bx + dx) + " " + (bz + dz));
                if (byHeight == null) continue;
                if (Double.isNaN(rest)) for (int n : byHeight.values()) total += n;
                else total += byHeight.getOrDefault((int) Math.round(rest), 0);
            }
        }
        return total;
    }

    private static Arrow arrow(Cube c, int bx, double top, int bz) {
        double dx = bx + 0.5 - c.x, dz = bz + 0.5 - c.z;
        double rest = restHeight(c);
        int[] known = Double.isNaN(rest) ? null
                : cancels.get(Math.round(c.x) + " " + Math.round(c.z) + " " + Math.round(rest) + " " + bx + " " + bz);

        double facing = known != null ? known[0] : FACE_AWAY;
        double chance = known != null ? known[1] / 1000.0 : trendChance(Math.hypot(dx, dz)) * FACE_AWAY_BONUS;

        // facing is measured from looking at the tentacle; turn that into a direction in the world
        double yaw = Math.toRadians(Math.toDegrees(Math.atan2(dx, -dz)) + facing);
        int[] rgb = colour(chance);
        return new Arrow(bx + 0.5, top, bz + 0.5, -Math.sin(yaw), Math.cos(yaw), rgb[0], rgb[1], rgb[2]);
    }

    private static double trendChance(double flat) {
        double[][] points = { { 0, 0.05 }, { 8.5, 0.05 }, { 9.5, 0.15 }, { 12.5, 0.15 }, { 13.5, 0.19 }, { 99, 0.19 } };
        for (int i = 0; i + 1 < points.length; i++) {
            double[] a = points[i], b = points[i + 1];
            if (flat <= b[0]) return a[1] + (b[1] - a[1]) * Math.max(0, flat - a[0]) / (b[0] - a[0]);
        }
        return 0.19;
    }

    private static final double[][] SCALE = {   // chance, red, green, blue
            { 0.05, 200,  20,  20 },
            { 0.12, 255, 125,   0 },
            { 0.18, 240, 215,  30 },
            { 0.23,  20, 120,  35 },
            { 0.35,  70, 255,  95 },
    };

    private static int[] colour(double chance) {
        double[] from = SCALE[0], to = SCALE[0];
        for (double[] stop : SCALE) {
            to = stop;
            if (chance <= stop[0]) break;
            from = stop;
        }
        double t = to[0] > from[0] ? Math.max(0, Math.min(1, (chance - from[0]) / (to[0] - from[0]))) : 0;
        return new int[] { (int) (from[1] + (to[1] - from[1]) * t), (int) (from[2] + (to[2] - from[2]) * t),
                (int) (from[3] + (to[3] - from[3]) * t) };
    }

    private static void load() {
        if (cancels != null) return;
        cancels = new HashMap<>();
        for (String row : CancelArrowData.CANCELS) {
            String[] f = row.split(" ");
            cancels.put(f[0] + " " + f[1] + " " + f[2] + " " + f[3] + " " + f[4],
                    new int[] { Integer.parseInt(f[5]), Integer.parseInt(f[6]), Integer.parseInt(f[7]) });
        }
        grabs = new HashMap<>();
        for (String row : CancelArrowData.GRABS) {
            String[] f = row.split(" ");
            grabs.computeIfAbsent(f[0] + " " + f[1] + " " + f[3] + " " + f[4], k -> new HashMap<>())
                    .put(Integer.parseInt(f[2]), Integer.parseInt(f[5]));
        }
    }

    private static double standingHeight(Level level, int bx, int bz) {
        long id = ((long) bx << 32) ^ (bz & 0xffffffffL);
        long now = System.currentTimeMillis();
        double[] known = ground.get(id);
        if (known != null && now - (long) known[1] < GROUND_REFRESH_MS) return known[0];
        double height = scan(level, bx, bz);
        ground.put(id, new double[] { height, now });
        return height;
    }

    private static double scan(Level level, int bx, int bz) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(bx, 0, bz);
        for (int y = GROUND_TOP; y >= GROUND_BOTTOM; y--) {
            pos.setY(y);
            BlockState state = level.getBlockState(pos);
            if (state.isAir()) continue;
            if (state.is(Blocks.BARRIER)) return Double.NaN;
            VoxelShape shape = state.getCollisionShape(level, pos);
            if (shape.isEmpty()) {
                if (!state.getFluidState().isEmpty()) return Double.NaN;
                continue;
            }
            double top = y + shape.max(Direction.Axis.Y);
            for (int above = 1; above <= 2; above++) {
                pos.setY(y + above);
                if (!level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()) return Double.NaN;
            }
            return top;
        }
        return Double.NaN;
    }

    // ── Drawing ───────────────────────────────────────────────────────────────

    private static final double[][][] SHAPE = {
            { { -0.36, -0.07 }, { 0.04, -0.07 }, { 0.04, 0.07 }, { -0.36, 0.07 } },
            { { 0.04, -0.22 }, { 0.40, 0.0 }, { 0.40, 0.0 }, { 0.04, 0.22 } },
    };

    private static void draw(VertexConsumer vc, Matrix4f m, Vec3 cam, List<Arrow> list) {
        for (Arrow a : list) {
            double dx = a.x() - cam.x, dz = a.z() - cam.z;
            float y = (float) (a.y() + 0.012 + 2.6e-6 * (dx * dx + dz * dz) - cam.y);   // just clear of the block
            for (double[][] quad : SHAPE) {
                for (int side = 0; side < 2; side++) {   // both ways round, so it shows from either side
                    for (int i = 0; i < 4; i++) {
                        double[] p = quad[side == 0 ? i : 3 - i];
                        float x = (float) (dx + a.dirX() * p[0] - a.dirZ() * p[1]);
                        float z = (float) (dz + a.dirZ() * p[0] + a.dirX() * p[1]);
                        vc.addVertex(m, x, y, z).setColor(a.r(), a.g(), a.b(), 255).setNormal(0, side == 0 ? 1 : -1, 0);
                    }
                }
            }
        }
    }
}
