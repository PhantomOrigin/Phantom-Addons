package com.phantomaddons.gui.tabs;

import com.phantomaddons.PhantomConfig;
import com.phantomaddons.gui.Group;
import com.phantomaddons.gui.MenuBuilder;
import com.phantomaddons.gui.ColorPicker;
import com.phantomaddons.gui.Slider;
import com.phantomaddons.gui.Toggle;

public final class WolfSlayerTab {

    private WolfSlayerTab() {}

    public static void build(MenuBuilder m) {
        m.heading("Sven Packmaster");

        Group solver = m.group("Chief Solver",
                PhantomConfig::isSlayerChiefSolverEnabled, PhantomConfig::setSlayerChiefSolverEnabled)
                .withTooltip("Highlights the Chief the boss has possessed.");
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
        solver.add(new ColorPicker("Colour",
                PhantomConfig::getSlayerChiefColor, PhantomConfig::setSlayerChiefColor));
        m.add(solver);
    }
}
