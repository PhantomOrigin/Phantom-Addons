package com.phantomaddons.utils;

import com.phantomaddons.PhantomAddons;
import com.phantomaddons.PhantomConfig;
import com.phantomaddons.features.misckuudra.chesttracking.ChestTracker;
import com.phantomaddons.features.misckuudra.profittracker.ProfitStore;
import com.phantomaddons.features.slayers.SlayerProfit;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;

import java.io.IOException;

public final class ProfilePrompt {

    private static final String PREFIX = "§f[PhantomAddons]§r ";
    private static final String COMMAND = "/phantom profile ";

    private ProfilePrompt() {}

    static void onJoin() {
        if (PhantomConfig.getEarlierStatsProfile() == null && hasEarlier()) question();
    }

    public static void ask() {
        if (!ready()) return;
        String owner = PhantomConfig.getEarlierStatsProfile();
        if (owner != null) claimedMessage("§7Your earlier stats are on " + SkyBlockProfile.name(owner) + ".", owner);
        else if (hasEarlier()) question();
        else say(Component.literal(PREFIX + "§7There are no earlier stats to add."));
    }

    private static void question() {
        String here = SkyBlockProfile.name(SkyBlockProfile.key());
        say(Component.literal(PREFIX + "§eDo your tracked stats from before this update belong to §a" + here + "§e? ")
                .append(button("§a[Yes]", "yes", "Add them to " + here + "'s trackers"))
                .append(" ")
                .append(button("§c[No]", "no", "Leave them for another profile")));
    }

    public static void yes() {
        if (!ready()) return;
        String owner = PhantomConfig.getEarlierStatsProfile();
        if (owner != null) {
            claimedMessage("§7Your earlier stats are on " + SkyBlockProfile.name(owner) + " already.", owner);
            return;
        }
        try {
            ProfitStore.hasEarlier();
            SlayerProfit.hasEarlierStats();
            ProfitStore.addEarlier();
            SlayerProfit.addEarlierStats();
        } catch (IOException e) {
            failed("add", e);
            return;
        }
        PhantomConfig.setEarlierStatsClaimed(true);
        ChestTracker.reload();
        claimedMessage("§aAdded your earlier stats to " + SkyBlockProfile.name(SkyBlockProfile.key()) + ".",
                SkyBlockProfile.key());
    }

    public static void no() {
        if (!ready() || PhantomConfig.getEarlierStatsProfile() != null) return;
        say(Component.literal(PREFIX + "§7Left them alone. You'll be asked again until you click §aYes§7 on a profile."));
    }

    public static void undo() {
        if (!ready()) return;
        String owner = PhantomConfig.getEarlierStatsProfile();
        if (owner == null) return;
        if (!owner.equals(SkyBlockProfile.key())) {
            say(Component.literal(PREFIX + "§cSwitch to " + SkyBlockProfile.name(owner) + " to undo this."));
            return;
        }
        try {
            ProfitStore.hasEarlier();
            SlayerProfit.hasEarlierStats();
            ProfitStore.removeEarlier();
            SlayerProfit.removeEarlierStats();
        } catch (IOException e) {
            failed("remove", e);
            return;
        }
        PhantomConfig.setEarlierStatsClaimed(false);
        ChestTracker.reload();
        say(Component.literal(PREFIX + "§aTook your earlier stats back off " + SkyBlockProfile.name(owner) + "."));
    }

    private static boolean hasEarlier() {
        try {
            return ProfitStore.hasEarlier() || SlayerProfit.hasEarlierStats() || PhantomConfig.hasEarlierCounts();
        } catch (IOException e) {
            PhantomAddons.LOGGER.error("[Profile] Couldn't read the earlier stats", e);
            return false;
        }
    }

    private static void claimedMessage(String text, String owner) {
        MutableComponent message = Component.literal(PREFIX + text);
        if (owner.equals(SkyBlockProfile.key())) message.append(" ").append(button("§c[Undo]", "undo", "Take them back off"));
        say(message);
    }

    private static boolean ready() {
        if (SkyBlockProfile.seenHere()) return true;
        say(Component.literal(PREFIX + "§cYour SkyBlock profile hasn't been detected in this world yet."));
        return false;
    }

    private static void failed(String doing, IOException e) {
        PhantomAddons.LOGGER.error("[Profile] Couldn't {} the earlier stats", doing, e);
        say(Component.literal(PREFIX + "§cCouldn't " + doing + " your earlier stats (see the log)."));
    }

    private static MutableComponent button(String label, String command, String hover) {
        return Component.literal(label).withStyle(style -> style
                .withClickEvent(new ClickEvent.RunCommand(COMMAND + command))
                .withHoverEvent(new HoverEvent.ShowText(Component.literal(hover))));
    }

    private static void say(Component message) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) mc.player.sendSystemMessage(message);
    }
}
