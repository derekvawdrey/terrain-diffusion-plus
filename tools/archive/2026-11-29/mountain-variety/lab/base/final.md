# biome-lab report

- Catalog: `/home/derek/IdeaProjects/td-mountain-variety/versions/1.21.1/common/src/main/resources/biome_catalog.json`
- Biomes in catalog: 124
- Generated: 2026-11-29T10:40:39
- Monte Carlo samples: 2,000,000 (seed=0)

## 1. Static validators (fast, no sampling)

**Result: PASS** -- 0 dead condition(s) found across 0 biome(s), 0 redundant (always-true) condition(s).

### 1a. treeCoverage / sparsity discreteness

No issues found.

### 1b. Noise-ceiling (unreachable noiseConditions thresholds)

No issues found.

### 1c. Hard climate-variable bounds

No issues found.

### 1d. moisture / treeMoisture aliasing (informational)

- `minecraft:sunflower_plains` (zone=lowland, rarity=10.0): This rule conditions on both 'moisture' and 'treeMoisture', but TerrainClimateSample populates both from the exact same underlying value -- they are not independent constraints, just two names for one number. Not necessarily a bug, but double-check the intent.
- `minecraft:forest` (zone=lowland, rarity=1.784): This rule conditions on both 'moisture' and 'treeMoisture', but TerrainClimateSample populates both from the exact same underlying value -- they are not independent constraints, just two names for one number. Not necessarily a bug, but double-check the intent.
- `minecraft:flower_forest` (zone=lowland, rarity=2.252): This rule conditions on both 'moisture' and 'treeMoisture', but TerrainClimateSample populates both from the exact same underlying value -- they are not independent constraints, just two names for one number. Not necessarily a bug, but double-check the intent.

## 3. Monte Carlo evaluation

**Fidelity gaps (read before trusting any number below):**

- **Slope** has no real spatial gradient signal available to an i.i.d. sampler; it's drawn from a calibrated Gamma(1.2, 0.22) distribution tuned to roughly match the classifier's own medium/steep thresholds. This is the single biggest fidelity gap in the whole pipeline -- treat every `mountain`/`bareSlope` zone number and every biome that heavily gates on `slope` with proportional skepticism.
- **Beach/coastline** is a thin spatial boundary (isCoastlineCandidate's real neighbour-count test) that an i.i.d. sampler can't reproduce; approximated as a flat calibrated probability applied to a non-spatial elevation/slope prefilter. Treat `beach` zone area fractions as order-of-magnitude estimates only.
- **Elevation-temperature lapse rate** uses the model's own *fallback* beta (no spatial window to regress against locally); this gets the aggregate warm-region skew right but under-represents pixel-to-pixel lapse variability.

### 3a. Area fractions by zone

**ocean** (100.000% of samples land in this zone)

| biome | area fraction (of zone) |
|---|---|
| `minecraft:warm_ocean` | 35.128% |
| `minecraft:deep_ocean` | 28.151% |
| `minecraft:deep_lukewarm_ocean` | 18.579% |
| `minecraft:deep_cold_ocean` | 12.526% |
| `minecraft:ocean` | 2.242% |
| `minecraft:lukewarm_ocean` | 1.486% |
| `minecraft:cold_ocean` | 0.992% |
| `minecraft:deep_frozen_ocean` | 0.833% |
| `minecraft:frozen_ocean` | 0.063% |

**beach** (100.000% of samples land in this zone)

| biome | area fraction (of zone) |
|---|---|
| `minecraft:beach` | 36.131% |
| `biomesoplenty:dune_beach` | 31.469% |
| `minecraft:stony_shore` | 13.193% |
| `biomesoplenty:gravel_beach` | 12.727% |
| `minecraft:snowy_beach` | 6.480% |

**mountain** (100.000% of samples land in this zone)

| biome | area fraction (of zone) |
|---|---|
| `minecraft:grove` | 20.941% |
| `minecraft:taiga` | 8.397% |
| `minecraft:windswept_hills` | 6.566% |
| `biomesoplenty:snowy_fir_clearing` | 5.961% |
| `minecraft:snowy_taiga` | 5.273% |
| `minecraft:snowy_slopes` | 4.861% |
| `minecraft:windswept_forest` | 4.254% |
| `minecraft:frozen_peaks` | 4.160% |
| `biomesoplenty:snowy_coniferous_forest` | 3.881% |
| `biomesoplenty:coniferous_forest` | 3.876% |
| `minecraft:old_growth_spruce_taiga` | 3.639% |
| `minecraft:windswept_savanna` | 2.973% |
| `minecraft:forest` | 2.157% |
| `minecraft:meadow` | 1.873% |
| `biomesoplenty:wasteland_steppe` | 1.774% |
| `biomesoplenty:fir_clearing` | 1.545% |
| `biomesoplenty:rocky_shrubland` | 1.451% |
| `minecraft:windswept_gravelly_hills` | 1.234% |
| `biomesoplenty:maple_woods` | 1.133% |
| `minecraft:sparse_jungle` | 1.066% |
| `minecraft:cherry_grove` | 0.992% |
| `minecraft:stony_peaks` | 0.943% |
| `biomesoplenty:seasonal_forest` | 0.933% |
| `minecraft:birch_forest` | 0.923% |
| `biomesoplenty:auroral_garden` | 0.906% |
| _... 19 more_ | |

**lowland** (100.000% of samples land in this zone)

| biome | area fraction (of zone) |
|---|---|
| `minecraft:forest` | 9.478% |
| `minecraft:sparse_jungle` | 8.712% |
| `minecraft:savanna` | 7.475% |
| `minecraft:taiga` | 7.252% |
| `minecraft:desert` | 6.826% |
| `minecraft:plains` | 4.749% |
| `minecraft:meadow` | 2.888% |
| `minecraft:badlands` | 2.549% |
| `minecraft:dark_forest` | 2.405% |
| `biomesoplenty:volcano` | 2.394% |
| `minecraft:snowy_taiga` | 2.322% |
| `minecraft:jungle` | 1.998% |
| `minecraft:stony_peaks` | 1.985% |
| `biomesoplenty:mediterranean_forest` | 1.871% |
| `minecraft:birch_forest` | 1.773% |
| `biomesoplenty:scrubland` | 1.522% |
| `minecraft:old_growth_spruce_taiga` | 1.404% |
| `minecraft:old_growth_pine_taiga` | 1.390% |
| `minecraft:wooded_badlands` | 1.325% |
| `biomesoplenty:coniferous_forest` | 1.317% |
| `biomesoplenty:dead_forest` | 1.203% |
| `biomesoplenty:maple_woods` | 1.142% |
| `biomesoplenty:shrubland` | 1.086% |
| `biomesoplenty:volcanic_plains` | 1.081% |
| `biomesoplenty:dryland` | 1.069% |
| _... 62 more_ | |

**bareSlope** (100.000% of samples land in this zone)

| biome | area fraction (of zone) |
|---|---|
| `minecraft:stony_peaks` | 60.814% |
| `biomesoplenty:wasteland_steppe` | 10.944% |
| `minecraft:eroded_badlands` | 9.012% |
| `minecraft:windswept_savanna` | 6.355% |
| `biomesoplenty:crag` | 6.192% |
| `biomesoplenty:jade_cliffs` | 6.165% |
| `minecraft:frozen_peaks` | 0.367% |
| `minecraft:basalt_deltas` | 0.124% |
| `biomesoplenty:volcanic_plains` | 0.027% |

### 3b. Diversity metrics (overall)

- Effective number of biomes (exp(Shannon entropy)): **23.41**
- Shannon entropy: 3.153
- HHI concentration: 0.0928 (higher = more concentrated in few biomes)
- Distinct biomes actually reached: 109 / 124
- ocean zone: effective number 4.64 over 9 biomes
- beach zone: effective number 4.21 over 5 biomes
- mountain zone: effective number 21.87 over 44 biomes
- lowland zone: effective number 40.13 over 87 biomes
- bareSlope zone: effective number 3.71 over 9 biomes

### 3c. Cross-tier collision rates

How often two (or three) genuinely eligible biomes competed for the same pixel (BiomeRuleEngine's competition-noise resolution), by pair, top 20 by count:

| biome A | biome B | pixels where both were eligible |
|---|---|---|
| `minecraft:desert` | `minecraft:savanna` | 51,043 |
| `minecraft:savanna` | `minecraft:sparse_jungle` | 42,863 |
| `minecraft:forest` | `minecraft:dark_forest` | 25,203 |
| `minecraft:forest` | `minecraft:birch_forest` | 21,066 |
| `minecraft:savanna` | `minecraft:badlands` | 13,949 |
| `minecraft:forest` | `minecraft:old_growth_spruce_taiga` | 12,914 |
| `minecraft:taiga` | `biomesoplenty:coniferous_forest` | 12,350 |
| `minecraft:plains` | `minecraft:desert` | 10,436 |
| `minecraft:windswept_savanna` | `minecraft:stony_peaks` | 10,354 |
| `minecraft:savanna` | `biomesoplenty:dryland` | 9,618 |
| `minecraft:desert` | `minecraft:badlands` | 8,808 |
| `minecraft:sparse_jungle` | `biomesoplenty:volcano` | 8,424 |
| `minecraft:taiga` | `biomesoplenty:seasonal_forest` | 8,375 |
| `minecraft:forest` | `minecraft:pale_garden` | 8,338 |
| `minecraft:savanna` | `minecraft:savanna_plateau` | 8,333 |
| `minecraft:savanna` | `biomesoplenty:scrubland` | 8,123 |
| `minecraft:taiga` | `biomesoplenty:maple_woods` | 7,953 |
| `minecraft:forest` | `minecraft:snowy_taiga` | 7,953 |
| `minecraft:savanna` | `biomesoplenty:mediterranean_forest` | 7,848 |
| `minecraft:forest` | `minecraft:old_growth_pine_taiga` | 7,337 |

### 3d. Encounterability

Rough "expected exploration distance" estimate = gating-noise-field-wavelength / sqrt(area_fraction). Flagging biomes below 0.050% area fraction as the configured minimum bar.

| biome | area fraction | gating field | wavelength | expected exploration distance | below bar? |
|---|---|---|---|---|---|
| `minecraft:river` | 0.000% | n/a | ~1.8k blocks | n/a | **YES** |
| `minecraft:frozen_river` | 0.000% | n/a | ~1.8k blocks | n/a | **YES** |
| `minecraft:lush_caves` | 0.000% | n/a | ~1.8k blocks | n/a | **YES** |
| `minecraft:dripstone_caves` | 0.000% | n/a | ~1.8k blocks | n/a | **YES** |
| `minecraft:deep_dark` | 0.000% | n/a | ~1.8k blocks | n/a | **YES** |
| `minecraft:nether_wastes` | 0.000% | n/a | ~1.8k blocks | n/a | **YES** |
| `minecraft:crimson_forest` | 0.000% | n/a | ~1.8k blocks | n/a | **YES** |
| `minecraft:warped_forest` | 0.000% | n/a | ~1.8k blocks | n/a | **YES** |
| `minecraft:soul_sand_valley` | 0.000% | n/a | ~1.8k blocks | n/a | **YES** |
| `minecraft:the_end` | 0.000% | n/a | ~1.8k blocks | n/a | **YES** |
| `minecraft:end_highlands` | 0.000% | n/a | ~1.8k blocks | n/a | **YES** |
| `minecraft:end_midlands` | 0.000% | n/a | ~1.8k blocks | n/a | **YES** |
| `minecraft:small_end_islands` | 0.000% | n/a | ~1.8k blocks | n/a | **YES** |
| `minecraft:end_barrens` | 0.000% | n/a | ~1.8k blocks | n/a | **YES** |
| `minecraft:the_void` | 0.000% | n/a | ~1.8k blocks | n/a | **YES** |
| `biomesoplenty:highland` | 0.001% | variantNoise | ~650 blocks | ~216.7k blocks | **YES** |
| `minecraft:basalt_deltas` | 0.002% | variantNoise | ~650 blocks | ~162.5k blocks | **YES** |
| `minecraft:mushroom_fields` | 0.003% | variantNoise | ~650 blocks | ~113.2k blocks | **YES** |
| `minecraft:snowy_beach` | 0.007% | n/a | ~1.8k blocks | ~215.9k blocks | **YES** |
| `biomesoplenty:hot_springs` | 0.007% | flowerNoise | ~220 blocks | ~25.4k blocks | **YES** |
| `minecraft:jagged_peaks` | 0.008% | n/a | ~1.8k blocks | ~205.8k blocks | **YES** |
| `minecraft:mangrove_swamp` | 0.013% | n/a | ~1.8k blocks | ~154.9k blocks | **YES** |
| `biomesoplenty:gravel_beach` | 0.014% | n/a | ~1.8k blocks | ~154.1k blocks | **YES** |
| `minecraft:stony_shore` | 0.014% | n/a | ~1.8k blocks | ~151.3k blocks | **YES** |
| `minecraft:windswept_gravelly_hills` | 0.025% | variantNoise | ~650 blocks | ~41.1k blocks | **YES** |
| `minecraft:ice_spikes` | 0.025% | regionNoise | ~1.8k blocks | ~113.7k blocks | **YES** |
| `biomesoplenty:dune_beach` | 0.034% | n/a | ~1.8k blocks | ~98.0k blocks | **YES** |
| `biomesoplenty:auroral_garden` | 0.034% | paleNoise | ~280 blocks | ~15.2k blocks | **YES** |
| `minecraft:frozen_ocean` | 0.037% | n/a | ~1.8k blocks | ~94.2k blocks | **YES** |
| `minecraft:beach` | 0.039% | n/a | ~1.8k blocks | ~91.4k blocks | **YES** |
| `biomesoplenty:cold_desert` | 0.056% | variantNoise | ~650 blocks | ~27.4k blocks |  |
| `biomesoplenty:tundra` | 0.076% | variantNoise | ~650 blocks | ~23.6k blocks |  |
| `biomesoplenty:old_growth_woodland` | 0.077% | regionNoise | ~1.8k blocks | ~64.9k blocks |  |
| `biomesoplenty:mystic_grove` | 0.078% | clearingNoise | ~260 blocks | ~9.3k blocks |  |
| `biomesoplenty:lavender_field` | 0.078% | flowerNoise | ~220 blocks | ~7.9k blocks |  |
| `biomesoplenty:snowy_maple_woods` | 0.080% | regionNoise | ~1.8k blocks | ~63.8k blocks |  |
| `biomesoplenty:jade_cliffs` | 0.081% | variantNoise | ~650 blocks | ~22.8k blocks |  |
| `biomesoplenty:origin_valley` | 0.084% | clearingNoise | ~260 blocks | ~9.0k blocks |  |
| `biomesoplenty:crag` | 0.084% | variantNoise | ~650 blocks | ~22.4k blocks |  |
| `minecraft:windswept_forest` | 0.086% | n/a | ~1.8k blocks | ~61.3k blocks |  |
| `biomesoplenty:ominous_woods` | 0.088% | variantNoise | ~650 blocks | ~21.9k blocks |  |
| `minecraft:frozen_peaks` | 0.089% | n/a | ~1.8k blocks | ~60.3k blocks |  |
| `minecraft:sunflower_plains` | 0.090% | flowerNoise | ~220 blocks | ~7.4k blocks |  |
| `biomesoplenty:pumpkin_patch` | 0.093% | clearingNoise | ~260 blocks | ~8.5k blocks |  |
| `biomesoplenty:aspen_glade` | 0.093% | variantNoise | ~650 blocks | ~21.3k blocks |  |
| `biomesoplenty:wasteland` | 0.098% | regionNoise | ~1.8k blocks | ~57.6k blocks |  |
| `minecraft:snowy_slopes` | 0.099% | n/a | ~1.8k blocks | ~57.4k blocks |  |
| `minecraft:flower_forest` | 0.105% | flowerNoise | ~220 blocks | ~6.8k blocks |  |
| `minecraft:cherry_grove` | 0.110% | cherryNoise | ~320 blocks | ~9.7k blocks |  |
| `biomesoplenty:rainforest` | 0.111% | regionNoise | ~1.8k blocks | ~53.9k blocks |  |
| `minecraft:bamboo_jungle` | 0.113% | regionNoise | ~1.8k blocks | ~53.4k blocks |  |
| `biomesoplenty:pasture` | 0.115% | regionNoise | ~1.8k blocks | ~53.1k blocks |  |
| `minecraft:eroded_badlands` | 0.119% | variantNoise | ~650 blocks | ~18.8k blocks |  |
| `biomesoplenty:marsh` | 0.121% | regionNoise | ~1.8k blocks | ~51.7k blocks |  |
| `biomesoplenty:redwood_forest` | 0.122% | regionNoise | ~1.8k blocks | ~51.5k blocks |  |
| `minecraft:windswept_hills` | 0.133% | variantNoise | ~650 blocks | ~17.8k blocks |  |
| `biomesoplenty:wetland` | 0.134% | regionNoise | ~1.8k blocks | ~49.2k blocks |  |
| `biomesoplenty:muskeg` | 0.136% | regionNoise | ~1.8k blocks | ~48.8k blocks |  |
| `biomesoplenty:fungal_jungle` | 0.138% | regionNoise | ~1.8k blocks | ~48.5k blocks |  |
| `minecraft:old_growth_birch_forest` | 0.140% | regionNoise | ~1.8k blocks | ~48.1k blocks |  |
| `minecraft:snowy_plains` | 0.142% | n/a | ~1.8k blocks | ~47.8k blocks |  |
| `minecraft:windswept_savanna` | 0.143% | n/a | ~1.8k blocks | ~47.7k blocks |  |
| `biomesoplenty:overgrown_greens` | 0.146% | regionNoise | ~1.8k blocks | ~47.2k blocks |  |
| `biomesoplenty:jacaranda_glade` | 0.157% | flowerNoise | ~220 blocks | ~5.6k blocks |  |
| `biomesoplenty:prairie` | 0.162% | regionNoise | ~1.8k blocks | ~44.7k blocks |  |
| `biomesoplenty:lush_desert` | 0.165% | regionNoise | ~1.8k blocks | ~44.3k blocks |  |
| `biomesoplenty:forested_field` | 0.170% | regionNoise | ~1.8k blocks | ~43.6k blocks |  |
| `biomesoplenty:wasteland_steppe` | 0.178% | variantNoise | ~650 blocks | ~15.4k blocks |  |
| `biomesoplenty:tropics` | 0.179% | regionNoise | ~1.8k blocks | ~42.5k blocks |  |
| `biomesoplenty:snowy_fir_clearing` | 0.182% | variantNoise | ~650 blocks | ~15.2k blocks |  |
| `biomesoplenty:rocky_shrubland` | 0.184% | variantNoise | ~650 blocks | ~15.1k blocks |  |
| `biomesoplenty:wintry_origin_valley` | 0.189% | regionNoise | ~1.8k blocks | ~41.4k blocks |  |
| `biomesoplenty:old_growth_dead_forest` | 0.193% | regionNoise | ~1.8k blocks | ~40.9k blocks |  |
| `biomesoplenty:woodland` | 0.203% | variantNoise | ~650 blocks | ~14.4k blocks |  |
| `biomesoplenty:field` | 0.208% | regionNoise | ~1.8k blocks | ~39.4k blocks |  |
| `biomesoplenty:bayou` | 0.211% | regionNoise | ~1.8k blocks | ~39.1k blocks |  |
| `biomesoplenty:rocky_rainforest` | 0.215% | variantNoise | ~650 blocks | ~14.0k blocks |  |
| `biomesoplenty:floodplain` | 0.220% | regionNoise | ~1.8k blocks | ~38.4k blocks |  |
| `biomesoplenty:snowblossom_grove` | 0.238% | regionNoise | ~1.8k blocks | ~36.9k blocks |  |
| `minecraft:swamp` | 0.239% | n/a | ~1.8k blocks | ~36.8k blocks |  |
| `biomesoplenty:orchard` | 0.253% | regionNoise | ~1.8k blocks | ~35.8k blocks |  |
| `minecraft:savanna_plateau` | 0.263% | n/a | ~1.8k blocks | ~35.1k blocks |  |
| `biomesoplenty:snowy_coniferous_forest` | 0.263% | variantNoise | ~650 blocks | ~12.7k blocks |  |
| `minecraft:pale_garden` | 0.294% | paleNoise | ~280 blocks | ~5.2k blocks |  |
| `biomesoplenty:moor` | 0.302% | variantNoise | ~650 blocks | ~11.8k blocks |  |
| `biomesoplenty:fir_clearing` | 0.314% | variantNoise | ~650 blocks | ~11.6k blocks |  |
| `biomesoplenty:lush_savanna` | 0.316% | regionNoise | ~1.8k blocks | ~32.0k blocks |  |
| `biomesoplenty:bog` | 0.353% | regionNoise | ~1.8k blocks | ~30.3k blocks |  |
| `biomesoplenty:grassland` | 0.359% | regionNoise | ~1.8k blocks | ~30.0k blocks |  |
| `biomesoplenty:seasonal_forest` | 0.398% | variantNoise | ~650 blocks | ~10.3k blocks |  |
| `minecraft:grove` | 0.424% | variantNoise | ~650 blocks | ~10.0k blocks |  |
| `biomesoplenty:dryland` | 0.429% | variantNoise | ~650 blocks | ~9.9k blocks |  |
| `biomesoplenty:shrubland` | 0.431% | variantNoise | ~650 blocks | ~9.9k blocks |  |
| `biomesoplenty:volcanic_plains` | 0.433% | regionNoise | ~1.8k blocks | ~27.3k blocks |  |
| `biomesoplenty:maple_woods` | 0.476% | regionNoise | ~1.8k blocks | ~26.1k blocks |  |
| `biomesoplenty:dead_forest` | 0.477% | regionNoise | ~1.8k blocks | ~26.1k blocks |  |
| `minecraft:deep_frozen_ocean` | 0.485% | n/a | ~1.8k blocks | ~25.8k blocks |  |
| `minecraft:wooded_badlands` | 0.541% | variantNoise | ~650 blocks | ~8.8k blocks |  |
| `minecraft:old_growth_pine_taiga` | 0.551% | regionNoise | ~1.8k blocks | ~24.2k blocks |  |
| `minecraft:cold_ocean` | 0.577% | n/a | ~1.8k blocks | ~23.7k blocks |  |
| `biomesoplenty:coniferous_forest` | 0.601% | variantNoise | ~650 blocks | ~8.4k blocks |  |
| `biomesoplenty:scrubland` | 0.621% | variantNoise | ~650 blocks | ~8.3k blocks |  |
| `minecraft:old_growth_spruce_taiga` | 0.631% | variantNoise | ~650 blocks | ~8.2k blocks |  |
| `minecraft:birch_forest` | 0.722% | variantNoise | ~650 blocks | ~7.7k blocks |  |
| `biomesoplenty:mediterranean_forest` | 0.742% | regionNoise | ~1.8k blocks | ~20.9k blocks |  |
| `minecraft:jungle` | 0.792% | n/a | ~1.8k blocks | ~20.2k blocks |  |
| `minecraft:stony_peaks` | 0.806% | n/a | ~1.8k blocks | ~20.0k blocks |  |
| `minecraft:lukewarm_ocean` | 0.865% | n/a | ~1.8k blocks | ~19.4k blocks |  |
| `minecraft:dark_forest` | 0.954% | regionNoise | ~1.8k blocks | ~18.4k blocks |  |
| `biomesoplenty:volcano` | 0.956% | regionNoise | ~1.8k blocks | ~18.4k blocks |  |
| `minecraft:badlands` | 1.024% | variantNoise | ~650 blocks | ~6.4k blocks |  |
| `minecraft:snowy_taiga` | 1.028% | variantNoise | ~650 blocks | ~6.4k blocks |  |
| `minecraft:meadow` | 1.183% | variantNoise | ~650 blocks | ~6.0k blocks |  |
| `minecraft:ocean` | 1.305% | n/a | ~1.8k blocks | ~15.8k blocks |  |
| `minecraft:plains` | 1.884% | clearingNoise | ~260 blocks | ~1.9k blocks |  |
| `minecraft:desert` | 2.707% | n/a | ~1.8k blocks | ~10.9k blocks |  |
| `minecraft:savanna` | 2.965% | n/a | ~1.8k blocks | ~10.5k blocks |  |
| `minecraft:taiga` | 3.047% | regionNoise | ~1.8k blocks | ~10.3k blocks |  |
| `minecraft:sparse_jungle` | 3.477% | n/a | ~1.8k blocks | ~9.7k blocks |  |
| `minecraft:forest` | 3.803% | variantNoise | ~650 blocks | ~3.3k blocks |  |
| `minecraft:deep_cold_ocean` | 7.291% | n/a | ~1.8k blocks | ~6.7k blocks |  |
| `minecraft:deep_lukewarm_ocean` | 10.813% | n/a | ~1.8k blocks | ~5.5k blocks |  |
| `minecraft:deep_ocean` | 16.385% | n/a | ~1.8k blocks | ~4.4k blocks |  |
| `minecraft:warm_ocean` | 20.446% | n/a | ~1.8k blocks | ~4.0k blocks |  |

### 3e. Reachable climate ranges ("does it make sense where it's placed")

p5 / p50 / p95 of each variable among pixels where this biome actually won, so you can eyeball whether e.g. a biome literally named 'desert' is reachable under desert-like conditions. Biomes with 0 samples never won a single pixel.

| biome | n | tempC (p5/p50/p95) | precipMm (p5/p50/p95) | moisture (p5/p50/p95) | elevM (p5/p50/p95) | snowy % |
|---|---|---|---|---|---|---|
| `minecraft:plains` | 37,675 | -5.3/8.3/19.8 | 6/87/605 | 0.01/0.11/0.43 | 33/300/814 | 0.0% |
| `minecraft:sunflower_plains` | 1,791 | 6.4/15.6/21.9 | 35/668/1566 | 0.03/0.66/1.23 | 44/371/1441 | 0.0% |
| `minecraft:snowy_plains` | 2,840 | -10.1/-6.6/-1.5 | 164/348/1861 | 0.40/1.01/6.21 | 114/1166/2355 | 100.0% |
| `minecraft:ice_spikes` | 501 | -10.1/-9.0/-2.9 | 166/482/2193 | 0.49/1.46/7.85 | 164/1103/2352 | 100.0% |
| `minecraft:desert` | 54,145 | 13.9/24.1/29.4 | 7/100/229 | 0.00/0.06/0.13 | 35/340/1412 | 0.0% |
| `minecraft:swamp` | 4,772 | -2.3/12.7/27.2 | 911/1783/4445 | 0.89/1.78/5.44 | 15/105/190 | 5.6% |
| `minecraft:mangrove_swamp` | 270 | 20.2/23.5/25.7 | 1952/2614/5933 | 1.34/1.74/4.25 | 1/16/28 | 0.0% |
| `minecraft:forest` | 76,057 | -3.0/15.0/21.4 | 325/1202/2977 | 0.25/1.21/4.94 | 49/481/1822 | 7.3% |
| `minecraft:flower_forest` | 2,103 | 6.1/15.7/22.2 | 536/982/1694 | 0.46/0.86/1.29 | 49/422/1676 | 0.0% |
| `minecraft:birch_forest` | 14,438 | 12.4/16.4/19.7 | 288/949/2698 | 0.23/0.76/2.48 | 52/588/2029 | 0.0% |
| `minecraft:dark_forest` | 19,081 | -6.8/5.9/18.6 | 843/1640/3759 | 1.28/2.23/6.89 | 52/513/1871 | 20.9% |
| `minecraft:old_growth_birch_forest` | 2,796 | 12.4/15.8/19.6 | 1442/2145/4855 | 1.35/1.84/4.74 | 59/598/1879 | 0.0% |
| `minecraft:old_growth_pine_taiga` | 11,030 | -1.3/4.0/11.0 | 609/1259/2938 | 1.14/1.83/5.43 | 39/389/1690 | 0.0% |
| `minecraft:old_growth_spruce_taiga` | 12,614 | -1.0/4.2/10.8 | 665/1470/3209 | 1.05/2.20/6.14 | 49/462/3426 | 0.0% |
| `minecraft:taiga` | 60,933 | -1.5/4.3/11.2 | 163/559/2123 | 0.24/0.85/3.39 | 41/413/2608 | 0.0% |
| `minecraft:snowy_taiga` | 20,555 | -10.0/-4.5/-1.0 | 295/692/2500 | 0.71/1.86/7.66 | 108/991/3662 | 99.9% |
| `minecraft:savanna` | 59,297 | 20.7/24.7/29.7 | 32/382/1155 | 0.02/0.19/0.63 | 37/324/1143 | 0.0% |
| `minecraft:savanna_plateau` | 5,257 | 20.2/22.8/25.6 | 323/537/906 | 0.20/0.31/0.49 | 921/1181/2626 | 0.0% |
| `minecraft:windswept_hills` | 2,661 | -1.6/10.5/19.9 | 11/260/2293 | 0.01/0.26/2.62 | 2582/5088/5757 | 0.0% |
| `minecraft:windswept_gravelly_hills` | 500 | -4.4/4.4/19.3 | 7/81/542 | 0.01/0.12/0.53 | 2654/4912/5707 | 0.0% |
| `minecraft:windswept_forest` | 1,724 | -0.3/8.7/21.8 | 191/684/2557 | 0.24/0.77/3.38 | 2564/4627/4963 | 0.0% |
| `minecraft:windswept_savanna` | 2,850 | 18.8/23.6/29.1 | 25/390/1075 | 0.01/0.22/0.58 | 55/915/5283 | 0.0% |
| `minecraft:jungle` | 15,848 | 22.4/26.6/30.3 | 1486/2027/4697 | 0.82/1.13/3.01 | 25/240/1079 | 0.0% |
| `minecraft:sparse_jungle` | 69,543 | 20.8/24.7/28.9 | 424/1124/2210 | 0.24/0.63/1.35 | 36/327/1230 | 0.0% |
| `minecraft:bamboo_jungle` | 2,269 | 19.4/23.9/29.6 | 1913/2656/5844 | 1.32/1.72/3.97 | 50/411/1711 | 0.0% |
| `minecraft:badlands` | 20,477 | 21.3/26.6/30.7 | 24/369/797 | 0.01/0.19/0.38 | 22/216/903 | 0.0% |
| `minecraft:eroded_badlands` | 2,385 | 20.6/24.8/29.6 | 20/306/632 | 0.01/0.16/0.33 | 29/295/1170 | 0.0% |
| `minecraft:wooded_badlands` | 10,818 | 20.8/25.1/29.9 | 12/200/432 | 0.01/0.10/0.20 | 30/284/1174 | 0.0% |
| `minecraft:meadow` | 23,668 | -6.6/14.0/24.7 | 9/152/1356 | 0.01/0.14/1.13 | 923/1281/2410 | 0.0% |
| `minecraft:cherry_grove` | 2,192 | 9.1/15.4/18.3 | 636/1090/1637 | 0.61/0.93/1.32 | 610/1419/4275 | 0.0% |
| `minecraft:grove` | 8,487 | -10.1/-9.6/-1.4 | 206/719/2571 | 0.55/2.13/8.82 | 2635/4753/5714 | 98.5% |
| `minecraft:snowy_slopes` | 1,970 | -10.1/-10.0/-5.3 | 10/187/1626 | 0.03/0.56/5.60 | 2559/3674/4935 | 54.2% |
| `minecraft:frozen_peaks` | 1,781 | -10.1/-9.9/-5.2 | 11/183/1536 | 0.03/0.55/5.27 | 2412/5333/5790 | 55.3% |
| `minecraft:jagged_peaks` | 153 | -10.1/-9.9/-3.3 | 14/315/2262 | 0.04/0.93/7.60 | 4243/5115/5673 | 71.2% |
| `minecraft:stony_peaks` | 16,125 | -1.4/19.7/28.9 | 17/329/1267 | 0.01/0.24/1.22 | 38/380/1793 | 0.0% |
| `minecraft:mushroom_fields` | 66 | 11.4/16.4/23.5 | 978/1534/2783 | 0.87/1.20/2.58 | 23/160/365 | 0.0% |
| `minecraft:pale_garden` | 5,881 | 5.7/11.6/18.9 | 751/1356/2303 | 0.87/1.35/2.23 | 33/292/651 | 0.0% |
| `minecraft:river` | 0 | _never won any pixel_ | | | | |
| `minecraft:frozen_river` | 0 | _never won any pixel_ | | | | |
| `minecraft:beach` | 775 | 4.7/20.5/29.9 | 39/545/2177 | 0.03/0.37/1.93 | 1/10/17 | 0.0% |
| `minecraft:warm_ocean` | 408,912 | 26.2/27.5/31.2 | 38/587/2416 | 0.02/0.28/1.31 | -5642/-4158/-99 | 0.0% |
| `minecraft:lukewarm_ocean` | 17,302 | 20.4/24.0/25.9 | 42/579/2435 | 0.02/0.33/1.55 | -216/-58/-4 | 0.0% |
| `minecraft:deep_lukewarm_ocean` | 216,267 | 20.5/24.0/25.9 | 38/587/2423 | 0.02/0.34/1.55 | -5665/-4272/-1499 | 0.0% |
| `minecraft:ocean` | 26,100 | 5.8/12.4/19.3 | 39/583/2424 | 0.04/0.56/2.70 | -216/-57/-4 | 0.0% |
| `minecraft:deep_ocean` | 327,702 | 5.8/12.4/19.3 | 39/587/2427 | 0.04/0.56/2.69 | -5666/-4272/-1495 | 0.0% |
| `minecraft:cold_ocean` | 11,543 | -3.1/1.5/4.7 | 39/590/2448 | 0.07/1.05/5.03 | -215/-57/-4 | 11.5% |
| `minecraft:deep_cold_ocean` | 145,811 | -3.1/1.5/4.7 | 39/589/2438 | 0.07/1.05/4.93 | -5670/-4270/-1509 | 11.2% |
| `minecraft:frozen_ocean` | 731 | -7.4/-6.2/-5.1 | 52/585/2171 | 0.16/1.74/7.14 | -214/-60/-4 | 83.0% |
| `minecraft:deep_frozen_ocean` | 9,698 | -7.4/-6.2/-5.1 | 37/587/2409 | 0.10/1.71/7.81 | -5656/-4272/-1509 | 81.7% |
| `minecraft:stony_shore` | 283 | 0.7/23.3/30.0 | 44/544/2640 | 0.03/0.37/2.78 | 1/9/17 | 1.8% |
| `minecraft:snowy_beach` | 139 | -6.1/-1.5/0.8 | 50/558/2915 | 0.10/1.20/6.86 | 1/9/17 | 33.1% |
| `minecraft:lush_caves` | 0 | _never won any pixel_ | | | | |
| `minecraft:dripstone_caves` | 0 | _never won any pixel_ | | | | |
| `minecraft:deep_dark` | 0 | _never won any pixel_ | | | | |
| `minecraft:nether_wastes` | 0 | _never won any pixel_ | | | | |
| `minecraft:crimson_forest` | 0 | _never won any pixel_ | | | | |
| `minecraft:warped_forest` | 0 | _never won any pixel_ | | | | |
| `minecraft:soul_sand_valley` | 0 | _never won any pixel_ | | | | |
| `minecraft:the_end` | 0 | _never won any pixel_ | | | | |
| `minecraft:end_highlands` | 0 | _never won any pixel_ | | | | |
| `minecraft:end_midlands` | 0 | _never won any pixel_ | | | | |
| `minecraft:small_end_islands` | 0 | _never won any pixel_ | | | | |
| `minecraft:end_barrens` | 0 | _never won any pixel_ | | | | |
| `minecraft:the_void` | 0 | _never won any pixel_ | | | | |
| `minecraft:basalt_deltas` | 32 | 0.4/8.0/13.6 | 4/58/285 | 0.00/0.08/0.28 | 79/422/1316 | 0.0% |
| `biomesoplenty:bayou` | 4,229 | 20.4/23.5/25.7 | 1269/1739/3904 | 0.82/1.09/2.66 | 63/395/1144 | 0.0% |
| `biomesoplenty:bog` | 7,059 | -1.3/4.0/11.2 | 510/1092/2768 | 0.86/1.59/4.91 | 44/402/1665 | 0.0% |
| `biomesoplenty:coniferous_forest` | 12,016 | -0.7/4.4/9.7 | 338/555/1163 | 0.53/0.80/1.61 | 46/442/3631 | 0.0% |
| `biomesoplenty:dead_forest` | 9,546 | 4.1/11.5/20.7 | 190/338/476 | 0.21/0.31/0.46 | 40/382/1665 | 0.0% |
| `biomesoplenty:dryland` | 8,577 | 17.4/25.7/29.2 | 196/302/418 | 0.12/0.16/0.20 | 37/346/1536 | 0.0% |
| `biomesoplenty:grassland` | 7,180 | 9.7/19.5/23.7 | 345/562/866 | 0.31/0.39/0.50 | 53/496/1595 | 0.0% |
| `biomesoplenty:highland` | 18 | -4.6/1.3/3.1 | 97/161/2276 | 0.28/0.46/6.59 | 2568/3517/4437 | 0.0% |
| `biomesoplenty:lavender_field` | 1,564 | 14.7/19.7/23.7 | 444/615/888 | 0.36/0.42/0.54 | 48/505/1616 | 0.0% |
| `biomesoplenty:lush_desert` | 3,302 | 19.2/25.0/28.9 | 267/450/915 | 0.16/0.24/0.47 | 31/270/1000 | 0.0% |
| `biomesoplenty:maple_woods` | 9,520 | 2.6/8.2/14.3 | 344/545/925 | 0.48/0.63/0.95 | 40/395/2463 | 0.0% |
| `biomesoplenty:marsh` | 2,428 | 9.4/19.9/23.8 | 824/1374/1917 | 0.81/1.00/1.27 | 41/316/643 | 0.0% |
| `biomesoplenty:moor` | 6,046 | -0.9/5.4/12.8 | 186/327/617 | 0.31/0.42/0.84 | 38/388/1717 | 0.5% |
| `biomesoplenty:mystic_grove` | 1,561 | 13.0/18.7/23.7 | 840/1268/1831 | 0.72/0.94/1.26 | 41/426/1719 | 0.0% |
| `biomesoplenty:ominous_woods` | 1,763 | 3.5/8.8/15.4 | 570/944/1492 | 0.82/1.07/1.44 | 40/402/1757 | 0.0% |
| `biomesoplenty:orchard` | 5,066 | 13.9/19.3/23.7 | 411/588/834 | 0.33/0.41/0.49 | 42/408/1769 | 0.0% |
| `biomesoplenty:prairie` | 3,241 | 13.0/19.4/25.6 | 181/271/394 | 0.15/0.18/0.20 | 49/426/1617 | 0.0% |
| `biomesoplenty:rainforest` | 2,227 | 20.5/24.7/29.5 | 1990/2646/5740 | 1.26/1.62/3.82 | 38/308/1074 | 0.0% |
| `biomesoplenty:redwood_forest` | 2,443 | 8.8/16.2/20.6 | 714/1072/1463 | 0.81/0.89/0.99 | 177/590/1435 | 0.0% |
| `biomesoplenty:wasteland` | 1,953 | 24.5/27.0/30.6 | 3/34/102 | 0.00/0.02/0.05 | 18/167/567 | 0.0% |
| `biomesoplenty:woodland` | 4,053 | 8.9/15.3/19.6 | 304/486/720 | 0.31/0.39/0.49 | 52/564/2563 | 0.0% |
| `biomesoplenty:tundra` | 1,515 | -10.1/-6.0/0.1 | 46/299/1811 | 0.09/0.87/6.06 | 138/1189/4408 | 87.9% |
| `biomesoplenty:cold_desert` | 1,128 | -7.6/-2.8/9.4 | 4/34/131 | 0.01/0.08/0.19 | 56/929/3724 | 0.0% |
| `biomesoplenty:snowy_coniferous_forest` | 5,264 | -10.1/-5.4/-1.0 | 211/442/1858 | 0.52/1.18/5.83 | 142/1313/4316 | 100.0% |
| `biomesoplenty:snowy_maple_woods` | 1,591 | -8.0/-3.6/-0.9 | 172/357/1027 | 0.39/0.82/2.74 | 64/660/2103 | 100.0% |
| `biomesoplenty:crag` | 1,678 | -2.0/10.9/19.3 | 119/413/1548 | 0.17/0.39/2.06 | 40/443/2264 | 0.0% |
| `biomesoplenty:jade_cliffs` | 1,620 | 13.5/24.4/29.0 | 439/703/1774 | 0.31/0.41/1.20 | 30/382/1710 | 0.0% |
| `biomesoplenty:wasteland_steppe` | 3,552 | 4.1/21.7/28.7 | 10/163/523 | 0.01/0.12/0.28 | 41/444/3904 | 0.0% |
| `biomesoplenty:tropics` | 3,586 | 26.1/27.3/30.8 | 1787/2302/3156 | 1.02/1.24/1.83 | 30/278/1244 | 0.0% |
| `biomesoplenty:jacaranda_glade` | 3,131 | 18.8/23.7/25.8 | 584/937/1374 | 0.37/0.56/0.78 | 48/389/1369 | 0.0% |
| `biomesoplenty:mediterranean_forest` | 14,840 | 20.3/25.4/29.1 | 362/537/802 | 0.21/0.29/0.40 | 26/251/911 | 0.0% |
| `biomesoplenty:lush_savanna` | 6,310 | 22.4/25.3/28.8 | 581/770/1052 | 0.36/0.42/0.50 | 29/267/834 | 0.0% |
| `biomesoplenty:seasonal_forest` | 7,952 | 2.8/9.2/14.6 | 355/553/920 | 0.47/0.63/0.87 | 38/400/2474 | 0.0% |
| `biomesoplenty:aspen_glade` | 1,866 | 2.8/9.8/14.9 | 292/495/921 | 0.35/0.49/1.02 | 46/492/2758 | 0.0% |
| `biomesoplenty:old_growth_woodland` | 1,540 | 8.5/14.6/19.6 | 447/623/898 | 0.50/0.55/0.60 | 53/517/1796 | 0.0% |
| `biomesoplenty:muskeg` | 2,719 | -1.5/3.0/7.5 | 277/430/625 | 0.52/0.66/0.82 | 38/361/1586 | 0.0% |
| `biomesoplenty:fir_clearing` | 6,285 | -2.9/3.5/7.8 | 95/203/414 | 0.16/0.31/0.48 | 43/449/3328 | 0.0% |
| `biomesoplenty:snowy_fir_clearing` | 3,646 | -10.1/-8.1/-1.6 | 166/478/2272 | 0.41/1.37/7.45 | 281/4614/5705 | 98.4% |
| `biomesoplenty:snowblossom_grove` | 4,768 | -7.7/-3.4/-0.7 | 264/807/2584 | 0.61/1.99/7.39 | 60/650/2073 | 100.0% |
| `biomesoplenty:origin_valley` | 1,672 | 8.9/15.3/19.6 | 379/616/1026 | 0.36/0.52/0.77 | 31/282/783 | 0.0% |
| `biomesoplenty:wintry_origin_valley` | 3,773 | -10.0/-4.8/-1.3 | 175/374/1388 | 0.42/0.93/4.15 | 89/715/1388 | 100.0% |
| `biomesoplenty:auroral_garden` | 682 | -10.1/-9.4/-2.3 | 22/287/1711 | 0.07/0.83/5.84 | 220/2556/4436 | 76.2% |
| `biomesoplenty:volcano` | 19,128 | 26.1/27.5/31.6 | 432/811/1495 | 0.21/0.40/0.75 | 30/281/1256 | 0.1% |
| `biomesoplenty:wetland` | 2,680 | -1.2/4.0/10.9 | 458/669/1114 | 0.82/1.01/1.35 | 29/248/619 | 2.4% |
| `biomesoplenty:fungal_jungle` | 2,754 | 22.5/25.2/27.4 | 2124/2722/5905 | 1.33/1.68/3.93 | 51/434/1695 | 0.0% |
| `biomesoplenty:pasture` | 2,294 | 8.5/13.1/17.6 | 426/631/982 | 0.42/0.60/0.78 | 38/432/1873 | 0.0% |
| `biomesoplenty:field` | 4,166 | 9.0/16.0/19.6 | 343/518/764 | 0.36/0.41/0.50 | 44/497/1805 | 0.0% |
| `biomesoplenty:forested_field` | 3,406 | 8.8/15.2/17.7 | 409/631/1005 | 0.41/0.56/0.77 | 43/447/1902 | 0.0% |
| `biomesoplenty:overgrown_greens` | 2,914 | 10.4/14.1/17.6 | 509/726/1156 | 0.51/0.65/1.03 | 48/467/1925 | 0.0% |
| `biomesoplenty:shrubland` | 8,612 | 16.7/24.5/27.5 | 328/558/935 | 0.21/0.31/0.48 | 31/296/1188 | 0.0% |
| `biomesoplenty:scrubland` | 12,412 | 19.9/25.8/29.2 | 292/511/835 | 0.16/0.27/0.43 | 38/358/1759 | 0.0% |
| `biomesoplenty:rocky_shrubland` | 3,690 | 16.0/24.5/27.5 | 196/506/906 | 0.14/0.29/0.48 | 49/448/4259 | 0.0% |
| `biomesoplenty:floodplain` | 4,394 | 13.5/24.3/28.6 | 998/1547/2113 | 0.81/0.96/1.25 | 33/294/789 | 0.0% |
| `biomesoplenty:pumpkin_patch` | 1,860 | 5.5/9.5/14.4 | 405/576/857 | 0.51/0.64/0.78 | 35/414/1910 | 0.0% |
| `biomesoplenty:old_growth_dead_forest` | 3,868 | 4.6/14.5/21.4 | 191/423/767 | 0.21/0.37/0.53 | 37/401/1697 | 0.0% |
| `biomesoplenty:rocky_rainforest` | 4,299 | 18.7/23.4/28.7 | 1434/2099/4711 | 1.01/1.29/3.29 | 41/382/2693 | 0.0% |
| `biomesoplenty:volcanic_plains` | 8,667 | 22.6/26.2/30.6 | 382/609/1068 | 0.21/0.31/0.50 | 39/355/1708 | 0.1% |
| `biomesoplenty:hot_springs` | 150 | -0.2/5.2/9.6 | 296/797/2698 | 0.43/1.10/5.21 | 2545/3178/4375 | 0.0% |
| `biomesoplenty:dune_beach` | 675 | 19.4/26.4/30.8 | 44/622/2526 | 0.02/0.32/1.65 | 1/10/17 | 0.0% |
| `biomesoplenty:gravel_beach` | 273 | 1.6/6.3/11.5 | 44/591/2356 | 0.06/0.73/3.38 | 1/9/17 | 0.0% |

### 3f. Rule bottleneck diagnostics

Per-rule joint pass rate vs. each individual condition's own pass rate (tightest first) -- the fastest way to spot which single condition is strangling a rule in a compounding-narrow-AND case. Showing the 20 rules with the lowest nonzero joint pass rate.

- `minecraft:meadow` (zone=mountain, rarity=1000.0): joint pass rate 0.000%, tightest condition: `elevationM >= 4600` (0.644%)
  - all conditions: elevationM >= 4600 (0.644%), -5 <= temperatureC <= 3 (10.808%), variantNoise < -0.12 (27.036%), treeCoverage <= 0.01 (27.476%), moisture >= 0.4 (54.018%), slope <= 0.6 (90.793%), snowy == False (95.433%), bareSlope == False (96.650%)
- `minecraft:cherry_grove` (zone=lowland, rarity=10.0): joint pass rate 0.000%, tightest condition: `900 <= elevationM <= 1000` (1.229%)
  - all conditions: 900 <= elevationM <= 1000 (1.229%), 12 <= temperatureC <= 18.5 (13.728%), 0.58 <= moisture <= 0.9 (14.263%), cherryNoise > 0.15 (22.381%), 1100.0 <= precipitationMm <= 2600 (22.636%), 0.3 <= treeCoverage <= 0.7 (45.114%), slope <= 0.52 (87.015%)
- `biomesoplenty:highland` (zone=mountain, rarity=1000.0): joint pass rate 0.000%, tightest condition: `2500 <= elevationM <= 3600` (0.865%)
  - all conditions: 2500 <= elevationM <= 3600 (0.865%), 3 <= temperatureC <= 10 (14.705%), variantNoise > 0.12 (26.964%), treeCoverage <= 0.01 (27.476%), moisture >= 0.25 (69.097%), snowy == False (95.433%), bareSlope == False (96.650%)
- `biomesoplenty:highland` (zone=mountain, rarity=1000.0): joint pass rate 0.000%, tightest condition: `3600 <= elevationM <= 4600` (0.517%)
  - all conditions: 3600 <= elevationM <= 4600 (0.517%), 3 <= temperatureC <= 10 (14.705%), variantNoise > 0.12 (26.964%), treeCoverage <= 0.01 (27.476%), moisture >= 0.25 (69.097%), snowy == False (95.433%), bareSlope == False (96.650%)
- `biomesoplenty:moor` (zone=mountain, rarity=1000.0): joint pass rate 0.000%, tightest condition: `2500 <= elevationM <= 3600` (0.865%)
  - all conditions: 2500 <= elevationM <= 3600 (0.865%), 3 <= temperatureC <= 10 (14.705%), variantNoise < -0.12 (27.036%), treeCoverage <= 0.01 (27.476%), moisture >= 0.4 (54.018%), snowy == False (95.433%), bareSlope == False (96.650%)
- `minecraft:meadow` (zone=mountain, rarity=2.0): joint pass rate 0.000%, tightest condition: `3600 <= elevationM <= 4600` (0.517%)
  - all conditions: 3600 <= elevationM <= 4600 (0.517%), 3 <= temperatureC <= 10 (14.705%), treeCoverage <= 0.01 (27.476%), moisture >= 0.4 (54.018%), snowy == False (95.433%), bareSlope == False (96.650%)
- `minecraft:meadow` (zone=mountain, rarity=2.0): joint pass rate 0.000%, tightest condition: `2500 <= elevationM <= 3600` (0.865%)
  - all conditions: 2500 <= elevationM <= 3600 (0.865%), 3 <= temperatureC <= 10 (14.705%), treeCoverage <= 0.01 (27.476%), moisture >= 0.4 (54.018%), snowy == False (95.433%), bareSlope == False (96.650%)
- `minecraft:cherry_grove` (zone=lowland, rarity=10.0): joint pass rate 0.000%, tightest condition: `cherryNoise > 0.29` (7.169%)
  - all conditions: cherryNoise > 0.29 (7.169%), 12 <= temperatureC <= 18.5 (13.728%), 0.58 <= moisture <= 0.9 (14.263%), elevationM >= 560 (15.934%), 1100.0 <= precipitationMm <= 2600 (22.636%), 0.3 <= treeCoverage <= 0.7 (45.114%), slope <= 0.52 (87.015%), elevationM <= 900 (89.690%)
- `biomesoplenty:highland` (zone=mountain, rarity=1000.0): joint pass rate 0.000%, tightest condition: `2500 <= elevationM <= 3600` (0.865%)
  - all conditions: 2500 <= elevationM <= 3600 (0.865%), -5 <= temperatureC <= 3 (10.808%), variantNoise > 0.12 (26.964%), treeCoverage <= 0.01 (27.476%), moisture >= 0.25 (69.097%), snowy == False (95.433%), bareSlope == False (96.650%)
- `biomesoplenty:highland` (zone=mountain, rarity=1000.0): joint pass rate 0.000%, tightest condition: `3600 <= elevationM <= 4600` (0.517%)
  - all conditions: 3600 <= elevationM <= 4600 (0.517%), -5 <= temperatureC <= 3 (10.808%), variantNoise > 0.12 (26.964%), treeCoverage <= 0.01 (27.476%), moisture >= 0.25 (69.097%), snowy == False (95.433%), bareSlope == False (96.650%)
- `minecraft:snowy_taiga` (zone=mountain, rarity=1000.0): joint pass rate 0.001%, tightest condition: `3600 <= elevationM <= 4600` (0.517%)
  - all conditions: 3600 <= elevationM <= 4600 (0.517%), temperatureC < -5 (2.522%), variantNoise < -0.12 (27.036%), 0.3 <= treeCoverage <= 0.7 (45.114%), snowy == False (95.433%)
- `minecraft:cherry_grove` (zone=lowland, rarity=10.0): joint pass rate 0.001%, tightest condition: `900 <= elevationM <= 1000` (1.229%)
  - all conditions: 900 <= elevationM <= 1000 (1.229%), 0.9001 <= moisture <= 1.35 (10.862%), 12 <= temperatureC <= 18.5 (13.728%), treeCoverage >= 0.95 (14.795%), 1100.0 <= precipitationMm <= 2600 (22.636%), cherryNoise > 0.11 (28.688%), slope <= 0.52 (87.015%)
- `minecraft:cherry_grove` (zone=lowland, rarity=10.0): joint pass rate 0.001%, tightest condition: `900 <= elevationM <= 1000` (1.229%)
  - all conditions: 900 <= elevationM <= 1000 (1.229%), 12 <= temperatureC <= 18.5 (13.728%), 0.58 <= moisture <= 0.9 (14.263%), cherryNoise > 0.15 (22.381%), 1100.0 <= precipitationMm <= 2600 (22.636%), treeCoverage >= 0.8 (27.410%), slope <= 0.52 (87.015%)
- `minecraft:meadow` (zone=mountain, rarity=2.0): joint pass rate 0.001%, tightest condition: `3600 <= elevationM <= 4600` (0.517%)
  - all conditions: 3600 <= elevationM <= 4600 (0.517%), -5 <= temperatureC <= 3 (10.808%), treeCoverage <= 0.01 (27.476%), moisture >= 0.4 (54.018%), snowy == False (95.433%), bareSlope == False (96.650%)
- `minecraft:snowy_taiga` (zone=mountain, rarity=1000.0): joint pass rate 0.001%, tightest condition: `2500 <= elevationM <= 3600` (0.865%)
  - all conditions: 2500 <= elevationM <= 3600 (0.865%), temperatureC < -5 (2.522%), variantNoise < -0.12 (27.036%), 0.3 <= treeCoverage <= 0.7 (45.114%), snowy == False (95.433%)
- `minecraft:cherry_grove` (zone=lowland, rarity=10.0): joint pass rate 0.001%, tightest condition: `cherryNoise > 0.29` (7.169%)
  - all conditions: cherryNoise > 0.29 (7.169%), 12 <= temperatureC <= 18.5 (13.728%), 0.58 <= moisture <= 0.9 (14.263%), elevationM >= 560 (15.934%), 1100.0 <= precipitationMm <= 2600 (22.636%), treeCoverage >= 0.8 (27.410%), slope <= 0.52 (87.015%), elevationM <= 900 (89.690%)
- `biomesoplenty:tundra` (zone=mountain, rarity=1000.0): joint pass rate 0.001%, tightest condition: `elevationM >= 4600` (0.644%)
  - all conditions: elevationM >= 4600 (0.644%), 3 <= temperatureC <= 10 (14.705%), variantNoise > 0.12 (26.964%), treeCoverage <= 0.01 (27.476%), snowy == False (95.433%), bareSlope == False (96.650%)
- `biomesoplenty:snowy_fir_clearing` (zone=mountain, rarity=1000.0): joint pass rate 0.001%, tightest condition: `2500 <= elevationM <= 3600` (0.865%)
  - all conditions: 2500 <= elevationM <= 3600 (0.865%), temperatureC < -5 (2.522%), variantNoise > 0.12 (26.964%), 0.3 <= treeCoverage <= 0.4 (30.630%), snowy == False (95.433%)
- `minecraft:meadow` (zone=mountain, rarity=2.0): joint pass rate 0.001%, tightest condition: `2500 <= elevationM <= 3600` (0.865%)
  - all conditions: 2500 <= elevationM <= 3600 (0.865%), -5 <= temperatureC <= 3 (10.808%), treeCoverage <= 0.01 (27.476%), moisture >= 0.4 (54.018%), snowy == False (95.433%), bareSlope == False (96.650%)
- `minecraft:cherry_grove` (zone=lowland, rarity=10.0): joint pass rate 0.001%, tightest condition: `900 <= elevationM <= 1000` (1.229%)
  - all conditions: 900 <= elevationM <= 1000 (1.229%), 0.9001 <= moisture <= 1.35 (10.862%), 12 <= temperatureC <= 18.5 (13.728%), cherryNoise > 0.14 (23.885%), treeCoverage >= 0.8 (27.410%), 360 <= precipitationMm <= 1100 (43.332%), slope <= 0.52 (87.015%)

**45 rule(s) had a joint pass rate of exactly 0 in this sample** (either genuinely dead per the static validators above, or just extremely rare -- increase `--min-samples` to tell the two apart):

- `minecraft:plains` (zone=lowland, rarity=1.0), tightest: `12 <= temperatureC <= 20.0`
- `minecraft:flower_forest` (zone=lowland, rarity=2.252), tightest: `flowerNoise > 0.3256`
- `minecraft:flower_forest` (zone=lowland, rarity=2.252), tightest: `flowerNoise > 0.3256`
- `minecraft:flower_forest` (zone=lowland, rarity=2.252), tightest: `1.1201 <= moisture <= 1.35`
- `minecraft:flower_forest` (zone=lowland, rarity=2.252), tightest: `variantNoise > 0.22`
- `minecraft:flower_forest` (zone=lowland, rarity=2.252), tightest: `flowerNoise > 0.3256`
- `minecraft:taiga` (zone=lowland, rarity=1.563), tightest: `treeCoverage >= 0.95`
- `minecraft:snowy_taiga` (zone=mountain, rarity=2.0), tightest: `2500 <= elevationM <= 3600`
- `minecraft:snowy_taiga` (zone=mountain, rarity=2.0), tightest: `3600 <= elevationM <= 4600`
- `minecraft:meadow` (zone=mountain, rarity=1000.0), tightest: `elevationM >= 4600`
- `minecraft:meadow` (zone=mountain, rarity=2.0), tightest: `10 <= temperatureC <= 18`
- `minecraft:cherry_grove` (zone=lowland, rarity=10.0), tightest: `900 <= elevationM <= 1000`
- `minecraft:cherry_grove` (zone=lowland, rarity=10.0), tightest: `900 <= elevationM <= 1000`
- `minecraft:cherry_grove` (zone=lowland, rarity=10.0), tightest: `elevationM > 1000`
- `minecraft:cherry_grove` (zone=lowland, rarity=10.0), tightest: `elevationM > 1000`
- `minecraft:cherry_grove` (zone=lowland, rarity=10.0), tightest: `cherryNoise > 0.28`
- `minecraft:cherry_grove` (zone=lowland, rarity=10.0), tightest: `cherryNoise > 0.25`
- `minecraft:cherry_grove` (zone=lowland, rarity=10.0), tightest: `900 <= elevationM <= 1000`
- `minecraft:cherry_grove` (zone=lowland, rarity=10.0), tightest: `900 <= elevationM <= 1000`
- `minecraft:cherry_grove` (zone=lowland, rarity=10.0), tightest: `900 <= elevationM <= 1000`
- `minecraft:cherry_grove` (zone=lowland, rarity=10.0), tightest: `cherryNoise > 0.32`
- `minecraft:cherry_grove` (zone=lowland, rarity=10.0), tightest: `cherryNoise > 0.28`
- `minecraft:grove` (zone=mountain, rarity=1.5), tightest: `2500 <= elevationM <= 3600`
- `minecraft:grove` (zone=mountain, rarity=1.5), tightest: `3600 <= elevationM <= 4600`
- `minecraft:grove` (zone=mountain, rarity=1000.0), tightest: `2500 <= elevationM <= 3600`
- `minecraft:grove` (zone=mountain, rarity=1000.0), tightest: `3600 <= elevationM <= 4600`
- `minecraft:pale_garden` (zone=lowland, rarity=1.755), tightest: `paleNoise > 0.34`
- `minecraft:pale_garden` (zone=lowland, rarity=1.755), tightest: `paleNoise > 0.3`
- `minecraft:pale_garden` (zone=lowland, rarity=1.755), tightest: `paleNoise > 0.3`
- `minecraft:pale_garden` (zone=lowland, rarity=1.755), tightest: `paleNoise > 0.26`

### 3g. Low joint pass rate (individually valid, compounds to near-invisible)

Rules where every condition is individually satisfiable and none trip the structural discreteness/noise-ceiling checks in section 1, but the AND of all of them together is so restrictive the biome is effectively invisible in normal play. Different failure mode from section 1's dead conditions: nothing here is broken, several moderately-narrow conditions are just compounding multiplicatively. Run with `--fix` to widen the tightest 1-2 conditions per rule toward `--fix-target-rate` (default 2%), re-simulated against real Monte Carlo samples rather than an independence assumption -- see section 2 for what was widened, if `--fix` was passed.

**247 rule(s)** below 0.500%:

- `biomesoplenty:aspen_glade` (zone=lowland, rarity=5.79): This rule's conditions are all individually satisfiable, but their conjunction only matches 0.4972% of sampled climate -- below the 0.50% bar. Tightest single condition: '2 <= temperatureC <= 15' (26.196% alone), but no single condition is broken; it's the AND of several moderately-narrow conditions compounding multiplicatively. Full condition list: 2 <= temperatureC <= 15 (26.196%), 0.45 <= moisture <= 1.1 (28.375%), 0.34 <= treeCoverage <= 0.36 (30.630%), -0.0967 <= regionNoise <= 0.0967 (33.371%), snowy == False (95.433%).
- `biomesoplenty:aspen_glade` (zone=mountain, rarity=1000.0): This rule's conditions are all individually satisfiable, but their conjunction only matches 0.0125% of sampled climate -- below the 0.50% bar. Tightest single condition: '2500 <= elevationM <= 3600' (0.865% alone), but no single condition is broken; it's the AND of several moderately-narrow conditions compounding multiplicatively. Full condition list: 2500 <= elevationM <= 3600 (0.865%), 10 <= temperatureC <= 18 (16.484%), variantNoise < -0.12 (27.036%), 0.3 <= treeCoverage <= 0.4 (30.630%), snowy == False (95.433%).
- `biomesoplenty:auroral_garden` (zone=lowland, rarity=10.0): This rule's conditions are all individually satisfiable, but their conjunction only matches 0.0772% of sampled climate -- below the 0.50% bar. Tightest single condition: 'snowy == True' (4.567% alone), but no single condition is broken; it's the AND of several moderately-narrow conditions compounding multiplicatively. Full condition list: snowy == True (4.567%), paleNoise > 0.3 (6.508%), 0.0 <= treeCoverage <= 0.35 (58.106%).
- `biomesoplenty:auroral_garden` (zone=mountain, rarity=10.0): This rule's conditions are all individually satisfiable, but their conjunction only matches 0.0067% of sampled climate -- below the 0.50% bar. Tightest single condition: '2500 <= elevationM <= 3600' (0.865% alone), but no single condition is broken; it's the AND of several moderately-narrow conditions compounding multiplicatively. Full condition list: 2500 <= elevationM <= 3600 (0.865%), snowy == True (4.567%), paleNoise > 0.15 (22.415%), treeCoverage <= 0.01 (27.476%), slope <= 0.9 (97.481%).
- `biomesoplenty:auroral_garden` (zone=mountain, rarity=10.0): This rule's conditions are all individually satisfiable, but their conjunction only matches 0.0058% of sampled climate -- below the 0.50% bar. Tightest single condition: '2500 <= elevationM <= 3600' (0.865% alone), but no single condition is broken; it's the AND of several moderately-narrow conditions compounding multiplicatively. Full condition list: 2500 <= elevationM <= 3600 (0.865%), temperatureC < -5 (2.522%), paleNoise > 0.15 (22.415%), treeCoverage <= 0.01 (27.476%), snowy == False (95.433%), slope <= 0.9 (97.481%).
- `biomesoplenty:auroral_garden` (zone=mountain, rarity=10.0): This rule's conditions are all individually satisfiable, but their conjunction only matches 0.0062% of sampled climate -- below the 0.50% bar. Tightest single condition: '3600 <= elevationM <= 4600' (0.517% alone), but no single condition is broken; it's the AND of several moderately-narrow conditions compounding multiplicatively. Full condition list: 3600 <= elevationM <= 4600 (0.517%), snowy == True (4.567%), paleNoise > 0.15 (22.415%), treeCoverage <= 0.01 (27.476%), slope <= 0.9 (97.481%).
- `biomesoplenty:auroral_garden` (zone=mountain, rarity=10.0): This rule's conditions are all individually satisfiable, but their conjunction only matches 0.0051% of sampled climate -- below the 0.50% bar. Tightest single condition: '3600 <= elevationM <= 4600' (0.517% alone), but no single condition is broken; it's the AND of several moderately-narrow conditions compounding multiplicatively. Full condition list: 3600 <= elevationM <= 4600 (0.517%), temperatureC < -5 (2.522%), paleNoise > 0.15 (22.415%), treeCoverage <= 0.01 (27.476%), snowy == False (95.433%), slope <= 0.9 (97.481%).
- `biomesoplenty:cold_desert` (zone=lowland, rarity=10.0): This rule's conditions are all individually satisfiable, but their conjunction only matches 0.0978% of sampled climate -- below the 0.50% bar. Tightest single condition: '-25 <= temperatureC <= -2' (5.095% alone), but no single condition is broken; it's the AND of several moderately-narrow conditions compounding multiplicatively. Full condition list: -25 <= temperatureC <= -2 (5.095%), precipitationMm <= 150 (14.065%), moisture <= 0.2 (24.982%), treeCoverage <= 0.02 (27.476%), regionNoise > 0.0967 (33.314%), snowy == False (95.433%).
- `biomesoplenty:cold_desert` (zone=mountain, rarity=1000.0): This rule's conditions are all individually satisfiable, but their conjunction only matches 0.0169% of sampled climate -- below the 0.50% bar. Tightest single condition: '2500 <= elevationM <= 3600' (0.865% alone), but no single condition is broken; it's the AND of several moderately-narrow conditions compounding multiplicatively. Full condition list: 2500 <= elevationM <= 3600 (0.865%), moisture < 0.2 (24.982%), variantNoise < -0.12 (27.036%), treeCoverage <= 0.01 (27.476%), temperatureC <= 12 (31.958%), snowy == False (95.433%), bareSlope == False (96.650%), temperatureC >= -5 (97.478%).
- `biomesoplenty:cold_desert` (zone=mountain, rarity=1000.0): This rule's conditions are all individually satisfiable, but their conjunction only matches 0.0063% of sampled climate -- below the 0.50% bar. Tightest single condition: '3600 <= elevationM <= 4600' (0.517% alone), but no single condition is broken; it's the AND of several moderately-narrow conditions compounding multiplicatively. Full condition list: 3600 <= elevationM <= 4600 (0.517%), moisture < 0.2 (24.982%), variantNoise < -0.12 (27.036%), treeCoverage <= 0.01 (27.476%), temperatureC <= 12 (31.958%), snowy == False (95.433%), bareSlope == False (96.650%), temperatureC >= -5 (97.478%).
- `biomesoplenty:coniferous_forest` (zone=mountain, rarity=1000.0): This rule's conditions are all individually satisfiable, but their conjunction only matches 0.0119% of sampled climate -- below the 0.50% bar. Tightest single condition: '2500 <= elevationM <= 3600' (0.865% alone), but no single condition is broken; it's the AND of several moderately-narrow conditions compounding multiplicatively. Full condition list: 2500 <= elevationM <= 3600 (0.865%), -5 <= temperatureC <= 3 (10.808%), variantNoise > 0.12 (26.964%), treeCoverage >= 0.6 (41.894%), snowy == False (95.433%).
- `biomesoplenty:coniferous_forest` (zone=mountain, rarity=1000.0): This rule's conditions are all individually satisfiable, but their conjunction only matches 0.0158% of sampled climate -- below the 0.50% bar. Tightest single condition: '3600 <= elevationM <= 4600' (0.517% alone), but no single condition is broken; it's the AND of several moderately-narrow conditions compounding multiplicatively. Full condition list: 3600 <= elevationM <= 4600 (0.517%), -5 <= temperatureC <= 3 (10.808%), variantNoise > 0.12 (26.964%), treeCoverage >= 0.6 (41.894%), snowy == False (95.433%).
- `biomesoplenty:coniferous_forest` (zone=mountain, rarity=1000.0): This rule's conditions are all individually satisfiable, but their conjunction only matches 0.0374% of sampled climate -- below the 0.50% bar. Tightest single condition: '2500 <= elevationM <= 3600' (0.865% alone), but no single condition is broken; it's the AND of several moderately-narrow conditions compounding multiplicatively. Full condition list: 2500 <= elevationM <= 3600 (0.865%), 3 <= temperatureC <= 10 (14.705%), variantNoise > 0.12 (26.964%), treeCoverage >= 0.6 (41.894%), snowy == False (95.433%).
- `biomesoplenty:coniferous_forest` (zone=mountain, rarity=1000.0): This rule's conditions are all individually satisfiable, but their conjunction only matches 0.0111% of sampled climate -- below the 0.50% bar. Tightest single condition: '3600 <= elevationM <= 4600' (0.517% alone), but no single condition is broken; it's the AND of several moderately-narrow conditions compounding multiplicatively. Full condition list: 3600 <= elevationM <= 4600 (0.517%), 3 <= temperatureC <= 10 (14.705%), variantNoise > 0.12 (26.964%), treeCoverage >= 0.6 (41.894%), snowy == False (95.433%).
- `biomesoplenty:coniferous_forest` (zone=mountain, rarity=1000.0): This rule's conditions are all individually satisfiable, but their conjunction only matches 0.0056% of sampled climate -- below the 0.50% bar. Tightest single condition: '3600 <= elevationM <= 4600' (0.517% alone), but no single condition is broken; it's the AND of several moderately-narrow conditions compounding multiplicatively. Full condition list: 3600 <= elevationM <= 4600 (0.517%), 10 <= temperatureC <= 18 (16.484%), variantNoise > 0.12 (26.964%), treeCoverage >= 0.6 (41.894%), snowy == False (95.433%).
- `biomesoplenty:crag` (zone=mountain, rarity=1000.0): This rule's conditions are all individually satisfiable, but their conjunction only matches 0.0479% of sampled climate -- below the 0.50% bar. Tightest single condition: 'bareSlope == True' (3.350% alone), but no single condition is broken; it's the AND of several moderately-narrow conditions compounding multiplicatively. Full condition list: bareSlope == True (3.350%), -5 <= temperatureC <= 3 (10.808%), variantNoise > 0.12 (26.964%), snowy == False (95.433%).
- `biomesoplenty:crag` (zone=mountain, rarity=1000.0): This rule's conditions are all individually satisfiable, but their conjunction only matches 0.0847% of sampled climate -- below the 0.50% bar. Tightest single condition: 'bareSlope == True' (3.350% alone), but no single condition is broken; it's the AND of several moderately-narrow conditions compounding multiplicatively. Full condition list: bareSlope == True (3.350%), 3 <= temperatureC <= 10 (14.705%), variantNoise > 0.12 (26.964%), snowy == False (95.433%).
- `biomesoplenty:crag` (zone=mountain, rarity=1000.0): This rule's conditions are all individually satisfiable, but their conjunction only matches 0.0255% of sampled climate -- below the 0.50% bar. Tightest single condition: 'bareSlope == True' (3.350% alone), but no single condition is broken; it's the AND of several moderately-narrow conditions compounding multiplicatively. Full condition list: bareSlope == True (3.350%), 10 <= temperatureC <= 18 (16.484%), variantNoise > 0.12 (26.964%), temperatureC < 12 (31.958%), snowy == False (95.433%).
- `biomesoplenty:dryland` (zone=mountain, rarity=1000.0): This rule's conditions are all individually satisfiable, but their conjunction only matches 0.0129% of sampled climate -- below the 0.50% bar. Tightest single condition: '2500 <= elevationM <= 3600' (0.865% alone), but no single condition is broken; it's the AND of several moderately-narrow conditions compounding multiplicatively. Full condition list: 2500 <= elevationM <= 3600 (0.865%), moisture < 0.2 (24.982%), variantNoise > 0.12 (26.964%), treeCoverage <= 0.01 (27.476%), temperatureC > 15 (62.353%), snowy == False (95.433%), bareSlope == False (96.650%), temperatureC >= -5 (97.478%).
- `biomesoplenty:fir_clearing` (zone=mountain, rarity=1000.0): This rule's conditions are all individually satisfiable, but their conjunction only matches 0.0037% of sampled climate -- below the 0.50% bar. Tightest single condition: '2500 <= elevationM <= 3600' (0.865% alone), but no single condition is broken; it's the AND of several moderately-narrow conditions compounding multiplicatively. Full condition list: 2500 <= elevationM <= 3600 (0.865%), -5 <= temperatureC <= 3 (10.808%), variantNoise > 0.12 (26.964%), 0.3 <= treeCoverage <= 0.4 (30.630%), snowy == False (95.433%).
- `biomesoplenty:fir_clearing` (zone=mountain, rarity=1000.0): This rule's conditions are all individually satisfiable, but their conjunction only matches 0.0048% of sampled climate -- below the 0.50% bar. Tightest single condition: '3600 <= elevationM <= 4600' (0.517% alone), but no single condition is broken; it's the AND of several moderately-narrow conditions compounding multiplicatively. Full condition list: 3600 <= elevationM <= 4600 (0.517%), -5 <= temperatureC <= 3 (10.808%), variantNoise > 0.12 (26.964%), 0.3 <= treeCoverage <= 0.4 (30.630%), snowy == False (95.433%).
- `biomesoplenty:fir_clearing` (zone=mountain, rarity=1000.0): This rule's conditions are all individually satisfiable, but their conjunction only matches 0.0154% of sampled climate -- below the 0.50% bar. Tightest single condition: '2500 <= elevationM <= 3600' (0.865% alone), but no single condition is broken; it's the AND of several moderately-narrow conditions compounding multiplicatively. Full condition list: 2500 <= elevationM <= 3600 (0.865%), 3 <= temperatureC <= 10 (14.705%), variantNoise > 0.12 (26.964%), 0.3 <= treeCoverage <= 0.4 (30.630%), snowy == False (95.433%).
- `biomesoplenty:fir_clearing` (zone=mountain, rarity=1000.0): This rule's conditions are all individually satisfiable, but their conjunction only matches 0.0040% of sampled climate -- below the 0.50% bar. Tightest single condition: '3600 <= elevationM <= 4600' (0.517% alone), but no single condition is broken; it's the AND of several moderately-narrow conditions compounding multiplicatively. Full condition list: 3600 <= elevationM <= 4600 (0.517%), 3 <= temperatureC <= 10 (14.705%), variantNoise > 0.12 (26.964%), 0.3 <= treeCoverage <= 0.4 (30.630%), snowy == False (95.433%).
- `biomesoplenty:fir_clearing` (zone=mountain, rarity=1000.0): This rule's conditions are all individually satisfiable, but their conjunction only matches 0.0037% of sampled climate -- below the 0.50% bar. Tightest single condition: '3600 <= elevationM <= 4600' (0.517% alone), but no single condition is broken; it's the AND of several moderately-narrow conditions compounding multiplicatively. Full condition list: 3600 <= elevationM <= 4600 (0.517%), 10 <= temperatureC <= 18 (16.484%), variantNoise > 0.12 (26.964%), 0.3 <= treeCoverage <= 0.4 (30.630%), snowy == False (95.433%).
- `biomesoplenty:highland` (zone=mountain, rarity=1000.0): This rule's conditions are all individually satisfiable, but their conjunction only matches 0.0004% of sampled climate -- below the 0.50% bar. Tightest single condition: '2500 <= elevationM <= 3600' (0.865% alone), but no single condition is broken; it's the AND of several moderately-narrow conditions compounding multiplicatively. Full condition list: 2500 <= elevationM <= 3600 (0.865%), -5 <= temperatureC <= 3 (10.808%), variantNoise > 0.12 (26.964%), treeCoverage <= 0.01 (27.476%), moisture >= 0.25 (69.097%), snowy == False (95.433%), bareSlope == False (96.650%).
- `biomesoplenty:highland` (zone=mountain, rarity=1000.0): This rule's conditions are all individually satisfiable, but their conjunction only matches 0.0004% of sampled climate -- below the 0.50% bar. Tightest single condition: '3600 <= elevationM <= 4600' (0.517% alone), but no single condition is broken; it's the AND of several moderately-narrow conditions compounding multiplicatively. Full condition list: 3600 <= elevationM <= 4600 (0.517%), -5 <= temperatureC <= 3 (10.808%), variantNoise > 0.12 (26.964%), treeCoverage <= 0.01 (27.476%), moisture >= 0.25 (69.097%), snowy == False (95.433%), bareSlope == False (96.650%).
- `biomesoplenty:highland` (zone=mountain, rarity=1000.0): This rule's conditions are all individually satisfiable, but their conjunction only matches 0.0000% of sampled climate -- below the 0.50% bar. Tightest single condition: '2500 <= elevationM <= 3600' (0.865% alone), but no single condition is broken; it's the AND of several moderately-narrow conditions compounding multiplicatively. Full condition list: 2500 <= elevationM <= 3600 (0.865%), 3 <= temperatureC <= 10 (14.705%), variantNoise > 0.12 (26.964%), treeCoverage <= 0.01 (27.476%), moisture >= 0.25 (69.097%), snowy == False (95.433%), bareSlope == False (96.650%).
- `biomesoplenty:highland` (zone=mountain, rarity=1000.0): This rule's conditions are all individually satisfiable, but their conjunction only matches 0.0000% of sampled climate -- below the 0.50% bar. Tightest single condition: '3600 <= elevationM <= 4600' (0.517% alone), but no single condition is broken; it's the AND of several moderately-narrow conditions compounding multiplicatively. Full condition list: 3600 <= elevationM <= 4600 (0.517%), 3 <= temperatureC <= 10 (14.705%), variantNoise > 0.12 (26.964%), treeCoverage <= 0.01 (27.476%), moisture >= 0.25 (69.097%), snowy == False (95.433%), bareSlope == False (96.650%).
- `biomesoplenty:hot_springs` (zone=mountain, rarity=1.0): This rule's conditions are all individually satisfiable, but their conjunction only matches 0.0050% of sampled climate -- below the 0.50% bar. Tightest single condition: '2500 <= elevationM <= 3600' (0.865% alone), but no single condition is broken; it's the AND of several moderately-narrow conditions compounding multiplicatively. Full condition list: 2500 <= elevationM <= 3600 (0.865%), flowerNoise > 0.38 (2.516%), -5 <= temperatureC <= 10 (25.513%), moisture >= 0.4 (54.018%), slope <= 0.6 (90.793%), snowy == False (95.433%).
- `biomesoplenty:hot_springs` (zone=mountain, rarity=1.0): This rule's conditions are all individually satisfiable, but their conjunction only matches 0.0025% of sampled climate -- below the 0.50% bar. Tightest single condition: '3600 <= elevationM <= 4600' (0.517% alone), but no single condition is broken; it's the AND of several moderately-narrow conditions compounding multiplicatively. Full condition list: 3600 <= elevationM <= 4600 (0.517%), flowerNoise > 0.38 (2.516%), -5 <= temperatureC <= 10 (25.513%), moisture >= 0.4 (54.018%), slope <= 0.6 (90.793%), snowy == False (95.433%).
