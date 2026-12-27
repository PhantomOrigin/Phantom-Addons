package com.phantomaddons.features.slayers;

import com.phantomaddons.PhantomConfig;
import net.minecraft.world.entity.Entity;

public final class SlayerStake {

    public static final String SOUND = "slayer_stake";

    private static final String MARK = "\u0489";

    private static boolean ready;

    private SlayerStake() {}

    public static boolean hudActive() {
        return ready && PhantomConfig.isSlayerStakeHudEnabled();
    }

    public static boolean tints(Entity entity) {
        if (!ready || !PhantomConfig.isSlayerStakeTintEnabled()) return false;
        for (VampireFight.Boss boss : VampireFight.bosses()) {
            if (boss.entity == entity && boss.tagged(MARK)) return true;
        }
        return false;
    }

    public static void reset() {
        ready = false;
    }

    public static void tick() {
        boolean now = false;
        for (VampireFight.Boss boss : VampireFight.bosses()) now |= boss.tagged(MARK);
        if (now && !ready && PhantomConfig.isSlayerStakeHudEnabled()) PhantomConfig.playNotificationSound(SOUND);
        ready = now;
    }
}
