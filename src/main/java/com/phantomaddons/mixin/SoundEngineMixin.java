package com.phantomaddons.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.phantomaddons.PhantomConfig;
import com.phantomaddons.features.miscskyblock.AudioVisualTweaks;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.sounds.SoundSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(SoundEngine.class)
public abstract class SoundEngineMixin {

    @Inject(method = "play", at = @At("HEAD"))
    private void phantomaddons$helperSound(SoundInstance sound, CallbackInfoReturnable<?> cir) {
        com.phantomaddons.features.miscskyblock.HelperHuds.onSound(sound);
    }

    @WrapOperation(method = "play",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/sounds/SoundEngine;calculateVolume(FLnet/minecraft/sounds/SoundSource;)F"))
    private float phantomaddons$tweakStartVolume(SoundEngine engine, float volume, SoundSource source,
                                                 Operation<Float> original, SoundInstance sound) {
        return phantomaddons$apply(sound, original.call(engine, volume, source));
    }

    @ModifyReturnValue(method = "calculateVolume(Lnet/minecraft/client/resources/sounds/SoundInstance;)F",
            at = @At("RETURN"))
    private float phantomaddons$tweakVolume(float volume, SoundInstance sound) {
        return phantomaddons$apply(sound, volume);
    }

    @Unique
    private static float phantomaddons$apply(SoundInstance sound, float volume) {
        if (AudioVisualTweaks.isOwn(sound)) return volume * AudioVisualTweaks.ownBoost(sound);
        if (!PhantomConfig.soundTweaksActive()) return volume;
        return volume * PhantomConfig.soundTweakFactor(sound.getIdentifier().toString());
    }
}
