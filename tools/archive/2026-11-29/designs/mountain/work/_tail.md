---------------------------------------------------------------------------------------------------------------------

## 6. Implementation plan (ordered by variety per effort; see the ranking in section 2)

Verification common to all TD packages: `WorldGenBenchmark <scale> 1 <tileSize> <halo> probe <x> <z>` (biome share
by elevation band + checksums), and the variety table of section 1.1 recomputed from the game engine, not the
Python stand-in. Fixed probe tiles, seed 7388679366529028951, scale 3: A (2688, 11136), B (-8064, 28032),
C (25728, 26496), D (22656, 17280). Better: 4096-block probes over the same four ranges so a whole flank is in
frame. Metrics per probe above 2500 m: biomes >= 1 %, effective biomes, largest share, rock / dead share, plain
snow share (`work/sim2.py` `metrics`). Elevation and water checksums must not change in any package: the classifier
only labels. Companion work follows the render + independent reviewer rule in `docs/AGENTS.md`.

### WP0. Grass on windswept hills (TD; about an hour)
- Files: `versions/{1.20.1,1.21.1,1.21.11}/common/src/main/resources/data/terrain-diffusion-mc/worldgen/noise_settings/terrain_diffusion.json`.
- Steps: 3.1.
- Verify: generate tile A on a test server; top-block histogram of windswept_hills columns from region files:
  >= 60 % grass (today about 0). One isometric render before and after.
- Risk: no cache impact (surface rules run at chunk build). Existing chunks keep their stone.

### WP1. Catalog edits (TD; about a day)
- Files: `tools/biome-lab/analysis/mountain_zonation.py`; regenerated `biome_catalog.json` and
  `biome_catalog_BoP.json` in all three `versions/<mc>/common/src/main/resources/`.
- Steps: add the tables of 3.2 to the generator; regenerate; lab run (`check_soundness.py`, `verify_all.sh`):
  0 dead conditions, 0 never-spawn, no zone fallbacks (`BiomeClassifier.describeRuleFallbacks`); tune slot
  thresholds until no slot holds more than about 20 % of its niche.
- Verify (targets from the simulation): tile A rock / dead share <= 25 % (measured 96 %) and >= 10 biomes above
  1 % (measured 8); tile B >= 11 biomes (measured 8) and plain snow <= 50 % (measured 60 %); tiles C and D not
  less varied than measured. Explorer screenshots of the four ranges before and after.
- Risks: a catalog change moves `WorldgenCacheKey` to a new directory (tiles recomputed once) and leaves a biome
  seam at the generated frontier of existing worlds; land it before the planned server wipe. Badlands and
  sunflower plains at 3-5 km are unusual; the reviewer should look at them in game, not on the map.

### WP2. Vegetated steeps (TD; half a day)
- Files: `common/src/main/java/.../pipeline/BiomeClassifier.java` (`deriveSample`), the biome-lab Python port,
  `hydrology/HydrologyProvider.java` (`ALGORITHM_VERSION` 22 -> 23).
- Steps: 3.3.
- Verify: tile D bare-rock share (stony_peaks + crag + gravelly) <= 30 % (measured 51 %); checksums unchanged;
  a render of a steep face: trees on a 45-60 degree slope must not look wrong (if they do, limit the change to
  shrub and open biomes).
- Risk: lowland cliffs change too (the rule is not mountain-only); check coastal cliff and canyon probes.

### WP3. Exposure, orographic rain, side biomes (TD; 3-5 days)
- Files: `pipeline/BiomeClassifier.java` (`classify`, `classifyPixel`, `deriveSample`, `probeCoarsePixel`, new
  `sampleWind`, `landformAndRawSlope` returning gradient components), `pipeline/WorldPipeline.java`
  (`computeClimate`: the smoothed coarse-elevation gradient as two extra planes next to the climate channels; do
  not fetch coarse data inside the classify loop), `biome/TerrainClimateSample.java`,
  `biome/TerrainBiomeCondition.java` (`Variable.EXPOSURE`), `biome/BiomeRuleEngine.java` (`Scratch.setClimate`),
  `biome/BiomeRuleValidator.java`, `biome/BiomeCandidateFilterCalculator.java`, `explorer/ExplorerServer.java` and
  the spawn overlay (same exposure, or the map disagrees with the world), `config/TerrainDiffusionConfig.java`
  (`climate.orographic.enabled`), `hydrology/WorldgenCacheKey.java`, biome-lab port, `mountain_zonation.py`
  (the 3.4 table), `api/TerrainDiffusionApi.java` (5.3, optional here).
- Verify: the four probes: pooled biomes >= 26 and effective >= 25 (simulated 26 / 26.5), tile A >= 14 biomes;
  an explorer map of one whole range showing a windward / lee split along the crest; lowland probes bit-identical
  (exposure is 0 below 800 m); checksums unchanged; generation time per tile within 2 %.
- Risks: see 3.4 (forest cover changes on all ranges; constants from one seed). Seam safety: the coarse term comes
  from the global coarse map and the local term from the padded tile like slope does, so tile borders should
  agree; test two adjacent tiles.

### WP4. Decision point
Regenerate a test world, fly the four ranges, recompute the table. Decide with the user which of section 4's new
biomes are still wanted. Everything below is optional.

### WP5. Companion module `highlands` + overlay + first new biomes (1-2 weeks)
- TD: `biome_catalog_Highlands.json` (indices 140-159 reserved), `OVERLAY_RESOURCE_PATHS`, id normalisation in
  `PlatformMods.isLoaded`, API 3 (5.1-5.3, 5.5). Verify: 65 vanilla / 124 +BoP / 124 + n with the mod; without the
  mod the WP3 probes are bit-identical.
- Companion: `settings.gradle`, `highlands/{common,fabric,neoforge}` (copy the caves layout),
  `highlands/tools/gen_highland_biomes.py`, the `surface_dressing` feature, then one biome at a time to SHIP, in
  this order: **glacier** (the only remaining lever for range B's snow), **golden_larch_slopes** (largest simulated
  share, 6-19 % on cool ranges, and a colour nothing else has), **krummholz** (11 % on range D). Until the overlay
  ships, test with a merged catalog in the dev server's `config/terrain-diffusion-mc/biome_catalog.json`.
- Verify per biome: 3 rendered sites + independent review; block scans (glacier: exposed ice >= 15 % of surface
  blocks, crevasses never open into caves; larch: gold reads from 1000+ blocks with Distant Horizons; krummholz:
  mean tree height <= 4, one lean direction per site); `caves/tools/surface_biomes.py` band table; probe table
  shows the biome above 1 % where it applies.
- Risks: floating vines and leaves at chunk borders; DH may not tint oak leaves by biome (test before building
  larch on it); dressing must skip `BuiltRock` and wonders' zones.

### WP6. Remaining new biomes (2-3 weeks; lowest variety per effort with BoP installed)
cloud_forest (+ client fog, 5.4), rhododendron_slopes, pinyon_juniper, alpine_meadow, alpine_steppe; same cycle as
WP5. On a vanilla-only install these matter more (section 2, rows 5v and 7v).

### WP7. Mountain features (companion `natural`; scenery, not biome variety)
Hanging gardens, meadow tarns (variant of the shipped `CirqueLakeFeature`), frozen waterfalls, glacier crevasse
retarget, ice-cave mouths: 4.3. Standard survey / render / review cycle.

### Decisions wanted from the user
1. Stop after WP0-WP3 and look, or commit to new biomes now (WP5).
2. Orographic rain changes forest cover on all high ranges (3.4): accept behind a config key, or keep `exposure`
   as a rule variable only (smaller gain: side biomes appear, but dry ranges stay dry on both sides).
3. Snow caps on warm ranges above 5400 m (3.4).
4. If new biomes: a new `highlands` module (proposed) or inside Natural Wonders.

---------------------------------------------------------------------------------------------------------------------

## 7. Beanstalk (short note; out of the narrowed scope)

Kept as an idea, not planned here. If wanted later: a rare structure (about 5 per 20k x 20k world: site cell 6144
blocks), not a biome; a 180-240 block climbable stalk on gentle ground in a mountain valley, a cloud island with a
small quartz palace on top, breeze spawners, loot on the existing ladder (pots C1, side rooms C3, sealed vault C4
with one relic). The relic would be a fall-damage trinket in equips, which already has the pieces (`FEATHERFALL`
affix on `generic.safe_fall_distance`, the Wings sigil): a ring with `generic.fall_damage_multiplier` -100 %, or a
feather charm with safe fall +6. Owners: `structures` (site, loot tables) and `equips` (trinkets). The stalk must
stay inside the +/-128-block plan window (island radius <= 44). Bright solid blocks (moss, green terracotta, white
wool) so Distant Horizons shows it from far away.
