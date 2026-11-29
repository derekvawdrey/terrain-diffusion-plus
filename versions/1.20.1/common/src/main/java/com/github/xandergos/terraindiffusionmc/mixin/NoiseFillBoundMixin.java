package com.github.xandergos.terraindiffusionmc.mixin;

import com.github.xandergos.terraindiffusionmc.TerrainDiffusionLifecycle;
import com.github.xandergos.terraindiffusionmc.world.NoiseFillBound;
import com.github.xandergos.terraindiffusionmc.world.TerrainDiffusionBiomeSource;
import net.minecraft.core.Holder;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import net.minecraft.world.level.levelgen.structure.pools.JigsawJunction;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Stops the noise fill at the top of what the chunk can contain; see {@link NoiseFillBound}.
 *
 * <p>Implemented by shrinking {@code doFill}'s {@code cellCountY} argument, which makes its
 * top-down cell loop start lower. The {@code NoiseChunk}, its interpolator slices and the section
 * locks taken by {@code fillFromNoise} are untouched, so this only removes iterations.
 * {@code require = 0}: a mod that rewrites the fill (C2ME and similar) simply wins.</p>
 */
@Mixin(NoiseBasedChunkGenerator.class)
public abstract class NoiseFillBoundMixin {
    @Shadow @Final private Holder<NoiseGeneratorSettings> settings;

    /** Bound computed at HEAD in verify mode, checked at RETURN on the same thread. */
    @Unique
    private static final ThreadLocal<int[]> terrainDiffusion$verifyState = new ThreadLocal<>();

    @ModifyVariable(method = "doFill", at = @At("HEAD"), argsOnly = true, ordinal = 1, require = 0)
    private int terrainDiffusion$boundFillToTerrain(int cellCountY, Blender blender, StructureManager structureManager,
                                                    RandomState random, ChunkAccess chunk, int minCellY) {
        NoiseFillBound.Mode mode = NoiseFillBound.mode();
        if (mode == NoiseFillBound.Mode.OFF || blender != Blender.empty()) return cellCountY;
        ChunkGenerator self = (ChunkGenerator) (Object) this;
        if (!(self.getBiomeSource() instanceof TerrainDiffusionBiomeSource)
                || !settings.is(TerrainDiffusionLifecycle.TERRAIN_DIFFUSION_ID)) {
            return cellCountY;
        }

        ChunkPos pos = chunk.getPos();
        int top = NoiseFillBound.terrainTop(pos.getMinBlockX(), pos.getMinBlockZ(), self.getSeaLevel());
        if (top != NoiseFillBound.UNBOUNDED) {
            int beardTop = terrainDiffusion$beardTop(structureManager, pos);
            if (beardTop != Integer.MIN_VALUE) top = Math.max(top, beardTop + NoiseFillBound.BEARD_REACH);
        }
        int cellHeight = settings.value().noiseSettings().getCellHeight();
        int bounded = NoiseFillBound.boundedCellCount(top, minCellY, cellHeight, cellCountY);
        if (mode == NoiseFillBound.Mode.VERIFY) {
            terrainDiffusion$verifyState.set(new int[]{top, cellCountY, bounded});
            return cellCountY;
        }
        return bounded;
    }

    @Inject(method = "doFill", at = @At("RETURN"), require = 0)
    private void terrainDiffusion$verifyBound(Blender blender, StructureManager structureManager, RandomState random,
                                              ChunkAccess chunk, int minCellY, int cellCountY,
                                              CallbackInfoReturnable<ChunkAccess> cir) {
        int[] state = terrainDiffusion$verifyState.get();
        if (state == null) return;
        terrainDiffusion$verifyState.remove();
        int cellHeight = settings.value().noiseSettings().getCellHeight();
        int firstSkippedY = (minCellY + state[2]) * cellHeight;
        int violations = 0;
        int minSection = chunk.getSectionIndex(Math.max(firstSkippedY, chunk.getMinBuildHeight()));
        for (int s = Math.max(0, minSection); s < chunk.getSectionsCount(); s++) {
            LevelChunkSection section = chunk.getSection(s);
            if (section.hasOnlyAir()) continue;
            int sectionMinY = chunk.getSectionYFromSectionIndex(s) << 4;
            for (int ly = Math.max(0, firstSkippedY - sectionMinY); ly < 16; ly++) {
                for (int lz = 0; lz < 16; lz++) {
                    for (int lx = 0; lx < 16; lx++) {
                        if (!section.getBlockState(lx, ly, lz).isAir()) violations++;
                    }
                }
            }
        }
        ChunkPos pos = chunk.getPos();
        NoiseFillBound.record(state[1], state[2], violations, pos.x, pos.z, state[0]);
    }

    /**
     * The highest y the beardifier measures from, over the same pieces and junctions
     * {@code Beardifier.forStructuresInChunk} collects (a superset of its junctions), or
     * {@link Integer#MIN_VALUE} when no terrain-adapting structure is near.
     */
    @Unique
    private static int terrainDiffusion$beardTop(StructureManager structureManager, ChunkPos pos) {
        int top = Integer.MIN_VALUE;
        for (StructureStart start : structureManager.startsForStructure(
                pos, structure -> structure.terrainAdaptation() != TerrainAdjustment.NONE)) {
            for (StructurePiece piece : start.getPieces()) {
                if (!piece.isCloseToChunk(pos, 12)) continue;
                BoundingBox box = piece.getBoundingBox();
                top = Math.max(top, box.maxY());
                if (piece instanceof PoolElementStructurePiece pool) {
                    top = Math.max(top, box.minY() + pool.getGroundLevelDelta());
                    for (JigsawJunction junction : pool.getJunctions()) {
                        top = Math.max(top, junction.getSourceGroundY());
                    }
                }
            }
        }
        return top;
    }
}
