package com.phantomaddons.mixin;

import com.phantomaddons.PhantomConfig;
import com.phantomaddons.features.miscskyblock.AudioVisualTweaks;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.sounds.SoundSource;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(SoundEngine.class)
public abstract class SoundEngineMixin {

    @Shadow
    protected abstract float calculateVolume(float volume, SoundSource source);

    @Inject(method = "play", at = @At("HEAD"))
    private void phantomaddons$helperSound(SoundInstance sound, CallbackInfoReturnable<?> cir) {
        com.phantomaddons.features.miscskyblock.HelperHuds.onSound(sound);
    }
    
    @WrapOperation(method = "play",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/resources/sounds/SoundInstance;getVolume()F"))
    private float phantomaddons$tweakStartVolume(SoundInstance sound, Operation<Float> original) {
        float v = original.call(sound);
        if (!PhantomConfig.soundTweaksActive() || AudioVisualTweaks.isOwn(sound)) return v;
        return v * PhantomConfig.soundTweakFactor(sound.getIdentifier().toString());
    }

    @Inject(method = "calculateVolume(Lnet/minecraft/client/resources/sounds/SoundInstance;)F",
            at = @At("HEAD"), cancellable = true)
    private void phantomaddons$tweakVolume(SoundInstance sound, CallbackInfoReturnable<Float> cir) {
        if (!PhantomConfig.soundTweaksActive() || AudioVisualTweaks.isOwn(sound)) return;
        float factor = PhantomConfig.soundTweakFactor(sound.getIdentifier().toString());
        if (factor == 1f) return;
        cir.setReturnValue(calculateVolume(sound.getVolume() * factor, sound.getSource()));
    }
}
