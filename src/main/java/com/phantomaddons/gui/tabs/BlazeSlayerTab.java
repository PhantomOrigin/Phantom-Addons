package com.phantomaddons.gui.tabs;

import com.phantomaddons.Edition;
import com.phantomaddons.PhantomConfig;
import com.phantomaddons.gui.Group;
import com.phantomaddons.gui.MenuBuilder;
import com.phantomaddons.gui.ColorPicker;
import com.phantomaddons.gui.Toggle;

public final class BlazeSlayerTab {

    private BlazeSlayerTab() {}

    public static void build(MenuBuilder m) {
        m.heading("Inferno Demonlord");

        Group attunement = m.group("Attunement Colours",
                PhantomConfig::isSlayerAttunementColours, PhantomConfig::setSlayerAttunementColours)
                .withTooltip("Colours the boss and demons by the attunement to hit them with.");
        attunement.add(new Toggle("Tint Mob",
                PhantomConfig::isSlayerAttunementTint, PhantomConfig::setSlayerAttunementTint)
                .withTooltip("Also colours the mob itself."));
        attunement.add(new ColorPicker("Ashen Colour",
                PhantomConfig::getSlayerAshenColor, PhantomConfig::setSlayerAshenColor));
        attunement.add(new ColorPicker("Spirit Colour",
                PhantomConfig::getSlayerSpiritColor, PhantomConfig::setSlayerSpiritColor));
        attunement.add(new ColorPicker("Auric Colour",
                PhantomConfig::getSlayerAuricColor, PhantomConfig::setSlayerAuricColor));
        attunement.add(new ColorPicker("Crystal Colour",
                PhantomConfig::getSlayerCrystalColor, PhantomConfig::setSlayerCrystalColor));
        m.add(attunement);

        m.add(new Toggle("Dagger Attunement Display",
                PhantomConfig::isSlayerDaggerHud, PhantomConfig::setSlayerDaggerHud)
                .withTooltip("Shows the attunement to hit and what your daggers are on."));

        m.add(new Toggle("Hide Wrong Dagger Messages",
                PhantomConfig::isSlayerHideDaggerMessages, PhantomConfig::setSlayerHideDaggerMessages)
                .withTooltip("Hides the wrong dagger chat messages."));

        m.add(new Toggle("Fire Pillar Countdown",
                PhantomConfig::isSlayerFirePillar, PhantomConfig::setSlayerFirePillar)
                .withTooltip("Shows how long until the fire pillar explodes and the hits it has left."));

        Group demons = m.group("Demon Spawn Timer",
                PhantomConfig::isSlayerDemonTimerEnabled, PhantomConfig::setSlayerDemonTimerEnabled)
                .withTooltip("Counts down to when the demons can be hit.");
        demons.add(new Toggle("HUD Timer",
                PhantomConfig::isSlayerDemonTimerHud, PhantomConfig::setSlayerDemonTimerHud));
        demons.add(new Toggle("In-World Timer",
                PhantomConfig::isSlayerDemonTimerWorld, PhantomConfig::setSlayerDemonTimerWorld)
                .withTooltip("Shows the countdown at each demon."));
        demons.add(new Toggle("Demon Names",
                PhantomConfig::isSlayerDemonTimerNames, PhantomConfig::setSlayerDemonTimerNames)
                .withTooltip("Puts Quazii or Typhoeus above each countdown."));
        demons.add(new ColorPicker("Colour",
                PhantomConfig::getSlayerDemonTimerColor, PhantomConfig::setSlayerDemonTimerColor));
        m.add(demons);

        if (Edition.CURRENT.fullFeatureSet) {
            m.add(m.group("Auto GFS Twilight Arrow Poison",
                    PhantomConfig::isSlayerBlazeTwilightGfsEnabled, PhantomConfig::setSlayerBlazeTwilightGfsEnabled)
                    .withTooltip("Refills your Twilight Arrow Poison when you get low."));
        }
    }
}
