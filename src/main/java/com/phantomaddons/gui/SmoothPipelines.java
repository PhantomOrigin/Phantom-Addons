package com.phantomaddons.gui;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.phantomaddons.mixin.RenderPipelinesAccessor;
import net.minecraft.resources.Identifier;

public final class SmoothPipelines {

    private SmoothPipelines() {}

    //? if >=26.3 {
    /*private static final String FILL_SHADER = "core/smooth_fill_rp"; // 26.3's shaders declare explicit locations
    *///?} else {
    private static final String FILL_SHADER = "core/smooth_fill";
    //?}

    public static final RenderPipeline FILL = RenderPipeline.builder(RenderPipelinesAccessor.phantomaddons$guiTexturedSnippet())
            .withLocation(id("pipeline/smooth_fill"))
            .withVertexShader(id(FILL_SHADER))
            .withFragmentShader(id(FILL_SHADER))
            .build();

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath("phantomaddons", path);
    }
}
