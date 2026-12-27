package com.phantomaddons.mixin;

import com.phantomaddons.features.slayers.ClotgoyleHelper;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public class VampireSoundMixin {

    @Inject(method = "handleSoundEvent", at = @At("TAIL"))
    private void phantomaddons$vampireSound(ClientboundSoundPacket packet, CallbackInfo ci) {
        String id = packet.getSound().value().location().toString();
        ClotgoyleHelper.onSound(id, packet.getX(), packet.getZ(), packet.getVolume(), packet.getPitch());
    }
}
