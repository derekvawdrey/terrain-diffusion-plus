package com.github.xandergos.terraindiffusionmc.world.surface;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;

/**
 * Surface and underground feature placers, in placement order. Terrain Diffusion ships none of its
 * own ({@link #PLACERS} is empty): surface features live in companion mods such as Natural Wonders,
 * which register them through {@code TerrainDiffusionApi} (see {@link SurfaceFeaturePlacer} for the
 * contract); they run in registration order.
 *
 * <p>Registration closes the first time the decorator asks for the active lists (the first chunk
 * decorated), so every chunk of every world sees the same placers. Later registrations are logged
 * and ignored.</p>
 */
public final class SurfaceFeatureRegistry {
    private SurfaceFeatureRegistry() {}

    private static final Logger LOG = LoggerFactory.getLogger("terrain-diffusion-mc");

    /** Built-in surface placers: none. Kept so a placer could be built in again without API changes. */
    public static final List<SurfaceFeaturePlacer> PLACERS = List.of();

    private static final List<SurfaceFeaturePlacer> EXTRA_SURFACE = new ArrayList<>();
    private static final List<UndergroundFeaturePlacer> EXTRA_UNDERGROUND = new ArrayList<>();
    private static volatile List<SurfaceFeaturePlacer> activeSurface;
    private static volatile List<UndergroundFeaturePlacer> activeUnderground;

    /** Adds a surface placer after the built-ins. Returns false once registration has closed. */
    public static synchronized boolean registerSurface(SurfaceFeaturePlacer placer) {
        if (activeSurface != null) {
            LOG.warn("Surface feature placer {} registered after worldgen started; ignored", placer.id());
            return false;
        }
        EXTRA_SURFACE.add(placer);
        return true;
    }

    /** Adds an underground placer. Returns false once registration has closed. */
    public static synchronized boolean registerUnderground(UndergroundFeaturePlacer placer) {
        if (activeSurface != null) {
            LOG.warn("Underground feature placer {} registered after worldgen started; ignored", placer.id());
            return false;
        }
        EXTRA_UNDERGROUND.add(placer);
        return true;
    }

    /** Built-in plus registered surface placers; the first call closes registration. */
    public static List<SurfaceFeaturePlacer> activeSurface() {
        List<SurfaceFeaturePlacer> list = activeSurface;
        if (list == null) list = freeze();
        return list;
    }

    /** Registered underground placers (TD has no built-ins); the first call closes registration. */
    public static List<UndergroundFeaturePlacer> activeUnderground() {
        List<UndergroundFeaturePlacer> list = activeUnderground;
        if (list == null) {
            freeze();
            list = activeUnderground;
        }
        return list;
    }

    private static synchronized List<SurfaceFeaturePlacer> freeze() {
        if (activeSurface == null) {
            List<SurfaceFeaturePlacer> all = new ArrayList<>(PLACERS);
            all.addAll(EXTRA_SURFACE);
            activeUnderground = List.copyOf(EXTRA_UNDERGROUND);
            activeSurface = List.copyOf(all);
            if (!EXTRA_SURFACE.isEmpty() || !EXTRA_UNDERGROUND.isEmpty()) {
                LOG.info("Feature placers from other mods: {} surface, {} underground",
                        EXTRA_SURFACE.size(), EXTRA_UNDERGROUND.size());
            }
        }
        return activeSurface;
    }
}
