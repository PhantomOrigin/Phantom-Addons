package com.phantomaddons.mixin;

import com.phantomaddons.data.tentacle.TentacleCancelLog;
import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.network.protocol.common.ClientboundPingPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Developer builds only: lets the tentacle log count server ticks. */
@Mixin(ClientCommonPacketListenerImpl.class)
public class TentacleLogPingMixin {

    @Inject(method = "handlePing", at = @At("TAIL"))
    private void phantomaddons$countServerTick(ClientboundPingPacket packet, CallbackInfo ci) {
        TentacleCancelLog.onServerPing(packet.getId());
    }
}
