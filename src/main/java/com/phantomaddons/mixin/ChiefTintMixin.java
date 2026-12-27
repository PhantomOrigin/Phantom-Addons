package com.phantomaddons.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.phantomaddons.PhantomConfig;
import com.phantomaddons.features.slayers.ChiefSolver;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;


@Mixin(LivingEntityRenderer.class)
public abstract class ChiefTintMixin {

    @WrapOperation(
            method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/entity/LivingEntityRenderer;getModelTint(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;)I"))
    private int phantomaddons$tintChief(LivingEntityRenderer<?, ?, ?> self, LivingEntityRenderState state, Operation<Integer> original) {
        int base = original.call(self, state);
        if (state instanceof com.phantomaddons.utils.SlayerTintState tint && tint.phantomaddons$isRedTint()) {
            return net.minecraft.util.ARGB.multiply(base, 0xFFFF4040);
        }
        if (state instanceof com.phantomaddons.utils.SlayerTintState tint && tint.phantomaddons$attunementTint() != 0) {
            return net.minecraft.util.ARGB.multiply(base, tint.phantomaddons$attunementTint());
        }
        if (!PhantomConfig.isSlayerChiefSolverEnabled() || !PhantomConfig.isSlayerChiefFilled()) return base;
        if ((state.outlineColor >>> 24) != ChiefSolver.GLOW_ALPHA) return base;

        int col = PhantomConfig.getSlayerChiefColor();
        float k = PhantomConfig.getSlayerChiefFillOpacity();
        int r = 255 - Math.round((255 - ((col >> 16) & 0xFF)) * k);
        int g = 255 - Math.round((255 - ((col >> 8) & 0xFF)) * k);
        int b = 255 - Math.round((255 - (col & 0xFF)) * k);
        return net.minecraft.util.ARGB.multiply(base, 0xFF000000 | (r << 16) | (g << 8) | b);
    }
}
