package com.phantomaddons.mixin;

import com.phantomaddons.gui.GuiFade;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GuiGraphicsExtractor.class)
public class GuiFadeMixin {

    @ModifyVariable(method = "innerFill", at = @At("HEAD"), argsOnly = true, ordinal = 4)
    private int phantomaddons$fadeFill(int color) {
        return GuiFade.apply(color);
    }

    @ModifyVariable(method = "innerFill", at = @At("HEAD"), argsOnly = true)
    private Integer phantomaddons$fadeFillGradient(Integer color) {
        return color == null ? null : GuiFade.apply(color);
    }

    @ModifyVariable(method = "innerBlit*", at = @At("HEAD"), argsOnly = true, ordinal = 4)
    private int phantomaddons$fadeBlit(int color) {
        return GuiFade.apply(color);
    }

    @ModifyVariable(method = "innerTiledBlit", at = @At("HEAD"), argsOnly = true, ordinal = 6)
    private int phantomaddons$fadeTiledBlit(int color) {
        return GuiFade.apply(color);
    }

    @ModifyVariable(method = "text(Lnet/minecraft/client/gui/Font;Lnet/minecraft/util/FormattedCharSequence;IIIZ)V",
            at = @At("HEAD"), argsOnly = true, ordinal = 2)
    private int phantomaddons$fadeText(int color) {
        return GuiFade.apply(color);
    }

    @Inject(method = "item(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/ItemStack;III)V",
            at = @At("HEAD"), cancellable = true)
    private void phantomaddons$hideFadedItem(CallbackInfo ci) {
        if (GuiFade.alpha() < 0.5f) ci.cancel();
    }
}
