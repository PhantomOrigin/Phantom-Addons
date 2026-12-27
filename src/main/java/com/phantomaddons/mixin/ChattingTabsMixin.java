package com.phantomaddons.mixin;

import com.phantomaddons.features.pv.ChatCards;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "org.polyfrost.chatting.chat.ChatTabs", remap = false)
public abstract class ChattingTabsMixin {

    @Inject(method = "shouldRender(Lnet/minecraft/network/chat/Component;)Z", at = @At("HEAD"), cancellable = true, require = 0)
    private void phantomaddons$cards(Component message, CallbackInfoReturnable<Boolean> cir) {
        if (ChatCards.isCard(message)) cir.setReturnValue(true);
    }
}
