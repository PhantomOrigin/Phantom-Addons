package com.phantomaddons.features.slayers;

import com.phantomaddons.PhantomConfig;
import com.phantomaddons.utils.TextUtil;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class VampireFight {

    public static final String ICE_SOUND   = "slayer_ice";
    public static final String MELON_SOUND = "slayer_melon";

    private static final double TAG_REACH_SQ = 2.5 * 2.5;
    private static final Pattern MANIA_TIME = Pattern.compile("MANIA\\D*?([0-9]+(?:\\.[0-9]+)?)s");
    private static final int MANIA_TICKS = 520;

    public static final class Boss {
        public final LivingEntity entity;   // null when only the name tag was found
        private final Vec3 fallback;
        public final List<String> tags;

        Boss(LivingEntity entity, Vec3 fallback, List<String> tags) {
            this.entity = entity;
            this.fallback = fallback;
            this.tags = tags;
        }

        public Vec3 position() {
            return entity != null ? entity.position() : fallback;
        }

        public boolean tagged(String what) {
            for (String tag : tags) if (!tag.contains("Spawned by") && tag.contains(what)) return true;
            return false;
        }
    }

    record Label(Vec3 position, String text, int color) {}

    private static final Set<Integer> attacked = new HashSet<>();
    private static List<Boss> bosses = List.of();
    private static Level level;
    private static boolean ice, mania, onGreen, melon;

    private VampireFight() {}

    public static List<Boss> bosses() { return bosses; }

    static boolean iceActive()   { return ice; }
    static boolean maniaActive() { return mania; }
    static boolean onGreen()     { return onGreen; }
    static boolean melonActive() { return melon; }

    public static void register() {
        AttackEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
            if (world.isClientSide() && entity instanceof Player target && target.getUUID().version() != 4) {
                attacked.add(target.getId());
            }
            return InteractionResult.PASS;
        });
    }

    public static void reset() {
        attacked.clear();
        clear();
    }

    private static void clear() {
        bosses = List.of();
        ice = false;
        mania = false;
        onGreen = false;
        melon = false;
    }

    private static boolean anyFeature() {
        return PhantomConfig.isSlayerStakeHudEnabled() || PhantomConfig.isSlayerStakeTintEnabled()
                || PhantomConfig.isSlayerIceReminderEnabled() || PhantomConfig.isSlayerManiaHelperEnabled()
                || PhantomConfig.isSlayerManiaTimerEnabled() || PhantomConfig.isSlayerMelonWarningEnabled()
                || PhantomConfig.isSlayerSpringHighlightEnabled() || PhantomConfig.isSlayerSpringTracerEnabled()
                || PhantomConfig.isSlayerIchorHighlightEnabled() || PhantomConfig.isSlayerClotgoyleHelperEnabled();
    }

    public static void tick(Minecraft mc) {
        if (mc.level != level) {
            level = mc.level;
            attacked.clear();   // ids start again in a new world
        }
        if (mc.level == null || mc.player == null || !anyFeature()) {
            clear();
            return;
        }

        List<Boss> found = new ArrayList<>();
        SlayerBosses.Boss mine = SlayerQuest.fighting(SlayerType.VAMPIRE) ? SlayerBosses.mine() : null;
        if (mine != null) {
            List<String> tags = tagsNear(mc.level, mine.position());
            if (!tags.contains(mine.text)) tags.add(mine.text);
            found.add(new Boss(mine.entity, mine.position(), tags));
        }
        for (int id : attacked) {
            if (!(mc.level.getEntity(id) instanceof Player target) || target.isRemoved()) continue;
            if (mine != null && mine.entity == target) continue;
            List<String> tags = tagsNear(mc.level, target.position());
            if (tags.stream().anyMatch(SlayerType.VAMPIRE::matches)) {
                found.add(new Boss(target, target.position(), tags));
            }
        }
        bosses = found;

        boolean nowIce = PhantomConfig.isSlayerIceReminderEnabled() && anyTagged("TWINCLAWS");
        if (nowIce && !ice) PhantomConfig.playNotificationSound(ICE_SOUND);
        ice = nowIce;

        mania = PhantomConfig.isSlayerManiaHelperEnabled() && anyTagged("MANIA");
        onGreen = mania && onGreenTerracotta(mc);

        boolean nowMelon = PhantomConfig.isSlayerMelonWarningEnabled() && !found.isEmpty()
                && mc.player.getHealth() > 0 && mc.player.getHealth() <= PhantomConfig.getSlayerMelonHearts() * 2f;
        if (nowMelon && !melon) PhantomConfig.playNotificationSound(MELON_SOUND);
        melon = nowMelon;
    }

    private static boolean anyTagged(String what) {
        for (Boss boss : bosses) if (boss.tagged(what)) return true;
        return false;
    }

    private static List<String> tagsNear(net.minecraft.client.multiplayer.ClientLevel level, Vec3 at) {
        List<String> out = new ArrayList<>();
        for (Entity e : level.entitiesForRendering()) {
            if (!(e instanceof ArmorStand stand) || stand.getCustomName() == null) continue;
            double dx = stand.getX() - at.x, dy = stand.getY() - at.y, dz = stand.getZ() - at.z;
            if (dx * dx + dz * dz > TAG_REACH_SQ || dy < -1.5 || dy > 5.0) continue;
            out.add(TextUtil.stripColor(stand.getCustomName().getString()));
        }
        return out;
    }

    private static boolean onGreenTerracotta(Minecraft mc) {
        BlockPos pos = mc.player.blockPosition().below();
        for (int i = 0; i < 4; i++, pos = pos.below()) {
            BlockState state = mc.level.getBlockState(pos);
            if (!state.isAir()) {
                return BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath().equals("green_terracotta");
            }
        }
        return false;
    }

    static List<Label> maniaLabels(float tickDelta) {
        if (!PhantomConfig.isSlayerManiaTimerEnabled() || bosses.isEmpty()) return List.of();
        List<Label> out = new ArrayList<>();
        for (Boss boss : bosses) {
            if (boss.entity == null || !boss.tagged("MANIA")) continue;
            double left = maniaLeft(boss);
            if (left <= 0) continue;
            Vec3 at = boss.entity.getPosition(tickDelta).add(0, boss.entity.getBbHeight() + 1.4, 0);
            out.add(new Label(at, String.format(Locale.ROOT, "MANIA %.1fs", left), 0xFFFF5555));
        }
        return out;
    }

    private static double maniaLeft(Boss boss) {
        for (String tag : boss.tags) {
            Matcher m = MANIA_TIME.matcher(tag);
            if (m.find()) return Double.parseDouble(m.group(1));
        }
        Entity mount = boss.entity.getVehicle();
        return mount == null ? 0 : (MANIA_TICKS - mount.tickCount) / 20.0;
    }
}
