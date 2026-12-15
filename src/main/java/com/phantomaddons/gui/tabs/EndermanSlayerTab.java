package com.phantomaddons.gui.tabs;

import com.phantomaddons.PhantomConfig;
import com.phantomaddons.gui.Group;
import com.phantomaddons.gui.MenuBuilder;
import com.phantomaddons.gui.RgbInput;

public final class EndermanSlayerTab {

    private EndermanSlayerTab() {}

    public static void build(MenuBuilder m) {
        m.heading("Voidgloom Seraph");
        Group boss = m.group("Boss Highlight",
                PhantomConfig::isSlayerEndermanBossEnabled, PhantomConfig::setSlayerEndermanBossEnabled)
                .withTooltip("Outlines your Voidgloom Seraph while it is visible.");
        boss.add(new RgbInput("Colour",
                PhantomConfig::getSlayerEndermanBossColor, PhantomConfig::setSlayerEndermanBossColor));
        m.add(boss);

        Group laser = m.group("Laser Prediction",
                PhantomConfig::isSlayerLaserPredictionEnabled, PhantomConfig::setSlayerLaserPredictionEnabled)
                .withTooltip("Shows where your Voidgloom's lasers will spawn.");
        laser.add(new RgbInput("Colour",
                PhantomConfig::getSlayerLaserColor, PhantomConfig::setSlayerLaserColor));
        m.add(laser);
    }
}
