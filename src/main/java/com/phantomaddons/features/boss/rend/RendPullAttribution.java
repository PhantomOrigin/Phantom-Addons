package com.phantomaddons.features.boss.rend;

import com.phantomaddons.PhantomAddons;
import com.phantomaddons.PhantomConfig;
import com.phantomaddons.features.boss.KuudraHpHud;
import com.phantomaddons.features.boss.backbone.BackboneProgressBar;
import com.phantomaddons.features.pv.PvGear;
import com.phantomaddons.mixin.ItemDisplayAccessor;
import com.phantomaddons.phase.KuudraPhaseTracker;
import com.phantomaddons.phase.KuudraPhaseTracker.Phase;
import com.phantomaddons.utils.KuudraTierDetector;
import com.phantomaddons.utils.ServerTicks;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

public final class RendPullAttribution {

    private static final double START_DELAY_MS = 110;      // the usual swing-to-hit delay until enough pulls have been seen to measure it
    private static final double MAX_OFF_MS = 260;          // a swing group further than this from the usual delay is not taken
    private static final double HIT_WAIT_MS = 200;         // a hit is shown 4 server ticks after it appears, so every swing around it has arrived
    private static final double EARLY_MS = 60;             // a swing can arrive this long after the hit it caused
    private static final double LATE_MS = 450;             // no swing further before a hit than this can have caused it
    private static final double EXPIRE_EXTRA_MS = 150;     // an unmatched pull is dropped this long after it could last have matched
    private static final double READY_MAX_TICKS = 3;       // a hit is settled this long after it happened, whatever else is going on
    private static final double LOCAL_WINDOW_MS = 300;     // your own hit lands this long after your ping-delayed swing at the latest
    private static final double LOCAL_EARLY_MS = 40;
    private static final double CLOSE_GRACE_TICKS = 1;
    private static final double LATE_TICKS = 3;            // how long after your pull opened an unclaimed hit can still be yours
    private static final double JITTER_TICKS = 0.6;
    private static final double SAME_TICK_MS = 50;         // swings this close are in one server tick, whose damage arrives as one drop
    private static final double REBALANCE_MS = 100;       // about 2 ticks either side of a group pull you are part of

    public static final int LOCAL_WINDOW_TICKS = 2;
    private static final long LOCAL_WINDOW_SAFETY_MS = 1500;

    private static final long PULL_COOLDOWN_MS = 5000;

    private static final long INACTIVE_GRACE_MS = 500;
    private static final long THROW_SWING_GRACE_MS = 150;
    private static final long BACKBONE_GRACE_MS = 500;
    private static final long SAME_THROW_MS = 1000;
    private static final double THROW_OWNER_RADIUS = 3.0;

    private static final class State {
        boolean armed;
        boolean pulledSinceThrow;   // Rend is spent: re-equipping the Bonemerang doesn't give another pull
        long pulledAtMs;            // when it was spent; the cooldown runs from here
        boolean armWhenReady;       // the next cycle was started during the cooldown, so arm as soon as it ends
        boolean holdingBone;
        long throwAtMs;             // 0 until a throw has been seen
        long backboneAtMs;          // when the Bonemerang was seen reaching the backbone; 0 if not yet
        // Another player's Bonemerang in flight, followed until it comes back through Kuudra.
        Display.ItemDisplay bone;
        Vec3 boneFrom, bonePrev;
        double boneLastDistSq;
        boolean boneReturning;
        Boolean reaperAtBackbone;   // null until the Bonemerang has had time to reach the backbone
    }

    private record Pull(UUID id, String name, long swingMs, long effectiveMs, long tick, boolean bone, boolean frontbone) {}

    private static final class Hit {
        final long damageMs, tick;
        final int diff;             // how much health the hit took, which says roughly how many pulls are in it
        final boolean approximate;  // its tick came from the client tick, so it can be a tick or two later than the real one
        final List<String> others = new ArrayList<>();
        final List<Pull> pulls = new ArrayList<>();   // the swings behind `others`, so they can be moved to a neighbouring hit
        final Consumer<List<String>> deliver;
        LocalPull openWindow;   // your pull window this hit is in, until it closes
        String you;             // your name, if your pull was given this hit
        boolean resolved;       // other players' pulls have been matched to it
        boolean strongOthers;   // someone other than a Frontbone puller was credited

        Hit(long damageMs, long tick, boolean approximate, int diff, Consumer<List<String>> deliver) {
            this.diff = diff;
            this.damageMs = damageMs;
            this.tick = tick;
            this.approximate = approximate;
            this.deliver = deliver;
        }
    }

    private static final class LocalPull {
        final UUID id;
        final String name;
        final long swingMs, effectiveMs, swingTick;
        final boolean bone, frontbone;
        final List<Hit> hits = new ArrayList<>();
        long openTick = -1;     // the server tick under way when the window opened (at your ping)
        long closingSince = 0;  // when the window's last server tick was seen to have passed

        LocalPull(UUID id, String name, long swingMs, long effectiveMs, long swingTick, boolean bone, boolean frontbone) {
            this.id = id; this.name = name; this.swingMs = swingMs; this.effectiveMs = effectiveMs;
            this.swingTick = swingTick; this.bone = bone; this.frontbone = frontbone;
        }

        UUID id() { return id; }
        String name() { return name; }
        long swingMs() { return swingMs; }
        long effectiveMs() { return effectiveMs; }
        boolean bone() { return bone; }
        boolean frontbone() { return frontbone; }
        List<Hit> hits() { return hits; }

        boolean allHitsResolved() {
            for (Hit h : hits) if (!h.resolved) return false;
            return true;
        }

        boolean over(long now) {
            if (now < effectiveMs) return false;
            if (now > effectiveMs + LOCAL_WINDOW_SAFETY_MS) return true;
            return now > effectiveMs + scaled(LOCAL_WINDOW_MS) + ticks(CLOSE_GRACE_TICKS);
        }

        String describe() {
            return "opened " + (effectiveMs - swingMs) + "ms after the swing at server tick " + openTick;
        }
    }

    private static final Map<UUID, State> states = new HashMap<>();
    private static final Map<UUID, Long> inactiveSince = new HashMap<>();
    private static final List<Pull> pending = new ArrayList<>();
    private static final List<LocalPull> localPulls = new ArrayList<>();
    private static final List<Hit> held = new ArrayList<>();
    private static final Map<Pull, Hit> waitingOn = new HashMap<>();
    private static final List<LocalPull> lateLocal = new ArrayList<>();
    private static final List<long[]> localSwings = new ArrayList<>(); // {swing time, effective time, server tick}
    private static final Set<Integer> seenBones = new HashSet<>();
    private static volatile long lastPullSwingMs = 0;

    public static long lastPullSwingMs() { return lastPullSwingMs; }

    private RendPullAttribution() {}

    public static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            long now = System.currentTimeMillis();
            flush(now);
            if (!PhantomConfig.isRendPullAttributionEnabled()) return;
            if (client.level == null || client.player == null) return;
            if (!isActiveKuudraFight()) return;

            trackActivity(client, now);
            trackHeldBonemerangs(client, now);
            trackThrownBonemerangs(client, now);
            followBonemerangs(client, now);
            checkBackbone(client, now);
        });

        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> reset());
        BonemerangHitTracker.addOnBackHitListener(RendPullAttribution::onLocalBackboneHit);
        ServerTicks.addListener(RendPullAttribution::onServerTick);
    }

    private static void onServerTick() {
        long now = System.currentTimeMillis();
        flush(now);
    }


    private static void onLocalBackboneHit() {
        if (!PhantomConfig.isRendPullAttributionEnabled() || !isActiveKuudraFight()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        State st = states.get(mc.player.getUUID());
        if (st == null || st.throwAtMs == 0) return;
        st.backboneAtMs = System.currentTimeMillis();
        st.reaperAtBackbone = isReaper(mc.player);
        PhantomAddons.LOGGER.info("[RendPull] your Bonemerang reached the backbone {}ms after the throw (in Reaper: {})",
                st.backboneAtMs - st.throwAtMs, st.reaperAtBackbone);
    }

    // ── Who is where ─────────────────────────────────────────────────────────

    private static void trackActivity(Minecraft mc, long now) {
        Set<UUID> inView = new HashSet<>();
        for (Player p : mc.level.players()) {
            inView.add(p.getUUID());
            boolean active = !p.isInvisible() && !p.isDeadOrDying() && !p.isSpectator();
            if (active) inactiveSince.remove(p.getUUID());
            else inactiveSince.putIfAbsent(p.getUUID(), now);
        }
        for (UUID id : states.keySet()) {
            if (!inView.contains(id)) inactiveSince.putIfAbsent(id, now);
        }
    }

    private static void trackHeldBonemerangs(Minecraft mc, long now) {
        for (Player p : mc.level.players()) {
            boolean holding = isBonemerang(p.getMainHandItem());
            State st = states.computeIfAbsent(p.getUUID(), k -> new State());
            if (st.pulledSinceThrow && st.pulledAtMs > 0 && now - st.pulledAtMs >= PULL_COOLDOWN_MS) {
                st.pulledSinceThrow = false;
                st.pulledAtMs = 0;
                st.armed = st.armWhenReady;
                st.armWhenReady = false;
                PhantomAddons.LOGGER.info("[RendPull] {}'s Rend cooldown is over{}", p.getName().getString(),
                        st.armed ? " — armed, they started the next cycle during it" : "");
            }
            if (holding && !st.holdingBone) {
                if (!st.pulledSinceThrow) {
                    st.armed = true;
                    PhantomAddons.LOGGER.info("[RendPull] {} took out the Bonemerang", p.getName().getString());
                } else {
                    st.armWhenReady = true;
                }
            }
            st.holdingBone = holding;
        }
    }

    private static void trackThrownBonemerangs(Minecraft mc, long now) {
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof Display.ItemDisplay disp)) continue;
            if (seenBones.contains(disp.getId())) continue;
            ItemStack shown = ((ItemDisplayAccessor) disp).kuudrahelper$getItemStack();
            if (!isThrownBonemerang(shown)) continue;
            seenBones.add(disp.getId());

            Player owner = null;
            double best = THROW_OWNER_RADIUS * THROW_OWNER_RADIUS;
            for (Player p : mc.level.players()) {
                double d = p.distanceToSqr(disp);
                if (d <= best) { best = d; owner = p; }
            }
            if (owner == null || owner == mc.player) continue;
            if (markThrow(owner.getUUID(), owner.getName().getString(), now)) {
                State st = states.get(owner.getUUID());
                st.bone = disp;
                st.boneFrom = owner.getEyePosition();
                st.bonePrev = disp.position();
                st.boneLastDistSq = st.bonePrev.distanceToSqr(st.boneFrom);
                st.boneReturning = false;
            }
        }
        if (seenBones.size() > 400) seenBones.clear();
    }

    public static void onLocalThrow() {
        if (!PhantomConfig.isRendPullAttributionEnabled() || !isActiveKuudraFight()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        markThrow(mc.player.getUUID(), mc.player.getName().getString(), System.currentTimeMillis());
    }

    private static boolean markThrow(UUID id, String name, long now) {
        State st = states.computeIfAbsent(id, k -> new State());
        boolean undone = pending.removeIf(p -> p.id().equals(id) && p.bone() && now - p.swingMs() < THROW_SWING_GRACE_MS * 2)
                | localPulls.removeIf(p -> p.id().equals(id) && p.bone() && now - p.swingMs() < THROW_SWING_GRACE_MS * 2);
        if (undone) st.pulledAtMs = 0;   // that "pull" was the throw's own swing, so Rend was never spent
        if (!undone && st.throwAtMs > 0 && now - st.throwAtMs < SAME_THROW_MS) return false;

        boolean cooling = st.pulledAtMs > 0 && now - st.pulledAtMs < PULL_COOLDOWN_MS;
        st.throwAtMs = now;
        st.reaperAtBackbone = null;
        st.backboneAtMs = 0;
        st.bone = null;
        if (cooling) {
            st.armWhenReady = true;
            PhantomAddons.LOGGER.info("[RendPull] {} threw the Bonemerang during Rend's cooldown ({}ms after the pull) — armed when it ends",
                    name, now - st.pulledAtMs);
            return true;
        }
        st.armed = true;
        st.pulledSinceThrow = false;
        st.pulledAtMs = 0;
        st.armWhenReady = false;
        PhantomAddons.LOGGER.info("[RendPull] {} threw the Bonemerang", name);
        return true;
    }

    private static void followBonemerangs(Minecraft mc, long now) {
        var kuudra = KuudraHpHud.getKuudra();
        for (Map.Entry<UUID, State> entry : states.entrySet()) {
            State st = entry.getValue();
            Display.ItemDisplay bone = st.bone;
            if (bone == null) continue;
            if (!bone.isAlive() || bone.isRemoved() || now - st.throwAtMs > 11_000) { st.bone = null; continue; }

            Vec3 at = bone.position();
            double distSq = at.distanceToSqr(st.boneFrom);
            if (distSq < st.boneLastDistSq - 0.001) st.boneReturning = true;
            st.boneLastDistSq = distSq;

            if (st.boneReturning && kuudra != null && kuudra.isAlive()) {
                AABB box = kuudra.getBoundingBox().inflate(0.75);
                if (box.contains(at) || box.contains(st.bonePrev) || box.clip(st.bonePrev, at).isPresent()) {
                    Player p = mc.level.getPlayerByUUID(entry.getKey());
                    st.backboneAtMs = now;
                    st.reaperAtBackbone = p != null && isReaper(p);
                    st.bone = null;
                    PhantomAddons.LOGGER.info("[RendPull] {}'s Bonemerang reached the backbone {}ms after the throw (in Reaper: {})",
                            p != null ? p.getName().getString() : entry.getKey(), now - st.throwAtMs, st.reaperAtBackbone);
                    continue;
                }
            }
            st.bonePrev = at;
        }
    }

    private static void checkBackbone(Minecraft mc, long now) {
        for (Map.Entry<UUID, State> entry : states.entrySet()) {
            State st = entry.getValue();
            if (st.throwAtMs == 0 || st.reaperAtBackbone != null) continue;
            if (st.bone != null) continue; // still being followed
            if (now < st.throwAtMs + BackboneProgressBar.HIT_MS + BACKBONE_GRACE_MS) continue;
            Player p = mc.level.getPlayerByUUID(entry.getKey());
            st.reaperAtBackbone = p != null && isReaper(p);
            if (st.reaperAtBackbone) {
                PhantomAddons.LOGGER.info("[RendPull] {} was in Reaper by the time the Bonemerang should have reached the backbone (not seen, guessed)",
                        p.getName().getString());
            }
        }
    }

    // ── Pulls ────────────────────────────────────────────────────────────────

    public static void onPlayerSwing(Player player, ItemStack mainHand) {
        if (!PhantomConfig.isRendPullAttributionEnabled()) return;
        if (!isActiveKuudraFight()) return;

        boolean bone = isBonemerang(mainHand);
        if (!bone && !isBow(mainHand)) return;

        UUID id = player.getUUID();
        State st = states.get(id);
        if (st == null || !st.armed) return;

        long now = System.currentTimeMillis();
        String name = player.getName().getString();

        if (bone && (st.throwAtMs == 0 || now - st.throwAtMs < THROW_SWING_GRACE_MS)) return;

        Long since = inactiveSince.get(id);
        if (since != null && now - since > INACTIVE_GRACE_MS) {
            PhantomAddons.LOGGER.info("[RendPull] {} swung but has been invisible/dead/unloaded for {}ms — ignored",
                    name, now - since);
            return;
        }
        if (Boolean.TRUE.equals(st.reaperAtBackbone)) {
            spend(st, now);
            PhantomAddons.LOGGER.info("[RendPull] {} pulled after a backbone hit in Reaper — pull used up, can't be behind a detected hit", name);
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        boolean local = mc.player != null && mc.player.getUUID().equals(id);
        int ping = local ? currentPing(mc) : 0;
        long effective = now + ping;
        long tick = ServerTicks.count();
        boolean backboneSeen = st.backboneAtMs > st.throwAtMs && st.throwAtMs > 0;
        boolean frontbone = st.throwAtMs > 0 && (backboneSeen ? now < st.backboneAtMs : now - st.throwAtMs < BackboneProgressBar.HIT_MS);

        spend(st, now);
        lastPullSwingMs = now;
        if (local) localSwings.add(new long[]{ now, effective, tick });
        pending.add(new Pull(id, name, local ? effective : now, effective, tick, bone, frontbone));
        var kuudra = KuudraHpHud.getKuudra();
        String distance = kuudra != null ? String.format("%.1f", Math.sqrt(player.distanceToSqr(kuudra))) : "?";
        PhantomAddons.LOGGER.info("[RendPull] PULL RECORDED: {} (local={}, with={}, swingAt={}, effectiveAt={}, ping={}, serverTick={}, frontbone={}, distToKuudra={}){}",
                name, local, bone ? "bonemerang" : "bow", now, effective, ping, tick, frontbone, distance,
                local ? " window opens at " + effective + " and lasts " + LOCAL_WINDOW_TICKS + " server ticks (server at "
                        + ServerTicks.perSecond() + " ticks/s)" : "");
    }

    private static void spend(State st, long now) {
        st.armed = false;
        st.pulledSinceThrow = true;
        st.pulledAtMs = now;
        st.armWhenReady = false;
    }

    public static void onDamage(long damageAtMs, long tick, boolean approximate, int diff, Consumer<List<String>> deliver) {
        flush(System.currentTimeMillis());
        Hit hit = new Hit(damageAtMs, tick, approximate, diff, deliver);

        PhantomAddons.LOGGER.info("[RendPull] hit at {} on server tick {} (server at {} ticks/s)", damageAtMs, tick, ServerTicks.perSecond());
        localSwings.removeIf(a -> damageAtMs - a[0] > 2000);
        for (long[] a : localSwings) {
            PhantomAddons.LOGGER.info("[RendPull] hit at {} came {}ms / {} server ticks after your swing at {} ({}ms after your ping of {}ms)",
                    damageAtMs, damageAtMs - a[0], tick - a[2], a[0], damageAtMs - a[1], a[1] - a[0]);
        }

        for (LocalPull lp : localPulls) {
            if (damageAtMs < lp.effectiveMs() - scaled(LOCAL_EARLY_MS) || damageAtMs > lp.effectiveMs() + scaled(LOCAL_WINDOW_MS)) continue;
            lp.hits().add(hit);
            hit.openWindow = lp;
            PhantomAddons.LOGGER.info("[RendPull] hit at {} is inside your window ({}; now tick {}, swing took {}ms) — held until it closes",
                    damageAtMs, lp.describe(), tick, damageAtMs - lp.swingMs());
            break;
        }
        held.add(hit);
        deliverReady();
    }

    private static boolean hitReady(Hit hit, long now) {
        return now - hit.damageMs >= scaled(HIT_WAIT_MS);
    }

    private static long scaled(double ms) {
        return Math.round(ms * Math.max(1.0, ServerTicks.tickMs() / 50.0));
    }

    private static long ticks(double n) {
        return Math.round(n * ServerTicks.tickMs());
    }

    private static long jitterMs() {
        long jitter = ticks(JITTER_TICKS);
        int current = com.phantomaddons.utils.PingSource.currentValue();
        int usual = com.phantomaddons.utils.PingSource.predictedValue();
        if (current > 0 && usual > 0 && current > usual) jitter += Math.min(60, (current - usual) / 2);
        return jitter;
    }

    private static void resolveReadyHits(long now) {
        for (Hit hit : held) {
            if (hit.resolved) continue;
            if (!hitReady(hit, now)) return;
            settle(hit);
        }
    }

    private static void settle(Hit hit) {
        resolveOthers(hit);
        hit.resolved = true;
        rebalance(hit);
        if (hit.others.isEmpty() && hit.openWindow == null) creditLatePull(hit);
    }

    private static boolean isLocal(Pull p) {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && mc.player.getUUID().equals(p.id());
    }

    private static boolean unattributed(Hit h) {
        return h.others.isEmpty() && h.you == null;
    }

    private static void refresh(Hit h) {
        h.others.clear();
        h.strongOthers = false;
        for (Pull p : h.pulls) {
            h.others.add(display(p));
            if (!p.frontbone()) h.strongOthers = true;
        }
    }

    private static void rebalance(Hit hit) {
        long reach = scaled(REBALANCE_MS);
        for (Hit other : new ArrayList<>(held)) {
            if (other == hit || !other.resolved || Math.abs(other.damageMs - hit.damageMs) > reach) continue;
            if (unattributed(other) && !hit.pulls.isEmpty()) shareWithEmpty(hit, other);
            else if (unattributed(hit) && !other.pulls.isEmpty()) shareWithEmpty(other, hit);
        }
    }

    private static void shareWithEmpty(Hit group, Hit empty) {
        Pull me = null;
        List<Pull> rest = new ArrayList<>();
        for (Pull p : group.pulls) {
            if (isLocal(p) && me == null) me = p;
            else rest.add(p);
        }
        if (me == null || rest.isEmpty()) return;

        double restMean = 0;
        for (Pull p : rest) restMean += p.swingMs();
        restMean /= rest.size();
        boolean meEarlier = me.swingMs() < restMean;
        boolean emptyBefore = empty.damageMs < group.damageMs;
        boolean moveMe = emptyBefore == meEarlier;
        List<Pull> moving = moveMe ? List.of(me) : rest;
        group.pulls.removeAll(moving);
        empty.pulls.addAll(moving);
        refresh(group);
        refresh(empty);
        PhantomAddons.LOGGER.info("[RendPull] hit at {} had nobody but sat {}ms {} the group hit at {} you are part of -> moved {} to it",
                empty.damageMs, Math.abs(empty.damageMs - group.damageMs), emptyBefore ? "before" : "after", group.damageMs,
                moving.stream().map(Pull::name).toList());
    }

    private static boolean fits(Pull p, Hit hit) {
        long d = hit.damageMs - p.swingMs();
        return d >= -Math.max(scaled(EARLY_MS), jitterMs()) && d <= scaled(LATE_MS);
    }

    private static boolean expired(Pull p, long now) {
        return now - p.swingMs() > scaled(LATE_MS) + scaled(EXPIRE_EXTRA_MS);
    }

    private static void creditLatePull(Hit hit) {
        long from = hit.damageMs - ticks(LATE_TICKS);
        lateLocal.removeIf(p -> p.effectiveMs() < from);
        LocalPull yours = lateLocal.stream().filter(p -> p.effectiveMs() <= hit.damageMs)
                .min(Comparator.comparingLong(LocalPull::effectiveMs)).orElse(null);
        if (yours == null) return;
        lateLocal.remove(yours);
        hit.you = display(yours.name(), yours.frontbone());
        PhantomAddons.LOGGER.info("[RendPull] hit at {} fit nobody's window; credited your late pull (swing {}ms before it, {}ms after your ping)",
                hit.damageMs, hit.damageMs - yours.swingMs(), hit.damageMs - yours.effectiveMs());
    }

    private static final class Group {
        final List<Pull> swings = new ArrayList<>();
        double meanMs() {
            double sum = 0;
            for (Pull p : swings) sum += p.swingMs();
            return sum / swings.size();
        }
    }

    private static List<Group> groupByTick(List<Pull> pulls) {
        List<Pull> sorted = new ArrayList<>(pulls);
        sorted.sort(Comparator.comparingLong(Pull::swingMs));
        List<Group> groups = new ArrayList<>();
        Group cur = null;
        long last = 0;
        for (Pull p : sorted) {
            if (cur == null || p.swingMs() - last > scaled(SAME_TICK_MS)) {
                cur = new Group();
                groups.add(cur);
            }
            cur.swings.add(p);
            last = p.swingMs();
        }
        return groups;
    }

    private static final double START_SINGLE_DIFF = 6000;
    private static final List<Double> soloDelays = new ArrayList<>();
    private static final List<Double> soloDiffs = new ArrayList<>();

    private static double median(List<Double> values) {
        List<Double> sorted = new ArrayList<>(values);
        sorted.sort(null);
        return sorted.get(sorted.size() / 2);
    }

    private static void addSample(List<Double> into, double v) {
        into.add(v);
        if (into.size() > 10) into.remove(0);
    }

    private static double typicalDelay() {
        double d = soloDelays.size() >= 3 ? median(soloDelays) : START_DELAY_MS;
        return Math.max(40, Math.min(180, d)) * Math.max(1.0, ServerTicks.tickMs() / 50.0);
    }

    private static void resolveOthers(Hit hit) {
        double typical = typicalDelay();
        List<Pull> candidates = new ArrayList<>();
        for (Pull p : pending) {
            if (fits(p, hit)) candidates.add(p);
        }
        if (candidates.isEmpty()) {
            if (!pending.isEmpty()) {
                StringBuilder near = new StringBuilder();
                for (Pull p : pending) {
                    near.append(near.length() == 0 ? "" : ", ").append(p.name()).append(" (")
                            .append(hit.damageMs - p.swingMs()).append("ms)");
                }
                PhantomAddons.LOGGER.info("[RendPull] hit at {} fit no pull; unmatched swings: {}", hit.damageMs, near);
            }
            return;
        }

        List<Group> groups = groupByTick(candidates);
        List<Group> mine = new ArrayList<>();
        StringBuilder skipped = new StringBuilder();
        for (Group g : groups) {
            double off = Math.abs(hit.damageMs - g.meanMs() - typical);
            if (off > scaled(MAX_OFF_MS) || betterElsewhere(g, hit, off, typical)) {
                skipped.append(skipped.length() == 0 ? "" : ", ").append(names(g)).append(" ").append(Math.round(hit.damageMs - g.meanMs())).append("ms");
                continue;
            }
            mine.add(g);
        }

        String capped = "";
        if (mine.size() > 1) {
            double single = soloDiffs.size() >= 3 ? median(soloDiffs) : START_SINGLE_DIFF;
            int allowed = Math.max(1, (int) Math.ceil(hit.diff / single - 0.3));
            mine.sort(Comparator.comparingDouble((Group g) -> Math.abs(hit.damageMs - g.meanMs() - typical)));
            int count = 0;
            List<Group> kept = new ArrayList<>();
            for (Group g : mine) {
                int solid = (int) g.swings.stream().filter(p -> !p.frontbone()).count();
                if (solid > 0 && count >= allowed) {
                    capped += (capped.isEmpty() ? "" : ", ") + names(g);
                    pending.removeAll(g.swings);
                    continue;
                }
                kept.add(g);
                count += solid;
            }
            mine = kept;
        }

        List<Pull> picked = new ArrayList<>();
        for (Group g : mine) picked.addAll(g.swings);
        pending.removeAll(picked);
        hit.pulls.addAll(picked);
        for (Pull p : picked) {
            hit.others.add(display(p));
            if (!p.frontbone()) hit.strongOthers = true;
        }
        if (groups.size() == 1 && mine.size() == 1 && picked.size() == 1 && !picked.get(0).frontbone()) {
            addSample(soloDelays, hit.damageMs - picked.get(0).swingMs());
            addSample(soloDiffs, (double) hit.diff);
        }

        PhantomAddons.LOGGER.info("[RendPull] damage at {} (diff {}) -> credited {} (swing-to-hit {}); groups {}; left for other hits: [{}]; dropped for size: [{}]; Frontbone shown {}; usual delay {}ms",
                hit.damageMs, hit.diff, picked.stream().map(Pull::name).toList(),
                picked.stream().map(p -> (hit.damageMs - p.swingMs()) + "ms").toList(),
                groups.size(), skipped, capped, picked.stream().filter(Pull::frontbone).map(Pull::name).toList(), Math.round(typical));
    }

    private static String names(Group g) {
        return String.join("+", g.swings.stream().map(Pull::name).toList());
    }

    private static boolean betterElsewhere(Group g, Hit hit, double myOff, double typical) {
        for (Hit other : held) {
            if (other == hit || other.resolved) continue;
            double d = other.damageMs - g.meanMs();
            if (d < -scaled(EARLY_MS) || d > scaled(LATE_MS)) continue;
            if (Math.abs(d - typical) < myOff) return true;
        }
        return false;
    }

    private static void expirePulls(long now, boolean all) {
        for (Iterator<Pull> it = pending.iterator(); it.hasNext(); ) {
            Pull p = it.next();
            if (!all && !expired(p, now)) continue;
            it.remove();
            PhantomAddons.LOGGER.info("[RendPull] {} swung and no hit took it ({}ms ago) — not credited", p.name(), now - p.swingMs());
        }
    }

    private static void flush(long now) {
        resolveReadyHits(now);
        for (int i = 0; i < localPulls.size(); i++) {
            LocalPull lp = localPulls.get(i);
            if (!lp.over(now) || !lp.allHitsResolved()) continue;
            localPulls.remove(i--);
            close(lp);
        }
        expirePulls(now, false);
        deliverReady();
    }

    private static void deliverReady() {
        while (!held.isEmpty()) {
            Hit h = held.get(0);
            if (!h.resolved || h.openWindow != null || waitingOn.containsValue(h)) return;
            long reach = scaled(REBALANCE_MS);
            for (Hit n : held) {
                if (n != h && !n.resolved && Math.abs(n.damageMs - h.damageMs) <= reach) return;
            }
            held.remove(0);
            List<String> names = new ArrayList<>(h.others);
            if (h.you != null) names.add(h.you);
            h.deliver.accept(names);
        }
    }

    private static void close(LocalPull lp) {
        List<Hit> hits = lp.hits();
        for (Hit h : hits) h.openWindow = null;
        if (hits.isEmpty()) {
            PhantomAddons.LOGGER.info("[RendPull] your pull window ({}) closed at tick {} with no hit in it", lp.describe(), ServerTicks.count());
            lateLocal.add(lp);
            return;
        }

        Hit chosen = null;
        String why;
        for (Hit h : hits) {
            if (h.others.isEmpty()) { chosen = h; break; }
        }
        if (chosen != null) {
            why = hits.size() == 1 ? "the only hit" : "the first hit nobody else was credited for";
        } else if (lp.frontbone()) {
            for (Hit h : hits) {
                if (!h.strongOthers) { chosen = h; break; }
            }
            if (chosen == null) {
                PhantomAddons.LOGGER.info("[RendPull] your Frontbone pull window ({}) closed at tick {} and every hit {} had another puller, so it is not credited",
                        lp.describe(), ServerTicks.count(), hits.stream().map(h -> h.damageMs).toList());
                return;
            }
            why = "only other Frontbone pulls were credited for it";
        } else {
            chosen = hits.get(0);
            why = hits.size() == 1 ? "the only hit (others were credited for it too)" : "every hit was already claimed, so the first";
        }
        chosen.you = display(lp.name(), lp.frontbone());
        PhantomAddons.LOGGER.info("[RendPull] your pull window ({}) closed at tick {} with {} hit(s) {} -> credited the hit at {} ({})",
                lp.describe(), ServerTicks.count(), hits.size(), hits.stream().map(h -> h.damageMs).toList(), chosen.damageMs, why);
    }

    private static String display(Pull p) {
        return display(p.name(), p.frontbone());
    }

    private static String display(String name, boolean frontbone) {
        return frontbone ? name + " §e(Frontbone)§f" : name;
    }

    public static void reset() {
        for (Hit h : held) {
            if (!h.resolved) settle(h);
        }
        for (LocalPull lp : new ArrayList<>(localPulls)) close(lp);
        localPulls.clear();
        expirePulls(0, true);
        waitingOn.clear();
        deliverReady();
        held.clear();
        lateLocal.clear();
        localSwings.clear();
        states.clear();
        inactiveSince.clear();
        pending.clear();
        seenBones.clear();
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    private static int currentPing(Minecraft mc) {
        return com.phantomaddons.utils.PingSource.get();
    }

    private static boolean isReaper(Player p) {
        int pieces = 0;
        for (EquipmentSlot slot : new EquipmentSlot[]{ EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET }) {
            if (PvGear.id(p.getItemBySlot(slot)).startsWith("REAPER_")) pieces++;
        }
        return pieces >= 2;
    }

    private static boolean isActiveKuudraFight() {
        if (KuudraTierDetector.getTier() != 5) return false;
        Phase phase = KuudraPhaseTracker.getPhase();
        return phase != Phase.SUPPLIES && phase != Phase.BUILD && phase != Phase.EATEN
                && phase != Phase.SKIP && phase != Phase.END && phase != Phase.NONE;
    }

    private static boolean isBonemerang(ItemStack stack) {
        if (stack.isEmpty()) return false;
        var item = stack.getItem();
        return item == Items.BONE || item == Items.GHAST_TEAR;
    }

    private static boolean isThrownBonemerang(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        String id = PvGear.id(stack);
        return id.equals("BONE_BOOMERANG") || id.equals("STARRED_BONE_BOOMERANG");
    }

    private static boolean isBow(ItemStack stack) {
        return !stack.isEmpty() && stack.getItem() == Items.BOW;
    }
}
