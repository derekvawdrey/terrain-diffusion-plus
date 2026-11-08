package com.github.xandergos.terraindiffusionmc.world;

import com.github.xandergos.terraindiffusionmc.config.TerrainDiffusionConfig;
import com.github.xandergos.terraindiffusionmc.pipeline.LocalTerrainProvider;
import com.github.xandergos.terraindiffusionmc.pipeline.LocalTerrainProvider.HeightmapData;
import com.mojang.serialization.MapCodec;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.DensityFunction;

public class TerrainDiffusionDensityFunction implements DensityFunction {
    /**
     * Vertical density falloff around the generated terrain surface.
     *
     * <p>Do not return a hard +/-1 step: vanilla structure terrain adaptation
     * (beardifier) needs a signed-distance-like density near the surface so it
     * can fill small gaps under structures instead of leaving villages hanging
     * in the air.</p>
     */
    private static final double SURFACE_DENSITY_FALLOFF_BLOCKS = 16.0;
    public static final MapCodec<TerrainDiffusionDensityFunction> CODEC =
            MapCodec.unit(TerrainDiffusionDensityFunction::new);

    public static final KeyDispatchDataCodec<TerrainDiffusionDensityFunction> CODEC_HOLDER = KeyDispatchDataCodec.of(CODEC);

    /** Sentinel for a column whose surface height has not been looked up yet. */
    private static final int UNSET = Integer.MIN_VALUE;

    /**
     * Surface heights of one chunk's 16x16 columns, filled lazily.
     *
     * <p>Minecraft evaluates this function once per <em>block</em> through the {@code Ap2}
     * wrappers around it (not via {@link #fillArray}), walking y across 4x4-column cells, so a
     * chunk asks for the same 256 column heights hundreds of thousands of times. Each of those
     * used to resolve its region through {@link LocalTerrainProvider#fetchHeightmap} and convert
     * the height again, which was most of a loaded server's CPU.
     *
     * <p>The cache only remembers values that are a pure function of (seed, scale, x, z), so it
     * cannot change what is generated. Racing threads can only write the same value into a slot
     * (int writes do not tear), and the arrays are filled with {@link #UNSET} before the object
     * is published through a final field, so readers never see a half-built cache.
     */
    private static final class ChunkColumns {
        final int chunkX;
        final int chunkZ;
        final long seed;
        final int scale;
        final boolean blockLowAltitudeSources;
        final int[] heights = new int[256];

        ChunkColumns(int chunkX, int chunkZ, long seed, int scale, boolean blockLowAltitudeSources) {
            this.chunkX = chunkX;
            this.chunkZ = chunkZ;
            this.seed = seed;
            this.scale = scale;
            this.blockLowAltitudeSources = blockLowAltitudeSources;
            java.util.Arrays.fill(heights, UNSET);
        }
    }

    /**
     * Per-instance column cache. {@link #mapAll} hands every {@code NoiseChunk} its own instance,
     * so in chunk generation this is effectively per chunk and per thread; the router instance
     * shared across threads (structure height probes) just replaces it more often.
     */
    private ChunkColumns columns;

    @Override
    public double compute(DensityFunction.FunctionContext context) {
        int x = context.blockX();
        int z = context.blockZ();
        int y = context.blockY();

        int chunkX = x >> 4;
        int chunkZ = z >> 4;
        long seed = LocalTerrainProvider.getSeed();
        int scale = WorldScaleManager.getCurrentScale();
        boolean low = WorldScaleManager.shouldBlockLowAltitudeSources();
        ChunkColumns cache = columns;
        if (cache == null || cache.chunkX != chunkX || cache.chunkZ != chunkZ
                || cache.seed != seed || cache.scale != scale || cache.blockLowAltitudeSources != low) {
            cache = new ChunkColumns(chunkX, chunkZ, seed, scale, low);
            columns = cache;
        }
        int slot = ((z & 15) << 4) | (x & 15);
        int targetHeight = cache.heights[slot];
        if (targetHeight == UNSET) {
            targetHeight = surfaceHeight(x, z);
            if (targetHeight == UNSET) return 1.0;
            cache.heights[slot] = targetHeight;
        }
        return terrainSignedDensity(targetHeight, y);
    }

    /** The block-space surface height at (x, z), or {@link #UNSET} when no terrain is available. */
    private static int surfaceHeight(int x, int z) {
        int tileSize = TerrainDiffusionConfig.tileSize();
        int tileShift = Integer.numberOfTrailingZeros(tileSize);

        int tileX = x >> tileShift;
        int tileZ = z >> tileShift;

        int blockStartX = tileX << tileShift;
        int blockStartZ = tileZ << tileShift;
        int blockEndX = blockStartX + tileSize;
        int blockEndZ = blockStartZ + tileSize;

        HeightmapData data = LocalTerrainProvider.getInstance().fetchHeightmap(blockStartZ, blockStartX, blockEndZ, blockEndX);
        if (data == null || data.heightmap == null) {
            return UNSET;
        }

        int localX = Math.max(0, Math.min(data.width  - 1, x - blockStartX));
        int localZ = Math.max(0, Math.min(data.height - 1, z - blockStartZ));

        return HeightConverter.convertToMinecraftHeight(data.heightmap[localZ][localX]);
    }

    private static double terrainSignedDensity(int targetHeight, int y) {
        double distanceToSurface = targetHeight - y - 0.5;
        double density = distanceToSurface / SURFACE_DENSITY_FALLOFF_BLOCKS;
        if (density < -1.0) return -1.0;
        if (density > 1.0) return 1.0;
        return density;
    }

    private static final class FillContext {
        int blockStartX, blockStartZ, blockEndX, blockEndZ;
        HeightmapData data;

        void update(int x, int z) {
            if (x < blockStartX || x >= blockEndX) this.init(x, z);
            if (z < blockStartZ || z >= blockEndZ) this.init(x, z);
        }

        void init(int x, int z) {
            int tileSize = TerrainDiffusionConfig.tileSize();
            int tileShift = Integer.numberOfTrailingZeros(tileSize);

            int tileX = x >> tileShift;
            int tileZ = z >> tileShift;

            this.blockStartX = tileX << tileShift;
            this.blockStartZ = tileZ << tileShift;
            this.blockEndX = blockStartX + tileSize;
            this.blockEndZ = blockStartZ + tileSize;

            this.data = LocalTerrainProvider.getInstance()
                .fetchHeightmap(blockStartZ, blockStartX, blockEndZ, blockEndX);
        }
    }

    @Override
    public void fillArray(double[] densities, DensityFunction.ContextProvider applier) {
        if (densities.length == 0) return;

        FillContext ctx = new FillContext();
        DensityFunction.FunctionContext pos = applier.forIndex(0);
        int x = pos.blockX();
        int z = pos.blockZ();
        int y = pos.blockY();
        ctx.init(x, z);

        for (int i = 0; i < densities.length; i++) {
            pos = applier.forIndex(i);
            x = pos.blockX();
            z = pos.blockZ();
            y = pos.blockY();
            ctx.update(x, z);

            HeightmapData data = ctx.data;
            if (data == null || data.heightmap == null) {
                densities[i] = 1.0;
                continue;
            }

            int localX = Math.max(0, Math.min(data.width  - 1, x - ctx.blockStartX));
            int localZ = Math.max(0, Math.min(data.height - 1, z - ctx.blockStartZ));

            int targetHeight = HeightConverter
                .convertToMinecraftHeight(data.heightmap[localZ][localX]);
            densities[i] = terrainSignedDensity(targetHeight, y);
        }
    }

    @Override
    public DensityFunction mapAll(DensityFunction.Visitor visitor) {
        // A fresh instance per wiring (each NoiseChunk wires its own router) gives every chunk a
        // private column cache; the function itself is stateless apart from that cache.
        return visitor.apply(new TerrainDiffusionDensityFunction());
    }

    @Override
    public double minValue() {
        return -1;
    }

    @Override
    public double maxValue() {
        return 1;
    }

    @Override
    public KeyDispatchDataCodec<? extends DensityFunction> codec() {
        return CODEC_HOLDER;
    }
}
