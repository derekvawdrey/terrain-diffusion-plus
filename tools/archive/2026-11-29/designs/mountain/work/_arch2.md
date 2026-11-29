## 5. Architecture

### 5.1 Decision: no general "register surface biome" API. A third bundled, mod-gated catalog overlay in TD.

TD already has the right mechanism: `TerrainBiomeRegistry.OVERLAY_RESOURCE_PATHS` appends `biome_catalog_BoP.json`
unconditionally and each entry's `requiredMods` decides whether it is active. Add `biome_catalog_Highlands.json`
the same way, entries gated on the companion mod.

Why not `registerSurfaceBiome(...)` now:
- Catalog indices are persisted in cached tiles and must be stable; an API has to hand out indices
  deterministically across launches and mod sets. A bundled file fixes them (140-159 reserved; 125-138 were
  Sengoku's and stay unused).
- `BiomeClassifier` builds static tables from the registry at class load (`BIOME_INDEX_BOUND`, `HARD_BOUNDARY`,
  `BLENDABLE_LAND`, the compiled `ENGINE`), and `TerrainBiomeRegistry` is a singleton built in its constructor. A
  runtime API needs a freeze point and lazy tables; NeoForge cannot query the mod list in a constructor
  (`PlatformMods` is lazy for that reason).
- Zonation is a whole: new biomes must be weighted against their neighbours in the same niche, and biome-lab
  (`tools/biome-lab`) validates the catalog as one file set. Rules written in another repo would not be seen by it.
- `WorldgenCacheKey` hashes `TerrainBiomeRegistry.all()`, the active entries, so installing or removing the
  companion mod changes the cache directory by itself. Nothing to add.

Cost: tuning a Highlands rule needs a TD release. For development the companion agent does not wait for TD: a merged
catalog dropped at `config/terrain-diffusion-mc/biome_catalog.json` replaces the bundled files (existing behaviour).

If third-party mods ever need it, the later API is
`TerrainDiffusionApi.registerCatalogOverlay(String modId, Supplier<InputStream> catalogJson)` (same JSON schema,
indices from a per-mod block requested with `reserveBiomeIndices(modId, count)`, callable only before the first
world loads). Not part of this plan.

### 5.2 Where each piece lives

| piece | repo / module | files |
|---|---|---|
| Surface-rule fix (windswept_hills grassy) | TD, all three versions | `versions/{1.20.1,1.21.1,1.21.11}/common/src/main/resources/data/terrain-diffusion-mc/worldgen/noise_settings/terrain_diffusion.json` |
| `exposure` field, wind noise, orographic precip | TD common | `pipeline/BiomeClassifier.java` (`classify`, `classifyPixel`, `deriveSample`, `probeCoarsePixel`, new `sampleWind`), `pipeline/WorldPipeline.java` (`computeClimate`: coarse-elevation gradient plane next to the climate channels), `biome/TerrainClimateSample.java`, `biome/TerrainBiomeCondition.java` (`Variable.EXPOSURE`), `biome/BiomeRuleEngine.java` (`Scratch.setClimate`), `biome/BiomeRuleValidator.java`, `biome/BiomeCandidateFilterCalculator.java`, `explorer/ExplorerServer.java` + `BiomeSpawnOverlay` (pass exposure to the probe), `hydrology/HydrologyProvider.java` (`ALGORITHM_VERSION` 22 -> 23) |
| Catalog edits (vanilla + BoP) | TD | `tools/biome-lab/analysis/mountain_zonation.py` (extend, do not rewrite), regenerated `biome_catalog.json` and `biome_catalog_BoP.json` in all three `versions/<mc>/common/src/main/resources/`; biome-lab's Python port of `deriveSample` under `tools/biome-lab/biomelab/` |
| Highlands overlay | TD | new `biome_catalog_Highlands.json` (same three dirs), `biome/TerrainBiomeRegistry.java` (`OVERLAY_RESOURCE_PATHS`), `platform/PlatformMods.java` (see 5.5) |
| API 3 | TD 1.21.1 | `versions/1.21.1/common/src/main/java/.../api/TerrainDiffusionApi.java` |
| The 8 biomes, their features, dressing, fog | companion, **new module `highlands`** (mod id `td_highlands`, Fabric id `td-highlands`; needs core only) | `highlands/{common,fabric,neoforge}`, `highlands/tools/gen_highland_biomes.py`, `settings.gradle` (add to the module list and to `pack`), `docs/agents/highlands.md` |
| Hanging gardens, tarn variant, frozen falls, ice-cave mouths, crevasse retarget | companion `natural` | `natural/common/.../feature/` (`CirqueLakeFeature`, `GlacierCrevassesFeature`, `WaterfallFeature`, two new classes), `docs/agents/natural.md` |
| Beanstalk + palace + loot tables | companion `structures` | `structures/common/.../`, `data/td_structures/loot_table/chests/beanstalk_*` |
| Fall-damage trinkets | companion `equips` | `equips/common/.../data/` (new uniques), `equips/tools/gen_equips.py`, `loot/LootPlan` |

Why a new module rather than `natural`: the precedent is one mod per concern with one agent and one worktree each
(caves holds the cave biomes); `natural.md` is already 960 lines; and a server can then take biomes without wonders
or the reverse (the no-gods server already mixes modules).

### 5.3 TD API 3 (small, read-only)

```java
public static final int API_VERSION = 3;   // 3: prevailingWind, exposureAt

/** Unit vector (x, z) of the prevailing wind at a block: pure noise, no inference, safe on any thread. */
public static Wind prevailingWind(int blockX, int blockZ);
public record Wind(float x, float z) {}

/** Windward (+1) .. lee (-1) exposure of the range-scale terrain at a block, 0 in lowlands; NaN when the
 *  coarse map is unavailable. Uses the same cached coarse blocks as climateAt (coarse term only). */
public static float exposureAt(int blockX, int blockZ);
```

Used by krummholz (lean), hanging gardens and beanstalk siting. Callers guard with `LinkageError` like
`registerCaveBiome` callers do. `exposureAt` goes through `getPipelineCoarse` like `climateAt`; the caves agent saw a
CUDA illegal-memory access when `climateAt` was called during level preparation, so document "not before the server
has ticked" and prefer biome keys from the raster for gating.

### 5.4 Cloud-forest fog (client)

Biome JSON can set fog colour but not distance. `highlands` adds a client-only fog hook: Fabric: mixin at the tail
of `FogRenderer.setupFog`; NeoForge: `ViewportEvent.RenderFog`. Fog end is pulled in to ~72 blocks (start ~8)
scaled by a smoothed 0..1 "cloud" factor: share of cloud_forest among biome samples around the camera, eased over
~3 s, zero above the canopy band + 24 blocks so the view opens when you climb out. Server-side nothing; without the
client part the biome still has pale fog colour and mist particles. With Distant Horizons loaded, cap the pull-in at
~160 blocks (DH draws its own far fog; a hard near wall in front of LODs looks wrong); check in WP8.
Method and event names above are from memory of 1.21.1 and need checking against the mappings.

### 5.5 Degradation and loaders

- **No Highlands mod**: the overlay's entries are dropped by `requiredMods`; the WP1-WP3 catalog (vanilla / BoP) fills every niche by itself.
- **No BoP**: unchanged mechanism; every niche keeps a vanilla candidate (the existing catalog already guarantees it; WP1 adds vanilla alternatives too). Highlands biomes do not depend on
  BoP.
- **Mod id**: `PlatformMods.isLoaded` compares exact ids, and the companion's Fabric and NeoForge ids differ by
  `-` / `_`. Either list both in `requiredMods` with any-of semantics, or (simpler, proposed) normalise `-` to `_`
  on both sides in `PlatformMods.isLoaded`. Gate on `td_highlands`.
- **Versions**: the catalog files are per `versions/<mc>` directory; generate all three. The companion exists only
  for 1.21.1, so the overlay is inert on 1.20.1 and 1.21.11.
- **Loaders**: biome JSON is loader-neutral. The feature types (`surface_dressing`, larch, krummholz, shrub mound,
  cloud tree, juniper, boulder) are registered per loader exactly as the caves mod registers `cave_dressing`.

### 5.6 Cache keys and existing worlds

- Any catalog change moves `WorldgenCacheKey` to a new `cfg-xxxxxxxxxxxx` directory: all hydrology and coarse tiles
  are recomputed once (derived data). The exposure change also needs `HydrologyProvider.ALGORITHM_VERSION` 22 -> 23
  because the classifier output is stored in hydrology tiles and the key does not see code changes.
- Terrain, rivers and lakes do not move: hydrology keeps the model's precip, and the classifier only labels.
  Acceptance check: elevation and water checksums of a probe tile identical before and after.
- In an existing world, already generated chunks keep their biomes and new chunks get the new zonation: a visible
  biome seam at the generated frontier on mountains. The 20k server is due a wipe (jar staged); land WP0-WP3 before
  it, or accept the seam.

---------------------------------------------------------------------------------------------------------------------

