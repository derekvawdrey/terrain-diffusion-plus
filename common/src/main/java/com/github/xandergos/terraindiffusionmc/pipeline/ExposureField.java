package com.github.xandergos.terraindiffusionmc.pipeline;

/**
 * Wet side and dry side of a mountain range: a windward (+1) .. lee (-1) {@code exposure} per block.
 *
 * <p>The model's precipitation knows nothing about aspect (it lives on 768-block coarse cells and
 * collapses towards every range core), so both flanks of a range used to get the same climate. TD
 * defines the prevailing wind itself, as one very low-frequency angle field ({@link #wind}): it is
 * effectively constant across any one range, so every range has one windward flank and one lee
 * flank, divided by its crest. Exposure is then the dot product of the terrain's uphill direction
 * with the wind, at two scales:</p>
 * <ul>
 *   <li><b>range scale</b> ({@link #coarseTerm}): the gradient of the coarse elevation map,
 *   3x3-smoothed, divided by {@link #COARSE_GRADIENT_SCALE}. Taken from the global coarse map, so
 *   neighbouring hydrology tiles agree exactly;</li>
 *   <li><b>ridge scale</b> ({@link #localTerm}): the gradient of the elevation box-blurred over ~70
 *   blocks ({@link #RIDGE_SMOOTHING_RADIUS}), so single spurs get a green face and a brown face while
 *   gullies narrower than that do not each flip side (a review found 10-20-block slivers with the
 *   classifier's own ~40-block landform filter).</li>
 * </ul>
 * <p>{@link #combine} mixes them 0.3 / 0.7 and fades the result in between 800 and 1800 m, so it
 * is exactly 0 in the lowlands and the lowland catalog never sees it. The ridge term carries most of
 * the weight on purpose: with the range term dominant (the first design, 0.65 / 0.35 with a 0.05
 * gradient scale) every 2048-block tile of a big massif came out wholly windward or wholly lee, so a
 * range read as one climate; now each spur splits along its crest into a wet face and a dry face, and
 * the range term only tilts the balance between them.</p>
 */
public final class ExposureField {

    /** Wind angle field: ~24,000-block wavelength, so a range sees one wind. Sampled in block space. */
    private static final FastNoiseLite WIND_NOISE;
    /** Radians of wind direction per unit of wind noise (the field's values mostly lie within +-0.6). */
    private static final float WIND_ANGLE_PER_NOISE = 3f * (float) Math.PI;
    /** Coarse-map elevation gradient (m/m) that counts as fully windward/lee. At 0.05 most of a big range's
     *  flank saturated; 0.1 keeps the range term graded. */
    public static final float COARSE_GRADIENT_SCALE = 0.1f;
    /** Landform elevation gradient (m/m) that counts as fully windward/lee at ridge scale. */
    public static final float LOCAL_GRADIENT_SCALE = 0.3f;
    public static final float COARSE_WEIGHT = 0.3f, LOCAL_WEIGHT = 0.7f;
    /** Box-blur radius (blocks) and passes of the elevation the ridge term takes its gradient from. */
    public static final int RIDGE_SMOOTHING_RADIUS = 12, RIDGE_SMOOTHING_PASSES = 3;
    /** Border the padded elevation handed to {@link #exposurePlane} must carry for tile seams to agree. */
    public static final int INPUT_BORDER = RIDGE_SMOOTHING_RADIUS * RIDGE_SMOOTHING_PASSES + 1;
    /** Exposure fades in between these elevations (m): exactly 0 below the lower one. */
    public static final float FADE_LOW_M = 800f, FADE_HIGH_M = 1800f;
    /** Coarse cells read beyond a region on every side: 3x3 smoothing, central difference, 4x4 B-spline. */
    public static final int COARSE_MARGIN_CELLS = 4;

    static {
        WIND_NOISE = new FastNoiseLite(556677);
        WIND_NOISE.SetNoiseType(FastNoiseLite.NoiseType.Perlin);
        WIND_NOISE.SetFrequency(1f / 24000f);
        WIND_NOISE.SetFractalType(FastNoiseLite.FractalType.FBm);
        WIND_NOISE.SetFractalOctaves(2);
        WIND_NOISE.SetFractalLacunarity(2f);
        WIND_NOISE.SetFractalGain(0.5f);
    }

    /** Coarse elevation gradient (x, z components, m/m), smoothed, on coarse cells [ci0, ci0+H) x [cj0, cj0+W). */
    private final float[][] gradX, gradZ;
    private final int ci0, cj0, H, W;
    private final float cellBlocks;

    private ExposureField(float[][] gradX, float[][] gradZ, int ci0, int cj0, float cellBlocks) {
        this.gradX = gradX;
        this.gradZ = gradZ;
        this.ci0 = ci0;
        this.cj0 = cj0;
        this.H = gradX.length;
        this.W = gradX[0].length;
        this.cellBlocks = cellBlocks;
    }

    /** Prevailing wind at a block: unit vector {x, z} the wind blows towards. Pure noise, any thread. */
    public static float[] wind(float blockX, float blockZ) {
        double a = WIND_ANGLE_PER_NOISE * WIND_NOISE.GetNoise(blockX, blockZ);
        return new float[]{(float) Math.cos(a), (float) Math.sin(a)};
    }

    /**
     * Builds the range-scale field from coarse elevation in metres (row-major {@code H x W}, rows =
     * z), cell {@code (ci0, cj0)} first. Ocean is clamped to 0 m. Values within
     * {@link #COARSE_MARGIN_CELLS} of the grid edge are approximate (edge-clamped); callers that need
     * tile-seam agreement pass that margin.
     */
    public static ExposureField fromCoarseElevation(float[] elevationM, int H, int W, int ci0, int cj0,
                                                    float cellBlocks, float cellMetres) {
        float[][] land = new float[H][W];
        for (int r = 0; r < H; r++)
            for (int c = 0; c < W; c++) land[r][c] = Math.max(0f, elevationM[r * W + c]);
        float[][] smooth = new float[H][W];
        for (int r = 0; r < H; r++)
            for (int c = 0; c < W; c++) {
                float sum = 0f;
                for (int dr = -1; dr <= 1; dr++)
                    for (int dc = -1; dc <= 1; dc++)
                        sum += land[clampIndex(r + dr, H)][clampIndex(c + dc, W)];
                smooth[r][c] = sum / 9f;
            }
        float[][] gx = new float[H][W], gz = new float[H][W];
        for (int r = 0; r < H; r++)
            for (int c = 0; c < W; c++) {
                int c0 = Math.max(0, c - 1), c1 = Math.min(W - 1, c + 1);
                int r0 = Math.max(0, r - 1), r1 = Math.min(H - 1, r + 1);
                gx[r][c] = c1 > c0 ? (smooth[r][c1] - smooth[r][c0]) / ((c1 - c0) * cellMetres) : 0f;
                gz[r][c] = r1 > r0 ? (smooth[r1][c] - smooth[r0][c]) / ((r1 - r0) * cellMetres) : 0f;
            }
        return new ExposureField(gx, gz, ci0, cj0, cellBlocks);
    }

    /** Range-scale term in [-1, 1]: rising along the wind (windward) is positive. */
    public float coarseTerm(float blockX, float blockZ, float windX, float windZ) {
        float gy = blockZ / cellBlocks - 0.5f - ci0;
        float gx = blockX / cellBlocks - 0.5f - cj0;
        float ex = WorldPipeline.bsplineSample2D(gradX, H, W, gy, gx);
        float ez = WorldPipeline.bsplineSample2D(gradZ, H, W, gy, gx);
        return clamp((ex * windX + ez * windZ) / COARSE_GRADIENT_SCALE, -1f, 1f);
    }

    /** Ridge-scale term in [-1, 1] from the landform elevation gradient (m/m). */
    public static float localTerm(float gradX, float gradZ, float windX, float windZ) {
        return clamp((gradX * windX + gradZ * windZ) / LOCAL_GRADIENT_SCALE, -1f, 1f);
    }

    /** Final exposure: the two terms mixed, faded in with elevation (exactly 0 at or below 800 m). */
    public static float combine(float coarseTerm, float localTerm, float elevationM) {
        float fade = smoothstep(FADE_LOW_M, FADE_HIGH_M, elevationM);
        if (fade <= 0f) return 0f;
        return clamp(COARSE_WEIGHT * coarseTerm + LOCAL_WEIGHT * localTerm, -1f, 1f) * fade;
    }

    /** Spacing (blocks) of the world-aligned lattice the wind and the range-scale term are evaluated on; both vary
     *  over thousands of blocks, so bilinear interpolation from it is exact to well under 1 % and seam-safe. */
    private static final int LATTICE = 32;

    /**
     * Exposure of every pixel of a classify region ({@code H x W}, rows = z, first pixel at block
     * {@code (j0, i0)}), or {@code null} when no pixel rises above {@link #FADE_LOW_M} (exposure is 0 there,
     * so lowland tiles skip the work and stay bit-identical). {@code elevPadded} is the region's elevation
     * with a uniform border; the border must be {@link #INPUT_BORDER} for the ridge term to agree across
     * tile seams. {@code coarse} may be null (ridge term only, for harnesses).
     */
    static float[] exposurePlane(ExposureField coarse, float[] elev, float[] elevPadded, int i0, int j0,
                                 int H, int W, float pixelSizeM) {
        float max = Float.NEGATIVE_INFINITY;
        for (float e : elev) if (e > max) max = e;
        if (!(max > FADE_LOW_M)) return null;

        // Ridge-scale gradient of elevation smoothed over ~70 blocks: coarser than the classifier's ~40-block slope
        // filter, so a face reads as one side and the side biomes do not form slivers along every gully.
        int border = BiomeClassifier.inferBorderOf(elevPadded.length, H, W);
        int PH = H + 2 * border, PW = W + 2 * border;
        float[] blurred = elevPadded;
        for (int pass = 0; pass < RIDGE_SMOOTHING_PASSES; pass++) {
            blurred = BiomeClassifier.boxBlur(blurred, PH, PW, RIDGE_SMOOTHING_RADIUS);
        }
        final float[] smooth = blurred;

        // Lattice of wind and range-scale term, world aligned.
        int la0 = Math.floorDiv(i0, LATTICE), lb0 = Math.floorDiv(j0, LATTICE);
        int la1 = Math.floorDiv(i0 + H - 1, LATTICE) + 1, lb1 = Math.floorDiv(j0 + W - 1, LATTICE) + 1;
        int LH = la1 - la0 + 1, LW = lb1 - lb0 + 1;
        float[] wx = new float[LH * LW], wz = new float[LH * LW], ct = new float[LH * LW];
        com.github.xandergos.terraindiffusionmc.hydrology.HydrologyParallel.forEachRow(0, LH, LW, a -> {
            for (int b = 0; b < LW; b++) {
                float bz = (la0 + a) * (float) LATTICE, bx = (lb0 + b) * (float) LATTICE;
                float[] w = wind(bx, bz);
                int k = a * LW + b;
                wx[k] = w[0];
                wz[k] = w[1];
                ct[k] = coarse != null ? coarse.coarseTerm(bx, bz, w[0], w[1]) : 0f;
            }
        });

        float[] out = new float[H * W];
        float inv2px = 1f / (2f * pixelSizeM);
        com.github.xandergos.terraindiffusionmc.hydrology.HydrologyParallel.forEachRow(0, H, W, r -> {
            int iz = i0 + r;
            int a = Math.floorDiv(iz, LATTICE) - la0;
            float tz = (iz - Math.floorDiv(iz, LATTICE) * LATTICE) / (float) LATTICE;
            int pr = (r + border) * PW;
            for (int c = 0; c < W; c++) {
                int idx = r * W + c;
                float e = elev[idx];
                if (!(e > FADE_LOW_M)) continue;
                int jx = j0 + c;
                int b = Math.floorDiv(jx, LATTICE) - lb0;
                float tx = (jx - Math.floorDiv(jx, LATTICE) * LATTICE) / (float) LATTICE;
                int k00 = a * LW + b, k01 = k00 + 1, k10 = k00 + LW, k11 = k10 + 1;
                float w00 = (1 - tz) * (1 - tx), w01 = (1 - tz) * tx, w10 = tz * (1 - tx), w11 = tz * tx;
                float windX = w00 * wx[k00] + w01 * wx[k01] + w10 * wx[k10] + w11 * wx[k11];
                float windZ = w00 * wz[k00] + w01 * wz[k01] + w10 * wz[k10] + w11 * wz[k11];
                float coarseTerm = w00 * ct[k00] + w01 * ct[k01] + w10 * ct[k10] + w11 * ct[k11];
                int pc = pr + c + border;
                float gx = (smooth[pc + 1] - smooth[pc - 1]) * inv2px;
                float gz = (smooth[pc + PW] - smooth[pc - PW]) * inv2px;
                out[idx] = combine(coarseTerm, localTerm(gx, gz, windX, windZ), e);
            }
        });
        return out;
    }

    /** Coarse-only exposure at a block (no ridge term), for probes that only have coarse data. */
    public float coarseExposure(float blockX, float blockZ, float elevationM) {
        if (!(elevationM > FADE_LOW_M)) return 0f;
        float[] w = wind(blockX, blockZ);
        return combine(coarseTerm(blockX, blockZ, w[0], w[1]), 0f, elevationM);
    }

    /** Orographic rain added (windward) or removed (lee), for classification only. */
    public static final float OROGRAPHIC_GAIN_MM = 150f;
    public static final float OROGRAPHIC_LEE_LOSS = 0.3f;
    /** Lee drying only takes from precipitation above this (mm): ground the model already made dry is not thinned
     *  further (a review saw the cool, moderately dry range D lose half its pines on its lee faces). */
    public static final float OROGRAPHIC_LEE_FLOOR_MM = 600f;

    /**
     * The precipitation the biome rules see once the wind has crossed the range: windward flanks gain
     * up to {@link #OROGRAPHIC_GAIN_MM} (fading in between 1000 and 2500 m), lee flanks lose up to
     * {@link #OROGRAPHIC_LEE_LOSS} of what they have above {@link #OROGRAPHIC_LEE_FLOOR_MM}. The design's 450 mm / half turned the dry ranges' whole windward
     * side to forest and erased their open-ground biomes (prairie, lavender, pasture); 150 mm / 30 % gives each
     * side its own biomes without flipping a whole range.
     * Hydrology keeps the model's precipitation, so rivers and terrain never move.
     */
    public static float orographicPrecip(float precip, float exposure, float elevationM) {
        if (exposure == 0f) return precip;
        return precip - OROGRAPHIC_LEE_LOSS * Math.max(0f, -exposure) * Math.max(0f, precip - OROGRAPHIC_LEE_FLOOR_MM)
                + OROGRAPHIC_GAIN_MM * Math.max(0f, exposure) * smoothstep(1000f, 2500f, elevationM);
    }

    static float smoothstep(float lo, float hi, float v) {
        float t = clamp((v - lo) / (hi - lo), 0f, 1f);
        return t * t * (3f - 2f * t);
    }

    private static int clampIndex(int i, int n) {
        return i < 0 ? 0 : (i >= n ? n - 1 : i);
    }

    private static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
