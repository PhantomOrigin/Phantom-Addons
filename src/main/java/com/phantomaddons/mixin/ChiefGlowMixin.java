package com.phantomaddons.mixin;

import com.phantomaddons.PhantomConfig;
import com.phantomaddons.features.slayers.ChiefSolver;
import com.phantomaddons.features.slayers.SlayerBosses;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntityRenderer.class)
public abstract class ChiefGlowMixin {

    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/client/renderer/entity/state/EntityRenderState;F)V",
            at = @At("TAIL"))
    private void phantomaddons$glowChief(Entity entity, EntityRenderState state, float partialTick, CallbackInfo ci) {
        if (!PhantomConfig.isSlayerChiefSolverEnabled()) return;
        SlayerBosses.ChiefMob c = ChiefSolver.possessed();
        if (c == null || c.entity != entity) return;
        state.outlineColor = 0xFE000000 | (PhantomConfig.getSlayerChiefColor() & 0xFFFFFF);
    }
}
