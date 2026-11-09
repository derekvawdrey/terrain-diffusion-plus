package com.github.xandergos.terraindiffusionmc.world.surface;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Open underground volume of one chunk: which cells below the surface are air (cave air included)
 * or fluid. Built lazily by {@link SurfaceFeatureDecorator} only when an
 * {@link UndergroundFeaturePlacer} site overlaps the chunk. Sections whose palette holds no air and
 * no fluid are skipped without reading a block, so the scan costs little in solid rock.
 *
 * <p>"Underground" means strictly below the column's {@code WORLD_SURFACE_WG} height minus
 * {@link #SURFACE_MARGIN}; open sky, lakes and the sea are never reported. Cells outside this chunk
 * read as solid.</p>
 */
public final class CaveScan {
    /** Cells this close below the surface are not counted as underground. */
    public static final int SURFACE_MARGIN = 4;

    private static final byte SOLID = 0, AIR = 1, FLUID = 2;

    private final int minY;
    private final int height;
    private final int chunkMinX;
    private final int chunkMinZ;
    private final byte[] cells; // [(y - minY) * 256 + lz * 16 + lx]
    private final int[] surfaceY = new int[256];
    private int openCount;

    private CaveScan(ChunkAccess chunk) {
        this.minY = chunk.getMinBuildHeight();
        this.height = chunk.getHeight();
        this.chunkMinX = chunk.getPos().getMinBlockX();
        this.chunkMinZ = chunk.getPos().getMinBlockZ();
        this.cells = new byte[height * 256];
        for (int lz = 0; lz < 16; lz++) {
            for (int lx = 0; lx < 16; lx++) {
                surfaceY[lz * 16 + lx] = chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, lx, lz);
            }
        }
        LevelChunkSection[] sections = chunk.getSections();
        for (int s = 0; s < sections.length; s++) {
            LevelChunkSection section = sections[s];
            if (section == null || section.hasOnlyAir()) continue; // all-air sections are open sky
            if (!section.maybeHas(st -> st.isAir() || !st.getFluidState().isEmpty())) continue;
            int sectionMinY = minY + s * 16;
            for (int ly = 0; ly < 16; ly++) {
                int y = sectionMinY + ly;
                for (int lz = 0; lz < 16; lz++) {
                    for (int lx = 0; lx < 16; lx++) {
                        if (y >= surfaceY[lz * 16 + lx] - SURFACE_MARGIN) continue;
                        BlockState st = section.getBlockState(lx, ly, lz);
                        byte kind = st.isAir() ? AIR : (!st.getFluidState().isEmpty() ? FLUID : SOLID);
                        if (kind != SOLID) {
                            cells[(y - minY) * 256 + lz * 16 + lx] = kind;
                            openCount++;
                        }
                    }
                }
            }
        }
    }

    /** Scans {@code chunk}. Prefer {@link SurfaceFeatureDecorator}'s lazily built instance. */
    public static CaveScan of(ChunkAccess chunk) {
        return new CaveScan(chunk);
    }

    private byte kind(int worldX, int y, int worldZ) {
        int lx = worldX - chunkMinX, lz = worldZ - chunkMinZ;
        if (lx < 0 || lx > 15 || lz < 0 || lz > 15 || y < minY || y >= minY + height) return SOLID;
        return cells[(y - minY) * 256 + lz * 16 + lx];
    }

    /** Underground air (cave air included) at a world position; false outside this chunk. */
    public boolean isCaveAir(int worldX, int y, int worldZ) {
        return kind(worldX, y, worldZ) == AIR;
    }

    /** Underground fluid (water, lava) at a world position; false outside this chunk. */
    public boolean isCaveFluid(int worldX, int y, int worldZ) {
        return kind(worldX, y, worldZ) == FLUID;
    }

    /** Underground air or fluid at a world position. */
    public boolean isOpen(int worldX, int y, int worldZ) {
        return kind(worldX, y, worldZ) != SOLID;
    }

    /** True if any of the six neighbours of a (solid) block is underground air. */
    public boolean bordersCaveAir(int worldX, int y, int worldZ) {
        return isCaveAir(worldX + 1, y, worldZ) || isCaveAir(worldX - 1, y, worldZ)
                || isCaveAir(worldX, y + 1, worldZ) || isCaveAir(worldX, y - 1, worldZ)
                || isCaveAir(worldX, y, worldZ + 1) || isCaveAir(worldX, y, worldZ - 1);
    }

    /** {@code WORLD_SURFACE_WG} height (first free Y) of a column of this chunk. */
    public int surfaceY(int localX, int localZ) {
        return surfaceY[localZ * 16 + localX];
    }

    /** Number of open underground cells in the chunk. */
    public int openCount() {
        return openCount;
    }

    public int minY() {
        return minY;
    }

    public int maxYExclusive() {
        return minY + height;
    }
}
