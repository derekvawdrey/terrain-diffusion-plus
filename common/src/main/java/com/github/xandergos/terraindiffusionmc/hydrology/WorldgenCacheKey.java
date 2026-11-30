package com.github.xandergos.terraindiffusionmc.hydrology;

import com.github.xandergos.terraindiffusionmc.biome.TerrainBiomeRegistry;
import com.github.xandergos.terraindiffusionmc.biome.TerrainBiomeSettlement;
import com.github.xandergos.terraindiffusionmc.config.TerrainDiffusionConfig;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * A short hash of everything a cached hydrology or coarse-drainage tile depends on besides its seed, scale and
 * algorithm version: the climate settings that shape temperature with height, and the biome catalog actually taking
 * part in generation (every active entry with its rules, serialised) (which depends on the optional mods installed and on a config catalog override). The disk caches
 * put it in their paths, so changing any of these can no longer hand a world tiles computed under other settings --
 * adding Biomes O' Plenty to a world on a seed that was cached without it used to keep its biomes out, and A/B runs of
 * climate settings sharing one cache compared a tile with itself.
 *
 * <p>Computed once, on first use (at world generation, after the loader has resolved the mod list).</p>
 */
public final class WorldgenCacheKey {
    private WorldgenCacheKey() {}

    private static volatile String key;

    public static String get() {
        String k = key;
        if (k != null) return k;
        synchronized (WorldgenCacheKey.class) {
            if (key == null) key = compute();
            return key;
        }
    }

    private static String compute() {
        StringBuilder sb = new StringBuilder();
        sb.append("lapse=").append(TerrainDiffusionConfig.steepestLapseCPerKm())
          .append(";warm=").append(TerrainDiffusionConfig.warmMountainsEnabled())
          .append(";warmLapse=").append(TerrainDiffusionConfig.warmMountainLapseCPerKm())
          .append(";orographic=").append(TerrainDiffusionConfig.orographicRainEnabled()).append(";biomes=");
        // The whole active catalog, rules included (a rule change moves biomes as surely as a new biome does).
        List<String> entries = new ArrayList<>();
        com.google.gson.Gson gson = new com.google.gson.Gson();
        for (TerrainBiomeSettlement s : TerrainBiomeRegistry.instance().all()) entries.add(gson.toJson(s));
        Collections.sort(entries);
        sb.append(String.join("\n", entries));
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(sb.toString().getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder("cfg-");
            for (int i = 0; i < 6; i++) hex.append(String.format("%02x", d[i]));
            return hex.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            return "cfg-" + Integer.toHexString(sb.toString().hashCode());
        }
    }
}
