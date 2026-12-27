package com.phantomaddons.mixin;

import com.phantomaddons.PhantomConfig;
import com.phantomaddons.features.slayers.BlazeAttunements;
import com.phantomaddons.features.slayers.ChiefSolver;
import com.phantomaddons.features.slayers.DebugGlow;
import com.phantomaddons.features.slayers.SlayerBosses;
import com.phantomaddons.features.slayers.SlayerMiniBosses;
import com.phantomaddons.features.slayers.SlayerStake;
import com.phantomaddons.features.slayers.SlayerType;
import com.phantomaddons.utils.SlayerTintState;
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
        if (state instanceof SlayerTintState tint) {
            tint.phantomaddons$setRedTint(SlayerStake.tints(entity));
            tint.phantomaddons$setAttunementTint(BlazeAttunements.tint(entity));
        }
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
        int attunement = BlazeAttunements.color(entity);
        if (attunement != 0) {
            state.outlineColor = attunement;
            return;
        }
        int miniboss = SlayerMiniBosses.color(entity);
        if (miniboss != 0) {
            state.outlineColor = miniboss;
            return;
        }
        SlayerBosses.Boss mine = SlayerBosses.mine();
        if (mine != null && mine.entity == entity && mine.kind != SlayerType.WOLF && mine.kind != SlayerType.ENDERMAN
                && PhantomConfig.isSlayerHighlight()) {
            state.outlineColor = 0xFF000000 | PhantomConfig.getSlayerBossColor(mine.kind);
            return;
        }
        SlayerBosses.Boss wolf = SlayerBosses.wolfBoss();
        if (PhantomConfig.isSlayerHighlight() && wolf != null && wolf.entity == entity) {
            state.outlineColor = 0xFF000000 | (PhantomConfig.getSlayerWolfBossColor() & 0xFFFFFF);
            return;
        }
        SlayerBosses.Boss ender = SlayerBosses.endermanBoss();
        if (PhantomConfig.isSlayerHighlight() && ender != null && ender.entity == entity) {
            state.outlineColor = 0xFF000000 | (PhantomConfig.getSlayerEndermanBossColor() & 0xFFFFFF);
        }
    }
}
