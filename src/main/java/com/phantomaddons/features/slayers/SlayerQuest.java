package com.phantomaddons.features.slayers;

import com.phantomaddons.utils.KuudraTierDetector;
import com.phantomaddons.utils.TextUtil;
import net.minecraft.client.Minecraft;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class SlayerQuest {

    private static final String BOSS_LINE = "Slay the boss!";
    private static final int CHECK_EVERY = 2;
    private static final int BOSS_GONE_TICKS = 20;
    private static final int QUEST_GONE_TICKS = 100;
    private static final Pattern TIER = Pattern.compile(" (I|II|III|IV|V)$");

    private static SlayerType type;
    private static boolean bossAlive;
    private static boolean awaitClear;   // the boss just died, but the sidebar may not have caught up
    private static boolean spawned;     // a boss came out and nothing has ended it yet
    private static boolean slain;       // the quest is done and waiting to be claimed
    private static String tier = "";
    private static int ticks;
    private static int bossGone;
    private static int questGone;

    private SlayerQuest() {}

    public static SlayerType type() { return type; }

    public static boolean bossAlive() { return bossAlive; }

    static int tier() { return List.of("I", "II", "III", "IV", "V").indexOf(tier) + 1; }

    static boolean slain() { return slain; }

    public static boolean fighting(SlayerType t) { return bossAlive && type == t; }

    public static void reset() {
        type = null;
        bossAlive = false;
        awaitClear = false;
        spawned = false;
        slain = false;
        tier = "";
        bossGone = 0;
        questGone = 0;
        SlayerTimer.reset();
    }

    public static void tick(Minecraft mc) {
        if (mc.level == null || mc.player == null || ++ticks % CHECK_EVERY != 0) return;

        SlayerType found = null;
        boolean slay = false;
        boolean done = false;
        for (String line : KuudraTierDetector.sidebarText()) {
            if (line.equals(BOSS_LINE)) slay = true;
            if (line.equals("Boss slain!")) done = true;
            for (SlayerType t : SlayerType.values()) {
                if (!t.matches(line)) continue;
                found = t;
                Matcher m = TIER.matcher(line);
                if (m.find()) tier = m.group(1);
            }
        }

        slain = done;
        if (found != null) {
            type = found;
            questGone = 0;
        } else if (!bossAlive && (questGone += CHECK_EVERY) >= QUEST_GONE_TICKS) {
            type = null;
        }

        if (!slay) awaitClear = false;

        if (slay && type != null) {
            bossGone = 0;
            if (!bossAlive && !awaitClear) {
                bossAlive = true;
                spawned = true;
                SlayerTimer.onSpawn(type);
                SlayerAlerts.onBossSpawn(type);
            }
        } else if (bossAlive && (bossGone += CHECK_EVERY) >= BOSS_GONE_TICKS) {
            bossAlive = false;
        }
    }

    public static void onChat(String raw) {
        String clean = TextUtil.stripColor(raw).trim();
        if (!TextUtil.hasNoColon(clean)) return; // player chat

        if (clean.equals("SLAYER QUEST COMPLETE!") || clean.equals("NICE! SLAYER BOSS SLAIN!")) {
            if (spawned && type != null) {
                long[] took = SlayerTimer.elapsed(type);   // before the kill message clears the fight
                SlayerAlerts.onBossKilled(type, tier);
                SlayerProfit.onBossKilled(type, tier(), took);
            }
            endBoss();
        } else if (clean.equals("SLAYER QUEST FAILED!") || clean.equals("SLAYER QUEST STARTED!")) {
            SlayerTimer.clearFight();
            endBoss();
        } else if (clean.equals("YOU COCOONED YOUR SLAYER BOSS")) {
            if (type != null) SlayerAlerts.onCocoon(type);
        } else if (clean.startsWith("SLAYER MINI-BOSS ") && clean.contains(" has spawned!")) {
            if (type != null) SlayerAlerts.onMiniboss(type);
        }
    }

    private static void endBoss() {
        if (bossAlive) awaitClear = true;
        bossAlive = false;
        spawned = false;
    }
}
