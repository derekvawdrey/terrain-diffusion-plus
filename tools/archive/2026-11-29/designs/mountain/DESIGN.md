# Varied mountains: more biomes in the large mountain areas

Design only; nothing in either repository was changed. Date 2026-11-29.
TD = `~/IdeaProjects/terrain-diffusion-plus` (branch natural-wonders-api). Companion = `~/IdeaProjects/td-natural-wonders`.
Scripts and raw data: `scratchpad/agents/mountain-design/work/` (`bands.py`, `sim2.py`, `variety.json`, `cand.py`,
four tiles `belt.bin` `wet.bin` `t3.bin` `t4.bin`, `coarse.json`).

**Scope** (user, narrowed mid-task): "I would honestly just like more varied biomes in the large mountain areas."
So the deliverable is variety: many different, good-looking biomes on a big range instead of a few dead ones
repeating. Existing vanilla and Biomes O' Plenty (BoP) biomes first; new biomes only where a real gap is left. The
earlier ideas (cloud forest, golden larch, krummholz, alpine meadow, tarns, glaciers, hanging gardens) are options
(section 4), not a checklist. The beanstalk is a short note (section 7).

**Bottom line**
- Most of the gain needs no new biome and no companion-mod work. Three TD-only packages (surface fix, catalog
  edits, a wet/dry "exposure" field) take the four sampled ranges, in simulation, from 20 to 26 biomes above 1 %
  share, from 18.5 to 26.5 effective biomes, and from 37 % to 8 % rock / gravel / dead-grass cover.
- New biomes add less per unit of work while BoP is installed (it is, on the server): all eight add about 4 more
  biomes and 5 effective on top. They matter more on a vanilla-only install.
- A from-scratch rewrite of the mountain rules is the wrong move: my first full niche table scored *lower* than
  today (10-14 effective vs 20 measured). The 2026-11-28 zonation already spreads biomes well where the climate is
  moderate; it fails in three specific niches (dry open ground, frozen open ground, steep ground). Fix those.

What is measured and what is not: section 1 is measured on the live server (seed 7388679366529028951, scale 3) or
read from code. Section 2's "after" rows are a Python simulation of the catalog on four 1 km tiles, with statistical
stand-ins for TD's noise fields; treat them as estimates of direction and rough size. The catalog edits are a
sketch that has not been through biome-lab, and nothing was built or run in the game.

---------------------------------------------------------------------------------------------------------------------

## 1. Diagnosis

### 1.1 Four measured ranges (explorer `/api/detail_raw`, 1024 x 1024 blocks each, land above 2500 m, rivers excluded)

| tile (centre x, z) | elevation, temperature | biomes >= 1 % | effective biomes | largest | rock / gravel / dead | plain snow | what you see |
|---|---|---|---|---|---|---|---|
| A warm dry (2688, 11136), the brief's range | 2.1-4.7 km, -3..12 C | 8 | 5.2 | 40 % | **96 %** | 0 | windswept_hills 40, wasteland_steppe 23, stony_peaks 12, cold_desert 11, gravelly hills 8 |
| B cold wet (-8064, 28032) | 3.3-5.4 km, -12..2 C | 8 | 7.1 | 25 % | 0 | **60 %** | frozen_peaks 25, snowy_slopes 23, jagged_peaks 13, grove 11, snowy forests 24 |
| C warm, mixed (25728, 26496) | 2.6-5.5 km, 10..21 C | 17 | 11.7 | 17 % | 16 % | 0 | windswept_forest 17, windswept_savanna 17, taiga 14, windswept_hills 12, forest 7, + 12 more |
| D cool steep (22656, 17280) | 3.1-5.7 km, 1..6 C | 9 | 6.8 | 31 % | 51 % | 0 | stony_peaks 31, taiga 16, crag 14, windswept_forest 13, coniferous_forest 12 |
| pooled | | 23 | 20.4 | 14 % | 40 % | 15 % | |

"Effective biomes" = exp of the Shannon entropy of the area shares: 8 biomes at equal share score 8; 8 biomes where
one holds 90 % score about 2. "Rock / gravel / dead" = windswept_hills (stone-surfaced in TD, see below),
stony_peaks, windswept_gravelly_hills, crag, wasteland_steppe, cold_desert. "Plain snow" = snowy_slopes,
frozen_peaks, jagged_peaks.

Reading: range C is already fine (17 biomes). The complaint is ranges like A (almost all dead), D (half bare rock)
and B (white from 4000 m up). Per-band tables for all four: `python3 work/bands.py <tile>`.

### 1.2 Causes, in order of visual weight

1. **TD's surface rule turns `windswept_hills` into bare stone.**
   `versions/<mc>/common/src/main/resources/data/terrain-diffusion-mc/worldgen/noise_settings/terrain_diffusion.json`
   has `biome_is [stony_peaks, windswept_hills] -> stone` for the top block and the layer under it. In vanilla,
   windswept hills are grass with stone and gravel patches. With stone on top, its trees and grass cannot place.
   It is 35-42 % of every band of range A.
2. **The dry-open niche is filled with dead biomes at weight 1000.** For open, non-bare ground
   (`treeCoverage <= 0.01`) with `moisture < 0.4` the catalog offers windswept_hills (weight 2) and, in the two
   outer thirds of variant-noise space, weight-1000 variants: `wasteland_steppe` (dead grass, dead trees),
   `cold_desert` (gravel), `windswept_gravelly_hills`. `meadow` needs `moisture >= 0.4`.
3. **The model's precipitation collapses inside high ranges.** Coarse precip around range A: 0 mm in the four core
   cells, 50-350 mm on the flanks, 700-1000 mm 3 km west. Over the 6400 coarse cells around the origin, mean
   precip by elevation is 818 / 667 / 690 / 506 / 435 mm for 0-0.5 / 0.5-1.5 / 1.5-2.5 / 2.5-3.5 / 3.5+ km. There is
   no orographic rain: mountains are drier than their surroundings on every side, so `moisture` is near 0,
   tree cover is 0, and causes 1 and 2 take the whole range.
4. **No wet side and dry side.** Precip lives on 768-block cells and knows nothing about aspect, so both flanks of
   a range get the same answer. A whole axis of variety is missing.
5. **Steep ground is all grey.** 28-55 % of mountain pixels have slope > 0.62; on range D half the pixels above
   4000 m exceed 1.0. Bare-slope pixels go to stony_peaks / crag / gravelly hills in any climate (BoP jade_cliffs
   only in province C). The existing "stays vegetated" exception in `BiomeClassifier.deriveSample` needs
   `variantNoise > 0.3`, roughly a tenth of the area.
6. **Frozen ground has one answer per band.** Frozen + open is snowy_slopes below 4600 m and frozen_peaks above.
7. Already fixed 2026-11-29 (staged): vanilla altitude cooling no longer snows over warm-belt ranges. That removed
   the snow and exposed causes 1-5.

---------------------------------------------------------------------------------------------------------------------

## 2. Variety before and after (the ranking evidence)

Method (`work/sim2.py`): the real elevation and temperature of the four tiles; coarse precipitation, seasonality
and precipitation CV interpolated from the explorer's coarse map; a Python port of `deriveSample`; the real catalog
JSON (vanilla + BoP) evaluated rule by rule with a weighted pick per pixel like `BiomeRuleEngine`. TD's noise
fields (variant, flower, cherry, pale, clearing, snow, competition) are replaced by smooth random fields of the
same wavelength, so individual biomes land in different places than in the game but shares are comparable. Row 0
re-simulates the current catalog as a calibration against the measured row. Steps are cumulative. For the steps
with exposure, four wind directions are pooled, since the real wind at each tile is not defined yet.

Pooled over the four tiles (vanilla + BoP):

| step | what changes | biomes >= 1 % | effective biomes | mean per-tile effective | rock / gravel / dead | plain snow |
|---|---|---|---|---|---|---|
| measured | | 23 | 20.4 | 7.7 | 40 % | 15 % |
| 0 | current catalog, re-simulated (calibration) | 20 | 18.5 | 6.9 | 37 % | 15 % |
| 1 | WP0: windswept hills get grass | 20 | 18.5 | 6.9 | 29 % | 15 % |
| 2 | WP1a: dead biomes out of the open niches, live ones in; red rock on dry cliffs | 19 | 19.1 | 7.3 | 14 % | 15 % |
| 3 | WP1b: more answers on frozen ground | 21 | 21.2 | 8.0 | 14 % | 10 % |
| 4 | WP2: moderately steep ground keeps its vegetation | 21 | 20.5 | 7.8 | 9 % | 10 % |
| 5 | WP3: exposure field, orographic rain, side-specific biomes | **26** | **26.5** | **10.8** | 8 % | 11 % |
| 6 | + 2 new biomes (glacier, alpine_steppe) | 28 | 27.6 | 11.0 | 8 % | 10 % |
| 7 | + all 8 new biomes | 30 | 31.9 | 12.5 | 8 % | 10 % |
| 5v | step 5 on a vanilla-only install | 19 | 15.6 | 7.2 | 8 % | 13 % |
| 7v | vanilla-only + all 8 new biomes | 25 | 21.6 | 9.8 | 8 % | 12 % |

Per tile, biomes >= 1 % / effective biomes:

| tile | measured | step 0 | step 3 | step 5 | step 7 |
|---|---|---|---|---|---|
| A warm dry | 8 / 5.2 | 6 / 3.9 | 10 / 5.5 | 15 / 10.9 | 16 / 11.9 |
| B cold wet | 8 / 7.1 | 8 / 5.4 | 11 / 8.2 | 11 / 8.2 | 12 / 8.9 |
| C warm, mixed | 17 / 11.7 | 12 / 9.5 | 12 / 9.5 | 16 / 14.8 | 19 / 17.9 |
| D cool steep | 9 / 6.8 | 10 / 8.7 | 10 / 8.7 | 12 / 9.3 | 12 / 11.4 |

Range A at step 5 (simulated top shares): rocky_shrubland 32, windswept_forest 11, badlands 9, taiga 9,
flower_forest 7, grassy windswept_hills 6, gravelly hills 5, old_growth_spruce_taiga 4, prairie 2, meadow 2,
pasture 2 (was: 96 % rock, gravel and dead grass). Range B at step 5: grove 25, frozen_peaks 21, snowy_slopes 19,
auroral_garden 8, snowy_taiga 7, ice_spikes 6, snowblossom_grove 3, jagged_peaks 3, + 5 more.

How far to trust it:
- Calibration is fair, not exact: step 0 gives 20 biomes / 18.5 effective / 37 % dead against a measured
  23 / 20.4 / 40 %. On tile A the simulation puts cold_desert where the game puts windswept_hills (both "dead"),
  and tile C comes out less varied than measured (12 vs 17), so absolute numbers lean low.
- Four tiles of about 1 km^2 each, all within 31 km of the origin on one seed, are a small sample of "large
  mountain areas". A whole range spans many competition patches (1800 blocks) and several climates, so real
  range-wide counts are higher than per-tile counts, before and after. WP1's acceptance test repeats the
  measurement properly, in the game engine, on whole ranges.
- Range B stays 39-42 % plain snow in every step. The frozen edits add biomes but not much area; the glacier
  biome was modelled at only 5 % and could be weighted up. If cold ranges matter most to the user, that is where a
  new biome earns its place.
- Range A's 32 % rocky_shrubland shows one variant slot taking too much; spread it in the lab.

### Ranking: variety gained for the effort

| rank | package | effort | what it buys (simulated) |
|---|---|---|---|
| 1 | **WP1 catalog edits** (steps 2 + 3) | about a day, JSON + lab run, TD only | dead cover 29 -> 14 %, plain snow 15 -> 10 %; range A 6 -> 10 biomes, range B 8 -> 11 |
| 2 | **WP0 surface fix** | an hour, TD only | no new biome, but the single most common mountain biome stops being bare stone (dead cover 37 -> 29 %) |
| 3 | **WP3 exposure / wet and dry sides** | 3-5 days of TD code + lab | the largest variety step: 21 -> 26 biomes, 20.5 -> 26.5 effective; range A doubles (5.5 -> 10.9) |
| 4 | **WP2 vegetated steeps** | half a day, TD only | no new biomes; bare rock on steep ranges 42 -> 24 % (range D), pooled dead 14 -> 9 % |
| 5 | **WP5 first new biomes** (glacier, golden larch, krummholz) | 1-2 weeks, new companion module + render reviews | about +2 biomes per range where they apply; larch reached 6-19 % and krummholz 11 % on the cool ranges; glacier is the only lever left for range B's snow |
| 6 | **WP6 remaining new biomes** (cloud forest, rhododendron, pinyon-juniper, alpine meadow, alpine steppe) | 2-3 weeks | each 2-6 % on the ranges where it fits; with BoP they duplicate biomes that already fill the niche (rainforest, mediterranean_forest, prairie, highland) |
| 7 | WP7 mountain features, beanstalk | weeks | scenery, not biome variety |

Recommendation: do WP0-WP3, look at real ranges in the game, and only then decide which new biomes are still wanted.

---------------------------------------------------------------------------------------------------------------------

## 3. The design (TD only, no new biomes)

Keep the 2026-11-28 structure: thermal class (frozen / cold / cool / temperate / warm) x elevation band
(2500-3600 / 3600-4600 / 4600+ m) x cover (forest / open woodland / open / bare), with a base biome at weight 2 and
variants in variant-noise slots. Change four things.

### 3.1 Grass on windswept hills (WP0)
In the three `terrain_diffusion.json` noise settings, take `minecraft:windswept_hills` out of the stone rules: grass
over dirt, stone where vanilla's `steep` condition holds and where the surface noise is high (the vanilla pattern).
`stony_peaks` stays stone.

### 3.2 Catalog edits (WP1). The exact rules simulated are `lever_live` and `lever_frozen` in `work/sim2.py`.

**Out of the mountain zone**: `wasteland_steppe`, `cold_desert`, `dryland` (all rules); `windswept_gravelly_hills`
except on bare slopes. They may come back as rare accents (weight 0.3) if the user misses them.

**Open ground** (`treeCoverage <= 0.01`, not bare, not snowy). Each line is a slot on a different noise field, so
several can be seen on one mountainside:

| biome | condition | slot |
|---|---|---|
| minecraft:meadow | existing rules with `moisture >= 0.4` relaxed to `>= 0.2`; plus `moisture 0.1-0.4`, T < 12 | flowerNoise > 0.15 |
| minecraft:savanna_plateau | `moisture < 0.4`, T >= 8 | base weight 2, next to grassy windswept_hills |
| minecraft:sunflower_plains | `moisture < 0.4`, T >= 6 | clearingNoise > 0.25 |
| minecraft:badlands | `moisture < 0.2`, T >= 6 (red rock benches) | paleNoise > 0.2 |
| minecraft:wooded_badlands | `moisture 0.1-0.4`, T >= 6 | paleNoise < -0.2 |
| biomesoplenty:prairie (golden grass) | `moisture < 0.4`, T >= 0 | variantNoise > 0.12 (was wasteland_steppe's slot) |
| biomesoplenty:rocky_shrubland | `moisture < 0.4`, T < 10 | variantNoise < -0.12 (was cold_desert's slot) |
| biomesoplenty:shrubland | `moisture < 0.4` | weight 3 |
| biomesoplenty:mediterranean_forest | `moisture 0.1-0.4`, T >= 10 | cherryNoise > 0.2 |
| biomesoplenty:lavender_field | T 4-16 | flowerNoise < -0.3 |
| biomesoplenty:grassland | `moisture 0.15-0.6`, T < 12 | cherryNoise < -0.25 |
| biomesoplenty:pasture | T 2-12 | clearingNoise < -0.3 |

**Dry cliffs**: `minecraft:eroded_badlands` on bare slopes with `moisture < 0.3`, T >= 6, weight 4 (against
stony_peaks 2): red rock instead of grey on the dry side.

**Frozen ground** (`snowy = true`):

| biome | condition | slot |
|---|---|---|
| minecraft:ice_spikes | open, slope <= 0.45 | flowerNoise > 0.2 |
| minecraft:grove | open, slope <= 0.6, elevation <= 4800 m | clearingNoise > 0.2 |
| biomesoplenty:auroral_garden | open, slope <= 0.9, elevation >= 4600 m (today only below 4600) | paleNoise > 0.15 |
| biomesoplenty:wintry_origin_valley | open, slope <= 0.4 | cherryNoise > 0.25 |
| biomesoplenty:snowblossom_grove | tree cover >= 0.3 | flowerNoise < -0.2 |
| biomesoplenty:snowy_maple_woods | tree cover >= 0.3 | cherryNoise < -0.2 |
| biomesoplenty:muskeg | slope <= 0.25, elevation <= 4600 m | paleNoise < -0.25 |

Rules never carry more than one noise condition (existing catalog convention). Implement in
`tools/biome-lab/analysis/mountain_zonation.py` (it already generates the whole mountain zone), not by hand.
The lab then tunes thresholds so no slot exceeds about 20 % of its niche.

Other BoP biomes that fit mountains and are unused there today: redwood_forest, rainforest, mystic_grove,
lush_savanna (used in 3.4), origin_valley and jacaranda_glade (rare accents, add if the lab shows room).

### 3.3 Moderately steep ground keeps its vegetation (WP2)
`BiomeClassifier.deriveSample`: the `staysVegetated` exception (slope below `bareThreshold + 0.35`, tree moisture
above 0.15) is gated by `variantNoise > 0.3`. Widen the gate to `variantNoise > -0.2` (about two thirds of the area
instead of a tenth), or drop the noise term. Only really steep faces and arid slopes stay bare rock. One line;
needs the hydrology algorithm version bump (5.6).

### 3.4 Wet side and dry side: a derived `exposure` field (WP3)

The model's precip cannot supply a side (cause 3). Deriving the wind from the precip gradient was tested and
degenerates: precip falls towards every range core, so 59 % of mountain cells come out "windward" and they are the
drier ones (0.92 of the local mean against 1.02). So TD defines the wind itself:

- **Wind**: a unit vector from one low-frequency angle field, `WIND_NOISE` (FastNoiseLite, wavelength ~24,000
  blocks, 2 octaves, sampled in block space like `sampleRegionNoise`). It is constant across any one range, so
  every range has one windward flank and one lee flank, divided by its crest.
- **Range-scale aspect**: gradient of the coarse elevation (the 256-native-pixel map `computeClimate` already
  holds), 3x3 smoothed. `coarseTerm = clamp(dot(gradE, wind) / G0, -1, 1)`; rising along the wind = windward.
  Measured on the live coarse map for four fixed wind directions with `G0 = 0.05`: mountain cells (> 1500 m) split
  44-50 % windward (> 0.15), 38-43 % lee (< -0.15), 10-13 % neutral.
- **Ridge-scale aspect**: the landform gradient that `BiomeClassifier.landformAndRawSlope` already computes,
  `localTerm = clamp(dot(gradLandform, wind) / 0.5, -1, 1)`, so single spurs get a green face and a brown face.
- `exposure = clamp(0.65 * coarseTerm + 0.35 * localTerm, -1, 1) * smoothstep(altM, 800, 1800)`: exactly 0 in the
  lowlands, so the lowland catalog is untouched.

Two uses:
1. **Orographic rain, for classification only** (hydrology keeps the model's precip, so rivers and terrain do not
   move): `precip' = precip * (1 - 0.5 * max(0, -exposure)) + 450 mm * max(0, exposure) * smoothstep(altM, 1000, 2500)`.
   Windward flanks gain forest, lee flanks stay open. This is what turns range A from one climate into several.
2. **A rule variable `exposure`** for side-only biomes (`lever_sides` in `work/sim2.py`):

| side | biome | condition | slot |
|---|---|---|---|
| windward (>= 0.15) | minecraft:old_growth_pine_taiga | forest, T 3-14 | clearingNoise > 0.1 |
| windward | minecraft:dark_forest | forest, T 10-22 | paleNoise > 0.1 |
| windward | minecraft:flower_forest | open woodland, T 4-18 | flowerNoise > 0.1 |
| windward | biomesoplenty:rainforest | forest, T >= 14 | cherryNoise > 0.1 |
| windward | biomesoplenty:redwood_forest | forest, T 6-18 | cherryNoise < -0.1 |
| windward | biomesoplenty:mystic_grove | forest, T 8-20 | paleNoise < -0.3 |
| windward | biomesoplenty:jade_cliffs | bare slope, T >= 8, `moisture >= 0.3` (all provinces, not only C) | weight 6 |
| lee (<= -0.15) | minecraft:windswept_savanna | tree cover <= 0.4, T >= 10 | clearingNoise < -0.1 |
| lee | biomesoplenty:lush_savanna | tree cover <= 0.7, T >= 14 | flowerNoise < -0.1 |

Risk to weigh: orographic rain changes forest cover on every range above 1000 m, including ranges that look good
today (range C). Put it behind `climate.orographic.enabled` (in `WorldgenCacheKey`) and compare three ranges in the
explorer before shipping. The gain (450 mm), `G0` and the side thresholds come from one seed's coarse map; tune in
the lab.

An open aesthetic question: warm-belt summits above 5400 m are +2 C and snow-free. A small snow cap there
(frozen_peaks allowed on `elevationM >= 5400` at any temperature, about half the area) would add a white top band
to the tallest warm ranges. Not simulated; ask the user.

---------------------------------------------------------------------------------------------------------------------

## 4. New biomes and features: options, in the order section 2 ranks them

None of these is needed for the variety gain of WP0-WP3. They are the optional content layer (WP5-WP7). The rule
conditions below are written with the thermal / elevation band forms of 4.0; the simulated versions are the simpler
rules in `work/sim2.py` `lever_new`.

### 4.0 Band forms used by the new biomes

A new biome's rule comes in two forms that are disjoint in temperature: a thermal form for ordinary ranges (the
biome sits where the temperature says, at any elevation >= 1500 m, which may be in the lowland zone below 2500 m) and
an elevation form for warm-belt ranges, where temperature never gets cold and elevation has to carry the banding:
montane 2500-3600 m, subalpine 3600-4400 m, treeline 4300-4800 m, alpine 4600-5400 m, nival above.

### 4.1 Common rules for all new biomes (mod `td_highlands`, section 5)

- Data-pack biome JSON generated by a script (pattern: `caves/tools/gen_cave_biomes.py`). Vanilla blocks and the
  mod's own features only: a biome JSON that references a missing BoP feature fails registry load. BoP blocks may
  be used from feature *code* when present (`BuiltInRegistries.BLOCK.getOptional`), e.g. BoP orange/yellow maple
  leaves in larch crowns.
- **Biome `temperature` is 1.0 for every non-frozen highland biome**, with explicit `grass_color` / `foliage_color`.
  Reason: vanilla cools biome temperature by 0.00125 per block above y 80, so a 0.3 biome at y 500 snows; TD's
  `BiomeMixin` clamp does not run on remote clients (noted in memory), so only a high base temperature keeps
  client-side rain and server-side snow consistent. Glacier is -0.8.
- **Ground**: TD's surface rule gives unlisted biomes grass over dirt. Everything else comes from one feature,
  `td_highlands:surface_dressing` (same idea as `caves/.../biome/CaveDressingFeature`), first in the biome's
  `raw_generation` step so later vegetation sees the final ground. Per biome it takes: a top-block noise mix, an
  under-block, a separate palette for steep columns (local slope from the 3x3-chunk heightmap, >= 2 blocks rise per
  block), optional strata banding by y, and boulder/outcrop scatter. Trees only grow on `#dirt`, so stone patches
  stay open by themselves.
- Tags: `#minecraft:is_overworld`, `is_mountain`, `is_forest` where true, mineshaft / ruined-portal-mountain /
  stronghold tags, `c:` convention tags; pillager outposts in alpine_meadow and alpine_steppe as in vanilla meadow.
- Catalog `color` (explorer map) = the biome's dominant colour below.

### 4.2 Per biome

| biome (catalog index) | look | rule conditions (both forms where two are given) | weight / stand-ins |
|---|---|---|---|
| **alpine_meadow** (140) | Short grass (no tall grass), dense wildflowers in drifts by flower noise: oxeye daisy, azure bluet, cornflower, dandelion, poppy, allium, pink petals; mossy-cobble / andesite / stone boulders 1-4 blocks every ~20 blocks; no trees; small ponds 3-7 wide with flower rims. Grass 0x86C25A, foliage 0x6FAE4B, sky 0x7FB2FF, fog 0xC6DDF2, water 0x3FA7D6 (clear blue tarns), water fog 0x1E6FA0. Goats, sheep, rabbits, bees. | mountain or lowland zone; `treeCoverage <= 0.01`, `bareSlope = false`, `snowy = false`, `moisture >= 0.2`, and (T -0.5..3 with elevation >= 1500) or (elevation 4600-5400 with T 3..14) | 6 vs vanilla meadow 2 (meadow stays as variety); without the mod: vanilla meadow |
| **cloud_forest** (141) | Gnarled 7-13 block trees (jungle and dark-oak logs wrapped in moss blocks, wide oak-leaf crowns tinted 0x3C8238), vines hanging from every crown to within 2 blocks of the ground, cave vines with glow berries under branches, moss carpet on logs and boulders, ferns and large ferns as the main ground cover, moss block / podzol / rooted dirt ground, mossy cobblestone boulders, azalea and flowering azalea understorey, rare spore blossom under the canopy; steep columns: mossy stone with vines and ledge ferns (ties into hanging gardens). Grass 0x4F9A45, fog 0xD5E0DC, sky 0xB9CCD0, water 0x3E8F7C. Particle `white_ash` at 0.002 (drifting mist motes). Client: low fog (5.4). Frogs, bats, parrots (T >= 18), foxes. | `exposure >= 0.15` or `moisture >= 1.0`; `moisture >= 0.5`; `snowy = false`; `treeCoverage >= 0.3` or `bareSlope = true`; and (T 8..22 with elevation 1500-3600) or (elevation 2500-3600, T up to 24). Lower fringe 1500-2500 m at half weight | 8 vs forest/taiga 2; BoP rainforest / jade_cliffs 3 as neighbours. Without the mod: old-growth taiga, dark forest, BoP rainforest |
| **golden_larch_slopes** (142) | Tall narrow conifers 9-16 blocks: spruce logs, oak leaves tinted gold (`foliage_color` 0xE2A72E); one tree in six is a real spruce (dark green) for contrast; with BoP, ~25 % of crowns use orange / yellow maple leaves. Ground 55 % grass (0xB7A65A, dry gold), 25 % stone / andesite / gravel outcrop, 20 % podzol and coarse dirt; grey boulders; fallen logs; sweet berry bushes. Density by slope: stands on benches, single trees on steeper ground. Reads from far away as a gold band between dark forest and grey rock (Distant Horizons uses the biome foliage tint for leaf LODs; verify in WP5). Wolves, foxes, rabbits. | `snowy = false`, `moisture 0.15..1.0`, slope <= 0.9, `bareSlope = false`, and (T 3..8 with elevation >= 1500) or (elevation 3600-4400 with T 8..16) | 6; sparser dry-side rule at 3. Without the mod: taiga, windswept_forest, BoP maple_woods / aspen_glade |
| **rhododendron_slopes** (143) | Dense shrub mounds 2-4 high and 3-7 wide of flowering azalea leaves and azalea leaves (persistent) around an oak-log core, a third of the mounds topped with cherry leaves (pink mass, falling petals for free); between them pink petals, peony, lilac, allium (magenta), white tulip, lily of the valley, oxeye daisy; scattered birch or spruce standards; grass 0x6FB05A, moss patches, a few mossy boulders. Bees (nests on standards). | wet side: `moisture >= 0.6`, `exposure >= 0` ; `snowy = false`; `treeCoverage <= 0.7`; slope <= 0.8; and (T 4..10 with elevation >= 1800) or (elevation 3600-4400 with T 10..18) | 6. Without the mod: flower_forest, cherry_grove, BoP snowblossom_grove |
| **krummholz** (144) | Wind-bent dwarf spruce 2-5 blocks: trunk leaning 1-2 blocks downwind (spruce log, some stripped), leaves only on the lee side ("flag" crowns), many as ground-hugging mats 1 block high; lean direction = TD's prevailing wind (API 5.3; fallback: a hash per 512-block cell). Ground: grass (0x8FA368) / coarse dirt / stone / gravel in equal patches, moss carpet in the lee of rocks, dead bushes, snow patches when the column is near freezing. Goats, foxes. | `snowy = false`, `bareSlope = false`, and (T 1.5..4, `treeCoverage 0.3..0.4`, elevation >= 1500) or (elevation 4300-4800, T 4..14, `moisture >= 0.15`) | 8 (it should be a continuous ecotone). Without the mod: windswept_forest |
| **pinyon_juniper** (145) | Open woodland on red rock. Junipers: 3-5 block twisted trunks (dark oak / stripped spruce) with small dense crowns of oak leaves tinted sage 0x7B9068; pinyons: squat round spruce-leaf crowns on short spruce trunks; spacing 6-12 blocks. Sagebrush = single persistent oak-leaf blocks and short grass tinted 0xA9A871, dead bushes. Ground: coarse dirt, red sand pockets, grass; steep columns and outcrops: red sandstone, terracotta / orange / brown terracotta strata banded by y (cliffs read as layered red rock). Fog 0xE8D9C0 (warm haze), sky 0x74A8F5. Rabbits, armadillos, llamas. | dry side: `moisture < 0.45`, `exposure <= 0.1`; `snowy = false`; any tree cover, **bare slopes included**; and (T 8..20 with elevation 1200-2800) or (elevation 2500-3600 with T 5..20) | 8 on gentle ground, 6 on bare slopes (vs stony_peaks 2). Without the mod: wooded_badlands, BoP mediterranean_forest / shrubland |
| **alpine_steppe** (146) | Dry-side alpine: golden bunch grass (grass 0xC9B45E; short grass at ~40 % cover, tall grass tussocks), cushion plants (moss carpet dots, pink petals singles), lichen-crusted stone (glow lichen on boulder sides, mossy cobble), gravel stripes down the fall line, sparse dead bushes. Not grey: the grass colour carries it. Llamas, goats, rabbits. | `treeCoverage <= 0.01`, `bareSlope = false`, `snowy = false`, `moisture < 0.35`, and (T -0.5..4 with elevation >= 1500) or (elevation 3600-5400 with T 3..14) | 6 vs grassy windswept_hills 2. Without the mod: windswept_hills (after the surface fix), BoP highland |
| **glacier** (147) | Snow-block surface broken by ice: packed ice under 1-2 blocks of snow, exposed packed ice on anything steeper than 1 in 2, blue-ice seams (crevasse lines across the fall line, 1-3 wide, 4-12 deep, noise-placed inside the dressing feature), blue-ice seracs on the steepest steps, moraine stripes (gravel, cobble, andesite) along the edges. Sky 0x9CC6F2, fog 0xE4F1FA. Strays at night, goats on the margins, no trees. | frozen (`snowy = true` or T < -5), slope <= 0.45, `treeCoverage <= 0.01`, and elevation >= 4000; share halved where `exposure <= -0.15` | 5 vs snowy_slopes 3 / frozen_peaks 4. Without the mod: ice_spikes at weight 0.5 with a variant-noise gate |

### 4.3 Features, not biomes

| feature | owner | what | gating |
|---|---|---|---|
| **Hanging-garden cliffs** (`hanging_gardens`) | natural (TD surface placer; needs the raster for cliff finding) | On a cliff band (>= 12 blocks high, slope >= 1.0 on the raster): vines hung down the face from ledges with support checks across chunk borders (`ClearZones.Zone.vines`), moss blocks and moss carpet on ledges, ferns, flowering azalea, glow lichen in recesses, and 1-3 "weeps": a water source in a crack 6-20 blocks up with a mossy plunge pool below (reuse `WaterfallFeature`'s fluid handling). Common, not a rare wonder: site cell ~192 blocks. | T >= 8 C, precip >= 800 mm or biome in {cloud_forest, jade_cliffs, jungles, rainforest, rhododendron_slopes}; never where snowy |
| **Tarn basins** | natural: variant of the shipped `CirqueLakeFeature` | A "meadow tarn": same bowl and headwall, but in unsnowy alpine ground the rim is turf with flower drifts, the water is clear (biome water colour does it in alpine_meadow), and the lowest rim point gets an outlet: a notch and a waterfall or cascade down to the next bench (existing waterfall code). Today `CirqueLakeFeature` rejects forested biomes and dresses the bowl with rubble and snow only. | biome in {alpine_meadow, meadow, alpine_steppe, krummholz, stony_peaks, highland}; elevation band alpine / nival |
| **Small meadow ponds** | highlands (vanilla-style biome feature) | 3-7 block ponds with flower rims, part of alpine_meadow itself, so tarn-like water is common even without the wonder | alpine_meadow |
| **Glacier crevasse fields** | natural: retarget the shipped `GlacierCrevassesFeature` | Today it is tied to BoP auroral_garden; add `td_highlands:glacier`, frozen_peaks and snowy_slopes on gentle ground | frozen, slope <= 0.45 |
| **Frozen waterfalls** | natural: frozen variant of `WaterfallFeature` | Where a waterfall site is frozen: a blue-ice / packed-ice column with icicle fringes (pointed dripstone is the wrong colour; use ice stalactites built from ice blocks tapering 3-2-1) and an ice apron | snowy columns |
| **Ice-cave mouths** (`ice_cave_mouth`) | natural (surface placer + `CaveScan`) | A blue-ice arch 5-9 wide at a glacier margin or headwall foot, a sloping ice tunnel 20-40 blocks down to the nearest cave found by `CaveScan`, or a domed ice chamber if none. The caves mod's `frost_caves` biome (T <= -2) already dresses what lies below. | glacier, frozen_peaks; site cell ~512 |
| **Beanstalk** | structures + equips | section 7 (short note) | |

---------------------------------------------------------------------------------------------------------------------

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
~160 blocks (DH draws its own far fog; a hard near wall in front of LODs looks wrong); check in WP6.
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
