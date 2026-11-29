package com.github.xandergos.terraindiffusionmc.world;

import com.github.xandergos.terraindiffusionmc.api.TerrainDiffusionApi;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Cave biomes other mods add below the surface ({@link TerrainDiffusionApi#registerCaveBiome}). The biome source asks
 * these before the pack's own table: each claims coarse patches covering {@code share} of the underground where the
 * column's climate (temperature at its surface height, and precipitation) is in range and the block is deep enough.
 * Where several patches overlap, the one deepest inside its own patch wins, so neighbouring cave biomes tile instead of
 * one swallowing the others.
 */
public final class RegisteredCaveBiomes {
    private RegisteredCaveBiomes() {}

    static final List<TerrainDiffusionApi.CaveBiome> ALL = new CopyOnWriteArrayList<>();

    /** valueNoise thresholds for shares 0.00, 0.05, ..., 1.00, measured once over many samples. */
    private static volatile float[] quantiles;

    public static boolean register(TerrainDiffusionApi.CaveBiome biome) {
        for (TerrainDiffusionApi.CaveBiome b : ALL) if (b.biome().equals(biome.biome())) return false;
        ALL.add(biome);
        return true;
    }

    /** {@link TerrainDiffusionApi#caveBiomePatchMargin}: the biome source's patch margin for one registered biome. */
    public static float patchMargin(net.minecraft.resources.ResourceLocation biome, int blockX, int blockZ) {
        for (TerrainDiffusionApi.CaveBiome b : ALL) {
            if (!b.biome().equals(biome)) continue;
            return TerrainDiffusionBiomeSource.cavePatchNoise(b, blockX, blockZ) - threshold(b.share());
        }
        return Float.NaN;
    }

    /** The patch-noise threshold above which a fraction {@code share} of the plane lies. */
    static float threshold(float share) {
        float[] q = quantiles;
        if (q == null) q = quantiles = measure();
        float s = Math.max(0f, Math.min(1f, share)) * 20f;
        int i = Math.min(19, (int) s);
        return q[i] + (q[i + 1] - q[i]) * (s - i);
    }

    private static float[] measure() {
        int n = 200_000;
        float[] v = new float[n];
        for (int i = 0; i < n; i++) v[i] = TerrainDiffusionBiomeSource.valueNoiseForCalibration(i * 0.731f, i * 0.377f % 997f);
        java.util.Arrays.sort(v);
        float[] q = new float[21];
        for (int k = 0; k <= 20; k++) {
            // share k/20 lies above q[k]: the (1 - k/20) quantile
            int idx = (int) Math.min(n - 1, Math.max(0, Math.round((1 - k / 20f) * (n - 1))));
            q[k] = v[idx];
        }
        q[0] = v[n - 1];   // share 0: above the largest sample, i.e. nowhere
        return q;
    }
}
