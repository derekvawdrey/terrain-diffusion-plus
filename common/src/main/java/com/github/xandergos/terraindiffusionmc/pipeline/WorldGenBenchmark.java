package com.github.xandergos.terraindiffusionmc.pipeline;

import com.github.xandergos.terraindiffusionmc.config.TerrainDiffusionConfig;
import com.github.xandergos.terraindiffusionmc.hydrology.HydrologyParallel;
import com.github.xandergos.terraindiffusionmc.hydrology.HydrologyProvider;

import com.github.xandergos.terraindiffusionmc.biome.TerrainBiomeRegistry;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * End-to-end timing harness for one canonical hydrology tile: the exact work a player's machine
 * does when world generation reaches fresh terrain. Unlike
 * {@link com.github.xandergos.terraindiffusionmc.hydrology.HydrologyBenchmark}, which feeds the
 * river code synthetic noise, this runs the real ONNX pipeline (coarse -> latent -> decoder) and
 * then the river/biome passes over its output, so the printed split shows which half to optimise.
 *
 * <p>No Minecraft is needed: it drives {@link LocalTerrainProvider#generateHydrologyTileUncached}
 * with an explicit scale, so {@code WorldScaleManager} is never touched. Run it from a directory
 * with a {@code config/} folder and either a {@code terrain-diffusion-models/} directory or
 * {@code -DterrainDiffusion.devModelDirectory=...}.
 *
 * <p>Usage: {@code WorldGenBenchmark [scale] [tiles] [tileSize] [halo]} (defaults: scale 2, one
 * tile, and the configured hydrology tile size/halo). Each tile is generated at a different
 * origin with cold pipeline caches, so per-tile numbers are comparable.
 */
public final class WorldGenBenchmark {

    private WorldGenBenchmark() {
    }

    public static void main(String[] args) throws Exception {
        int scale = args.length > 0 ? Integer.parseInt(args[0]) : 2;
        int tiles = args.length > 1 ? Integer.parseInt(args[1]) : 1;
        int tileSize = args.length > 2 ? Integer.parseInt(args[2]) : TerrainDiffusionConfig.hydrologyTileSize();
        int halo = args.length > 3 ? Integer.parseInt(args[3]) : TerrainDiffusionConfig.hydrologyAnalysisHalo();
        // "cold":   far-apart tiles with cleared caches, i.e. the worst case for one tile.
        // "walk":   neighbouring tiles with caches kept, i.e. a player exploring in one direction.
        // "walk2d": a serpentine over a square block of adjacent tiles, i.e. a player exploring an
        //           area. Unlike "walk" this revisits the row above, so it only reuses the window
        //           caches if they are large enough to hold more than one tile's windows.
        // "parN":   N tiles generated at once, i.e. several chunk workers wanting fresh terrain.
        // "probe":  one tile at the block position given by the next two arguments (x z), with its
        //           biome shares by elevation band -- for checking what a change did to a known
        //           place (a warm belt, a mountain range) rather than how fast it was.
        String mode = args.length > 4 ? args[4].toLowerCase() : "cold";
        boolean walk = mode.equals("walk");
        boolean walk2d = mode.equals("walk2d");
        int parallelTiles = mode.startsWith("par") ? Integer.parseInt(mode.substring(3)) : 1;

        int analysis = tileSize + 2 * halo;
        System.out.printf("World generation benchmark: scale=%d tiles=%d tileSize=%d halo=%d%n",
                scale, tiles, tileSize, halo);
        System.out.printf("  analysis grid %dx%d blocks (%,d cells), native pixels ~%dx%d%n",
                analysis, analysis, (long) analysis * analysis, analysis / scale, analysis / scale);
        System.out.printf("  hydrology workers=%d, decoder batch=%d, offload_models=%s%n%n",
                HydrologyParallel.workerThreads(), TerrainDiffusionConfig.decoderBatchSize(),
                TerrainDiffusionConfig.offloadModels());

        long modelLoadStart = System.nanoTime();
        LocalTerrainProvider provider = LocalTerrainProvider.getInstance();
        System.out.printf("Models ready in %d ms (provider: %s)%n%n",
                millis(modelLoadStart, System.nanoTime()), OnnxModel.getResolvedInferenceProvider());

        if (parallelTiles > 1) {
            runConcurrent(provider, tiles, parallelTiles, tileSize, halo, scale, analysis);
            return;
        }
        if (mode.equals("probe")) {
            int blockX = args.length > 5 ? Integer.parseInt(args[5]) : 0;
            int blockZ = args.length > 6 ? Integer.parseInt(args[6]) : 0;
            runProbe(provider, blockX, blockZ, tileSize, halo, scale);
            return;
        }

        List<Long> tileMillis = new ArrayList<>(tiles);
        int serpentineWidth = (int) Math.round(Math.sqrt(tiles));
        for (int tile = 0; tile < tiles; tile++) {
            int coreI0 = walk ? 0 : tile * tileSize * 4;
            int coreJ0 = walk ? tile * tileSize : 0;
            if (walk2d) {
                int row = tile / serpentineWidth;
                int column = tile % serpentineWidth;
                // Reverse alternate rows so consecutive tiles always share an edge.
                if ((row & 1) == 1) column = serpentineWidth - 1 - column;
                coreI0 = row * tileSize;
                coreJ0 = column * tileSize;
            }
            // -Dtd.originX/-Dtd.originZ shift the walk, e.g. to map a different region.
            coreI0 += Integer.getInteger("td.originZ", 0);
            coreJ0 += Integer.getInteger("td.originX", 0);
            if (!walk && !walk2d) {
                // Fresh origin and empty caches: nothing from the previous tile can be reused.
                provider.clearPipelineCaches();
            }
            InferenceStats.reset();

            long start = System.nanoTime();
            HydrologyProvider.HydrologyTile generated = provider.generateHydrologyTileUncached(
                    coreI0, coreJ0, tileSize, halo, scale, false);
            long elapsed = millis(start, System.nanoTime());
            tileMillis.add(elapsed);

            System.out.printf("Tile %d/%d at (%d, %d): %d ms  [checksum %d]%n",
                    tile + 1, tiles, coreJ0, coreI0, elapsed, checksum(generated));
            dumpTile(generated, coreJ0, coreI0);
            System.out.print(InferenceStats.format());
            System.out.println();
        }

        System.out.printf("Per-tile totals (ms): %s%n", tileMillis);
        System.out.printf("Biome rule fallbacks (pixels with no matching rule, of %,d): %s%n",
                (long) tiles * tileSize * tileSize, BiomeClassifier.describeRuleFallbacks());
        if (!com.github.xandergos.terraindiffusionmc.biome.BiomeRuleEngine.HOLE_SAMPLES.isEmpty()) {
            java.util.List<String> lines = new java.util.ArrayList<>();
            lines.add(java.util.Arrays.toString(com.github.xandergos.terraindiffusionmc.biome.TerrainBiomeCondition.Variable.values()));
            for (float[] row : com.github.xandergos.terraindiffusionmc.biome.BiomeRuleEngine.HOLE_SAMPLES) {
                lines.add(java.util.Arrays.toString(row));
            }
            java.nio.file.Files.write(java.nio.file.Path.of("biome_holes.txt"), lines);
            System.out.println("Biome hole samples written to biome_holes.txt (" + (lines.size() - 1) + ")");
        }
        if (tileMillis.size() > 1) {
            long sum = 0L;
            for (int i = 1; i < tileMillis.size(); i++) sum += tileMillis.get(i);
            System.out.printf("Mean excluding first tile: %d ms%n", sum / (tileMillis.size() - 1));
        }
        System.out.printf("Blocks per second: %.0f%n",
                (double) analysis * analysis * 1000.0 / Math.max(1L, tileMillis.get(tileMillis.size() - 1)));
    }

    /**
     * Generates {@code tiles} distant tiles through a pool of {@code workers} threads and reports
     * throughput. The point is overlap: one tile's GPU inference can run while another's river and
     * biome passes use the CPU, so wall time per tile should approach the larger of the two rather
     * than their sum. Tile results are checksummed to confirm concurrency changes nothing.
     */
    private static void runConcurrent(LocalTerrainProvider provider, int tiles, int workers,
                                      int tileSize, int halo, int scale, int analysis) throws Exception {
        System.out.printf("Concurrent mode: %d tiles through %d worker threads%n", tiles, workers);
        ExecutorService pool = Executors.newFixedThreadPool(workers);
        try {
            List<Callable<String>> jobs = new ArrayList<>(tiles);
            for (int tile = 0; tile < tiles; tile++) {
                int coreI0 = tile * tileSize * 4;
                jobs.add(() -> {
                    long start = System.nanoTime();
                    HydrologyProvider.HydrologyTile generated = provider.generateHydrologyTileUncached(
                            coreI0, 0, tileSize, halo, scale, false);
                    return String.format("  tile at (0, %d): %d ms  [checksum %d]",
                            coreI0, millis(start, System.nanoTime()), checksum(generated));
                });
            }
            long start = System.nanoTime();
            for (Future<String> result : pool.invokeAll(jobs)) {
                System.out.println(result.get());
            }
            long elapsed = millis(start, System.nanoTime());
            System.out.printf("%d tiles in %d ms -> %d ms per tile, %.0f blocks per second%n",
                    tiles, elapsed, elapsed / tiles,
                    (double) analysis * analysis * tiles * 1000.0 / Math.max(1L, elapsed));
            System.out.print(InferenceStats.format());
        } finally {
            pool.shutdownNow();
        }
    }

    /**
     * Cheap order-sensitive hash of the tile payload. Printing it makes an accidental change in
     * generated terrain visible immediately: an optimisation that keeps the numbers identical
     * keeps this identical too.
     */
    /**
     * Generates the tile whose core starts at ({@code blockX}, {@code blockZ}) and prints its
     * checksum plus the biome shares of the land at and above a few elevations, so a change to
     * climate, biome rules or rivers can be read off a known place.
     */
    private static void runProbe(LocalTerrainProvider provider, int blockX, int blockZ,
                                 int tileSize, int halo, int scale) {
        long start = System.nanoTime();
        HydrologyProvider.HydrologyTile tile = provider.generateHydrologyTileUncached(
                blockZ, blockX, tileSize, halo, scale, false);
        System.out.printf("Probe tile at (%d, %d) size %d: %d ms  [checksum %d]%n",
                blockX, blockZ, tileSize, millis(start, System.nanoTime()), checksum(tile));
        writeProbeImage(tile, blockX, blockZ, tileSize);
        TerrainBiomeRegistry registry = TerrainBiomeRegistry.instance();
        int[] floors = {Integer.MIN_VALUE, 0, 1500, 2500, 3500};
        for (int floor : floors) {
            Map<String, Integer> shares = new HashMap<>();
            int total = 0;
            for (int index = 0; index < tile.biomeIndexes.length; index++) {
                if (tile.adjustedElevation[index] < floor) continue;
                total++;
                shares.merge(registry.byIndex(tile.biomeIndexes[index]).key(), 1, Integer::sum);
            }
            if (total == 0) continue;
            final int count = total;
            System.out.printf("  elevation >= %s m: %d cells%n",
                    floor == Integer.MIN_VALUE ? "any" : String.valueOf(floor), total);
            shares.entrySet().stream()
                    .sorted((a, b) -> b.getValue() - a.getValue())
                    .limit(8)
                    .forEach(entry -> System.out.printf("    %-42s %5.1f%%%n",
                            entry.getKey(), 100.0 * entry.getValue() / count));
        }
    }

    /**
     * Writes {@code probe-<x>-<z>.png} in the working directory: hill-shaded carved elevation
     * with water in blue (rivers by mask strength, deeper blue where the water is deeper), so
     * a change to rivers, lakes or carving can be looked at rather than only checksummed.
     */
    private static void writeProbeImage(HydrologyProvider.HydrologyTile tile, int blockX, int blockZ, int tileSize) {
        int w = tile.width, h = tile.height;
        java.awt.image.BufferedImage image = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_RGB);
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        for (short e : tile.adjustedElevation) { lo = Math.min(lo, e); hi = Math.max(hi, e); }
        float range = Math.max(1, hi - Math.max(lo, 0));
        for (int r = 0; r < h; r++) {
            for (int c = 0; c < w; c++) {
                int i = r * w + c;
                int e = tile.adjustedElevation[i];
                int ex = tile.adjustedElevation[r * w + Math.min(w - 1, c + 1)] - tile.adjustedElevation[r * w + Math.max(0, c - 1)];
                int ez = tile.adjustedElevation[Math.min(h - 1, r + 1) * w + c] - tile.adjustedElevation[Math.max(0, r - 1) * w + c];
                float shade = (float) (0.55 + 0.45 * Math.max(-1, Math.min(1, (-ex - ez) / 60.0)));
                float tone = e <= 0 ? 0.35f : 0.45f + 0.55f * (e / range);
                int base = Math.max(0, Math.min(255, Math.round(255 * tone * shade)));
                int red = base, green = base, blue = base;
                if (e <= 0) { red = 20; green = 40; blue = 110; }
                int mask = tile.waterMask[i] & 0xFF;
                if (mask > 0 && tile.waterSurface[i] != Short.MIN_VALUE) {
                    int depth = Math.max(0, tile.waterSurface[i] - e);
                    float k = Math.min(1f, 0.55f + mask / 255f * 0.45f);
                    float d = Math.min(1f, depth / 60f);
                    red = Math.round(red * (1 - k) + (30 - 20 * d) * k);
                    green = Math.round(green * (1 - k) + (120 - 70 * d) * k);
                    blue = Math.round(blue * (1 - k) + (230 - 60 * d) * k);
                }
                image.setRGB(c, r, (red << 16) | (green << 8) | blue);
            }
        }
        try {
            java.io.File out = new java.io.File("probe-" + blockX + "-" + blockZ + ".png");
            javax.imageio.ImageIO.write(image, "png", out);
            System.out.println("  image written: " + out.getAbsolutePath());
        } catch (java.io.IOException e) {
            System.out.println("  image not written: " + e);
        }
    }

    /**
     * With {@code -Dtd.dumpDir=<dir>}, writes {@code tile-<x>-<z>.bin}: width, height (int32 LE),
     * then elevation, biome, water surface (int16 LE each) and water mask (uint8), so two builds
     * can be compared cell by cell when their checksums are expected to differ.
     */
    private static void dumpTile(HydrologyProvider.HydrologyTile tile, int blockX, int blockZ) {
        String dir = System.getProperty("td.dumpDir");
        if (dir == null) return;
        int n = tile.width * tile.height;
        java.nio.ByteBuffer out = java.nio.ByteBuffer.allocate(8 + n * 7).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        out.putInt(tile.width).putInt(tile.height);
        for (short v : tile.adjustedElevation) out.putShort(v);
        for (short v : tile.biomeIndexes) out.putShort(v);
        for (short v : tile.waterSurface) out.putShort(v);
        out.put(tile.waterMask);
        try {
            java.nio.file.Path path = java.nio.file.Path.of(dir, "tile-" + blockX + "-" + blockZ + ".bin");
            java.nio.file.Files.createDirectories(path.getParent());
            java.nio.file.Files.write(path, out.array());
        } catch (java.io.IOException e) {
            System.out.println("  dump not written: " + e);
        }
    }

    private static long checksum(HydrologyProvider.HydrologyTile tile) {
        long hash = 1125899906842597L;
        for (short value : tile.adjustedElevation) hash = hash * 31 + value;
        for (short value : tile.biomeIndexes) hash = hash * 31 + value;
        for (byte value : tile.waterMask) hash = hash * 31 + value;
        for (short value : tile.waterSurface) hash = hash * 31 + value;
        return hash;
    }

    private static long millis(long fromNanos, long toNanos) {
        return (toNanos - fromNanos) / 1_000_000L;
    }
}
