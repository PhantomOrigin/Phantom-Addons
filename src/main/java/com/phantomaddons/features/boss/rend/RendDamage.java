package com.phantomaddons.features.boss.rend;

import com.phantomaddons.PhantomAddons;
import com.phantomaddons.PhantomConfig;
import com.phantomaddons.phase.KuudraPhaseTracker;
import com.phantomaddons.phase.KuudraPhaseTracker.Phase;
import com.phantomaddons.utils.KuudraTierDetector;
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

    private record DiffInfo(int diff, long damage, long elapsed) {}

    private RendDamage() {}

    public static void onKillPhaseStart() {
        if (phaseStartMs >= 0) return;
        lastHp       = -1;
        phaseStartMs = System.currentTimeMillis();
    }

    public static void onBossPhaseStart() {
        lastHp       = -1;
        phaseStartMs = System.currentTimeMillis();
    }

    public static void reset() {
        lastHp       = -1;
        phaseStartMs = -1L;
    }

    public static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (!PhantomConfig.isRendDamageEnabled()) return;
            if (client.level == null || client.player == null) return;
            if (KuudraTierDetector.getTier() != 5) return;

            long now = System.currentTimeMillis();
            DiffInfo detected = detectDiff(client, now);
            if (detected != null) onDiffDetected(detected, now);
        });

        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> reset());

        ClientReceiveMessageEvents.ALLOW_GAME.register((text, overlay) -> { onKuudraDownMessage(text.getString()); return true; });
        ClientReceiveMessageEvents.CHAT.register((text, signed, sender, params, ts) -> onKuudraDownMessage(text.getString()));
    }

    private static void onDiffDetected(DiffInfo detected, long now) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;

        PhantomAddons.LOGGER.info("[RendPull] diff detected (diff={}, damage={}) at t={}", detected.diff(), detected.damage(), now);
        if (!PhantomConfig.isRendPullAttributionEnabled()) {
            sendMessage(mc, detected, List.of());
            return;
        }
        RendPullAttribution.onDamage(now, names -> {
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

        int diff = lastHp;
        lastHp = -1;
        if (diff < MIN_PULL_DIFF) return;

        long now = System.currentTimeMillis();
        long damage = (long) diff * HP_MULTIPLIER;
        long pingAdjustMs = com.phantomaddons.utils.PingSource.get();
        long elapsed = phaseStartMs >= 0 ? Math.max(0L, now - phaseStartMs - pingAdjustMs) : 0;

        PhantomAddons.LOGGER.info("[RendPull] Kuudra defeated — synthesizing final diff from lastHp={} (chat: \"{}\")", diff, msg);
        onDiffDetected(new DiffInfo(diff, damage, elapsed), now);
    }

    private static DiffInfo detectDiff(Minecraft mc, long now) {
        Phase phase = KuudraPhaseTracker.getPhase();
        if (phase == Phase.SUPPLIES || phase == Phase.BUILD
                || phase == Phase.EATEN || phase == Phase.SKIP
                || phase == Phase.END || phase == Phase.NONE) return null;

        AbstractCubeMob kuudra = findKuudra(mc);
        if (kuudra == null) return null;

        int hp = Math.min(Math.max((int) kuudra.getHealth(), 0), KUUDRA_MAX_HP);

        if (lastHp < 0) { lastHp = hp; return null; }

        int diff = lastHp - hp;
        lastHp = hp;

        if (hp <= 0) {
            lastHp = -1;
        }
        if (diff < MIN_PULL_DIFF) return null;

        long damage = (long) diff * HP_MULTIPLIER;
        long pingAdjustMs = com.phantomaddons.utils.PingSource.get();
        long elapsed = phaseStartMs >= 0
                ? Math.max(0L, now - phaseStartMs - pingAdjustMs)
                : 0;
        return new DiffInfo(diff, damage, elapsed);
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
