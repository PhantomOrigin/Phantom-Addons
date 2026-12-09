package com.phantomaddons.mixin;

import com.phantomaddons.data.tentacle.TentacleCancelLog;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundSetTimePacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Developer builds only: tells the tentacle log when the server moves or pushes you, and what time it says it is. */
@Mixin(ClientPacketListener.class)
public class TentacleLogPacketMixin {

    @Inject(method = "handleMovePlayer", at = @At("TAIL"))
    private void phantomaddons$logServerMove(ClientboundPlayerPositionPacket packet, CallbackInfo ci) {
        TentacleCancelLog.onServerMove();
    }

    @Inject(method = "handleSetEntityMotion", at = @At("TAIL"))
    private void phantomaddons$logServerVelocity(ClientboundSetEntityMotionPacket packet, CallbackInfo ci) {
        TentacleCancelLog.onServerVelocity(packet.id(), packet.movement());
    }

    @Inject(method = "handleSetTime", at = @At("TAIL"))
    private void phantomaddons$logServerTime(ClientboundSetTimePacket packet, CallbackInfo ci) {
        TentacleCancelLog.onServerTime(packet.gameTime());
    }

    @Inject(method = "handleExplosion", at = @At("TAIL"))
    private void phantomaddons$logKnockback(ClientboundExplodePacket packet, CallbackInfo ci) {
        packet.playerKnockback().ifPresent(TentacleCancelLog::onKnockback);
    }
}
