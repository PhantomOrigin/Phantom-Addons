package com.phantomaddons.mixin;

import com.phantomaddons.utils.ServerTicks;
import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.network.protocol.common.ClientboundPingPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientCommonPacketListenerImpl.class)
public class ServerTickMixin {

    @Inject(method = "handlePing", at = @At("TAIL"))
    private void phantomaddons$countServerTick(ClientboundPingPacket packet, CallbackInfo ci) {
        ServerTicks.onPing(packet.getId());
    }
}
