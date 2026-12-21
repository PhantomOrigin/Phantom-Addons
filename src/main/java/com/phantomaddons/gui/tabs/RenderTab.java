package com.phantomaddons.gui.tabs;

import com.phantomaddons.PhantomConfig;
import com.phantomaddons.gui.Group;
import com.phantomaddons.gui.MenuBuilder;
import com.phantomaddons.gui.Slider;
import com.phantomaddons.gui.Toggle;

public final class RenderTab {

    private RenderTab() {}

    public static void build(MenuBuilder m) {
        m.add(new Toggle("Hide Falling Blocks",
                PhantomConfig::isHideFallingBlocksEnabled, PhantomConfig::setHideFallingBlocksEnabled)
                .withTooltip("Hides falling blocks."));
        m.add(new Toggle("Hide Entity Fire",
                PhantomConfig::isHideEntityFireEnabled, PhantomConfig::setHideEntityFireEnabled)
                .withTooltip("Hides fire on entities."));
        m.add(new Toggle("Hide Dead Enemies",
                PhantomConfig::isHideDeadEntitiesEnabled, PhantomConfig::setHideDeadEntitiesEnabled)
                .withTooltip("Hides enemies once they die."));
        m.add(new Toggle("Hide Selfie Cam",
                PhantomConfig::isHideSelfieEnabled, PhantomConfig::setHideSelfieEnabled)
                .withTooltip("Skips the front camera view when you change camera."));
    }
}
