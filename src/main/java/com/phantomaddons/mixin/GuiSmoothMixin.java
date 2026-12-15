package com.phantomaddons.mixin;

import com.phantomaddons.gui.GuiSmooth;
import com.phantomaddons.gui.SmoothFillRenderState;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.state.gui.ColoredRectangleRenderState;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(GuiGraphicsExtractor.class)
public class GuiSmoothMixin {

    @ModifyArg(method = "innerFill", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/state/gui/GuiRenderState;addGuiElement(Lnet/minecraft/client/renderer/state/gui/GuiElementRenderState;)V"))
    private GuiElementRenderState phantomaddons$smoothFill(GuiElementRenderState state) {
        return GuiSmooth.active() && state instanceof ColoredRectangleRenderState r ? SmoothFillRenderState.from(r) : state;
    }
}
