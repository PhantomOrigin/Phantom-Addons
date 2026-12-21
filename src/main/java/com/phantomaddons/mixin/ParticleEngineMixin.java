package com.phantomaddons.mixin;

import com.phantomaddons.PhantomConfig;
import com.phantomaddons.features.miscskyblock.AudioVisualTweaks;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ParticleEngine.class)
public abstract class ParticleEngineMixin {

    @Inject(method = "createParticle", at = @At("HEAD"), cancellable = true)
    private void phantomaddons$tweakParticle(ParticleOptions options, double x, double y, double z,
                                             double dx, double dy, double dz, CallbackInfoReturnable<Particle> cir) {
        Identifier id = BuiltInRegistries.PARTICLE_TYPE.getKey(options.getType());
        if (id == null) return;
        String key = id.toString();
        if (PhantomConfig.particleTweaksActive()
                && (PhantomConfig.isParticleDisabled(key)
                    || (PhantomConfig.particleTweakFactor(key) <= 0f && AudioVisualTweaks.inSkyblock())
                    || PhantomConfig.particleOutOfRange(key, x, y, z))) {
            cir.setReturnValue(null);
            return;
        }
        com.phantomaddons.features.miscskyblock.HelperHuds.onParticle(key, x, y, z);
    }

    @Inject(method = "createParticle", at = @At("RETURN"))
    private void phantomaddons$scaleParticle(ParticleOptions options, double x, double y, double z,
                                             double dx, double dy, double dz, CallbackInfoReturnable<Particle> cir) {
        Particle particle = cir.getReturnValue();
        if (particle == null || !PhantomConfig.particleTweaksActive()) return;
        Identifier id = BuiltInRegistries.PARTICLE_TYPE.getKey(options.getType());
        if (id == null) return;
        float factor = PhantomConfig.particleTweakFactor(id.toString());
        if (factor != 1f && factor > 0f && AudioVisualTweaks.inSkyblock()) particle.scale(factor);
        float opacity = PhantomConfig.particleOpacityFactor(id.toString());
        if (opacity != 1f && particle instanceof com.phantomaddons.utils.ParticleOpacity po) po.phantomaddons$setOpacity(opacity);
    }
}

// size only changes in Skyblock: bigger particles can give away invisible players elsewhere
