package com.github.xandergos.terraindiffusionmc.hydrology;

import com.github.xandergos.terraindiffusionmc.biome.TerrainBiomeRegistry;
import com.github.xandergos.terraindiffusionmc.biome.TerrainBiomeSettlement;
import com.github.xandergos.terraindiffusionmc.pipeline.BiomeClassifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Arrays;

/**
 * Deterministic drainage topology extracted from the generated DEM.
 *
 * <p>This class deliberately does not carve terrain. It computes drainage, downstream load,
 * a stable water level, and a smooth rasterised channel footprint. The footprint is produced
 * from cubic Hermite segments with deterministic low-frequency meandering. Detailed terrain
 * carving is handled by {@link DetailedRiverCarver}.</p>
 */
public final class FluvialRiverNetwork {
    private static final Logger LOG = LoggerFactory.getLogger(FluvialRiverNetwork.class);
    private static final float SEA_LEVEL_METERS = 0.0f;
    private static final float MIN_VISIBLE_FLOW = 0.18f;
    /** Channel geometry reference load: widths and load shares are measured against it. */
    private static final float RILL_FLOW = 0.16f;
    /**
     * Load (effective km2 of runoff) at which a channel becomes visible, before the regional and
     * precipitation gates. 0.16 drew a channel in
     * nearly every gully, with heads close to the ridgelines -- river biome covered ~17% of land and
     * coastal plains turned into combs of parallel channels (independent map review). Raising it keeps
     * every trunk and the larger tributaries and drops the headwater comb; a second review still
     * found a channel in most folds of the land at 0.48; 1.6 (the user's choice, roughly half the
     * channels of 0.8) keeps the larger rivers only.
     */
    private static final float VISIBLE_CHANNEL_FLOW = 1.6f;
    /** A visible river continues downstream while its load stays above this share of the threshold. */
    private static final float RIVER_SUSTAIN_FRACTION = 0.3f;
    private static final float LAKE_MIN_DEPTH_M = 0.75f;
    // A standing body that is small, shallow and not river-fed is a puddle, not a lake.
    private static final float LAKE_PUDDLE_AREA_M2 = 400_000.0f;
    /**
     * A basin no drawn river feeds stays dry below this mean annual precipitation: evaporation
     * wins in deserts, so closed basins there are playas, not lakes (deep unfed basins were the
     * only lakes in a < 250 mm test desert). River-fed lakes are unaffected, and the largest,
     * deepest basins are kept (see {@link #LAKE_ARID_KEEP_DEPTH_M}).
     */
    private static final float LAKE_ARID_PRECIP_MM = 400.0f;
    /**
     * Big, deep closed basins still hold water in dry country -- a salt lake or oasis now and
     * then (user: "a lake or two" in deserts). Depth and area both, so the scattered ponds stay
     * dry; ~1 km2 is about 65 x 65 blocks.
     */
    private static final float LAKE_ARID_KEEP_DEPTH_M = 30.0f;
    private static final float LAKE_ARID_KEEP_AREA_M2 = 1_000_000.0f;
    /** Below both of these a body is never drawn as standing water (about 20 x 20 blocks at scale 2). */
    private static final float LAKE_MIN_STANDING_DEPTH_M = 3.0f;
    private static final float LAKE_MIN_STANDING_AREA_M2 = 90_000.0f;
    private static final float LAKE_PUDDLE_DEPTH_M = 15.0f;
    private static final float LAKE_PUDDLE_FLOW_GATE = 0.5f;
    // Lake beds are bowls: the extra excavation below the natural fill depth ramps from nothing at
    // the shore to a share of the body's deepest point in its middle.
    private static final float LAKE_BOWL_DEPTH_FRACTION = 0.9f;
    private static final float LAKE_BOWL_MIN_BLOCKS = 2.0f;
    private static final float LAKE_BOWL_MAX_BLOCKS = 12.0f;
    private static final float LAKE_BOWL_RADIUS_FRACTION = 0.25f;
    private static final float LAKE_BOWL_MIN_RADIUS_PX = 4.0f;
    private static final float LAKE_BOWL_MAX_RADIUS_PX = 40.0f;
    private static final float MIN_CHANNEL_RADIUS_PX = 0.26f;
    private static final float MAX_CHANNEL_RADIUS_PX = 16.0f;
    private static final float MAX_CENTERLINE_DISPLACEMENT_PX = 0.48f;

    // --- Reach shaping (valley confinement, meanders, bank-held water) -------------------------
    // The reference surface for all of these is the smooth (pre-detail-noise) elevation when the
    // caller has one, so a channel's valley is measured against real relief, not the dither.
    /** A cross-valley scan stops where the ground has risen this much above the channel. */
    private static final float VALLEY_FLOOR_RISE_M = 18.0f;
    /** Farthest the cross-valley scan looks to either side, in metres (about 16 native pixels). */
    private static final float VALLEY_FLOOR_SCAN_M = 480.0f;
    /** A channel may take at most this share of its valley floor as width. */
    private static final float CONFINEMENT_FRACTION = 0.72f;
    /** Width lost to confinement comes back as depth, up to this factor. */
    private static final float MAX_CONFINEMENT_DEPTH_BOOST = 2.0f;
    /** Meander amplitude as a multiple of channel width, and its floor and ceiling. */
    private static final float MEANDER_AMPLITUDE_WIDTHS = 2.4f;
    private static final float MEANDER_MIN_AMPLITUDE_M = 78.0f;
    private static final float MEANDER_SPACE_FRACTION = 0.42f;
    /** Meander wavelength as a multiple of amplitude; the noise bands are blended to match it. */
    private static final float MEANDER_ASPECT = 4.4f;
    private static final float[] MEANDER_BAND_M = {240.0f, 720.0f, 2160.0f};
    private static final long[] MEANDER_BAND_SALT = {0x51DEL, 0x51DFL, 0x51E0L};
    /** A meander offset stops where the ground climbs this much above the channel cell. */
    private static final float MEANDER_CLIMB_M = 3.0f;
    /** Flow direction for the perpendicular is taken this far downstream, in metres. */
    private static final float TANGENT_REACH_M = 240.0f;
    /** The water surface sits at this quantile of the cross-section, minus freeboard. */
    private static final float BANK_HOLD_QUANTILE = 0.15f;
    private static final float BANK_HOLD_SPAN_RADII = 1.25f;
    private static final float FREEBOARD_MIN_BLOCKS = 0.5f;
    private static final float FREEBOARD_DEPTH_FRACTION = 0.35f;
    /** Passes of the 0.5 self / 0.25 down / 0.25 mean-up relaxation of the water surface. */
    private static final int LEVEL_SMOOTHING_PASSES = 6;
    /** The valley influence mask reaches this many channel radii from the centreline. */
    private static final float VALLEY_INFLUENCE_RADII = 2.5f;
    private static final float EPS = 1e-5f;
    private static final float CHANNEL_SAMPLE_STEP_PX = 0.20f;
    private static final int RIVER_BIOME_DILATION_BLOCKS = 2;
    /**
     * Land biomes whose rivers stay liquid below 0 C. Volcanic districts sit on high belt-core
     * peaks that are below freezing, and a frozen river across volcanic rock reads as a bug.
     */
    private static final java.util.Set<String> NEVER_FROZEN_RIVER_BIOMES =
            java.util.Set.of("biomesoplenty:volcano", "biomesoplenty:volcanic_plains");
    private static final int CHANNEL_LOCK_COUNT = 4096;
    private static final int[] DR = {-1,-1,-1, 0,0, 1,1,1};
    private static final int[] DC = {-1, 0, 1,-1,1,-1,0,1};
    private static final float[] DISTANCE_PIXELS = {
            1.41421356f, 1.0f, 1.41421356f, 1.0f,
            1.0f, 1.41421356f, 1.0f, 1.41421356f
    };

    private FluvialRiverNetwork() {}

    /**
     * Upstream river load that enters this analysis window across its boundary.
     *
     * <p>Each entry adds a coarse-resolution accumulation (effective runoff area in km²,
     * the same units as the accumulated cell loads) to the given window cell, before the
     * downstream propagation of {@link #build} accumulates it through the window. Indices
     * are flat cell offsets within the window (row-major, {@code row * width + col}).</p>
     */
    public record BoundaryInflow(int[] cellIndices, float[] flows) {
        public BoundaryInflow {
            if (cellIndices.length != flows.length) {
                throw new IllegalArgumentException("BoundaryInflow arrays must have equal length");
            }
        }
    }

    /**
     * Supplies the upstream load entering the window, once its drainage is known.
     *
     * <p>Resolved after the flood rather than before it because where the load may be placed
     * depends on the flood's own routing: the window border is the flood's outlet, so cells
     * beside it drain straight back out, and load put there leaves without ever reaching the
     * tile. Only {@code downstream} says which cells carry water inward.</p>
     */
    @FunctionalInterface
    public interface BoundaryInflowResolver {
        /** @param downstream flood-resolved D8 links over the window; -1 at an outlet */
        BoundaryInflow resolve(int[] downstream);
    }

    public static int analysisPaddingPixels(float pixelSizeM) {
        float meters = Math.max(768.0f, pixelSizeM * 10.0f);
        int pad = (int) Math.ceil(meters / Math.max(1.0f, pixelSizeM));
        return Math.max(48, Math.min(192, pad));
    }

    public static RiverTopology build(long seed, int i0, int j0, float[] elevation, float[] climate,
                                      int height, int width, float pixelSizeM,
                                      boolean blockSourcesBelowElevation, float minimumSourceElevationM) {
        return build(seed, i0, j0, elevation, climate, height, width, pixelSizeM,
                blockSourcesBelowElevation, minimumSourceElevationM, null);
    }

    /**
     * Builds the river topology, additionally injecting upstream loads that enter the analysis
     * window across its boundary. {@code boundaryInflowResolver} may be null, in which case
     * behaviour is identical to the single-window build.
     */
    public static RiverTopology build(long seed, int i0, int j0, float[] elevation, float[] climate,
                                      int height, int width, float pixelSizeM,
                                      boolean blockSourcesBelowElevation, float minimumSourceElevationM,
                                      BoundaryInflowResolver boundaryInflowResolver) {
        return build(seed, i0, j0, elevation, climate, height, width, pixelSizeM,
                blockSourcesBelowElevation, minimumSourceElevationM, boundaryInflowResolver, null);
    }

    /**
     * As above, with the smooth elevation the detail noise was added to. Valley widths, meander
     * limits and bank heights are measured against it, so a channel's shape follows the real
     * relief rather than the dither; null falls back to {@code elevation}.
     */
    public static RiverTopology build(long seed, int i0, int j0, float[] elevation, float[] climate,
                                      int height, int width, float pixelSizeM,
                                      boolean blockSourcesBelowElevation, float minimumSourceElevationM,
                                      BoundaryInflowResolver boundaryInflowResolver, float[] smoothElevation) {
        return build(seed, i0, j0, elevation, climate, height, width, pixelSizeM, blockSourcesBelowElevation,
                minimumSourceElevationM, boundaryInflowResolver, smoothElevation, -1);
    }

    /**
     * As above, for a window that is one canonical hydrology tile's core plus {@code tileHalo}
     * on every side (square cores of {@code width - 2 * tileHalo}). With it, standing water is
     * kept only where every tile that shows it computes it identically; see
     * {@link #seamSafeLakes}. A negative halo disables that rule.
     */
    public static RiverTopology build(long seed, int i0, int j0, float[] elevation, float[] climate,
                                      int height, int width, float pixelSizeM,
                                      boolean blockSourcesBelowElevation, float minimumSourceElevationM,
                                      BoundaryInflowResolver boundaryInflowResolver, float[] smoothElevation,
                                      int tileHalo) {
        int n = Math.multiplyExact(height, width);
        if (elevation.length != n) {
            throw new IllegalArgumentException("elevation length does not match grid shape");
        }
        if (height <= 2 || width <= 2) {
            return RiverTopology.empty(height, width);
        }

        long t0 = System.nanoTime();
        // Strip-parallel flood with exact per-strip dendrogram pass-through (see the
        // runPriorityFloodParallel javadoc). Filled values match the sequential reference
        // exactly; drainage tie-breaking in flat lake surfaces may differ (valid either way),
        // and is machine-independent because the strip count is fixed, not CPU-derived.
        // Validated against runPriorityFloodSequential by HydrologyFloodValidation.
        PriorityFlood flood = runDrainage(elevation, height, width);
        long t1 = System.nanoTime();
        BoundaryInflow boundaryInflow = boundaryInflowResolver == null ? null
                : boundaryInflowResolver.resolve(flood.downstream);
        float[] accumulation = accumulateRunoff(elevation, climate, flood.downstream, flood.order,
                flood.orderSize, height, width, pixelSizeM, boundaryInflow);
        long t2 = System.nanoTime();
        boolean[] visible = selectVisibleNetwork(elevation, climate, accumulation, flood.downstream, flood.order,
                flood.orderSize, height, width, i0, j0, blockSourcesBelowElevation, minimumSourceElevationM);
        WaterBodies bodies = groupWaterBodies(elevation, flood.filledSurface, accumulation,
                flood.downstream, flood.order, flood.orderSize);
        boolean[] seamSafe = seamSafeLakes(bodies, height, width, tileHalo);
        // A basin left dry by the seam rule must not be drawn as river either: its floor is the
        // flood's flat fill surface, and channels routed across a flat come out as straight,
        // parallel bands. Rivers end at its rim; the outflow carries on from the spill point.
        HydrologyParallel.forEachIndex(0, n, idx -> {
            int body = bodies.bodyOf[idx];
            if (body >= 0 && !seamSafe[body]) visible[idx] = false;
        });
        long t3 = System.nanoTime();

        float[] profile = new float[n];
        float[] load = new float[n];
        float[] lake = new float[n];
        float[] waterSurface = new float[n];
        Arrays.fill(waterSurface, Float.NaN);

        rasterizeLakes(elevation, climate, flood.filledSurface, bodies, seamSafe, visible,
                lake, load, waterSurface, height, width, pixelSizeM);
        long t4 = System.nanoTime();
        float[] valleyInfluence = new float[n];
        float[] depthBoost = new float[n];
        float[] valleyReference = smoothElevation != null && smoothElevation.length == n ? smoothElevation : elevation;
        rasterizeHermiteChannels(seed, i0, j0, elevation, valleyReference, flood, accumulation,
                visible, lake, profile, load, waterSurface, valleyInfluence, depthBoost, height, width, pixelSizeM);
        long t5 = System.nanoTime();

        LOG.info("FluvialRiverNetwork.build ({}, {}) n={} phases (ms): priorityFlood={} accumulateRunoff={} "
                        + "selectVisibleNetwork={} rasterizeLakes={} rasterizeChannels={} total={}",
                j0, i0, n, millis(t0, t1), millis(t1, t2), millis(t2, t3), millis(t3, t4), millis(t4, t5),
                millis(t0, t5));

        return new RiverTopology(profile, load, lake, waterSurface, valleyInfluence, depthBoost, height, width);
    }

    private static long millis(long fromNanos, long toNanos) {
        return (toNanos - fromNanos) / 1_000_000L;
    }

    public static void applyRiverBiomesFromWindow(short[] biomes, float[] climate, RiverTopology rivers,
                                                   int row0, int col0, int height, int width) {
        int n = Math.multiplyExact(height, width);
        if (biomes == null || biomes.length != n || rivers == null) return;
        if (row0 < 0 || col0 < 0 || row0 + height > rivers.height() || col0 + width > rivers.width()) {
            throw new IllegalArgumentException("River biome crop is outside the source window");
        }

        // Biomes are sampled on Minecraft's quart grid. Dilating the exact water footprint by two
        // blocks ensures narrow sources still select river/frozen_river at nearby quart samples.
        int margin = RIVER_BIOME_DILATION_BLOCKS;
        int maskHeight = height + margin * 2;
        int maskWidth = width + margin * 2;
        boolean[] influence = new boolean[Math.multiplyExact(maskHeight, maskWidth)];
        HydrologyParallel.forEachRow(0, maskHeight, maskWidth, r -> {
            int sourceRow = row0 + r - margin;
            if (sourceRow < 0 || sourceRow >= rivers.height()) return;
            for (int c = 0; c < maskWidth; c++) {
                int sourceCol = col0 + c - margin;
                if (sourceCol < 0 || sourceCol >= rivers.width()) continue;
                influence[r * maskWidth + c] = Float.isFinite(
                        rivers.waterSurface()[sourceRow * rivers.width() + sourceCol]);
            }
        });
        for (int pass = 0; pass < margin; pass++) {
            boolean[] source = influence.clone();
            HydrologyParallel.forEachRow(0, maskHeight, maskWidth, r -> {
                for (int c = 0; c < maskWidth; c++) {
                    int index = r * maskWidth + c;
                    if (source[index]) continue;
                    for (int k = 0; k < 8; k++) {
                        int nr = r + DR[k];
                        int nc = c + DC[k];
                        if (nr >= 0 && nr < maskHeight && nc >= 0 && nc < maskWidth
                                && source[nr * maskWidth + nc]) {
                            influence[index] = true;
                            break;
                        }
                    }
                }
            });
        }

        TerrainBiomeRegistry registry = TerrainBiomeRegistry.instance();
        boolean[] neverFreezes = new boolean[registry.indexUpperBound()];
        for (short i = 0; i < neverFreezes.length; i++) {
            neverFreezes[i] = NEVER_FROZEN_RIVER_BIOMES.contains(registry.keyForIndex(i));
        }
        HydrologyParallel.forEachRow(0, height, width, r -> {
            int targetOffset = r * width;
            int maskOffset = (r + margin) * maskWidth + margin;
            for (int c = 0; c < width; c++) {
                if (!influence[maskOffset + c]) continue;
                int targetIndex = targetOffset + c;
                short current = biomes[targetIndex];
                if (isOceanOrShore(current)) continue;
                float temp = climate != null && climate.length >= n ? climate[targetIndex] : 8.0f;
                boolean liquid = current >= 0 && current < neverFreezes.length && neverFreezes[current];
                biomes[targetIndex] = temp < 0.0f && !liquid ? registry.frozenRiverBiomeIndex() : registry.riverBiomeIndex();
            }
        });
    }

    public static byte encodeWaterMask(float channelProfile, float channelLoad, float lakeDepth) {
        float channel = clamp01(channelProfile) * (0.55f + 0.45f * clamp01(channelLoad));
        float lakeValue = clamp01(lakeDepth / 24.0f);
        float value = Math.max(channel, lakeValue);
        if (value <= 0.0f) return 0;
        return (byte) Math.max(1, Math.min(255, Math.round(value * 255.0f)));
    }

    /**
     * Floor on the region river-density multiplier. Rivers are never fully disabled by the
     * region gate (avoids a hard visible cutoff at the noise field's boundary); at this floor
     * the effective flow threshold is ~8x normal, so only the largest trunk rivers survive.
     */
    private static final float MIN_RIVER_DENSITY = 0.12f;

    /**
     * Large-wavelength multiplier (0..1) on how easily a cell qualifies as a river, sampled
     * from the same region-noise field {@link BiomeClassifier} uses to gate rare biomes. Low
     * values raise the effective {@link #RILL_FLOW} threshold, thinning rivers out smoothly
     * across whole regions instead of per-cell.
     */
    private static float riverDensity(float worldX, float worldZ) {
        float normalized = clamp01((BiomeClassifier.sampleRegionNoise(worldX, worldZ) + 1f) * 0.5f);
        float smooth = normalized * normalized * (3f - 2f * normalized);
        return MIN_RIVER_DENSITY + (1f - MIN_RIVER_DENSITY) * smooth;
    }

    /** Below this annual precipitation, rivers are gated down to {@link #PRECIP_DENSITY_FLOOR}. */
    private static final float PRECIP_LOW_MM = 700.0f;

    /** Above this annual precipitation, the precipitation gate no longer suppresses rivers. */
    private static final float PRECIP_HIGH_MM = 1200.0f;

    /** Density multiplier at 0mm precipitation: effective flow threshold is ~8x normal there. */
    private static final float PRECIP_DENSITY_FLOOR = 0.12f;

    /** Density multiplier right at {@link #PRECIP_LOW_MM}: effective flow threshold is ~2.5x normal there. */
    private static final float PRECIP_DENSITY_MID = 0.4f;

    /**
     * Above this, rivers are tapered again. Accumulation is runoff-weighted and runoff grows with
     * precipitation, so a 2,800 mm catchment reaches the visible-channel threshold at about a sixth
     * of a temperate catchment's area and rainforest was ~16-21% river (independent map review).
     */
    private static final float PRECIP_WET_TAPER_START_MM = 1800.0f;

    /** Precipitation at which the wet taper bottoms out. */
    private static final float PRECIP_WET_TAPER_END_MM = 3000.0f;

    /** Density multiplier at and above {@link #PRECIP_WET_TAPER_END_MM}: threshold ~2.2x normal. */
    private static final float PRECIP_WET_DENSITY = 0.45f;

    /**
     * Multiplier (0..1) on how easily a cell qualifies as a river, driven directly by local
     * annual precipitation. Rivers are heavily suppressed below {@link #PRECIP_LOW_MM}, mildly
     * suppressed between {@link #PRECIP_LOW_MM} and {@link #PRECIP_HIGH_MM}, unaffected up to
     * {@link #PRECIP_WET_TAPER_START_MM}, and tapered again in the wettest climates. This is deliberately separate from {@link #riverDensity}, which
     * only encodes large-scale regional variety unrelated to climate.
     */
    private static float precipitationDensity(float precipMm) {
        if (precipMm <= 0.0f) return PRECIP_DENSITY_FLOOR;
        if (precipMm < PRECIP_LOW_MM) {
            float smooth = smoothstep(clamp01(precipMm / PRECIP_LOW_MM));
            return PRECIP_DENSITY_FLOOR + (PRECIP_DENSITY_MID - PRECIP_DENSITY_FLOOR) * smooth;
        }
        if (precipMm < PRECIP_HIGH_MM) {
            float smooth = smoothstep(clamp01((precipMm - PRECIP_LOW_MM) / (PRECIP_HIGH_MM - PRECIP_LOW_MM)));
            return PRECIP_DENSITY_MID + (1.0f - PRECIP_DENSITY_MID) * smooth;
        }
        if (precipMm <= PRECIP_WET_TAPER_START_MM) return 1.0f;
        float wet = smoothstep(clamp01((precipMm - PRECIP_WET_TAPER_START_MM)
                / (PRECIP_WET_TAPER_END_MM - PRECIP_WET_TAPER_START_MM)));
        return 1.0f - (1.0f - PRECIP_WET_DENSITY) * wet;
    }

    /** Grid spacing (pixels) between direct {@link #riverDensity} samples; see {@link RiverDensityField}. */
    private static final int REGION_DENSITY_STRIDE = 64;

    /**
     * {@link #riverDensity} is driven by {@code BiomeClassifier}'s region-noise field, which only
     * has a ~5000-block wavelength (see {@code BiomeClassifier.REGION_NOISE}). Evaluating that
     * noise once per native pixel is tens of millions of wasted FastNoiseLite calls per tile for a
     * value that barely changes over thousands of pixels. This samples it on a coarse grid instead
     * and bilinearly interpolates, matching the coarse-grid pattern used elsewhere in the pipeline
     * (e.g. {@code LaplacianUtils.localBaselineTemperature}).
     */
    private static final class RiverDensityField {
        private final float[] values;
        private final int coarseWidth;
        private final int coarseHeight;

        private RiverDensityField(float[] values, int coarseWidth, int coarseHeight) {
            this.values = values;
            this.coarseWidth = coarseWidth;
            this.coarseHeight = coarseHeight;
        }

        static RiverDensityField build(int i0, int j0, int height, int width) {
            int coarseWidth = (width - 1) / REGION_DENSITY_STRIDE + 2;
            int coarseHeight = (height - 1) / REGION_DENSITY_STRIDE + 2;
            float[] values = new float[coarseWidth * coarseHeight];
            HydrologyParallel.forEachIndex(0, values.length, idx -> {
                int cr = idx / coarseWidth;
                int cc = idx - cr * coarseWidth;
                float worldX = j0 + cc * (float) REGION_DENSITY_STRIDE;
                float worldZ = i0 + cr * (float) REGION_DENSITY_STRIDE;
                values[idx] = riverDensity(worldX, worldZ);
            });
            return new RiverDensityField(values, coarseWidth, coarseHeight);
        }

        float sample(int r, int c) {
            float gy = r / (float) REGION_DENSITY_STRIDE;
            float gx = c / (float) REGION_DENSITY_STRIDE;
            int y0 = (int) gy;
            int x0 = (int) gx;
            float fy = gy - y0;
            float fx = gx - x0;
            int y1 = Math.min(y0 + 1, coarseHeight - 1);
            int x1 = Math.min(x0 + 1, coarseWidth - 1);
            float v00 = values[y0 * coarseWidth + x0];
            float v01 = values[y0 * coarseWidth + x1];
            float v10 = values[y1 * coarseWidth + x0];
            float v11 = values[y1 * coarseWidth + x1];
            float top = v00 + (v01 - v00) * fx;
            float bottom = v10 + (v11 - v10) * fx;
            return top + (bottom - top) * fy;
        }
    }

    private static boolean[] selectVisibleNetwork(float[] elevation, float[] climate, float[] accumulation,
                                                   int[] downstream, int[] order, int orderSize,
                                                   int height, int width, int i0, int j0,
                                                   boolean blockLowSources, float minimumSourceElevationM) {
        int n = elevation.length;
        boolean[] candidate = new boolean[n];
        boolean[] sustained = new boolean[n];
        boolean[] hasCandidateUpstream = new boolean[n];
        RiverDensityField density = RiverDensityField.build(i0, j0, height, width);
        boolean hasClimate = climate != null && climate.length >= 4 * n;
        HydrologyParallel.forEachIndex(0, n, idx -> {
            int r = idx / width;
            int c = idx - r * width;
            float precipDensity = hasClimate ? precipitationDensity(climate[2 * n + idx]) : 1.0f;
            float threshold = VISIBLE_CHANNEL_FLOW / (density.sample(r, c) * precipDensity);
            boolean land = elevation[idx] > SEA_LEVEL_METERS;
            candidate[idx] = land && accumulation[idx] >= threshold;
            sustained[idx] = land && accumulation[idx] >= threshold * RIVER_SUSTAIN_FRACTION;
        });
        // Accumulation only grows downstream, so a river could only vanish mid-course because the
        // threshold itself varies in space (drier ground, a thinner region). Rivers do not do that:
        // once a channel is visible it carries on downstream for as long as its load stays above a
        // fraction of the local threshold.
        for (int oi = orderSize - 1; oi >= 0; oi--) {
            int idx = order[oi];
            if (!candidate[idx]) continue;
            int down = downstream[idx];
            if (down >= 0 && !candidate[down] && sustained[down]) candidate[down] = true;
        }
        HydrologyParallel.forEachIndex(0, n, idx -> {
            if (candidate[idx] && downstream[idx] >= 0) {
                // Concurrent writes are idempotent: every writer stores the same true value.
                hasCandidateUpstream[downstream[idx]] = true;
            }
        });
        if (!blockLowSources) return candidate;

        boolean[] visible = new boolean[n];
        HydrologyParallel.forEachIndex(0, n, idx -> {
            if (!candidate[idx]) return;
            int r = idx / width;
            int c = idx - r * width;
            boolean borderContinuation = r <= 1 || c <= 1 || r >= height - 2 || c >= width - 2;
            boolean source = !hasCandidateUpstream[idx];
            if (borderContinuation || (source && elevation[idx] >= minimumSourceElevationM)) {
                visible[idx] = true;
            }
        });
        // Priority-flood order reversed runs from headwaters toward outlets.
        for (int oi = orderSize - 1; oi >= 0; oi--) {
            int idx = order[oi];
            if (!visible[idx]) continue;
            int down = downstream[idx];
            if (down >= 0 && candidate[down]) visible[down] = true;
        }
        return visible;
    }

    /**
     * Whether a filled depression reads as standing water is a property of the whole water body,
     * not of its individual cells, so the throughflow and depth tests are applied per body.
     *
     * <p>Judging each cell on its own accumulation used to cut lakes into straight-edged stripes.
     * A lake surface is exactly flat by construction, and drainage across a flat is decided by
     * the priority flood's tie-break, which is the cell index -- so every cell in the lake routes
     * along its row to the outlet, and accumulation piles into one dead-straight band. Gating on
     * that made the band full-depth water and left the rest of the lake at 0.35x depth or, in
     * margins shallower than {@code 3 m}, dropped it from the water mask entirely.
     */
    private static void rasterizeLakes(float[] elevation, float[] climate, float[] filledSurface,
                                       WaterBodies bodies, boolean[] seamSafe, boolean[] visible,
                                       float[] lake, float[] load, float[] waterSurface,
                                       int height, int width, float pixelSizeM) {
        float metres = Math.max(1.0f, pixelSizeM);
        float cellAreaM2 = metres * metres;
        int bodyCount = bodies.maxDepth.length;
        boolean[] keep = new boolean[bodyCount];
        float[] bowlBlocks = new float[bodyCount];
        float[] bowlRadiusPx = new float[bodyCount];
        // Which bodies a drawn river actually runs into or through.
        boolean[] onVisibleRiver = new boolean[bodyCount];
        int n = bodies.bodyOf.length;
        boolean hasClimate = climate != null && climate.length >= 4 * n;
        double[] precipSum = new double[bodyCount];
        for (int idx = 0; idx < n; idx++) {
            int b = bodies.bodyOf[idx];
            if (b < 0) continue;
            if (visible[idx]) onVisibleRiver[b] = true;
            if (hasClimate) precipSum[b] += climate[2 * n + idx];
        }
        for (int body = 0; body < bodyCount; body++) {
            float maxDepth = bodies.maxDepth[body];
            float bodyAreaM2 = bodies.cellCount[body] * cellAreaM2;
            // A hollow a few blocks across and under 3 m deep on a river's course is the river
            // widening for a moment, not a lake; the channel already runs through it.
            if (maxDepth < LAKE_MIN_STANDING_DEPTH_M && bodyAreaM2 < LAKE_MIN_STANDING_AREA_M2) continue;
            // "River-fed" is judged against the threshold rivers are actually drawn at. Measured
            // against the old 0.18 km2 it kept every hillside hollow with a few hundred cells of
            // catchment once rivers became sparser: 94% of the ~24,000 water bodies on a test map
            // were ponds under 200 blocks, scattered with no river in sight (user feedback).
            // And only a river that is drawn counts: in dry country the drawn threshold is raised
            // locally (precipitation and region gates), so load alone made ponds "river-fed" by
            // rivers nobody can see.
            float riverFed = onVisibleRiver[body] ? clamp01(bodies.throughflow[body] / VISIBLE_CHANNEL_FLOW) : 0f;
            if (riverFed <= 0.05f && maxDepth < 3.0f) continue;
            if (riverFed <= 0.05f && hasClimate
                    && precipSum[body] / bodies.cellCount[body] < LAKE_ARID_PRECIP_MM
                    && !(maxDepth >= LAKE_ARID_KEEP_DEPTH_M && bodyAreaM2 >= LAKE_ARID_KEEP_AREA_M2)) continue;
            if (!seamSafe[body]) continue;
            // Small, shallow and not river-fed: a puddle the fill found, not a lake.
            if (riverFed <= LAKE_PUDDLE_FLOW_GATE && maxDepth < LAKE_PUDDLE_DEPTH_M
                    && bodyAreaM2 < LAKE_PUDDLE_AREA_M2) continue;
            keep[body] = true;
            if (LOG_LAKES) LOG.info("kept lake: {} cells, depth {} m, riverFed {}", bodies.cellCount[body], maxDepth, riverFed);
            bowlBlocks[body] = Math.max(LAKE_BOWL_MIN_BLOCKS, Math.min(LAKE_BOWL_MAX_BLOCKS,
                    LAKE_BOWL_DEPTH_FRACTION * maxDepth / metres));
            bowlRadiusPx[body] = Math.max(LAKE_BOWL_MIN_RADIUS_PX, Math.min(LAKE_BOWL_MAX_RADIUS_PX,
                    LAKE_BOWL_RADIUS_FRACTION * (float) Math.sqrt(bodies.cellCount[body])));
        }
        int[] shoreDistance = shoreDistance(bodies.bodyOf, keep, elevation, filledSurface, height, width);
        HydrologyParallel.forEachIndex(0, elevation.length, idx -> {
            if (elevation[idx] <= SEA_LEVEL_METERS) return;
            float depth = filledSurface[idx] - elevation[idx];
            if (depth < LAKE_MIN_DEPTH_M) return;
            int body = bodies.bodyOf[idx];
            if (body < 0 || !keep[body]) return;
            float flowGate = clamp01(bodies.throughflow[body] / MIN_VISIBLE_FLOW);
            // The natural fill depth, plus a bowl that ramps in from the shore.
            float shore = smoothstep(clamp01(shoreDistance[idx] / bowlRadiusPx[body]));
            lake[idx] = depth * (0.35f + 0.65f * flowGate) + bowlBlocks[body] * metres * shore;
            load[idx] = Math.max(load[idx], flowGate);
            waterSurface[idx] = filledSurface[idx];
        });
    }

    /**
     * Chebyshev distance, in cells, from every standing-water cell of a kept body to the nearest
     * cell that is not standing water; 0 elsewhere. One multi-source BFS over the lake cells.
     */
    private static int[] shoreDistance(int[] bodyOf, boolean[] keep, float[] elevation, float[] filledSurface,
                                       int height, int width) {
        int n = height * width;
        int[] distance = new int[n];
        int[] queue = new int[n];
        int head = 0, tail = 0;
        for (int idx = 0; idx < n; idx++) {
            int body = bodyOf[idx];
            boolean wet = body >= 0 && keep[body] && filledSurface[idx] - elevation[idx] >= LAKE_MIN_DEPTH_M;
            if (!wet) continue;
            int r = idx / width, c = idx - r * width;
            boolean shore = r == 0 || c == 0 || r == height - 1 || c == width - 1;
            for (int k = 0; k < 8 && !shore; k++) {
                int nb = (r + DR[k]) * width + (c + DC[k]);
                int nbBody = bodyOf[nb];
                shore = nbBody < 0 || !keep[nbBody] || filledSurface[nb] - elevation[nb] < LAKE_MIN_DEPTH_M;
            }
            distance[idx] = shore ? 1 : Integer.MAX_VALUE;
            if (shore) queue[tail++] = idx;
        }
        while (head < tail) {
            int idx = queue[head++];
            int r = idx / width, c = idx - r * width;
            int next = distance[idx] + 1;
            for (int k = 0; k < 8; k++) {
                int nr = r + DR[k], nc = c + DC[k];
                if (nr < 0 || nr >= height || nc < 0 || nc >= width) continue;
                int nb = nr * width + nc;
                if (distance[nb] == Integer.MAX_VALUE) {
                    distance[nb] = next;
                    queue[tail++] = nb;
                }
            }
        }
        return distance;
    }

    /**
     * Connected bodies of standing water, with the flow and depth each one is judged by.
     *
     * @param bodyOf     per cell: body id, or -1 for a cell that is not under standing water
     * @param throughflow per body: the accumulation reaching its outlet
     * @param maxDepth   per body: its deepest point
     */
    private record WaterBodies(int[] bodyOf, float[] throughflow, float[] maxDepth, int[] cellCount) {}

    /**
     * Which water bodies every tile that shows them would draw identically.
     *
     * <p>Each canonical tile floods only its own analysis window (core plus halo), and the window
     * border is an outlet. A basin that reaches further than the halo across a tile seam is
     * therefore complete in one tile -- which fills it -- and cut open by the window edge in the
     * other -- which drains it. The result was large lakes ending in a dead-straight line on the
     * seam, the most visible seam artifact left (the worst seam segments on a 16k-block map were
     * all of this kind).
     *
     * <p>If a body lies strictly inside a tile's window, that tile computes the same body at the
     * same level: any lower way out would need submerged cells reaching its border. So a body is
     * kept only if it lies strictly inside the window of every tile whose core its bounding box
     * touches. Every tile that sees the whole basin computes the same body, bounding box and
     * verdict, and a tile that cannot see it has no lake there anyway, so both sides of a seam
     * always agree. The price is that basins straddling a seam deeper than the halo stay dry.
     */
    private static final boolean LOG_DROPPED_LAKES = Boolean.getBoolean("td.logDroppedLakes");
    private static final boolean LOG_LAKES = Boolean.getBoolean("td.logLakes");

    private static boolean[] seamSafeLakes(WaterBodies bodies, int height, int width, int halo) {
        int bodyCount = bodies.maxDepth.length;
        boolean[] safe = new boolean[bodyCount];
        Arrays.fill(safe, true);
        int tileH = height - 2 * halo, tileW = width - 2 * halo;
        if (halo <= 0 || tileH <= 0 || tileW <= 0 || bodyCount == 0) return safe;
        int[] minR = new int[bodyCount], maxR = new int[bodyCount], minC = new int[bodyCount], maxC = new int[bodyCount];
        Arrays.fill(minR, Integer.MAX_VALUE);
        Arrays.fill(minC, Integer.MAX_VALUE);
        Arrays.fill(maxR, Integer.MIN_VALUE);
        Arrays.fill(maxC, Integer.MIN_VALUE);
        int[] bodyOf = bodies.bodyOf;
        for (int idx = 0; idx < bodyOf.length; idx++) {
            int b = bodyOf[idx];
            if (b < 0) continue;
            int r = idx / width, c = idx - r * width;
            if (r < minR[b]) minR[b] = r;
            if (r > maxR[b]) maxR[b] = r;
            if (c < minC[b]) minC[b] = c;
            if (c > maxC[b]) maxC[b] = c;
        }
        for (int b = 0; b < bodyCount; b++) {
            for (int ti = -1; ti <= 1 && safe[b]; ti++) {
                // Core rows of tile ti, in this window's coordinates.
                int coreR0 = halo + ti * tileH, coreR1 = coreR0 + tileH;
                if (maxR[b] < coreR0 || minR[b] >= coreR1) continue;
                for (int tj = -1; tj <= 1; tj++) {
                    int coreC0 = halo + tj * tileW, coreC1 = coreC0 + tileW;
                    if (maxC[b] < coreC0 || minC[b] >= coreC1) continue;
                    // That tile's window is its core grown by the halo; keep a cell's margin from
                    // its border so the rim it spills over is inside it too.
                    boolean inside = minR[b] >= coreR0 - halo + 2 && maxR[b] <= coreR1 + halo - 3
                            && minC[b] >= coreC0 - halo + 2 && maxC[b] <= coreC1 + halo - 3;
                    if (!inside) {
                        safe[b] = false;
                        if (LOG_DROPPED_LAKES && bodies.cellCount[b] > 2000) {
                            int need = Math.max(Math.max(coreR0 + 2 - minR[b], maxR[b] + 3 - coreR1),
                                    Math.max(coreC0 + 2 - minC[b], maxC[b] + 3 - coreC1));
                            LOG.info("seam-unsafe lake: {} cells, max depth {} m, needs halo {}",
                                    bodies.cellCount[b], bodies.maxDepth[b], need);
                        }
                        break;
                    }
                }
            }
        }
        return safe;
    }

    /**
     * Groups submerged cells into water bodies in two linear passes over the flood order, with no
     * separate connected-component search: the flood spreads into a depression from its outlet, so
     * a submerged cell's {@code downstream} is either another cell of the same body (identical
     * filled surface, since one depression fills to exactly one spill value) or the body's exit.
     * Walking {@code order} outlets-first therefore always sees a cell's downstream already
     * labelled.
     */
    private static WaterBodies groupWaterBodies(float[] elevation, float[] filledSurface,
                                                float[] accumulation, int[] downstream,
                                                int[] order, int orderSize) {
        int n = elevation.length;
        int[] bodyOf = new int[n];
        Arrays.fill(bodyOf, -1);
        int bodyCount = 0;
        for (int oi = 0; oi < orderSize; oi++) {
            int idx = order[oi];
            if (elevation[idx] <= SEA_LEVEL_METERS || filledSurface[idx] <= elevation[idx]) continue;
            int down = downstream[idx];
            int downBody = down >= 0 ? bodyOf[down] : -1;
            bodyOf[idx] = (downBody >= 0 && filledSurface[down] == filledSurface[idx])
                    ? downBody
                    : bodyCount++;
        }

        float[] throughflow = new float[bodyCount];
        float[] maxDepth = new float[bodyCount];
        int[] cellCount = new int[bodyCount];
        for (int idx = 0; idx < n; idx++) {
            int body = bodyOf[idx];
            if (body < 0) continue;
            if (accumulation[idx] > throughflow[body]) throughflow[body] = accumulation[idx];
            float depth = filledSurface[idx] - elevation[idx];
            if (depth > maxDepth[body]) maxDepth[body] = depth;
            cellCount[body]++;
        }
        return new WaterBodies(bodyOf, throughflow, maxDepth, cellCount);
    }

    /** Ascending cell indexes of the visible channel network, so passes can skip empty terrain. */
    private static int[] collectVisibleCells(boolean[] visible, int n) {
        int count = 0;
        for (int idx = 0; idx < n; idx++) {
            if (visible[idx]) count++;
        }
        int[] cells = new int[count];
        int at = 0;
        for (int idx = 0; idx < n && at < count; idx++) {
            if (visible[idx]) cells[at++] = idx;
        }
        return cells;
    }

    private static void rasterizeHermiteChannels(long seed, int i0, int j0,
                                                  float[] elevation, float[] valleyReference, PriorityFlood flood,
                                                  float[] accumulation, boolean[] visible, float[] lake,
                                                  float[] profile, float[] load, float[] waterSurface,
                                                  float[] valleyInfluence, float[] depthBoost,
                                                  int height, int width, float pixelSizeM) {
        int n = height * width;
        float[] surface = flood.filledSurface;
        int[] downstream = flood.downstream;
        long t0 = System.nanoTime();
        // A tile has millions of cells but only thousands of channel cells, so every pass here
        // walks the channel list instead of the grid; the grid-shaped arrays stay, since
        // upstream/downstream links are cell indexes.
        int[] channelCells = collectVisibleCells(visible, n);
        float[] radius = new float[n];
        HydrologyParallel.forEachTask(channelCells.length, position -> {
            int idx = channelCells[position];
            radius[idx] = radiusPixels(accumulation[idx], elevation[idx]);
        });
        long t1 = System.nanoTime();
        ReachShape shape = shapeReaches(seed, i0, j0, valleyReference, downstream, accumulation, visible,
                channelCells, radius, height, width, pixelSizeM);
        long t2 = System.nanoTime();
        float[] level = solveWaterLevels(surface, valleyReference, downstream, flood.order, flood.orderSize,
                visible, lake, channelCells, shape, height, width, pixelSizeM);
        long t3 = System.nanoTime();
        CenterlineGeometry geometry = smoothCenterlineGeometry(
                seed, i0, j0, surface, downstream, accumulation, visible, channelCells,
                shape.offsetRow, shape.offsetCol, height, width, pixelSizeM);
        long t4 = System.nanoTime();
        Object[] channelLocks = null;
        if (HydrologyParallel.isEnabled()) {
            channelLocks = new Object[CHANNEL_LOCK_COUNT];
            for (int index = 0; index < channelLocks.length; index++) {
                channelLocks[index] = new Object();
            }
        }
        Object[] locks = channelLocks;
        HydrologyParallel.forEachTask(channelCells.length, position -> rasterizeChannelSegment(
                channelCells[position], level, downstream, accumulation, visible, shape.radius, shape.depthBoost,
                geometry, profile, load, waterSurface, valleyInfluence, depthBoost, height, width, locks));
        long t5 = System.nanoTime();
        int visibleCount = channelCells.length;
        LOG.info("FluvialRiverNetwork.rasterizeHermiteChannels ({}, {}) n={} visible={} phases (ms): "
                        + "radius={} reachShape={} waterLevels={} centerlineGeometry={} stampChannels={} total={}",
                j0, i0, n, visibleCount, millis(t0, t1), millis(t1, t2), millis(t2, t3), millis(t3, t4),
                millis(t4, t5), millis(t0, t5));
    }

    /** Per channel cell: confined radius, depth boost, and the meander offset of its centre. */
    private record ReachShape(float[] radius, float[] depthBoost, float[] offsetRow, float[] offsetCol,
                              float[] tangentRow, float[] tangentCol, float[] load) {
        float loadOf(int idx) {
            return load[idx];
        }
    }

    /**
     * Measures each reach's valley and shapes the channel to it.
     *
     * <p>Width: a channel is allowed at most {@link #CONFINEMENT_FRACTION} of its valley floor,
     * the run of ground on either side of it that stays within {@link #VALLEY_FLOOR_RISE_M} of
     * the channel; the width it loses comes back as depth. Rivers stop being wider than the
     * gorge they sit in, and gorges get correspondingly deep.</p>
     *
     * <p>Meanders: the centre is pushed perpendicular to the flow by three noise bands whose
     * wavelengths bracket {@link #MEANDER_ASPECT} times the amplitude, the amplitude being
     * {@link #MEANDER_AMPLITUDE_WIDTHS} channel widths capped at {@link #MEANDER_SPACE_FRACTION}
     * of the valley floor. The offset is then walked cell by cell and cut where the ground
     * climbs {@link #MEANDER_CLIMB_M}: floodplain rivers wind, canyon rivers stay put. The noise
     * is keyed by world position, so a reach shared by two analysis windows offsets the same
     * way in both.</p>
     */
    private static ReachShape shapeReaches(long seed, int i0, int j0, float[] reference, int[] downstream,
                                           float[] accumulation, boolean[] visible, int[] channelCells,
                                           float[] radius, int height, int width, float pixelSizeM) {
        int n = height * width;
        int count = channelCells.length;
        float metres = Math.max(1.0f, pixelSizeM);
        int tangentSteps = Math.max(2, Math.min(24, Math.round(TANGENT_REACH_M / metres)));
        int scanPx = Math.max(2, Math.min(48, Math.round(VALLEY_FLOOR_SCAN_M / metres)));
        float[] bandPx = new float[MEANDER_BAND_M.length];
        float[] bandLog = new float[MEANDER_BAND_M.length];
        for (int k = 0; k < bandPx.length; k++) {
            bandPx[k] = MEANDER_BAND_M[k] / metres;
            bandLog[k] = (float) (Math.log(MEANDER_BAND_M[k]) / Math.log(2.0));
        }

        // Everything below is indexed by channel position, and the reach links are position
        // links, so along-reach smoothing walks short arrays rather than the grid.
        int[] positionOf = new int[n];
        Arrays.fill(positionOf, -1);
        for (int position = 0; position < count; position++) positionOf[channelCells[position]] = position;
        int[] downPosition = new int[count];
        int[] upPosition = new int[count];
        Arrays.fill(upPosition, -1);
        for (int position = 0; position < count; position++) {
            int idx = channelCells[position];
            int down = downstream[idx];
            int downPos = down >= 0 && visible[down] ? positionOf[down] : -1;
            downPosition[position] = downPos;
            if (downPos >= 0) {
                int current = upPosition[downPos];
                if (current < 0 || accumulation[idx] > accumulation[channelCells[current]]) {
                    upPosition[downPos] = position;
                }
            }
        }

        float[] tangentR = new float[count];
        float[] tangentC = new float[count];
        float[] floorRaw = new float[count];
        float[][] bandNoise = new float[MEANDER_BAND_M.length][count];
        HydrologyParallel.forEachTask(count, position -> {
            int idx = channelCells[position];
            int row = idx / width;
            int col = idx - row * width;
            // Flow direction from the cell a few reaches downstream, or from upstream at an outlet.
            int target = idx;
            int steps = 0;
            while (steps < tangentSteps) {
                int next = downstream[target];
                if (next < 0 || !visible[next]) break;
                target = next;
                steps++;
            }
            float dr;
            float dc;
            if (steps == 0) {
                dr = 0.0f;
                dc = 0.0f;
                for (int k = 0; k < 8; k++) {
                    int nr = row + DR[k];
                    int nc = col + DC[k];
                    if (nr < 0 || nr >= height || nc < 0 || nc >= width) continue;
                    int neighbour = nr * width + nc;
                    if (visible[neighbour] && downstream[neighbour] == idx) {
                        dr = -DR[k];
                        dc = -DC[k];
                        break;
                    }
                }
                if (dr == 0.0f && dc == 0.0f) dr = 1.0f;
            } else {
                int targetRow = target / width;
                dr = targetRow - row;
                dc = (target - targetRow * width) - col;
            }
            float inverse = invLength(dr, dc);
            tangentR[position] = dr * inverse;
            tangentC[position] = dc * inverse;
            float perpRow = -tangentC[position];
            float perpCol = tangentR[position];
            float centreRow = row + 0.5f;
            float centreCol = col + 0.5f;
            float ground = reference[idx];
            int left = scanValleySide(reference, centreRow, centreCol, -perpRow, -perpCol, ground,
                    VALLEY_FLOOR_RISE_M, scanPx, height, width);
            int right = scanValleySide(reference, centreRow, centreCol, perpRow, perpCol, ground,
                    VALLEY_FLOOR_RISE_M, scanPx, height, width);
            floorRaw[position] = 1.0f + left + right;
            for (int k = 0; k < bandPx.length; k++) {
                bandNoise[k][position] = smoothValueNoise(seed ^ MEANDER_BAND_SALT[k],
                        i0 + centreRow, j0 + centreCol, bandPx[k]);
            }
        });

        // A valley's width is a property of the reach, not of one cell's scan.
        float[] floorPx = smoothAlongReach(floorRaw, upPosition, downPosition, 5);

        float[] confined = new float[n];
        float[] boost = new float[n];
        float[] loadOut = new float[n];
        float[] offset = new float[count];
        HydrologyParallel.forEachTask(count, position -> {
            int idx = channelCells[position];
            loadOut[idx] = normalizedLoad(accumulation[idx]);
            float wanted = radius[idx];
            float allowed = Math.max(MIN_CHANNEL_RADIUS_PX, 0.5f * CONFINEMENT_FRACTION * floorPx[position]);
            float used = Math.min(wanted, allowed);
            confined[idx] = used;
            boost[idx] = Math.min(MAX_CONFINEMENT_DEPTH_BOOST, (float) Math.sqrt(wanted / Math.max(used, 1e-3f)));

            float widthM = 2.0f * used * metres;
            float amplitudeM = Math.max(MEANDER_MIN_AMPLITUDE_M, MEANDER_AMPLITUDE_WIDTHS * widthM);
            amplitudeM = Math.min(amplitudeM, MEANDER_SPACE_FRACTION * floorPx[position] * metres);
            float offsetPx = 0.0f;
            if (amplitudeM > 0.5f * metres) {
                float wavelengthLog = (float) (Math.log(MEANDER_ASPECT * amplitudeM) / Math.log(2.0));
                float weightSum = 0.0f;
                float mixed = 0.0f;
                for (int k = 0; k < bandPx.length; k++) {
                    float weight = Math.max(0.0f, 1.0f - Math.abs(wavelengthLog - bandLog[k]) / 1.585f);
                    if (weight <= 0.0f) continue;
                    mixed += weight * bandNoise[k][position];
                    weightSum += weight;
                }
                if (weightSum > 0.0f) offsetPx = (amplitudeM / metres) * (mixed / weightSum);
            }
            // Walk the offset and stop where the valley side rises.
            int row = idx / width;
            int col = idx - row * width;
            float perpRow = -tangentC[position];
            float perpCol = tangentR[position];
            float sign = offsetPx < 0.0f ? -1.0f : 1.0f;
            int reach = scanValleySide(reference, row + 0.5f, col + 0.5f, sign * perpRow, sign * perpCol,
                    reference[idx], MEANDER_CLIMB_M, (int) Math.floor(Math.abs(offsetPx)), height, width);
            offset[position] = sign * Math.min(Math.abs(offsetPx), reach);
        });
        // Where the valley wall cut an offset short, its neighbours along the reach ease into it
        // instead of the centreline jumping between cells.
        float[] eased = smoothAlongReach(offset, upPosition, downPosition, 4);
        float[] offsetRow = new float[n];
        float[] offsetCol = new float[n];
        float[] tangentRow = new float[n];
        float[] tangentCol = new float[n];
        for (int position = 0; position < count; position++) {
            int idx = channelCells[position];
            tangentRow[idx] = tangentR[position];
            tangentCol[idx] = tangentC[position];
            offsetRow[idx] = -tangentC[position] * eased[position];
            offsetCol[idx] = tangentR[position] * eased[position];
        }
        return new ReachShape(confined, boost, offsetRow, offsetCol, tangentRow, tangentCol, loadOut);
    }

    /** {@code passes} rounds of 0.5 self / 0.25 up / 0.25 down along the reach links. */
    private static float[] smoothAlongReach(float[] values, int[] upPosition, int[] downPosition, int passes) {
        int count = values.length;
        float[] current = values.clone();
        float[] next = new float[count];
        for (int pass = 0; pass < passes; pass++) {
            for (int position = 0; position < count; position++) {
                float self = current[position];
                float up = upPosition[position] >= 0 ? current[upPosition[position]] : self;
                float down = downPosition[position] >= 0 ? current[downPosition[position]] : self;
                next[position] = 0.5f * self + 0.25f * up + 0.25f * down;
            }
            float[] swap = current;
            current = next;
            next = swap;
        }
        return current;
    }

    /**
     * Steps from a centre along a direction, one pixel at a time, and returns how many steps the
     * ground stays within {@code rise} of {@code ground} (at most {@code maxSteps}); the window
     * edge counts as a stop.
     */
    private static int scanValleySide(float[] reference, float centreRow, float centreCol,
                                      float dirRow, float dirCol, float ground, float rise,
                                      int maxSteps, int height, int width) {
        int steps = 0;
        for (int step = 1; step <= maxSteps; step++) {
            int r = (int) Math.floor(centreRow + dirRow * step);
            int c = (int) Math.floor(centreCol + dirCol * step);
            if (r < 0 || r >= height || c < 0 || c >= width) break;
            if (reference[r * width + c] - ground > rise) break;
            steps = step;
        }
        return steps;
    }

    /**
     * The water surface of every channel cell.
     *
     * <p>The flood's filled surface puts water exactly at the ground of the channel cell, which
     * on a dithered surface is a staircase of the dither. Instead each reach's level is what its
     * banks can hold: the {@link #BANK_HOLD_QUANTILE} of the reference ground across the channel
     * (over {@link #BANK_HOLD_SPAN_RADII} radii either side of the meandered centre) minus a
     * freeboard that grows with the channel's depth, never above the filled surface. Levels are
     * then made non-increasing downstream and relaxed toward their neighbours for a few passes
     * so the longitudinal profile is continuous before it is snapped to blocks. Lake cells keep
     * the lake's spill level exactly.</p>
     */
    private static float[] solveWaterLevels(float[] surface, float[] reference, int[] downstream,
                                            int[] order, int orderSize, boolean[] visible, float[] lake,
                                            int[] channelCells, ReachShape shape,
                                            int height, int width, float pixelSizeM) {
        int n = height * width;
        float metres = Math.max(1.0f, pixelSizeM);
        float[] level = new float[n];
        float[] ceiling = new float[n];
        Arrays.fill(level, Float.NaN);
        HydrologyParallel.forEachTask(channelCells.length, position -> {
            int idx = channelCells[position];
            if (lake[idx] > 0.0f) {
                level[idx] = surface[idx];
                ceiling[idx] = surface[idx];
                return;
            }
            int row = idx / width;
            int col = idx - row * width;
            float centreRow = row + 0.5f + shape.offsetRow[idx];
            float centreCol = col + 0.5f + shape.offsetCol[idx];
            float perpRow = -shape.tangentCol[idx];
            float perpCol = shape.tangentRow[idx];
            int span = Math.max(1, Math.round(BANK_HOLD_SPAN_RADII * shape.radius[idx]));
            float[] samples = new float[2 * span + 1];
            int count = 0;
            for (int step = -span; step <= span; step++) {
                int r = (int) Math.floor(centreRow + perpRow * step);
                int c = (int) Math.floor(centreCol + perpCol * step);
                if (r < 0 || r >= height || c < 0 || c >= width) continue;
                samples[count++] = reference[r * width + c];
            }
            if (count == 0) {
                level[idx] = surface[idx];
                ceiling[idx] = surface[idx];
                return;
            }
            Arrays.sort(samples, 0, count);
            float hold = samples[Math.min(count - 1, (int) Math.floor(BANK_HOLD_QUANTILE * (count - 1)))];
            float centreDepthBlocks = 1.20f + 4.65f * (float) Math.pow(clamp01(shape.loadOf(idx)), 0.58f);
            float freeboard = Math.max(FREEBOARD_MIN_BLOCKS, FREEBOARD_DEPTH_FRACTION * centreDepthBlocks) * metres;
            float held = hold - freeboard;
            float floor = Math.min(surface[idx], reference[idx]) - 1.5f * metres;
            float value = Math.min(surface[idx], Math.max(floor, held));
            level[idx] = value;
            ceiling[idx] = value;
        });
        enforceDownstreamLevels(level, downstream, order, orderSize, visible, lake);

        float[] upSum = new float[n];
        int[] upCount = new int[n];
        float[] next = new float[n];
        for (int pass = 0; pass < LEVEL_SMOOTHING_PASSES; pass++) {
            Arrays.fill(upSum, 0.0f);
            Arrays.fill(upCount, 0);
            for (int idx : channelCells) {
                int down = downstream[idx];
                if (down < 0 || !visible[down]) continue;
                upSum[down] += level[idx];
                upCount[down]++;
            }
            for (int idx : channelCells) {
                if (lake[idx] > 0.0f) {
                    next[idx] = level[idx];
                    continue;
                }
                int down = downstream[idx];
                float value = level[idx];
                float downValue = down >= 0 && visible[down] ? level[down] : value;
                float upValue = upCount[idx] > 0 ? upSum[idx] / upCount[idx] : value;
                float relaxed = 0.5f * value + 0.25f * downValue + 0.25f * upValue;
                next[idx] = Math.min(ceiling[idx], relaxed);
            }
            for (int idx : channelCells) level[idx] = next[idx];
            enforceDownstreamLevels(level, downstream, order, orderSize, visible, lake);
        }
        return level;
    }

    /** Walks the flood order upstream-first so no channel cell's level exceeds its upstream's. */
    private static void enforceDownstreamLevels(float[] level, int[] downstream, int[] order, int orderSize,
                                                boolean[] visible, float[] lake) {
        for (int position = orderSize - 1; position >= 0; position--) {
            int idx = order[position];
            if (!visible[idx]) continue;
            int down = downstream[idx];
            if (down < 0 || !visible[down] || lake[down] > 0.0f) continue;
            if (level[down] > level[idx]) level[down] = level[idx];
        }
    }

    private static void rasterizeChannelSegment(
            int idx, float[] surface, int[] downstream, float[] accumulation, boolean[] visible,
            float[] radius, float[] boost, CenterlineGeometry geometry, float[] profile, float[] load,
            float[] waterSurface, float[] valley, float[] depthBoost, int height, int width, Object[] locks) {
        if (!visible[idx]) return;
        int down = downstream[idx];
        if (down < 0 || !visible[down]) {
            stampChannelPoint(geometry.row()[idx], geometry.col()[idx],
                    surface[idx], accumulation[idx], radius[idx], boost[idx],
                    profile, load, waterSurface, valley, depthBoost, height, width, locks);
            return;
        }

        float flow0 = accumulation[idx];
        float flow1 = accumulation[down];
        float downstreamSurface = Math.min(surface[idx], surface[down]);
        float distance = hypotFloat(
                geometry.row()[down] - geometry.row()[idx],
                geometry.col()[down] - geometry.col()[idx]);
        int samples = Math.max(1, (int) Math.ceil(distance / CHANNEL_SAMPLE_STEP_PX));
        for (int sample = 0; sample <= samples; sample++) {
            float t = sample / (float) samples;
            float rr = hermite(geometry.row()[idx], geometry.tangentRow()[idx],
                    geometry.row()[down], geometry.tangentRow()[down], t);
            float cc = hermite(geometry.col()[idx], geometry.tangentCol()[idx],
                    geometry.col()[down], geometry.tangentCol()[down], t);
            float flow = lerp(flow0, flow1, t);
            float level = lerp(surface[idx], downstreamSurface, t);
            float sectionRadius = lerp(radius[idx], radius[down], t);
            float sectionBoost = lerp(boost[idx], boost[down], t);
            stampChannelPoint(rr, cc, level, flow, sectionRadius, sectionBoost,
                    profile, load, waterSurface, valley, depthBoost, height, width, locks);
        }
    }

    /**
     * Reproduce archive 29's constrained centre-line smoothing without its dense point sampling.
     * The two work buffers are reused as tangent storage after the third pass to limit allocation.
     */
    private static CenterlineGeometry smoothCenterlineGeometry(
            long seed, int i0, int j0, float[] surface, int[] downstream,
            float[] accumulation, boolean[] visible, int[] channelCells,
            float[] offsetRow, float[] offsetCol,
            int height, int width, float pixelSizeM) {
        int n = height * width;
        int channelCount = channelCells.length;
        int[] dominantUpstream = new int[n];
        Arrays.fill(dominantUpstream, -1);
        for (int position = 0; position < channelCount; position++) {
            int idx = channelCells[position];
            int down = downstream[idx];
            if (down < 0 || !visible[down]) continue;
            int current = dominantUpstream[down];
            if (current < 0 || accumulation[idx] > accumulation[current]) {
                dominantUpstream[down] = idx;
            }
        }

        float[] rowA = new float[n];
        float[] colA = new float[n];
        float[] rowB = new float[n];
        float[] colB = new float[n];
        HydrologyParallel.forEachTask(channelCount, position -> {
            int idx = channelCells[position];
            int row = idx / width;
            rowA[idx] = Math.max(0.5f, Math.min(height - 0.5f, row + 0.5f + offsetRow[idx]));
            colA[idx] = Math.max(0.5f, Math.min(width - 0.5f, idx - row * width + 0.5f + offsetCol[idx]));
        });

        float[] sourceRow = rowA;
        float[] sourceCol = colA;
        float[] targetRow = rowB;
        float[] targetCol = colB;
        for (int pass = 0; pass < 3; pass++) {
            float[] passSourceRow = sourceRow;
            float[] passSourceCol = sourceCol;
            float[] passTargetRow = targetRow;
            float[] passTargetCol = targetCol;
            HydrologyParallel.forEachTask(channelCount, position -> {
                int idx = channelCells[position];
                float row = passSourceRow[idx];
                float col = passSourceCol[idx];
                int up = dominantUpstream[idx];
                int down = downstream[idx];
                if (up >= 0 && down >= 0 && visible[down]) {
                    row = passSourceRow[idx] * 0.38f
                            + passSourceRow[up] * 0.31f + passSourceRow[down] * 0.31f;
                    col = passSourceCol[idx] * 0.38f
                            + passSourceCol[up] * 0.31f + passSourceCol[down] * 0.31f;
                }
                setClampedCenter(passTargetRow, passTargetCol, idx, row, col, offsetRow, offsetCol, height, width);
            });
            float[] swap = sourceRow;
            sourceRow = targetRow;
            targetRow = swap;
            swap = sourceCol;
            sourceCol = targetCol;
            targetCol = swap;
        }

        for (int position = 0; position < channelCount; position++) {
            int idx = channelCells[position];
            int down = downstream[idx];
            if (down < 0 || !visible[down]) continue;
            float dr = sourceRow[down] - sourceRow[idx];
            float dc = sourceCol[down] - sourceCol[idx];
            float inverseLength = invLength(dr, dc);
            if (inverseLength <= 0.0f) continue;
            float slope = Math.max(channelSlope(surface, idx, down, width, pixelSizeM),
                    localTerrainSlope(surface, idx, height, width, pixelSizeM));
            float amplitude = 0.34f * (1.0f - smoothRange(0.0008f, 0.018f, slope));
            amplitude *= 0.45f + 0.55f * (1.0f - clamp01(accumulation[idx] / 8.0f));
            float noise = smoothValueNoise(seed, i0 + sourceRow[idx], j0 + sourceCol[idx], 10.0f);
            float row = sourceRow[idx] - dc * inverseLength * noise * amplitude;
            float col = sourceCol[idx] + dr * inverseLength * noise * amplitude;
            setClampedCenter(sourceRow, sourceCol, idx, row, col, offsetRow, offsetCol, height, width);
        }

        // After three passes targetRow/targetCol are the unused pair, so reuse them as tangents.
        Arrays.fill(targetRow, 0.0f);
        Arrays.fill(targetCol, 0.0f);
        float[] finalSourceRow = sourceRow;
        float[] finalSourceCol = sourceCol;
        float[] tangentRow = targetRow;
        float[] tangentCol = targetCol;
        HydrologyParallel.forEachTask(channelCount, position -> {
            int idx = channelCells[position];
            int up = dominantUpstream[idx];
            int down = downstream[idx];
            boolean hasUp = up >= 0 && visible[up];
            boolean hasDown = down >= 0 && visible[down];
            if (hasUp && hasDown) {
                tangentRow[idx] = (finalSourceRow[down] - finalSourceRow[up]) * 0.50f;
                tangentCol[idx] = (finalSourceCol[down] - finalSourceCol[up]) * 0.50f;
            } else if (hasDown) {
                tangentRow[idx] = finalSourceRow[down] - finalSourceRow[idx];
                tangentCol[idx] = finalSourceCol[down] - finalSourceCol[idx];
            } else if (hasUp) {
                tangentRow[idx] = finalSourceRow[idx] - finalSourceRow[up];
                tangentCol[idx] = finalSourceCol[idx] - finalSourceCol[up];
            }
            clampVectorLength(tangentRow, tangentCol, idx, 1.35f);
        });
        return new CenterlineGeometry(sourceRow, sourceCol, targetRow, targetCol);
    }

    /** Keeps a centre within {@link #MAX_CENTERLINE_DISPLACEMENT_PX} of its meandered origin. */
    private static void setClampedCenter(float[] rows, float[] cols, int idx,
                                         float row, float col, float[] offsetRow, float[] offsetCol,
                                         int height, int width) {
        int originRowIndex = idx / width;
        float originRow = originRowIndex + 0.5f + offsetRow[idx];
        float originCol = idx - originRowIndex * width + 0.5f + offsetCol[idx];
        float dr = row - originRow;
        float dc = col - originCol;
        float inverseLength = invLength(dr, dc);
        if (inverseLength > 0.0f && 1.0f / inverseLength > MAX_CENTERLINE_DISPLACEMENT_PX) {
            float scale = MAX_CENTERLINE_DISPLACEMENT_PX * inverseLength;
            row = originRow + dr * scale;
            col = originCol + dc * scale;
        }
        rows[idx] = Math.max(0.5f, Math.min(height - 0.5f, row));
        cols[idx] = Math.max(0.5f, Math.min(width - 0.5f, col));
    }

    private static void clampVectorLength(float[] rows, float[] cols, int idx, float maximumLength) {
        float inverseLength = invLength(rows[idx], cols[idx]);
        if (inverseLength <= 0.0f || 1.0f / inverseLength <= maximumLength) return;
        float scale = maximumLength * inverseLength;
        rows[idx] *= scale;
        cols[idx] *= scale;
    }

    private static void stampChannelPoint(float centerR, float centerC, float surface, float flow,
                                          float radius, float boost, float[] profile, float[] load,
                                          float[] waterSurface, float[] valley, float[] depthBoost,
                                          int height, int width, Object[] locks) {
        float valleyRadius = radius * VALLEY_INFLUENCE_RADII;
        int minR = Math.max(0, (int) Math.floor(centerR - valleyRadius - 0.75f));
        int maxR = Math.min(height - 1, (int) Math.ceil(centerR + valleyRadius + 0.75f));
        int minC = Math.max(0, (int) Math.floor(centerC - valleyRadius - 0.75f));
        int maxC = Math.min(width - 1, (int) Math.ceil(centerC + valleyRadius + 0.75f));
        float normalizedLoad = normalizedLoad(flow);
        for (int r = minR; r <= maxR; r++) {
            for (int c = minC; c <= maxC; c++) {
                float distance = hypotFloat((r + 0.5f) - centerR, (c + 0.5f) - centerC);
                if (distance > valleyRadius + 0.50f) continue;
                int target = r * width + c;
                float valleyValue = smoothstep(clamp01(1.0f - distance / Math.max(0.55f, valleyRadius + 0.35f)));
                float section = 0.0f;
                if (distance <= radius + 0.50f) {
                    float x = clamp01(1.0f - distance / Math.max(0.55f, radius + 0.35f));
                    section = x > 0.0f ? smoothstep(x) : 0.0f;
                }
                // profile/load/valley only ever increase during stamping, so when this sample can
                // neither raise any nor tie the section (exact ties still update via a
                // lower surface), the update is a guaranteed no-op. The unlocked reads are
                // safe for the same monotonicity reason: a stale (smaller) value can only
                // cause a redundant locked call, never a wrong skip.
                boolean channelNoop = section <= 0.0f
                        || (section < profile[target] && normalizedLoad <= load[target]);
                if (channelNoop && valleyValue <= valley[target]) continue;
                if (locks == null) {
                    updateChannelCell(target, section, normalizedLoad, surface, boost, valleyValue,
                            profile, load, waterSurface, valley, depthBoost);
                } else {
                    synchronized (locks[target & (locks.length - 1)]) {
                        updateChannelCell(target, section, normalizedLoad, surface, boost, valleyValue,
                                profile, load, waterSurface, valley, depthBoost);
                    }
                }
            }
        }
    }

    private static void updateChannelCell(int target, float section, float normalizedLoad, float surface,
                                          float boost, float valleyValue,
                                          float[] profile, float[] load, float[] waterSurface,
                                          float[] valley, float[] depthBoost) {
        valley[target] = Math.max(valley[target], valleyValue);
        if (section <= 0.0f) return;
        int sectionOrder = Float.compare(section, profile[target]);
        boolean strongerSection = sectionOrder > 0;
        boolean exactTieWithLowerSurface = sectionOrder == 0
                && (!Float.isFinite(waterSurface[target]) || surface < waterSurface[target]);
        // Load aggregation is commutative, and exact section ties choose the downstream
        // (lower) surface. The result therefore stays identical across thread schedules.
        load[target] = Math.max(load[target], normalizedLoad);
        if (strongerSection || exactTieWithLowerSurface) {
            profile[target] = section;
            waterSurface[target] = surface;
            depthBoost[target] = boost;
        }
    }

    private static float radiusPixels(float flow, float elevationM) {
        float normalizedLoad = normalizedLoad(flow);
        float highAltitude = smoothRange(650.0f, 2600.0f, elevationM);
        float headwater = 1.0f - normalizedLoad;
        float hydraulicRadius = MIN_CHANNEL_RADIUS_PX
                + 0.34f * (float) Math.pow(Math.max(1.0f, flow / RILL_FLOW), 0.34)
                + 0.90f * (float) Math.pow(Math.max(0.0f, flow), 0.28);
        hydraulicRadius *= 1.0f - 0.48f * highAltitude * headwater;
        float minimumRadius = MIN_CHANNEL_RADIUS_PX + 0.38f * (float) Math.sqrt(normalizedLoad);
        float projectedRadius = Math.max(minimumRadius, hydraulicRadius)
                * (1.75f + 0.50f * (float) Math.sqrt(normalizedLoad));
        return Math.min(MAX_CHANNEL_RADIUS_PX, projectedRadius);
    }

    private static float channelSlope(float[] surface, int idx, int down, int width, float pixelSizeM) {
        if (surface == null || idx < 0 || down < 0) return 0.001f;
        int r = idx / width;
        int c = idx - r * width;
        int dr = Math.abs(down / width - r);
        int dc = Math.abs(down % width - c);
        float distanceM = (dr + dc == 2 ? 1.41421356f : 1.0f) * Math.max(1.0f, pixelSizeM);
        return Math.max(0.00005f, (surface[idx] - surface[down]) / distanceM);
    }

    private static float localTerrainSlope(float[] surface, int idx, int height, int width, float pixelSizeM) {
        int r = idx / width;
        int c = idx - r * width;
        float maximum = 0.0f;
        for (int k = 0; k < 8; k++) {
            int nr = r + DR[k];
            int nc = c + DC[k];
            if (nr < 0 || nr >= height || nc < 0 || nc >= width) continue;
            float distanceM = DISTANCE_PIXELS[k] * Math.max(1.0f, pixelSizeM);
            maximum = Math.max(maximum, Math.abs(surface[idx] - surface[nr * width + nc]) / distanceM);
        }
        return maximum;
    }

    private static float normalizedLoad(float flow) {
        return smoothRange(RILL_FLOW, MIN_VISIBLE_FLOW * 18.0f, flow);
    }

    private static float hermite(float p0, float m0, float p1, float m1, float t) {
        float t2 = t * t;
        float t3 = t2 * t;
        return (2.0f * t3 - 3.0f * t2 + 1.0f) * p0
                + (t3 - 2.0f * t2 + t) * m0
                + (-2.0f * t3 + 3.0f * t2) * p1
                + (t3 - t2) * m1;
    }

    /**
     * Production flood: identical algorithm and pop order to {@link #runPriorityFloodSequential},
     * but the frontier heap stores {@code (sortableFloatBits(filled) << 32) | cellIndex} packed
     * keys in a 4-ary {@link LongMinHeap}, so each heap comparison is one long compare with no
     * dependent loads into the 5M-element {@code filled[]} array (which is what dominated the
     * reference heap's cost). The packed key order equals {@code IntMinHeap}'s comparator
     * (priority, then index) exactly, so filled/downstream/order are bit-identical; verified by
     * {@link HydrologyFloodValidation}.
     */
    static PriorityFlood runPriorityFloodFast(float[] elevation, int height, int width) {
        int n = height * width;
        boolean[] visited = new boolean[n];
        float[] filled = new float[n];
        int[] downstream = new int[n];
        int[] order = new int[n];
        Arrays.fill(downstream, -1);
        FloodFrontier queue = new FloodFrontier();
        for (int r = 0; r < height; r++) {
            for (int c = 0; c < width; c++) {
                int idx = r * width + c;
                boolean edge = r == 0 || c == 0 || r == height - 1 || c == width - 1;
                boolean ocean = elevation[idx] <= SEA_LEVEL_METERS;
                if ((!edge && !ocean) || visited[idx]) continue;
                visited[idx] = true;
                filled[idx] = elevation[idx];
                queue.add(packFloodKey(elevation[idx], idx));
            }
        }
        int orderSize = 0;
        int lastRow = height - 1;
        int lastCol = width - 1;
        while (!queue.isEmpty()) {
            int idx = queue.pollIndex();
            order[orderSize++] = idx;
            // filled[idx] cannot change under us: idx is already visited, and only unvisited
            // neighbours are ever written, so hoisting the load out of the neighbour loop is exact.
            float here = filled[idx];
            int r = idx / width;
            int c = idx - r * width;
            if (r > 0 && r < lastRow && c > 0 && c < lastCol) {
                // Interior cell: all eight neighbours are in range and are exactly the k=0..7
                // indices in the same order, so the bounds checks and DR/DC loads are pure
                // overhead. This is the hottest loop in the flood.
                int up = idx - width;
                int down = idx + width;
                visitFloodNeighbor(up - 1, idx, here, elevation, filled, downstream, visited, queue);
                visitFloodNeighbor(up, idx, here, elevation, filled, downstream, visited, queue);
                visitFloodNeighbor(up + 1, idx, here, elevation, filled, downstream, visited, queue);
                visitFloodNeighbor(idx - 1, idx, here, elevation, filled, downstream, visited, queue);
                visitFloodNeighbor(idx + 1, idx, here, elevation, filled, downstream, visited, queue);
                visitFloodNeighbor(down - 1, idx, here, elevation, filled, downstream, visited, queue);
                visitFloodNeighbor(down, idx, here, elevation, filled, downstream, visited, queue);
                visitFloodNeighbor(down + 1, idx, here, elevation, filled, downstream, visited, queue);
            } else {
                for (int k = 0; k < 8; k++) {
                    int nr = r + DR[k];
                    int nc = c + DC[k];
                    if (nr < 0 || nr >= height || nc < 0 || nc >= width) continue;
                    visitFloodNeighbor(nr * width + nc, idx, here, elevation, filled, downstream, visited, queue);
                }
            }
        }
        return new PriorityFlood(filled, downstream, order, orderSize);
    }

    /**
     * Claims one unvisited neighbour for the flood. Split out of
     * {@link #runPriorityFloodFast} only so the interior and border paths can share it; the
     * body is the original loop body verbatim, {@link Math#max} included -- the ternary form
     * differs from it when {@code elevation[ni]} is NaN.
     */
    private static void visitFloodNeighbor(int ni, int idx, float here, float[] elevation, float[] filled,
                                           int[] downstream, boolean[] visited, FloodFrontier queue) {
        if (visited[ni]) return;
        visited[ni] = true;
        downstream[ni] = idx;
        float fill = Math.max(elevation[ni], here);
        filled[ni] = fill;
        queue.add(packFloodKey(fill, ni));
    }

    /**
     * Packs a priority and cell index into one long whose signed ordering equals
     * {@code (Float.compare(priority), then Integer.compare(index))}: the float bits are made
     * order-preserving under integer comparison (sign-magnitude to two's complement), and the
     * non-negative index occupies the low 32 bits.
     */
    private static long packFloodKey(float priority, int index) {
        int bits = Float.floatToIntBits(priority);
        bits ^= (bits >> 31) & 0x7FFFFFFF;
        return ((long) bits << 32) | (index & 0xFFFFFFFFL);
    }

    /**
     * Guard half-width, in ulps of the double result, around the float rounding boundary.
     *
     * <p>{@code sqrt(dx*dx + dy*dy)} is correctly rounded to a double, so it differs from the
     * infinitely precise hypotenuse by at most ~2.5 ulps for the operand range this class uses
     * (coordinate differences, so the squares are exact at &lt;=48 bits and the sum carries a
     * single 2^-53 relative rounding). A window of 2^20 ulps is 400000x that bound, so whenever
     * the two disagree about which float to round to, we are inside the window and fall back.</p>
     */
    private static final int HYPOT_GUARD_ULPS = 1 << 20;

    /**
     * Exactly {@code (float) Math.hypot(dx, dy)} for this class's operands, but computed with a
     * hardware sqrt except within {@link #HYPOT_GUARD_ULPS} of a float rounding boundary, where it
     * defers to {@link Math#hypot}. {@code Math.hypot} is a software routine an order of magnitude
     * slower than sqrt and it is called once per channel-disc cell, which is the single hottest
     * line in the river rasteriser.
     */
    static float hypotFloat(float dx, float dy) {
        double squared = (double) dx * dx + (double) dy * dy;
        double q = Math.sqrt(squared);
        int low = (int) (Double.doubleToRawLongBits(q) & 0x1FFFFFFFL);
        int delta = low - 0x10000000;
        if (delta > -HYPOT_GUARD_ULPS && delta < HYPOT_GUARD_ULPS) {
            return (float) Math.hypot(dx, dy);
        }
        return (float) q;
    }

    /**
     * Reference, single-threaded implementation. Kept for validation of
     * {@link #runPriorityFloodParallel} and {@link #runPriorityFloodFast};
     * {@link #build} no longer calls this directly.
     */
    static PriorityFlood runPriorityFloodSequential(float[] elevation, int height, int width) {
        int n = height * width;
        boolean[] visited = new boolean[n];
        float[] filled = new float[n];
        int[] downstream = new int[n];
        int[] order = new int[n];
        Arrays.fill(downstream, -1);
        IntMinHeap queue = new IntMinHeap(filled, n, height, width);
        for (int r = 0; r < height; r++) {
            for (int c = 0; c < width; c++) {
                int idx = r * width + c;
                boolean edge = r == 0 || c == 0 || r == height - 1 || c == width - 1;
                boolean ocean = elevation[idx] <= SEA_LEVEL_METERS;
                if ((!edge && !ocean) || visited[idx]) continue;
                visited[idx] = true;
                filled[idx] = elevation[idx];
                queue.add(idx);
            }
        }
        int orderSize = 0;
        while (!queue.isEmpty()) {
            int idx = queue.poll();
            order[orderSize++] = idx;
            int r = idx / width;
            int c = idx - r * width;
            for (int k = 0; k < 8; k++) {
                int nr = r + DR[k];
                int nc = c + DC[k];
                if (nr < 0 || nr >= height || nc < 0 || nc >= width) continue;
                int ni = nr * width + nc;
                if (visited[ni]) continue;
                visited[ni] = true;
                downstream[ni] = idx;
                filled[ni] = Math.max(elevation[ni], filled[idx]);
                queue.add(ni);
            }
        }
        return new PriorityFlood(filled, downstream, order, orderSize);
    }

    private static final int MIN_STRIP_ROWS = 64;

    /**
     * Fixed cap on row strips for the parallel flood. Deliberately not derived from the worker
     * count: the strip decomposition affects drainage tie-breaking in flat regions, so deriving
     * it from available CPUs would make world generation machine-dependent. With a fixed cap the
     * same grid always decomposes identically; machines with fewer cores simply process the
     * strips with less parallelism.
     */
    private static final int MAX_FLOOD_STRIPS = 16;

    /**
     * Row blocks the flat-identification pass splits into. Fixed rather than CPU-derived so the
     * flat numbering -- and therefore the generated drainage -- is the same on every machine.
     */
    private static final int MAX_FLAT_BLOCKS = 64;


    /**
     * Replaces the drainage directions the flood assigned inside flat surfaces.
     *
     * <p>Priority-flood gives every cell the neighbour that first reached it, which on a surface
     * of exactly equal values is decided purely by the heap's tie-break -- the cell index. The
     * frontier then sweeps row-major, so a flat drains along its rows: accumulation piles into a
     * handful of dead-straight, evenly spaced parallel lines that the channel pass rasterises as
     * rivers. Lake surfaces are exactly flat by construction (one depression fills to exactly one
     * spill value), so any terrain with lakes or filled basins grows these.
     *
     * <p>This is the flat-resolution scheme of Barnes, Lehman &amp; Mulla (2014): build two
     * breadth-first distance fields inside each flat -- one from the edges where it spills out,
     * one from the edges where higher ground drains in -- and route each cell to the neighbour
     * lowest on a potential combining them, {@code 3 * spillDistance - inflowDistance}. Flow then
     * heads for the spill point while preferring the line furthest from wherever higher ground
     * pours in, which is the way water actually crosses a pan.
     *
     * <p>The filled surface is untouched; only {@code downstream} and the traversal order change,
     * and only for cells the flood routed sideways along a flat rather than downhill. Every
     * rewritten link points either out of the flat to strictly lower ground or to a strictly
     * smaller {@code (potential, index)} pair within it, so the result stays acyclic.
     */
    static void resolveFlatDrainage(float[] elevation, PriorityFlood flood, int height, int width) {
        float[] filled = flood.filledSurface();
        int[] downstream = flood.downstream();
        int n = height * width;

        // Flat identification, in two parallel row-block passes with a sequential prefix between
        // them. flatId numbering is defined as "ascending cell index over flat cells"; contiguous
        // row blocks taken in ascending block order, offset by the exclusive prefix of their
        // counts, reproduce exactly that enumeration for any block count, so the numbering is
        // independent of how the work is split. hasNeighborAtSameLevel is a pure read of `filled`.
        // The block count is derived from the grid, never from the CPU count, so the result is
        // machine-independent like the rest of the pipeline.
        int[] flatId = new int[n];
        int blocks = Math.max(1, Math.min(MAX_FLAT_BLOCKS, height / 8));
        int[] blockRowStart = new int[blocks + 1];
        for (int b = 0; b <= blocks; b++) blockRowStart[b] = (int) ((long) height * b / blocks);
        int[] blockCount = new int[blocks];
        HydrologyParallel.forEachTask(blocks, b -> {
            int count = 0;
            int to = blockRowStart[b + 1] * width;
            for (int idx = blockRowStart[b] * width; idx < to; idx++) {
                boolean flat = elevation[idx] > SEA_LEVEL_METERS
                        && hasNeighborAtSameLevel(filled, idx, height, width);
                flatId[idx] = flat ? 1 : -1;
                if (flat) count++;
            }
            blockCount[b] = count;
        });
        int[] blockBase = new int[blocks + 1];
        for (int b = 0; b < blocks; b++) blockBase[b + 1] = blockBase[b] + blockCount[b];
        int flatCount = blockBase[blocks];
        if (flatCount == 0) return;

        int[] flatCell = new int[flatCount];
        HydrologyParallel.forEachTask(blocks, b -> {
            int at = blockBase[b];
            int to = blockRowStart[b + 1] * width;
            for (int idx = blockRowStart[b] * width; idx < to; idx++) {
                if (flatId[idx] > 0) {
                    flatCell[at] = idx;
                    flatId[idx] = at++;
                }
            }
        });

        // Seed detection for both distance fields in one parallel 8-neighbour sweep. The original
        // per-field loops each asked "is there any in-range neighbour strictly lower / strictly
        // higher than me"; both answers come out of the same sweep, and both are pure functions of
        // (filled, flatCell[f]).
        boolean[] seedSpill = new boolean[flatCount];
        boolean[] seedInflow = new boolean[flatCount];
        HydrologyParallel.forEachIndex(0, flatCount, f -> {
            int idx = flatCell[f];
            int r = idx / width;
            int c = idx - r * width;
            float here = filled[idx];
            boolean lower = false;
            boolean higher = false;
            for (int k = 0; k < 8; k++) {
                int nr = r + DR[k];
                int nc = c + DC[k];
                if (nr < 0 || nr >= height || nc < 0 || nc >= width) continue;
                float neighbor = filled[nr * width + nc];
                if (neighbor < here) lower = true;
                else if (neighbor > here) higher = true;
            }
            seedSpill[f] = lower;
            seedInflow[f] = higher;
        });

        // The two breadth-first passes write disjoint arrays and read only immutable inputs, so
        // running them at the same time cannot make them interact. Each stays single-threaded and
        // FIFO internally, which is what keeps its hop counts exact.
        int[] distanceToSpill = new int[flatCount];
        int[] distanceFromInflow = new int[flatCount];
        HydrologyParallel.forEachTask(2, s -> spreadFlatDistance(filled, flatId, flatCell,
                s == 0 ? distanceToSpill : distanceFromInflow,
                s == 0 ? seedSpill : seedInflow, height, width));

        // The weights are what make this safe rather than merely plausible. Neighbouring cells'
        // distances differ by at most one step each, so giving the spill distance a weight of 3
        // leaves it dominant over both the inflow term and the jitter combined: any cell still
        // short of the spill edge is guaranteed a strictly lower-potential neighbour closer to it.
        // Every flat cell therefore has a descending path out, which is what rules out cycles and
        // interior sinks -- weighting the inflow term higher instead pools flow in the middle of
        // the flat and erases the river through it.
        //
        // The inflow term then only breaks ties between cells equally far from the spill,
        // preferring the one furthest from where higher ground drains in, so channels favour the
        // flat's medial axis. Both distances are breadth-first hop counts whose iso-lines are
        // octagons rather than circles, so each potential also carries a sub-step jitter keyed to
        // the cell's coordinates: too small to reorder the gradient, big enough to keep the
        // metric's diagonal seams from becoming channels in their own right.
        int[] potential = new int[flatCount];
        HydrologyParallel.forEachIndex(0, flatCount, f -> {
            if (distanceToSpill[f] == UNREACHABLE) return;
            int idx = flatCell[f];
            int inflow = distanceFromInflow[f] == UNREACHABLE ? 0 : distanceFromInflow[f];
            int r = idx / width;
            potential[f] = FLAT_POTENTIAL_STEPS * (3 * distanceToSpill[f] - inflow)
                    + flatJitter(r, idx - r * width);
        });

        // No sort. The assignment below reads only immutable arrays plus downstream[idx], and
        // writes only downstream[idx]; flatCell is injective, so no two iterations touch the same
        // cell and none can observe another's write. The acyclicity test compares the immutable
        // `potential` values, never a loop position, so the ordering the counting sort used to
        // impose was never load-bearing -- it only made the "strictly earlier" test look like a
        // statement about visit order.
        HydrologyParallel.forEachIndex(0, flatCount, f -> {
            if (distanceToSpill[f] == UNREACHABLE) return;
            int idx = flatCell[f];
            int current = downstream[idx];
            // Only sideways links are the problem. A cell the flood already sent downhill, and a
            // root, are both left exactly as they were: this pass must not become a second,
            // weaker flow router for terrain that never needed one.
            if (current < 0 || filled[current] < filled[idx]) return;

            int spill = lowestLowerNeighbor(filled, idx, height, width);
            if (spill >= 0) {
                downstream[idx] = spill;
                return;
            }
            int best = -1;
            int bestPotential = 0;
            int r = idx / width;
            int c = idx - r * width;
            for (int k = 0; k < 8; k++) {
                int nr = r + DR[k];
                int nc = c + DC[k];
                if (nr < 0 || nr >= height || nc < 0 || nc >= width) continue;
                int ni = nr * width + nc;
                int nf = flatId[ni];
                if (nf < 0 || filled[ni] != filled[idx] || distanceToSpill[nf] == UNREACHABLE) continue;
                // Strictly earlier in the sort order, which is what makes the result acyclic.
                if (potential[nf] > potential[f] || (potential[nf] == potential[f] && ni >= idx)) continue;
                if (best < 0 || potential[nf] < bestPotential
                        || (potential[nf] == bestPotential && ni < best)) {
                    best = ni;
                    bestPotential = potential[nf];
                }
            }
            // Keeping the flood's link when nothing better exists matters: dropping it would turn
            // the cell into a root and silently truncate every river draining through it.
            if (best >= 0) downstream[idx] = best;
        });

        flood.setOrderSize(buildTopologicalOrder(downstream, n, flood.order()));
    }

    /**
     * A flat cell no breadth-first pass reached. For the spill distance this means the flat has no
     * way out at all, which only happens against the domain edge; those cells keep the flood's own
     * links rather than being rerouted into a sink.
     */
    private static final int UNREACHABLE = Integer.MAX_VALUE;

    /** Sub-step spread of the flat potential's jitter. */
    private static final int FLAT_POTENTIAL_STEPS = 24;

    /** Deterministic per-cell jitter in {@code [0, FLAT_POTENTIAL_STEPS)}; world seed independent
     * so a flat resolves the same way wherever its tile boundaries happen to fall. */
    private static int flatJitter(int row, int col) {
        int h = row * 0x27D4EB2D + col * 0x165667B1;
        h ^= h >>> 15;
        h *= 0x2545F491;
        h ^= h >>> 13;
        return (h >>> 8) % FLAT_POTENTIAL_STEPS;
    }

    private static boolean hasNeighborAtSameLevel(float[] filled, int idx, int height, int width) {
        int r = idx / width;
        int c = idx - r * width;
        for (int k = 0; k < 8; k++) {
            int nr = r + DR[k];
            int nc = c + DC[k];
            if (nr < 0 || nr >= height || nc < 0 || nc >= width) continue;
            if (filled[nr * width + nc] == filled[idx]) return true;
        }
        return false;
    }

    /** The lowest strictly-lower neighbour, i.e. where this cell spills out of its flat. */
    private static int lowestLowerNeighbor(float[] filled, int idx, int height, int width) {
        int r = idx / width;
        int c = idx - r * width;
        int best = -1;
        for (int k = 0; k < 8; k++) {
            int nr = r + DR[k];
            int nc = c + DC[k];
            if (nr < 0 || nr >= height || nc < 0 || nc >= width) continue;
            int ni = nr * width + nc;
            if (filled[ni] >= filled[idx]) continue;
            if (best < 0 || filled[ni] < filled[best]) best = ni;
        }
        return best;
    }

    /**
     * Breadth-first distance across each flat from its spill edges ({@code towardsSpill}) or from
     * the edges higher ground drains into. Steps never leave a cell's own level, so each flat is
     * measured independently without a separate component search.
     */
    private static void spreadFlatDistance(float[] filled, int[] flatId, int[] flatCell,
                                          int[] distance, boolean[] seeds, int height, int width) {
        int flatCount = flatCell.length;
        Arrays.fill(distance, UNREACHABLE);
        int[] queue = new int[flatCount];
        int head = 0;
        int tail = 0;
        for (int f = 0; f < flatCount; f++) {
            if (seeds[f]) {
                distance[f] = 0;
                queue[tail++] = f;
            }
        }
        while (head < tail) {
            int f = queue[head++];
            int idx = flatCell[f];
            int r = idx / width;
            int c = idx - r * width;
            for (int k = 0; k < 8; k++) {
                int nr = r + DR[k];
                int nc = c + DC[k];
                if (nr < 0 || nr >= height || nc < 0 || nc >= width) continue;
                int ni = nr * width + nc;
                int nf = flatId[ni];
                if (nf < 0 || filled[ni] != filled[idx]) continue;
                if (distance[nf] != UNREACHABLE) continue;
                distance[nf] = distance[f] + 1;
                queue[tail++] = nf;
            }
        }
    }

    private static boolean isTrueSeed(int r, int c, int height, int width, float elevationValue) {
        return r == 0 || c == 0 || r == height - 1 || c == width - 1 || elevationValue <= SEA_LEVEL_METERS;
    }

    /**
     * Flood plus flat drainage, as a unit. Reused by {@link CoarseDrainageProvider} for the coarse
     * pass so both resolutions share the exact same drainage guarantees.
     *
     * <p>Uses {@link #runPriorityFloodFast}, which reproduces {@link #runPriorityFloodSequential}
     * exactly -- filled surface, {@code downstream} and order alike. {@link
     * #runPriorityFloodParallel} must not be used here: it agrees on the filled surface but leaves
     * roughly two thirds of land cells with no {@code downstream} link at all (measured 65% on real
     * terrain, 42-74% on synthetic), so flow never accumulates through them and rivers break off
     * mid-channel. Fast costs nothing for that correctness -- 0.53s against parallel's 0.41s on a
     * 2304x2304 window, against ~23s for the whole tile.</p>
     */
    /**
     * {@code -Dtd.floodCheck=true}: also run the sequential flood and compare every output array
     * with the reconstruction, logging any difference. For validation runs only (doubles the cost).
     */
    private static final boolean FLOOD_CHECK = Boolean.getBoolean("td.floodCheck");
    /** {@code -Dtd.sequentialFlood=true} forces the heap flood (for A/B timing). */
    private static final boolean FORCE_SEQUENTIAL_FLOOD = Boolean.getBoolean("td.sequentialFlood");

    static PriorityFlood runDrainage(float[] elevation, int height, int width) {
        long t0 = System.nanoTime();
        // Same filled surface, downstream links and pop order as runPriorityFloodFast, bit for
        // bit (see FloodReconstruction); null only for NaN elevations.
        PriorityFlood flood = FORCE_SEQUENTIAL_FLOOD ? null
                : FloodReconstruction.run(elevation, height, width, SEA_LEVEL_METERS);
        if (flood == null) flood = runPriorityFloodFast(elevation, height, width);
        long t1 = System.nanoTime();
        if (FLOOD_CHECK && !FORCE_SEQUENTIAL_FLOOD) {
            String difference = FloodReconstructionCheck.compare(runPriorityFloodFast(elevation, height, width), flood);
            if (difference != null) {
                LOG.error("Flood reconstruction differs from the sequential flood: {}", difference);
            } else {
                LOG.info("Flood reconstruction matches the sequential flood exactly (n={})", elevation.length);
            }
        }
        resolveFlatDrainage(elevation, flood, height, width);
        long t2 = System.nanoTime();
        LOG.info("FluvialRiverNetwork.runDrainage n={} phases (ms): flood={} flatDrainage={}",
                elevation.length, millis(t0, t1), millis(t1, t2));
        return flood;
    }

    /**
     * Parallel priority-flood via row-strip domain decomposition, in four phases:
     *
     * <p><b>1.</b> Every strip is flooded independently in parallel using only true seeds (each
     * strip's own left/right columns always qualify -- a row-strip spans the full width -- so
     * this alone is already exact for any cell whose true optimum doesn't need to leave its
     * strip). This gives a safe, non-circular baseline for every cell, including border cells.
     *
     * <p><b>2.</b> Each strip builds a <em>boundary dendrogram</em> in parallel: a union-find
     * sweep over the strip's cells in increasing (elevation, index) order, recording a merge
     * node whenever two components that each contain a cut-row cell unite. By the minimum
     * spanning tree minimax-path property (an MST path is a bottleneck-optimal path for
     * <em>every</em> pair -- the single-linkage dendrogram is exactly the MST's merge tree),
     * the elevation of the lowest common ancestor of two cut-row cells in this tree equals the
     * true bottleneck cost of the best path between them through the strip's interior. This
     * replaces an earlier virtual "pass-through node" shortcut based on a single-source flood
     * tree, which lacked the all-pairs property (disproved empirically by MstTheoremCheck) and
     * also ignored re-entrant paths through the outermost strips. It is the same mathematical
     * object as the watershed spillover graph in Barnes (2016), "Parallel Priority-Flood
     * depression filling for trillion cell digital elevation models", specialized to give
     * pairwise boundary transitions directly.
     *
     * <p><b>3.</b> The boundary cells of every cut, together with all dendrogram merge nodes,
     * form a graph solved with an ordinary priority-flood -- reusing {@link IntMinHeap} with
     * lazy deletion (a node can be pushed more than once; only its first pop, which is
     * necessarily its true minimum, is acted on) -- seeded from phase 1's baseline. Edges are
     * the real grid edges crossing each cut, plus the dendrogram tree edges: entering a node
     * costs {@code max(currentValue, nodeElevation)}, where a merge node's elevation is its
     * merge height and a leaf's is its cell elevation. A path leaf-up-to-LCA-down-to-leaf
     * therefore accumulates exactly the pairwise bottleneck. Because every node is finalized
     * exactly once, in increasing cost order, no cyclic reinforcement between adjacent strips
     * is possible.
     *
     * <p><b>4.</b> Every strip re-floods in parallel, seeding true seeds plus phase 3's resolved
     * boundary values -- except a boundary cell whose best value arrived through the dendrogram
     * (through-strip), which is left unseeded and instead rediscovered by ordinary propagation
     * from its same-strip source seeds. This sidesteps reconstructing the geometric path by
     * hand: the flood's own propagation finds it, and assigns those cells an interior-consistent
     * downstream link in the process.
     *
     * <p><b>Not fit for use, and not used.</b> The claim below -- that it differs from
     * {@link #runPriorityFloodSequential} only in tie-breaking across flat lake surfaces -- holds
     * for the filled surface but not for {@code downstream}: this leaves 42-74% of interior land
     * cells with {@code downstream == -1}, against zero for the sequential and fast floods, which
     * severs flow accumulation and fragments the river network. {@link #runDrainage} therefore
     * calls {@link #runPriorityFloodFast}. Kept only so {@link HydrologyFloodValidation} can keep
     * measuring it.
     *
     * <p>The one behavioral difference from {@link #runPriorityFloodSequential} is in perfectly
     * flat filled regions (lake surfaces): when several neighbors tie for the minimum crossing
     * cost, this may pick a different (still valid) one than the single global heap's tie-breaking
     * would have, so the specific drainage path through a flat surface can differ. Filled values
     * never differ (all operations are max/min compositions of elevations -- no arithmetic).
     * See {@code HydrologyProvider.ALGORITHM_VERSION}, bumped alongside this change.
     */
    static PriorityFlood runPriorityFloodParallel(float[] elevation, int height, int width) {
        int n = height * width;
        int stripCount = Math.max(1, Math.min(MAX_FLOOD_STRIPS, height / MIN_STRIP_ROWS));

        int[] stripStart = new int[stripCount + 1];
        for (int i = 0; i <= stripCount; i++) {
            stripStart[i] = (int) ((long) height * i / stripCount);
        }

        // Phase 1: true-seeds-only baseline, every strip independent and parallel.
        boolean[] baseVisited = new boolean[n];
        float[] baseFilled = new float[n];
        int[] baseDownstream = new int[n];
        Arrays.fill(baseDownstream, -1);
        HydrologyParallel.forEachTask(stripCount, s -> floodStrip(
                elevation, height, width, stripStart[s], stripStart[s + 1], true, null, null,
                baseVisited, baseFilled, baseDownstream, null));

        if (stripCount == 1) {
            int[] order = new int[n];
            int orderSize = buildTopologicalOrder(baseDownstream, n, order);
            return new PriorityFlood(baseFilled, baseDownstream, order, orderSize);
        }

        int cuts = stripCount - 1;

        // Boundary node layout: per cut, width "above" nodes then width "below" nodes.
        int totalBoundaryNodes = cuts * 2 * width;
        int[] boundaryCellOf = new int[totalBoundaryNodes];
        int[] cellToBoundaryNode = new int[n];
        Arrays.fill(cellToBoundaryNode, -1);
        int nodeIdx = 0;
        for (int cut = 0; cut < cuts; cut++) {
            int aboveRow = stripStart[cut + 1] - 1;
            int belowRow = stripStart[cut + 1];
            for (int c = 0; c < width; c++) {
                int cell = aboveRow * width + c;
                boundaryCellOf[nodeIdx] = cell;
                cellToBoundaryNode[cell] = nodeIdx;
                nodeIdx++;
            }
            for (int c = 0; c < width; c++) {
                int cell = belowRow * width + c;
                boundaryCellOf[nodeIdx] = cell;
                cellToBoundaryNode[cell] = nodeIdx;
                nodeIdx++;
            }
        }

        // Phase 2: per-strip boundary dendrograms (exact through-strip bottlenecks).
        // The shared union-find arrays are safe: strips' row ranges are disjoint.
        StripDendrogram[] dendrograms = new StripDendrogram[stripCount];
        int[] unionParent = new int[n];
        int[] unionTreeNode = new int[n];
        int[] fStripStartDen = stripStart;
        HydrologyParallel.forEachTask(stripCount, s -> dendrograms[s] = buildStripDendrogram(
                elevation, width, fStripStartDen[s], fStripStartDen[s + 1],
                s > 0 ? width : 0, s < stripCount - 1 ? width : 0,
                cellToBoundaryNode, unionParent, unionTreeNode));

        // Assign merge nodes global ids after the boundary nodes and flatten the trees.
        int totalMergeNodes = 0;
        for (StripDendrogram dendrogram : dendrograms) totalMergeNodes += dendrogram.mergeCount;
        int totalNodes = totalBoundaryNodes + totalMergeNodes;
        int[] treeParent = new int[totalNodes];
        Arrays.fill(treeParent, -1);
        float[] mergeElevation = new float[totalMergeNodes];
        int[] mergeChildA = new int[totalMergeNodes];
        int[] mergeChildB = new int[totalMergeNodes];
        int mergeOffset = 0;
        for (StripDendrogram dendrogram : dendrograms) {
            int stripBase = totalBoundaryNodes + mergeOffset;
            for (int m = 0; m < dendrogram.mergeCount; m++) {
                mergeElevation[mergeOffset + m] = dendrogram.mergeElev[m];
                int childA = StripDendrogram.toGlobal(dendrogram.childA[m], stripBase);
                int childB = StripDendrogram.toGlobal(dendrogram.childB[m], stripBase);
                mergeChildA[mergeOffset + m] = childA;
                mergeChildB[mergeOffset + m] = childB;
                treeParent[childA] = stripBase + m;
                treeParent[childB] = stripBase + m;
            }
            mergeOffset += dendrogram.mergeCount;
        }

        // Phase 3: solve the boundary+dendrogram graph exactly via an ordinary priority-flood.
        float[] boundaryFilled = new float[totalNodes];
        // -1 = own baseline (phase 1) is already optimal; -2 = through-strip via the dendrogram
        // (left unseeded in phase 4 and rediscovered by propagation); >=0 = the specific
        // cross-cut neighbor cell that provided this value. Merge-node entries are unused.
        int[] boundaryFromCell = new int[totalNodes];
        Arrays.fill(boundaryFromCell, -1);
        boolean[] boundaryFinal = new boolean[totalNodes];
        for (int node = 0; node < totalBoundaryNodes; node++) {
            boundaryFilled[node] = baseFilled[boundaryCellOf[node]];
        }
        for (int node = totalBoundaryNodes; node < totalNodes; node++) {
            boundaryFilled[node] = Float.POSITIVE_INFINITY;
        }
        // Lazy-deletion Dijkstra over immutable (value, node) packed keys: a node is pushed
        // again each time it improves and only its first (minimal) pop is acted on. The keys
        // MUST be snapshots -- a heap that reads priorities live from boundaryFilled (as
        // IntMinHeap does) silently corrupts its invariant when a value decreases after
        // insertion, which was observed to finalize nodes out of order.
        LongMinHeap boundaryQueue = new LongMinHeap(Math.max(1024, totalNodes), Integer.MAX_VALUE);
        for (int node = 0; node < totalBoundaryNodes; node++) {
            boundaryQueue.add(packFloodKey(boundaryFilled[node], node));
        }

        while (!boundaryQueue.isEmpty()) {
            int node = (int) boundaryQueue.poll();
            if (boundaryFinal[node]) continue;
            boundaryFinal[node] = true;
            float value = boundaryFilled[node];

            if (node >= totalBoundaryNodes) {
                // Merge node: relax both children (descending the tree toward other leaves).
                int mergeIdx = node - totalBoundaryNodes;
                relaxTreeNode(mergeChildA[mergeIdx], value, totalBoundaryNodes, boundaryCellOf,
                        elevation, mergeElevation, boundaryFilled, boundaryFromCell, boundaryFinal, boundaryQueue);
                relaxTreeNode(mergeChildB[mergeIdx], value, totalBoundaryNodes, boundaryCellOf,
                        elevation, mergeElevation, boundaryFilled, boundaryFromCell, boundaryFinal, boundaryQueue);
            } else {
                // Real boundary cell: relax direct cross-cut grid neighbors.
                int cell = boundaryCellOf[node];
                int c = cell - (cell / width) * width;
                int cut = nodeCutIndex(node, width);
                boolean above = isAboveNode(node, width);
                int otherRow = above ? stripStart[cut + 1] : stripStart[cut + 1] - 1;

                for (int dc = -1; dc <= 1; dc++) {
                    int nc = c + dc;
                    if (nc < 0 || nc >= width) continue;
                    int neighborCell = otherRow * width + nc;
                    int neighborNode = cellToBoundaryNode[neighborCell];
                    if (neighborNode < 0 || boundaryFinal[neighborNode]) continue;
                    float candidate = Math.max(elevation[neighborCell], value);
                    if (candidate < boundaryFilled[neighborNode]) {
                        boundaryFilled[neighborNode] = candidate;
                        boundaryFromCell[neighborNode] = cell;
                        boundaryQueue.add(packFloodKey(candidate, neighborNode));
                    }
                }
            }

            // Ascend the dendrogram (both leaves and merge nodes have a parent merge node).
            int parent = treeParent[node];
            if (parent >= 0 && !boundaryFinal[parent]) {
                float candidate = Math.max(value, mergeElevation[parent - totalBoundaryNodes]);
                if (candidate < boundaryFilled[parent]) {
                    boundaryFilled[parent] = candidate;
                    boundaryQueue.add(packFloodKey(candidate, parent));
                }
            }
        }

        // Phase 4: final re-flood per strip using phase 3's resolved boundary values, parallel.
        // Dendrogram-sourced (-2) columns are left unseeded: their optimal path runs through
        // their own strip's interior from other (seeded) boundary cells, so ordinary
        // propagation rediscovers both their value and an interior-consistent downstream link.
        float[][] finalTopSeed = new float[stripCount][];
        float[][] finalBottomSeed = new float[stripCount][];
        for (int s = 0; s < stripCount; s++) {
            if (s > 0) {
                finalTopSeed[s] = new float[width];
                int belowNodeBase = (s - 1) * 2 * width + width;
                for (int c = 0; c < width; c++) {
                    int node = belowNodeBase + c;
                    finalTopSeed[s][c] = boundaryFromCell[node] == -2 ? Float.POSITIVE_INFINITY : boundaryFilled[node];
                }
            }
            if (s < stripCount - 1) {
                finalBottomSeed[s] = new float[width];
                int aboveNodeBase = s * 2 * width;
                for (int c = 0; c < width; c++) {
                    int node = aboveNodeBase + c;
                    finalBottomSeed[s][c] = boundaryFromCell[node] == -2 ? Float.POSITIVE_INFINITY : boundaryFilled[node];
                }
            }
        }

        boolean[] visited = new boolean[n];
        float[] filled = new float[n];
        int[] downstream = new int[n];
        Arrays.fill(downstream, -1);
        int[] fStripStart2 = stripStart;
        float[][] fFinalTopSeed = finalTopSeed;
        float[][] fFinalBottomSeed = finalBottomSeed;
        HydrologyParallel.forEachTask(stripCount, s -> floodStrip(
                elevation, height, width, fStripStart2[s], fStripStart2[s + 1], true,
                fFinalTopSeed[s], fFinalBottomSeed[s], visited, filled, downstream, null));

        for (int cut = 0; cut < cuts; cut++) {
            int aboveRow = stripStart[cut + 1] - 1;
            int belowRow = stripStart[cut + 1];
            for (int c = 0; c < width; c++) {
                int aboveCell = aboveRow * width + c;
                if (!isTrueSeed(aboveRow, c, height, width, elevation[aboveCell])) {
                    int from = boundaryFromCell[cellToBoundaryNode[aboveCell]];
                    if (from != -2) downstream[aboveCell] = from >= 0 ? from : baseDownstream[aboveCell];
                }
                int belowCell = belowRow * width + c;
                if (!isTrueSeed(belowRow, c, height, width, elevation[belowCell])) {
                    int from = boundaryFromCell[cellToBoundaryNode[belowCell]];
                    if (from != -2) downstream[belowCell] = from >= 0 ? from : baseDownstream[belowCell];
                }
            }
        }

        int[] order = new int[n];
        int orderSize = buildTopologicalOrder(downstream, n, order);
        return new PriorityFlood(filled, downstream, order, orderSize);
    }

    /** Node layout: per cut, {@code width} "above" nodes followed by {@code width} "below" nodes. */
    private static int nodeCutIndex(int node, int width) {
        return node / (2 * width);
    }

    private static boolean isAboveNode(int node, int width) {
        return (node % (2 * width)) < width;
    }

    /**
     * Floods rows [rowStart, rowEnd) only; never crosses into a neighboring strip.
     *
     * @param includeTrueSeeds whether ordinary border/ocean cells (see {@link #isTrueSeed}) seed
     *                         the flood; {@code false} restricts seeding to the provided
     *                         top/bottom seed rows only.
     * @param originTag        if non-null, receives -- for every visited cell -- the column of the
     *                         top/bottom-row seed its flood chain originated from. Unused by the
     *                         current phases; kept for diagnostic reuse.
     */
    private static void floodStrip(float[] elevation, int height, int width, int rowStart, int rowEnd,
                                    boolean includeTrueSeeds, float[] topSeedValues, float[] bottomSeedValues,
                                    boolean[] visited, float[] filled, int[] downstream, int[] originTag) {
        LongMinHeap queue = new LongMinHeap(Math.max(1024, 4 * ((rowEnd - rowStart) + width)),
                (rowEnd - rowStart) * width);
        for (int r = rowStart; r < rowEnd; r++) {
            for (int c = 0; c < width; c++) {
                int idx = r * width + c;
                boolean seed = includeTrueSeeds && isTrueSeed(r, c, height, width, elevation[idx]);
                float seedValue = elevation[idx];
                if (!seed && r == rowStart && topSeedValues != null && Float.isFinite(topSeedValues[c])) {
                    seed = true;
                    seedValue = topSeedValues[c];
                }
                if (!seed && r == rowEnd - 1 && bottomSeedValues != null && Float.isFinite(bottomSeedValues[c])) {
                    seed = true;
                    seedValue = bottomSeedValues[c];
                }
                if (!seed) continue;
                visited[idx] = true;
                filled[idx] = seedValue;
                if (originTag != null) originTag[idx] = c;
                queue.add(packFloodKey(seedValue, idx));
            }
        }
        while (!queue.isEmpty()) {
            int idx = (int) queue.poll();
            int r = idx / width;
            int c = idx - r * width;
            for (int k = 0; k < 8; k++) {
                int nr = r + DR[k];
                int nc = c + DC[k];
                if (nr < rowStart || nr >= rowEnd || nc < 0 || nc >= width) continue;
                int ni = nr * width + nc;
                if (visited[ni]) continue;
                visited[ni] = true;
                downstream[ni] = idx;
                float fill = Math.max(elevation[ni], filled[idx]);
                filled[ni] = fill;
                if (originTag != null) originTag[ni] = originTag[idx];
                queue.add(packFloodKey(fill, ni));
            }
        }
    }

    /**
     * Per-strip single-linkage merge tree over the strip's cut-row cells. Children encode:
     * {@code >= 0} a global boundary node id (leaf), {@code <= -2} a local merge node
     * {@code -(m + 2)}; -1 means none.
     */
    private static final class StripDendrogram {
        static final StripDendrogram EMPTY = new StripDendrogram(new float[0], new int[0], new int[0], 0);

        final float[] mergeElev;
        final int[] childA;
        final int[] childB;
        final int mergeCount;

        StripDendrogram(float[] mergeElev, int[] childA, int[] childB, int mergeCount) {
            this.mergeElev = mergeElev;
            this.childA = childA;
            this.childB = childB;
            this.mergeCount = mergeCount;
        }

        static int toGlobal(int encodedChild, int stripBase) {
            return encodedChild >= 0 ? encodedChild : stripBase + (-encodedChild - 2);
        }
    }

    /**
     * Union-find sweep over one strip's cells in increasing (elevation, index) order. A merge
     * node is recorded at the activating cell's elevation whenever two components that each
     * already contain a cut-row cell unite; by the MST minimax-path property that elevation is
     * the exact bottleneck cost between any leaf of one component and any leaf of the other.
     * The sweep stops as soon as every cut-row cell is activated and connected.
     *
     * @param unionParent  shared scratch (strip row ranges are disjoint): union-find parent
     *                     per cell, -1 = not yet activated
     * @param unionTreeNode shared scratch: for a union-find root, its component's current tree
     *                      node in {@link StripDendrogram} child encoding (-1 = no leaf yet)
     */
    private static StripDendrogram buildStripDendrogram(float[] elevation, int width,
                                                        int rowStart, int rowEnd,
                                                        int topLeafCount, int bottomLeafCount,
                                                        int[] cellToBoundaryNode,
                                                        int[] unionParent, int[] unionTreeNode) {
        int leafCount = topLeafCount + bottomLeafCount;
        if (leafCount == 0) {
            return StripDendrogram.EMPTY;
        }
        int base = rowStart * width;
        int stripCells = (rowEnd - rowStart) * width;

        long[] sweepOrder = new long[stripCells];
        for (int i = 0; i < stripCells; i++) {
            int idx = base + i;
            sweepOrder[i] = packFloodKey(elevation[idx], idx);
        }
        Arrays.sort(sweepOrder);

        Arrays.fill(unionParent, base, base + stripCells, -1);
        Arrays.fill(unionTreeNode, base, base + stripCells, -1);

        float[] mergeElev = new float[Math.max(1, leafCount - 1)];
        int[] childA = new int[mergeElev.length];
        int[] childB = new int[mergeElev.length];
        int mergeCount = 0;
        int bearingComponents = 0;
        int activatedLeaves = 0;

        for (int i = 0; i < stripCells; i++) {
            int idx = (int) sweepOrder[i];
            unionParent[idx] = idx;
            int leafNode = cellToBoundaryNode[idx];
            if (leafNode >= 0) {
                unionTreeNode[idx] = leafNode;
                bearingComponents++;
                activatedLeaves++;
            }
            int r = idx / width;
            int c = idx - r * width;
            for (int k = 0; k < 8; k++) {
                int nr = r + DR[k];
                int nc = c + DC[k];
                if (nr < rowStart || nr >= rowEnd || nc < 0 || nc >= width) continue;
                int ni = nr * width + nc;
                if (unionParent[ni] < 0) continue;
                int rootA = findUnionRoot(unionParent, idx);
                int rootB = findUnionRoot(unionParent, ni);
                if (rootA == rootB) continue;
                int treeA = unionTreeNode[rootA];
                int treeB = unionTreeNode[rootB];
                unionParent[rootB] = rootA;
                if (treeA != -1 && treeB != -1) {
                    mergeElev[mergeCount] = elevation[idx];
                    childA[mergeCount] = treeA;
                    childB[mergeCount] = treeB;
                    unionTreeNode[rootA] = -(mergeCount + 2);
                    mergeCount++;
                    bearingComponents--;
                } else if (treeB != -1) {
                    unionTreeNode[rootA] = treeB;
                }
            }
            if (activatedLeaves == leafCount && bearingComponents <= 1) {
                break;
            }
        }
        return new StripDendrogram(mergeElev, childA, childB, mergeCount);
    }

    private static int findUnionRoot(int[] unionParent, int cell) {
        int root = cell;
        while (unionParent[root] != root) {
            unionParent[root] = unionParent[unionParent[root]];
            root = unionParent[root];
        }
        return root;
    }

    /** Relax one dendrogram child during the phase-3 solve (descending toward other leaves). */
    private static void relaxTreeNode(int target, float sourceValue, int totalBoundaryNodes,
                                      int[] boundaryCellOf, float[] elevation, float[] mergeElevation,
                                      float[] boundaryFilled, int[] boundaryFromCell,
                                      boolean[] boundaryFinal, LongMinHeap boundaryQueue) {
        if (boundaryFinal[target]) return;
        float enterCost = target < totalBoundaryNodes
                ? elevation[boundaryCellOf[target]]
                : mergeElevation[target - totalBoundaryNodes];
        float candidate = Math.max(sourceValue, enterCost);
        if (candidate < boundaryFilled[target]) {
            boundaryFilled[target] = candidate;
            if (target < totalBoundaryNodes) {
                boundaryFromCell[target] = -2;
            }
            boundaryQueue.add(packFloodKey(candidate, target));
        }
    }

    /**
     * Rebuilds a valid flood order (every cell's downstream target appears earlier than the cell
     * itself) from a complete {@code downstream[]}, via BFS from the roots (downstream == -1).
     * Needed because the parallel flood's cross-strip overrides are applied after all per-strip
     * floods finish, so no single strip's local order is globally valid on its own.
     */
    private static int buildTopologicalOrder(int[] downstream, int n, int[] order) {
        int[] childCount = new int[n];
        for (int idx = 0; idx < n; idx++) {
            int d = downstream[idx];
            if (d >= 0) childCount[d]++;
        }
        int[] childStart = new int[n + 1];
        for (int idx = 0; idx < n; idx++) {
            childStart[idx + 1] = childStart[idx] + childCount[idx];
        }
        int[] childList = new int[childStart[n]];
        int[] fillPos = childStart.clone();
        for (int idx = 0; idx < n; idx++) {
            int d = downstream[idx];
            if (d >= 0) {
                childList[fillPos[d]++] = idx;
            }
        }

        int[] queue = new int[n];
        int head = 0;
        int tail = 0;
        for (int idx = 0; idx < n; idx++) {
            if (downstream[idx] < 0) queue[tail++] = idx;
        }
        int orderSize = 0;
        while (head < tail) {
            int idx = queue[head++];
            order[orderSize++] = idx;
            for (int k = childStart[idx]; k < childStart[idx + 1]; k++) {
                queue[tail++] = childList[k];
            }
        }
        if (orderSize < n) {
            // Defensive fallback for a pathological, fully-enclosed region with no path to any
            // seed even through neighboring strips (should not occur for real terrain, since every
            // strip's own left/right columns are always true seeds). Treat leftover cells as
            // additional roots so downstream code never hangs or reads a partially built order.
            LOG.warn("FluvialRiverNetwork parallel flood: {} of {} cells had no path to a seed; "
                    + "treating them as roots", n - orderSize, n);
            boolean[] included = new boolean[n];
            for (int i = 0; i < orderSize; i++) included[order[i]] = true;
            for (int idx = 0; idx < n; idx++) {
                if (!included[idx]) {
                    downstream[idx] = -1;
                    order[orderSize++] = idx;
                }
            }
        }
        return orderSize;
    }

    /** Visible to {@link CoarseDrainageProvider}, which reuses it for the coarse pass without inflow. */
    static float[] accumulateRunoff(float[] elevation, float[] climate, int[] downstream,
                                    int[] order, int orderSize, int height, int width, float pixelSizeM,
                                    BoundaryInflow boundaryInflow) {
        int n = height * width;
        float[] accumulation = new float[n];
        float cellAreaKm2 = (pixelSizeM * pixelSizeM) / 1_000_000.0f;
        HydrologyParallel.forEachIndex(0, n, idx -> {
            accumulation[idx] = elevation[idx] <= SEA_LEVEL_METERS ? 0.0f
                    : localRunoff(idx, elevation[idx], climate, n) * cellAreaKm2;
        });
        if (boundaryInflow != null) {
            int[] cells = boundaryInflow.cellIndices();
            float[] flows = boundaryInflow.flows();
            for (int k = 0; k < cells.length; k++) {
                int cell = cells[k];
                if (cell >= 0 && cell < n) accumulation[cell] += flows[k];
            }
        }
        for (int oi = orderSize - 1; oi >= 0; oi--) {
            int idx = order[oi];
            int down = downstream[idx];
            if (down >= 0) accumulation[down] += accumulation[idx];
        }
        return accumulation;
    }

    private static float localRunoff(int idx, float elevationM, float[] climate, int n) {
        if (climate == null || climate.length < 4 * n) {
            return 0.35f + 0.45f * clamp01(Math.max(0.0f, elevationM) / 2500.0f);
        }
        float temp = climate[idx];
        float precipMm = Math.max(0.0f, climate[2 * n + idx]);
        float precipCv = Math.max(0.0f, climate[3 * n + idx]);
        float altitude = Math.max(0.0f, elevationM);
        float runoffCoefficient = 0.18f + 0.28f * clamp01((precipMm - 350.0f) / 1650.0f);
        runoffCoefficient += 0.10f * clamp01(altitude / 3000.0f);
        runoffCoefficient += temp < 2.0f ? 0.08f : 0.0f;
        runoffCoefficient *= 1.0f + 0.18f * clamp01(precipCv / 120.0f);
        return Math.max(0.035f, precipMm / 1000.0f * runoffCoefficient);
    }

    private static boolean isOceanOrShore(short biome) {
        TerrainBiomeSettlement s = TerrainBiomeRegistry.instance().byIndex(biome);
        if (s == null) return false;
        String kind = s.kind();
        return "OCEAN".equals(kind) || "BEACH".equals(kind);
    }

    private static float smoothValueNoise(long seed, float row, float col, float spacing) {
        return valueNoise(seed, row / spacing, col / spacing);
    }

    private static float valueNoise(long seed, float x, float y) {
        int x0 = fastFloor(x);
        int y0 = fastFloor(y);
        float fx = smoothstep(x - x0);
        float fy = smoothstep(y - y0);
        float a = hashUnit(seed, x0, y0);
        float b = hashUnit(seed, x0 + 1, y0);
        float c = hashUnit(seed, x0, y0 + 1);
        float d = hashUnit(seed, x0 + 1, y0 + 1);
        return lerp(lerp(a, b, fx), lerp(c, d, fx), fy);
    }

    private static float hashUnit(long seed, int x, int y) {
        long value = seed ^ ((long) x * 0x9E3779B97F4A7C15L) ^ ((long) y * 0xC2B2AE3D27D4EB4FL);
        value ^= value >>> 30;
        value *= 0xBF58476D1CE4E5B9L;
        value ^= value >>> 27;
        value *= 0x94D049BB133111EBL;
        value ^= value >>> 31;
        return ((value >>> 40) / (float) (1L << 24)) * 2.0f - 1.0f;
    }

    private static int fastFloor(float value) {
        int integer = (int) value;
        return value < integer ? integer - 1 : integer;
    }

    private static float smoothstep(float value) {
        return value * value * (3.0f - 2.0f * value);
    }

    private static float smoothRange(float edge0, float edge1, float value) {
        if (value <= edge0) return 0.0f;
        if (value >= edge1) return 1.0f;
        return smoothstep((value - edge0) / (edge1 - edge0));
    }

    private static float invLength(float r, float c) {
        float length = hypotFloat(r, c);
        return length > EPS ? 1.0f / length : 0.0f;
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private static float clamp01(float value) {
        return Math.max(0.0f, Math.min(1.0f, value));
    }

    private static final class IntMinHeap {
        private final float[] priorities;
        private final int maximumSize;
        private int[] heap;
        private int size;

        IntMinHeap(float[] priorities, int maximumSize, int height, int width) {
            this.priorities = priorities;
            this.maximumSize = maximumSize;
            this.heap = new int[Math.min(maximumSize, Math.max(1024, 4 * (height + width)))];
        }
        boolean isEmpty() { return size == 0; }
        void add(int index) {
            ensureCapacity(size + 1);
            int position = size++;
            while (position > 0) {
                int parent = (position - 1) >>> 1;
                int parentIndex = heap[parent];
                if (compare(parentIndex, index) <= 0) break;
                heap[position] = parentIndex;
                position = parent;
            }
            heap[position] = index;
        }
        int poll() {
            if (size == 0) throw new IllegalStateException("Cannot poll an empty heap");
            int result = heap[0];
            int replacement = heap[--size];
            if (size == 0) return result;
            int position = 0;
            int half = size >>> 1;
            while (position < half) {
                int left = (position << 1) + 1;
                int right = left + 1;
                int child = right < size && compare(heap[right], heap[left]) < 0 ? right : left;
                if (compare(replacement, heap[child]) <= 0) break;
                heap[position] = heap[child];
                position = child;
            }
            heap[position] = replacement;
            return result;
        }
        private int compare(int first, int second) {
            int byPriority = Float.compare(priorities[first], priorities[second]);
            return byPriority != 0 ? byPriority : Integer.compare(first, second);
        }
        private void ensureCapacity(int required) {
            if (required <= heap.length) return;
            if (required > maximumSize) throw new IllegalStateException("Hydrology heap exceeded grid size");
            heap = Arrays.copyOf(heap, Math.min(maximumSize,
                    Math.max(required, heap.length + Math.max(1024, heap.length >>> 1))));
        }
    }

    /**
     * 4-ary min-heap over packed {@code (priority, index)} long keys (see
     * {@link #packFloodKey}). Keys are self-contained, so sift operations never touch the
     * grid arrays; the 4-ary layout roughly halves tree depth versus binary. Since keys are
     * unique, the poll order is the total key order regardless of heap arity.
     */
    /**
     * The flood's frontier: a monotone priority queue with exactly the pop order of a min-heap
     * over {@link #packFloodKey} keys.
     *
     * <p>Priority flood never pushes a cell lower than the one it is spreading from
     * ({@code filled = max(elevation, here)}), so the elevation part of the keys it pops only
     * ever rises. That makes a radix heap possible: keys are binned by the highest bit in which
     * their elevation differs from the last popped elevation, a push is an append, and a pop
     * only has to open the lowest non-empty bin, which holds the next elevation. What the
     * elevation part does not settle is the order among cells at the same elevation, which the
     * heap decided by cell index -- and a flat can receive a lower index after a higher one has
     * been popped. Cells at the current elevation therefore live in a small index-ordered heap
     * of their own, which pops exactly the smallest index present, as the big heap did. Popping
     * from a few thousand equal cells costs a short heap walk; everything else is sequential
     * array traffic instead of a log-depth walk through a five-million-entry heap.</p>
     */
    private static final class FloodFrontier {
        private static final int BUCKETS = 33;
        /** Unsigned, order-preserving image of the elevation of the last popped key. */
        private long lastElevation = 0L;
        private final long[][] bucket = new long[BUCKETS][];
        private final int[] bucketSize = new int[BUCKETS];
        /** Min-heap of the indexes whose elevation equals {@code lastElevation}. */
        private int[] equal = new int[256];
        private int equalSize;
        private int size;

        boolean isEmpty() {
            return size == 0;
        }

        private static long elevationOf(long key) {
            return (key >>> 32) ^ 0x80000000L;
        }

        void add(long key) {
            size++;
            long elevation = elevationOf(key);
            if (elevation == lastElevation) {
                pushEqual((int) key);
                return;
            }
            // elevation > lastElevation: the flood never pushes below what it is spreading from.
            int bin = 64 - Long.numberOfLeadingZeros(elevation ^ lastElevation);
            long[] keys = bucket[bin];
            int count = bucketSize[bin];
            if (keys == null) {
                keys = new long[1024];
                bucket[bin] = keys;
            } else if (count == keys.length) {
                keys = Arrays.copyOf(keys, count << 1);
                bucket[bin] = keys;
            }
            keys[count] = key;
            bucketSize[bin] = count + 1;
        }

        int pollIndex() {
            if (equalSize == 0) refill();
            size--;
            return popEqual();
        }

        /** Opens the lowest non-empty bin: its smallest elevation is the next to pop. */
        private void refill() {
            int bin = 1;
            while (bucketSize[bin] == 0) bin++;
            long[] keys = bucket[bin];
            int count = bucketSize[bin];
            long lowest = Long.MAX_VALUE;
            for (int i = 0; i < count; i++) {
                long elevation = elevationOf(keys[i]);
                if (elevation < lowest) lowest = elevation;
            }
            lastElevation = lowest;
            bucketSize[bin] = 0;
            // Every key here differs from the new last elevation below the bit this bin was
            // keyed on, so all of them land in lower bins (or the equal heap): the bin can be
            // emptied in place.
            for (int i = 0; i < count; i++) {
                long key = keys[i];
                if (elevationOf(key) == lowest) {
                    pushEqual((int) key);
                } else {
                    size--;
                    add(key);
                }
            }
        }

        private void pushEqual(int index) {
            if (equalSize == equal.length) equal = Arrays.copyOf(equal, equalSize << 1);
            int position = equalSize++;
            while (position > 0) {
                int parent = (position - 1) >>> 1;
                int parentIndex = equal[parent];
                if (parentIndex <= index) break;
                equal[position] = parentIndex;
                position = parent;
            }
            equal[position] = index;
        }

        private int popEqual() {
            int result = equal[0];
            int replacement = equal[--equalSize];
            if (equalSize == 0) return result;
            int position = 0;
            int half = equalSize >>> 1;
            while (position < half) {
                int child = (position << 1) + 1;
                int childIndex = equal[child];
                int right = child + 1;
                if (right < equalSize && equal[right] < childIndex) {
                    child = right;
                    childIndex = equal[right];
                }
                if (replacement <= childIndex) break;
                equal[position] = childIndex;
                position = child;
            }
            equal[position] = replacement;
            return result;
        }
    }

    private static final class LongMinHeap {
        private final int maximumSize;
        private long[] heap;
        private int size;

        LongMinHeap(int initialCapacity, int maximumSize) {
            this.maximumSize = maximumSize;
            this.heap = new long[Math.min(maximumSize, Math.max(16, initialCapacity))];
        }
        boolean isEmpty() { return size == 0; }
        void add(long key) {
            ensureCapacity(size + 1);
            int position = size++;
            while (position > 0) {
                int parent = (position - 1) >>> 2;
                long parentKey = heap[parent];
                if (parentKey <= key) break;
                heap[position] = parentKey;
                position = parent;
            }
            heap[position] = key;
        }
        long poll() {
            if (size == 0) throw new IllegalStateException("Cannot poll an empty heap");
            long result = heap[0];
            long replacement = heap[--size];
            if (size == 0) return result;
            int position = 0;
            while (true) {
                int firstChild = (position << 2) + 1;
                if (firstChild >= size) break;
                int lastChild = Math.min(firstChild + 3, size - 1);
                int minChild = firstChild;
                long minKey = heap[firstChild];
                for (int child = firstChild + 1; child <= lastChild; child++) {
                    long childKey = heap[child];
                    if (childKey < minKey) {
                        minKey = childKey;
                        minChild = child;
                    }
                }
                if (replacement <= minKey) break;
                heap[position] = minKey;
                position = minChild;
            }
            heap[position] = replacement;
            return result;
        }
        private void ensureCapacity(int required) {
            if (required <= heap.length) return;
            if (required > maximumSize) throw new IllegalStateException("Hydrology heap exceeded grid size");
            heap = Arrays.copyOf(heap, Math.min(maximumSize,
                    Math.max(required, heap.length + Math.max(1024, heap.length >>> 1))));
        }
    }

    private record CenterlineGeometry(float[] row, float[] col,
                                      float[] tangentRow, float[] tangentCol) {}

    /** Mutable {@code orderSize}: {@link #resolveFlatDrainage} rebuilds the order in place. */
    static final class PriorityFlood {
        final float[] filledSurface;
        final int[] downstream;
        final int[] order;
        private int orderSize;

        PriorityFlood(float[] filledSurface, int[] downstream, int[] order, int orderSize) {
            this.filledSurface = filledSurface;
            this.downstream = downstream;
            this.order = order;
            this.orderSize = orderSize;
        }

        float[] filledSurface() { return filledSurface; }
        int[] downstream() { return downstream; }
        int[] order() { return order; }
        int orderSize() { return orderSize; }
        void setOrderSize(int value) { this.orderSize = value; }
    }

    /**
     * @param valleyInfluence 0..1, how much a cell belongs to a channel's valley floor (1 on the
     *                        centreline, fading to 0 at {@link #VALLEY_INFLUENCE_RADII} radii);
     *                        the carve blends detail noise out of the terrain by it
     * @param depthBoost      per-cell multiplier on channel depth, above 1 where valley
     *                        confinement narrowed the channel; 0 where no channel was stamped
     */
    public record RiverTopology(float[] channelProfile, float[] channelLoad, float[] lakeDepth,
                                float[] waterSurface, float[] valleyInfluence, float[] depthBoost,
                                int height, int width) {
        static RiverTopology empty(int height, int width) {
            int n = height * width;
            float[] surface = new float[n];
            Arrays.fill(surface, Float.NaN);
            return new RiverTopology(new float[n], new float[n], new float[n], surface,
                    new float[n], new float[n], height, width);
        }
    }
}
