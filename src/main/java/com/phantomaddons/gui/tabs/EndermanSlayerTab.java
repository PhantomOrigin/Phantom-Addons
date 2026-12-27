package com.phantomaddons.gui.tabs;

import com.phantomaddons.Edition;
import com.phantomaddons.PhantomConfig;
import com.phantomaddons.features.slayers.SlayerArrows;
import com.phantomaddons.features.slayers.YangGlyphs;
import com.phantomaddons.gui.Group;
import com.phantomaddons.gui.IntInput;
import com.phantomaddons.gui.MenuBuilder;
import com.phantomaddons.gui.ColorPicker;

public final class EndermanSlayerTab {

    private EndermanSlayerTab() {}

    public static void build(MenuBuilder m) {
        m.heading("Voidgloom Seraph");

        Group laser = m.group("Laser Prediction",
                PhantomConfig::isSlayerLaserPredictionEnabled, PhantomConfig::setSlayerLaserPredictionEnabled)
                .withTooltip("Shows where the boss's lasers will spawn.");
        laser.add(new ColorPicker("Colour",
                PhantomConfig::getSlayerLaserColor, PhantomConfig::setSlayerLaserColor));
        m.add(laser);

        Group notify = m.group("Yang Glyph Notification",
                PhantomConfig::isSlayerGlyphNotifyEnabled, PhantomConfig::setSlayerGlyphNotifyEnabled)
                .withTooltip("Warns you when the boss throws a Yang Glyph.");
        m.sound(notify, YangGlyphs.SOUND);
        m.add(notify);

        Group highlight = m.group("Yang Glyph Highlight",
                PhantomConfig::isSlayerGlyphHighlightEnabled, PhantomConfig::setSlayerGlyphHighlightEnabled);
        highlight.add(new ColorPicker("Colour",
                PhantomConfig::getSlayerGlyphHighlightColor, PhantomConfig::setSlayerGlyphHighlightColor));
        m.add(highlight);

        Group tracer = m.group("Yang Glyph Tracer",
                PhantomConfig::isSlayerGlyphTracerEnabled, PhantomConfig::setSlayerGlyphTracerEnabled)
                .withTooltip("Draws a line to each Yang Glyph beacon.");
        tracer.add(new ColorPicker("Colour",
                PhantomConfig::getSlayerGlyphTracerColor, PhantomConfig::setSlayerGlyphTracerColor));
        m.add(tracer);

        Group skulls = m.group("Nukekubi Skull Highlight",
                PhantomConfig::isSlayerSkullHighlight, PhantomConfig::setSlayerSkullHighlight);
        skulls.add(new ColorPicker("Colour",
                PhantomConfig::getSlayerSkullHighlightColor, PhantomConfig::setSlayerSkullHighlightColor));
        m.add(skulls);

        Group skullTracer = m.group("Nukekubi Skull Tracer",
                PhantomConfig::isSlayerSkullTracer, PhantomConfig::setSlayerSkullTracer)
                .withTooltip("Draws a line to each Nukekubi Fixation skull.");
        skullTracer.add(new ColorPicker("Colour",
                PhantomConfig::getSlayerSkullTracerColor, PhantomConfig::setSlayerSkullTracerColor));
        m.add(skullTracer);

        m.heading("Arrow Poisons");
        if (Edition.CURRENT.fullFeatureSet) {
            Group twilight = m.group("Auto GFS Twilight Arrow Poison",
                    PhantomConfig::isSlayerArrowGfsEnabled, PhantomConfig::setSlayerArrowGfsEnabled)
                    .withTooltip("Takes Twilight Arrow Poison from your sacks when the boss appears.");
            twilight.add(new IntInput("Twilight Per Boss",
                    PhantomConfig::getSlayerTwilightPerBoss, PhantomConfig::setSlayerTwilightPerBoss)
                    .withTooltip("How many to take out for each boss."));
            m.add(twilight);
            m.add(m.group("Auto GFS Toxic Arrow Poison",
                    PhantomConfig::isSlayerToxicGfsEnabled, PhantomConfig::setSlayerToxicGfsEnabled)
                    .withTooltip("Refills your Toxic Arrow Poison when you get low."));
        }
        Group order = m.group("Poison Order Warning",
                PhantomConfig::isSlayerPoisonWarningEnabled, PhantomConfig::setSlayerPoisonWarningEnabled)
                .withTooltip("Warns you if Toxic Arrow Poison sits before Twilight in your inventory.");
        m.sound(order, SlayerArrows.WARNING_SOUND);
        m.add(order);
    }
}
