package com.phantomaddons.features.slayers;

import com.phantomaddons.PhantomAddons;
import com.phantomaddons.PhantomConfig;
import com.phantomaddons.utils.ServerTicks;
import com.phantomaddons.utils.TextUtil;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

public final class DemonSpawnTimer {

    public static final float BASE_SCALE = 2.0f;

    private static final int RELEASE_TICKS = 41;
    private static final int NAME_DELAY_TICKS = 40;
    private static final int HOLD_TICKS = 4;
    private static final long TICK_NANOS = 50_000_000L;
    private static final double BOSS_RANGE = 12.0;
    private static final double SIDE_OFFSET = 3.1;
    private static final double HANG_HEIGHT = 3.0;
    private static final Pattern QUAZII = Pattern.compile("\\bQUAZII\\b");
    private static final Pattern TYPHOEUS = Pattern.compile("\\bTYPHOEUS\\b");

    private static final class Demon {
        final String kind;
        final LivingEntity body;
        final ArmorStand tag;
        final long seenTick = ServerTicks.count();
        final long seenNanos = System.nanoTime();
        long ready = seenTick + RELEASE_TICKS;
        long readyNanos = seenNanos + RELEASE_TICKS * TICK_NANOS;
        boolean hung;
        boolean dropped;
        boolean hurt;
        String status = "";

        Demon(String kind, LivingEntity body, ArmorStand tag) {
            this.kind = kind; this.body = body; this.tag = tag;
        }

        void readyNow() {
            ready = Math.min(ready, ServerTicks.count());
            readyNanos = Math.min(readyNanos, System.nanoTime());
        }

        void log(String what) {
            long now = System.nanoTime();
            PhantomAddons.LOGGER.info("[DemonTimer] {} +{} ticks, +{} ms: {} (countdown at {})", kind,
                    ServerTicks.count() - seenTick, (now - seenNanos) / 1_000_000, what,
                    text(left(ServerTicks.count(), now, ready, readyNanos)));
        }
    }

    record Label(Vec3 position, String name, String text) {}

    private static final Map<Integer, Demon> demons = new HashMap<>();
    private static List<Vec3> expected = List.of();
    private static long phaseStart = -1;
    private static boolean named;

    private DemonSpawnTimer() {}

    public static void reset() {
        demons.clear();
        expected = List.of();
        phaseStart = -1;
        named = false;
    }

    private static boolean wanted() {
        return PhantomConfig.isSlayerDemonTimerEnabled() || PhantomConfig.isSlayerAttunementColours()
                || PhantomConfig.isSlayerDaggerHud();
    }

    static void tick(Minecraft mc) {
        if (mc.level == null || mc.player == null || !wanted() || SlayerQuest.type() != SlayerType.BLAZE) {
            reset();
            return;
        }

        long start = SlayerTimer.demonStartTick();
        if (start != phaseStart) {
            if (start < 0) {
                demons.clear();
                named = false;
            }
            expected = start < 0 ? List.of() : expectedPlaces(mc);
            phaseStart = start;
        }

        demons.values().removeIf(d -> {
            if (!d.tag.isRemoved() && !SlayerBosses.belongsToMe(mc, d.tag)) return true;   // another player's
            if (!d.body.isRemoved() && d.body.isAlive()) return false;
            d.log("gone");
            return true;
        });
        if (!demons.isEmpty()) named = true;
        for (Demon d : demons.values()) {
            boolean riding = d.body.getVehicle() instanceof ArmorStand;
            if (d.hung && d.body.getVehicle() == null && !d.dropped) {
                d.dropped = true;
                d.log("off its armor stand");
                d.readyNow();
            }
            if (d.body.hurtTime > 0) {
                if (!d.hurt) d.log("first hurt");
                d.hurt = true;
                d.readyNow();
            }
            d.hung |= riding;
            String status = status(d.body);
            if (!status.equals(d.status)) {
                d.status = status;
                d.log("tags " + status);
            }
        }
    }

    static List<LivingEntity> bodies() {
        List<LivingEntity> out = new ArrayList<>();
        for (Demon d : demons.values()) if (!d.body.isRemoved() && d.body.isAlive()) out.add(d.body);
        return out;
    }

    private static String status(LivingEntity demon) {
        List<String> names = new ArrayList<>();
        for (ArmorStand tag : demon.level().getEntitiesOfClass(ArmorStand.class, demon.getBoundingBox().inflate(0.3, 2.0, 0.3))) {
            if (tag.getCustomName() == null) continue;
            String name = TextUtil.stripColor(tag.getCustomName().getString()).replaceAll("\\d\\d:\\d\\d", "").trim();
            if (!name.endsWith("SLAYER BOSS")) names.add(name);
        }
        names.sort(null);
        return String.join(" | ", names);
    }

    public static void onEntityData(int id) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !wanted() || SlayerQuest.type() != SlayerType.BLAZE) return;
        if (!(mc.level.getEntity(id) instanceof ArmorStand tag) || tag.getCustomName() == null) return;
        String kind = kind(tag.getCustomName().getString());
        if (kind == null) return;

        LivingEntity body = body(mc.level, tag, kind);
        if (body == null || demons.containsKey(body.getId())) return;
        Vec3 boss = SlayerTimer.bossPosition();
        if (boss != null && body.position().subtract(boss).horizontalDistance() > BOSS_RANGE) return;
        if (!SlayerBosses.belongsToMe(mc, tag)) return;
        Demon demon = new Demon(kind, body, tag);
        demons.put(body.getId(), demon);
        demon.log("name tag seen" + sideCheck(kind, body.position()));
    }

    private static String kind(String name) {
        String text = Normalizer.normalize(TextUtil.stripColor(name), Normalizer.Form.NFKC).toUpperCase(Locale.ROOT);
        return QUAZII.matcher(text).find() ? "QUAZII" : TYPHOEUS.matcher(text).find() ? "TYPHOEUS" : null;
    }

    private static LivingEntity body(Level level, ArmorStand tag, String kind) {
        String mobType = kind.equals("QUAZII") ? "wither_skeleton" : "zombified_piglin";
        if (level.getEntity(tag.getId() - 1) instanceof LivingEntity mob && isMob(mob, mobType)) return mob;
        LivingEntity best = null;
        double bestSq = 2.25;
        for (Entity e : level.getEntities(tag, tag.getBoundingBox().inflate(1.5, 4.5, 1.5))) {
            if (!(e instanceof LivingEntity mob) || !isMob(mob, mobType)) continue;
            double dx = mob.getX() - tag.getX(), dz = mob.getZ() - tag.getZ(), sq = dx * dx + dz * dz;
            if (sq <= bestSq) {
                bestSq = sq;
                best = mob;
            }
        }
        return best;
    }

    private static boolean isMob(LivingEntity mob, String type) {
        return !(mob instanceof Player) && mob.isAlive() && mob.getType().toShortString().equals(type);
    }

    private static String sideCheck(String kind, Vec3 at) {
        if (expected.size() != 2) return "";
        String side = at.distanceToSqr(expected.get(0)) < at.distanceToSqr(expected.get(1)) ? "QUAZII" : "TYPHOEUS";
        return side.equals(kind) ? ", on its expected side" : ", on the side expected for " + side;
    }

    private static List<Vec3> expectedPlaces(Minecraft mc) {
        LivingEntity mob = SlayerTimer.bossMob();
        Vec3 boss = mob != null ? mob.position() : SlayerTimer.bossPosition();
        if (boss == null) return List.of();
        double dx = mc.player.getX() - boss.x, dz = mc.player.getZ() - boss.z, d = Math.hypot(dx, dz);
        if (d < 1e-6) return List.of();
        double ox = -SIDE_OFFSET * dz / d, oz = SIDE_OFFSET * dx / d;
        double y = ground(mc.level, boss) + HANG_HEIGHT;
        return List.of(new Vec3(boss.x - ox, y, boss.z - oz), new Vec3(boss.x + ox, y, boss.z + oz));
    }

    private static double ground(Level level, Vec3 from) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int bx = Mth.floor(from.x), bz = Mth.floor(from.z), top = Mth.floor(from.y);
        for (int by = top; by >= top - 8 && by >= level.getMinY(); by--) {
            pos.set(bx, by, bz);
            VoxelShape shape = level.getBlockState(pos).getCollisionShape(level, pos);
            if (!shape.isEmpty()) return by + shape.max(Direction.Axis.Y);
        }
        return from.y;
    }

    private static boolean visible(long now, long nowNanos, long ready, long readyNanos) {
        return now < ready + HOLD_TICKS || nowNanos < readyNanos + HOLD_TICKS * TICK_NANOS;
    }

    private static int left(long now, long nowNanos, long ready, long readyNanos) {
        return (int) Math.max(0, Math.max((ready - now) * 5, (readyNanos - nowNanos) / 10_000_000));
    }

    private static String text(int cs) {
        return String.format(Locale.ROOT, "%d.%02ds", cs / 100, cs % 100);
    }

    static int textColor() { return 0xFF000000 | PhantomConfig.getSlayerDemonTimerColor(); }

    static List<Label> labels(float tickDelta) {
        List<Label> out = new ArrayList<>();
        if (phaseStart < 0 || !PhantomConfig.isSlayerDemonTimerEnabled() || !PhantomConfig.isSlayerDemonTimerWorld()) return out;
        long now = ServerTicks.count(), nowNanos = System.nanoTime();
        if (!named) {
            long ready = phaseStart + NAME_DELAY_TICKS + RELEASE_TICKS;
            long readyNanos = SlayerTimer.demonStartNanos() + (NAME_DELAY_TICKS + RELEASE_TICKS) * TICK_NANOS;
            if (visible(now, nowNanos, ready, readyNanos)) {
                for (int i = 0; i < expected.size(); i++) {
                    out.add(label(expected.get(i), i == 0 ? "QUAZII" : "TYPHOEUS", left(now, nowNanos, ready, readyNanos)));
                }
            }
        }
        for (Demon d : demons.values()) {
            if (visible(now, nowNanos, d.ready, d.readyNanos)) {
                out.add(label(d.body.getPosition(tickDelta), d.kind, left(now, nowNanos, d.ready, d.readyNanos)));
            }
        }
        return out;
    }

    private static Label label(Vec3 feet, String kind, int cs) {
        String name = !PhantomConfig.isSlayerDemonTimerNames() ? null : kind.equals("QUAZII") ? "Quazii" : "Typhoeus";
        return new Label(feet.add(0, -0.5, 0), name, text(cs));
    }

    private static String hudText() {
        if (phaseStart < 0 || !PhantomConfig.isSlayerDemonTimerEnabled() || !PhantomConfig.isSlayerDemonTimerHud()) return null;
        long now = ServerTicks.count(), nowNanos = System.nanoTime();
        long latest = Long.MIN_VALUE, latestNanos = Long.MIN_VALUE;
        if (!named) {
            latest = phaseStart + NAME_DELAY_TICKS + RELEASE_TICKS;
            latestNanos = SlayerTimer.demonStartNanos() + (NAME_DELAY_TICKS + RELEASE_TICKS) * TICK_NANOS;
        }
        for (Demon d : demons.values()) {
            latest = Math.max(latest, d.ready);
            latestNanos = latestNanos == Long.MIN_VALUE ? d.readyNanos : Math.max(latestNanos, d.readyNanos);
        }
        if (latest == Long.MIN_VALUE || !visible(now, nowNanos, latest, latestNanos)) return null;
        int cs = left(now, nowNanos, latest, latestNanos);
        return String.format(Locale.ROOT, "%d:%02d", cs / 100, cs % 100);
    }

    public static void register() {
        HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT,
                Identifier.fromNamespaceAndPath("phantomaddons", "demon_spawn_timer"),
                (ctx, tc) -> {
                    Minecraft mc = Minecraft.getInstance();
                    if (mc.player == null || mc.font == null) return;
                    String text = hudText();
                    if (text == null) return;

                    float cx = PhantomConfig.getSlayerDemonHudX() * mc.getWindow().getGuiScaledWidth();
                    float cy = PhantomConfig.getSlayerDemonHudY() * mc.getWindow().getGuiScaledHeight();
                    float s = BASE_SCALE * PhantomConfig.getSlayerDemonHudScale();

                    var matrices = ctx.pose();
                    matrices.pushMatrix();
                    matrices.translate(cx, cy);
                    matrices.scale(s, s);
                    ctx.text(mc.font, text, -mc.font.width(text) / 2, 0, textColor(), true);
                    matrices.popMatrix();
                });
    }
}
