package com.phantomaddons.mixin;

import com.phantomaddons.features.pv.PvDimmable;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.ARGB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntityRenderer.class)
public class PvDimRendererMixin {

    @Inject(method = "getModelTint", at = @At("RETURN"), cancellable = true)
    private void phantomaddons$dim(LivingEntityRenderState state, CallbackInfoReturnable<Integer> cir) {
        int dim = ((PvDimmable) state).phantomaddons$getDim();
        if (dim <= 0) return;
        int light = Math.max(0, 255 - dim);
        cir.setReturnValue(ARGB.multiply(cir.getReturnValueI(), 0xFF000000 | light << 16 | light << 8 | light));
    }
}
