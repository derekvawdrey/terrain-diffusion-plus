package com.github.xandergos.terraindiffusionmc.pipeline;

import com.github.xandergos.terraindiffusionmc.biome.BiomeRuleEngine;
import com.github.xandergos.terraindiffusionmc.biome.TerrainBiomeCondition;
import com.github.xandergos.terraindiffusionmc.biome.TerrainBiomeNoiseSample;
import com.github.xandergos.terraindiffusionmc.biome.TerrainBiomeRegistry;
import com.github.xandergos.terraindiffusionmc.biome.TerrainClimateSample;
import com.github.xandergos.terraindiffusionmc.config.TerrainDiffusionConfig;
import com.github.xandergos.terraindiffusionmc.hydrology.HydrologyParallel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Climate-based biome classifier.
 *
 * <p>The returned values are internal biome settlement indexes. They are not
 * Minecraft registry IDs. Version-specific code resolves each index to
 * the matching biome key via the registry.</p>
 *
 * <p>Biome selection is data-driven: rules are defined in {@code biome_catalog.json}
 * and evaluated by {@link BiomeRuleEngine}. The hardcoded decision tree has been
 * replaced with rule-based evaluation.</p>
 */
public final class BiomeClassifier {

    private static final Logger LOG = LoggerFactory.getLogger(BiomeClassifier.class);

    private static final int DETAIL_SHORELINE_PADDING = 24;

    private static final TerrainBiomeRegistry REGISTRY = TerrainBiomeRegistry.instance();
    private static final BiomeRuleEngine ENGINE = new BiomeRuleEngine(REGISTRY);

    /**
     * Pixels per zone that no rule claimed, not even the bare-slope pass, and so got the catalog
     * default (plains). Diagnostics for the benchmarks: any count here is a hole in the rules.
     */
    public static String describeRuleFallbacks() {
        StringBuilder out = new StringBuilder();
        for (String name : new String[]{"ocean", "beach", "mountain", "lowland"}) {
            int id = ENGINE.zoneId(name);
            if (id < 0 || id >= FALLBACKS.length) continue;
            long count = FALLBACKS[id].sum();
            if (count > 0) out.append(name).append('=').append(count).append(' ');
        }
        return out.length() == 0 ? "none" : out.toString().trim();
    }

    /**
     * The two registry predicates the smoothing passes ask about, flattened to arrays.
     *
     * <p>Each smoothing pass asks {@code isHardBoundary}/{@code isBlendableLandBiome} once per
     * cell and again for all nine (or twenty-five) cells of every window it counts, which on a
     * 2048x2048 tile is tens of millions of calls into a map lookup that boxes the index. The
     * answers are fixed for a given catalog, so they belong in a table. Same answers, same order,
     * same result -- only the lookup changes.</p>
     */
    private static final int BIOME_INDEX_BOUND = REGISTRY.indexUpperBound();
    private static final boolean[] HARD_BOUNDARY = new boolean[BIOME_INDEX_BOUND];
    private static final boolean[] BLENDABLE_LAND = new boolean[BIOME_INDEX_BOUND];
    static {
        for (int index = 0; index < BIOME_INDEX_BOUND; index++) {
            HARD_BOUNDARY[index] = REGISTRY.isHardBoundary((short) index);
            BLENDABLE_LAND[index] = REGISTRY.isBlendableLandBiome((short) index);
        }
    }

    // Fixed-seed noise instances (matching Python's module-level _TEMP_NOISE etc.)
    private static final FastNoiseLite TEMP_NOISE, TEMP_NOISE_FINE;
    private static final FastNoiseLite PRECIP_NOISE;
    private static final FastNoiseLite SNOW_NOISE, SNOW_NOISE_FINE;
    private static final FastNoiseLite BIOME_VARIANT_NOISE, CHERRY_GROVE_NOISE, PALE_GARDEN_NOISE;
    private static final FastNoiseLite FOREST_CLEARING_NOISE, FLOWER_PATCH_NOISE;
    private static final FastNoiseLite REGION_NOISE;
    private static final FastNoiseLite REGION_WARP_X, REGION_WARP_Z;

    /**
     * Domain-warp displacement amplitude for {@link #sampleRegionNoise}, in blocks. Sized against
     * the 5000-block region wavelength: enough to crinkle province borders into coastline-like
     * shapes, small enough that provinces keep their overall position and ~1/3 area shares.
     */
    private static final float REGION_WARP_AMPLITUDE = 650f;

    static {
        TEMP_NOISE = makeFnl(12345, 1f/500f, 3, 2f, 0.5f);
        TEMP_NOISE_FINE = makeFnl(54321, 1f/128f, 2, 2f, 0.5f);
        PRECIP_NOISE = makeFnl(12345, 1f/500f, 5, 2f, 0.5f);
        SNOW_NOISE = makeFnl(12345, 1f/500f, 3, 2f, 0.5f);
        SNOW_NOISE_FINE = makeFnl(54321, 1f/128f, 2, 2f, 0.5f);
        BIOME_VARIANT_NOISE = makeFnl(24680, 1f/650f, 3, 2f, 0.55f);

        CHERRY_GROVE_NOISE = makeFnl(97531, 1f/320f, 3, 2f, 0.55f);
        PALE_GARDEN_NOISE = makeFnl(86420, 1f/280f, 3, 2f, 0.55f);

        FOREST_CLEARING_NOISE = makeFnl(112233, 1f/260f, 3, 2f, 0.54f);
        FLOWER_PATCH_NOISE = makeFnl(445566, 1f/220f, 3, 2f, 0.54f);

        // Large-wavelength (~5000 block) noise for gating rare/region-specific biomes
        // and river density. Low octave count keeps it cheap and smooth across tile
        // boundaries so region membership doesn't jitter at generation-tile seams.
        REGION_NOISE = makeFnl(778899, 1f/5000f, 2, 2f, 0.5f);

        // Domain-warp fields for the region noise. A 2-octave field's tercile contours are so
        // smooth they render as concentric circular arcs around its extrema at map scale; warping
        // the sampling coordinate wrinkles those borders organically at 1500/750/375-block scales
        // WITHOUT changing the field's value distribution -- so the province tercile thresholds
        // fitted by the biome lab (and the lab's distributional regionNoise model) stay valid.
        REGION_WARP_X = makeFnl(881122, 1f/1500f, 3, 2f, 0.5f);
        REGION_WARP_Z = makeFnl(993344, 1f/1500f, 3, 2f, 0.5f);
    }

    /**
     * Large-wavelength region noise sampled by world coordinate -- the single implementation of
     * the region field, domain warp included. Every consumer (the classify loop, hydrology's
     * river-density gating, the warm-region lapse clamp, the explorer's spawn overlay) must go
     * through here or province membership would disagree between systems.
     */
    public static float sampleRegionNoise(float worldX, float worldZ) {
        float wx = worldX + REGION_WARP_AMPLITUDE * REGION_WARP_X.GetNoise(worldX, worldZ);
        float wz = worldZ + REGION_WARP_AMPLITUDE * REGION_WARP_Z.GetNoise(worldX, worldZ);
        return REGION_NOISE.GetNoise(wx, wz);
    }

    /** Extra elevation/climate pixels used by Explorer detail biome rendering. */
    public static int detailShorelinePadding() {
        return DETAIL_SHORELINE_PADDING;
    }

    private static FastNoiseLite makeFnl(int seed, float freq, int oct, float lac, float gain) {
        FastNoiseLite fnl = new FastNoiseLite(seed);
        fnl.SetNoiseType(FastNoiseLite.NoiseType.Perlin);
        fnl.SetFrequency(freq);
        fnl.SetFractalType(FastNoiseLite.FractalType.FBm);
        fnl.SetFractalOctaves(oct);
        fnl.SetFractalLacunarity(lac);
        fnl.SetFractalGain(gain);
        return fnl;
    }

    /**
     * Classify biomes for a grid of pixels.
     *
     * @param elev       elevation in meters, (H, W) row-major
     * @param climate    climate data (5, H, W) row-major or null
     * @param i0         top-left row in world space (for noise sampling)
     * @param j0         top-left col in world space
     * @param elevPadded elevation with a border of {@code b >= 1} pixels on every side,
     *                   (H+2b, W+2b) row-major; {@code b = }{@link #SLOPE_INPUT_BORDER} lets the
     *                   landform slope see real neighbouring terrain, so it agrees across tile
     *                   seams (a thinner border clamps at the edge)
     * @param H          height
     * @param W          width
     * @param pixelSizeM physical size of one pixel in meters
     * @return short array (H, W) with TerrainBiomeCatalog indexes
     */
    public static short[] classify(float[] elev, float[] climate, int i0, int j0,
                                    float[] elevPadded, int H, int W, float pixelSizeM) {
        return classify(elev, climate, i0, j0, elevPadded, H, W, pixelSizeM, null);
    }

    /**
     * As {@link #classify(float[], float[], int, int, float[], int, int, float)}, with the windward/lee
     * {@code exposure} of every pixel ({@link ExposureField#exposurePlane}); null means 0 everywhere.
     */
    public static short[] classify(float[] elev, float[] climate, int i0, int j0,
                                    float[] elevPadded, int H, int W, float pixelSizeM,
                                    float[] exposure) {
        long tStart = System.nanoTime();
        short[] out = new short[H * W];
        short defaultBiome = REGISTRY.defaultBiomeIndex();
        HydrologyParallel.forEachIndex(0, H * W, index -> out[index] = defaultBiome);

        if (climate == null || climate.length < 4 * H * W) {
            return out;
        }

        float[][] slopes = landformAndRawSlope(elevPadded, H, W, pixelSizeM);
        float[] slopeRatio = slopes[0];
        float[] rawSlope = slopes[1];
        boolean orographic = TerrainDiffusionConfig.orographicRainEnabled();
        long tSlope = System.nanoTime();

        // Zone names resolve to rule-array indexes once per region instead of once per pixel.
        // Resolved here rather than at class-init because the compiled rule set depends on which
        // optional biome mods turned out to be installed.
        ZoneIds zones = new ZoneIds(ENGINE);
        HydrologyParallel.forEachRow(0, H, W, r -> {
            // One scratch per row task: the rule engine reads a pixel's variables from it, and it
            // must not be shared between worker threads.
            BiomeRuleEngine.Scratch scratch = new BiomeRuleEngine.Scratch();
            for (int c = 0; c < W; c++) {
                int idx = r * W + c;
                // Noise is sampled here rather than into ten full-region arrays first: the values
                // are consumed immediately by this pixel's rules, so keeping them in registers
                // avoids writing and re-reading tens of megabytes per tile.
                float nx = j0 + c, ny = i0 + r;
                float tnc = TEMP_NOISE.GetNoise(nx, ny);
                float tnf = TEMP_NOISE_FINE.GetNoise(nx, ny);
                float tempNoise = 0.4f * tnc + 0.2f * tnf;
                float precipNoiseFactor = 1.0f + 0.2f * PRECIP_NOISE.GetNoise(nx, ny);
                // SNOW_NOISE/SNOW_NOISE_FINE are constructed with the same seed and parameters as
                // the temperature pair, so they are the same field: reuse the samples instead of
                // evaluating five more octaves for identical values.
                float snowNoise = 3.0f * tnc + 2.0f * tnf;

                float variantNoise = BIOME_VARIANT_NOISE.GetNoise(nx, ny);
                // REGION_NOISE costs three noise fields (two warp octaves plus the region field)
                // but only a handful of rules read it, so it joins the other rare fields on the
                // engine's deferred sampler and is evaluated only for the pixels that ask.
                float regionNoise = Float.NaN;

                // Beaches are a block-scale shoreline property, so they keep the raw slope.
                boolean coastline = isCoastlineCandidate(elev, H, W, r, c, elev[idx], rawSlope[idx]);
                out[idx] = classifyPixel(elev[idx], climate, H, W, idx, tempNoise,
                        precipNoiseFactor, snowNoise, variantNoise, regionNoise,
                        slopeRatio[idx], exposure != null ? exposure[idx] : 0f, orographic, coastline,
                        nx, ny, scratch, zones);
            }
        });
        long tRules = System.nanoTime();
        smoothIsolatedTransitions(out, H, W);
        smoothOrganicTransitions(out, H, W);
        long tSmooth = System.nanoTime();
        LOG.debug("BiomeClassifier.classify {}x{} phases (ms): slope={} noiseAndRules={} smoothing={} total={}",
                H, W, millis(tStart, tSlope), millis(tSlope, tRules),
                millis(tRules, tSmooth), millis(tStart, tSmooth));
        return out;
    }

    private static long millis(long fromNanos, long toNanos) {
        return (toNanos - fromNanos) / 1_000_000L;
    }

    private static void smoothIsolatedTransitions(short[] biomes, int H, int W) {
        short[] src = biomes.clone();
        HydrologyParallel.forEachRow(1, H - 1, W, r -> {
            int[] counts = new int[BIOME_INDEX_BOUND];
            short[] touched = new short[9];
            for (int c = 1; c < W - 1; c++) {
                int idx = r * W + c;
                short current = src[idx];
                if (HARD_BOUNDARY[current]) continue;
                // Inside a biome nothing can change: all nine cells count as `current`, which is
                // neither isolated nor outvoted. Most of a tile is interior, so testing for that
                // first skips the counting entirely.
                if (isUniform3x3(src, W, idx, current)) continue;

                int touchedCount = collectBiomeCounts(
                        src, W, r, c, 1, false, counts, touched);
                int same = counts[current];
                short best = current;
                int bestCount = 0;
                for (int candidateIndex = 0; candidateIndex < touchedCount; candidateIndex++) {
                    short candidate = touched[candidateIndex];
                    int count = counts[candidate];
                    if (count > bestCount) {
                        bestCount = count;
                        best = candidate;
                    }
                }

                if (same <= 2 && best != current && bestCount >= 5) {
                    biomes[idx] = best;
                }
                clearBiomeCounts(counts, touched, touchedCount);
            }
        });
    }

    private static void smoothOrganicTransitions(short[] biomes, int H, int W) {
        short[] src = biomes.clone();

        // 3x3 local majority. This rounds off jagged edges and creates
        // less blocky transitions without touching coast/ocean/peak boundaries.
        short[] localSource = src;
        HydrologyParallel.forEachRow(1, H - 1, W, r -> {
            int[] counts = new int[BIOME_INDEX_BOUND];
            short[] touched = new short[9];
            for (int c = 1; c < W - 1; c++) {
                int idx = r * W + c;
                short current = localSource[idx];
                if (!BLENDABLE_LAND[current]) continue;
                if (isUniform3x3(localSource, W, idx, current)) continue;

                int touchedCount = collectBiomeCounts(
                        localSource, W, r, c, 1, true, counts, touched);
                short best = current;
                int bestCount = 0;
                int currentCount = counts[current];
                for (int candidateIndex = 0; candidateIndex < touchedCount; candidateIndex++) {
                    short candidate = touched[candidateIndex];
                    int count = counts[candidate];
                    if (count > bestCount) {
                        bestCount = count;
                        best = candidate;
                    }
                }

                if (best != current && bestCount >= 6 && currentCount <= 3) {
                    biomes[idx] = best;
                }
                clearBiomeCounts(counts, touched, touchedCount);
            }
        });

        src = biomes.clone();
        short[] broadSource = src;
        HydrologyParallel.forEachRow(2, H - 2, W, r -> {
            int[] counts = new int[BIOME_INDEX_BOUND];
            short[] touched = new short[25];
            for (int c = 2; c < W - 2; c++) {
                int idx = r * W + c;
                short current = broadSource[idx];
                if (!BLENDABLE_LAND[current]) continue;
                // Same reasoning as the 3x3 passes: a cell whose whole 5x5 window is one biome
                // cannot be outvoted by it, so counting twenty-five cells only to reach
                // best == current is wasted. Most of a tile is interior.
                if (isUniform5x5(broadSource, W, idx, current)) continue;

                int touchedCount = collectBiomeCounts(
                        broadSource, W, r, c, 2, true, counts, touched);
                short best = current;
                int bestCount = 0;
                int currentCount = counts[current];
                for (int candidateIndex = 0; candidateIndex < touchedCount; candidateIndex++) {
                    short candidate = touched[candidateIndex];
                    int count = counts[candidate];
                    if (count > bestCount) {
                        bestCount = count;
                        best = candidate;
                    }
                }

                if (best != current && bestCount >= 15 && currentCount <= 7) {
                    biomes[idx] = best;
                }
                clearBiomeCounts(counts, touched, touchedCount);
            }
        });
    }

    /** Whether every cell of the 3x3 around {@code idx} already holds {@code value}. */
    private static boolean isUniform3x3(short[] source, int width, int idx, short value) {
        int above = idx - width;
        int below = idx + width;
        return source[above - 1] == value && source[above] == value && source[above + 1] == value
                && source[idx - 1] == value && source[idx + 1] == value
                && source[below - 1] == value && source[below] == value && source[below + 1] == value;
    }

    /** Whether every cell of the 5x5 around {@code idx} already holds {@code value}. */
    private static boolean isUniform5x5(short[] source, int width, int idx, short value) {
        for (int dr = -2; dr <= 2; dr++) {
            int row = idx + dr * width;
            for (int dc = -2; dc <= 2; dc++) {
                if (source[row + dc] != value) return false;
            }
        }
        return true;
    }

    private static int collectBiomeCounts(short[] source, int width, int row, int col, int radius,
                                          boolean blendableOnly, int[] counts, short[] touched) {
        int touchedCount = 0;
        for (int dr = -radius; dr <= radius; dr++) {
            for (int dc = -radius; dc <= radius; dc++) {
                short candidate = source[(row + dr) * width + col + dc];
                if (blendableOnly ? !BLENDABLE_LAND[candidate] : HARD_BOUNDARY[candidate]) {
                    continue;
                }
                if (counts[candidate]++ == 0) touched[touchedCount++] = candidate;
            }
        }
        return touchedCount;
    }

    private static void clearBiomeCounts(int[] counts, short[] touched, int touchedCount) {
        for (int index = 0; index < touchedCount; index++) counts[touched[index]] = 0;
    }

    /** Noise fields only a handful of rare rules gate on; sampled when one of them asks. */
    private static final TerrainBiomeCondition.Variable[] RARE_NOISE_FIELDS = {
            TerrainBiomeCondition.Variable.CHERRY_NOISE,
            TerrainBiomeCondition.Variable.PALE_NOISE,
            TerrainBiomeCondition.Variable.CLEARING_NOISE,
            TerrainBiomeCondition.Variable.FLOWER_NOISE,
            TerrainBiomeCondition.Variable.REGION_NOISE,
    };

    private static final BiomeRuleEngine.NoiseSampler RARE_NOISE_SAMPLER = (variable, x, z) ->
            switch (variable) {
                case CHERRY_NOISE -> CHERRY_GROVE_NOISE.GetNoise(x, z);
                case PALE_NOISE -> PALE_GARDEN_NOISE.GetNoise(x, z);
                case CLEARING_NOISE -> FOREST_CLEARING_NOISE.GetNoise(x, z);
                case FLOWER_NOISE -> FLOWER_PATCH_NOISE.GetNoise(x, z);
                case REGION_NOISE -> sampleRegionNoise(x, z);
                default -> Float.NaN;
            };



    private static short classifyPixel(float elevation, float[] climate, int H, int W, int idx,
                                        float tempNoise, float precipNoiseFactor, float snowNoise,
                                        float variantNoise, float regionNoise,
                                        float slope, float exposure, boolean orographic, boolean coastline,
                                        float worldX, float worldZ,
                                        BiomeRuleEngine.Scratch scratch, ZoneIds zones) {
        float temp = climate[idx] + tempNoise;
        float tSeason = climate[H * W + idx];
        float precip = Math.max(0f, climate[2 * H * W + idx]) * precipNoiseFactor;
        // Orographic rain for the biome rules only: hydrology already ran on the model's precipitation.
        // Rock is decided on the wetter of the two, so a lee face can lose trees but never turns to rock.
        float rockPrecip = precip;
        if (orographic) {
            precip = ExposureField.orographicPrecip(precip, exposure, Math.max(0f, elevation));
            rockPrecip = Math.max(rockPrecip, precip);
        }
        float pCV = climate[3 * H * W + idx];

        TerrainClimateSample sample = deriveSample(elevation, temp, tSeason, precip, pCV,
                snowNoise, variantNoise, slope, exposure, rockPrecip);
        scratch.setClimate(sample);
        scratch.setNoise(variantNoise, Float.NaN, Float.NaN, Float.NaN, Float.NaN,
                regionNoise);
        scratch.deferNoise(RARE_NOISE_SAMPLER, worldX, worldZ, RARE_NOISE_FIELDS);

        short defaultIndex = REGISTRY.defaultBiomeIndex();
        int zone = zones.of(sample, coastline);
        // NO_BIOME as the default lets a pixel the zone misses still be claimed by the bare-slope
        // pass (rock faces) before it falls back, so the fallback count below is exact.
        short biome = ENGINE.select(zone, scratch, NO_BIOME, worldX, worldZ);
        if (sample.bareSlope() && !sample.ocean() && !sample.mountain()) {
            biome = ENGINE.select(zones.bareSlope, scratch, biome, worldX, worldZ);
        }
        if (biome == NO_BIOME) {
            if (zone >= 0 && zone < FALLBACKS.length) FALLBACKS[zone].increment();
            return defaultIndex;
        }
        return biome;
    }

    private static final short NO_BIOME = -1;
    private static final java.util.concurrent.atomic.LongAdder[] FALLBACKS = newCounters(16);

    private static java.util.concurrent.atomic.LongAdder[] newCounters(int n) {
        java.util.concurrent.atomic.LongAdder[] counters = new java.util.concurrent.atomic.LongAdder[n];
        for (int i = 0; i < n; i++) counters[i] = new java.util.concurrent.atomic.LongAdder();
        return counters;
    }

    /**
     * The four dispatch zones plus {@code bareSlope}, resolved to rule-array indexes. Mirrors
     * {@link #zoneFor} exactly; that method stays the readable definition and is what cold callers
     * (the explorer overlay) use.
     */
    private static final class ZoneIds {
        final int ocean;
        final int beach;
        final int mountain;
        final int lowland;
        final int bareSlope;

        ZoneIds(BiomeRuleEngine engine) {
            ocean = engine.zoneId("ocean");
            beach = engine.zoneId("beach");
            mountain = engine.zoneId("mountain");
            lowland = engine.zoneId("lowland");
            bareSlope = engine.zoneId("bareSlope");
        }

        int of(TerrainClimateSample sample, boolean coastline) {
            if (sample.ocean()) return ocean;
            if (coastline && !sample.mountain()) return beach;
            if (sample.mountain()) return mountain;
            return lowland;
        }
    }

    /**
     * The pure derivation {@code classifyPixel} performs between raw climate values and the
     * {@link TerrainClimateSample} the rule engine sees: PET/moisture chain, tree buckets,
     * slope adjustments, snow test, zone flags. Extracted so {@link #probeCoarsePixel} can run
     * the identical logic on hypothetical (coarse-map) pixels.
     */
    private static TerrainClimateSample deriveSample(float elevation, float temp, float tSeason,
                                                      float precip, float pCV, float snowNoise,
                                                      float variantNoise, float slope, float exposure,
                                                      float rockPrecip) {
        float altM = Math.max(0f, elevation);

        float tStd = tSeason / 100f;
        float tEff = Math.max(0f, temp + 0.5f * tStd);
        float pet = Math.max(250f, 250f + 25f * tEff + 0.7f * tEff * tEff);
        float aridity = precip / Math.max(1f, pet);
        float seasonPenalty = 1f - 0.35f * clamp01(pCV / 100f);
        float treeMoisture = aridity * seasonPenalty;
        // The moisture that decides bare rock (threshold and the stays-vegetated test): the model's own
        // precipitation, or the orographic one where that is wetter (see classifyPixel).
        float rockMoisture = rockPrecip / Math.max(1f, pet) * seasonPenalty;

        float amplitude = tStd * 1.414f;
        float growingSeason;
        if (amplitude < 0.1f) {
            growingSeason = temp > 5f ? 365f : 0f;
        } else {
            float x = (5f - temp) / amplitude;
            if (x <= -1f) growingSeason = 365f;
            else if (x >= 1f) growingSeason = 0f;
            else growingSeason = 365f * (0.5f - (float) Math.asin(clamp(x, -1f, 1f)) / (float) Math.PI);
        }

        float gsFactor = clamp01((growingSeason - 60f) / (150f - 60f));
        float effTreeMoisture = treeMoisture * gsFactor;

        float moistureFactor = clamp01((rockMoisture - 0.35f) / 0.45f);
        float bareThreshold = 0.7f + (1.19f - 0.7f) * moistureFactor;

        boolean treesNone = effTreeMoisture < 0.2f;
        boolean tooArid = treeMoisture < 0.05f;
        boolean tooCold = growingSeason < 60f;
        boolean barren = tooArid || tooCold;
        boolean treesSparse = !treesNone && effTreeMoisture < 0.5f;
        boolean treesForest = !treesNone && effTreeMoisture >= 0.5f && effTreeMoisture < 0.8f;
        boolean treesDense = !treesNone && effTreeMoisture >= 0.8f && effTreeMoisture < 1.3f;
        boolean treesRainforest = !treesNone && effTreeMoisture >= 1.3f;

        boolean slopeMedium = slope >= 0.62f && slope < bareThreshold;
        boolean slopeBare = slope >= bareThreshold;
        if (slopeMedium) {
            if (treesForest || treesDense || treesRainforest) treesSparse = true;
            treesForest = false;
            treesDense = false;
            treesRainforest = false;
        }
        if (slopeBare) {
            // Slopes just past the bare threshold in moist/temperate climates often keep clinging
            // scrub or trees instead of going fully barren, so mountainsides aren't uniformly rock.
            // Gated by a noise field for spatially coherent patches (not pixel jitter) and capped
            // well short of true near-vertical terrain.
            //
            // Below the mountain zone the gate is variantNoise > 0.3 (about a tenth of such
            // slopes), as it always was. Inside it (2026-11-29, varied mountains: steep ranges
            // were half bare rock) most such slopes stay green, and fewer the steeper they are:
            // the snow-noise threshold climbs from MIN (nine in ten stay green) just past the bare
            // threshold to MAX (three in ten) at the end of the span, so the rock that is left
            // follows the steepest faces instead of sitting in round patches. The gate is the
            // snow field rather than variantNoise because the mountain catalog picks its rock
            // flavours (crag / jade cliffs high, gravel low, stony peaks between) from
            // variantNoise; a variantNoise gate would erase whole flavours instead of thinning
            // all of them alike.
            boolean staysVegetated;
            if (altM > 2500f) {
                float excess = (slope - bareThreshold) / MOUNTAIN_STAYS_VEGETATED_SPAN;
                staysVegetated = excess < 1f && rockMoisture > 0.15f
                        && snowNoise > MOUNTAIN_STAYS_VEGETATED_SNOW_NOISE_MIN
                                + (MOUNTAIN_STAYS_VEGETATED_SNOW_NOISE_MAX - MOUNTAIN_STAYS_VEGETATED_SNOW_NOISE_MIN) * excess;
            } else {
                staysVegetated = slope < bareThreshold + 0.35f && rockMoisture > 0.15f && variantNoise > 0.3f;
            }
            if (staysVegetated) {
                slopeBare = false;
                if (treesForest || treesDense || treesRainforest) treesSparse = true;
            } else {
                treesNone = true;
                treesSparse = false;
                treesForest = false;
                treesDense = false;
                treesRainforest = false;
            }
        }

        float treeCoverage;
        if (treesRainforest) treeCoverage = 1.00f;
        else if (treesDense) treeCoverage = 0.85f;
        else if (treesForest) treeCoverage = 0.62f;
        else if (treesSparse) treeCoverage = 0.35f;
        else treeCoverage = 0.00f;
        float sparsity = clamp01(1.0f - treeCoverage);

        float snowTemp = temp + snowNoise;
        boolean isSteep = slope > 0.78f;

        // Steep faces normally shed snow, but applying that unconditionally made snow and
        // steepness mutually exclusive -- which silently made the two biomes defined as *both*
        // (frozen_peaks and jagged_peaks, whose rules are `bareSlope && snowy`) essentially
        // unreachable, since bareSlope needs slope >= 0.7 and snow needed slope <= 0.78. High
        // alpine terrain holds snow on steep ground in reality, so the shedding rule now only
        // applies below the snow line.
        boolean shedsSnow = isSteep && altM <= 1500f;

        boolean hasSnow = (snowTemp < -2f || (altM > 800f && snowTemp < -0.5f))
                && precip > 150f && !shedsSnow;

        boolean isOcean = elevation < 0f;
        boolean mountains = altM > 2500f;
        boolean lowland = altM < 200f;

        // elevationM carries the SIGNED elevation, so ocean-zone rules can discriminate on real
        // seafloor depth (the deep_* ocean biomes gate on `elevationM < -250`). altM stays clamped
        // for the derived flags below, which are all land concepts. Land pixels are unaffected:
        // every non-ocean zone is only reached when elevation >= 0, where the two are identical.
        return new TerrainClimateSample(elevation, temp, tSeason, precip, pCV,
                treeMoisture, aridity, treeMoisture, treeCoverage, sparsity, slope, growingSeason,
                exposure, isOcean, hasSnow, slopeBare, mountains, lowland);
    }

    /** Mountain zone: a slope up to this far past the bare threshold may keep its vegetation (see deriveSample). */
    static final float MOUNTAIN_STAYS_VEGETATED_SPAN = 0.5f;
    /** Mountain zone: snow-noise threshold for keeping it just past the bare threshold (92 % of the field lies above)
     *  and at the end of the span (30 % lies above); linear in between. */
    static final float MOUNTAIN_STAYS_VEGETATED_SNOW_NOISE_MIN = -1.0f, MOUNTAIN_STAYS_VEGETATED_SNOW_NOISE_MAX = 0.4f;

    /** The zone {@code classifyPixel} dispatches this sample to (before the bareSlope pass). */
    public static String zoneFor(TerrainClimateSample sample, boolean coastline) {
        if (sample.ocean()) return "ocean";
        if (coastline && !sample.mountain()) return "beach";
        if (sample.mountain()) return "mountain";
        return "lowland";
    }

    private static short selectBiome(TerrainClimateSample sample, TerrainBiomeNoiseSample noiseValues,
                                      boolean coastline, float worldX, float worldZ) {
        short defaultIndex = REGISTRY.defaultBiomeIndex();
        short biome = ENGINE.select(zoneFor(sample, coastline), sample, noiseValues,
                defaultIndex, worldX, worldZ);

        if (sample.bareSlope() && !sample.ocean() && !sample.mountain()) {
            biome = ENGINE.select("bareSlope", sample, noiseValues, biome, worldX, worldZ);
        }

        return biome;
    }

    /** Result of {@link #probeCoarsePixel}: the winning biome plus everything the rule engine
     *  saw, so callers can also test individual biomes' rules against the same pixel. */
    public record CoarseProbe(short winner, TerrainClimateSample sample,
                               TerrainBiomeNoiseSample noise) {}

    /**
     * Classifies a hypothetical pixel described by coarse-map climate values, for the explorer's
     * exact-spawn overlay. Runs the identical derivation and rule-engine selection as
     * {@code classifyPixel}, sampling every fixed-seed noise field (temperature/precipitation
     * jitter, snow, the variant/cherry/pale/clearing/flower gates and the large-wavelength region
     * field) at the given world-block coordinate -- these fields are deterministic in world space,
     * so noise-gated rules (e.g. the region provinces) resolve to their true spatial answer
     * instead of being unknowable the way they are for interval-based candidate filters.
     *
     * <p>What it cannot reproduce from coarse data: the sub-cell elevation/temperature detail,
     * real slopes, and the coastline test ({@code coastline} is always false, so beach-zone rules
     * never match). Pass a representative {@code slope} for the microsite being asked about.</p>
     */
    public static CoarseProbe probeCoarsePixel(float elevation, float baseTemp, float tSeason,
                                                float basePrecip, float pCV, float slope,
                                                float blockX, float blockZ) {
        return probeCoarsePixel(elevation, baseTemp, tSeason, basePrecip, pCV, slope, 0f, blockX, blockZ);
    }

    /** As above, on the given windward/lee {@code exposure} (e.g. {@link ExposureField#coarseExposure}). */
    public static CoarseProbe probeCoarsePixel(float elevation, float baseTemp, float tSeason,
                                                float basePrecip, float pCV, float slope, float exposure,
                                                float blockX, float blockZ) {
        float tnc = TEMP_NOISE.GetNoise(blockX, blockZ);
        float tnf = TEMP_NOISE_FINE.GetNoise(blockX, blockZ);
        float temp = baseTemp + 0.4f * tnc + 0.2f * tnf;

        float precip = Math.max(0f, basePrecip) * (1.0f + 0.2f * PRECIP_NOISE.GetNoise(blockX, blockZ));
        float rockPrecip = precip;
        if (TerrainDiffusionConfig.orographicRainEnabled()) {
            precip = ExposureField.orographicPrecip(precip, exposure, Math.max(0f, elevation));
            rockPrecip = Math.max(rockPrecip, precip);
        }

        float snc = SNOW_NOISE.GetNoise(blockX, blockZ);
        float snf = SNOW_NOISE_FINE.GetNoise(blockX, blockZ);
        float snowNoise = 3.0f * snc + 2.0f * snf;

        float variantNoise = BIOME_VARIANT_NOISE.GetNoise(blockX, blockZ);
        TerrainClimateSample sample = deriveSample(elevation, temp, tSeason, precip, pCV,
                snowNoise, variantNoise, slope, exposure, rockPrecip);
        TerrainBiomeNoiseSample noise = new TerrainBiomeNoiseSample(
                variantNoise,
                CHERRY_GROVE_NOISE.GetNoise(blockX, blockZ),
                PALE_GARDEN_NOISE.GetNoise(blockX, blockZ),
                FOREST_CLEARING_NOISE.GetNoise(blockX, blockZ),
                FLOWER_PATCH_NOISE.GetNoise(blockX, blockZ),
                sampleRegionNoise(blockX, blockZ));

        short winner = selectBiome(sample, noise, false, blockX, blockZ);
        return new CoarseProbe(winner, sample, noise);
    }

    private static boolean isCoastlineCandidate(float[] elev, int H, int W, int r, int c,
                                                float elevation, float slope) {

        if (elevation < 0f || elevation > 18f || slope > 0.35f) return false;

        int waterCount = 0;
        int deepWaterCount = 0;
        int landCount = 0;
        int higherLandCount = 0;
        int radius = 5;
        for (int dr = -radius; dr <= radius; dr++) {
            int rr = r + dr;
            if (rr < 0 || rr >= H) continue;
            for (int dc = -radius; dc <= radius; dc++) {
                int cc = c + dc;
                if (cc < 0 || cc >= W) continue;
                if (dr == 0 && dc == 0) continue;
                float neighbour = elev[rr * W + cc];
                if (neighbour < 0f) {
                    waterCount++;
                    if (neighbour < -12f) deepWaterCount++;
                } else {
                    landCount++;
                    if (neighbour > 6f) higherLandCount++;
                }
            }
        }

        return waterCount >= 8 && landCount >= 8 && higherLandCount >= 3
                && (deepWaterCount >= 2 || waterCount >= 18);
    }

    /**
     * Radius, in pixels (blocks), of the box filter that turns per-block slope into landform
     * slope for the biome rules (applied {@link #SLOPE_SMOOTHING_PASSES} times).
     *
     * <p>Per-block slope is dominated by the elevation detail noise (up to ~85 m of dither on
     * steep ground at scale 2) and by the model's own fine relief, and several rules and the
     * tree-cover classes switch on slope thresholds (0.62 medium, ~0.7-1.2 bare). Fed raw, they
     * flipped back and forth block by block: on a real land tile 33.9% of quart cells bordered a
     * different biome, and most accent biomes existed only as single-quart confetti. Slope over
     * a ~20-block Gaussian-like window is the slope of the landform -- a mountainside, a cliff band -- which is
     * what those rules mean; measured edge share drops to ~16% with the same biome mix. Block
     * scale rock and snow detail still comes from the surface rules, which read real steepness.
     */
    static final int SLOPE_SMOOTHING_RADIUS = 6;
    /**
     * Box passes in the slope filter. Three passes approximate a Gaussian (sigma ~6.5 blocks, the
     * same width the single radius-10 box had). One box pass is not isotropic: it turns every
     * slope feature into a square plateau, and the thresholds on it traced rectangles and
     * parallelograms across the landscape (found by an independent map review).
     */
    static final int SLOPE_SMOOTHING_PASSES = 3;


    /** Elevation border {@link #classify} wants on each side: the Sobel ring plus the filter. */
    public static final int SLOPE_INPUT_BORDER = SLOPE_SMOOTHING_RADIUS * SLOPE_SMOOTHING_PASSES + 1;



    /**
     * Returns {landform slope, raw slope}, each (H, W). The raw slope is the 3x3 Sobel slope of
     * the central pixels; the landform slope is the box-filtered Sobel slope, filtered over as
     * much of the supplied border as exists (clamped beyond it).
     */
    static float[][] landformAndRawSlope(float[] elevPadded, int H, int W, float pixelSizeM) {
        int border = inferBorder(elevPadded.length, H, W);
        int ring = border - 1;                       // slope pixels available outside the core
        int SH = H + 2 * ring, SW = W + 2 * ring;
        float[] wide = computeSlopeRatio(elevPadded, SH, SW, pixelSizeM);
        float[] raw = new float[H * W];
        for (int r = 0; r < H; r++) System.arraycopy(wide, (r + ring) * SW + ring, raw, r * W, W);
        float[] blurred = wide;
        for (int pass = 0; pass < SLOPE_SMOOTHING_PASSES; pass++) {
            blurred = boxBlur(blurred, SH, SW, SLOPE_SMOOTHING_RADIUS);
        }
        float[] landform = new float[H * W];
        for (int r = 0; r < H; r++) System.arraycopy(blurred, (r + ring) * SW + ring, landform, r * W, W);

        return new float[][]{landform, raw};
    }

    /** The uniform border of a padded {@code (H+2b) x (W+2b)} array. */
    static int inferBorderOf(int paddedLength, int H, int W) {
        return inferBorder(paddedLength, H, W);
    }

    private static int inferBorder(int paddedLength, int H, int W) {
        for (int b = 1; b <= 512; b++) {
            long len = (long) (H + 2 * b) * (W + 2 * b);
            if (len == paddedLength) return b;
            if (len > paddedLength) break;
        }
        throw new IllegalArgumentException("padded elevation length " + paddedLength
                + " does not match a uniform border around " + H + "x" + W);
    }

    private static float[] computeSlopeRatio(float[] elevPadded, int H, int W, float pixelSizeM) {
        float[] slope = new float[H * W];
        int PW = W + 2;
        float[] sx = {-1,0,1, -2,0,2, -1,0,1};
        float[] sy = {-1,-2,-1, 0,0,0, 1,2,1};
        HydrologyParallel.forEachRow(0, H, W, r -> {
            for (int c = 0; c < W; c++) {
                float dx = 0, dy = 0;
                for (int kr = 0; kr < 3; kr++)
                    for (int kc = 0; kc < 3; kc++) {
                        float v = elevPadded[(r + kr) * PW + (c + kc)];
                        dx += v * sx[kr * 3 + kc];
                        dy += v * sy[kr * 3 + kc];
                    }
                dx /= 8f; dy /= 8f;
                slope[r * W + c] = (float) Math.sqrt(dx * dx + dy * dy) / pixelSizeM;
            }
        });
        return slope;
    }

    /**
     * Separable box filter with edge clamping, as running sums so the cost does not grow with the
     * radius. Accumulates in double and adds/removes in a fixed order, so it is deterministic.
     */
    static float[] boxBlur(float[] src, int H, int W, int radius) {
        float[] tmp = new float[H * W];
        float[] out = new float[H * W];
        double norm = 1.0 / (2 * radius + 1);
        HydrologyParallel.forEachRow(0, H, W, r -> {
            int base = r * W;
            double sum = 0.0;
            for (int k = -radius; k <= radius; k++) sum += src[base + Math.max(0, Math.min(W - 1, k))];
            for (int c = 0; c < W; c++) {
                tmp[base + c] = (float) (sum * norm);
                sum += src[base + Math.min(W - 1, c + radius + 1)] - src[base + Math.max(0, c - radius)];
            }
        });
        // Vertical pass in column strips so each task walks memory row by row.
        int strip = 64;
        int strips = (W + strip - 1) / strip;
        HydrologyParallel.forEachTask(strips, task -> {
            int c0 = task * strip, c1 = Math.min(W, c0 + strip);
            double[] sums = new double[c1 - c0];
            for (int k = -radius; k <= radius; k++) {
                int row = Math.max(0, Math.min(H - 1, k)) * W;
                for (int c = c0; c < c1; c++) sums[c - c0] += tmp[row + c];
            }
            for (int r = 0; r < H; r++) {
                int add = Math.min(H - 1, r + radius + 1) * W, sub = Math.max(0, r - radius) * W;
                for (int c = c0; c < c1; c++) {
                    out[r * W + c] = (float) (sums[c - c0] * norm);
                    sums[c - c0] += tmp[add + c] - tmp[sub + c];
                }
            }
        });
        return out;
    }

    private static float clamp01(float v) {
        return clamp(v, 0f, 1f);
    }

    private static float clamp(float v, float min, float max) {
        return Math.max(min, Math.min(max, v));
    }
}
