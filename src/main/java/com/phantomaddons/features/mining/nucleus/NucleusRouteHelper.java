package com.phantomaddons.features.mining.nucleus;

import com.phantomaddons.PhantomAddons;
import com.phantomaddons.PhantomConfig;
import com.phantomaddons.features.abilities.Island;
import com.phantomaddons.features.abilities.IslandTracker;
import com.phantomaddons.features.mining.nucleus.NucleusRouteSolver.Pos;
import com.phantomaddons.features.mining.nucleus.NucleusRouteSolver.Stop;
import com.phantomaddons.utils.InputCompat;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

public final class NucleusRouteHelper {

    private static final String CMD = "nucleusroute";
    private static final double LOOK_RANGE = 220.0;
    private static final long   MAX_SNAPSHOT_VOLUME = 16_000_000L;
    private static final String PREFIX = "§b[Nucleus Route] ";

    public record Selection(Pos pos, boolean build) {}

    private static final List<Selection> selections = new ArrayList<>();
    private static volatile List<Selection> shownSelections = List.of();
    private static final AtomicBoolean generating = new AtomicBoolean();

    private static boolean buildKeyWasDown, pathKeyWasDown;

    private NucleusRouteHelper() {}

    public static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(NucleusRouteHelper::tick);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> reset());
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
                dispatcher.register(ClientCommands.literal(CMD)
                        .then(ClientCommands.literal("clear").executes(ctx -> { clearSelection(true); return 1; }))
                        .then(ClientCommands.literal("generate").executes(ctx -> { generate(); return 1; }))
                        .then(ClientCommands.literal("start")
                                .then(ClientCommands.literal("yes").executes(ctx -> { answerStart(true); return 1; }))
                                .then(ClientCommands.literal("no").executes(ctx -> { answerStart(false); return 1; })))));
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
                dispatcher.register(ClientCommands.literal("phantom")
                        .then(ClientCommands.literal("routes")
                                .executes(ctx -> { listRoutes(); return 1; })
                                .then(ClientCommands.literal("toggle")
                                        .then(ClientCommands.argument("id", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1))
                                                .executes(ctx -> {
                                                    toggleRoute(com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "id"));
                                                    return 1;
                                                })))
                                .then(ClientCommands.literal("lines")
                                        .then(ClientCommands.argument("id", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1))
                                                .executes(ctx -> {
                                                    toggleLines(com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "id"));
                                                    return 1;
                                                })))
                                .then(ClientCommands.literal("delete")
                                        .then(ClientCommands.argument("id", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1))
                                                .executes(ctx -> {
                                                    deleteRoute(com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "id"));
                                                    return 1;
                                                })))
                                .then(ClientCommands.literal("clear")
                                        .executes(ctx -> {
                                            NucleusRouteStore.clear(lobby());
                                            say(PREFIX + "§7Deleted every saved route for this lobby.");
                                            return 1;
                                        })))));
    }

    public static void reset() {
        selections.clear();
        pending = null;
        publish();
        buildKeyWasDown = pathKeyWasDown = false;
    }

    // ── For the renderer ───────────────────────────────────────────────────────────────────────────

    public static List<Selection> selections() { return shownSelections; }

    public static boolean active() {
        return PhantomConfig.isNucleusRouteEnabled() && inCrystalHollows()
                && (!shownSelections.isEmpty() || NucleusRouteStore.anyEnabled(lobby()));
    }

    public static String lobby() { return IslandTracker.serverId(); }

    private static boolean inCrystalHollows() { return IslandTracker.current() == Island.CRYSTAL_HOLLOWS; }

    // ── Input ──────────────────────────────────────────────────────────────────────────────────────

    private static void tick(Minecraft mc) {
        if (!PhantomConfig.isNucleusRouteEnabled() || mc.player == null || mc.level == null) {
            buildKeyWasDown = pathKeyWasDown = false;
            return;
        }
        boolean build = InputCompat.isBoundDown(PhantomConfig.getNucleusBuildKey());
        boolean path  = InputCompat.isBoundDown(PhantomConfig.getNucleusPathKey());
        boolean buildPressed = build && !buildKeyWasDown;
        boolean pathPressed  = path && !pathKeyWasDown;
        buildKeyWasDown = build;
        pathKeyWasDown = path;
        if (mc.gui.screen() != null) return;
        if (buildPressed) toggle(mc, true);
        else if (pathPressed) toggle(mc, false);
    }

    private static void toggle(Minecraft mc, boolean build) {
        if (!inCrystalHollows()) {
            say(PREFIX + "§cThis only works in the Crystal Hollows.");
            return;
        }
        BlockPos hit = lookedAtBlock(mc);
        if (hit == null) { say(PREFIX + "§cNo block in sight."); return; }
        Pos p = new Pos(hit.getX(), hit.getY(), hit.getZ());

        int existing = -1;
        for (int i = 0; i < selections.size(); i++) if (selections.get(i).pos().equals(p)) existing = i;
        if (existing >= 0) {
            selections.remove(existing);
            if (!selections.isEmpty()) {
                // The first block is always the start, so whatever is now first no longer has a type of its own.
                selections.set(0, new Selection(selections.get(0).pos(), false));
            }
            publish();
            say(PREFIX + "§7Removed block §f" + (existing + 1) + "§7.");
            if (selections.size() >= 2) prompt();
            return;
        }
        selections.add(new Selection(p, build));
        publish();
        if (selections.size() == 1) {
            say(PREFIX + "§aStart block set. §7Look at the next block and press a route key.");
        } else {
            say(PREFIX + "§7Block §f" + selections.size() + " §7selected: "
                    + (build ? "§6build §7(can break and place)" : "§9pathfind §7(existing blocks only)") + "§7.");
            prompt();
        }
    }

    private static void publish() { shownSelections = List.copyOf(selections); }

    private static BlockPos lookedAtBlock(Minecraft mc) {
        Vec3 eye = mc.player.getEyePosition();
        Vec3 look = mc.player.getLookAngle();
        double dx = look.x, dy = look.y, dz = look.z;
        int x = (int) Math.floor(eye.x), y = (int) Math.floor(eye.y), z = (int) Math.floor(eye.z);
        int stepX = dx > 0 ? 1 : -1, stepY = dy > 0 ? 1 : -1, stepZ = dz > 0 ? 1 : -1;
        double tdx = dx == 0 ? Double.MAX_VALUE : Math.abs(1.0 / dx);
        double tdy = dy == 0 ? Double.MAX_VALUE : Math.abs(1.0 / dy);
        double tdz = dz == 0 ? Double.MAX_VALUE : Math.abs(1.0 / dz);
        double tmx = dx == 0 ? Double.MAX_VALUE : (dx > 0 ? (x + 1 - eye.x) : (eye.x - x)) * tdx;
        double tmy = dy == 0 ? Double.MAX_VALUE : (dy > 0 ? (y + 1 - eye.y) : (eye.y - y)) * tdy;
        double tmz = dz == 0 ? Double.MAX_VALUE : (dz > 0 ? (z + 1 - eye.z) : (eye.z - z)) * tdz;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        double t = 0;
        while (t <= LOOK_RANGE) {
            pos.set(x, y, z);
            BlockState st = mc.level.getBlockState(pos);
            if (!st.isAir() && !st.getCollisionShape(mc.level, pos).isEmpty()) return pos.immutable();
            if (tmx <= tmy && tmx <= tmz) { t = tmx; x += stepX; tmx += tdx; }
            else if (tmy <= tmz)          { t = tmy; y += stepY; tmy += tdy; }
            else                          { t = tmz; z += stepZ; tmz += tdz; }
        }
        return null;
    }

    // ── Chat ───────────────────────────────────────────────────────────────────────────────────────

    private static void prompt() {
        MutableComponent clear = Component.literal("§c§l[Clear Selection]").withStyle(s -> s
                .withClickEvent(new ClickEvent.RunCommand("/" + CMD + " clear"))
                .withHoverEvent(new HoverEvent.ShowText(Component.literal("§7Forget every highlighted block"))));
        MutableComponent gen = Component.literal("§a§l[Generate Route]").withStyle(s -> s
                .withClickEvent(new ClickEvent.RunCommand("/" + CMD + " generate"))
                .withHoverEvent(new HoverEvent.ShowText(Component.literal("§7Work out the fastest etherwarp route"))));
        say(Component.literal(PREFIX + "§7Generate a route? ").append(clear).append(Component.literal(" ")).append(gen));
    }

    private static void say(String msg) { say(Component.literal(msg)); }

    private static void say(Component msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) mc.player.sendSystemMessage(msg);
    }

    private static void clearSelection(boolean tell) {
        selections.clear();
        publish();
        if (tell) say(PREFIX + "§7Selection cleared.");
    }

    // ── Planning ───────────────────────────────────────────────────────────────────────────────────

    private static void listRoutes() {
        List<NucleusRouteStore.Saved> all = NucleusRouteStore.forLobby(lobby());
        if (all.isEmpty()) { say(PREFIX + "§7No saved routes for this lobby. They are kept for 12 hours."); return; }
        say(PREFIX + "§7Routes for this lobby (kept for 12 hours):");
        for (NucleusRouteStore.Saved r : all) {
            MutableComponent toggle = Component.literal(r.enabled ? "§a§l[ON]" : "§c§l[OFF]").withStyle(s -> s
                    .withClickEvent(new ClickEvent.RunCommand("/phantom routes toggle " + r.id))
                    .withHoverEvent(new HoverEvent.ShowText(Component.literal("§7Click to turn " + (r.enabled ? "off" : "on")))));
            MutableComponent lines = Component.literal(r.lines ? "§b[Lines: ON]" : "§8[Lines: OFF]").withStyle(s -> s
                    .withClickEvent(new ClickEvent.RunCommand("/phantom routes lines " + r.id))
                    .withHoverEvent(new HoverEvent.ShowText(Component.literal("§7Click to " + (r.lines ? "hide" : "draw") + " lines between the stops"))));
            MutableComponent del = Component.literal("§4[Delete]").withStyle(s -> s
                    .withClickEvent(new ClickEvent.RunCommand("/phantom routes delete " + r.id))
                    .withHoverEvent(new HoverEvent.ShowText(Component.literal("§7Click to delete this route"))));
            say(Component.literal("§f " + r.name + " §7(" + r.warps + " warps, " + r.turns + " turns) ")
                    .append(toggle).append(Component.literal(" ")).append(lines)
                    .append(Component.literal(" ")).append(del));
        }
    }

    private static void toggleRoute(int id) {
        NucleusRouteStore.Saved r = NucleusRouteStore.toggle(id);
        say(PREFIX + (r == null ? "§cNo route with that number." : "§f" + r.name + " §7is now " + (r.enabled ? "§aon" : "§coff") + "§7."));
        if (r != null) listRoutes();
    }

    private static void toggleLines(int id) {
        NucleusRouteStore.Saved r = NucleusRouteStore.toggleLines(id);
        say(PREFIX + (r == null ? "§cNo route with that number." : "§f" + r.name + " §7lines " + (r.lines ? "§aon" : "§coff") + "§7."));
        if (r != null) listRoutes();
    }

    private static void deleteRoute(int id) {
        say(PREFIX + (NucleusRouteStore.delete(id) ? "§7Route deleted." : "§cNo route with that number."));
        listRoutes();
    }

    private static void generate() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        if (!PhantomConfig.isNucleusRouteEnabled()) { say(PREFIX + "§cTurn on Nucleus Route Helper in the Mining tab first."); return; }
        if (!inCrystalHollows()) { say(PREFIX + "§cThis only works in the Crystal Hollows."); return; }
        if (selections.size() < 2) { say(PREFIX + "§cHighlight at least two blocks first."); return; }
        if (lobby() == null) { say(PREFIX + "§cStill identifying this lobby. Try again in a moment."); return; }
        if (!generating.compareAndSet(false, true)) { say(PREFIX + "§7Still working on the last route."); return; }

        List<Pos> points = new ArrayList<>();
        List<Boolean> build = new ArrayList<>();
        for (Selection s : selections) { points.add(s.pos()); build.add(s.build()); }

        int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE;
        int x1 = Integer.MIN_VALUE, y1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
        for (Pos p : points) {
            x0 = Math.min(x0, p.x()); x1 = Math.max(x1, p.x());
            y0 = Math.min(y0, p.y()); y1 = Math.max(y1, p.y());
            z0 = Math.min(z0, p.z()); z1 = Math.max(z1, p.z());
        }
        final int mxz = 42, my = 30;
        x0 -= mxz; x1 += mxz; z0 -= mxz; z1 += mxz;
        y0 = Math.max(-64, y0 - my); y1 = Math.min(319, y1 + my);
        if (VoxelGrid.volume(x0, y0, z0, x1, y1, z1) > MAX_SNAPSHOT_VOLUME) {
            generating.set(false);
            say(PREFIX + "§cThose blocks are too far apart to plan in one go.");
            return;
        }

        say(PREFIX + "§7Working out the route...");
        VoxelGrid grid = VoxelGrid.snapshot(mc.level, x0, y0, z0, x1, y1, z1);
        solveAsync(points, build, grid, lobby(), true);
    }

    private record Pending(List<Pos> points, List<Boolean> build, VoxelGrid grid, String lobby, NucleusRouteSolver.Result altered) {}

    private static volatile Pending pending;

    private static void solveAsync(List<Pos> points, List<Boolean> build, VoxelGrid grid, String lobby, boolean allowShift) {
        Minecraft mc = Minecraft.getInstance();
        Thread t = new Thread(() -> {
            NucleusRouteSolver.Result result;
            try {
                result = new NucleusRouteSolver(grid).allowStartShift(allowShift).solve(points, build);
            } catch (RuntimeException | OutOfMemoryError e) {
                PhantomAddons.LOGGER.error("[PhantomAddons] Nucleus route failed", e);
                result = new NucleusRouteSolver.Result();
                result.error = "Something went wrong while planning (see the log).";
            }
            NucleusRouteSolver.Result done = result;
            mc.execute(() -> {
                generating.set(false);
                if (done.error != null) { say(PREFIX + "§c" + done.error); return; }
                if (allowShift) {
                    if (selections.size() != points.size()) return; // changed while planning
                    // The selection is finished; the next block you pick starts a new route.
                    selections.clear();
                    publish();
                }
                if (allowShift && done.movedStart != null) {
                    pending = new Pending(points, build, grid, lobby, done);
                    offerStart(points.get(0), done);
                } else {
                    save(done, lobby, points.get(0));
                }
            });
        }, "phantom-nucleus-route");
        t.setDaemon(true);
        t.start();
    }

    private static String describe(NucleusRouteSolver.Result r) {
        return "§f" + r.warps + " §7etherwarps, §f" + r.turns + " §7angle change" + (r.turns == 1 ? "" : "s")
                + ", §f" + String.format("%.0f", r.distance) + " §7blocks, §f" + r.stops.size() + " §7stops";
    }

    private static String xyz(Pos p) { return p.x() + " " + p.y() + " " + p.z(); }

    private static void offerStart(Pos selected, NucleusRouteSolver.Result r) {
        say(PREFIX + "§eA better route starts " + String.format("%.1f", selected.dist(r.movedStart))
                + " blocks away: §f" + xyz(selected) + " §e-> §f" + xyz(r.movedStart));
        say(PREFIX + "§7Would save: " + describe(r));
        MutableComponent yes = Component.literal("§a§l[Yes]").withStyle(s -> s
                .withClickEvent(new ClickEvent.RunCommand("/" + CMD + " start yes"))
                .withHoverEvent(new HoverEvent.ShowText(Component.literal("§7Save the route from the new start"))));
        MutableComponent no = Component.literal("§c§l[No]").withStyle(s -> s
                .withClickEvent(new ClickEvent.RunCommand("/" + CMD + " start no"))
                .withHoverEvent(new HoverEvent.ShowText(Component.literal("§7Plan again from the block you selected"))));
        say(Component.literal(PREFIX + "§eApprove Altered Start Position ").append(yes).append(Component.literal(" ")).append(no));
    }

    private static void answerStart(boolean yes) {
        Pending p = pending;
        pending = null;
        if (p == null || !java.util.Objects.equals(p.lobby(), lobby())) {
            say(PREFIX + "§7There is no altered start waiting for an answer.");
            return;
        }
        if (yes) {
            save(p.altered(), p.lobby(), p.points().get(0));
            return;
        }
        if (!generating.compareAndSet(false, true)) { say(PREFIX + "§7Still working on the last route."); return; }
        say(PREFIX + "§7Planning again from the block you selected...");
        solveAsync(p.points(), p.build(), p.grid(), p.lobby(), false);
    }

    private static void save(NucleusRouteSolver.Result r, String lobby, Pos selected) {
        NucleusRouteStore.Saved saved = NucleusRouteStore.add(r.stops, r.warps, r.turns, lobby);
        Pos start = r.stops.get(0).pos();
        say(PREFIX + "§a" + saved.name + " saved §7for this lobby (kept 12 hours): " + describe(r));
        say(PREFIX + "§7Start: §f" + xyz(start) + (start.equals(selected) ? " §7(the block you selected)" : " §7(moved from " + xyz(selected) + ")")
                + "§7. Destination: §f" + xyz(r.stops.get(r.stops.size() - 1).pos()));
    }
}
