package com.phantomaddons.mixin;

import com.phantomaddons.utils.SlayerTintState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(LivingEntityRenderState.class)
public abstract class SlayerTintStateMixin implements SlayerTintState {

    @Unique
    private boolean phantomaddons$redTint;

    @Unique
    private int phantomaddons$attunementTint;

    @Override
    public boolean phantomaddons$isRedTint() {
        return phantomaddons$redTint;
    }

    @Override
    public void phantomaddons$setRedTint(boolean red) {
        phantomaddons$redTint = red;
    }

    @Override
    public int phantomaddons$attunementTint() {
        return phantomaddons$attunementTint;
    }

    @Override
    public void phantomaddons$setAttunementTint(int argb) {
        phantomaddons$attunementTint = argb;
    }
}
