package com.github.xandergos.terraindiffusionmc.world.surface;

import com.github.xandergos.terraindiffusionmc.pipeline.LocalTerrainProvider.HeightmapData;
import com.github.xandergos.terraindiffusionmc.worldgen.surface.SiteGrid;
import net.minecraft.world.level.chunk.ChunkAccess;

/**
 * One kind of underground structure -- a crystal cavern, a cathedral hall, an underground lake.
 * Runs in the same decoration pass as {@link SurfaceFeaturePlacer}s (after carving, after the
 * surface placers) and follows the same contract: {@link #place} is a pure function of the site,
 * the raster and the seed, it may be called once for every chunk a site's footprint reaches, and
 * every write goes through {@code chunk} clipped to its own 0..15 columns (use the
 * {@link SurfaceStamp} helpers).
 *
 * <p>Geometry must be decided from the site seed and the raster, never from blocks in other
 * chunks: a placer cannot see its neighbours' blocks, so "grow into whatever cave is there" is only
 * safe per block (e.g. turn a solid block that borders cave air into crystal). A placer that wants
 * a chamber carves its own, deterministically. {@code caves} describes this chunk only; blocks
 * outside it read as solid.</p>
 *
 * <p>Registered by other mods through {@code TerrainDiffusionApi.registerUndergroundPlacer}.</p>
 */
public interface UndergroundFeaturePlacer {
    /** Stable identifier, e.g. {@code "td_natural_wonders:crystal_cavern"}. */
    String id();

    /** Site grid cell size in blocks (average spacing between candidate sites). */
    int cellSizeBlocks();

    /** Furthest any block of a site's structure can be from the site, horizontally, in blocks. */
    int maxReachBlocks();

    /** Per-placer salt so placers don't share a site grid. */
    long salt();

    /**
     * Consider placing at {@code site}. {@code data} is the shared raster window (index with
     * {@code row = worldZ - dataOriginZ}, {@code col = worldX - dataOriginX}); {@code caves} is
     * the lazily built scan of this chunk's open underground volume.
     */
    void place(ChunkAccess chunk, CaveScan caves, HeightmapData data, int dataOriginX, int dataOriginZ,
               SiteGrid.Site site, long worldSeed);
}
