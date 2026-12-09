package com.phantomaddons.mixin;

import com.phantomaddons.features.pv.PvDimmable;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.client.renderer.state.gui.pip.GuiEntityRenderState;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import net.minecraft.util.ARGB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

@Mixin(PictureInPictureRenderer.class)
public class PvModelFadeMixin {

    @ModifyConstant(method = "blitTexture", constant = @Constant(intValue = -1))
    private int phantomaddons$fade(int white, PictureInPictureRenderState state, GuiRenderState gui) {
        if (!(state instanceof GuiEntityRenderState entity) || !(entity.renderState() instanceof PvDimmable model)) return white;
        int shown = 255 - model.phantomaddons$getHidden();
        return shown >= 255 ? white : ARGB.color(shown, shown, shown, shown);
    }
}
