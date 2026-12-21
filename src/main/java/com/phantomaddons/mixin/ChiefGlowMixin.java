package com.phantomaddons.mixin;

import com.phantomaddons.PhantomConfig;
import com.phantomaddons.features.slayers.ChiefSolver;
import com.phantomaddons.features.slayers.DebugGlow;
import com.phantomaddons.features.slayers.SlayerBosses;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ArmorStand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntityRenderer.class)
public abstract class ChiefGlowMixin {

    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/client/renderer/entity/state/EntityRenderState;F)V",
            at = @At("TAIL"))
    private void phantomaddons$slayerGlow(Entity entity, EntityRenderState state, float partialTick, CallbackInfo ci) {
        if (DebugGlow.apply(entity, state)) return;

        if (PhantomConfig.isSlayerChiefSolverEnabled()) {
            SlayerBosses.ChiefMob c = ChiefSolver.possessed();
            if (c != null && c.entity == entity) {
                state.outlineColor = (ChiefSolver.GLOW_ALPHA << 24) | (PhantomConfig.getSlayerChiefColor() & 0xFFFFFF);
                return;
            }
            if (ChiefSolver.shouldHide(entity)) {
                if (entity instanceof ArmorStand) state.nameTag = null;
                else state.outlineColor = ChiefSolver.HIDE_ALPHA << 24;
                return;
            }
        }

        if (entity.isInvisible()) return;
        SlayerBosses.Boss wolf = SlayerBosses.wolfBoss();
        if (PhantomConfig.isSlayerWolfBossEnabled() && wolf != null && wolf.entity == entity) {
            state.outlineColor = 0xFF000000 | (PhantomConfig.getSlayerWolfBossColor() & 0xFFFFFF);
            return;
        }
        SlayerBosses.Boss ender = SlayerBosses.endermanBoss();
        if (PhantomConfig.isSlayerEndermanBossEnabled() && ender != null && ender.entity == entity) {
            state.outlineColor = 0xFF000000 | (PhantomConfig.getSlayerEndermanBossColor() & 0xFFFFFF);
        }
    }
}
