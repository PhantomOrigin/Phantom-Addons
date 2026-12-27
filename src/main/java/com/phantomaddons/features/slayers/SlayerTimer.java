package com.phantomaddons.features.slayers;

import com.phantomaddons.PhantomAddons;
import com.phantomaddons.PhantomConfig;
import com.phantomaddons.utils.ServerTicks;
import com.phantomaddons.utils.TextUtil;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class SlayerTimer {

    private record Mark(long nanos, long tick) {
        static Mark now() { return new Mark(System.nanoTime(), ServerTicks.count()); }
    }

    private static final Pattern HEALTH = Pattern.compile(
            "(?:^|\\s)([0-9]+(?:\\.[0-9]+)?[kKmMbB]?)(?:/([0-9]+(?:\\.[0-9]+)?[kKmMbB]?))?\\s*\u2764");
    private static final String RULE = "\u00a78----------------------------------------";
    private static final long MAX_TAG_LEAD_NANOS = 3_000_000_000L;
    private static final long DEATH_TO_CHAT_NANOS = 3_000_000_000L;
    private static final double NEAR = 10.0;
    private static final long NOT_FOUND_NANOS = 6_000_000_000L;

    private static final Map<Integer, Mark> firstSeen = new HashMap<>();
    private static final List<Mark> marks = new ArrayList<>();   // the start, then each phase change
    private static Object level;
    private static SlayerType type;
    private static Mark spawned;
    private static Mark death;
    private static int tagId = -1;       // the boss's health tag, -1 while it has none
    private static int demonTagId = -1;  // the tag whose removal started the current demons
    private static LivingEntity mob;
    private static Vec3 lastPos;
    private static boolean fromTag;      // the start is the boss tag appearing, not only the sidebar
    private static boolean reportedMissing;
    private static boolean appeared;     // the boss itself has been seen, not only the sidebar's word for it
    private static String lastRejected = "";

    private SlayerTimer() {}

    public static void register() {
        ClientEntityEvents.ENTITY_UNLOAD.register((entity, world) -> onUnload(entity));
    }

    public static void reset() {
        clearFight();
        firstSeen.clear();
    }

    static void clearFight() {
        marks.clear();
        type = null;
        spawned = null;
        death = null;
        tagId = -1;
        demonTagId = -1;
        mob = null;
        lastPos = null;
        fromTag = false;
        reportedMissing = false;
        appeared = false;
        lastRejected = "";
    }

    static void onSpawn(SlayerType t) {
        if (spawned != null && type == t) return;
        clearFight();
        type = t;
        spawned = Mark.now();
        log(t + " boss out, going by the sidebar");
    }

    static void tick(Minecraft mc) {
        if (mc.level != level) {
            level = mc.level;
            firstSeen.clear();
        }
        if (mc.level == null || spawned == null) return;

        SlayerBosses.Boss mine = SlayerBosses.mine();
        if (mine != null && mine.kind != type) mine = null;
        if (marks.isEmpty()) {
            if (mine == null) {
                if (!reportedMissing && System.nanoTime() - spawned.nanos() > NOT_FOUND_NANOS) {
                    reportedMissing = true;
                    logTags(mc);
                }
                return;
            }
            take(mc, mine);
        } else if (mine != null && mine.stand.getId() != tagId && isFresh(firstSeen.get(mine.stand.getId()))
                && ((!fromTag && (marks.size() == 1 || (inDemons() && healthPhase(mine.text) == 1))) || someoneElses(mc))) {
            marks.clear();
            demonTagId = -1;
            take(mc, mine);
        }

        if (!appeared && mine != null && mine.entity != null) {
            appeared = true;
            log("boss appeared");
            SlayerArrows.onBossAppeared(type);
        }

        if (tagId != -1 && mc.level.getEntity(tagId) instanceof ArmorStand stand) lastPos = stand.position();
        if (mine != null && mine.entity != null && (tagId == -1 || mine.stand.getId() == tagId)) {
            if (!inDemons() && mine.entity != mob && (tagId != -1 || death == null)) {
                mob = mine.entity;
                death = null;
            }
            if (tagId == -1 && !inDemons()) tagId = mine.stand.getId();
        }
    }

    private static boolean isFresh(Mark seen) {
        return seen != null && spawned.nanos() - seen.nanos() <= MAX_TAG_LEAD_NANOS;
    }

    private static boolean someoneElses(Minecraft mc) {
        return marks.size() == 1 && tagId != -1 && mc.level.getEntity(tagId) instanceof ArmorStand stand
                && !SlayerBosses.belongsToMe(mc, stand);
    }

    private static void take(Minecraft mc, SlayerBosses.Boss boss) {
        Mark seen = firstSeen.get(boss.stand.getId());
        fromTag = isFresh(seen);
        marks.add(fromTag ? seen : spawned);
        tagId = boss.stand.getId();
        mob = null;
        log(String.format(Locale.ROOT, "took tag %d \"%s\" as the boss: %s, %.1f blocks away", tagId, boss.text,
                fromTag ? "newly appeared" : "there before the boss", Math.sqrt(boss.stand.distanceToSqr(mc.player))));
    }

    private static void log(String message) {
        PhantomAddons.LOGGER.info("[SlayerTimer] {}", message);
    }

    private static void logTags(Minecraft mc) {
        log("no " + type + " boss found yet; tags around:");
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof ArmorStand stand) || stand.getCustomName() == null) continue;
            String name = TextUtil.stripColor(stand.getCustomName().getString());
            if (!type.matches(name) && !name.contains("Spawned by")) continue;
            log(String.format(Locale.ROOT, "  tag %d \"%s\" %.1f blocks away", stand.getId(), name,
                    Math.sqrt(stand.distanceToSqr(mc.player))));
        }
    }

    public static void onEntityData(int id) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        Entity entity = mc.level.getEntity(id);

        if (entity != null && entity == mob && (mob.getHealth() <= 0 || !mob.isAlive())) sawDeath();
        if (!(entity instanceof ArmorStand stand) || SlayerQuest.type() == null) return;

        Component custom = stand.getCustomName();
        if (custom == null) return;
        String name = TextUtil.stripColor(custom.getString());

        SlayerType kind = null;
        for (SlayerType t : SlayerType.values()) if (t.matches(name)) kind = t;
        if (kind == null) return;
        firstSeen.putIfAbsent(id, Mark.now());

        if (kind != type || marks.isEmpty() || lastPos == null
                || stand.position().distanceToSqr(lastPos) > NEAR * NEAR) return;

        if (type == SlayerType.SPIDER && marks.size() == 1 && name.contains("Conjoined Brood")
                && SlayerBosses.belongsToMe(mc, stand)) {
            marks.add(Mark.now());
            tagId = id;
            log("phase 2 started: " + name);
            return;
        }

        if (type != SlayerType.BLAZE || !inDemons() || !HEALTH.matcher(name).find()) return;
        int phase = healthPhase(name);
        if (id == demonTagId && phase == marks.size() - 1) {
            marks.remove(marks.size() - 1);   // the same tag was only reloaded, the demons never started
            tagId = id;
            log("tag " + id + " came back unchanged, not demons after all");
        } else if (name.contains("/") && phase == marks.size() + 1 && SlayerBosses.belongsToMe(mc, stand)) {
            marks.add(Mark.now());
            tagId = id;
            log("demons ended: " + name);
        } else if (!name.equals(lastRejected)) {
            lastRejected = name;
            log("in demons, not taken as their end (health says phase " + phase + ", now " + marks.size() + "): " + name);
        }
    }

    private static void sawDeath() {
        if (death == null) death = Mark.now();
    }

    private static void onUnload(Entity entity) {
        if (entity == mob && !mob.isAlive()) sawDeath();
        if (entity.getId() != tagId) return;
        tagId = -1;
        if (entity instanceof ArmorStand stand && isDead(stand)) return;   // it died, no demons follow
        if (type == SlayerType.BLAZE && (marks.size() == 1 || marks.size() == 3)) {
            marks.add(Mark.now());
            demonTagId = entity.getId();
            log("demons started: tag " + demonTagId + " gone");
        }
    }

    private static boolean isDead(ArmorStand stand) {
        if (stand.getCustomName() == null) return false;
        Matcher m = HEALTH.matcher(TextUtil.stripColor(stand.getCustomName().getString()));
        return m.find() && health(m.group(1)) == 0;
    }

    static boolean inDemons() {
        return type == SlayerType.BLAZE && (marks.size() == 2 || marks.size() == 4);
    }

    private static int healthPhase(String name) {
        Matcher m = HEALTH.matcher(name);
        if (!m.find() || m.group(2) == null) return 1;
        double fraction = health(m.group(1)) / health(m.group(2));
        return fraction > 2.0 / 3.0 ? 1 : fraction > 1.0 / 3.0 ? 3 : 5;
    }

    private static double health(String text) {
        double scale = switch (Character.toLowerCase(text.charAt(text.length() - 1))) {
            case 'k' -> 1e3;
            case 'm' -> 1e6;
            case 'b' -> 1e9;
            default -> 1;
        };
        return Double.parseDouble(scale == 1 ? text : text.substring(0, text.length() - 1)) * scale;
    }

    static long demonStartTick() { return inDemons() ? marks.get(marks.size() - 1).tick() : -1; }

    static long demonStartNanos() { return inDemons() ? marks.get(marks.size() - 1).nanos() : 0; }

    static Vec3 bossPosition() { return lastPos; }

    static LivingEntity bossMob() { return mob; }

    private static Mark fightStart() { return marks.isEmpty() ? spawned : marks.get(0); }

    private static Mark fightEnd() {
        Mark chat = Mark.now();
        return death != null && chat.nanos() - death.nanos() <= DEATH_TO_CHAT_NANOS ? death : chat;
    }

    static long[] elapsed(SlayerType killed) {
        if (spawned == null || type != killed) return null;
        Mark start = fightStart(), end = fightEnd();
        return new long[]{ Math.max(0, end.nanos() - start.nanos()) / 1_000_000, laglessMillis(start, end) / 50 };
    }

    static void report(SlayerType killed, String tier) {
        if (spawned != null) {
            log(killed + " killed with " + marks.size() + " phase starts seen, " + (death == null
                    ? "its health never seen to reach zero"
                    : "health at zero " + (System.nanoTime() - death.nanos()) / 1_000_000 + " ms before the chat message"));
        }
        if (spawned == null || type != killed) {
            clearFight();
            return;
        }
        Mark end = fightEnd();
        Mark start = fightStart();
        SlayerPbs.Kill kill = null;
        if (fromTag && !marks.isEmpty() && !tier.isEmpty()) {
            kill = SlayerPbs.submit(killed, tier, Math.max(0, end.nanos() - start.nanos()) / 1_000_000);
            if (kill.beaten()) SlayerAlerts.onPersonalBest(kill.millis());
        }
        if (!PhantomConfig.isSlayerKillTime()) {
            clearFight();
            return;
        }
        log("tick audit: counted " + (end.tick() - start.tick()) + " over " + (end.nanos() - start.nanos()) / 1_000_000
                + " ms; arrived " + com.phantomaddons.utils.TickAudit.report(start.nanos(), end.nanos()));

        StringBuilder out = new StringBuilder(RULE);
        out.append("\n\u00a75[Phantom] \u00a7a").append(killed.displayName);
        if (!tier.isEmpty()) out.append(' ').append(tier);
        if (kill != null && kill.beaten()) {
            // the kill time is the new best, so one line says both
            out.append(" \u00a7d\u00a7lNEW PB! \u00a77").append(SlayerPbs.time(kill.previous()))
                    .append(" \u2192 \u00a7e").append(SlayerPbs.time(kill.millis()))
                    .append(String.format(Locale.ROOT, " \u00a77(%.2fs)", laglessMillis(start, end) / 1000.0));
        } else {
            out.append(" \u00a7fKilled in ").append(time(start, end));
        }

        String[] names = switch (killed) {
            case BLAZE  -> new String[] { "Phase 1", "Demons 1", "Phase 2", "Demons 2", "Phase 3" };
            case SPIDER -> new String[] { "Phase 1", "Phase 2" };
            default     -> new String[0];
        };
        if (names.length > 0 && marks.size() == names.length) {
            for (int i = 0; i < names.length; i++) {
                Mark to = i + 1 < marks.size() ? marks.get(i + 1) : end;
                out.append("\n\u00a7f").append(names[i]).append(": ").append(time(marks.get(i), to));
            }
        }
        if (kill != null && !kill.beaten() && kill.previous() > 0) {
            out.append("\n\u00a77PB: ").append(SlayerPbs.time(kill.previous()));
        }
        out.append('\n').append(RULE);
        clearFight();

        Minecraft mc = Minecraft.getInstance();
        String[] rows = out.toString().split("\n");
        mc.schedule(() -> {
            if (mc.player == null) return;
            for (String row : rows) mc.player.sendSystemMessage(Component.literal(row));
        });
    }

    private static long laglessMillis(Mark from, Mark to) {
        long clock = Math.max(0, to.nanos() - from.nanos()) / 10_000_000 * 10;   // to the hundredth it is shown in
        return Math.min(Math.max(0, to.tick() - from.tick()) * 50, clock);
    }

    private static String time(Mark from, Mark to) {
        return String.format(Locale.ROOT, "\u00a7e%.3fs \u00a77(%.2fs)",
                Math.max(0, to.nanos() - from.nanos()) / 1e9,
                laglessMillis(from, to) / 1000.0);
    }
}
