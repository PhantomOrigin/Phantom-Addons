package com.phantomaddons.features.boss.rend;

import com.phantomaddons.PhantomAddons;
import com.phantomaddons.PhantomConfig;
import com.phantomaddons.phase.KuudraPhaseTracker;
import com.phantomaddons.phase.KuudraPhaseTracker.Phase;
import com.phantomaddons.utils.KuudraTierDetector;
import com.phantomaddons.utils.ServerTicks;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
//? if <26.2 {
/*import net.minecraft.world.entity.monster.Slime;
*///?} else {
import net.minecraft.world.entity.monster.cubemob.AbstractCubeMob;
//?}

import java.util.List;

public final class RendDamage {

    public  static final int  KUUDRA_SLIME_MAX_HP = 25_000;
    private static final int  KUUDRA_MAX_HP       = KUUDRA_SLIME_MAX_HP;
    private static final int  MIN_PULL_DIFF  = 1_666;
    private static final int  HP_MULTIPLIER  = 9_600;

    private static int  lastHp       = -1;
    private static long phaseStartMs = -1L;

    private static final long SETTLE_MS = 250;
    private static boolean settled     = false;
    private static long    stableSince = 0L;

    private static int     pendingDiff     = 0;
    private static long    pendingTick     = -1L;
    private static long    pendingFirstMs  = 0L;
    private static boolean pendingApprox   = false;

    private record DiffInfo(int diff, long damage, long elapsed) {}

    private RendDamage() {}

    public static void onKillPhaseStart() {
        if (phaseStartMs >= 0) return;
        lastHp       = -1;
        settled      = false;
        phaseStartMs = System.currentTimeMillis();
    }

    public static void onBossPhaseStart() {
        lastHp       = -1;
        settled      = false;
        phaseStartMs = System.currentTimeMillis();
    }

    public static void reset() {
        lastHp       = -1;
        settled      = false;
        phaseStartMs = -1L;
        pendingDiff  = 0;
        pendingTick  = -1L;
    }

    public static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (!PhantomConfig.isRendDamageEnabled()) return;
            if (client.level == null || client.player == null) return;
            if (KuudraTierDetector.getTier() != 5) return;

            long now = System.currentTimeMillis();
            flushPending(now);
            sample(findKuudra(client), now, true);
        });
        ServerTicks.addListener(() -> flushPending(System.currentTimeMillis()));

        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> reset());

        ClientReceiveMessageEvents.ALLOW_GAME.register((text, overlay) -> { onKuudraDownMessage(text.getString()); return true; });
        ClientReceiveMessageEvents.CHAT.register((text, signed, sender, params, ts) -> onKuudraDownMessage(text.getString()));
    }

    public static void onEntityData(int entityId) {
        if (!PhantomConfig.isRendDamageEnabled()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        if (!(mc.level.getEntity(entityId) instanceof AbstractCubeMob slime) || slime.getSize() != 30) return;
        if (KuudraTierDetector.getTier() != 5) return;

        AbstractCubeMob kuudra = findKuudra(mc);
        if (kuudra == null || kuudra.getId() != entityId) return;
        sample(kuudra, System.currentTimeMillis(), false);
    }

    private static final long MERGE_MS = 30;

    private static void addDrop(int diff, long now, boolean approximate) {
        long tick = ServerTicks.count();
        if (pendingDiff > 0 && now - pendingFirstMs > MERGE_MS) flushPending(now, true);
        if (pendingDiff == 0) {
            pendingTick    = tick;
            pendingFirstMs = now;
            pendingApprox  = approximate;
        } else {
            pendingApprox |= approximate;
        }
        pendingDiff += diff;
    }

    private static void flushPending(long now) {
        flushPending(now, false);
    }

    private static void flushPending(long now, boolean force) {
        if (pendingDiff <= 0) return;
        if (!force && now - pendingFirstMs <= MERGE_MS) return;

        int diff = pendingDiff;
        long tick = pendingTick, firstMs = pendingFirstMs;
        boolean approximate = pendingApprox;
        pendingDiff = 0;
        pendingTick = -1L;
        if (diff < MIN_PULL_DIFF) return;

        long damage = (long) diff * HP_MULTIPLIER;
        long pingAdjustMs = com.phantomaddons.utils.PingSource.get();
        long elapsed = phaseStartMs >= 0 ? Math.max(0L, firstMs - phaseStartMs - pingAdjustMs) : 0;
        onDiffDetected(new DiffInfo(diff, damage, elapsed), firstMs, tick, approximate);
    }

    private static void onDiffDetected(DiffInfo detected, long now, long tick, boolean approximate) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;

        PhantomAddons.LOGGER.info("[RendPull] diff detected (diff={}, damage={}) at t={}, server tick {}{}",
                detected.diff(), detected.damage(), now, tick, approximate ? " (approximate)" : "");
        if (!PhantomConfig.isRendPullAttributionEnabled()) {
            sendMessage(mc, detected, List.of());
            return;
        }
        RendPullAttribution.onDamage(now, tick, approximate, detected.diff(), names -> {
            Minecraft current = Minecraft.getInstance();
            if (current.player == null) return;
            PhantomAddons.LOGGER.info("[RendPull] hit at t={} credited to {}", now, names);
            sendMessage(current, detected, names);
        });
    }

    private static void onKuudraDownMessage(String raw) {
        if (!PhantomConfig.isRendDamageEnabled()) return;
        if (KuudraTierDetector.getTier() != 5) return;
        if (lastHp <= 0) return;

        String msg = KuudraPhaseTracker.stripFormatting(raw);
        if (!com.phantomaddons.utils.TextUtil.hasNoColon(msg)) return;
        if (!(msg.contains("KUUDRA DOWN") || msg.contains("DEFEAT KUUDRA")
                || msg.contains("KUUDRA HAS BEEN DEFEATED"))) return;

        sendFinalDrop(msg);
    }

    public static void onFightEnd() {
        if (PhantomConfig.isRendDamageEnabled() && KuudraTierDetector.getTier() == 5) {
            flushPending(System.currentTimeMillis(), true);
            sendFinalDrop("end phase");
        }
        reset();
    }

    private static void sendFinalDrop(String source) {
        if (lastHp <= 0) return;
        int diff = lastHp;
        lastHp = -1;
        if (diff < MIN_PULL_DIFF) return;

        long now = System.currentTimeMillis();
        long sinceSwing = now - RendPullAttribution.lastPullSwingMs();
        if (sinceSwing > 2500) {
            PhantomAddons.LOGGER.info("[RendPull] Kuudra defeated with {} health left, but nobody pulled in the last {}ms — not showing a final pull", diff, sinceSwing);
            return;
        }
        long damage = (long) diff * HP_MULTIPLIER;
        long pingAdjustMs = com.phantomaddons.utils.PingSource.get();
        long elapsed = phaseStartMs >= 0 ? Math.max(0L, now - phaseStartMs - pingAdjustMs) : 0;

        PhantomAddons.LOGGER.info("[RendPull] Kuudra defeated — synthesizing final diff from lastHp={} ({})", diff, source);
        onDiffDetected(new DiffInfo(diff, damage, elapsed), now, ServerTicks.count(), true);
    }

    private static void sample(AbstractCubeMob kuudra, long now, boolean approximate) {
        Phase phase = KuudraPhaseTracker.getPhase();
        if (phase == Phase.SUPPLIES || phase == Phase.BUILD
                || phase == Phase.EATEN || phase == Phase.STUN || phase == Phase.DPS
                || phase == Phase.SKIP || phase == Phase.END || phase == Phase.NONE) return;

        if (kuudra == null) return;

        int hp = Math.min(Math.max((int) kuudra.getHealth(), 0), KUUDRA_MAX_HP);

        if (lastHp < 0) { lastHp = hp; stableSince = now; return; }
        if (!settled) {
            if (hp != lastHp) { lastHp = hp; stableSince = now; return; }
            if (now - stableSince < SETTLE_MS) return;
            settled = true;
        }

        int diff = lastHp - hp;
        lastHp = hp;

        if (hp <= 0) {
            lastHp = -1;
        }
        if (diff > 0) addDrop(diff, now, approximate);
    }

    private static void sendMessage(Minecraft mc, DiffInfo info, List<String> names) {
        String who = formatNames(names);
        mc.player.sendSystemMessage(Component.literal(
                String.format("§f[PhantomAddons]§r §f%s pulled for %s%s §fdamage at §a%s§f.",
                        who,
                        pullColor(info.diff()),
                        formatDamage(info.damage()),
                        formatElapsed(info.elapsed()))
        ));
    }

    private static AbstractCubeMob findKuudra(Minecraft mc) {
        if (mc.level == null) return null;
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (entity instanceof AbstractCubeMob slime && slime.getSize() == 30)
                return slime;
        }
        return null;
    }

    private static String formatNames(List<String> names) {
        if (names.isEmpty()) return "Someone";
        if (names.size() == 1) return names.get(0);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < names.size(); i++) {
            if (i > 0) sb.append(i == names.size() - 1 ? " and " : ", ");
            sb.append(names.get(i));
        }
        return sb.toString();
    }

    private static String pullColor(int diff) {
        if (diff <= 4_166) return "§c";   // < ~40M
        if (diff <= 7_291) return "§e";   // 40–70M
        return "§a";                       // > 70M
    }

    private static String formatDamage(long n) {
        if (n >= 1_000_000_000L) return String.format("%.1fB", n / 1_000_000_000.0);
        if (n >= 1_000_000L)     return String.format("%.1fM", n / 1_000_000.0);
        if (n >= 1_000L)         return String.format("%.1fK", n / 1_000.0);
        return String.valueOf(n);
    }

    private static String formatElapsed(long ms) {
        long secs   = ms / 1_000;
        long millis = ms % 1_000;
        return String.format("%d.%03ds", secs, millis);
    }
}
