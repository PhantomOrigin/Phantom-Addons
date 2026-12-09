package com.phantomaddons.data.tentacle;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.phantomaddons.PhantomAddons;
import com.phantomaddons.PhantomConfig;
import com.phantomaddons.features.supplies.pearlwaypoints.PearlTitleListener;
import com.phantomaddons.features.supplies.pearlwaypoints.PearlWaypointManager;
import com.phantomaddons.features.supplies.tentaclereach.TentacleReach;
import com.phantomaddons.phase.KuudraPhaseTracker;
import com.phantomaddons.utils.PhantomPaths;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
//? if <26.2 {
/*import net.minecraft.world.entity.monster.Slime;
*///?} else {
import net.minecraft.world.entity.monster.cubemob.AbstractCubeMob;
//?}
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Developer tool for working out why pearl cancels succeed or fail. While a tentacle's invisible cube is away from the
 * x/z it appeared at, this writes that tentacle's cubes, your position and view, your pearls and anything the server does
 * to move you into a file of its own (one JSON object per line), separate from the game log. The second before a tentacle
 * leaves its spot is included, and so are your movement and pearls for two seconds after the last one is back.
 */
public final class TentacleCancelLog {

    private static final int    KUUDRA_SIZE = 30;
    private static final double AWAY = 0.05;             // further than this from its spot, sideways, and it counts as moved
    private static final double CHAIN_RADIUS = 1.5;      // visible cubes this close to the spot belong to that tentacle
    private static final double CHAIN_GROW = 2.5;        // and while it's moving, new ones this close to its other cubes
    private static final double PEARL_RANGE = 40.0;
    private static final double HIT_LIST_RANGE = 3.0;    // what is listed around the place a pearl disappears
    private static final int    PRE_TICKS = 20, TAIL_TICKS = 40;
    private static final long   FOLDER_CAP_BYTES = 3L * 1024 * 1024 * 1024;   // the oldest logs are deleted past this
    private static final int    HOME_TICKS_TO_END = 2, GONE_TICKS = 5, NEW_SPOT_RISE_TICKS = 3;

    private static final class Tentacle {
        final String id;
        double homeX, homeZ;
        Vec3 last;
        int lastSeen, homeTicks, risingTicks, window;
        boolean open;
        final Set<UUID> members = new HashSet<>();
        final Deque<JsonObject> before = new ArrayDeque<>();

        Tentacle(String id, Vec3 at, int tick) {
            this.id = id; homeX = at.x; homeZ = at.z; last = at; lastSeen = tick;
        }
    }

    private static final Map<UUID, Tentacle> tentacles = new HashMap<>();
    private static final Set<UUID> claimed = new HashSet<>();
    private static final Map<Integer, ThrownEnderpearl> pearls = new HashMap<>();
    private static final Deque<JsonObject> before = new ArrayDeque<>();   // your lines and events from the last second

    private static final ExecutorService IO = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "PhantomAddons-tentacle-log");
        t.setDaemon(true);
        return t;
    });
    private static final List<String> pending = new ArrayList<>();
    private static BufferedWriter writer;   // only touched on the IO thread
    private static Path file;
    private static boolean running;
    private static int tick, tail;
    private static long serverTicks, serverTicksAtStart;   // counted from the server's once-a-tick ping
    private static int lastPingId;

    private TentacleCancelLog() {}

    public static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(client -> safely(() -> tick(client)));
        ClientEntityEvents.ENTITY_LOAD.register((entity, level) -> safely(() -> onEntity(entity, true)));
        ClientEntityEvents.ENTITY_UNLOAD.register((entity, level) -> safely(() -> onEntity(entity, false)));
        UseItemCallback.EVENT.register((player, level, hand) -> {
            if (level.isClientSide() && player.getItemInHand(hand).is(Items.ENDER_PEARL)) safely(() -> onThrow());
            return InteractionResult.PASS;
        });
    }

    private static void safely(Runnable r) {
        try {
            r.run();
        } catch (RuntimeException e) {
            PhantomAddons.LOGGER.error("[TentacleLog] failed", e);
        }
    }

    // ── Every tick ────────────────────────────────────────────────────────────

    private static void tick(Minecraft mc) {
        if (!PhantomConfig.isTentacleCancelLogEnabled() || mc.player == null || mc.level == null
                || !KuudraPhaseTracker.isSupplyCollectionPhase()) {
            if (running) stop();
            return;
        }
        if (!running) serverTicksAtStart = serverTicks;
        running = true;
        tick++;

        List<AbstractCubeMob> anchors = new ArrayList<>();
        Map<UUID, AbstractCubeMob> visible = new HashMap<>();
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof AbstractCubeMob mob) || mob.getSize() == KUUDRA_SIZE) continue;
            if (mob.hasCustomName() && mob.getCustomName() != null && !mob.getCustomName().getString().isBlank()) continue;
            if (mob.isInvisible()) anchors.add(mob);
            else visible.put(mob.getUUID(), mob);
        }

        for (AbstractCubeMob anchor : anchors) update(anchor, visible);

        Iterator<Tentacle> it = tentacles.values().iterator();
        while (it.hasNext()) {
            Tentacle t = it.next();
            if (tick - t.lastSeen <= GONE_TICKS) continue;
            if (t.open) end(t, "the invisible cube disappeared");
            claimed.removeAll(t.members);
            it.remove();
        }

        if (tentacles.values().stream().anyMatch(t -> t.open)) tail = TAIL_TICKS;
        else if (tail > 0) tail--;

        record(playerLine(mc));
        while (!before.isEmpty() && tick - before.peekFirst().get("t").getAsInt() > PRE_TICKS) before.pollFirst();
        flush();
    }

    private static void update(AbstractCubeMob anchor, Map<UUID, AbstractCubeMob> visible) {
        Vec3 p = anchor.position();
        Tentacle t = tentacles.get(anchor.getUUID());
        if (t == null) {
            if (TentacleReach.isBridgeAnimation(p.x, p.z)) return;   // the bridge animation, not a tentacle
            t = new Tentacle(Math.round(p.x) + "," + Math.round(p.z) + "#" + anchor.getId(), p, tick);
            tentacles.put(anchor.getUUID(), t);
        }
        t.lastSeen = tick;

        // First seen part way through a movement: where it rises straight up is its real spot.
        boolean straightUp = Math.hypot(p.x - t.last.x, p.z - t.last.z) < 1.0e-3 && p.y - t.last.y > 1.0e-3;
        t.risingTicks = straightUp ? t.risingTicks + 1 : 0;
        t.last = p;
        if (t.risingTicks >= NEW_SPOT_RISE_TICKS && Math.hypot(p.x - t.homeX, p.z - t.homeZ) > AWAY) {
            t.homeX = p.x;
            t.homeZ = p.z;
            if (t.open) end(t, "rising on a new spot");
        }

        double off = Math.hypot(p.x - t.homeX, p.z - t.homeZ);
        boolean away = off > AWAY;
        claimCubes(t, anchor, visible, away || t.open);

        if (away) {
            t.homeTicks = 0;
            if (!t.open) begin(t);
        }
        JsonObject line = tentacleLine(t, anchor, visible, off);
        if (t.open) {
            write(line);
            if (!away && ++t.homeTicks >= HOME_TICKS_TO_END) end(t, "back on its spot");
        } else {
            t.before.addLast(line);
            while (t.before.size() > PRE_TICKS) t.before.pollFirst();
        }
    }

    private static void claimCubes(Tentacle t, AbstractCubeMob anchor, Map<UUID, AbstractCubeMob> visible, boolean moving) {
        for (AbstractCubeMob m : visible.values()) {
            if (claimed.contains(m.getUUID())) continue;
            boolean mine = Math.hypot(m.getX() - t.homeX, m.getZ() - t.homeZ) <= CHAIN_RADIUS;
            if (!mine && moving) {
                mine = m.position().distanceTo(anchor.position()) <= CHAIN_GROW;
                for (UUID id : t.members) {
                    if (mine) break;
                    AbstractCubeMob other = visible.get(id);
                    mine = other != null && m.position().distanceTo(other.position()) <= CHAIN_GROW;
                }
            }
            if (mine) {
                t.members.add(m.getUUID());
                claimed.add(m.getUUID());
            }
        }
    }

    private static void begin(Tentacle t) {
        t.open = true;
        t.window++;
        JsonObject o = line("window_start");
        o.addProperty("tentacle", t.id);
        o.addProperty("window", t.window);
        o.addProperty("homeX", round(t.homeX));
        o.addProperty("homeZ", round(t.homeZ));
        o.addProperty("ping", ping());
        // The second leading up to this, if it hasn't been written already.
        while (!before.isEmpty()) write(before.pollFirst());
        write(o);
        while (!t.before.isEmpty()) write(t.before.pollFirst());
    }

    private static void end(Tentacle t, String why) {
        t.open = false;
        t.homeTicks = 0;
        JsonObject o = line("window_end");
        o.addProperty("tentacle", t.id);
        o.addProperty("window", t.window);
        o.addProperty("reason", why);
        write(o);
    }

    // ── Lines ─────────────────────────────────────────────────────────────────

    private static JsonObject tentacleLine(Tentacle t, AbstractCubeMob anchor, Map<UUID, AbstractCubeMob> visible, double off) {
        JsonObject o = line("tentacle");
        o.addProperty("tentacle", t.id);
        o.addProperty("offSpot", round(off));
        o.add("invisible", cube(anchor));
        JsonArray cubes = new JsonArray();
        for (UUID id : t.members) {
            AbstractCubeMob m = visible.get(id);
            if (m != null) cubes.add(cube(m));
        }
        o.add("cubes", cubes);   // each is [entity id, x, y, z, size, width]
        return o;
    }

    private static JsonArray cube(AbstractCubeMob m) {
        JsonArray a = new JsonArray();
        a.add(m.getId());
        add(a, m.position());
        a.add(m.getSize());
        a.add(round(m.getBbWidth()));
        return a;
    }

    private static JsonObject playerLine(Minecraft mc) {
        JsonObject o = line("player");
        you(o, mc.player);
        o.addProperty("pickupMs", PearlWaypointManager.getPickupElapsedMs());
        o.addProperty("pickupPercent", PearlTitleListener.getPercent());
        o.addProperty("chest", mc.player.getInventory().getItem(8).is(Items.CHEST));
        JsonArray flying = new JsonArray();   // each is [entity id, x, y, z, velocity x, y, z]
        pearls.values().removeIf(Entity::isRemoved);
        for (ThrownEnderpearl pearl : pearls.values()) {
            JsonArray a = new JsonArray();
            a.add(pearl.getId());
            add(a, pearl.position());
            add(a, pearl.getDeltaMovement());
            flying.add(a);
        }
        o.add("pearls", flying);
        return o;
    }

    private static void you(JsonObject o, LocalPlayer player) {
        o.add("pos", array(player.position()));
        o.addProperty("yaw", round(player.getYRot()));
        o.addProperty("pitch", round(player.getXRot()));
        o.add("velocity", array(player.getDeltaMovement()));
        o.addProperty("onGround", player.onGround());
        Entity vehicle = player.getVehicle();
        if (vehicle != null) o.add("vehicle", entity(vehicle));
    }

    // ── Events between ticks ──────────────────────────────────────────────────

    private static void onThrow() {
        Minecraft mc = Minecraft.getInstance();
        if (!running || mc.player == null) return;
        JsonObject o = line("pearl_throw");
        you(o, mc.player);
        o.add("eye", array(mc.player.getEyePosition()));
        record(o);
    }

    private static void onEntity(Entity e, boolean appeared) {
        Minecraft mc = Minecraft.getInstance();
        if (!running || mc.player == null || mc.level == null || !(e instanceof ThrownEnderpearl pearl)) return;
        if (appeared) {
            if (pearl.distanceToSqr(mc.player) > PEARL_RANGE * PEARL_RANGE) return;
            pearls.put(pearl.getId(), pearl);
        } else if (pearls.remove(pearl.getId()) == null) {
            return;
        }
        JsonObject o = line(appeared ? "pearl_appear" : "pearl_gone");
        o.addProperty("id", pearl.getId());
        o.addProperty("yours", pearl.getOwner() == mc.player);
        o.add("pos", array(pearl.position()));
        o.add("velocity", array(pearl.getDeltaMovement()));
        o.add("yourPos", array(mc.player.position()));
        if (!appeared) {   // whatever was close enough for it to have hit, tentacle cube or otherwise
            JsonArray near = new JsonArray();
            AABB around = pearl.getBoundingBox().inflate(HIT_LIST_RANGE);
            for (Entity other : mc.level.getEntities(pearl, around)) near.add(entity(other));
            o.add("nearby", near);
        }
        record(o);
    }

    public static void onServerMove() {
        safely(() -> {
            Minecraft mc = Minecraft.getInstance();
            if (!running || mc.player == null) return;
            JsonObject o = line("server_move");
            you(o, mc.player);
            record(o);
        });
    }

    public static void onServerVelocity(int entityId, Vec3 velocity) {
        safely(() -> {
            Minecraft mc = Minecraft.getInstance();
            if (!running || mc.player == null || entityId != mc.player.getId()) return;
            JsonObject o = line("server_velocity");
            you(o, mc.player);
            o.add("given", array(velocity));
            record(o);
        });
    }

    public static void onKnockback(Vec3 push) {
        safely(() -> {
            Minecraft mc = Minecraft.getInstance();
            if (!running || mc.player == null) return;
            JsonObject o = line("server_knockback");
            you(o, mc.player);
            o.add("given", array(push));
            record(o);
        });
    }

    public static void onServerPing(int id) {
        if (id == 0) return;
        serverTicks++;
        lastPingId = id;
    }

    public static void onServerTime(long gameTime) {
        safely(() -> {
            if (!running) return;
            JsonObject o = line("server_time");
            o.addProperty("serverGameTime", gameTime);
            record(o);
        });
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private static JsonObject line(String type) {
        JsonObject o = new JsonObject();
        o.addProperty("type", type);
        o.addProperty("t", tick);
        o.addProperty("ms", System.currentTimeMillis());
        o.addProperty("serverTick", serverTicks - serverTicksAtStart);   // server ticks since recording began
        o.addProperty("pingId", lastPingId);
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null) {
            o.addProperty("worldTime", mc.level.getGameTime());
            o.addProperty("dayTime", mc.level.getOverworldClockTime());
        }
        return o;
    }

    private static JsonObject entity(Entity e) {
        JsonObject o = new JsonObject();
        o.addProperty("id", e.getId());
        o.addProperty("kind", e.getType().getDescriptionId());
        if (e.hasCustomName() && e.getCustomName() != null) o.addProperty("name", e.getCustomName().getString());
        o.addProperty("invisible", e.isInvisible());
        o.add("pos", array(e.position()));
        o.addProperty("width", round(e.getBbWidth()));
        o.addProperty("height", round(e.getBbHeight()));
        return o;
    }

    private static JsonArray array(Vec3 v) {
        JsonArray a = new JsonArray();
        add(a, v);
        return a;
    }

    private static void add(JsonArray a, Vec3 v) {
        a.add(round(v.x));
        a.add(round(v.y));
        a.add(round(v.z));
    }

    private static double round(double v) { return Math.round(v * 10_000.0) / 10_000.0; }

    private static int ping() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.getConnection() == null) return -1;
        PlayerInfo info = mc.getConnection().getPlayerInfo(mc.player.getUUID());
        return info == null ? -1 : info.getLatency();
    }

    // ── The file ──────────────────────────────────────────────────────────────

    private static void record(JsonObject o) {
        if (tail > 0) write(o);
        else before.addLast(o);
    }

    private static void write(JsonObject o) {
        pending.add(o.toString());
    }

    private static void flush() {
        if (pending.isEmpty()) return;
        if (file == null) {
            String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss"));
            file = PhantomPaths.resolve("tentacle-logs").resolve("tentacle-" + stamp + ".jsonl");
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null) {
                mc.player.sendSystemMessage(Component.literal("§7[PA] Writing the tentacle log to " + file.getFileName()));
            }
        }
        Path to = file;
        List<String> lines = List.copyOf(pending);
        pending.clear();
        IO.execute(() -> {
            try {
                if (writer == null) {
                    Files.createDirectories(to.getParent());
                    trimFolder(to.getParent());
                    writer = Files.newBufferedWriter(to, StandardCharsets.UTF_8);
                }
                for (String s : lines) {
                    writer.write(s);
                    writer.newLine();
                }
                writer.flush();
            } catch (IOException e) {
                PhantomAddons.LOGGER.warn("[TentacleLog] couldn't write {}: {}", to, e.toString());
            }
        });
    }

    private static void trimFolder(Path folder) {
        try (var files = Files.list(folder)) {
            List<Path> logs = new ArrayList<>(files.filter(f -> f.getFileName().toString().endsWith(".jsonl")).toList());
            logs.sort(java.util.Comparator.comparing(f -> f.getFileName().toString()));   // names start with the date
            long total = 0;
            for (Path f : logs) total += Files.size(f);
            for (Path f : logs) {
                if (total <= FOLDER_CAP_BYTES) break;
                total -= Files.size(f);
                Files.deleteIfExists(f);
            }
        } catch (IOException e) {
            PhantomAddons.LOGGER.warn("[TentacleLog] couldn't tidy the log folder: {}", e.toString());
        }
    }

    private static void stop() {
        for (Tentacle t : tentacles.values()) if (t.open) end(t, "logging stopped");
        flush();
        IO.execute(() -> {
            try {
                if (writer != null) writer.close();
            } catch (IOException e) {
                PhantomAddons.LOGGER.warn("[TentacleLog] couldn't close the file: {}", e.toString());
            }
            writer = null;
        });
        tentacles.clear();
        claimed.clear();
        pearls.clear();
        before.clear();
        file = null;
        running = false;
        tick = tail = 0;
    }
}
