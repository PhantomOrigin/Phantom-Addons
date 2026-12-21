package com.phantomaddons.mixin;

import com.phantomaddons.features.boss.rend.RendDamage;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public class KuudraHealthPacketMixin {

    @Inject(method = "handleSetEntityData", at = @At("TAIL"))
    private void phantomaddons$kuudraEntityData(ClientboundSetEntityDataPacket packet, CallbackInfo ci) {
        RendDamage.onEntityData(packet.id());
    }
}
