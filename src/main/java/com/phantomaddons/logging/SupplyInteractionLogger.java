package com.phantomaddons.logging;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.phantomaddons.PhantomAddons;
import com.phantomaddons.phase.KuudraPhaseTracker;
import com.phantomaddons.utils.TextUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Giant;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Data collection for the supply prediction feature. Writes one JSON object per line (JSONL) to
 * {@code logs/supply-prediction/<timestamp>.jsonl} while in the supply collection phase.
 *
 * <p>Everything here reads client-side state only (entities as the client has them, chat, rod use); it hooks
 * no packet handlers, so it cannot disturb the connection. Every entry point catches its own exceptions.
 *
 * <p>Row kinds ("k"), all carrying "t" (logger tick, 1 = first tick of the file):
 * <ul>
 *   <li>{@code tick}   - once per tick: game time, wall clock, local player pos/rotation.</li>
 *   <li>{@code giant}/{@code zombie} - per tick, per supply giant in range: pos, per-tick position delta ("dv"), the
 *       client's deltaMovement ("dm"), ground/collision flags, bounding box and the blocks it touches. A supply is one giant plus its 6 zombie hitboxes; zombies carry
 *       "supply" (their giant's id) and "off" (offset from the giant).</li>
 *   <li>{@code bobber} - per tick, per fishing bobber: pos, per-tick delta, hooked entity, medium, and
 *       the nearest supply giant (id, gap between boxes, overlap flag).</li>
 *   <li>{@code supply} - per tick, per supply: zombie centroid ("ctr", the centre of the rod radius) and zombie count.</li>
 *   <li>{@code ev}     - discrete events ("e"): giant_spawn/giant_remove, bobber_spawn/bobber_remove,
 *       bobber_hook/bobber_unhook, bobber_overlap_start/end, bobber_rod_enter/exit (bobber within 5 blocks XZ of a supply centroid, in/just above lava), giant_contact (touched blocks changed),
 *       supply_blocked ("supplies can't move any further" chat message) / supply_chat, giant_ground, giant_accel (sudden change of the per-tick delta).</li>
 * </ul>
 */
public final class SupplyInteractionLogger {

    private static final DateTimeFormatter FILE = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    /** Giants/bobbers further than this from the local player are ignored. */
    private static final double TRACK_RADIUS = 96.0;
    /** A change of the per-tick delta larger than this (blocks/tick) raises a giant_accel event. */
    private static final double ACCEL_EVENT_THRESHOLD = 0.08;
    /** How far outside the giant's box a block still counts as touching it. */
    private static final double TOUCH_EPS = 1.0E-3;
    /**
     * Same rule as SupplyWaypointTracker: a supply's centre is a point 3.7 blocks from its giant (at the
     * giant's yaw + 130 degrees), and its zombies are the ones within this horizontal distance of that point.
     */
    private static final double ZOMBIE_MATCH_RANGE = 2.0;
    /** Same as SupplyRenderHelper.ROD_RADIUS: horizontal distance from the zombie centroid the rod can pull from. */
    private static final double ROD_RADIUS = 5.0;
    /**
     * Server message when a supply can't be dragged any further: into a wall, or too far from where it
     * spawned. The supply rows in the event carry spawnDistXZ/spawnDist and the giants' touching blocks,
     * to tell the two causes apart.
     */
    private static final String BLOCKED_MESSAGE = "can't move any further in your direction";
    private static final int GHOST_BOBBER_ID = -424242; // PredictedBobber's client-only ghost
    private static final int FLUSH_EVERY_TICKS = 20;

    private static boolean enabled = false;
    private static boolean active = false;
    private static BufferedWriter writer = null;
    private static int tick = 0;

    private static final Map<Integer, GiantState> giants = new HashMap<>();
    private static final Map<Integer, BobberState> bobbers = new HashMap<>();
    /** Where each supply giant was first seen by the logger: the closest we get to its spawn point. */
    private static final Map<Integer, Vec3> spawnOf = new HashMap<>();

    // This tick's rows, kept so a chat message can be logged with the state around it.
    private static final Map<Integer, JsonObject> snapSupplies = new HashMap<>();
    private static final Map<Integer, JsonObject> snapGiants = new HashMap<>();
    private static final Map<Integer, JsonObject> snapMyBobbers = new HashMap<>();

    private static final class GiantState {
        String kind = "giant";
        Vec3 pos;
        Vec3 dv = Vec3.ZERO;
        boolean onGround;
        String contactSig = "";
        int lastSeen;
    }

    private static final class BobberState {
        Vec3 pos;
        int hookedId = -1;
        int overlapGiant = -1;
        int inRodSupply = -1;
        int lastSeen;
    }

    private SupplyInteractionLogger() {}

    public static boolean isEnabled() { return enabled; }

    /** Lets the supply pull predictor write its decisions into the log, so they can be compared with what really happened. */
    public static void predictorEvent(String name, java.util.function.Consumer<JsonObject> fill) {
        if (!active || writer == null) return;
        try {
            JsonObject o = row("ev");
            o.addProperty("e", name);
            fill.accept(o);
            write(o);
        } catch (RuntimeException ignored) {
        }
    }

    public static JsonArray vecOf(double x, double y, double z) { return vec(new Vec3(x, y, z)); }

    public static void setEnabled(boolean value) {
        enabled = value;
        if (!value) end();
    }

    public static void tick(Minecraft client) {
        try {
            tickInner(client);
        } catch (RuntimeException e) {
            PhantomAddons.LOGGER.error("Supply log: tick failed, logging stopped", e);
            enabled = false;
            end();
        }
    }

    private static void tickInner(Minecraft client) {
        if (!enabled || client.player == null || client.level == null
                || !KuudraPhaseTracker.isSupplyCollectionPhase()) {
            end();
            return;
        }
        if (!active) begin();
        if (!active) return;

        ClientLevel level = client.level;
        Player me = client.player;
        tick++;
        snapSupplies.clear();
        snapGiants.clear();
        snapMyBobbers.clear();

        JsonObject head = row("tick");
        head.addProperty("gt", level.getGameTime());
        head.addProperty("ms", System.currentTimeMillis());
        head.addProperty("nano", r(System.nanoTime() / 1.0E6));
        head.addProperty("phase", KuudraPhaseTracker.getPhase().name());
        head.add("p", vec(me.position()));
        head.addProperty("yaw", r(me.getYRot()));
        head.addProperty("pitch", r(me.getXRot()));
        head.addProperty("ping", com.phantomaddons.utils.PingSource.get());
        head.addProperty("held", me.getMainHandItem().is(Items.FISHING_ROD) ? "fishing_rod" : "other");
        Vec3 ghostPos = com.phantomaddons.features.miscskyblock.PredictedBobber.getGhostPosition();
        if (ghostPos != null) head.add("ghost", vec(ghostPos));
        write(head);

        List<Giant> giantList = new ArrayList<>();
        List<Entity> zombieList = new ArrayList<>();
        List<FishingHook> hookList = new ArrayList<>();
        double maxSq = TRACK_RADIUS * TRACK_RADIUS;
        for (Entity e : level.entitiesForRendering()) {
            if (e.distanceToSqr(me) > maxSq) continue;
            if (e instanceof Giant g && isCarryingSupply(g)) giantList.add(g);
            else if (e instanceof FishingHook h && h.getId() != GHOST_BOBBER_ID) hookList.add(h);
            else if (isZombie(e)) zombieList.add(e);
        }

        // A supply = one giant + its 6 zombie hitboxes. Attach each zombie to the nearest giant.
        List<Entity> parts = new ArrayList<>(giantList);
        Map<Integer, Integer> parentOf = new HashMap<>();
        for (Entity z : zombieList) {
            Giant best = null;
            double bestSq = ZOMBIE_MATCH_RANGE * ZOMBIE_MATCH_RANGE;
            for (Giant g : giantList) {
                Vec3 rc = roughCenter(g);
                double dx = z.getX() - rc.x, dz = z.getZ() - rc.z;
                double d = dx * dx + dz * dz;
                if (d <= bestSq) { bestSq = d; best = g; }
            }
            if (best == null) continue;
            parentOf.put(z.getId(), best.getId());
            parts.add(z);
        }

        // Per supply: centroid of its zombies (what the rod radius is centred on), falling back to the giant.
        Map<Integer, Vec3> centerOf = new HashMap<>();
        for (Giant g : giantList) {
            double sx = 0, sy = 0, sz = 0;
            int n = 0;
            for (Entity z : parts) {
                Integer par = parentOf.get(z.getId());
                if (par == null || par != g.getId()) continue;
                sx += z.getX(); sy += z.getY(); sz += z.getZ();
                n++;
            }
            Vec3 rough = roughCenter(g);
            Vec3 ctr = n == 0 ? rough : new Vec3(sx / n, sy / n, sz / n);
            centerOf.put(g.getId(), ctr);
            JsonObject sr = row("supply");
            sr.addProperty("id", g.getId());
            sr.add("ctr", vec(ctr));
            sr.add("rough", vec(rough));
            sr.addProperty("zombies", n);
            sr.addProperty("rodRadius", ROD_RADIUS);
            Vec3 spawn = spawnOf.get(g.getId());
            if (spawn == null) {
                spawn = g.position();
                spawnOf.put(g.getId(), spawn);
                JsonObject sp = event("supply_spawn", g.getId());
                sp.add("pos", vec(spawn));
                sp.add("ctr", vec(ctr));
                sp.addProperty("zombies", n);
                write(sp);
            }
            sr.add("spawn", vec(spawn));
            double sdx = g.getX() - spawn.x, sdz = g.getZ() - spawn.z;
            sr.addProperty("spawnDistXZ", r(Math.sqrt(sdx * sdx + sdz * sdz)));
            sr.addProperty("spawnDist", r(g.position().distanceTo(spawn)));
            write(sr);
            snapSupplies.put(g.getId(), sr);
        }


        for (Giant g : giantList) logPart(level, g, "giant", g, hookList);
        for (Entity z : parts) {
            if (z instanceof Giant) continue;
            Giant parent = null;
            for (Giant g : giantList) if (g.getId() == parentOf.get(z.getId())) { parent = g; break; }
            logPart(level, z, "zombie", parent, hookList);
        }
        for (FishingHook h : hookList) logBobber(level, h, parts, parentOf, centerOf, me);

        reapMissing();

        if (tick % FLUSH_EVERY_TICKS == 0) flush();
    }

    // ---- rod use ---------------------------------------------------------------------

    /** Called when the local player right-clicks with a fishing rod in the main hand (cast or reel in). */
    public static void onRodUse(Player player) {
        if (!active || writer == null) return;
        try {
            logRodUse(player);
        } catch (RuntimeException e) {
            PhantomAddons.LOGGER.error("Supply log: rod use failed", e);
        }
    }

    private static void logRodUse(Player player) {
        JsonObject ev = row("ev");
        ev.addProperty("e", "rod_use");
        ev.addProperty("kind", player.fishing != null ? "reel" : "cast");
        ev.addProperty("nano", r(System.nanoTime() / 1.0E6));
        ev.addProperty("ms", System.currentTimeMillis());
        ev.addProperty("ping", com.phantomaddons.utils.PingSource.get());
        ev.add("p", vec(player.position()));
        ev.add("eye", vec(player.getEyePosition()));
        ev.addProperty("yaw", r(player.getYRot()));
        ev.addProperty("pitch", r(player.getXRot()));
        if (player.fishing != null) {
            ev.add("bobber", vec(player.fishing.position()));
            Entity hooked = player.fishing.getHookedIn();
            ev.addProperty("hooked", hooked == null ? -1 : hooked.getId());
        }
        ev.add("supplies", snapshot(snapSupplies));
        ev.add("giants", snapshot(snapGiants));
        write(ev);
        flush();
    }

    // ---- chat ---------------------------------------------------------------------------------

    /**
     * Call for every game (system) chat message. Logs supply-related server messages, most importantly
     * "The supplies can't move any further in your direction!", with the supplies, giants and my bobbers
     * as of the last completed tick (so the state around the wall hit can be inspected).
     */
    public static void onChat(String raw) {
        if (!active || writer == null) return;
        try {
            logChat(raw);
        } catch (RuntimeException e) {
            PhantomAddons.LOGGER.error("Supply log: chat failed", e);
        }
    }

    private static void logChat(String raw) {
        String clean = TextUtil.stripColor(raw).trim();
        if (!TextUtil.hasNoColon(clean)) return;
        boolean blocked = clean.contains(BLOCKED_MESSAGE);
        if (!blocked && !clean.toLowerCase().contains("supplies")) return;

        JsonObject ev = row("ev");
        ev.addProperty("e", blocked ? "supply_blocked" : "supply_chat");
        ev.addProperty("msg", clean);
        ev.addProperty("ms", System.currentTimeMillis());
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            ev.add("p", vec(mc.player.position()));
            ev.addProperty("yaw", r(mc.player.getYRot()));
            ev.addProperty("pitch", r(mc.player.getXRot()));
        }
        ev.add("supplies", snapshot(snapSupplies));
        ev.add("giants", snapshot(snapGiants));
        ev.add("myBobbers", snapshot(snapMyBobbers));
        write(ev);
        flush();
    }

    private static JsonArray snapshot(Map<Integer, JsonObject> rows) {
        JsonArray arr = new JsonArray();
        for (JsonObject o : rows.values()) arr.add(o);
        return arr;
    }

    /** Where the supply's zombies should be, from the giant alone (copied from SupplyWaypointTracker). */
    private static Vec3 roughCenter(Giant g) {
        double angle = (g.getYRot() + 130.0) * Math.PI / 180.0;
        return new Vec3(g.getX() + 0.5 + 3.7 * Math.cos(angle), 75.0, g.getZ() + 0.5 + 3.7 * Math.sin(angle));
    }

    // ---- giants -------------------------------------------------------------------------------

    private static void logPart(ClientLevel level, Entity g, String kind, Giant parent, List<FishingHook> hooks) {
        int id = g.getId();
        Vec3 pos = g.position();
        GiantState st = giants.get(id);
        boolean fresh = st == null;
        if (fresh) {
            st = new GiantState();
            giants.put(id, st);
        }
        Vec3 dv = fresh ? Vec3.ZERO : pos.subtract(st.pos);
        boolean onGround = g.onGround();
        List<Touch> touches = touchingBlocks(level, g.getBoundingBox());
        String sig = signature(touches);

        if (fresh) {
            JsonObject ev = event(kind + "_spawn", id);
            if (parent != null) ev.addProperty("supply", parent.getId());
            ev.add("pos", vec(pos));
            write(ev);
        } else {
            if (onGround != st.onGround) {
                JsonObject ev = event(kind + "_ground", id);
                ev.addProperty("onGround", onGround);
                ev.add("pos", vec(pos));
                ev.add("dv", vec(dv));
                write(ev);
            }
            if (!sig.equals(st.contactSig)) {
                JsonObject ev = event(kind + "_contact", id);
                ev.add("pos", vec(pos));
                ev.add("dv", vec(dv));
                ev.add("touching", touchArray(touches));
                write(ev);
            }
            double accel = dv.subtract(st.dv).length();
            if (accel > ACCEL_EVENT_THRESHOLD) {
                JsonObject ev = event(kind + "_accel", id);
                ev.add("pos", vec(pos));
                ev.add("dvPrev", vec(st.dv));
                ev.add("dv", vec(dv));
                ev.addProperty("accel", r(accel));
                FishingHook nearest = nearestHook(g, hooks);
                if (nearest != null) {
                    ev.addProperty("bobber", nearest.getId());
                    ev.addProperty("bobberGap", r(boxGap(g.getBoundingBox(), nearest.getBoundingBox())));
                    ev.addProperty("bobberHookedIn", hookedId(nearest));
                }
                write(ev);
            }
        }

        JsonObject row = row(kind);
        row.addProperty("id", id);
        row.add("pos", vec(pos));
        row.add("dv", vec(dv));
        row.add("dm", vec(g.getDeltaMovement()));
        row.addProperty("onGround", onGround);
        row.addProperty("hCol", g.horizontalCollision);
        row.addProperty("vCol", g.verticalCollision);
        AABB bb = g.getBoundingBox();
        row.add("bb", box(bb));
        if (g instanceof Giant gi) {
            row.addProperty("item", BuiltInRegistries.ITEM.getKey(gi.getMainHandItem().getItem()).toString());
        } else if (parent != null) {
            row.addProperty("supply", parent.getId());
            row.add("off", vec(pos.subtract(parent.position())));
        }
        row.add("touching", touchArray(touches));
        write(row);
        if (g instanceof Giant) snapGiants.put(id, row);

        st.kind = kind;
        st.pos = pos;
        st.dv = dv;
        st.onGround = onGround;
        st.contactSig = sig;
        st.lastSeen = tick;
    }

    private record Touch(String face, BlockPos pos, String block) {}

    /**
     * Collision blocks that touch (but do not penetrate) the box, tagged with the face of the box
     * they touch: down / up / west(-x) / east(+x) / north(-z) / south(+z).
     */
    private static List<Touch> touchingBlocks(ClientLevel level, AABB bb) {
        List<Touch> out = new ArrayList<>();
        AABB grown = bb.inflate(TOUCH_EPS);
        int x0 = (int) Math.floor(grown.minX), x1 = (int) Math.floor(grown.maxX);
        int y0 = (int) Math.floor(grown.minY), y1 = (int) Math.floor(grown.maxY);
        int z0 = (int) Math.floor(grown.minZ), z1 = (int) Math.floor(grown.maxZ);
        BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
        for (int x = x0; x <= x1; x++) {
            for (int y = y0; y <= y1; y++) {
                for (int z = z0; z <= z1; z++) {
                    mp.set(x, y, z);
                    BlockState state = level.getBlockState(mp);
                    if (state.isAir()) continue;
                    var shape = state.getCollisionShape(level, mp);
                    if (shape.isEmpty()) continue;
                    for (AABB part : shape.toAabbs()) {
                        AABB b = part.move(x, y, z);
                        if (!grown.intersects(b) || bb.intersects(b)) continue;
                        String face = faceOf(bb, b);
                        if (face == null) continue;
                        out.add(new Touch(face, mp.immutable(),
                                BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString()));
                        break;
                    }
                }
            }
        }
        return out;
    }

    private static String faceOf(AABB bb, AABB b) {
        double e = TOUCH_EPS * 2;
        if (Math.abs(b.maxY - bb.minY) <= e) return "down";
        if (Math.abs(b.minY - bb.maxY) <= e) return "up";
        if (Math.abs(b.maxX - bb.minX) <= e) return "west";
        if (Math.abs(b.minX - bb.maxX) <= e) return "east";
        if (Math.abs(b.maxZ - bb.minZ) <= e) return "north";
        if (Math.abs(b.minZ - bb.maxZ) <= e) return "south";
        return null;
    }

    private static String signature(List<Touch> touches) {
        List<String> parts = new ArrayList<>(touches.size());
        for (Touch t : touches) parts.add(t.face + "@" + t.pos.asLong() + ":" + t.block);
        java.util.Collections.sort(parts);
        return String.join("|", parts);
    }

    private static JsonArray touchArray(List<Touch> touches) {
        JsonArray arr = new JsonArray();
        for (Touch t : touches) {
            JsonObject o = new JsonObject();
            o.addProperty("face", t.face);
            o.addProperty("x", t.pos.getX());
            o.addProperty("y", t.pos.getY());
            o.addProperty("z", t.pos.getZ());
            o.addProperty("block", t.block);
            arr.add(o);
        }
        return arr;
    }

    // ---- bobbers ------------------------------------------------------------------------------

    private static void logBobber(ClientLevel level, FishingHook h, List<Entity> parts,
                                  Map<Integer, Integer> parentOf, Map<Integer, Vec3> centerOf, Player me) {
        int id = h.getId();
        Vec3 pos = h.position();
        BobberState st = bobbers.get(id);
        boolean fresh = st == null;
        if (fresh) {
            st = new BobberState();
            bobbers.put(id, st);
        }
        Vec3 dv = fresh ? Vec3.ZERO : pos.subtract(st.pos);
        Player owner = h.getPlayerOwner();
        boolean mine = owner != null && owner == me;
        int hooked = hookedId(h);

        Entity nearest = null;
        double nearestGap = Double.MAX_VALUE;
        AABB hb = h.getBoundingBox();
        for (Entity g : parts) {
            double gap = boxGap(g.getBoundingBox(), hb);
            if (gap < nearestGap) { nearestGap = gap; nearest = g; }
        }
        int overlapGiant = nearest != null && nearestGap <= 0.0 ? nearest.getId() : -1;

        // Rod radius: horizontal distance to the nearest supply's zombie centroid, bobber counted only in/just above lava.
        int rodSupply = -1;
        double rodDist = Double.MAX_VALUE;
        for (Map.Entry<Integer, Vec3> en : centerOf.entrySet()) {
            double dx = pos.x - en.getValue().x, dz = pos.z - en.getValue().z;
            double d = Math.sqrt(dx * dx + dz * dz);
            if (d < rodDist) { rodDist = d; rodSupply = en.getKey(); }
        }
        boolean lavaBelow = false;
        BlockPos bp = BlockPos.containing(pos.x, pos.y, pos.z);
        for (int dy = 0; dy >= -2 && !lavaBelow; dy--) {
            lavaBelow = level.getFluidState(bp.offset(0, dy, 0)).is(net.minecraft.tags.FluidTags.LAVA);
        }
        int inRodSupply = rodSupply != -1 && lavaBelow && rodDist <= ROD_RADIUS ? rodSupply : -1;

        if (fresh) {
            JsonObject ev = event("bobber_spawn", id);
            ev.add("pos", vec(pos));
            ev.addProperty("owner", owner == null ? "?" : owner.getName().getString());
            ev.addProperty("mine", mine);
            ev.add("dm", vec(h.getDeltaMovement()));
            write(ev);
        } else {
            if (hooked != st.hookedId) {
                JsonObject ev = event(hooked == -1 ? "bobber_unhook" : "bobber_hook", id);
                ev.add("pos", vec(pos));
                ev.add("dv", vec(dv));
                ev.addProperty("mine", mine);
                ev.addProperty("target", hooked == -1 ? st.hookedId : hooked);
                Entity target = hooked == -1 ? null : h.getHookedIn();
                if (target != null) {
                    ev.addProperty("targetType", BuiltInRegistries.ENTITY_TYPE.getKey(target.getType()).toString());
                    ev.add("targetPos", vec(target.position()));
                    GiantState gs = giants.get(target.getId());
                    boolean isGiant = target instanceof Giant;
                    Integer supply = isGiant ? Integer.valueOf(target.getId()) : parentOf.get(target.getId());
                    ev.addProperty("targetPart", isGiant ? "giant" : supply != null ? "zombie" : "other");
                    if (supply != null) ev.addProperty("supply", supply);
                    ev.add("targetDv", vec(gs == null ? Vec3.ZERO : gs.dv));
                    ev.addProperty("targetOnGround", target.onGround());
                }
                write(ev);
            }
            if (inRodSupply != st.inRodSupply) {
                JsonObject ev = event(inRodSupply == -1 ? "bobber_rod_exit" : "bobber_rod_enter", id);
                ev.add("pos", vec(pos));
                ev.add("dv", vec(dv));
                ev.addProperty("mine", mine);
                ev.addProperty("supply", inRodSupply == -1 ? st.inRodSupply : inRodSupply);
                ev.addProperty("dist", r(rodDist));
                write(ev);
            }
            if (overlapGiant != st.overlapGiant) {
                JsonObject ev = event(overlapGiant == -1 ? "bobber_overlap_end" : "bobber_overlap_start", id);
                ev.add("pos", vec(pos));
                ev.add("dv", vec(dv));
                ev.addProperty("part", overlapGiant == -1 ? st.overlapGiant : overlapGiant);
                Integer sup = parentOf.get(overlapGiant == -1 ? st.overlapGiant : overlapGiant);
                if (sup != null) ev.addProperty("supply", sup);
                ev.addProperty("mine", mine);
                write(ev);
            }
        }

        JsonObject row = row("bobber");
        row.addProperty("id", id);
        row.addProperty("mine", mine);
        row.addProperty("owner", owner == null ? "?" : owner.getName().getString());
        row.add("pos", vec(pos));
        row.add("dv", vec(dv));
        row.add("dm", vec(h.getDeltaMovement()));
        row.addProperty("onGround", h.onGround());
        row.addProperty("water", h.isInWater());
        row.addProperty("lava", h.isInLava());
        row.addProperty("hooked", hooked);
        if (rodSupply != -1) {
            row.addProperty("rodSupply", rodSupply);
            row.addProperty("rodDist", r(rodDist));
            row.addProperty("lavaNear", lavaBelow);
            row.addProperty("inRod", inRodSupply != -1);
        }
        if (nearest != null) {
            row.addProperty("nearPart", nearest.getId());
            Integer nearSupply = nearest instanceof Giant ? Integer.valueOf(nearest.getId()) : parentOf.get(nearest.getId());
            if (nearSupply != null) row.addProperty("nearSupply", nearSupply);
            row.addProperty("gap", r(nearestGap));
            row.addProperty("overlap", overlapGiant != -1);
        }
        write(row);
        if (mine) snapMyBobbers.put(id, row);

        st.pos = pos;
        st.hookedId = hooked;
        st.overlapGiant = overlapGiant;
        st.inRodSupply = inRodSupply;
        st.lastSeen = tick;
    }

    private static int hookedId(FishingHook h) {
        Entity e = h.getHookedIn();
        return e == null ? -1 : e.getId();
    }

    private static FishingHook nearestHook(Entity g, List<FishingHook> hooks) {
        FishingHook best = null;
        double bestGap = Double.MAX_VALUE;
        for (FishingHook h : hooks) {
            double gap = boxGap(g.getBoundingBox(), h.getBoundingBox());
            if (gap < bestGap) { bestGap = gap; best = h; }
        }
        return best;
    }

    /** Distance between two boxes along the straight line between their closest points; 0 if they overlap. */
    private static double boxGap(AABB a, AABB b) {
        double dx = Math.max(0.0, Math.max(a.minX - b.maxX, b.minX - a.maxX));
        double dy = Math.max(0.0, Math.max(a.minY - b.maxY, b.minY - a.maxY));
        double dz = Math.max(0.0, Math.max(a.minZ - b.maxZ, b.minZ - a.maxZ));
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    // ---- removal / bookkeeping ----------------------------------------------------------------

    private static void reapMissing() {
        Iterator<Map.Entry<Integer, GiantState>> gi = giants.entrySet().iterator();
        while (gi.hasNext()) {
            var en = gi.next();
            if (en.getValue().lastSeen == tick) continue;
            JsonObject ev = event(en.getValue().kind + "_remove", en.getKey());
            ev.add("lastPos", vec(en.getValue().pos));
            ev.add("lastDv", vec(en.getValue().dv));
            write(ev);
            gi.remove();
        }
        Iterator<Map.Entry<Integer, BobberState>> bi = bobbers.entrySet().iterator();
        while (bi.hasNext()) {
            var en = bi.next();
            if (en.getValue().lastSeen == tick) continue;
            JsonObject ev = event("bobber_remove", en.getKey());
            ev.add("lastPos", vec(en.getValue().pos));
            ev.addProperty("lastHooked", en.getValue().hookedId);
            write(ev);
            bi.remove();
        }
    }

    // Matched by registry id: the EntityType constant / Zombie package moved between editions.
    private static boolean isZombie(Entity e) {
        return "zombie".equals(BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath());
    }

    private static boolean isCarryingSupply(Giant g) {
        ItemStack hand = g.getMainHandItem();
        if (hand.isEmpty()) return false;
        return hand.is(Items.CHEST) || hand.is(Items.PLAYER_HEAD) || hand.is(Items.CARVED_PUMPKIN) || hand.is(Items.PUMPKIN);
    }

    // ---- file handling ------------------------------------------------------------------------

    private static void begin() {
        try {
            Files.createDirectories(Paths.get("logs/supply-prediction"));
            String path = "logs/supply-prediction/" + LocalDateTime.now().format(FILE) + ".jsonl";
            writer = Files.newBufferedWriter(Paths.get(path));
            active = true;
            tick = 0;
            giants.clear();
            bobbers.clear();
            snapSupplies.clear();
            snapGiants.clear();
            snapMyBobbers.clear();
            spawnOf.clear();
            JsonObject meta = row("meta");
            meta.addProperty("startedMs", System.currentTimeMillis());
            meta.addProperty("trackRadius", TRACK_RADIUS);
            write(meta);
            PhantomAddons.LOGGER.info("[PhantomAddons] Supply interaction log started: {}", path);
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null) {
                mc.player.sendSystemMessage(Component.literal("§f[PhantomAddons]§r §7Supply log: " + path));
            }
        } catch (IOException e) {
            PhantomAddons.LOGGER.error("Failed to start supply interaction log", e);
        }
    }

    private static void end() {
        if (!active) return;
        try {
            if (writer != null) writer.close();
        } catch (IOException e) {
            PhantomAddons.LOGGER.error("Failed to close supply interaction log", e);
        } finally {
            writer = null;
            active = false;
            giants.clear();
            bobbers.clear();
            spawnOf.clear();
        }
    }

    private static void flush() {
        try {
            if (writer != null) writer.flush();
        } catch (IOException e) {
            PhantomAddons.LOGGER.error("Failed flushing supply interaction log", e);
        }
    }

    private static void write(JsonObject o) {
        if (writer == null) return;
        try {
            writer.write(o.toString());
            writer.newLine();
        } catch (IOException e) {
            PhantomAddons.LOGGER.error("Failed writing supply interaction log", e);
        }
    }

    // ---- json helpers -------------------------------------------------------------------------

    private static JsonObject row(String kind) {
        JsonObject o = new JsonObject();
        o.addProperty("t", tick);
        o.addProperty("k", kind);
        return o;
    }

    private static JsonObject event(String name, int id) {
        JsonObject o = row("ev");
        o.addProperty("e", name);
        o.addProperty("id", id);
        return o;
    }

    private static JsonArray vec(Vec3 v) {
        JsonArray a = new JsonArray();
        a.add(r(v.x));
        a.add(r(v.y));
        a.add(r(v.z));
        return a;
    }

    private static JsonArray box(AABB b) {
        JsonArray a = new JsonArray();
        a.add(r(b.minX)); a.add(r(b.minY)); a.add(r(b.minZ));
        a.add(r(b.maxX)); a.add(r(b.maxY)); a.add(r(b.maxZ));
        return a;
    }

    private static double r(double v) {
        return Math.round(v * 1.0E6) / 1.0E6;
    }
}
