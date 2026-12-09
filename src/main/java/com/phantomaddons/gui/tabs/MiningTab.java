package com.phantomaddons.gui.tabs;

import com.phantomaddons.PhantomConfig;
import com.phantomaddons.gui.Group;
import com.phantomaddons.gui.KeyCapture;
import com.phantomaddons.gui.MenuBuilder;

public final class MiningTab {

    private MiningTab() {}

    public static void build(MenuBuilder m) {
        m.heading("Crystal Hollows");
        Group route = m.group("Nucleus Route Helper",
                PhantomConfig::isNucleusRouteEnabled, PhantomConfig::setNucleusRouteEnabled)
                .withTooltip("Plans the fastest etherwarp route through the blocks you pick in the Crystal Hollows.");
        route.add(new KeyCapture("Build Key",
                PhantomConfig::getNucleusBuildKey, PhantomConfig::setNucleusBuildKey)
                .withTooltip("Picks the block you look at, with routes that can break stone and place 3x3 platforms."));
        route.add(new KeyCapture("Pathfind Key",
                PhantomConfig::getNucleusPathKey, PhantomConfig::setNucleusPathKey)
                .withTooltip("Picks the block you look at, with routes that only use blocks that already exist."));
        m.add(route);
    }
}
