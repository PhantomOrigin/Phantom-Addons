package com.phantomaddons.gui.tabs;

import com.phantomaddons.PhantomConfig;
import com.phantomaddons.gui.Group;
import com.phantomaddons.gui.MenuBuilder;
import com.phantomaddons.gui.RgbInput;
import com.phantomaddons.gui.Slider;
import com.phantomaddons.gui.Toggle;

public final class WolfSlayerTab {

    private WolfSlayerTab() {}

    public static void build(MenuBuilder m) {
        m.heading("Packmaster Soul");
        Group boss = m.group("Boss Highlight",
                PhantomConfig::isSlayerWolfBossEnabled, PhantomConfig::setSlayerWolfBossEnabled)
                .withTooltip("Outlines your Packmaster Soul while it is visible.");
        boss.add(new RgbInput("Colour",
                PhantomConfig::getSlayerWolfBossColor, PhantomConfig::setSlayerWolfBossColor));
        m.add(boss);

        Group solver = m.group("Chief Solver",
                PhantomConfig::isSlayerChiefSolverEnabled, PhantomConfig::setSlayerChiefSolverEnabled)
                .withTooltip("Highlights the Chief your Packmaster has possessed.");
        solver.add(new Toggle("Filled",
                PhantomConfig::isSlayerChiefFilled, PhantomConfig::setSlayerChiefFilled)
                .withTooltip("Tints the highlighted Chief."));
        solver.add(new Slider("Fill Opacity",
                PhantomConfig::getSlayerChiefFillOpacity, PhantomConfig::setSlayerChiefFillOpacity, "")
                .withTooltip("How strong the fill is."));
        solver.add(new Toggle("Hide Incorrect Chiefs",
                PhantomConfig::isSlayerChiefHideOthers, PhantomConfig::setSlayerChiefHideOthers)
                .withTooltip("Makes the Chiefs you shouldn't hit invisible."));
        solver.add(new Toggle("Line",
                PhantomConfig::isSlayerChiefLineEnabled, PhantomConfig::setSlayerChiefLineEnabled)
                .withTooltip("Draws a line to the highlighted Chief."));
        solver.add(new RgbInput("Colour",
                PhantomConfig::getSlayerChiefColor, PhantomConfig::setSlayerChiefColor));
        m.add(solver);
    }
}
