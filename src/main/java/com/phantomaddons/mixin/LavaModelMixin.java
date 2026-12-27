package com.phantomaddons.mixin;

import com.phantomaddons.features.customisation.lava.LavaModels;
import net.minecraft.client.renderer.block.FluidModel;
import net.minecraft.client.renderer.block.FluidStateModelSet;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(FluidStateModelSet.class)
public class LavaModelMixin {

    @Inject(method = "get", at = @At("RETURN"), cancellable = true)
    private void phantomaddons$lava(FluidState state, CallbackInfoReturnable<FluidModel> cir) {
        FluidModel original = cir.getReturnValue();
        FluidModel used = LavaModels.replace((FluidStateModelSet) (Object) this, state, original);
        if (used != original) cir.setReturnValue(used);
    }
}
