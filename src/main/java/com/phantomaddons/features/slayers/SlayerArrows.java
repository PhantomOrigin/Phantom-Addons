package com.phantomaddons.features.slayers;

import com.phantomaddons.Edition;
import com.phantomaddons.PhantomConfig;
import com.phantomaddons.utils.TextUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

public final class SlayerArrows {

    public static final String WARNING_SOUND = "slayer_poison_order";

    private static final String TOXIC = "Toxic Arrow Poison";
    private static final String TWILIGHT = "Twilight Arrow Poison";

    private static final int REFILL_BELOW = 20;
    private static final int REFILL_TO = 64;
    private static final int URGENT_BELOW = 10;
    private static final long REFILL_EVERY_MS = 5000L;
    private static final long URGENT_EVERY_MS = 1000L;
    private static final long REFILL_ARRIVES_MS = 3000L;   // before the same poison is asked for again
    private static final long BETWEEN_COMMANDS_MS = 1500L;

    private static boolean warning;
    private static long nextRefillMs;
    private static long nextUrgentMs;
    private static long refilledMs;
    private static long sentMs;
    private static int twilightOwed;   // to be taken out for the boss that just appeared

    private SlayerArrows() {}

    public static boolean warningActive() { return warning; }

    public static void reset() {
        warning = false;
        nextRefillMs = 0L;
        nextUrgentMs = 0L;
        refilledMs = 0L;
        sentMs = 0L;
        twilightOwed = 0;
    }

    static void onBossAppeared(SlayerType type) {
        if (!Edition.CURRENT.fullFeatureSet) return; // not included in this edition
        if (type == SlayerType.ENDERMAN && PhantomConfig.isSlayerArrowGfsEnabled()) {
            twilightOwed = PhantomConfig.getSlayerTwilightPerBoss();
        }
    }

    private static int held(Minecraft mc, String name) {
        int have = 0;
        Inventory inv = mc.player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (is(stack, name)) have += stack.getCount();
        }
        return have;
    }

    private static void fetch(Minecraft mc) {
        if (!Edition.CURRENT.fullFeatureSet) return; // not included in this edition
        if (mc.player == null) return;
        long now = System.currentTimeMillis();
        if (now - sentMs < BETWEEN_COMMANDS_MS) return;

        if (twilightOwed > 0) {
            send(mc, "twilight_arrow_poison", twilightOwed, now);
            twilightOwed = 0;
        } else if (SlayerQuest.type() == SlayerType.BLAZE && PhantomConfig.isSlayerBlazeTwilightGfsEnabled()) {
            refill(mc, TWILIGHT, "twilight_arrow_poison", false, now);
        } else if (SlayerQuest.type() == SlayerType.ENDERMAN && PhantomConfig.isSlayerToxicGfsEnabled()) {
            refill(mc, TOXIC, "toxic_arrow_poison", true, now);
        }
    }

    private static void refill(Minecraft mc, String name, String sackId, boolean urgent, long now) {
        if (now - refilledMs < REFILL_ARRIVES_MS) return;
        boolean routine = now >= nextRefillMs;
        if (!routine && !(urgent && now >= nextUrgentMs)) return;
        if (routine) nextRefillMs = now + REFILL_EVERY_MS;
        nextUrgentMs = now + URGENT_EVERY_MS;

        int have = held(mc, name);
        if (have <= 0 || have >= (routine ? REFILL_BELOW : URGENT_BELOW)) return;
        send(mc, sackId, REFILL_TO - have, now);
        refilledMs = now;
    }

    private static void send(Minecraft mc, String sackId, int amount, long now) {
        mc.player.connection.sendCommand("gfs " + sackId + " " + amount);
        sentMs = now;
    }

    public static void tick(Minecraft mc) {
        fetch(mc);
        boolean wrong = false;
        if (PhantomConfig.isSlayerPoisonWarningEnabled() && mc.player != null
                && SlayerQuest.type() == SlayerType.ENDERMAN && !SlayerQuest.bossAlive()) { // quiet during the fight
            int toxic = firstSlot(mc, TOXIC), twilight = firstSlot(mc, TWILIGHT);
            wrong = toxic >= 0 && twilight >= 0 && toxic < twilight;
        }
        if (wrong && !warning) PhantomConfig.playNotificationSound(WARNING_SOUND);
        warning = wrong;
    }

    private static int firstSlot(Minecraft mc, String name) {
        Inventory inv = mc.player.getInventory();
        for (int i = 0; i < 36; i++) if (is(inv.getItem(i), name)) return i;
        return -1;
    }

    private static boolean is(ItemStack stack, String name) {
        return !stack.isEmpty() && TextUtil.stripColor(stack.getHoverName().getString()).equalsIgnoreCase(name);
    }
}
