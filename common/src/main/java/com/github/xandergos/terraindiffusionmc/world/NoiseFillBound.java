package com.github.xandergos.terraindiffusionmc.world;

import com.github.xandergos.terraindiffusionmc.config.TerrainDiffusionConfig;
import com.github.xandergos.terraindiffusionmc.pipeline.LocalTerrainProvider;
import com.github.xandergos.terraindiffusionmc.pipeline.LocalTerrainProvider.HeightmapData;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.atomic.AtomicLong;

/**
 * How high the noise fill of one chunk can possibly place anything other than air.
 *
 * <p>Vanilla's {@code doFill} evaluates the density function and the aquifer for every block from
 * the bottom of the world to the build limit. Our world is ~800 blocks tall and the surface of a
 * lowland chunk sits near y=70-100, so most of that work computes air the heightmap already
 * predicts. The noise-fill mixin passes {@code doFill} a smaller cell count, so it stops at the
 * first cell above this bound; the cells above stay as the chunk's default air.</p>
 *
 * <p><b>Why the bound is exact, not a heuristic.</b> Our final density is
 * {@code T + 2.5B + cave} where {@code T} is {@link TerrainDiffusionDensityFunction}'s
 * {@code (h - y - 0.5) / 16} and {@code cave} is either 0 or {@code min(T, I, N) - T}; NoiseChunk
 * adds {@code B} (the beardifier) once more. With {@code B = 0} the density is therefore at most
 * {@code T}, which is negative for every {@code y >= h}. A non-positive density goes to the
 * aquifer, which returns a fluid only below one of three levels:</p>
 * <ul>
 *   <li>the global sea level (water below {@code seaLevel});</li>
 *   <li>a randomized local level, clamped to the preliminary surface level of the aquifer grid
 *       point's own column (at most {@code h - 7} there). Grid points that serve a chunk lie within
 *       16 blocks of it horizontally, so the bound scans the chunk plus a 16-block ring;</li>
 *   <li>the global status again (sea level) in every other branch.</li>
 * </ul>
 * <p>The beardifier is non-zero only up to 11 blocks above a nearby structure piece's top, its
 * ground level, or a jigsaw junction's ground level; the version-specific mixin adds that bound.
 * Every skipped block is thus air in vanilla's fill too, and every kept block is computed exactly
 * as before (nothing in a cell's evaluation depends on which other cells were evaluated: the
 * interpolators' corner slices are still filled for the full column, and every cache involved is
 * keyed on position). {@code worldgen.bounded_noise_fill=verify} checks this on live chunks.</p>
 */
public final class NoiseFillBound {
    private static final Logger LOG = LoggerFactory.getLogger(NoiseFillBound.class);

    /** No bound: fill the whole column, as vanilla does. */
    public static final int UNBOUNDED = Integer.MAX_VALUE;

    /** Horizontal reach of the aquifer grid points that can serve a block in the chunk. */
    private static final int AQUIFER_RING = 16;

    /** How far above a structure piece the beardifier can still add density. */
    public static final int BEARD_REACH = 12;

    public enum Mode { ON, OFF, VERIFY }

    private static final Mode MODE = parseMode(TerrainDiffusionConfig.boundedNoiseFill());

    private static final AtomicLong CHUNKS = new AtomicLong();
    private static final AtomicLong CELLS_TOTAL = new AtomicLong();
    private static final AtomicLong CELLS_KEPT = new AtomicLong();
    private static final AtomicLong VIOLATING_CHUNKS = new AtomicLong();

    private NoiseFillBound() {}

    public static Mode mode() {
        return MODE;
    }

    private static Mode parseMode(String value) {
        if (value == null) return Mode.ON;
        switch (value.trim().toLowerCase(java.util.Locale.ROOT)) {
            case "false":
            case "off":
                return Mode.OFF;
            case "verify":
                return Mode.VERIFY;
            default:
                return Mode.ON;
        }
    }

    /**
     * The highest block y that terrain or fluid can occupy in the chunk whose minimum corner is
     * (chunkMinX, chunkMinZ), or {@link #UNBOUNDED} when any needed tile has no terrain (the
     * density function then answers solid everywhere).
     */
    public static int terrainTop(int chunkMinX, int chunkMinZ, int seaLevel) {
        int minX = chunkMinX - AQUIFER_RING;
        int minZ = chunkMinZ - AQUIFER_RING;
        int maxX = chunkMinX + 16 + AQUIFER_RING; // exclusive
        int maxZ = chunkMinZ + 16 + AQUIFER_RING; // exclusive

        int tileSize = TerrainDiffusionConfig.tileSize();
        int tileShift = Integer.numberOfTrailingZeros(tileSize);
        LocalTerrainProvider provider = LocalTerrainProvider.getInstance();

        // convertToMinecraftHeight is non-decreasing in metres, so take the max in metres and
        // convert once.
        int maxMeters = Integer.MIN_VALUE;
        for (int tileZ = minZ >> tileShift; tileZ <= (maxZ - 1) >> tileShift; tileZ++) {
            int startZ = tileZ << tileShift;
            for (int tileX = minX >> tileShift; tileX <= (maxX - 1) >> tileShift; tileX++) {
                int startX = tileX << tileShift;
                // Same tile-aligned window TerrainDiffusionDensityFunction asks for, so this is a
                // recent-region hit, and the same clamping of local coordinates.
                HeightmapData data = provider.fetchHeightmap(startZ, startX, startZ + tileSize, startX + tileSize);
                if (data == null || data.heightmap == null) return UNBOUNDED;
                int x0 = Math.max(minX, startX) - startX;
                int x1 = Math.min(maxX, startX + tileSize) - startX;
                int z0 = Math.max(minZ, startZ) - startZ;
                int z1 = Math.min(maxZ, startZ + tileSize) - startZ;
                for (int z = z0; z < z1; z++) {
                    short[] row = data.heightmap[Math.max(0, Math.min(data.height - 1, z))];
                    for (int x = x0; x < x1; x++) {
                        short meters = row[Math.max(0, Math.min(data.width - 1, x))];
                        if (meters > maxMeters) maxMeters = meters;
                    }
                }
            }
        }
        if (maxMeters == Integer.MIN_VALUE) return UNBOUNDED;
        int surface = HeightConverter.convertToMinecraftHeight((short) maxMeters);
        // Solid blocks are y < surface; sea water is y < seaLevel.
        return Math.max(surface - 1, seaLevel - 1);
    }

    /**
     * The cell count that covers block y {@code topY}, never more than {@code cellCountY}.
     */
    public static int boundedCellCount(int topY, int minCellY, int cellHeight, int cellCountY) {
        if (topY == UNBOUNDED) return cellCountY;
        long minBlockY = (long) minCellY * cellHeight;
        long cells = Math.floorDiv(topY - minBlockY, (long) cellHeight) + 1;
        if (cells >= cellCountY) return cellCountY;
        return (int) Math.max(0, cells);
    }

    /** Records one chunk's fill for the periodic summary (verify mode only). */
    public static void record(int cellCountY, int keptCells, int violations, int chunkX, int chunkZ, int topY) {
        long n = CHUNKS.incrementAndGet();
        CELLS_TOTAL.addAndGet(cellCountY);
        CELLS_KEPT.addAndGet(keptCells);
        if (violations > 0) {
            long v = VIOLATING_CHUNKS.incrementAndGet();
            if (v <= 20) {
                LOG.warn("Bounded noise fill would have dropped {} non-air blocks in chunk [{}, {}] above y={}",
                        violations, chunkX, chunkZ, topY);
            }
        }
        if ((n & 1023) == 0) {
            long total = CELLS_TOTAL.get();
            LOG.info("Bounded noise fill: {} chunks, {}% of cells filled, {} chunks with blocks above the bound",
                    n, total == 0 ? 100 : Math.round(1000.0 * CELLS_KEPT.get() / total) / 10.0,
                    VIOLATING_CHUNKS.get());
        }
    }
}
