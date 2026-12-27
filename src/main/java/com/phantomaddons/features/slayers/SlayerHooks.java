package com.phantomaddons.features.slayers;

import net.minecraft.client.Minecraft;

public final class SlayerHooks {

    private SlayerHooks() {}

    public static void tick(Minecraft mc) {
        SlayerQuest.tick(mc);
        SlayerBosses.tick(mc);
        SlayerMiniBosses.tick(mc);
        SlayerTimer.tick(mc);
        DemonSpawnTimer.tick(mc);
        BlazeAttunements.tick(mc);
        FirePillar.tick(mc);
        NukekubiSkulls.tick(mc);
        EndermanLasers.tick(mc);
        ChiefSolver.tick(mc);
        YangGlyphs.tick(mc);
        VampireFight.tick(mc);
        SlayerStake.tick();
        BloodIchorLine.tick(mc);
        KillerSprings.tick(mc);
        ClotgoyleHelper.tick(mc);
        SlayerArrows.tick(mc);
        SlayerProfit.tick(mc);
    }

    public static void onDisconnect() {
        SlayerProfit.onDisconnect();
        SlayerQuest.reset();
        SlayerBosses.clear();
        SlayerMiniBosses.reset();
        EndermanLasers.reset();
        ChiefSolver.reset();
        YangGlyphs.reset();
        SlayerStake.reset();
        BloodIchorLine.reset();
        KillerSprings.reset();
        VampireFight.reset();
        ClotgoyleHelper.reset();
        DemonSpawnTimer.reset();
        BlazeAttunements.reset();
        FirePillar.reset();
        NukekubiSkulls.reset();
        SlayerArrows.reset();
        SlayerAlerts.reset();
    }
}
