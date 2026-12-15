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

    public static final long WINDOW_MS = 300;
    private static final long LATE_MS = 1000;
    public static final int LOCAL_WINDOW_TICKS = 2;
    private static final long LOCAL_WINDOW_SAFETY_MS = 1500;
    private static final long CLOSE_GRACE_MS = 50;
    private static final long INACTIVE_GRACE_MS = 500;
    private static final long THROW_SWING_GRACE_MS = 150;
    private static final long BACKBONE_GRACE_MS = 500;
    private static final long SAME_THROW_MS = 1000;
    private static final double THROW_OWNER_RADIUS = 3.0;

    private static final class State {
        boolean armed;
        boolean pulledSinceThrow;   // one pull per throw: re-equipping the Bonemerang doesn't give another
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

    private record Pull(UUID id, String name, long swingMs, long effectiveMs, long tick, boolean bone,
                        boolean frontbone, boolean reaperAtBackbone) {}

    private static final class Hit {
        final long damageMs;
        final List<String> others = new ArrayList<>();
        final Consumer<List<String>> deliver;
        LocalPull openWindow;   // your pull window this hit is in, until it closes
        String you;             // your name, if your pull was given this hit

        Hit(long damageMs, Consumer<List<String>> deliver) {
            this.damageMs = damageMs;
            this.deliver = deliver;
        }
    }

    private static final class LocalPull {
        final UUID id;
        final String name;
        final long swingMs, effectiveMs, swingTick;
        final boolean bone, frontbone, reaperAtBackbone;
        final List<Hit> hits = new ArrayList<>();
        long openTick = -1;     // the server tick under way when the window opened (at your ping)
        long closingSince = 0;  // when the window's last server tick was seen to have passed

        LocalPull(UUID id, String name, long swingMs, long effectiveMs, long swingTick, boolean bone, boolean frontbone,
                  boolean reaperAtBackbone) {
            this.id = id; this.name = name; this.swingMs = swingMs; this.effectiveMs = effectiveMs;
            this.swingTick = swingTick; this.bone = bone; this.frontbone = frontbone;
            this.reaperAtBackbone = reaperAtBackbone;
        }

        UUID id() { return id; }
        String name() { return name; }
        long swingMs() { return swingMs; }
        long effectiveMs() { return effectiveMs; }
        boolean bone() { return bone; }
        boolean frontbone() { return frontbone; }
        boolean reaperAtBackbone() { return reaperAtBackbone; }
        List<Hit> hits() { return hits; }

        boolean over(long now) {
            if (now < effectiveMs) return false;
            if (now > effectiveMs + LOCAL_WINDOW_SAFETY_MS) return true;
            if (openTick < 0 || ServerTicks.count() <= openTick + LOCAL_WINDOW_TICKS) return false;
            if (closingSince == 0) closingSince = now;
            return now - closingSince >= CLOSE_GRACE_MS;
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
    private static final List<Pull> late = new ArrayList<>();
    private static final List<LocalPull> lateLocal = new ArrayList<>();
    private static final List<long[]> localSwings = new ArrayList<>(); // {swing time, effective time, server tick}
    private static final Set<Integer> seenBones = new HashSet<>();
    private static long tickCount = 0;

    private RendPullAttribution() {}

    public static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            tickCount++;
            flush(System.currentTimeMillis());
            if (!PhantomConfig.isRendPullAttributionEnabled()) return;
            if (client.level == null || client.player == null) return;
            if (!isActiveKuudraFight()) return;

            long now = System.currentTimeMillis();
            trackActivity(client, now);
            trackHeldBonemerangs(client);
            trackThrownBonemerangs(client, now);
            followBonemerangs(client, now);
            checkBackbone(client, now);
        });

        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> reset());
        BonemerangHitTracker.addOnBackHitListener(RendPullAttribution::onLocalBackboneHit);
        ServerTicks.addListener(RendPullAttribution::onServerTick);
    }

    private static void onServerTick() {
        if (localPulls.isEmpty()) return;
        long now = System.currentTimeMillis();
        for (LocalPull lp : localPulls) {
            if (lp.openTick < 0 && now >= lp.effectiveMs) lp.openTick = ServerTicks.count() - 1;
        }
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

    private static void trackHeldBonemerangs(Minecraft mc) {
        for (Player p : mc.level.players()) {
            boolean holding = isBonemerang(p.getMainHandItem());
            State st = states.computeIfAbsent(p.getUUID(), k -> new State());
            if (holding && !st.holdingBone && !st.pulledSinceThrow) {
                st.armed = true;
                PhantomAddons.LOGGER.info("[RendPull] {} took out the Bonemerang", p.getName().getString());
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
        if (!undone && st.throwAtMs > 0 && now - st.throwAtMs < SAME_THROW_MS) return false;
        st.throwAtMs = now;
        st.armed = true;
        st.pulledSinceThrow = false;
        st.reaperAtBackbone = null;
        st.backboneAtMs = 0;
        st.bone = null;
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
        if (isReaper(player)) {
            st.armed = false;
            st.pulledSinceThrow = true;
            PhantomAddons.LOGGER.info("[RendPull] {} pulled in Reaper — pull used up, no damage to credit", name);
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        boolean local = mc.player != null && mc.player.getUUID().equals(id);
        int ping = local ? currentPing(mc) : 0;
        long effective = now + ping;
        boolean backboneSeen = st.backboneAtMs > st.throwAtMs && st.throwAtMs > 0;
        boolean frontbone = st.throwAtMs > 0 && (backboneSeen ? now < st.backboneAtMs : now - st.throwAtMs < BackboneProgressBar.HIT_MS);
        boolean reaperAtBackbone = Boolean.TRUE.equals(st.reaperAtBackbone);

        st.armed = false;
        st.pulledSinceThrow = true;
        if (local) {
            localSwings.add(new long[]{ now, effective, ServerTicks.count() });
            localPulls.add(new LocalPull(id, name, now, effective, ServerTicks.count(), bone, frontbone, reaperAtBackbone));
        } else {
            pending.add(new Pull(id, name, now, effective, tickCount, bone, frontbone, reaperAtBackbone));
        }
        var kuudra = KuudraHpHud.getKuudra();
        String distance = kuudra != null ? String.format("%.1f", Math.sqrt(player.distanceToSqr(kuudra))) : "?";
        PhantomAddons.LOGGER.info("[RendPull] PULL RECORDED: {} (local={}, with={}, swingAt={}, effectiveAt={}, ping={}, tick={}, frontbone={}, reaperAtBackbone={}, distToKuudra={}){}",
                name, local, bone ? "bonemerang" : "bow", now, effective, ping, tickCount, frontbone, reaperAtBackbone, distance,
                local ? " window opens at " + effective + " and lasts " + LOCAL_WINDOW_TICKS + " server ticks (server at "
                        + ServerTicks.perSecond() + " ticks/s)" : "");
    }

    public static void onDamage(long damageAtMs, Consumer<List<String>> deliver) {
        flush(System.currentTimeMillis());
        Hit hit = new Hit(damageAtMs, deliver);
        resolveOthers(hit);

        long tick = ServerTicks.count();
        PhantomAddons.LOGGER.info("[RendPull] hit at {} on server tick {} (server at {} ticks/s)", damageAtMs, tick, ServerTicks.perSecond());
        localSwings.removeIf(a -> damageAtMs - a[0] > 2000);
        for (long[] a : localSwings) {
            PhantomAddons.LOGGER.info("[RendPull] hit at {} came {}ms / {} server ticks after your swing at {} ({}ms after your ping of {}ms)",
                    damageAtMs, damageAtMs - a[0], tick - a[2], a[0], damageAtMs - a[1], a[1] - a[0]);
        }

        for (LocalPull lp : localPulls) {
            if (damageAtMs < lp.effectiveMs()) continue;
            lp.hits().add(hit);
            hit.openWindow = lp;
            PhantomAddons.LOGGER.info("[RendPull] hit at {} is inside your window ({}; now tick {}, swing took {}ms) — held until it closes",
                    damageAtMs, lp.describe(), tick, damageAtMs - lp.swingMs());
            break;
        }
        if (hit.others.isEmpty() && hit.openWindow == null) creditLatePull(hit);
        held.add(hit);
        deliverReady();
    }

    private static void creditLatePull(Hit hit) {
        long from = hit.damageMs - LATE_MS;
        late.removeIf(p -> p.effectiveMs() < from);
        lateLocal.removeIf(p -> p.effectiveMs() < from);
        Pull oldest = late.stream().filter(p -> p.effectiveMs() <= hit.damageMs)
                .min(Comparator.comparingLong(Pull::effectiveMs)).orElse(null);
        LocalPull yours = lateLocal.stream().filter(p -> p.effectiveMs() <= hit.damageMs)
                .min(Comparator.comparingLong(LocalPull::effectiveMs)).orElse(null);
        if (yours != null && (oldest == null || yours.effectiveMs() <= oldest.effectiveMs())) {
            lateLocal.remove(yours);
            hit.you = display(yours.name(), yours.frontbone(), yours.reaperAtBackbone());
            PhantomAddons.LOGGER.info("[RendPull] hit at {} fit nobody's window; credited your late pull (swing {}ms before it, {}ms after your ping)",
                    hit.damageMs, hit.damageMs - yours.swingMs(), hit.damageMs - yours.effectiveMs());
        } else if (oldest != null) {
            late.remove(oldest);
            hit.others.add(display(oldest));
            PhantomAddons.LOGGER.info("[RendPull] hit at {} fit nobody's window; credited {}'s late pull (swing {}ms before it)",
                    hit.damageMs, oldest.name(), hit.damageMs - oldest.swingMs());
        }
    }

    private static void resolveOthers(Hit hit) {
        long damageAtMs = hit.damageMs;
        dropExpired(damageAtMs - WINDOW_MS);

        List<Pull> inWindow = new ArrayList<>();
        long firstTick = Long.MAX_VALUE;
        for (Pull p : pending) {
            if (p.effectiveMs() > damageAtMs) continue;
            inWindow.add(p);
            firstTick = Math.min(firstTick, p.tick());
        }

        List<Pull> picked = new ArrayList<>();
        List<Pull> waiting = new ArrayList<>();
        for (Pull p : inWindow) {
            if (p.tick() == firstTick) picked.add(p);
            else waiting.add(p);
        }
        pending.removeAll(picked);
        picked.sort(Comparator.comparingLong(Pull::effectiveMs));
        for (Pull p : picked) {
            waitingOn.remove(p);
            hit.others.add(display(p));
        }
        for (Pull p : waiting) waitingOn.put(p, hit);

        PhantomAddons.LOGGER.info("[RendPull] damage at {} -> others credited {}, {} waiting for the next hit {}", damageAtMs,
                picked.stream().map(Pull::name).toList(), waiting.size(), waiting.stream().map(Pull::name).toList());
    }

    private static void dropExpired(long cutoff) {
        for (Iterator<Pull> it = pending.iterator(); it.hasNext(); ) {
            Pull p = it.next();
            if (p.effectiveMs() >= cutoff) continue;
            it.remove();
            Hit h = waitingOn.remove(p);
            if (h != null) {
                h.others.add(display(p));
                PhantomAddons.LOGGER.info("[RendPull] {} got no later hit, so they are credited for the hit at {} after all",
                        p.name(), h.damageMs);
            } else {
                late.add(p);
            }
        }
    }

    private static void flush(long now) {
        for (int i = 0; i < localPulls.size(); i++) {
            LocalPull lp = localPulls.get(i);
            if (!lp.over(now)) continue;
            localPulls.remove(i--);
            close(lp);
        }
        dropExpired(now - WINDOW_MS);
        deliverReady();
    }

    private static void deliverReady() {
        while (!held.isEmpty()) {
            Hit h = held.get(0);
            if (h.openWindow != null || waitingOn.containsValue(h)) return;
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
        } else {
            chosen = hits.get(0);
            why = hits.size() == 1 ? "the only hit (others were credited for it too)" : "every hit was already claimed, so the first";
        }
        chosen.you = display(lp.name(), lp.frontbone(), lp.reaperAtBackbone());
        PhantomAddons.LOGGER.info("[RendPull] your pull window ({}) closed at tick {} with {} hit(s) {} -> credited the hit at {} ({})",
                lp.describe(), ServerTicks.count(), hits.size(), hits.stream().map(h -> h.damageMs).toList(), chosen.damageMs, why);
    }

    private static String display(Pull p) {
        return display(p.name(), p.frontbone(), p.reaperAtBackbone());
    }

    private static String display(String name, boolean frontbone, boolean reaperAtBackbone) {
        StringBuilder s = new StringBuilder(name);
        if (frontbone) s.append(" §e(Frontbone)§f");
        if (reaperAtBackbone) s.append(" §c(Reaper)§f");
        return s.toString();
    }

    public static void reset() {
        for (LocalPull lp : new ArrayList<>(localPulls)) close(lp);
        localPulls.clear();
        dropExpired(Long.MAX_VALUE);
        waitingOn.clear();
        deliverReady();
        held.clear();
        late.clear();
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
