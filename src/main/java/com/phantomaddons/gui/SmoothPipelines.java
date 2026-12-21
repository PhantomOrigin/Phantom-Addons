package com.phantomaddons.gui;

import com.mojang.blaze3d.pipeline.RenderPipeline;
//? if <26.4 {
import com.phantomaddons.mixin.RenderPipelinesAccessor;
//?} else {
/*import net.minecraft.client.gui.GuiPipeline;
*///?}
import net.minecraft.resources.Identifier;

public final class SmoothPipelines {

    private SmoothPipelines() {}

    //? if >=26.4 {
    /*private static final String FILL_SHADER = "core/smooth_fill_264"; // 26.4 includes shared code with #include
    *///?} else if >=26.3 {
    /*private static final String FILL_SHADER = "core/smooth_fill_rp"; // 26.3's shaders declare explicit locations
    *///?} else {
    private static final String FILL_SHADER = "core/smooth_fill";
    //?}

    //? if <26.4 {
    public static final RenderPipeline FILL = RenderPipeline.builder(RenderPipelinesAccessor.phantomaddons$guiTexturedSnippet())
            .withLocation(id("pipeline/smooth_fill"))
            .withVertexShader(id(FILL_SHADER))
            .withFragmentShader(id(FILL_SHADER))
            .build();
    //?} else {
    /*// 26.4 has no textured GUI snippet to build on and wants a GuiPipeline, so the pipeline is made from vanilla's own
    // textured one with only the shaders swapped. Built on first use, once the game's pipelines exist.
    public static final GuiPipeline FILL = GuiPipeline.of(SmoothPipelines::buildFill);

    private static RenderPipeline buildFill() {
        RenderPipeline base = GuiPipeline.TEXTURED.pipeline();
        RenderPipeline.Builder b = RenderPipeline.builder()
                .withLocation(id("pipeline/smooth_fill"))
                .withVertexShader(id(FILL_SHADER))
                .withFragmentShader(id(FILL_SHADER))
                .withCull(base.isCull())
                .withPolygonMode(base.getPolygonMode())
                .withPrimitiveTopology(base.getPrimitiveTopology())
                .withPushConstantSize(base.pushConstantSize())
                .withDepthStencilState(java.util.Optional.ofNullable(base.getDepthStencilState()))
                .withVertexBinding(0, base.getVertexFormatBinding(0));
        for (var layout : base.getBindGroupLayouts()) b.withBindGroupLayout(layout);
        var targets = base.getColorTargetStates();
        for (int i = 0; i < targets.size(); i++) b.withColorTargetState(i, targets.get(i));
        return b.build();
    }
    *///?}

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath("phantomaddons", path);
    }
}
