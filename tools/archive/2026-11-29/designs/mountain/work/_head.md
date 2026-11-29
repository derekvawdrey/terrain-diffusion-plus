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

