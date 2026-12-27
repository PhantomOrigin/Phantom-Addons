package com.phantomaddons.utils;

import com.phantomaddons.PhantomAddons;
import com.phantomaddons.PhantomConfig;
import com.phantomaddons.features.abilities.Island;
import com.phantomaddons.features.abilities.IslandTracker;
import com.phantomaddons.features.misckuudra.chesttracking.ChestTracker;
import com.phantomaddons.features.misckuudra.profittracker.ProfitStore;
import com.phantomaddons.features.slayers.SlayerProfit;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class SkyBlockProfile {

    private static final Pattern CHAT = Pattern.compile(
            "^(?:You are playing on profile|Your profile was changed to): ([A-Za-z]+)\\b.*");
    private static final Pattern TAB = Pattern.compile("^Profile: ([A-Za-z]+)\\b.*");
    private static final int TAB_EVERY_TICKS = 20;

    private static final int PROMPT_DELAY = 40;   // past the lines a server sends on joining it

    private static int tick;
    private static boolean promptOwed;    // a world was joined and its profile not heard yet
    private static int promptIn;
    private static boolean seenHere;      // the profile has been confirmed in this world

    private SkyBlockProfile() {}

    public static String key() { return PhantomConfig.getActiveProfile(); }

    public static Path dataFile(String legacyName, String name) {
        String key = key();
        Path legacy = PhantomPaths.resolve(legacyName);
        if (key == null) return legacy;
        Path dir = legacy.resolveSibling("profiles").resolve(key);
        try {
            Files.createDirectories(dir);
        } catch (IOException e) {
            PhantomAddons.LOGGER.error("[Profile] Couldn't create {}", dir, e);
        }
        return dir.resolve(name);
    }

    public static void register() {
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (overlay) return;
            Matcher m = CHAT.matcher(TextUtil.stripColor(message.getString()).trim());
            if (m.matches()) seen(m.group(1));
        });
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            readTabList(client);
            if (promptIn > 0 && --promptIn == 0) ProfilePrompt.onJoin();
        });
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
            promptOwed = true;
            seenHere = false;
            promptIn = 0;
        });
    }

    public static boolean seenHere() { return seenHere; }

    static String name(String key) {
        String name = key.substring(key.indexOf('_') + 1);
        name = Character.toUpperCase(name.charAt(0)) + name.substring(1);
        Minecraft mc = Minecraft.getInstance();
        boolean otherAccount = mc.player != null && !key.startsWith(mc.player.getUUID().toString().replace("-", ""));
        return otherAccount ? name + " (other account)" : name;
    }

    private static void readTabList(Minecraft mc) {
        if (++tick % TAB_EVERY_TICKS != 0) return;
        if (mc.getConnection() == null || IslandTracker.current() == Island.UNKNOWN) return;
        for (PlayerInfo entry : mc.getConnection().getListedOnlinePlayers()) {
            if (entry.getTabListDisplayName() == null) continue;
            Matcher m = TAB.matcher(TextUtil.stripColor(entry.getTabListDisplayName().getString()).trim());
            if (m.matches()) {
                seen(m.group(1));
                return;
            }
        }
    }

    private static void seen(String name) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        String key = mc.player.getUUID().toString().replace("-", "") + "_" + name.toLowerCase(Locale.ROOT);
        seenHere = true;
        if (promptOwed) {
            promptOwed = false;
            promptIn = PROMPT_DELAY;
        }
        if (key.equals(key())) return;

        SlayerProfit.leaveProfile();
        if (key() != null) ProfitStore.save();
        PhantomConfig.switchProfile(key);
        ProfitStore.load();
        ChestTracker.reload();
        PhantomAddons.LOGGER.info("[Profile] Now tracking for SkyBlock profile {}", name);
    }
}
