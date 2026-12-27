package com.phantomaddons.mixin;

import com.phantomaddons.features.slayers.DemonSpawnTimer;
import com.phantomaddons.features.slayers.SlayerTimer;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public class SlayerDataMixin {

    @Inject(method = "handleSetEntityData", at = @At("TAIL"))
    private void phantomaddons$slayerEntityData(ClientboundSetEntityDataPacket packet, CallbackInfo ci) {
        SlayerTimer.onEntityData(packet.id());
        DemonSpawnTimer.onEntityData(packet.id());
    }
}
