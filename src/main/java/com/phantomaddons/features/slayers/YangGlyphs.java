package com.phantomaddons.features.slayers;

import com.phantomaddons.PhantomConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class YangGlyphs {

    public static final String SOUND = "slayer_yang_glyph";

    private static final double THROWN_FROM = 4.0;     // how close to the boss a thrown beacon first appears
    private static final int    SEARCH = 2;            // how far from where it vanished the block may be
    private static final int    PENDING_TICKS = 20;    // the block can arrive a little after the entity goes
    private static final int    MAX_FLIGHT_TICKS = 100;

    private static final class Flight {
        Vec3 pos;
        int age;
        Flight(Vec3 pos) { this.pos = pos; }
    }

    private static final class Pending {
        final Vec3 pos;
        int ticks = PENDING_TICKS;
        Pending(Vec3 pos) { this.pos = pos; }
    }

    private static final Map<Entity, Flight> flights = new HashMap<>();
    private static final Set<Entity> finished = new HashSet<>();
    private static final List<Pending> pending = new ArrayList<>();
    private static final List<BlockPos> glyphs = new ArrayList<>();

    private static EnderMan boss;
    private static boolean wasHolding;

    private YangGlyphs() {}

    public static List<BlockPos> glyphs() { return glyphs; }

    public static void reset() {
        flights.clear();
        finished.clear();
        pending.clear();
        glyphs.clear();
        boss = null;
        wasHolding = false;
    }

    public static void tick(Minecraft mc) {
        boolean notify = PhantomConfig.isSlayerGlyphNotifyEnabled();
        boolean find = PhantomConfig.isSlayerGlyphTracerEnabled() || PhantomConfig.isSlayerGlyphHighlightEnabled();
        if (mc.level == null || (!notify && !find) || !SlayerQuest.fighting(SlayerType.ENDERMAN)) {
            if (boss != null || !glyphs.isEmpty() || !flights.isEmpty() || !pending.isEmpty()) reset();
            return;
        }

        SlayerBosses.Boss mine = SlayerBosses.mine();
        if (mine != null && mine.entity instanceof EnderMan e && e != boss) {
            boss = e;
            wasHolding = false;
        }
        if (boss != null && boss.isRemoved()) boss = null;

        if (boss != null) {
            BlockState carried = boss.getCarriedBlock();
            boolean holding = carried != null && carried.is(Blocks.BEACON);
            if (notify && wasHolding && !holding && boss.isAlive()) {
                SlayerAlerts.show("glyph", "YANG GLYPH!", 0xFF5555);
                PhantomConfig.playNotificationSound(SOUND);
            }
            wasHolding = holding;
        }

        if (find) trace(mc);
        else {
            flights.clear();
            pending.clear();
            glyphs.clear();
        }
    }

    private static void trace(Minecraft mc) {
        if (boss != null) {
            for (Entity e : mc.level.entitiesForRendering()) {
                if (flights.containsKey(e) || finished.contains(e) || !carriesBeacon(e)) continue;
                double dx = e.getX() - boss.getX(), dz = e.getZ() - boss.getZ();
                if (dx * dx + dz * dz <= THROWN_FROM * THROWN_FROM) flights.put(e, new Flight(e.position()));
            }
        }

        for (Iterator<Map.Entry<Entity, Flight>> it = flights.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Entity, Flight> entry = it.next();
            Entity e = entry.getKey();
            Flight flight = entry.getValue();
            if (e.isRemoved() || !carriesBeacon(e)) {
                pending.add(new Pending(flight.pos));
                finished.add(e);
                it.remove();
                continue;
            }
            boolean still = e.position().distanceToSqr(flight.pos) < 0.0025;
            flight.pos = e.position();
            flight.age++;
            if (e instanceof ArmorStand && still && flight.age > 5 && addGlyph(mc, flight.pos)) {
                finished.add(e);
                it.remove();
            } else if (flight.age > MAX_FLIGHT_TICKS) {
                finished.add(e);
                it.remove();
            }
        }
        finished.removeIf(Entity::isRemoved);

        pending.removeIf(p -> addGlyph(mc, p.pos) || --p.ticks <= 0);
        glyphs.removeIf(pos -> !mc.level.getBlockState(pos).is(Blocks.BEACON));
    }

    private static boolean addGlyph(Minecraft mc, Vec3 from) {
        BlockPos centre = BlockPos.containing(from);
        BlockPos best = null;
        double bestSq = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.betweenClosed(centre.offset(-SEARCH, -SEARCH, -SEARCH), centre.offset(SEARCH, SEARCH, SEARCH))) {
            if (glyphs.contains(pos) || !mc.level.getBlockState(pos).is(Blocks.BEACON)) continue;
            double d = Vec3.atCenterOf(pos).distanceToSqr(from);
            if (d < bestSq) {
                bestSq = d;
                best = pos.immutable();
            }
        }
        if (best == null) return false;
        glyphs.add(best);
        return true;
    }

    private static boolean carriesBeacon(Entity e) {
        if (e instanceof FallingBlockEntity falling) return falling.getBlockState().is(Blocks.BEACON);
        return e instanceof ArmorStand stand && ((LivingEntity) stand).getItemBySlot(EquipmentSlot.HEAD).is(Items.BEACON);
    }
}
