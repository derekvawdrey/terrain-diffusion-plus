package com.github.xandergos.terraindiffusionmc.api;

import com.github.xandergos.terraindiffusionmc.infinitetensor.FloatTensor;
import com.github.xandergos.terraindiffusionmc.pipeline.LaplacianUtils;
import com.github.xandergos.terraindiffusionmc.pipeline.LocalTerrainProvider;
import com.github.xandergos.terraindiffusionmc.world.WorldScaleManager;
import com.github.xandergos.terraindiffusionmc.world.surface.SurfaceFeaturePlacer;
import com.github.xandergos.terraindiffusionmc.world.surface.SurfaceFeatureRegistry;
import com.github.xandergos.terraindiffusionmc.world.surface.UndergroundFeaturePlacer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.ConcurrentHashMap;

/**
 * Entry points for mods that build on Terrain Diffusion.
 *
 * <p>Feature placers get the same per-block terrain raster TD's own boulders, arches and hoodoos
 * use ({@code LocalTerrainProvider.HeightmapData}: elevation in model metres, biome index, river and
 * lake water, water-surface height, snow) and write through
 * {@link com.github.xandergos.terraindiffusionmc.world.surface.SurfaceStamp}. Site placement uses
 * {@link com.github.xandergos.terraindiffusionmc.worldgen.surface.SiteGrid}, randomness
 * {@link com.github.xandergos.terraindiffusionmc.worldgen.surface.SurfaceNoise}, raster reads
 * {@link com.github.xandergos.terraindiffusionmc.worldgen.surface.TerrainSampling}. Those classes are
 * part of this API.</p>
 *
 * <p>Register placers during mod initialisation. Registration closes when the first chunk is
 * decorated.</p>
 */
public final class TerrainDiffusionApi {
    private TerrainDiffusionApi() {}

    private static final Logger LOG = LoggerFactory.getLogger("terrain-diffusion-mc");

    /** API revision; bumped whenever something here is added or changes meaning. */
    public static final int API_VERSION = 3;   // 2: registerCaveBiome; 3: caveBiomePatchMargin

    /** Adds a surface feature placer. Returns false (and logs) if worldgen has already started. */
    public static boolean registerSurfacePlacer(SurfaceFeaturePlacer placer) {
        return SurfaceFeatureRegistry.registerSurface(placer);
    }

    /** Adds an underground feature placer. Returns false (and logs) if worldgen has already started. */
    /**
     * A cave biome another mod places below Terrain Diffusion's surface (the biome itself is the mod's data-pack biome).
     *
     * @param biome                 the biome's id, e.g. {@code td_caves:fungal_caves}
     * @param minTempC              the column's climate range: temperature at its surface height, C ...
     * @param maxTempC              ... up to this
     * @param minPrecipMm           yearly precipitation range, mm ...
     * @param maxPrecipMm           ... up to this
     * @param minDepthBelowSurface  blocks below the surface where it may start
     * @param minY                  absolute height range ...
     * @param maxY                  ... up to this
     * @param share                 fraction (0..1) of the eligible underground its patches cover
     * @param patchBlocks           typical patch width in blocks (e.g. 256)
     */
    public record CaveBiome(net.minecraft.resources.ResourceLocation biome, float minTempC, float maxTempC,
                            float minPrecipMm, float maxPrecipMm, int minDepthBelowSurface, int minY, int maxY,
                            float share, float patchBlocks) {}

    /**
     * Adds a cave biome to Terrain Diffusion worlds (call during mod initialisation, before worlds load). Registered cave
     * biomes are placed before the pack's own table (which still supplies lush caves, dripstone caves and the deep dark
     * in thinned patches). Returns false if that biome was already registered.
     */
    public static boolean registerCaveBiome(CaveBiome biome) {
        return com.github.xandergos.terraindiffusionmc.world.RegisteredCaveBiomes.register(biome);
    }

    /**
     * How far inside its own coarse patches a registered cave biome is at a column (API 3): the patch noise the biome
     * source compares minus the threshold for the biome's {@code share}. Positive inside a patch, larger deeper inside it;
     * where several registered biomes are eligible the largest margin wins, exactly as in the biome source. Climate and
     * depth are not part of it (callers test those themselves). Pure and cheap: no terrain data, no world seed.
     *
     * @return the margin, or NaN when {@code biome} is not a registered cave biome
     */
    public static float caveBiomePatchMargin(net.minecraft.resources.ResourceLocation biome, int blockX, int blockZ) {
        return com.github.xandergos.terraindiffusionmc.world.RegisteredCaveBiomes.patchMargin(biome, blockX, blockZ);
    }

    public static boolean registerUndergroundPlacer(UndergroundFeaturePlacer placer) {
        return SurfaceFeatureRegistry.registerUnderground(placer);
    }

    /** Mean annual temperature and precipitation at a spot. NaN fields mean "unavailable". */
    public record ClimateSample(float temperatureC, float precipitationMm) {
        public boolean isAvailable() {
            return !Float.isNaN(temperatureC);
        }
    }

    private static final ClimateSample UNAVAILABLE = new ClimateSample(Float.NaN, Float.NaN);

    /** Coarse cells per cached block (one fetch covers CELLS x CELLS coarse cells). */
    private static final int CELLS = 32;
    private static final ConcurrentHashMap<Long, float[]> CLIMATE_BLOCKS = new ConcurrentHashMap<>();
    private static volatile long cachedSeed = Long.MIN_VALUE;
    private static volatile int cachedScale = -1;

    /**
     * Climate at a block, from the coarse climate map (one cell per 256 native pixels), bilinearly
     * interpolated and corrected from the coarse cell's elevation to {@code elevationMetres} with a
     * standard lapse rate. It is for gating features ("is this a hot, wet place?"), not for exact
     * agreement with the biome classifier, which uses a finer, locally fitted lapse field.
     *
     * <p>Cheap after the first call in an area: one inference-thread fetch covers about
     * 8,000 x 8,000 blocks at the default scale. Safe to call from worldgen threads.</p>
     *
     * @param elevationMetres elevation in model metres, e.g. {@code TerrainSampling.elevationAt}
     */
    public static ClimateSample climateAt(int blockX, int blockZ, float elevationMetres) {
        long seed = LocalTerrainProvider.getSeed();
        int scale = WorldScaleManager.clampScale(WorldScaleManager.getCurrentScale());
        if (seed != cachedSeed || scale != cachedScale) {
            synchronized (CLIMATE_BLOCKS) {
                if (seed != cachedSeed || scale != cachedScale) {
                    CLIMATE_BLOCKS.clear();
                    cachedSeed = seed;
                    cachedScale = scale;
                }
            }
        }
        float cellBlocks = 256f * scale;
        float fi = blockZ / cellBlocks - 0.5f, fj = blockX / cellBlocks - 0.5f;
        int i0 = (int) Math.floor(fi), j0 = (int) Math.floor(fj);
        float ti = fi - i0, tj = fj - j0;
        int bi = Math.floorDiv(i0, CELLS), bj = Math.floorDiv(j0, CELLS);
        float[] block = climateBlock(bi, bj);
        if (block == null) return UNAVAILABLE;
        int li = i0 - bi * CELLS, lj = j0 - bj * CELLS, w = CELLS + 1, plane = w * w;
        float temp = 0, precip = 0, elev = 0;
        for (int di = 0; di <= 1; di++) {
            for (int dj = 0; dj <= 1; dj++) {
                float wgt = (di == 0 ? 1 - ti : ti) * (dj == 0 ? 1 - tj : tj);
                int idx = (li + di) * w + (lj + dj);
                temp += wgt * block[idx];
                precip += wgt * block[plane + idx];
                elev += wgt * block[2 * plane + idx];
            }
        }
        temp += LaplacianUtils.FALLBACK_LAPSE_BETA * (Math.max(0f, elevationMetres) - Math.max(0f, elev));
        return new ClimateSample(temp, Math.max(0f, precip));
    }

    /**
     * Coarse terrain elevation at a block in model metres (the coarse map the climate comes from, one cell
     * per 256 native pixels, bilinearly interpolated), or NaN when unavailable. For scouting large areas
     * cheaply ("is this land? how high?"); it smooths away everything below a few kilometres.
     */
    public static float coarseElevationAt(int blockX, int blockZ) {
        climateAt(blockX, blockZ, 0); // validates the seed/scale cache
        int scale = WorldScaleManager.clampScale(WorldScaleManager.getCurrentScale());
        float cellBlocks = 256f * scale;
        float fi = blockZ / cellBlocks - 0.5f, fj = blockX / cellBlocks - 0.5f;
        int i0 = (int) Math.floor(fi), j0 = (int) Math.floor(fj);
        float ti = fi - i0, tj = fj - j0;
        int bi = Math.floorDiv(i0, CELLS), bj = Math.floorDiv(j0, CELLS);
        float[] block = climateBlock(bi, bj);
        if (block == null) return Float.NaN;
        int li = i0 - bi * CELLS, lj = j0 - bj * CELLS, w = CELLS + 1, plane = w * w;
        float elev = 0;
        for (int di = 0; di <= 1; di++) for (int dj = 0; dj <= 1; dj++) {
            float wgt = (di == 0 ? 1 - ti : ti) * (dj == 0 ? 1 - tj : tj);
            elev += wgt * block[2 * plane + (li + di) * w + (lj + dj)];
        }
        return elev;
    }

    /** [temp | precip | elev] planes of (CELLS+1)^2 coarse cells starting at (bi*CELLS, bj*CELLS). */
    private static float[] climateBlock(int bi, int bj) {
        long key = ((long) bi << 32) ^ (bj & 0xffffffffL);
        float[] block = CLIMATE_BLOCKS.get(key);
        if (block != null) return block;
        int w = CELLS + 1, plane = w * w;
        int ci0 = bi * CELLS, cj0 = bj * CELLS;
        try {
            FloatTensor t = LocalTerrainProvider.getPipelineCoarse(ci0, cj0, ci0 + w, cj0 + w);
            block = new float[3 * plane];
            for (int idx = 0; idx < plane; idx++) {
                float wt = t.data[6 * plane + idx];
                if (wt <= 1e-8f) continue;
                float e = t.data[idx] / wt;
                block[idx] = t.data[2 * plane + idx] / wt;
                block[plane + idx] = t.data[4 * plane + idx] / wt;
                block[2 * plane + idx] = Math.signum(e) * e * e;
            }
        } catch (Exception e) {
            LOG.warn("climateAt: coarse climate unavailable ({})", e.toString());
            return null;
        }
        float[] previous = CLIMATE_BLOCKS.putIfAbsent(key, block);
        return previous != null ? previous : block;
    }
}
