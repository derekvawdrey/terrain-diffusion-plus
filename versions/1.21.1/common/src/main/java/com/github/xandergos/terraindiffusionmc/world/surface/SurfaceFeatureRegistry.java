package com.github.xandergos.terraindiffusionmc.world.surface;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;

/**
 * Surface and underground feature placers, in placement order. Built-in surface placers live in
 * {@link #PLACERS} -- add a new one there once it's ready (see {@link SurfaceFeaturePlacer} for the
 * contract and {@link BoulderFeaturePlacer}/{@link HoodooClusterFeaturePlacer}/{@link
 * ArchFeaturePlacer} for the three template shapes to copy). Other mods add theirs through
 * {@code TerrainDiffusionApi}; they run after the built-ins, in registration order.
 *
 * <p>Registration closes the first time the decorator asks for the active lists (the first chunk
 * decorated), so every chunk of every world sees the same placers. Later registrations are logged
 * and ignored.</p>
 */
public final class SurfaceFeatureRegistry {
    private SurfaceFeatureRegistry() {}

    private static final Logger LOG = LoggerFactory.getLogger("terrain-diffusion-mc");

    /** Built-in surface placers. */
    public static final List<SurfaceFeaturePlacer> PLACERS = List.of(
            new BoulderFeaturePlacer(),
            new HoodooClusterFeaturePlacer(),
            new ArchFeaturePlacer(),
            new GiantArchFeaturePlacer(),
            new NaturalBridgeFeaturePlacer(),
            new MushroomRockFeaturePlacer(),
            new BalancedRockFeaturePlacer(),
            new SeaStackFeaturePlacer(),
            new SeaArchFeaturePlacer(),
            new MesasFeaturePlacer(),
            new PetrifiedDuneFeaturePlacer(),
            new OasisSinkholeFeaturePlacer(),
            new SandDuneCrestFeaturePlacer(),
            new NeedlePeakFeaturePlacer(),
            new FrozenWaterfallFeaturePlacer(),
            new TalusScreeFeaturePlacer(),
            new CorniceFeaturePlacer(),
            new GlacialErraticFeaturePlacer(),
            new BlowholeFeaturePlacer(),
            new TidePoolFeaturePlacer(),
            new ReefSpiresFeaturePlacer(),
            new DriftwoodFeaturePlacer(),
            new FallenLogFeaturePlacer(),
            new RootArchFeaturePlacer(),
            new GrandfatherTreeFeaturePlacer(),
            new MossBoulderFeaturePlacer(),
            new IceSpikeFeaturePlacer(),
            new PressureRidgeFeaturePlacer(),
            new BeachedIcebergFeaturePlacer(),
            new BasaltColumnFeaturePlacer(),
            new FumaroleFeaturePlacer(),
            new LavaTubeSkylightFeaturePlacer()
    );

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
