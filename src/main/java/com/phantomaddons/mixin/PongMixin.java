package com.phantomaddons.mixin;

import com.phantomaddons.utils.PingSource;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.ping.ClientboundPongResponsePacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public class PongMixin {

    @Inject(method = "handlePongResponse", at = @At("TAIL"))
    private void phantomaddons$onPong(ClientboundPongResponsePacket packet, CallbackInfo ci) {
        PingSource.onPong(packet.time());
    }
}
