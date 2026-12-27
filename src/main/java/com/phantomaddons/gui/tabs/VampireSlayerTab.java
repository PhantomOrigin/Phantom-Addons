package com.phantomaddons.gui.tabs;

import com.phantomaddons.PhantomConfig;
import com.phantomaddons.features.slayers.SlayerStake;
import com.phantomaddons.features.slayers.VampireFight;
import com.phantomaddons.gui.Group;
import com.phantomaddons.gui.IntInput;
import com.phantomaddons.gui.MenuBuilder;
import com.phantomaddons.gui.ColorPicker;
import com.phantomaddons.gui.Toggle;

public final class VampireSlayerTab {

    private VampireSlayerTab() {}

    public static void build(MenuBuilder m) {
        m.heading("Riftstalker Bloodfiend");

        Group stake = m.section("Steak Stake Indicator")
                .withTooltip("Tells you when the boss is low enough to finish with a Steak Stake.");
        stake.add(new Toggle("Screen Warning",
                PhantomConfig::isSlayerStakeHudEnabled, PhantomConfig::setSlayerStakeHudEnabled)
                .withTooltip("Shows STAKE NOW! on your screen."));
        stake.add(new Toggle("Red Boss Tint",
                PhantomConfig::isSlayerStakeTintEnabled, PhantomConfig::setSlayerStakeTintEnabled)
                .withTooltip("Turns the boss red."));
        m.sound(stake, SlayerStake.SOUND);
        m.add(stake);

        Group ice = m.group("Twinclaws Ice Reminder",
                PhantomConfig::isSlayerIceReminderEnabled, PhantomConfig::setSlayerIceReminderEnabled)
                .withTooltip("Shows ICE on your screen when the boss is about to use Twinclaws.");
        m.sound(ice, VampireFight.ICE_SOUND);
        m.add(ice);

        m.add(m.group("Mania Helper",
                PhantomConfig::isSlayerManiaHelperEnabled, PhantomConfig::setSlayerManiaHelperEnabled)
                .withTooltip("Shows MANIA on your screen: green while you stand on green terracotta, red otherwise."));

        m.add(m.group("Mania Countdown",
                PhantomConfig::isSlayerManiaTimerEnabled, PhantomConfig::setSlayerManiaTimerEnabled)
                .withTooltip("Shows the time left of Mania above the boss."));

        Group melon = m.group("Healing Melon Warning",
                PhantomConfig::isSlayerMelonWarningEnabled, PhantomConfig::setSlayerMelonWarningEnabled)
                .withTooltip("Tells you to eat a Healing Melon when your health is low.");
        melon.add(new IntInput("Hearts",
                PhantomConfig::getSlayerMelonHearts, PhantomConfig::setSlayerMelonHearts)
                .withTooltip("Warns at this many hearts or fewer."));
        m.sound(melon, VampireFight.MELON_SOUND);
        m.add(melon);

        Group ichor = m.group("Ichor Line",
                PhantomConfig::isSlayerIchorLineEnabled, PhantomConfig::setSlayerIchorLineEnabled)
                .withTooltip("Draws a line from the boss to its Blood Ichor chalice.");
        ichor.add(new ColorPicker("Colour",
                PhantomConfig::getSlayerIchorLineColor, PhantomConfig::setSlayerIchorLineColor));
        m.add(ichor);

        Group springs = m.group("Killer Spring Highlight",
                PhantomConfig::isSlayerSpringHighlightEnabled, PhantomConfig::setSlayerSpringHighlightEnabled);
        springs.add(new ColorPicker("Colour",
                PhantomConfig::getSlayerSpringColor, PhantomConfig::setSlayerSpringColor));
        m.add(springs);

        Group tracer = m.group("Killer Spring Tracer",
                PhantomConfig::isSlayerSpringTracerEnabled, PhantomConfig::setSlayerSpringTracerEnabled)
                .withTooltip("Draws a line to each Killer Spring.");
        tracer.add(new ColorPicker("Colour",
                PhantomConfig::getSlayerSpringTracerColor, PhantomConfig::setSlayerSpringTracerColor));
        m.add(tracer);

        Group blood = m.group("Blood Ichor Highlight",
                PhantomConfig::isSlayerIchorHighlightEnabled, PhantomConfig::setSlayerIchorHighlightEnabled);
        blood.add(new ColorPicker("Colour",
                PhantomConfig::getSlayerIchorHighlightColor, PhantomConfig::setSlayerIchorHighlightColor));
        m.add(blood);

        m.add(m.group("Clotgoyle Helper",
                PhantomConfig::isSlayerClotgoyleHelperEnabled, PhantomConfig::setSlayerClotgoyleHelperEnabled)
                .withTooltip("Shows the optimal place to stand for the slam attack and when to move away."));
    }
}
