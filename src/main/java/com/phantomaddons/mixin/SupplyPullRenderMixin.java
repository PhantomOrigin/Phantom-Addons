package com.phantomaddons.mixin;

import com.phantomaddons.features.supplies.SupplyPullPredictor;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Giant;
import net.minecraft.world.entity.monster.zombie.Zombie;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntityRenderer.class)
public abstract class SupplyPullRenderMixin<T extends LivingEntity, S extends LivingEntityRenderState, M> {

    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V",
            at = @At("TAIL"))
    private void phantomaddons$shiftSupply(T entity, S state, float partialTick, CallbackInfo ci) {
        if (!(entity instanceof Giant) && !(entity instanceof Zombie)) return;
        double[] off = SupplyPullPredictor.renderOffset(entity, partialTick);
        if (off == null) return;
        state.x += off[0];
        state.z += off[1];
    }
}
