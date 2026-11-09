package com.github.xandergos.terraindiffusionmc.world.surface;

import java.util.List;

/**
 * Active surface-feature placers, in placement order: none. Terrain Diffusion ships no surface features of
 * its own; see {@link SurfaceFeaturePlacer} for the contract the decorator runs.
 */
public final class SurfaceFeatureRegistry {
    private SurfaceFeatureRegistry() {}

    public static final List<SurfaceFeaturePlacer> PLACERS = List.of();
}
