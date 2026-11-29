# mountain-design (design only, no code changes)

You are the designer. Produce a design and an implementation plan; do NOT modify either repository. Write your
output to `/tmp/claude-1000/-home-derek-IdeaProjects-terrain-diffusion-plus/a3cdd135-64d4-4707-b9fe-27fdc467314d/scratchpad/agents/mountain-design/DESIGN.md`.

## What the user wants (verbatim)
"For height, there is not enough variance of biomes. On a mountain I want beauty, not everything is dead. Perhaps we
need to add new types of biomes, or new biomes to the mod." Ideas:
- Beanstalk biomes (beanstalks that reach into the sky, with small palaces with rare items, perhaps some trinkets,
  rings, or other things that prevent fall damage) RARE
- Cloud forest (upper slopes on the wet side): mossy trees, ferns, hanging vines and low fog. "This would be the
  biggest change in how mountains look."
- Golden larch slopes: conifers in autumn colours with orange and yellow leaves among grey rock; striking from a
  distance with Distant Horizons.
- Rhododendron / azalea slopes: dense flowering bushes in pink, magenta and white, using azalea blocks.
- Krummholz treeline: short, twisted, wind-bent trees where the forest thins out.
- Alpine meadow (above the treeline, below the snow): wildflowers, short grass, scattered boulders. "This is the
  band that's probably missing."
- Tarn basins: small clear lakes in hollows near the peaks, flowers around the edges, maybe a waterfall spilling out.
- Glacier and ice-cave peaks: blue ice, crevasses, frozen waterfalls, so even the tops aren't plain snow.
- Any other applicable Biomes O' Plenty biomes.
- Wet side: cloud forest, waterfalls, moss. Dry side: juniper, sagebrush, red rock, pinyon pines.
- Hanging-garden cliffs: vertical faces with vines, flowers and small falls out of cracks (suits the steep terrain).

## Facts to start from
- Terrain Diffusion (TD) repo `~/IdeaProjects/terrain-diffusion-plus` (branch natural-wonders-api). Biomes are picked
  per column by a rule catalog: `versions/1.21.1/common/src/main/resources/biome_catalog.json` and the BoP overlay
  `biome_catalog_BoP.json` (requiredMods-gated). Rule variables include temperatureC, precipitationMm, moisture,
  elevationM, treeCoverage, snowy, bareSlope, zone (lowland/mountain/bareSlope...), regionNoise, variantNoise.
  A mountain altitudinal-zonation catalog shipped 2026-11-28. Code: `common/src/main/java/.../biome/`
  (BiomeClassifier, TerrainBiomeRegistry, BiomeRuleGenerator), climate in `pipeline/LaplacianUtils.java`
  (lapse rate, warm-mountain belts). Scale 3 = ~10 m per block vertically compressed; peaks reach y ~600-735.
- 2026-11-29 fix (staged): vanilla altitude cooling no longer double-counts, so warm-belt ranges are snow-free;
  measured on a warm range at x 2754 z 11024: 2-5 km = windswept_hills, wasteland_steppe, stony_peaks, cold_desert,
  meadow; summit +2.4 C. That is the "everything is dead" look.
- TD has an API for companion mods (`TerrainDiffusionApi`: registerCaveBiome (API 2), feature placers, climateAt,
  coarseElevationAt). There is no API yet for a companion mod to add SURFACE biomes or catalog rules: decide whether
  to add one (e.g. registerSurfaceBiome / a catalog overlay shipped by a mod) or to put new biomes elsewhere.
- Companion repo `~/IdeaProjects/td-natural-wonders` (`docs/AGENTS.md`, `docs/agents/natural.md`,
  `docs/agents/cave_biomes.md` shows how the caves mod added 7 cave biomes via the TD API with generated data).
  Natural Wonders already has many surface features (`natural/`), equips has trinkets (for beanstalk loot).
- Live server explorer API (read-only, the user is playing, use sparingly): `http://localhost:19801/api/status`,
  `/api/coarse_data.json?ci0..`, `/api/detail_raw?ci=&cj=&detail_size=` (int16 elevation, temperature centi-C, biome
  index, water surface, water mask; see `ExplorerServer.java`). Coarse cell = 768 blocks at scale 3.

## What to deliver in DESIGN.md
1. Diagnosis: why mountains look dead now (which biomes/rules win in which bands; numbers where you can get them).
2. The target altitudinal zonation, wet side vs dry side, and how "side" is determined from data TD already has
   (precipitation/moisture gradients, or a new derived field). Bands: foothill forest -> montane (cloud forest wet /
   pinyon-juniper dry) -> larch / rhododendron / krummholz treeline -> alpine meadow -> scree/tarns -> glacier.
3. Per new biome: name, look (blocks, trees, ground cover, fog/sky/water colours, particles), where it goes (rule
   conditions), whether it is a vanilla/BoP biome, a new biome JSON, or a feature layered on an existing biome
   (hanging gardens, tarns, beanstalks and ice caves are probably features/structures, not biomes).
4. Architecture: where each piece lives (TD catalog vs a companion mod; new TD API if needed with its signature),
   how it degrades without BoP, multi-loader notes, cache-key impact (TD's WorldgenCacheKey hashes the catalog).
5. Beanstalk: rarity, shape, palace, loot (ladder class C3/C4 per `docs/AGENTS.md`), trinkets (fall-damage ring etc.
   in equips), how to make it read from far away.
6. An implementation plan split into agent-sized work packages (each: owner repo/mod, files, steps, how to verify
   with renders/scans, risks), ordered so the biggest visual win (alpine meadow band + cloud forest) lands first.
Keep it concrete and buildable; cite file paths. When done, reply with a ~300-word summary and the DESIGN.md path.
