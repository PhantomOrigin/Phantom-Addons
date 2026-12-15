package com.phantomaddons.mixin;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import net.minecraft.client.renderer.RenderPipelines;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(RenderPipelines.class)
public interface RenderPipelinesAccessor {

    @Accessor("GUI_TEXTURED_SNIPPET")
    static RenderPipeline.Snippet phantomaddons$guiTexturedSnippet() {
        throw new AssertionError();
    }
}
