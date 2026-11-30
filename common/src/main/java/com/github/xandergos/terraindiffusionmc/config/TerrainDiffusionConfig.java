package com.github.xandergos.terraindiffusionmc.config;

import com.github.xandergos.terraindiffusionmc.platform.PlatformPaths;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

public final class TerrainDiffusionConfig {
    private static final String FILE_NAME = "terrain-diffusion-mc.properties";
    private static final String RESOURCE_PATH = "/" + FILE_NAME;
    private static final Properties PROPERTIES = new Properties();
    private static final String BUILD_VARIANT = readBuildVariant();
    private static final boolean DEFAULT_VALIDATE_MODEL = true;
    private static final int DEFAULT_EXPLORER_PORT = 19801;
    private static final int DEFAULT_TILE_SIZE = 256;
    private static final int DEFAULT_TERRAIN_REGION_CACHE_MAX_MIB = 64;
    private static final int DEFAULT_TERRAIN_REGION_CACHE_MAX_ENTRIES = 32;
    private static final int DEFAULT_PIPELINE_TENSOR_CACHE_MAX_MIB = 64;
    private static final int DEFAULT_HYDROLOGY_TILE_SIZE = 2048;
    private static final int MAX_HYDROLOGY_TILE_SIZE = 8192;
    private static final int DEFAULT_HYDROLOGY_ANALYSIS_HALO = 384;
    private static final int DEFAULT_HYDROLOGY_WORKER_THREADS = 0;
    private static final int MAX_HYDROLOGY_WORKER_THREADS = 64;
    private static final int DEFAULT_INFERENCE_WORKER_THREADS = 0;
    private static final int MAX_INFERENCE_WORKER_THREADS = 16;
    private static final int DEFAULT_DECODER_BATCH_SIZE = 2;
    private static final int MAX_DECODER_BATCH_SIZE = 16;
    private static final int DEFAULT_HYDROLOGY_CACHE_MAX_MIB = 640;
    private static final int DEFAULT_HYDROLOGY_CACHE_MAX_ENTRIES = 20;
    private static final boolean DEFAULT_HYDROLOGY_DISK_CACHE_ENABLED = true;
    private static final int DEFAULT_COARSE_DRAINAGE_CACHE_MAX_MIB = 320;
    private static final int DEFAULT_COARSE_DRAINAGE_CACHE_MAX_ENTRIES = 32;
    private static final boolean DEFAULT_COARSE_DRAINAGE_DISK_CACHE_ENABLED = true;
    private static final boolean DEFAULT_COARSE_DRAINAGE_PREFETCH_ENABLED = true;
    private static final boolean DEFAULT_TERRAIN_TILE_PREFETCH_ENABLED = true;
    private static final boolean DEFAULT_SURFACE_FEATURES_ENABLED = true;
    private static final boolean DEFAULT_LIFT_CARVERS = true;
    private static final boolean DEFAULT_CAVE_DENSITY_COMPENSATION = true;
    private static final boolean DEFAULT_BUNDLED_CAVE_MOD_ENABLED = true;
    private static final boolean DEFAULT_CARVERS_REACH_SUMMITS = true;
    private static final boolean DEFAULT_SNOW_DEPTH_SCALING = true;
    private static final boolean DEFAULT_SNOW_ALTITUDE_COOLING = false;
    private static final int DEFAULT_SNOW_MAX_LAYERS_OVER_VEGETATION = 6;
    private static final boolean DEFAULT_MOUNTAIN_CAVERNS = true;
    private static final float DEFAULT_MOUNTAIN_CAVERN_CHANCE_PERCENT = 30f;
    private static final boolean DEFAULT_WARM_MOUNTAINS_ENABLED = true;
    private static final boolean DEFAULT_OROGRAPHIC_RAIN_ENABLED = true;
    /** C per km the warm-mountain belts ease the lapse rate towards; -6.5 is the normal rate. */
    private static final float DEFAULT_WARM_MOUNTAIN_LAPSE_C_PER_KM = -1.5f;
    /** Steepest lapse rate the climate regression may return, C per km (it used to allow -12). */
    private static final float DEFAULT_STEEPEST_LAPSE_C_PER_KM = -6.5f;

    static {
        loadDefaults();
        Path configPath = resolveConfigPath();
        if (configPath != null) {
            loadOverrides(configPath);
        }
    }

    private TerrainDiffusionConfig() {
    }

    /** Inference device: "cpu", "gpu", or "auto" (try GPU then fall back to CPU). */
    public static String inferenceDevice() {
        String device = readString("inference.device", "gpu");
        // On the CPU build "gpu" is meaningless (no dedicated GPU provider), so treat it as "auto":
        // tries CoreML on macOS, falls back to CPU elsewhere.
        if ("cpu".equals(BUILD_VARIANT)) {
            return "auto";
        }
        return device;
    }

    /** How the three pipeline models share the GPU. */
    public enum ModelResidency {
        /** Try to keep every model resident; fall back to swapping if the GPU cannot hold them. */
        AUTO,
        /** Keep every model resident in VRAM (fastest, needs roughly 2.5 GB). */
        RESIDENT,
        /** Only one model in VRAM at a time; reloaded on every stage switch (smallest footprint). */
        OFFLOAD
    }

    /**
     * Reads {@code inference.offload_models}: {@code auto} (default), {@code true} to always
     * offload, {@code false} to always keep models resident.
     *
     * <p>Offloading costs a full session load on every stage switch -- roughly 0.8 s per generated
     * hydrology tile, since the latent model alone is about 1 GB -- so it is worth paying only on
     * GPUs that cannot hold all three at once. {@code auto} finds that out by loading them and
     * falling back if the GPU refuses.
     */
    public static ModelResidency modelResidency() {
        String value = readString("inference.offload_models", "auto");
        return switch (value) {
            case "true" -> ModelResidency.OFFLOAD;
            case "false" -> ModelResidency.RESIDENT;
            case "auto" -> ModelResidency.AUTO;
            default -> {
                System.err.println("Invalid inference.offload_models: " + value + ", using auto");
                yield ModelResidency.AUTO;
            }
        };
    }

    /** Whether inactive models may be offloaded from VRAM between pipeline stages. */
    public static boolean offloadModels() {
        return modelResidency() != ModelResidency.RESIDENT;
    }

    /**
     * Concurrent region/tile computations. Zero selects an automatic value: 1 when models are
     * always offloaded (GPU-slot swapping already serializes every inference call, so extra
     * threads would only add queuing overhead and risk swap thrashing between different models),
     * otherwise 2.
     *
     * <p>Two is where the gain is: a region alternates between GPU inference and CPU-only river
     * and biome passes, so a second region in flight fills whichever side is idle. Beyond that the
     * two sides are both saturated and each extra region costs another ~0.6 GB of heap for its
     * full-resolution working arrays, which matters more on a server than the remaining overlap.
     */
    public static int inferenceWorkerThreads() {
        int configured = readInt("inference.worker_threads", DEFAULT_INFERENCE_WORKER_THREADS);
        if (configured == 0) {
            if (modelResidency() == ModelResidency.OFFLOAD) return 1;
            int available = Math.max(1, Runtime.getRuntime().availableProcessors());
            return available >= 4 ? 2 : 1;
        }
        if (configured < 1 || configured > MAX_INFERENCE_WORKER_THREADS) {
            System.err.println("Invalid inference.worker_threads: " + configured + ", using 1");
            return 1;
        }
        return configured;
    }

    /**
     * Decoder tiles per model call. Larger batches run faster per tile but grow peak decoder
     * VRAM by roughly 650 MiB per extra tile (256x256 inputs). 1 disables batching.
     *
     * <p>Execution providers produce slightly different floats per batch size, so this value
     * affects generated terrain bits: installs sharing a world or hydrology disk cache must
     * use the same value, and changing it can create subtle seams next to older tiles.
     */
    public static int decoderBatchSize() {
        int configured = readInt("inference.decoder_batch_size", DEFAULT_DECODER_BATCH_SIZE);
        if (configured < 1 || configured > MAX_DECODER_BATCH_SIZE) {
            System.err.println("Invalid inference.decoder_batch_size: " + configured
                    + ", using default " + DEFAULT_DECODER_BATCH_SIZE);
            return DEFAULT_DECODER_BATCH_SIZE;
        }
        return configured;
    }

    /** Numeric precision of the convolutions in the base and decoder models. */
    public enum InferencePrecision {
        /** Everything in float32. */
        FP32,
        /** Convolutions in float16 (tensor cores), everything else float32. */
        FP16_CONV
    }

    /**
     * {@code inference.precision}: {@code auto} (default) runs the base and decoder models'
     * convolutions in float16 when the CUDA provider is active and keeps float32 everywhere
     * else; {@code fp32} forces float32; {@code fp16} asks for float16 convolutions on any GPU
     * provider. The per-call difference is about the size of the CPU-vs-GPU float32 difference,
     * but like {@code inference.decoder_batch_size} it does change terrain bits, so keep it the
     * same for a world's lifetime and across installs sharing a world or hydrology cache.
     */
    public static InferencePrecision inferencePrecision(boolean cudaProvider) {
        String value = readString("inference.precision", "auto");
        return switch (value) {
            case "auto" -> cudaProvider ? InferencePrecision.FP16_CONV : InferencePrecision.FP32;
            case "fp16" -> InferencePrecision.FP16_CONV;
            case "fp32" -> InferencePrecision.FP32;
            default -> {
                System.err.println("Invalid inference.precision: " + value + ", using auto");
                yield cudaProvider ? InferencePrecision.FP16_CONV : InferencePrecision.FP32;
            }
        };
    }

    /** How far the pipeline's sliding windows overlap each other. */
    public enum WindowOverlap {
        /** Every decoder pixel is generated about twice and blended; the shipped behaviour. */
        FULL,
        /** Wider decoder stride: less duplicated inference, at some blending margin. */
        REDUCED
    }

    /**
     * Overlap between neighbouring model windows.
     *
     * <p>Each stage generates overlapping windows and blends them, which is what keeps window
     * boundaries invisible -- and also what makes the decoder generate every pixel about twice.
     * {@code reduced} widens the decoder stride (192 -> 224), with less margin for the blend to
     * hide a seam. The latent stride is not configurable: the latent stage's coarse conditioning
     * window advances in whole coarse cells per tile index, so any other latent stride would
     * slide the conditioning off the terrain it describes (see {@code WorldPipeline}).
     *
     * <p>This changes generated terrain. Treat it like {@code hydrology.tile_size}: choose it
     * before creating a world, keep it for that world's lifetime, and keep it the same across
     * installs sharing a world or a hydrology cache.
     */
    public static WindowOverlap windowOverlap() {
        String value = readString("inference.window_overlap", "full");
        return switch (value) {
            case "full" -> WindowOverlap.FULL;
            case "reduced" -> WindowOverlap.REDUCED;
            default -> {
                System.err.println("Invalid inference.window_overlap: " + value + ", using full");
                yield WindowOverlap.FULL;
            }
        };
    }

    /** TCP port for the local terrain explorer HTTP server. */
    public static int explorerPort() {
        return readInt("explorer.port", DEFAULT_EXPLORER_PORT);
    }

    /** Whether to validate SHA-256 for pre-existing local model files before use. */
    public static boolean validateModel() {
        return readBoolean("validate_model", DEFAULT_VALIDATE_MODEL);
    }

    /** Initial coarse-pixel radius for spawn land search (NxN region centered at origin). */
    public static int spawnSearchInitialSize() {
        return readInt("spawn_search.initial_size", 16);
    }

    /** Maximum coarse-pixel region size for spawn land search before giving up. */
    public static int spawnSearchMaxSize() {
        return readInt("spawn_search.max_size", 128);
    }

    /** Region side length in blocks. Must be a positive power of 2 (128, 256, 512, ...). */
    public static int tileSize() {
        return TileSizeHolder.VALUE;
    }

    /**
     * Parsed once: the density function asks for the tile size on every block sample, and
     * re-parsing the property each time was ~3% of a loaded server. The properties are loaded
     * once at class initialisation and never change afterwards.
     */
    private static final class TileSizeHolder {
        static final int VALUE = readTileSize();
    }

    private static int readTileSize() {
        int configuredTileSize = readInt("tile_size", DEFAULT_TILE_SIZE);
        if (configuredTileSize <= 0 || !isPowerOfTwo(configuredTileSize)) {
            System.err.println("Invalid tile_size: " + configuredTileSize + ", using default " + DEFAULT_TILE_SIZE);
            return DEFAULT_TILE_SIZE;
        }
        return configuredTileSize;
    }

    /** Maximum retained generated heightmap/biome regions, in bytes. */
    public static long terrainRegionCacheMaxBytes() {
        return positiveMibToBytes("terrain_cache.max_mib", DEFAULT_TERRAIN_REGION_CACHE_MAX_MIB);
    }

    /** Maximum retained generated heightmap/biome regions, by entry count. */
    public static int terrainRegionCacheMaxEntries() {
        return readPositiveInt("terrain_cache.max_entries", DEFAULT_TERRAIN_REGION_CACHE_MAX_ENTRIES);
    }

    /** Per-tensor cache limit for pipeline windows, in bytes. */
    public static long pipelineTensorCacheMaxBytes() {
        return positiveMibToBytes("pipeline_cache.tensor_max_mib", DEFAULT_PIPELINE_TENSOR_CACHE_MAX_MIB);
    }

    /** Side length of a canonical hydrology tile in output pixels/blocks. */
    public static int hydrologyTileSize() {
        int configured = readInt("hydrology.tile_size", DEFAULT_HYDROLOGY_TILE_SIZE);
        if (configured < 256 || configured > MAX_HYDROLOGY_TILE_SIZE || !isPowerOfTwo(configured)) {
            System.err.println("Invalid hydrology.tile_size: " + configured
                    + ", using default " + DEFAULT_HYDROLOGY_TILE_SIZE);
            return DEFAULT_HYDROLOGY_TILE_SIZE;
        }
        return configured;
    }

    /** Fixed analysis halo around each canonical hydrology tile. */
    public static int hydrologyAnalysisHalo() {
        int configured = readPositiveInt("hydrology.analysis_halo", DEFAULT_HYDROLOGY_ANALYSIS_HALO);
        int max = Math.max(1, hydrologyTileSize() / 2);
        if (configured > max) {
            System.err.println("Invalid hydrology.analysis_halo: " + configured
                    + ", clamping to " + max);
            return max;
        }
        return configured;
    }

    /** CPU workers used by independent hydrology passes. Zero selects all logical CPUs except one. */
    public static int hydrologyWorkerThreads() {
        int available = Math.max(1, Runtime.getRuntime().availableProcessors());
        int automatic = Math.max(1, available - 1);
        int configured = readInt("hydrology.worker_threads", DEFAULT_HYDROLOGY_WORKER_THREADS);
        if (configured == 0) return automatic;
        if (configured < 0 || configured > MAX_HYDROLOGY_WORKER_THREADS) {
            System.err.println("Invalid hydrology.worker_threads: " + configured
                    + ", using automatic value " + automatic);
            return automatic;
        }
        return Math.min(configured, available);
    }

    /** Maximum retained canonical hydrology tiles, in bytes. */
    public static long hydrologyCacheMaxBytes() {
        return positiveMibToBytes("hydrology.cache.max_mib", DEFAULT_HYDROLOGY_CACHE_MAX_MIB);
    }

    /** Maximum retained canonical hydrology tiles, by entry count. */
    public static int hydrologyCacheMaxEntries() {
        return readPositiveInt("hydrology.cache.max_entries", DEFAULT_HYDROLOGY_CACHE_MAX_ENTRIES);
    }

    /** Whether compact canonical hydrology tiles are persisted under the game cache directory. */
    public static boolean hydrologyDiskCacheEnabled() {
        return readBoolean("hydrology.disk_cache.enabled", DEFAULT_HYDROLOGY_DISK_CACHE_ENABLED);
    }

    /** Namespace used to invalidate disk tiles when custom terrain models are replaced. */
    public static String hydrologyDiskCacheNamespace() {
        return readString("hydrology.disk_cache.namespace", "default");
    }

    /** Maximum retained coarse drainage tiles, in bytes. */
    public static long coarseDrainageCacheMaxBytes() {
        return positiveMibToBytes("coarse_drainage.cache.max_mib", DEFAULT_COARSE_DRAINAGE_CACHE_MAX_MIB);
    }

    /** Maximum retained coarse drainage tiles, by entry count. */
    public static int coarseDrainageCacheMaxEntries() {
        return readPositiveInt("coarse_drainage.cache.max_entries", DEFAULT_COARSE_DRAINAGE_CACHE_MAX_ENTRIES);
    }

    /** Whether coarse drainage tiles are persisted under the game cache directory. */
    public static boolean coarseDrainageDiskCacheEnabled() {
        return readBoolean("coarse_drainage.disk_cache.enabled", DEFAULT_COARSE_DRAINAGE_DISK_CACHE_ENABLED);
    }

    /**
     * Whether coarse drainage super-tiles for neighbouring regions are built during idle time.
     *
     * <p>Entering a fresh super-tile costs one drainage pass, and without this it lands on
     * whichever chunk asks for it first. Warming runs only when no tile is being generated, so it
     * spends GPU time that would otherwise be idle. The generated terrain is the same either way.
     */
    /**
     * Whether the canonical hydrology tiles around the player are built in the background before a
     * chunk asks for them.
     *
     * <p>Building a tile takes a couple of seconds and covers 2048 blocks, so without this the
     * first chunk to cross a tile boundary stalls for that long. The work is identical whenever it
     * runs and chunk generation leaves the GPU idle most of the time, so doing it early costs
     * nothing but memory for the tiles already in the cache budget. Generated terrain is identical
     * either way.
     */
    public static boolean terrainTilePrefetchEnabled() {
        return readBoolean("terrain_prefetch.enabled", DEFAULT_TERRAIN_TILE_PREFETCH_ENABLED);
    }

    public static boolean coarseDrainagePrefetchEnabled() {
        return readBoolean("coarse_drainage.prefetch", DEFAULT_COARSE_DRAINAGE_PREFETCH_ENABLED);
    }

    /** Namespace used to invalidate disk tiles when custom terrain models are replaced. */
    public static String coarseDrainageDiskCacheNamespace() {
        return readString("coarse_drainage.disk_cache.namespace", "default");
    }

    /**
     * Whether the noise fill stops at the highest block the terrain, sea, aquifers and structure
     * beards can reach, instead of evaluating density for the whole ~800-block column. {@code true}
     * (default) and {@code false}; {@code verify} fills the full column and logs any chunk that
     * has non-air blocks above the bound. Generated terrain is identical either way.
     */
    public static String boundedNoiseFill() {
        return readString("worldgen.bounded_noise_fill", "true");
    }

    /** Global kill switch for surface structures registered by companion mods. */
    public static boolean surfaceFeaturesEnabled() {
        return readBoolean("surface_features.enabled", DEFAULT_SURFACE_FEATURES_ENABLED);
    }

    /**
     * Whether carver altitudes are moved from the vanilla-height world they were authored for into
     * our scaled one, so that another mod's or pack's caves reach our terrain instead of stopping
     * in a band near the world floor. Turn off to run every carver exactly as it was written, which
     * leaves the terrain above roughly y=180 solid at world scales above 1.
     *
     * <p>Never has any effect at world scale 1, where the two heights are the same.</p>
     */
    public static boolean liftCarversToTerrain() {
        return readBoolean("caves.lift_carvers", DEFAULT_LIFT_CARVERS);
    }

    /**
     * Whether a carver whose altitude range was stretched also gets its per-chunk spawn chance
     * raised by the same factor, so that caves stay as frequent per vertical slab of world as the
     * author intended. Without it a tall world gets vanilla's <i>number</i> of cave systems spread
     * over several times the height, and cave entrances become correspondingly rare.
     *
     * <p>Applies only to carvers that place discrete cave systems from a spawn chance -- vanilla's
     * caves and canyons and anything reusing their configuration. Carvers that fill a whole chunk
     * from noise, such as YUNG's Better Caves, already scale with the band they are given.</p>
     */
    public static boolean caveDensityCompensation() {
        return readBoolean("caves.density_compensation", DEFAULT_CAVE_DENSITY_COMPENSATION);
    }

    /**
     * Whether the cave mod bundled with this jar (YUNG's Better Caves) generates. It is bundled
     * jar-in-jar, so a player who prefers a different cave overhaul cannot simply remove it; this
     * is how they turn it off.
     *
     * <p>Turning it off drops its carvers from every biome and puts vanilla's back, unless another
     * mod's cave carver is already there -- in which case that mod's caves are the ones that
     * generate. See {@code ScaledCarvers}.</p>
     */
    public static boolean bundledCaveModEnabled() {
        return readBoolean("caves.bundled_cave_mod", DEFAULT_BUNDLED_CAVE_MOD_ENABLED);
    }

    /**
     * Whether snow lies deeper the colder the ground is -- 1..7 layers between -3 and -7 C,
     * then a snow block plus 1..7 layers down to -12 C -- instead of vanilla's single layer
     * everywhere. Decoration only: turning it off or on changes nothing already generated.
     */
    public static boolean snowDepthScaling() {
        return readBoolean("snow.depth_scaling", DEFAULT_SNOW_DEPTH_SCALING);
    }

    /**
     * Whether vanilla's altitude cooling applies on top of the biome's temperature. Vanilla lowers
     * a biome's temperature above y 80, so a temperate mountain biome snows once it is high
     * enough. Terrain Diffusion already picks each biome for the model's temperature at that
     * height, and its catalog puts the cool mountain biomes (windswept hills, cold desert, ...)
     * only on ground it calls not snowy, so cooling them again buried warm ranges in snow.
     * Off (the default): a biome snows only where its own temperature says so. Affects snow and
     * ice placed by world generation and the weather at a position.
     */
    public static boolean snowAltitudeCooling() {
        return readBoolean("snow.altitude_cooling", DEFAULT_SNOW_ALTITUDE_COOLING);
    }

    /**
     * Layer cap where snow sits on a block that keeps something alive under it (a plant's block
     * entity), so a mod like Snow Real Magic can keep tending it; keep equal to that mod's
     * accumulation.maxLayers. 1..8.
     */
    public static int snowMaxLayersOverVegetation() {
        return Math.max(1, Math.min(8, readInt("snow.max_layers_over_vegetation", DEFAULT_SNOW_MAX_LAYERS_OVER_VEGETATION)));
    }

    /**
     * Whether a cave band authored to reach the surface is extended all the way to the top of
     * the world instead of stopping where its lifted top lands. Lifting keeps a band's authored
     * proportions, but the terrain does not: vanilla's caves stop at y=180 and Better Caves' at
     * y=80 in a world whose peaks sit around y=200-300, and at world scale 2 those tops land at
     * y=297 and y=97 under summits around y=400-550. With this on, every band whose authored top is
     * above sea level runs to the summit, and a spawn-chance carver's density compensation covers
     * the extra height. Bands that stay below sea level -- the deep caverns -- are never touched.
     * Changes which caves generate: pick it before creating a world and keep it.
     */
    public static boolean carversReachSummits() {
        return readBoolean("caves.reach_summits", DEFAULT_CARVERS_REACH_SUMMITS);
    }

    /**
     * Whether the bundled Better Caves carver gets an extra cavern layer in the mountains: a clone
     * of its own first cavern layer, so its caverns keep the mod's (or the pack's) tuning, with
     * the band moved from the world floor to roughly y=177 (at scale 2) up to the summit. Lowland
     * terrain never reaches the band. Does nothing without a Better Caves carver in the biome.
     * Changes which caves generate: pick it before creating a world and keep it.
     */
    public static boolean mountainCavernsEnabled() {
        return readBoolean("caves.mountain_caverns", DEFAULT_MOUNTAIN_CAVERNS);
    }

    /**
     * Share of cavern regions in the mountain layer that actually hold caverns, 0..100; Better
     * Caves' own deep layer ships at 23. Higher means larger, more connected mountain systems.
     */
    /**
     * Whether the shipped noise caves -- vanilla's cheese caverns, spaghetti tunnels, noodle
     * caves and cave entrances, cut in the density function and extended to the tall world --
     * generate. {@code auto} (the default) turns them on unless YUNG's Better Caves is present
     * and enabled, since the two together would hollow the world out; {@code true} and
     * {@code false} force it. Changes which caves generate: pick it before creating a world.
     */
    public static boolean noiseCavesEnabled() {
        String value = readString("caves.noise_caves", "auto");
        if ("true".equals(value)) return true;
        if ("false".equals(value)) return false;
        return !(bundledCaveModEnabled() && classPresent("com.yungnickyoung.minecraft.bettercaves.BetterCavesCommon"));
    }

    private static boolean classPresent(String className) {
        try {
            Class.forName(className, false, TerrainDiffusionConfig.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException | LinkageError absent) {
            return false;
        }
    }

    public static float mountainCavernChancePercent() {
        return readFloatInRange("caves.mountain_caverns.chance", DEFAULT_MOUNTAIN_CAVERN_CHANCE_PERCENT, 0f, 100f);
    }

    /**
     * Orographic rain: the windward flank of a mountain range (see {@code ExposureField}) gets up to
     * 150 mm more precipitation and the lee flank loses up to 30 % of its rain above 600 mm, for biome
     * selection only -- rivers, lakes and terrain keep the model's precipitation. Gives every high range a greener wet side and a
     * drier open side. Changes biomes above ~800 m: pick it before creating a world and keep it.
     */
    public static boolean orographicRainEnabled() {
        return readBoolean("climate.orographic.enabled", DEFAULT_OROGRAPHIC_RAIN_ENABLED);
    }

    /**
     * Whether warm-mountain belts are active: regions where the temperature lapse rate is eased
     * towards {@link #warmMountainLapseCPerKm()} so high terrain stays temperate or hot instead
     * of always turning cold and snowy. Inside a belt this changes biomes and, through the
     * runoff model's temperature term, river carving; nothing outside the belts moves. Like
     * {@code tile_size}, pick it before creating a world and keep it.
     */
    public static boolean warmMountainsEnabled() {
        return readBoolean("climate.warm_mountains.enabled", DEFAULT_WARM_MOUNTAINS_ENABLED);
    }

    /**
     * Lapse rate inside a warm-mountain belt, in C per km. The normal rate is about -6.5; values
     * closer to 0 keep more warmth at altitude, positive values make peaks hotter than the
     * lowlands. Values colder than the regression at a position are ignored there.
     */
    public static float warmMountainLapseCPerKm() {
        return readFloatInRange("climate.warm_mountains.lapse_c_per_km",
                DEFAULT_WARM_MOUNTAIN_LAPSE_C_PER_KM, -12f, 12f);
    }

    /**
     * The steepest rate at which temperature may fall with height, in C per km. The climate regression fits a slope
     * per area from the model's own temperature and elevation; where regional climate differences leak into that fit
     * it comes out far steeper than real air (dry air cools at most ~9.8 C/km, a typical atmosphere ~6.5), and every
     * peak above the smoothed coarse terrain turned to snow even over hot deserts. Default -6.5: mountains never cool
     * faster than the standard atmosphere. -12 restores the old behaviour. Changes biomes and river carving: pick it
     * before creating a world.
     */
    public static float steepestLapseCPerKm() {
        return readFloatInRange("climate.steepest_lapse_c_per_km", DEFAULT_STEEPEST_LAPSE_C_PER_KM, -12f, -3f);
    }

    private static void loadDefaults() {
        boolean loadedFromResource = false;
        try (InputStream in = TerrainDiffusionConfig.class.getResourceAsStream(RESOURCE_PATH)) {
            if (in != null) {
                PROPERTIES.load(in);
                loadedFromResource = true;
            }
        } catch (IOException e) {
            System.err.println("Failed to load default config from resource: " + e.getMessage());
        }

        if (!loadedFromResource) {
            PROPERTIES.setProperty("inference.device", "gpu");
            PROPERTIES.setProperty("validate_model", String.valueOf(DEFAULT_VALIDATE_MODEL));
            PROPERTIES.setProperty("tile_size", String.valueOf(DEFAULT_TILE_SIZE));
            PROPERTIES.setProperty("terrain_cache.max_mib", String.valueOf(DEFAULT_TERRAIN_REGION_CACHE_MAX_MIB));
            PROPERTIES.setProperty("terrain_cache.max_entries", String.valueOf(DEFAULT_TERRAIN_REGION_CACHE_MAX_ENTRIES));
            PROPERTIES.setProperty("pipeline_cache.tensor_max_mib", String.valueOf(DEFAULT_PIPELINE_TENSOR_CACHE_MAX_MIB));
            PROPERTIES.setProperty("hydrology.tile_size", String.valueOf(DEFAULT_HYDROLOGY_TILE_SIZE));
            PROPERTIES.setProperty("hydrology.analysis_halo", String.valueOf(DEFAULT_HYDROLOGY_ANALYSIS_HALO));
            PROPERTIES.setProperty("hydrology.worker_threads", String.valueOf(DEFAULT_HYDROLOGY_WORKER_THREADS));
            PROPERTIES.setProperty("hydrology.cache.max_mib", String.valueOf(DEFAULT_HYDROLOGY_CACHE_MAX_MIB));
            PROPERTIES.setProperty("hydrology.cache.max_entries", String.valueOf(DEFAULT_HYDROLOGY_CACHE_MAX_ENTRIES));
            PROPERTIES.setProperty("hydrology.disk_cache.enabled", String.valueOf(DEFAULT_HYDROLOGY_DISK_CACHE_ENABLED));
            PROPERTIES.setProperty("hydrology.disk_cache.namespace", "default");
            PROPERTIES.setProperty("coarse_drainage.cache.max_mib", String.valueOf(DEFAULT_COARSE_DRAINAGE_CACHE_MAX_MIB));
            PROPERTIES.setProperty("coarse_drainage.cache.max_entries", String.valueOf(DEFAULT_COARSE_DRAINAGE_CACHE_MAX_ENTRIES));
            PROPERTIES.setProperty("coarse_drainage.disk_cache.enabled", String.valueOf(DEFAULT_COARSE_DRAINAGE_DISK_CACHE_ENABLED));
            PROPERTIES.setProperty("coarse_drainage.disk_cache.namespace", "default");
            PROPERTIES.setProperty("coarse_drainage.prefetch", String.valueOf(DEFAULT_COARSE_DRAINAGE_PREFETCH_ENABLED));
            PROPERTIES.setProperty("surface_features.enabled", String.valueOf(DEFAULT_SURFACE_FEATURES_ENABLED));
        }
    }

    private static String readString(String key, String defaultValue) {
        String value = PROPERTIES.getProperty(key);
        return value != null ? value.trim().toLowerCase() : defaultValue;
    }

    private static Path resolveConfigPath() {
        try {
            return PlatformPaths.configDir().resolve(FILE_NAME);
        } catch (RuntimeException e) {
            System.err.println("Loader config directory unavailable: " + e.getMessage());
            return null;
        }
    }

    private static void loadOverrides(Path configPath) {
        try {
            Files.createDirectories(configPath.getParent());
            if (Files.exists(configPath)) {
                try (InputStream in = Files.newInputStream(configPath)) {
                    Properties overrides = new Properties();
                    overrides.load(in);
                    PROPERTIES.putAll(overrides);
                }
            } else {
                writeConfig(configPath);
            }
        } catch (IOException e) {
            System.err.println("Failed to read config file: " + e.getMessage());
        }
    }

    private static void writeConfig(Path configPath) {
        try (InputStream defaultConfigInputStream = TerrainDiffusionConfig.class.getResourceAsStream(RESOURCE_PATH)) {
            if (defaultConfigInputStream != null) {
                Files.copy(defaultConfigInputStream, configPath);
                return;
            }
            System.err.println("Default config resource not found: " + RESOURCE_PATH);
        } catch (IOException e) {
            System.err.println("Failed to copy default config resource: " + e.getMessage());
        }
    }

    private static boolean readBoolean(String key, boolean defaultValue) {
        String value = PROPERTIES.getProperty(key);
        return value != null ? Boolean.parseBoolean(value.trim()) : defaultValue;
    }

    private static int readInt(String key, int defaultValue) {
        String value = PROPERTIES.getProperty(key);
        if (value == null) return defaultValue;
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            System.err.println("Invalid int for " + key + ": " + value + ", using default " + defaultValue);
            return defaultValue;
        }
    }

    private static float readFloatInRange(String key, float defaultValue, float min, float max) {
        String value = PROPERTIES.getProperty(key);
        if (value == null) return defaultValue;
        try {
            float parsed = Float.parseFloat(value.trim());
            if (parsed < min || parsed > max || Float.isNaN(parsed)) {
                System.err.println("Out-of-range value for " + key + ": " + value
                        + " (expected " + min + ".." + max + "), using default " + defaultValue);
                return defaultValue;
            }
            return parsed;
        } catch (NumberFormatException e) {
            System.err.println("Invalid float for " + key + ": " + value + ", using default " + defaultValue);
            return defaultValue;
        }
    }


    private static int readPositiveInt(String key, int defaultValue) {
        int value = readInt(key, defaultValue);
        if (value <= 0) {
            System.err.println("Invalid positive int for " + key + ": " + value + ", using default " + defaultValue);
            return defaultValue;
        }
        return value;
    }

    private static long positiveMibToBytes(String key, int defaultMib) {
        int mib = readPositiveInt(key, defaultMib);
        return (long) mib * 1024L * 1024L;
    }

    private static boolean isPowerOfTwo(int value) {
        return (value & (value - 1)) == 0;
    }

    private static String readBuildVariant() {
        try (InputStream in = TerrainDiffusionConfig.class.getResourceAsStream("/build-variant.properties")) {
            if (in == null) return "unknown";
            Properties props = new Properties();
            props.load(in);
            return props.getProperty("build.variant", "unknown");
        } catch (IOException e) {
            return "unknown";
        }
    }

}
