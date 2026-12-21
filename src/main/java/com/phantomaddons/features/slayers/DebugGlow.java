package com.phantomaddons.features.slayers;

import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
//? if <26.2 {
/*import net.minecraft.world.entity.monster.Slime;
*///?} else {
import net.minecraft.world.entity.monster.cubemob.AbstractCubeMob;
//?}

public final class DebugGlow {

    private static final int ALPHA = 0xFE;
    private static final int COLOR = 0xFF5555;
    private static final int KUUDRA_SIZE = 30;

    private static volatile boolean enabled = false;

    private DebugGlow() {}

    public static boolean toggle() {
        enabled = !enabled;
        return enabled;
    }

    public static boolean apply(Entity entity, EntityRenderState state) {
        if (!enabled) return false;
        if (!(entity instanceof AbstractCubeMob slime) || slime.getSize() != KUUDRA_SIZE) return false;
        state.outlineColor = (ALPHA << 24) | COLOR;
        return true;
    }
}
