package com.phantomaddons.features.customisation.lava;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.serialization.MapCodec;
import com.phantomaddons.PhantomAddons;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.atlas.SpriteSource;
import net.minecraft.client.resources.metadata.animation.AnimationMetadataSection;
import net.minecraft.client.resources.metadata.animation.FrameSize;
import net.minecraft.client.resources.metadata.texture.TextureMetadataSection;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceMetadata;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Optional;

public final class LavaGreySource implements SpriteSource {

    public static final Identifier ID = Identifier.fromNamespaceAndPath("phantomaddons", "grey_lava");
    public static final MapCodec<LavaGreySource> CODEC = MapCodec.unit(LavaGreySource::new);
    public static final Identifier STILL = Identifier.fromNamespaceAndPath("phantomaddons", "block/lava_still_grey");
    public static final Identifier FLOWING = Identifier.fromNamespaceAndPath("phantomaddons", "block/lava_flow_grey");

    private static final int MIDDLE = 205;

    @Override
    public void run(ResourceManager manager, SpriteSource.Output output) {
        add(manager, output, Identifier.withDefaultNamespace("block/lava_still"), STILL);
        add(manager, output, Identifier.withDefaultNamespace("block/lava_flow"), FLOWING);
    }

    @Override
    public MapCodec<? extends SpriteSource> codec() {
        return CODEC;
    }

    private static void add(ResourceManager manager, SpriteSource.Output output, Identifier from, Identifier as) {
        Optional<Resource> found = manager.getResource(TEXTURE_ID_CONVERTER.idToFile(from));
        if (found.isEmpty()) return;
        output.add(as, (SpriteSource.DiscardableLoader) loader -> load(found.get(), as));
    }

    private static SpriteContents load(Resource resource, Identifier as) {
        try (InputStream in = resource.open()) {
            NativeImage image = NativeImage.read(in);
            grey(image);
            ResourceMetadata metadata = resource.metadata();
            Optional<AnimationMetadataSection> animation = metadata.getSection(AnimationMetadataSection.TYPE);
            Optional<TextureMetadataSection> texture = metadata.getSection(TextureMetadataSection.TYPE);
            FrameSize frame = animation.map(a -> a.calculateFrameSize(image.getWidth(), image.getHeight()))
                    .orElseGet(() -> new FrameSize(image.getWidth(), image.getHeight()));
            return new SpriteContents(as, frame, image, animation, List.of(), texture);
        } catch (IOException | RuntimeException e) {
            PhantomAddons.LOGGER.error("Failed to make {}", as, e);
            return null;
        }
    }

    private static void grey(NativeImage image) {
        long total = 0;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) total += brightness(image.getPixel(x, y));
        }
        int average = (int) (total / Math.max(1, (long) image.getWidth() * image.getHeight()));
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                int argb = image.getPixel(x, y);
                int g = Math.max(0, Math.min(255, MIDDLE + brightness(argb) - average));
                image.setPixel(x, y, argb & 0xFF000000 | g << 16 | g << 8 | g);
            }
        }
    }

    private static int brightness(int argb) {
        return (int) (0.2126 * (argb >> 16 & 0xFF) + 0.7152 * (argb >> 8 & 0xFF) + 0.0722 * (argb & 0xFF));
    }
}
