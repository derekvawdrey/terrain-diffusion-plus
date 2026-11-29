"""WP3 Java edits (applied after WP2 is committed)."""
import shutil
WT = '/tmp/claude-1000/-home-derek-IdeaProjects-terrain-diffusion-plus/a3cdd135-64d4-4707-b9fe-27fdc467314d/scratchpad/agents/mountain-variety/wp3/tree/'
J = WT + 'common/src/main/java/com/github/xandergos/terraindiffusionmc/'
S = '/tmp/claude-1000/-home-derek-IdeaProjects-terrain-diffusion-plus/a3cdd135-64d4-4707-b9fe-27fdc467314d/scratchpad/agents/mountain-variety/wp3/'
def rep(path, a, b, n=1):
    s = open(path).read(); assert s.count(a) == n, (path, a[:80], s.count(a)); open(path, 'w').write(s.replace(a, b))
shutil.copy(S + 'ExposureField.java', J + 'pipeline/ExposureField.java')

# ---- TerrainClimateSample: exposure component
rep(J + 'biome/TerrainClimateSample.java', '''        float growingSeasonDays,
        boolean ocean,''', '''        float growingSeasonDays,
        /** Windward (+1) .. lee (-1) side of a mountain range, 0 below 800 m (see {@code ExposureField}). */
        float exposure,
        boolean ocean,''')
# ---- TerrainBiomeCondition: Variable.EXPOSURE
p = J + 'biome/TerrainBiomeCondition.java'
rep(p, 'MOISTURE, ARIDITY, TREE_MOISTURE, TREE_COVERAGE, SPARSITY, SLOPE, GROWING_SEASON_DAYS,\n',
       'MOISTURE, ARIDITY, TREE_MOISTURE, TREE_COVERAGE, SPARSITY, SLOPE, GROWING_SEASON_DAYS, EXPOSURE,\n')
rep(p, '''            case "growingSeasonDays" -> Variable.GROWING_SEASON_DAYS;
''', '''            case "growingSeasonDays" -> Variable.GROWING_SEASON_DAYS;
            case "exposure" -> Variable.EXPOSURE;
''')
rep(p, '''            case GROWING_SEASON_DAYS -> sample.growingSeasonDays();
''', '''            case GROWING_SEASON_DAYS -> sample.growingSeasonDays();
            case EXPOSURE -> sample.exposure();
''')
# ---- BiomeRuleEngine.Scratch
p = J + 'biome/BiomeRuleEngine.java'
rep(p, '''            values[TerrainBiomeCondition.Variable.GROWING_SEASON_DAYS.ordinal()] = sample.growingSeasonDays();
''', '''            values[TerrainBiomeCondition.Variable.GROWING_SEASON_DAYS.ordinal()] = sample.growingSeasonDays();
            values[TerrainBiomeCondition.Variable.EXPOSURE.ordinal()] = sample.exposure();
''')
rep(p, '/** Loads the twelve numeric climate variables and the five boolean flags. */',
       '/** Loads the thirteen numeric climate variables and the five boolean flags. */')

# ---- BiomeClassifier
p = J + 'pipeline/BiomeClassifier.java'
rep(p, '''    public static short[] classify(float[] elev, float[] climate, int i0, int j0,
                                    float[] elevPadded, int H, int W, float pixelSizeM) {
        long tStart = System.nanoTime();''', '''    public static short[] classify(float[] elev, float[] climate, int i0, int j0,
                                    float[] elevPadded, int H, int W, float pixelSizeM) {
        return classify(elev, climate, i0, j0, elevPadded, H, W, pixelSizeM, null);
    }

    /**
     * As {@link #classify(float[], float[], int, int, float[], int, int, float)}, with the range-scale
     * half of the windward/lee {@code exposure} taken from {@code exposureField} (built from the global
     * coarse map, so neighbouring tiles agree). Null leaves only the ridge-scale half.
     */
    public static short[] classify(float[] elev, float[] climate, int i0, int j0,
                                    float[] elevPadded, int H, int W, float pixelSizeM,
                                    ExposureField exposureField) {
        long tStart = System.nanoTime();''')
rep(p, '''        float[][] slopes = landformAndRawSlope(elevPadded, H, W, pixelSizeM);
        float[] slopeRatio = slopes[0];
        float[] rawSlope = slopes[1];
        long tSlope = System.nanoTime();
''', '''        float[][] slopes = landformAndRawSlope(elevPadded, H, W, pixelSizeM);
        float[] slopeRatio = slopes[0];
        float[] rawSlope = slopes[1];
        // Windward/lee side per pixel; null when the whole region lies below 800 m, where it is 0.
        float[] exposure = ExposureField.exposurePlane(exposureField, elev, elevPadded, i0, j0, H, W, pixelSizeM);
        boolean orographic = TerrainDiffusionConfig.orographicRainEnabled();
        long tSlope = System.nanoTime();
''')
rep(p, '''                out[idx] = classifyPixel(elev[idx], climate, H, W, idx, tempNoise,
                        precipNoiseFactor, snowNoise, variantNoise, regionNoise,
                        slopeRatio[idx], coastline,
                        nx, ny, scratch, zones);''', '''                out[idx] = classifyPixel(elev[idx], climate, H, W, idx, tempNoise,
                        precipNoiseFactor, snowNoise, variantNoise, regionNoise,
                        slopeRatio[idx], exposure != null ? exposure[idx] : 0f, orographic, coastline,
                        nx, ny, scratch, zones);''')
rep(p, '''                                        float slope, boolean coastline,
                                        float worldX, float worldZ,
                                        BiomeRuleEngine.Scratch scratch, ZoneIds zones) {
        float temp = climate[idx] + tempNoise;
        float tSeason = climate[H * W + idx];
        float precip = Math.max(0f, climate[2 * H * W + idx]) * precipNoiseFactor;
        float pCV = climate[3 * H * W + idx];

        TerrainClimateSample sample = deriveSample(elevation, temp, tSeason, precip, pCV,
                snowNoise, variantNoise, slope);''', '''                                        float slope, float exposure, boolean orographic, boolean coastline,
                                        float worldX, float worldZ,
                                        BiomeRuleEngine.Scratch scratch, ZoneIds zones) {
        float temp = climate[idx] + tempNoise;
        float tSeason = climate[H * W + idx];
        float precip = Math.max(0f, climate[2 * H * W + idx]) * precipNoiseFactor;
        // Orographic rain for the biome rules only: hydrology already ran on the model's precipitation.
        if (orographic) precip = ExposureField.orographicPrecip(precip, exposure, Math.max(0f, elevation));
        float pCV = climate[3 * H * W + idx];

        TerrainClimateSample sample = deriveSample(elevation, temp, tSeason, precip, pCV,
                snowNoise, variantNoise, slope, exposure);''')
rep(p, '''    private static TerrainClimateSample deriveSample(float elevation, float temp, float tSeason,
                                                      float precip, float pCV, float snowNoise,
                                                      float variantNoise, float slope) {''', '''    private static TerrainClimateSample deriveSample(float elevation, float temp, float tSeason,
                                                      float precip, float pCV, float snowNoise,
                                                      float variantNoise, float slope, float exposure) {''')
rep(p, '''        return new TerrainClimateSample(elevation, temp, tSeason, precip, pCV,
                treeMoisture, aridity, treeMoisture, treeCoverage, sparsity, slope, growingSeason,
                isOcean,''', '''        return new TerrainClimateSample(elevation, temp, tSeason, precip, pCV,
                treeMoisture, aridity, treeMoisture, treeCoverage, sparsity, slope, growingSeason,
                exposure, isOcean,''')
rep(p, '''    public static CoarseProbe probeCoarsePixel(float elevation, float baseTemp, float tSeason,
                                                float basePrecip, float pCV, float slope,
                                                float blockX, float blockZ) {''', '''    public static CoarseProbe probeCoarsePixel(float elevation, float baseTemp, float tSeason,
                                                float basePrecip, float pCV, float slope,
                                                float blockX, float blockZ) {
        return probeCoarsePixel(elevation, baseTemp, tSeason, basePrecip, pCV, slope, 0f, blockX, blockZ);
    }

    /** As above, on the given windward/lee {@code exposure} (e.g. {@link ExposureField#coarseExposure}). */
    public static CoarseProbe probeCoarsePixel(float elevation, float baseTemp, float tSeason,
                                                float basePrecip, float pCV, float slope, float exposure,
                                                float blockX, float blockZ) {''')
rep(p, '''        float precip = Math.max(0f, basePrecip) * (1.0f + 0.2f * PRECIP_NOISE.GetNoise(blockX, blockZ));
''', '''        float precip = Math.max(0f, basePrecip) * (1.0f + 0.2f * PRECIP_NOISE.GetNoise(blockX, blockZ));
        if (TerrainDiffusionConfig.orographicRainEnabled()) {
            precip = ExposureField.orographicPrecip(precip, exposure, Math.max(0f, elevation));
        }
''')
rep(p, '''        TerrainClimateSample sample = deriveSample(elevation, temp, tSeason, precip, pCV,
                snowNoise, variantNoise, slope);
        TerrainBiomeNoiseSample noise''', '''        TerrainClimateSample sample = deriveSample(elevation, temp, tSeason, precip, pCV,
                snowNoise, variantNoise, slope, exposure);
        TerrainBiomeNoiseSample noise''')
rep(p, '''    private static int inferBorder(int paddedLength, int H, int W) {''', '''    /** The uniform border of a padded {@code (H+2b) x (W+2b)} array. */
    static int inferBorderOf(int paddedLength, int H, int W) {
        return inferBorder(paddedLength, H, W);
    }

    private static int inferBorder(int paddedLength, int H, int W) {''')

# ---- LocalTerrainProvider: exposure field per tile, far lookup
p = J + 'pipeline/LocalTerrainProvider.java'
rep(p, '''        short[] biomes = BiomeClassifier.classify(coreElevation, coreClimate,
                coreI0, coreJ0, classifierElevation, coreSize, coreSize, pixelSizeM);''', '''        short[] biomes = BiomeClassifier.classify(coreElevation, coreClimate,
                coreI0, coreJ0, classifierElevation, coreSize, coreSize, pixelSizeM,
                exposureFieldFor(coreI0, coreJ0, coreSize, scale));''')
rep(p, '''    /** Native pixels per coarse map cell. */
    private static final int COARSE_CELL_NATIVE_PX = 256;''', '''    /** Native pixels per coarse map cell. */
    private static final int COARSE_CELL_NATIVE_PX = 256;

    /**
     * The range-scale windward/lee field around a square block region, from the coarse map (already
     * computed for the region's climate, so this is a cache read). The window reaches
     * {@link ExposureField#COARSE_MARGIN_CELLS} + 1 cells past the region, so every value the region
     * reads is independent of the window edge and neighbouring tiles agree exactly.
     */
    private ExposureField exposureFieldFor(int i0, int j0, int size, int scale) {
        int cellBlocks = COARSE_CELL_NATIVE_PX * Math.max(1, scale);
        int margin = ExposureField.COARSE_MARGIN_CELLS + 1;
        int ci0 = Math.floorDiv(i0, cellBlocks) - margin;
        int cj0 = Math.floorDiv(j0, cellBlocks) - margin;
        int ci1 = Math.floorDiv(i0 + size - 1, cellBlocks) + 1 + margin;
        int cj1 = Math.floorDiv(j0 + size - 1, cellBlocks) + 1 + margin;
        FloatTensor slice = pipeline.getCoarseSlice(ci0, cj0, ci1, cj1);
        int cH = ci1 - ci0, cW = cj1 - cj0, plane = cH * cW;
        float[] elevationM = new float[plane];
        for (int idx = 0; idx < plane; idx++) {
            float w = slice.data[6 * plane + idx];
            float v = w > 1e-6f ? slice.data[idx] / w : 0f;
            elevationM[idx] = Math.signum(v) * v * v;
        }
        return ExposureField.fromCoarseElevation(elevationM, cH, cW, ci0, cj0, cellBlocks,
                COARSE_CELL_NATIVE_PX * NATIVE_RESOLUTION);
    }''')
s = open(p).read()
a = '''        float[] elevationM = new float[plane];
        short[] cellBiome = new short[plane];
        for (int idx = 0; idx < plane; idx++) {'''
b = '''        float[] elevationM = new float[plane];
        short[] cellBiome = new short[plane];
        for (int idx = 0; idx < plane; idx++) {
            float w = slice.data[6 * plane + idx];
            float elevRaw = w > 1e-8f ? slice.data[idx] / w : 0f;
            elevationM[idx] = Math.signum(elevRaw) * elevRaw * elevRaw;
        }
        // Same windward/lee side as worldgen, range-scale half only (the ridge half needs real terrain).
        ExposureField exposureField = ExposureField.fromCoarseElevation(elevationM, cH, cW, ci0, cj0, cellBlocks,
                COARSE_CELL_NATIVE_PX * NATIVE_RESOLUTION);
        for (int idx = 0; idx < plane; idx++) {'''
assert s.count(a) == 1; s = s.replace(a, b)
a = '''            cellBiome[idx] = BiomeClassifier.probeCoarsePixel(elev, temp, tStd, precip, pCV, 0f, blockX, blockZ).winner();'''
b = '''            cellBiome[idx] = BiomeClassifier.probeCoarsePixel(elev, temp, tStd, precip, pCV, 0f,
                    exposureField.coarseExposure(blockX, blockZ, elev), blockX, blockZ).winner();'''
assert s.count(a) == 1; s = s.replace(a, b); open(p, 'w').write(s)

# ---- BiomeSpawnOverlay: coarse exposure from the overlay's own elevation grid
p = J + 'explorer/BiomeSpawnOverlay.java'
rep(p, '''        byte[] out = new byte[H * W];
        short target = settlement.index();
        HydrologyParallel.forEachRow(0, H, W, r -> {''', '''        byte[] out = new byte[H * W];
        short target = settlement.index();
        // The windward/lee side worldgen sees, range-scale half (the overlay has no real slopes either).
        // Cells at the edge of the requested window read an edge-clamped gradient, so they are approximate.
        ExposureField exposureField = ExposureField.fromCoarseElevation(elev, H, W, ci0, cj0,
                256f * scale, 256f * WorldPipelineModelConfig.nativeResolution());
        HydrologyParallel.forEachRow(0, H, W, r -> {''')
rep(p, '''                        status = best(status, probe(settlement, target, elev[idx], temp[idx],
                                tstd[idx], precip[idx], pcv[idx], FLAT_SLOPE, blockX, blockZ));
                        if (status == WINS) break sampling;
                        if (hasRelief) {
                            status = best(status, probe(settlement, target, elev[idx], temp[idx],
                                    tstd[idx], precip[idx], pcv[idx], STEEP_SLOPE, blockX, blockZ));''', '''                        float exposure = exposureField.coarseExposure(blockX, blockZ, elev[idx]);
                        status = best(status, probe(settlement, target, elev[idx], temp[idx],
                                tstd[idx], precip[idx], pcv[idx], FLAT_SLOPE, exposure, blockX, blockZ));
                        if (status == WINS) break sampling;
                        if (hasRelief) {
                            status = best(status, probe(settlement, target, elev[idx], temp[idx],
                                    tstd[idx], precip[idx], pcv[idx], STEEP_SLOPE, exposure, blockX, blockZ));''')
rep(p, '''                               float slope, float blockX, float blockZ) {''', '''                               float slope, float exposure, float blockX, float blockZ) {''')
rep(p, '''BiomeClassifier.probeCoarsePixel(elevation, warmedTemp, tstd, precip, pcv, slope, blockX, blockZ);''',
       '''BiomeClassifier.probeCoarsePixel(elevation, warmedTemp, tstd, precip, pcv, slope, exposure, blockX, blockZ);''')
rep(p, '''import com.github.xandergos.terraindiffusionmc.pipeline.BiomeClassifier;
''', '''import com.github.xandergos.terraindiffusionmc.pipeline.BiomeClassifier;
import com.github.xandergos.terraindiffusionmc.pipeline.ExposureField;
import com.github.xandergos.terraindiffusionmc.pipeline.WorldPipelineModelConfig;
''')

# ---- config + cache key
p = J + 'config/TerrainDiffusionConfig.java'
rep(p, '''    private static final boolean DEFAULT_WARM_MOUNTAINS_ENABLED = true;''', '''    private static final boolean DEFAULT_WARM_MOUNTAINS_ENABLED = true;
    private static final boolean DEFAULT_OROGRAPHIC_RAIN_ENABLED = true;''')
rep(p, '''    public static boolean warmMountainsEnabled() {''', '''    public static boolean orographicRainEnabled() {
        return readBoolean("climate.orographic.enabled", DEFAULT_OROGRAPHIC_RAIN_ENABLED);
    }

    /**
     * Whether warm-mountain belts are active: regions where the temperature lapse rate is eased
     * towards {@link #warmMountainLapseCPerKm()} so high terrain stays temperate or hot instead
     * of always turning cold and snowy. Inside a belt this changes biomes and, through the
     * runoff model's temperature term, river carving; nothing outside the belts moves. Like
     * {@code tile_size}, pick it before creating a world and keep it.
     */
    public static boolean warmMountainsEnabled() {''')
# the javadoc that preceded warmMountainsEnabled now precedes orographicRainEnabled: rewrite it
rep(p, '''    /**
     * Whether warm-mountain belts are active: regions where the temperature lapse rate is eased
     * towards {@link #warmMountainLapseCPerKm()} so high terrain stays temperate or hot instead
     * of always turning cold and snowy. Inside a belt this changes biomes and, through the
     * runoff model's temperature term, river carving; nothing outside the belts moves. Like
     * {@code tile_size}, pick it before creating a world and keep it.
     */
    public static boolean orographicRainEnabled() {''', '''    /**
     * Orographic rain: the windward flank of a mountain range (see {@code ExposureField}) gets up to
     * 450 mm more precipitation and the lee flank up to half less, for biome selection only -- rivers,
     * lakes and terrain keep the model's precipitation. Gives every high range a greener wet side and a
     * drier open side. Changes biomes above ~1000 m: pick it before creating a world and keep it.
     */
    public static boolean orographicRainEnabled() {''')
p = J + 'hydrology/WorldgenCacheKey.java'
rep(p, '''.append(";warmLapse=").append(TerrainDiffusionConfig.warmMountainLapseCPerKm()).append(";biomes=");''',
       '''.append(";warmLapse=").append(TerrainDiffusionConfig.warmMountainLapseCPerKm())
          .append(";orographic=").append(TerrainDiffusionConfig.orographicRainEnabled()).append(";biomes=");''')
p = J + 'hydrology/HydrologyProvider.java'
rep(p, 'ALGORITHM_VERSION = 23; // 23:', 'ALGORITHM_VERSION = 24; // 24: windward/lee exposure, orographic rain for biomes; 23:')
print('java patched')

# ---- BiomeCandidateFilterCalculator: orographic rain moves the precipitation a rule sees
p = J + 'biome/BiomeCandidateFilterCalculator.java'
rep(p, '''        for (TerrainBiomeCondition condition : rule.conditions()) {
            if (MOISTURE_FAMILY.contains(condition.resolvedVariable())) {
                applyMoistureFamily(bounds, condition, petMin, petMax);
            }
        }

        return bounds;
    }''', '''        for (TerrainBiomeCondition condition : rule.conditions()) {
            if (MOISTURE_FAMILY.contains(condition.resolvedVariable())) {
                applyMoistureFamily(bounds, condition, petMin, petMax);
            }
        }

        // Above the exposure fade-in the rules see orographic rain: up to OROGRAPHIC_GAIN_MM more on a
        // windward flank, down to OROGRAPHIC_LEE_FACTOR of the coarse value on a lee flank. A coarse cell
        // can therefore qualify with that much less (or more) precipitation than the rule names. Widened
        // whether or not climate.orographic.enabled is on: a wider envelope is still a sound one.
        if (bounds.max(CH_ELEVATION) > OROGRAPHIC_FADE_LOW_M && bounds.constrains(CH_PRECIPITATION)) {
            float lo = bounds.min(CH_PRECIPITATION), hi = bounds.max(CH_PRECIPITATION);
            bounds.byChannel.put(CH_PRECIPITATION, new float[]{
                    lo == Float.NEGATIVE_INFINITY ? lo : Math.max(0f, lo - OROGRAPHIC_GAIN_MM),
                    hi == Float.POSITIVE_INFINITY ? hi : hi / OROGRAPHIC_LEE_FACTOR});
        }

        return bounds;
    }

    /** Mirrors of {@code ExposureField}'s constants (this class is compiled standalone by biome-lab). */
    private static final float OROGRAPHIC_FADE_LOW_M = 800f;
    private static final float OROGRAPHIC_GAIN_MM = 450f;
    private static final float OROGRAPHIC_LEE_FACTOR = 0.5f;''')
print('filter patched')
