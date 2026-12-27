package com.phantomaddons.gui.tabs;

import com.phantomaddons.PhantomConfig;
import com.phantomaddons.features.slayers.SlayerAlerts;
import com.phantomaddons.features.slayers.SlayerType;
import com.phantomaddons.gui.Cycle;
import com.phantomaddons.gui.Group;
import com.phantomaddons.gui.IntInput;
import com.phantomaddons.gui.MenuBuilder;
import com.phantomaddons.gui.ColorPicker;

/** The settings every slayer shares. */
public final class GeneralSlayerTab {

    private GeneralSlayerTab() {}

    public static void build(MenuBuilder m) {
        m.heading("All Slayers");

        Group boss = m.group("Boss Highlight",
                PhantomConfig::isSlayerHighlight, PhantomConfig::setSlayerHighlight);
        for (SlayerType type : SlayerType.values()) {
            String name = type.name().charAt(0) + type.name().substring(1).toLowerCase(java.util.Locale.ROOT);
            boss.add(new ColorPicker(name + " Colour",
                    () -> PhantomConfig.getSlayerBossColor(type), v -> PhantomConfig.setSlayerBossColor(type, v)));
        }
        m.add(boss);

        Group spawn = m.group("Boss Spawn Alert",
                PhantomConfig::isSlayerSpawnAlert, PhantomConfig::setSlayerSpawnAlert)
                .withTooltip("Shows a warning on screen when the boss spawns.");
        m.sound(spawn, SlayerAlerts.SPAWN_SOUND);
        m.add(spawn);

        Group mini = m.group("Miniboss Spawn Alert",
                PhantomConfig::isSlayerMinibossAlert, PhantomConfig::setSlayerMinibossAlert)
                .withTooltip("Shows a warning on screen when one of your minibosses spawns.");
        m.sound(mini, SlayerAlerts.MINIBOSS_SOUND);
        m.add(mini);

        m.add(m.group("Miniboss Highlight",
                PhantomConfig::isSlayerMinibossHighlight, PhantomConfig::setSlayerMinibossHighlight));

        Group cocoon = m.group("Cocoon Alert",
                PhantomConfig::isSlayerCocoonAlert, PhantomConfig::setSlayerCocoonAlert)
                .withTooltip("Shows a warning when the boss is cocooned by your Primordial Belt.");
        m.sound(cocoon, SlayerAlerts.COCOON_SOUND);
        m.add(cocoon);

        m.add(m.group("Kill Time",
                PhantomConfig::isSlayerKillTime, PhantomConfig::setSlayerKillTime)
                .withTooltip("Says in chat how long the boss took to kill."));

        Group pb = m.group("PB Alert",
                PhantomConfig::isSlayerPbAlert, PhantomConfig::setSlayerPbAlert)
                .withTooltip("Shows a message on screen when you beat your fastest kill of a slayer tier. See your best times with /phantom slayerpb.");
        m.sound(pb, SlayerAlerts.PB_SOUND);
        m.add(pb);

        Group profit = m.group("Profit Tracker",
                PhantomConfig::isSlayerProfitTracker, PhantomConfig::setSlayerProfitTracker)
                .withTooltip("Tracks drops, mob kill coins and quest costs. Turn on sack notifications in SkyBlock so drops going to sacks are counted. Click a line to cross it out.");
        profit.add(new IntInput("Drops Shown",
                PhantomConfig::getSlayerProfitRows, PhantomConfig::setSlayerProfitRows)
                .withTooltip("How many drops are listed at once."));
        profit.add(new Cycle("Prices",
                () -> PhantomConfig.isSlayerNpcPrices() ? "NPC Price" : "Bazaar and AH",
                PhantomConfig::toggleSlayerNpcPrices)
                .withTooltip("Values items at bazaar and auction prices, or at what an NPC pays."));
        profit.add(new Cycle("Bazaar Setting",
                () -> PhantomConfig.isSlayerSellOffer() ? "Sell Offer" : "Instant Sell",
                PhantomConfig::toggleSlayerSellOffer)
                .withTooltip("Which bazaar price items are valued at."));
        m.add(profit);
    }
}
