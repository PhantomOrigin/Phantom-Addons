package com.phantomaddons.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.phantomaddons.utils.ParticleOpacity;
import net.minecraft.client.Camera;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SingleQuadParticle.class)
public abstract class SingleQuadParticleMixin implements ParticleOpacity {

    @Shadow protected float alpha;

    @Unique private float phantomaddons$opacity = 1f;
    @Unique private float phantomaddons$savedAlpha;

    @Override
    public void phantomaddons$setOpacity(float opacity) { phantomaddons$opacity = opacity; }

    @Inject(method = "extract", at = @At("HEAD"))
    private void phantomaddons$fadeIn(QuadParticleRenderState state, Camera camera, float partialTick, CallbackInfo ci) {
        if (phantomaddons$opacity == 1f) return;
        phantomaddons$savedAlpha = alpha;
        alpha *= phantomaddons$opacity;
    }

    @Inject(method = "extract", at = @At("RETURN"))
    private void phantomaddons$fadeOut(QuadParticleRenderState state, Camera camera, float partialTick, CallbackInfo ci) {
        if (phantomaddons$opacity != 1f) alpha = phantomaddons$savedAlpha;
    }

    @WrapOperation(method = "extractRotatedQuad(Lnet/minecraft/client/renderer/state/level/QuadParticleRenderState;Lorg/joml/Quaternionf;FFFF)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/particle/SingleQuadParticle;getLayer()Lnet/minecraft/client/particle/SingleQuadParticle$Layer;"))
    private SingleQuadParticle.Layer phantomaddons$translucentLayer(SingleQuadParticle self, Operation<SingleQuadParticle.Layer> original) {
        SingleQuadParticle.Layer layer = original.call(self);
        if (phantomaddons$opacity == 1f) return layer;
        if (layer == SingleQuadParticle.Layer.OPAQUE) return SingleQuadParticle.Layer.TRANSLUCENT;
        if (layer == SingleQuadParticle.Layer.OPAQUE_TERRAIN) return SingleQuadParticle.Layer.TRANSLUCENT_TERRAIN;
        if (layer == SingleQuadParticle.Layer.OPAQUE_ITEMS) return SingleQuadParticle.Layer.TRANSLUCENT_ITEMS;
        return layer;
    }
}
