package com.phantomaddons.features.slayers;

import net.minecraft.client.Minecraft;

public final class SlayerHooks {

    private SlayerHooks() {}

    public static void tick(Minecraft mc) {
        SlayerBosses.tick(mc);
        EndermanLasers.tick(mc);
        ChiefSolver.tick(mc);
    }

    public static void onDisconnect() {
        SlayerBosses.clear();
        EndermanLasers.reset();
        ChiefSolver.reset();
    }
}
