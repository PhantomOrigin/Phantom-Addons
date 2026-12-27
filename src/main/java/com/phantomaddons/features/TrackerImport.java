package com.phantomaddons.features;

import com.phantomaddons.PhantomAddons;
import com.phantomaddons.PhantomConfig;
import com.phantomaddons.features.abilities.Island;
import com.phantomaddons.features.abilities.IslandTracker;
import com.phantomaddons.features.misckuudra.profittracker.IqImport;
import com.phantomaddons.features.misckuudra.profittracker.ProfitStore;
import com.phantomaddons.features.slayers.SkyHanniImport;
import com.phantomaddons.features.slayers.SlayerQuest;
import com.phantomaddons.utils.SkyBlockProfile;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

public final class TrackerImport {

    private static final String PREFIX = "§f[PhantomAddons]§r ";
    private static final String COMMAND = "/phantom importtrackers ";

    private static final int ARRIVAL_DELAY = 60;   // past the lines a server sends on joining it

    private static boolean slayerSeen;   // once a game session
    private static String arrivedAt;
    private static int askIqIn;

    private TrackerImport() {}

    public static void tick() {
        if (!slayerSeen && SlayerQuest.type() != null && SkyBlockProfile.seenHere()) {
            slayerSeen = true;
            if (!PhantomConfig.isSkyHanniImportAnswered()) askSkyHanni();
        }

        Island at = IslandTracker.current();
        if (at != Island.DUNGEON_HUB && at != Island.CRIMSON_ISLE) {
            arrivedAt = null;
            askIqIn = 0;
            return;
        }
        String here = at + " " + IslandTracker.serverId();
        if (!here.equals(arrivedAt)) {
            arrivedAt = here;
            askIqIn = ARRIVAL_DELAY;
        }
        if (askIqIn > 0 && --askIqIn == 0 && SkyBlockProfile.seenHere() && !PhantomConfig.isIqImportAnswered()) askIq();
    }

    private static void askSkyHanni() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || SkyHanniImport.doneHere()) return;
        try {
            List<SkyHanniImport.Profile> profiles = SkyHanniImport.profiles(mc.player.getUUID());
            if (profiles.stream().allMatch(SkyHanniImport.Profile::added)) return;
            say(PREFIX + "§eSkyHanni slayer totals found. Add them to your All Time trackers?");
            for (SkyHanniImport.Profile p : profiles) skyHanniButton(p);
            declineButton("decline skyhanni");
        } catch (Exception e) {
            PhantomAddons.LOGGER.error("[TrackerImport] Couldn't read SkyHanni's data", e);
        }
    }

    private static void askIq() {
        if (ProfitStore.hasImported()) return;
        try {
            ProfitStore.Imported iq = IqImport.read();
            if (iq == null) return;
            say(PREFIX + "§eIQ Kuudra totals found. Add them to your All Time profit tracker?");
            iqButton(iq);
            declineButton("decline iq");
        } catch (Exception e) {
            PhantomAddons.LOGGER.error("[TrackerImport] Couldn't read IQ's data", e);
        }
    }

    public static void offer() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        say(PREFIX + "§eImport all-time tracker data");

        say("§bSlayers §7from SkyHanni:");
        try {
            List<SkyHanniImport.Profile> profiles = SkyHanniImport.profiles(mc.player.getUUID());
            if (profiles.isEmpty()) say("  §8No slayer data for this account in config/skyhanni");
            for (SkyHanniImport.Profile p : profiles) skyHanniButton(p);
        } catch (Exception e) {
            failed("§cCouldn't read SkyHanni's data", e);
        }

        say("§bKuudra §7from IQ:");
        try {
            ProfitStore.Imported iq = IqImport.read();
            if (iq == null) say("  §8No Kuudra data in config/iq");
            else if (ProfitStore.hasImported()) say("  §8Added already");
            else iqButton(iq);
        } catch (Exception e) {
            failed("§cCouldn't read IQ's data", e);
        }
        say("§7Importing adds to your All Time totals. A copy of your current file is kept.");
    }

    private static void skyHanniButton(SkyHanniImport.Profile p) {
        String label = "Profile " + p.name() + " §7- " + String.format(Locale.US, "%,d", p.bosses()) + " bosses";
        if (p.added()) say("  §8" + label.replace("§7", "") + ", added already");
        else button(label, COMMAND + "skyhanni " + p.name(), "Adds " + p.name() + "'s slayer totals to your All Time ones");
    }

    private static void iqButton(ProfitStore.Imported iq) {
        button("Lifetime §7- " + iq.runs + " chests, " + coins(iq.profit()) + " profit",
                COMMAND + "iq", "Adds IQ's lifetime totals to your All Time Kuudra profit tracker");
    }

    private static void declineButton(String command) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        mc.player.sendSystemMessage(Component.literal("  ")
                .append(Component.literal("§c[No thanks]").withStyle(style -> style
                        .withClickEvent(new ClickEvent.RunCommand(COMMAND + command))
                        .withHoverEvent(new HoverEvent.ShowText(Component.literal("Don't ask again"))))));
    }

    public static void declineSkyHanni() {
        PhantomConfig.setSkyHanniImportAnswered(true);
        declined();
    }

    public static void declineIq() {
        PhantomConfig.setIqImportAnswered(true);
        declined();
    }

    private static void declined() {
        say(PREFIX + "§7Won't ask again. §f/phantom importtrackers§7 still imports if you change your mind.");
    }

    public static void skyHanni(String profile) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !profileKnown()) return;
        try {
            SkyHanniImport.Result result = SkyHanniImport.run(mc.player.getUUID(), profile);
            if (result == null) {
                say(PREFIX + "§cNothing left to add from SkyHanni profile " + profile);
                return;
            }
            say(PREFIX + "§aAdded " + result.trackers() + " slayer trackers from SkyHanni ("
                    + String.format(Locale.US, "%,d", result.bosses()) + " bosses).");
            say("§7Per hour rates leave these out, as SkyHanni's times don't cover all of those bosses.");
            if (!result.leftOut().isEmpty()) say("§7Not tracked here, so left out: §f" + String.join(", ", result.leftOut()));
            kept(result.backup());
        } catch (Exception e) {
            failed(PREFIX + "§cImporting from SkyHanni failed", e);
        }
    }

    public static void iq() {
        if (!profileKnown()) return;
        try {
            if (ProfitStore.hasImported()) {
                say(PREFIX + "§cIQ's totals are added already");
                return;
            }
            ProfitStore.Imported iq = IqImport.read();
            if (iq == null) {
                say(PREFIX + "§cIQ has no Kuudra data");
                return;
            }
            Path backup = ProfitStore.addImported(iq);
            PhantomConfig.setIqImportAnswered(true);
            say(PREFIX + "§aAdded IQ's lifetime Kuudra totals: " + iq.runs + " chests, " + coins(iq.profit()) + " profit.");
            kept(backup);
        } catch (Exception e) {
            failed(PREFIX + "§cImporting from IQ failed", e);
        }
    }

    /** Imports go to a SkyBlock profile's trackers, never to the old shared file, which can be added to one later. */
    private static boolean profileKnown() {
        if (SkyBlockProfile.seenHere()) return true;
        say(PREFIX + "§cYour SkyBlock profile hasn't been detected yet. Join SkyBlock and try again.");
        return false;
    }

    private static void kept(Path backup) {
        if (backup == null) return;
        Path config = net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir();
        say("§7Your old totals are in config/" + config.relativize(backup).toString().replace('\\', '/'));
    }

    private static void say(String text) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) mc.player.sendSystemMessage(Component.literal(text));
    }

    private static void button(String label, String command, String hover) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        mc.player.sendSystemMessage(Component.literal("  ")
                .append(Component.literal("§a[Import] §f" + label).withStyle(style -> style
                        .withClickEvent(new ClickEvent.RunCommand(command))
                        .withHoverEvent(new HoverEvent.ShowText(Component.literal(hover))))));
    }

    private static void failed(String message, Exception e) {
        PhantomAddons.LOGGER.error("[TrackerImport] {}", message, e);
        say(message + " §7(see the log)");
    }

    private static String coins(long value) {
        long size = Math.abs(value);
        if (size >= 1_000_000_000) return String.format(Locale.US, "%.2fB", value / 1e9);
        if (size >= 1_000_000) return String.format(Locale.US, "%.1fM", value / 1e6);
        if (size >= 1_000) return String.format(Locale.US, "%.1fk", value / 1e3);
        return Long.toString(value);
    }
}
