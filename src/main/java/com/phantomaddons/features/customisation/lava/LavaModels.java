package com.phantomaddons.features.customisation.lava;

import com.phantomaddons.PhantomConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockTintSources;
import net.minecraft.client.renderer.block.FluidModel;
import net.minecraft.client.renderer.block.FluidStateModelSet;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;

public final class LavaModels {

    private LavaModels() {}

    private record Coloured(FluidModel original, int rgb, FluidModel model) {}

    private static volatile Coloured coloured; // chunks are built on several threads

    public static FluidModel replace(FluidStateModelSet set, FluidState state, FluidModel original) {
        boolean lava = state.getType() == Fluids.LAVA || state.getType() == Fluids.FLOWING_LAVA;
        if (!lava) return original;
        if (PhantomConfig.isLavaAsWater()) return set.get(Fluids.WATER.defaultFluidState());
        if (!PhantomConfig.isLavaColorOverride()) return original;

        int rgb = PhantomConfig.getLavaColor() & 0xFFFFFF;
        Coloured known = coloured;
        if (known != null && known.original == original && known.rgb == rgb) return known.model;

        TextureAtlas atlas = Minecraft.getInstance().getAtlasManager()
                .getAtlasOrThrow(Identifier.withDefaultNamespace("blocks"));
        TextureAtlasSprite still = atlas.getSprite(LavaGreySource.STILL);
        TextureAtlasSprite flowing = atlas.getSprite(LavaGreySource.FLOWING);
        if (!still.contents().name().equals(LavaGreySource.STILL)
                || !flowing.contents().name().equals(LavaGreySource.FLOWING)) return original;

        Material.Baked stillMaterial = new Material.Baked(still, original.stillMaterial().forceTranslucent());
        FluidModel model = new FluidModel(original.layer(),
                stillMaterial,
                new Material.Baked(flowing, original.flowingMaterial().forceTranslucent()),
                original.overlayMaterial() == null ? null : stillMaterial,
                BlockTintSources.constant(0xFF000000 | rgb));
        coloured = new Coloured(original, rgb, model);
        return model;
    }
}
