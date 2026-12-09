package com.phantomaddons.features.mining.nucleus;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.IdentityHashMap;
import java.util.Set;

public final class VoxelGrid {

    public static final byte AIR = 0;
    public static final byte BREAKABLE = 1;
    public static final byte REGEN = 2;
    public static final byte UNBREAKABLE = 3;
    public static final byte UNKNOWN = 4;
    public static final byte NOPLACE = 5;

    private static final java.util.Set<String> STONE_LIKE = java.util.Set.of(
            "stone", "cobblestone", "andesite", "diorite", "granite", "deepslate", "cobbled_deepslate", "smooth_stone");

    public static boolean filled(ClientLevel level, int x, int y, int z) {
        BlockState st = level.getBlockState(new BlockPos(x, y, z));
        if (st.isAir()) return false;
        return !STONE_LIKE.contains(BuiltInRegistries.BLOCK.getKey(st.getBlock()).getPath());
    }

    private static final Set<String> MITHRIL = Set.of(
            "gray_wool", "cyan_terracotta", "light_blue_wool",
            "prismarine", "prismarine_bricks", "dark_prismarine",
            "polished_diorite");

    private static final Set<String> ORE_BLOCKS = Set.of(
            "coal_block", "iron_block", "gold_block", "lapis_block",
            "redstone_block", "emerald_block", "diamond_block", "quartz_block");

    private static final Set<String> UNBREAKABLE_BLOCKS = Set.of(
            "bedrock", "barrier", "end_portal_frame", "command_block", "structure_block");

    public final int minX, minY, minZ, sx, sy, sz;
    private final byte[] data;

    private VoxelGrid(int minX, int minY, int minZ, int sx, int sy, int sz) {
        this.minX = minX; this.minY = minY; this.minZ = minZ;
        this.sx = sx; this.sy = sy; this.sz = sz;
        this.data = new byte[sx * sy * sz];
    }

    public byte get(int x, int y, int z) {
        int ix = x - minX, iy = y - minY, iz = z - minZ;
        if (ix < 0 || iy < 0 || iz < 0 || ix >= sx || iy >= sy || iz >= sz) return UNKNOWN;
        return data[(iy * sz + iz) * sx + ix];
    }

    public boolean contains(int x, int y, int z) {
        return x >= minX && y >= minY && z >= minZ && x < minX + sx && y < minY + sy && z < minZ + sz;
    }

    public static long volume(int x0, int y0, int z0, int x1, int y1, int z1) {
        return (long) (x1 - x0 + 1) * (y1 - y0 + 1) * (z1 - z0 + 1);
    }

    public static VoxelGrid snapshot(ClientLevel level, int x0, int y0, int z0, int x1, int y1, int z1) {
        VoxelGrid g = new VoxelGrid(x0, y0, z0, x1 - x0 + 1, y1 - y0 + 1, z1 - z0 + 1);
        IdentityHashMap<Block, Byte> cache = new IdentityHashMap<>();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int cz = Math.floorDiv(z0, 16); cz <= Math.floorDiv(z1, 16); cz++) {
            for (int cx = Math.floorDiv(x0, 16); cx <= Math.floorDiv(x1, 16); cx++) {
                boolean loaded = level.hasChunk(cx, cz);
                int xa = Math.max(x0, cx * 16), xb = Math.min(x1, cx * 16 + 15);
                int za = Math.max(z0, cz * 16), zb = Math.min(z1, cz * 16 + 15);
                for (int y = y0; y <= y1; y++) {
                    for (int z = za; z <= zb; z++) {
                        for (int x = xa; x <= xb; x++) {
                            byte c;
                            if (!loaded) {
                                c = UNKNOWN;
                            } else {
                                pos.set(x, y, z);
                                BlockState st = level.getBlockState(pos);
                                if (st.isAir()) {
                                    c = AIR;
                                } else {
                                    Block b = st.getBlock();
                                    Byte cached = cache.get(b);
                                    if (cached == null) {
                                        cached = classify(st, level, pos);
                                        // Only cache blocks whose class does not depend on the position.
                                        if (cached != AIR) cache.put(b, cached);
                                    }
                                    c = cached;
                                }
                            }
                            g.data[((y - y0) * g.sz + (z - z0)) * g.sx + (x - x0)] = c;
                        }
                    }
                }
            }
        }
        return g;
    }

    private static byte classify(BlockState st, ClientLevel level, BlockPos pos) {
        String path = BuiltInRegistries.BLOCK.getKey(st.getBlock()).getPath();
        if (NOPLACE_BLOCKS.contains(path)) return NOPLACE;
        if (st.getCollisionShape(level, pos).isEmpty()) return AIR;
        return classifyName(path);
    }

    private static final Set<String> NOPLACE_BLOCKS = Set.of("moving_piston", "piston_head", "structure_void", "light");

    static byte classifyName(String path) {
        if (UNBREAKABLE_BLOCKS.contains(path)) return UNBREAKABLE;
        if (path.contains("glass")) return REGEN;
        if (path.endsWith("_ore") || ORE_BLOCKS.contains(path) || MITHRIL.contains(path)) return REGEN;
        return BREAKABLE;
    }
}
