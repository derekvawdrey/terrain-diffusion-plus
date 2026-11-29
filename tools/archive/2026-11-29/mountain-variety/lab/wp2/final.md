# biome-lab report

- Catalog: `/home/derek/IdeaProjects/td-mountain-variety/versions/1.21.1/common/src/main/resources/biome_catalog.json`
- Biomes in catalog: 124
- Generated: 2026-11-29T10:49:56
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
| `minecraft:grove` | 15.463% |
| `minecraft:taiga` | 8.471% |
| `biomesoplenty:snowy_fir_clearing` | 5.024% |
| `minecraft:windswept_forest` | 4.441% |
| `minecraft:windswept_hills` | 4.293% |
| `biomesoplenty:snowy_maple_woods` | 4.256% |
| `biomesoplenty:snowblossom_grove` | 4.017% |
| `biomesoplenty:coniferous_forest` | 3.906% |
| `minecraft:snowy_taiga` | 3.884% |
| `minecraft:snowy_slopes` | 3.869% |
| `minecraft:old_growth_spruce_taiga` | 3.657% |
| `minecraft:frozen_peaks` | 3.371% |
| `biomesoplenty:snowy_coniferous_forest` | 3.190% |
| `minecraft:meadow` | 2.541% |
| `biomesoplenty:rocky_shrubland` | 2.347% |
| `minecraft:forest` | 2.176% |
| `minecraft:windswept_savanna` | 1.907% |
| `biomesoplenty:shrubland` | 1.744% |
| `biomesoplenty:prairie` | 1.712% |
| `biomesoplenty:fir_clearing` | 1.572% |
| `minecraft:badlands` | 1.281% |
| `biomesoplenty:auroral_garden` | 1.192% |
| `biomesoplenty:maple_woods` | 1.145% |
| `minecraft:wooded_badlands` | 1.128% |
| `minecraft:savanna_plateau` | 1.105% |
| _... 28 more_ | |

**lowland** (100.000% of samples land in this zone)

| biome | area fraction (of zone) |
|---|---|
| `minecraft:forest` | 9.601% |
| `minecraft:sparse_jungle` | 8.851% |
| `minecraft:savanna` | 7.619% |
| `minecraft:taiga` | 7.372% |
| `minecraft:desert` | 6.829% |
| `minecraft:plains` | 4.802% |
| `minecraft:meadow` | 2.911% |
| `minecraft:badlands` | 2.607% |
| `biomesoplenty:volcano` | 2.454% |
| `minecraft:dark_forest` | 2.417% |
| `minecraft:snowy_taiga` | 2.325% |
| `minecraft:jungle` | 2.007% |
| `biomesoplenty:mediterranean_forest` | 1.942% |
| `minecraft:birch_forest` | 1.802% |
| `biomesoplenty:scrubland` | 1.568% |
| `minecraft:old_growth_spruce_taiga` | 1.415% |
| `minecraft:old_growth_pine_taiga` | 1.400% |
| `minecraft:wooded_badlands` | 1.338% |
| `biomesoplenty:coniferous_forest` | 1.329% |
| `biomesoplenty:dead_forest` | 1.247% |
| `biomesoplenty:maple_woods` | 1.157% |
| `minecraft:stony_peaks` | 1.136% |
| `biomesoplenty:shrubland` | 1.125% |
| `biomesoplenty:volcanic_plains` | 1.111% |
| `biomesoplenty:dryland` | 1.088% |
| _... 62 more_ | |

**bareSlope** (100.000% of samples land in this zone)

| biome | area fraction (of zone) |
|---|---|
| `minecraft:stony_peaks` | 61.013% |
| `biomesoplenty:wasteland_steppe` | 13.779% |
| `minecraft:eroded_badlands` | 10.407% |
| `minecraft:windswept_savanna` | 6.608% |
| `biomesoplenty:jade_cliffs` | 4.015% |
| `biomesoplenty:crag` | 3.744% |
| `minecraft:frozen_peaks` | 0.237% |
| `minecraft:basalt_deltas` | 0.183% |
| `biomesoplenty:volcanic_plains` | 0.014% |

### 3b. Diversity metrics (overall)

- Effective number of biomes (exp(Shannon entropy)): **23.23**
- Shannon entropy: 3.145
- HHI concentration: 0.0929 (higher = more concentrated in few biomes)
- Distinct biomes actually reached: 109 / 124
- ocean zone: effective number 4.64 over 9 biomes
- beach zone: effective number 4.21 over 5 biomes
- mountain zone: effective number 28.41 over 53 biomes
- lowland zone: effective number 39.39 over 87 biomes
- bareSlope zone: effective number 3.56 over 9 biomes

### 3c. Cross-tier collision rates

How often two (or three) genuinely eligible biomes competed for the same pixel (BiomeRuleEngine's competition-noise resolution), by pair, top 20 by count:

| biome A | biome B | pixels where both were eligible |
|---|---|---|
| `minecraft:desert` | `minecraft:savanna` | 51,043 |
| `minecraft:savanna` | `minecraft:sparse_jungle` | 44,077 |
| `minecraft:forest` | `minecraft:dark_forest` | 25,343 |
| `minecraft:forest` | `minecraft:birch_forest` | 21,405 |
| `minecraft:savanna` | `minecraft:badlands` | 13,504 |
| `minecraft:forest` | `minecraft:old_growth_spruce_taiga` | 12,997 |
| `minecraft:taiga` | `biomesoplenty:coniferous_forest` | 12,467 |
| `minecraft:plains` | `minecraft:desert` | 10,436 |
| `minecraft:savanna` | `biomesoplenty:dryland` | 9,464 |
| `minecraft:desert` | `minecraft:badlands` | 8,808 |
| `minecraft:savanna` | `minecraft:savanna_plateau` | 8,580 |
| `minecraft:sparse_jungle` | `biomesoplenty:volcano` | 8,529 |
| `minecraft:taiga` | `biomesoplenty:seasonal_forest` | 8,474 |
| `minecraft:forest` | `minecraft:pale_garden` | 8,338 |
| `minecraft:savanna` | `biomesoplenty:mediterranean_forest` | 8,149 |
| `minecraft:taiga` | `biomesoplenty:maple_woods` | 8,049 |
| `minecraft:forest` | `minecraft:snowy_taiga` | 7,960 |
| `minecraft:savanna` | `biomesoplenty:scrubland` | 7,856 |
| `minecraft:forest` | `minecraft:old_growth_pine_taiga` | 7,390 |
| `minecraft:badlands` | `minecraft:wooded_badlands` | 7,126 |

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
| `biomesoplenty:highland` | 0.001% | variantNoise | ~650 blocks | ~229.8k blocks | **YES** |
| `minecraft:basalt_deltas` | 0.001% | variantNoise | ~650 blocks | ~176.9k blocks | **YES** |
| `minecraft:mushroom_fields` | 0.003% | variantNoise | ~650 blocks | ~113.2k blocks | **YES** |
| `minecraft:jagged_peaks` | 0.005% | n/a | ~1.8k blocks | ~253.3k blocks | **YES** |
| `minecraft:windswept_gravelly_hills` | 0.005% | variantNoise | ~650 blocks | ~90.1k blocks | **YES** |
| `minecraft:snowy_beach` | 0.007% | n/a | ~1.8k blocks | ~215.9k blocks | **YES** |
| `biomesoplenty:hot_springs` | 0.007% | flowerNoise | ~220 blocks | ~25.4k blocks | **YES** |
| `minecraft:mangrove_swamp` | 0.014% | n/a | ~1.8k blocks | ~154.6k blocks | **YES** |
| `biomesoplenty:gravel_beach` | 0.014% | n/a | ~1.8k blocks | ~154.1k blocks | **YES** |
| `minecraft:stony_shore` | 0.014% | n/a | ~1.8k blocks | ~151.3k blocks | **YES** |
| `biomesoplenty:crag` | 0.030% | variantNoise | ~650 blocks | ~37.6k blocks | **YES** |
| `biomesoplenty:jade_cliffs` | 0.030% | variantNoise | ~650 blocks | ~37.5k blocks | **YES** |
| `biomesoplenty:dune_beach` | 0.034% | n/a | ~1.8k blocks | ~98.0k blocks | **YES** |
| `minecraft:ice_spikes` | 0.036% | flowerNoise | ~220 blocks | ~11.5k blocks | **YES** |
| `minecraft:frozen_ocean` | 0.037% | n/a | ~1.8k blocks | ~94.2k blocks | **YES** |
| `minecraft:beach` | 0.039% | n/a | ~1.8k blocks | ~91.4k blocks | **YES** |
| `biomesoplenty:cold_desert` | 0.040% | regionNoise | ~1.8k blocks | ~90.6k blocks | **YES** |
| `biomesoplenty:auroral_garden` | 0.040% | paleNoise | ~280 blocks | ~14.0k blocks | **YES** |
| `minecraft:frozen_peaks` | 0.070% | n/a | ~1.8k blocks | ~68.0k blocks |  |
| `biomesoplenty:tundra` | 0.074% | variantNoise | ~650 blocks | ~23.8k blocks |  |
| `biomesoplenty:mystic_grove` | 0.078% | clearingNoise | ~260 blocks | ~9.3k blocks |  |
| `biomesoplenty:old_growth_woodland` | 0.078% | regionNoise | ~1.8k blocks | ~64.3k blocks |  |
| `minecraft:snowy_slopes` | 0.078% | n/a | ~1.8k blocks | ~64.3k blocks |  |
| `minecraft:eroded_badlands` | 0.083% | variantNoise | ~650 blocks | ~22.5k blocks |  |
| `biomesoplenty:lavender_field` | 0.085% | flowerNoise | ~220 blocks | ~7.6k blocks |  |
| `biomesoplenty:origin_valley` | 0.085% | clearingNoise | ~260 blocks | ~8.9k blocks |  |
| `minecraft:windswept_hills` | 0.087% | variantNoise | ~650 blocks | ~22.0k blocks |  |
| `minecraft:windswept_savanna` | 0.087% | n/a | ~1.8k blocks | ~60.9k blocks |  |
| `biomesoplenty:ominous_woods` | 0.088% | variantNoise | ~650 blocks | ~21.9k blocks |  |
| `minecraft:windswept_forest` | 0.090% | n/a | ~1.8k blocks | ~60.0k blocks |  |
| `biomesoplenty:pumpkin_patch` | 0.094% | clearingNoise | ~260 blocks | ~8.5k blocks |  |
| `biomesoplenty:aspen_glade` | 0.094% | variantNoise | ~650 blocks | ~21.2k blocks |  |
| `biomesoplenty:wasteland` | 0.098% | regionNoise | ~1.8k blocks | ~57.6k blocks |  |
| `minecraft:sunflower_plains` | 0.099% | clearingNoise | ~260 blocks | ~8.3k blocks |  |
| `biomesoplenty:wasteland_steppe` | 0.102% | regionNoise | ~1.8k blocks | ~56.4k blocks |  |
| `minecraft:flower_forest` | 0.105% | flowerNoise | ~220 blocks | ~6.8k blocks |  |
| `minecraft:cherry_grove` | 0.110% | cherryNoise | ~320 blocks | ~9.7k blocks |  |
| `biomesoplenty:rainforest` | 0.112% | regionNoise | ~1.8k blocks | ~53.8k blocks |  |
| `minecraft:bamboo_jungle` | 0.114% | regionNoise | ~1.8k blocks | ~53.3k blocks |  |
| `biomesoplenty:pasture` | 0.119% | clearingNoise | ~260 blocks | ~7.5k blocks |  |
| `biomesoplenty:marsh` | 0.121% | regionNoise | ~1.8k blocks | ~51.7k blocks |  |
| `biomesoplenty:redwood_forest` | 0.123% | regionNoise | ~1.8k blocks | ~51.3k blocks |  |
| `biomesoplenty:wetland` | 0.134% | regionNoise | ~1.8k blocks | ~49.2k blocks |  |
| `biomesoplenty:fungal_jungle` | 0.138% | regionNoise | ~1.8k blocks | ~48.4k blocks |  |
| `minecraft:old_growth_birch_forest` | 0.140% | regionNoise | ~1.8k blocks | ~48.0k blocks |  |
| `minecraft:snowy_plains` | 0.142% | n/a | ~1.8k blocks | ~47.7k blocks |  |
| `biomesoplenty:overgrown_greens` | 0.147% | regionNoise | ~1.8k blocks | ~46.9k blocks |  |
| `biomesoplenty:muskeg` | 0.155% | paleNoise | ~280 blocks | ~7.1k blocks |  |
| `biomesoplenty:jacaranda_glade` | 0.159% | flowerNoise | ~220 blocks | ~5.5k blocks |  |
| `biomesoplenty:snowy_fir_clearing` | 0.163% | variantNoise | ~650 blocks | ~16.1k blocks |  |
| `biomesoplenty:snowy_maple_woods` | 0.166% | cherryNoise | ~320 blocks | ~7.9k blocks |  |
| `biomesoplenty:lush_desert` | 0.171% | regionNoise | ~1.8k blocks | ~43.6k blocks |  |
| `biomesoplenty:forested_field` | 0.173% | regionNoise | ~1.8k blocks | ~43.3k blocks |  |
| `biomesoplenty:tropics` | 0.180% | regionNoise | ~1.8k blocks | ~42.4k blocks |  |
| `biomesoplenty:wintry_origin_valley` | 0.196% | cherryNoise | ~320 blocks | ~7.2k blocks |  |
| `biomesoplenty:old_growth_dead_forest` | 0.199% | regionNoise | ~1.8k blocks | ~40.4k blocks |  |
| `biomesoplenty:prairie` | 0.202% | variantNoise | ~650 blocks | ~14.5k blocks |  |
| `biomesoplenty:woodland` | 0.209% | variantNoise | ~650 blocks | ~14.2k blocks |  |
| `biomesoplenty:bayou` | 0.211% | regionNoise | ~1.8k blocks | ~39.1k blocks |  |
| `biomesoplenty:field` | 0.215% | regionNoise | ~1.8k blocks | ~38.8k blocks |  |
| `biomesoplenty:rocky_rainforest` | 0.217% | variantNoise | ~650 blocks | ~14.0k blocks |  |
| `biomesoplenty:floodplain` | 0.220% | regionNoise | ~1.8k blocks | ~38.4k blocks |  |
| `biomesoplenty:rocky_shrubland` | 0.222% | variantNoise | ~650 blocks | ~13.8k blocks |  |
| `minecraft:swamp` | 0.239% | n/a | ~1.8k blocks | ~36.8k blocks |  |
| `biomesoplenty:snowy_coniferous_forest` | 0.250% | variantNoise | ~650 blocks | ~13.0k blocks |  |
| `biomesoplenty:orchard` | 0.260% | regionNoise | ~1.8k blocks | ~35.3k blocks |  |
| `minecraft:savanna_plateau` | 0.275% | n/a | ~1.8k blocks | ~34.3k blocks |  |
| `minecraft:pale_garden` | 0.294% | paleNoise | ~280 blocks | ~5.2k blocks |  |
| `biomesoplenty:moor` | 0.310% | variantNoise | ~650 blocks | ~11.7k blocks |  |
| `minecraft:grove` | 0.313% | variantNoise | ~650 blocks | ~11.6k blocks |  |
| `biomesoplenty:snowblossom_grove` | 0.320% | flowerNoise | ~220 blocks | ~3.9k blocks |  |
| `biomesoplenty:lush_savanna` | 0.324% | regionNoise | ~1.8k blocks | ~31.6k blocks |  |
| `biomesoplenty:fir_clearing` | 0.324% | variantNoise | ~650 blocks | ~11.4k blocks |  |
| `biomesoplenty:bog` | 0.353% | regionNoise | ~1.8k blocks | ~30.3k blocks |  |
| `biomesoplenty:grassland` | 0.371% | cherryNoise | ~320 blocks | ~5.3k blocks |  |
| `biomesoplenty:seasonal_forest` | 0.403% | variantNoise | ~650 blocks | ~10.2k blocks |  |
| `biomesoplenty:dryland` | 0.432% | regionNoise | ~1.8k blocks | ~27.4k blocks |  |
| `biomesoplenty:volcanic_plains` | 0.445% | regionNoise | ~1.8k blocks | ~27.0k blocks |  |
| `minecraft:stony_peaks` | 0.455% | n/a | ~1.8k blocks | ~26.7k blocks |  |
| `biomesoplenty:shrubland` | 0.482% | variantNoise | ~650 blocks | ~9.4k blocks |  |
| `biomesoplenty:maple_woods` | 0.482% | regionNoise | ~1.8k blocks | ~25.9k blocks |  |
| `minecraft:deep_frozen_ocean` | 0.485% | n/a | ~1.8k blocks | ~25.8k blocks |  |
| `biomesoplenty:dead_forest` | 0.494% | regionNoise | ~1.8k blocks | ~25.6k blocks |  |
| `minecraft:wooded_badlands` | 0.553% | variantNoise | ~650 blocks | ~8.7k blocks |  |
| `minecraft:old_growth_pine_taiga` | 0.555% | regionNoise | ~1.8k blocks | ~24.2k blocks |  |
| `minecraft:cold_ocean` | 0.577% | n/a | ~1.8k blocks | ~23.7k blocks |  |
| `biomesoplenty:coniferous_forest` | 0.606% | variantNoise | ~650 blocks | ~8.3k blocks |  |
| `minecraft:old_growth_spruce_taiga` | 0.635% | variantNoise | ~650 blocks | ~8.2k blocks |  |
| `biomesoplenty:scrubland` | 0.640% | variantNoise | ~650 blocks | ~8.1k blocks |  |
| `minecraft:birch_forest` | 0.734% | variantNoise | ~650 blocks | ~7.6k blocks |  |
| `biomesoplenty:mediterranean_forest` | 0.775% | cherryNoise | ~320 blocks | ~3.6k blocks |  |
| `minecraft:jungle` | 0.796% | n/a | ~1.8k blocks | ~20.2k blocks |  |
| `minecraft:lukewarm_ocean` | 0.865% | n/a | ~1.8k blocks | ~19.4k blocks |  |
| `minecraft:dark_forest` | 0.959% | regionNoise | ~1.8k blocks | ~18.4k blocks |  |
| `biomesoplenty:volcano` | 0.980% | regionNoise | ~1.8k blocks | ~18.2k blocks |  |
| `minecraft:snowy_taiga` | 1.001% | variantNoise | ~650 blocks | ~6.5k blocks |  |
| `minecraft:badlands` | 1.060% | variantNoise | ~650 blocks | ~6.3k blocks |  |
| `minecraft:meadow` | 1.206% | variantNoise | ~650 blocks | ~5.9k blocks |  |
| `minecraft:ocean` | 1.305% | n/a | ~1.8k blocks | ~15.8k blocks |  |
| `minecraft:plains` | 1.904% | clearingNoise | ~260 blocks | ~1.9k blocks |  |
| `minecraft:desert` | 2.709% | n/a | ~1.8k blocks | ~10.9k blocks |  |
| `minecraft:savanna` | 3.022% | n/a | ~1.8k blocks | ~10.4k blocks |  |
| `minecraft:taiga` | 3.096% | regionNoise | ~1.8k blocks | ~10.2k blocks |  |
| `minecraft:sparse_jungle` | 3.533% | n/a | ~1.8k blocks | ~9.6k blocks |  |
| `minecraft:forest` | 3.852% | variantNoise | ~650 blocks | ~3.3k blocks |  |
| `minecraft:deep_cold_ocean` | 7.291% | n/a | ~1.8k blocks | ~6.7k blocks |  |
| `minecraft:deep_lukewarm_ocean` | 10.813% | n/a | ~1.8k blocks | ~5.5k blocks |  |
| `minecraft:deep_ocean` | 16.385% | n/a | ~1.8k blocks | ~4.4k blocks |  |
| `minecraft:warm_ocean` | 20.446% | n/a | ~1.8k blocks | ~4.0k blocks |  |

### 3e. Reachable climate ranges ("does it make sense where it's placed")

p5 / p50 / p95 of each variable among pixels where this biome actually won, so you can eyeball whether e.g. a biome literally named 'desert' is reachable under desert-like conditions. Biomes with 0 samples never won a single pixel.

| biome | n | tempC (p5/p50/p95) | precipMm (p5/p50/p95) | moisture (p5/p50/p95) | elevM (p5/p50/p95) | snowy % |
|---|---|---|---|---|---|---|
| `minecraft:plains` | 38,090 | -5.3/8.3/19.8 | 6/88/612 | 0.01/0.11/0.43 | 33/300/815 | 0.0% |
| `minecraft:sunflower_plains` | 1,982 | 6.4/15.6/22.2 | 24/619/1542 | 0.02/0.60/1.22 | 46/415/3412 | 0.0% |
| `minecraft:snowy_plains` | 2,849 | -10.1/-6.6/-1.5 | 164/347/1860 | 0.40/1.01/6.21 | 114/1170/2354 | 100.0% |
| `minecraft:ice_spikes` | 730 | -10.1/-9.9/-3.4 | 170/489/2211 | 0.50/1.51/7.86 | 221/1627/5408 | 100.0% |
| `minecraft:desert` | 54,174 | 13.9/24.0/29.4 | 7/100/229 | 0.00/0.06/0.13 | 35/340/1412 | 0.0% |
| `minecraft:swamp` | 4,772 | -2.3/12.7/27.2 | 911/1783/4445 | 0.89/1.78/5.44 | 15/105/190 | 5.6% |
| `minecraft:mangrove_swamp` | 271 | 20.2/23.5/25.7 | 1953/2617/5929 | 1.34/1.74/4.25 | 1/16/28 | 0.0% |
| `minecraft:forest` | 77,040 | -3.0/15.0/21.4 | 323/1195/2973 | 0.25/1.19/4.93 | 49/481/1821 | 7.2% |
| `minecraft:flower_forest` | 2,104 | 6.1/15.7/22.2 | 536/982/1694 | 0.46/0.86/1.29 | 49/422/1676 | 0.0% |
| `minecraft:birch_forest` | 14,671 | 12.4/16.4/19.7 | 286/938/2690 | 0.23/0.75/2.48 | 52/585/2023 | 0.0% |
| `minecraft:dark_forest` | 19,176 | -6.8/5.9/18.6 | 843/1640/3760 | 1.28/2.23/6.88 | 52/513/1871 | 20.8% |
| `minecraft:old_growth_birch_forest` | 2,807 | 12.4/15.8/19.6 | 1442/2144/4856 | 1.35/1.84/4.74 | 59/597/1879 | 0.0% |
| `minecraft:old_growth_pine_taiga` | 11,109 | -1.3/4.0/11.0 | 608/1258/2936 | 1.14/1.83/5.41 | 39/388/1691 | 0.0% |
| `minecraft:old_growth_spruce_taiga` | 12,704 | -1.0/4.2/10.8 | 665/1471/3215 | 1.05/2.20/6.14 | 48/462/3422 | 0.0% |
| `minecraft:taiga` | 61,911 | -1.5/4.3/11.2 | 162/555/2112 | 0.24/0.85/3.38 | 41/414/2602 | 0.0% |
| `minecraft:snowy_taiga` | 20,018 | -10.0/-4.5/-1.0 | 295/690/2497 | 0.71/1.85/7.61 | 106/963/3216 | 99.9% |
| `minecraft:savanna` | 60,438 | 20.7/24.7/29.7 | 33/384/1152 | 0.02/0.19/0.63 | 37/324/1141 | 0.0% |
| `minecraft:savanna_plateau` | 5,500 | 20.1/22.7/25.6 | 301/531/898 | 0.20/0.31/0.49 | 922/1186/2742 | 0.0% |
| `minecraft:windswept_hills` | 1,740 | -2.1/10.9/21.0 | 22/576/2602 | 0.03/0.55/3.31 | 2768/5285/5774 | 0.0% |
| `minecraft:windswept_gravelly_hills` | 104 | -3.5/7.6/21.1 | 13/178/1303 | 0.02/0.23/1.98 | 2533/3591/5260 | 0.0% |
| `minecraft:windswept_forest` | 1,800 | -0.3/8.8/22.1 | 190/652/2533 | 0.24/0.72/3.31 | 2565/4614/4962 | 0.0% |
| `minecraft:windswept_savanna` | 1,749 | 18.7/23.6/29.0 | 26/396/968 | 0.01/0.23/0.52 | 62/1028/5177 | 0.0% |
| `minecraft:jungle` | 15,923 | 22.4/26.6/30.3 | 1486/2026/4700 | 0.82/1.13/3.00 | 25/240/1077 | 0.0% |
| `minecraft:sparse_jungle` | 70,650 | 20.8/24.7/28.9 | 422/1120/2201 | 0.24/0.63/1.34 | 36/327/1227 | 0.0% |
| `minecraft:bamboo_jungle` | 2,282 | 19.4/23.9/29.6 | 1914/2656/5841 | 1.32/1.72/3.97 | 50/411/1708 | 0.0% |
| `minecraft:badlands` | 21,201 | 21.1/26.6/30.7 | 23/370/798 | 0.01/0.19/0.38 | 22/219/997 | 0.0% |
| `minecraft:eroded_badlands` | 1,669 | 20.1/24.7/29.5 | 11/180/575 | 0.01/0.10/0.31 | 29/320/2786 | 0.0% |
| `minecraft:wooded_badlands` | 11,069 | 20.6/25.1/29.8 | 12/203/432 | 0.01/0.11/0.20 | 30/289/1364 | 0.0% |
| `minecraft:meadow` | 24,119 | -6.7/13.8/24.7 | 9/151/1350 | 0.01/0.15/1.12 | 924/1287/2466 | 0.0% |
| `minecraft:cherry_grove` | 2,192 | 9.1/15.4/18.3 | 636/1090/1637 | 0.61/0.93/1.32 | 610/1419/4275 | 0.0% |
| `minecraft:grove` | 6,267 | -10.1/-9.7/-1.4 | 195/717/2554 | 0.53/2.11/8.79 | 2635/4722/5710 | 97.9% |
| `minecraft:snowy_slopes` | 1,568 | -10.1/-10.0/-5.6 | 8/119/1476 | 0.02/0.36/4.82 | 2559/3686/4949 | 42.7% |
| `minecraft:frozen_peaks` | 1,401 | -10.1/-10.0/-5.8 | 8/124/1393 | 0.03/0.38/4.52 | 4660/5369/5792 | 43.3% |
| `minecraft:jagged_peaks` | 101 | -10.1/-10.0/-4.5 | 10/216/1772 | 0.03/0.68/5.80 | 4259/5134/5724 | 58.4% |
| `minecraft:stony_peaks` | 9,102 | -1.5/19.8/29.0 | 9/178/1001 | 0.01/0.12/0.77 | 38/375/1670 | 0.0% |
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
| `minecraft:basalt_deltas` | 27 | 0.3/6.1/13.3 | 3/47/182 | 0.00/0.06/0.20 | 101/412/1191 | 0.0% |
| `biomesoplenty:bayou` | 4,229 | 20.4/23.5/25.7 | 1269/1739/3904 | 0.82/1.09/2.66 | 63/395/1144 | 0.0% |
| `biomesoplenty:bog` | 7,059 | -1.3/4.0/11.2 | 510/1092/2768 | 0.86/1.59/4.91 | 44/402/1665 | 0.0% |
| `biomesoplenty:coniferous_forest` | 12,124 | -0.7/4.4/9.7 | 337/554/1161 | 0.53/0.79/1.61 | 46/443/3631 | 0.0% |
| `biomesoplenty:dead_forest` | 9,890 | 4.1/11.5/20.7 | 191/338/475 | 0.21/0.31/0.46 | 40/383/1669 | 0.0% |
| `biomesoplenty:dryland` | 8,630 | 17.4/25.7/29.2 | 199/303/419 | 0.12/0.16/0.20 | 37/341/1418 | 0.0% |
| `biomesoplenty:grassland` | 7,423 | 9.6/19.5/23.7 | 338/560/865 | 0.31/0.39/0.50 | 53/498/1645 | 0.0% |
| `biomesoplenty:highland` | 16 | -4.5/1.3/3.2 | 101/227/2824 | 0.31/0.51/8.39 | 2562/3324/4447 | 0.0% |
| `biomesoplenty:lavender_field` | 1,691 | 14.2/19.4/23.7 | 382/605/881 | 0.35/0.41/0.53 | 48/530/2283 | 0.0% |
| `biomesoplenty:lush_desert` | 3,414 | 19.2/25.0/28.9 | 267/449/914 | 0.16/0.24/0.47 | 30/270/997 | 0.0% |
| `biomesoplenty:maple_woods` | 9,640 | 2.6/8.2/14.3 | 344/545/924 | 0.48/0.63/0.95 | 40/394/2461 | 0.0% |
| `biomesoplenty:marsh` | 2,428 | 9.4/19.9/23.8 | 824/1374/1917 | 0.81/1.00/1.27 | 41/316/643 | 0.0% |
| `biomesoplenty:moor` | 6,203 | -0.9/5.3/12.8 | 185/326/613 | 0.31/0.42/0.83 | 38/388/1721 | 0.5% |
| `biomesoplenty:mystic_grove` | 1,561 | 13.0/18.7/23.7 | 840/1268/1831 | 0.72/0.94/1.26 | 41/426/1719 | 0.0% |
| `biomesoplenty:ominous_woods` | 1,763 | 3.5/8.8/15.4 | 570/944/1492 | 0.82/1.07/1.44 | 40/402/1757 | 0.0% |
| `biomesoplenty:orchard` | 5,196 | 13.9/19.3/23.7 | 410/588/834 | 0.33/0.41/0.49 | 43/407/1769 | 0.0% |
| `biomesoplenty:prairie` | 4,042 | 7.5/19.0/25.5 | 46/257/389 | 0.05/0.17/0.20 | 59/548/4123 | 0.0% |
| `biomesoplenty:rainforest` | 2,235 | 20.5/24.7/29.5 | 1990/2645/5736 | 1.27/1.62/3.82 | 39/308/1076 | 0.0% |
| `biomesoplenty:redwood_forest` | 2,460 | 8.8/16.2/20.6 | 715/1070/1463 | 0.81/0.89/0.99 | 177/586/1434 | 0.0% |
| `biomesoplenty:wasteland` | 1,953 | 24.5/27.0/30.6 | 3/34/102 | 0.00/0.02/0.05 | 18/167/567 | 0.0% |
| `biomesoplenty:woodland` | 4,175 | 8.9/15.3/19.6 | 304/484/718 | 0.31/0.39/0.49 | 52/560/2553 | 0.0% |
| `biomesoplenty:tundra` | 1,486 | -10.1/-6.1/-0.5 | 53/304/1844 | 0.10/0.89/6.13 | 137/1158/3955 | 89.8% |
| `biomesoplenty:cold_desert` | 790 | -7.9/-3.7/-2.1 | 3/30/85 | 0.01/0.07/0.19 | 36/462/1858 | 0.0% |
| `biomesoplenty:snowy_coniferous_forest` | 4,991 | -10.1/-5.3/-1.1 | 207/432/1748 | 0.52/1.14/5.55 | 135/1224/4247 | 100.0% |
| `biomesoplenty:snowy_maple_woods` | 3,320 | -10.1/-5.5/-1.0 | 184/465/2259 | 0.44/1.28/7.40 | 122/2576/5620 | 100.0% |
| `biomesoplenty:crag` | 598 | -2.0/10.9/19.5 | 83/410/1382 | 0.15/0.38/1.88 | 50/487/2741 | 0.0% |
| `biomesoplenty:jade_cliffs` | 600 | 13.5/24.0/28.8 | 449/712/1800 | 0.31/0.41/1.24 | 34/384/1749 | 0.0% |
| `biomesoplenty:wasteland_steppe` | 2,035 | 8.0/22.9/28.9 | 9/135/494 | 0.01/0.09/0.26 | 35/342/1426 | 0.0% |
| `biomesoplenty:tropics` | 3,599 | 26.1/27.3/30.8 | 1787/2302/3155 | 1.02/1.24/1.83 | 30/278/1238 | 0.0% |
| `biomesoplenty:jacaranda_glade` | 3,183 | 18.8/23.7/25.8 | 583/935/1373 | 0.37/0.56/0.78 | 48/391/1372 | 0.0% |
| `biomesoplenty:mediterranean_forest` | 15,501 | 20.2/25.4/29.1 | 358/537/801 | 0.21/0.29/0.40 | 26/254/946 | 0.0% |
| `biomesoplenty:lush_savanna` | 6,470 | 22.4/25.3/28.8 | 581/770/1052 | 0.36/0.42/0.50 | 29/267/832 | 0.0% |
| `biomesoplenty:seasonal_forest` | 8,052 | 2.8/9.2/14.6 | 354/553/919 | 0.47/0.63/0.86 | 38/400/2471 | 0.0% |
| `biomesoplenty:aspen_glade` | 1,888 | 2.8/9.8/14.8 | 291/494/921 | 0.35/0.49/1.02 | 46/495/2746 | 0.0% |
| `biomesoplenty:old_growth_woodland` | 1,566 | 8.5/14.6/19.6 | 447/623/900 | 0.50/0.55/0.60 | 53/513/1795 | 0.0% |
| `biomesoplenty:muskeg` | 3,096 | -9.9/2.3/7.4 | 272/440/1001 | 0.52/0.68/3.02 | 43/429/3845 | 12.2% |
| `biomesoplenty:fir_clearing` | 6,488 | -2.9/3.5/7.8 | 95/203/411 | 0.16/0.31/0.48 | 44/448/3316 | 0.0% |
| `biomesoplenty:snowy_fir_clearing` | 3,269 | -10.1/-7.8/-1.5 | 165/463/2237 | 0.40/1.32/7.27 | 252/4286/5693 | 98.1% |
| `biomesoplenty:snowblossom_grove` | 6,397 | -10.0/-4.0/-0.8 | 249/774/2584 | 0.61/2.01/7.77 | 80/1028/5343 | 100.0% |
| `biomesoplenty:origin_valley` | 1,702 | 8.9/15.3/19.6 | 378/615/1025 | 0.36/0.52/0.77 | 30/281/781 | 0.0% |
| `biomesoplenty:wintry_origin_valley` | 3,918 | -10.0/-4.9/-1.3 | 175/375/1420 | 0.42/0.94/4.30 | 92/750/1469 | 100.0% |
| `biomesoplenty:auroral_garden` | 798 | -10.1/-9.9/-2.5 | 27/314/1779 | 0.07/0.94/6.11 | 281/2980/5504 | 79.7% |
| `biomesoplenty:volcano` | 19,602 | 26.1/27.5/31.6 | 432/805/1492 | 0.21/0.39/0.75 | 30/281/1256 | 0.1% |
| `biomesoplenty:wetland` | 2,680 | -1.2/4.0/10.9 | 458/669/1114 | 0.82/1.01/1.35 | 29/248/619 | 2.4% |
| `biomesoplenty:fungal_jungle` | 2,765 | 22.5/25.2/27.4 | 2125/2723/5903 | 1.33/1.68/3.93 | 51/434/1695 | 0.0% |
| `biomesoplenty:pasture` | 2,378 | 8.4/12.9/17.6 | 397/626/978 | 0.41/0.60/0.78 | 38/445/2087 | 0.0% |
| `biomesoplenty:field` | 4,298 | 9.0/16.0/19.6 | 342/518/761 | 0.36/0.41/0.50 | 43/497/1808 | 0.0% |
| `biomesoplenty:forested_field` | 3,464 | 8.8/15.2/17.8 | 409/630/1002 | 0.41/0.55/0.77 | 43/448/1902 | 0.0% |
| `biomesoplenty:overgrown_greens` | 2,949 | 10.4/14.1/17.6 | 509/726/1152 | 0.51/0.65/1.03 | 48/467/1925 | 0.0% |
| `biomesoplenty:shrubland` | 9,631 | 14.2/24.2/27.5 | 99/536/925 | 0.11/0.30/0.48 | 34/327/2969 | 0.0% |
| `biomesoplenty:scrubland` | 12,809 | 19.8/25.8/29.2 | 291/511/835 | 0.16/0.27/0.43 | 38/359/1779 | 0.0% |
| `biomesoplenty:rocky_shrubland` | 4,441 | 5.7/24.1/27.4 | 48/484/893 | 0.05/0.27/0.47 | 51/498/4586 | 0.0% |
| `biomesoplenty:floodplain` | 4,394 | 13.5/24.3/28.6 | 998/1547/2113 | 0.81/0.96/1.25 | 33/294/789 | 0.0% |
| `biomesoplenty:pumpkin_patch` | 1,878 | 5.5/9.5/14.4 | 405/576/855 | 0.51/0.64/0.78 | 35/415/1893 | 0.0% |
| `biomesoplenty:old_growth_dead_forest` | 3,975 | 4.5/14.5/21.4 | 190/423/767 | 0.21/0.37/0.53 | 37/398/1690 | 0.0% |
| `biomesoplenty:rocky_rainforest` | 4,334 | 18.7/23.4/28.7 | 1435/2100/4714 | 1.01/1.29/3.29 | 41/382/2693 | 0.0% |
| `biomesoplenty:volcanic_plains` | 8,905 | 22.6/26.2/30.6 | 382/608/1065 | 0.21/0.31/0.50 | 39/355/1702 | 0.1% |
| `biomesoplenty:hot_springs` | 150 | -0.2/5.2/9.6 | 296/797/2698 | 0.43/1.10/5.21 | 2545/3178/4375 | 0.0% |
| `biomesoplenty:dune_beach` | 675 | 19.4/26.4/30.8 | 44/622/2526 | 0.02/0.32/1.65 | 1/10/17 | 0.0% |
| `biomesoplenty:gravel_beach` | 273 | 1.6/6.3/11.5 | 44/591/2356 | 0.06/0.73/3.38 | 1/9/17 | 0.0% |

### 3f. Rule bottleneck diagnostics

Per-rule joint pass rate vs. each individual condition's own pass rate (tightest first) -- the fastest way to spot which single condition is strangling a rule in a compounding-narrow-AND case. Showing the 20 rules with the lowest nonzero joint pass rate.

- `minecraft:cherry_grove` (zone=lowland, rarity=10.0): joint pass rate 0.000%, tightest condition: `900 <= elevationM <= 1000` (1.229%)
  - all conditions: 900 <= elevationM <= 1000 (1.229%), 12 <= temperatureC <= 18.5 (13.728%), 0.58 <= moisture <= 0.9 (14.263%), cherryNoise > 0.15 (22.381%), 1100.0 <= precipitationMm <= 2600 (22.636%), 0.3 <= treeCoverage <= 0.7 (46.183%), slope <= 0.52 (87.015%)
- `biomesoplenty:highland` (zone=mountain, rarity=1000.0): joint pass rate 0.000%, tightest condition: `2500 <= elevationM <= 3600` (0.865%)
  - all conditions: 2500 <= elevationM <= 3600 (0.865%), 3 <= temperatureC <= 10 (14.705%), treeCoverage <= 0.01 (26.281%), variantNoise > 0.12 (26.964%), moisture >= 0.25 (69.097%), snowy == False (95.433%), bareSlope == False (98.069%)
- `biomesoplenty:highland` (zone=mountain, rarity=1000.0): joint pass rate 0.000%, tightest condition: `3600 <= elevationM <= 4600` (0.517%)
  - all conditions: 3600 <= elevationM <= 4600 (0.517%), 3 <= temperatureC <= 10 (14.705%), treeCoverage <= 0.01 (26.281%), variantNoise > 0.12 (26.964%), moisture >= 0.25 (69.097%), snowy == False (95.433%), bareSlope == False (98.069%)
- `biomesoplenty:moor` (zone=mountain, rarity=1000.0): joint pass rate 0.000%, tightest condition: `2500 <= elevationM <= 3600` (0.865%)
  - all conditions: 2500 <= elevationM <= 3600 (0.865%), 3 <= temperatureC <= 10 (14.705%), treeCoverage <= 0.01 (26.281%), variantNoise < -0.12 (27.036%), moisture >= 0.4 (54.018%), snowy == False (95.433%), bareSlope == False (98.069%)
- `minecraft:meadow` (zone=mountain, rarity=2.0): joint pass rate 0.000%, tightest condition: `3600 <= elevationM <= 4600` (0.517%)
  - all conditions: 3600 <= elevationM <= 4600 (0.517%), 3 <= temperatureC <= 10 (14.705%), treeCoverage <= 0.01 (26.281%), moisture >= 0.2 (75.018%), snowy == False (95.433%), bareSlope == False (98.069%)
- `minecraft:cherry_grove` (zone=lowland, rarity=10.0): joint pass rate 0.000%, tightest condition: `cherryNoise > 0.29` (7.169%)
  - all conditions: cherryNoise > 0.29 (7.169%), 12 <= temperatureC <= 18.5 (13.728%), 0.58 <= moisture <= 0.9 (14.263%), elevationM >= 560 (15.934%), 1100.0 <= precipitationMm <= 2600 (22.636%), 0.3 <= treeCoverage <= 0.7 (46.183%), slope <= 0.52 (87.015%), elevationM <= 900 (89.690%)
- `minecraft:meadow` (zone=mountain, rarity=2.0): joint pass rate 0.000%, tightest condition: `2500 <= elevationM <= 3600` (0.865%)
  - all conditions: 2500 <= elevationM <= 3600 (0.865%), 3 <= temperatureC <= 10 (14.705%), treeCoverage <= 0.01 (26.281%), moisture >= 0.2 (75.018%), snowy == False (95.433%), bareSlope == False (98.069%)
- `biomesoplenty:highland` (zone=mountain, rarity=1000.0): joint pass rate 0.000%, tightest condition: `2500 <= elevationM <= 3600` (0.865%)
  - all conditions: 2500 <= elevationM <= 3600 (0.865%), -5 <= temperatureC <= 3 (10.808%), treeCoverage <= 0.01 (26.281%), variantNoise > 0.12 (26.964%), moisture >= 0.25 (69.097%), snowy == False (95.433%), bareSlope == False (98.069%)
- `biomesoplenty:highland` (zone=mountain, rarity=1000.0): joint pass rate 0.000%, tightest condition: `3600 <= elevationM <= 4600` (0.517%)
  - all conditions: 3600 <= elevationM <= 4600 (0.517%), -5 <= temperatureC <= 3 (10.808%), treeCoverage <= 0.01 (26.281%), variantNoise > 0.12 (26.964%), moisture >= 0.25 (69.097%), snowy == False (95.433%), bareSlope == False (98.069%)
- `minecraft:snowy_taiga` (zone=mountain, rarity=1000.0): joint pass rate 0.001%, tightest condition: `3600 <= elevationM <= 4600` (0.517%)
  - all conditions: 3600 <= elevationM <= 4600 (0.517%), temperatureC < -5 (2.522%), variantNoise < -0.12 (27.036%), 0.3 <= treeCoverage <= 0.7 (46.183%), snowy == False (95.433%)
- `minecraft:cherry_grove` (zone=lowland, rarity=10.0): joint pass rate 0.001%, tightest condition: `900 <= elevationM <= 1000` (1.229%)
  - all conditions: 900 <= elevationM <= 1000 (1.229%), 0.9001 <= moisture <= 1.35 (10.862%), 12 <= temperatureC <= 18.5 (13.728%), treeCoverage >= 0.95 (14.863%), 1100.0 <= precipitationMm <= 2600 (22.636%), cherryNoise > 0.11 (28.688%), slope <= 0.52 (87.015%)
- `minecraft:cherry_grove` (zone=lowland, rarity=10.0): joint pass rate 0.001%, tightest condition: `900 <= elevationM <= 1000` (1.229%)
  - all conditions: 900 <= elevationM <= 1000 (1.229%), 12 <= temperatureC <= 18.5 (13.728%), 0.58 <= moisture <= 0.9 (14.263%), cherryNoise > 0.15 (22.381%), 1100.0 <= precipitationMm <= 2600 (22.636%), treeCoverage >= 0.8 (27.536%), slope <= 0.52 (87.015%)
- `minecraft:cherry_grove` (zone=lowland, rarity=10.0): joint pass rate 0.001%, tightest condition: `cherryNoise > 0.29` (7.169%)
  - all conditions: cherryNoise > 0.29 (7.169%), 12 <= temperatureC <= 18.5 (13.728%), 0.58 <= moisture <= 0.9 (14.263%), elevationM >= 560 (15.934%), 1100.0 <= precipitationMm <= 2600 (22.636%), treeCoverage >= 0.8 (27.536%), slope <= 0.52 (87.015%), elevationM <= 900 (89.690%)
- `biomesoplenty:tundra` (zone=mountain, rarity=1000.0): joint pass rate 0.001%, tightest condition: `elevationM >= 4600` (0.644%)
  - all conditions: elevationM >= 4600 (0.644%), 3 <= temperatureC <= 10 (14.705%), treeCoverage <= 0.01 (26.281%), variantNoise > 0.12 (26.964%), snowy == False (95.433%), bareSlope == False (98.069%)
- `biomesoplenty:snowy_fir_clearing` (zone=mountain, rarity=1000.0): joint pass rate 0.001%, tightest condition: `2500 <= elevationM <= 3600` (0.865%)
  - all conditions: 2500 <= elevationM <= 3600 (0.865%), temperatureC < -5 (2.522%), variantNoise > 0.12 (26.964%), 0.3 <= treeCoverage <= 0.4 (31.540%), snowy == False (95.433%)
- `minecraft:snowy_taiga` (zone=mountain, rarity=1000.0): joint pass rate 0.001%, tightest condition: `2500 <= elevationM <= 3600` (0.865%)
  - all conditions: 2500 <= elevationM <= 3600 (0.865%), temperatureC < -5 (2.522%), variantNoise < -0.12 (27.036%), 0.3 <= treeCoverage <= 0.7 (46.183%), snowy == False (95.433%)
- `minecraft:meadow` (zone=mountain, rarity=1000.0): joint pass rate 0.001%, tightest condition: `elevationM >= 4600` (0.644%)
  - all conditions: elevationM >= 4600 (0.644%), -5 <= temperatureC <= 3 (10.808%), treeCoverage <= 0.01 (26.281%), variantNoise < -0.12 (27.036%), moisture >= 0.2 (75.018%), slope <= 0.6 (90.793%), snowy == False (95.433%), bareSlope == False (98.069%)
- `minecraft:cherry_grove` (zone=lowland, rarity=10.0): joint pass rate 0.001%, tightest condition: `900 <= elevationM <= 1000` (1.229%)
  - all conditions: 900 <= elevationM <= 1000 (1.229%), 0.9001 <= moisture <= 1.35 (10.862%), 12 <= temperatureC <= 18.5 (13.728%), cherryNoise > 0.14 (23.885%), treeCoverage >= 0.8 (27.536%), 360 <= precipitationMm <= 1100 (43.332%), slope <= 0.52 (87.015%)
- `biomesoplenty:snowy_fir_clearing` (zone=mountain, rarity=1000.0): joint pass rate 0.001%, tightest condition: `3600 <= elevationM <= 4600` (0.517%)
  - all conditions: 3600 <= elevationM <= 4600 (0.517%), temperatureC < -5 (2.522%), variantNoise > 0.12 (26.964%), 0.3 <= treeCoverage <= 0.4 (31.540%), snowy == False (95.433%)
- `minecraft:cherry_grove` (zone=lowland, rarity=10.0): joint pass rate 0.001%, tightest condition: `cherryNoise > 0.32` (5.209%)
  - all conditions: cherryNoise > 0.32 (5.209%), 12 <= temperatureC <= 18.5 (13.728%), 200 <= elevationM <= 560 (14.161%), 0.58 <= moisture <= 0.9 (14.263%), treeCoverage >= 0.8 (27.536%), 360 <= precipitationMm <= 1100 (43.332%), slope >= 0.12 (67.030%), slope <= 0.52 (87.015%)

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

**249 rule(s)** below 0.500%:

- `biomesoplenty:aspen_glade` (zone=mountain, rarity=1000.0): This rule's conditions are all individually satisfiable, but their conjunction only matches 0.0127% of sampled climate -- below the 0.50% bar. Tightest single condition: '2500 <= elevationM <= 3600' (0.865% alone), but no single condition is broken; it's the AND of several moderately-narrow conditions compounding multiplicatively. Full condition list: 2500 <= elevationM <= 3600 (0.865%), 10 <= temperatureC <= 18 (16.484%), variantNoise < -0.12 (27.036%), 0.3 <= treeCoverage <= 0.4 (31.540%), snowy == False (95.433%).
- `biomesoplenty:auroral_garden` (zone=lowland, rarity=10.0): This rule's conditions are all individually satisfiable, but their conjunction only matches 0.0770% of sampled climate -- below the 0.50% bar. Tightest single condition: 'snowy == True' (4.567% alone), but no single condition is broken; it's the AND of several moderately-narrow conditions compounding multiplicatively. Full condition list: snowy == True (4.567%), paleNoise > 0.3 (6.508%), 0.0 <= treeCoverage <= 0.35 (57.821%).
- `biomesoplenty:auroral_garden` (zone=mountain, rarity=10.0): This rule's conditions are all individually satisfiable, but their conjunction only matches 0.0067% of sampled climate -- below the 0.50% bar. Tightest single condition: '2500 <= elevationM <= 3600' (0.865% alone), but no single condition is broken; it's the AND of several moderately-narrow conditions compounding multiplicatively. Full condition list: 2500 <= elevationM <= 3600 (0.865%), snowy == True (4.567%), paleNoise > 0.15 (22.415%), treeCoverage <= 0.01 (26.281%), slope <= 0.9 (97.481%).
- `biomesoplenty:auroral_garden` (zone=mountain, rarity=10.0): This rule's conditions are all individually satisfiable, but their conjunction only matches 0.0058% of sampled climate -- below the 0.50% bar. Tightest single condition: '2500 <= elevationM <= 3600' (0.865% alone), but no single condition is broken; it's the AND of several moderately-narrow conditions compounding multiplicatively. Full condition list: 2500 <= elevationM <= 3600 (0.865%), temperatureC < -5 (2.522%), paleNoise > 0.15 (22.415%), treeCoverage <= 0.01 (26.281%), snowy == False (95.433%), slope <= 0.9 (97.481%).
- `biomesoplenty:auroral_garden` (zone=mountain, rarity=10.0): This rule's conditions are all individually satisfiable, but their conjunction only matches 0.0061% of sampled climate -- below the 0.50% bar. Tightest single condition: '3600 <= elevationM <= 4600' (0.517% alone), but no single condition is broken; it's the AND of several moderately-narrow conditions compounding multiplicatively. Full condition list: 3600 <= elevationM <= 4600 (0.517%), snowy == True (4.567%), paleNoise > 0.15 (22.415%), treeCoverage <= 0.01 (26.281%), slope <= 0.9 (97.481%).
- `biomesoplenty:auroral_garden` (zone=mountain, rarity=10.0): This rule's conditions are all individually satisfiable, but their conjunction only matches 0.0050% of sampled climate -- below the 0.50% bar. Tightest single condition: '3600 <= elevationM <= 4600' (0.517% alone), but no single condition is broken; it's the AND of several moderately-narrow conditions compounding multiplicatively. Full condition list: 3600 <= elevationM <= 4600 (0.517%), temperatureC < -5 (2.522%), paleNoise > 0.15 (22.415%), treeCoverage <= 0.01 (26.281%), snowy == False (95.433%), slope <= 0.9 (97.481%).
- `biomesoplenty:auroral_garden` (zone=mountain, rarity=1000.0): This rule's conditions are all individually satisfiable, but their conjunction only matches 0.0095% of sampled climate -- below the 0.50% bar. Tightest single condition: 'elevationM >= 4600' (0.644% alone), but no single condition is broken; it's the AND of several moderately-narrow conditions compounding multiplicatively. Full condition list: elevationM >= 4600 (0.644%), snowy == True (4.567%), paleNoise > 0.15 (22.415%), treeCoverage <= 0.01 (26.281%), slope <= 0.9 (97.481%).
- `biomesoplenty:cold_desert` (zone=lowland, rarity=10.0): This rule's conditions are all individually satisfiable, but their conjunction only matches 0.0978% of sampled climate -- below the 0.50% bar. Tightest single condition: '-25 <= temperatureC <= -2' (5.095% alone), but no single condition is broken; it's the AND of several moderately-narrow conditions compounding multiplicatively. Full condition list: -25 <= temperatureC <= -2 (5.095%), precipitationMm <= 150 (14.065%), moisture <= 0.2 (24.982%), treeCoverage <= 0.02 (26.281%), regionNoise > 0.0967 (33.314%), snowy == False (95.433%).
- `biomesoplenty:coniferous_forest` (zone=mountain, rarity=1000.0): This rule's conditions are all individually satisfiable, but their conjunction only matches 0.0120% of sampled climate -- below the 0.50% bar. Tightest single condition: '2500 <= elevationM <= 3600' (0.865% alone), but no single condition is broken; it's the AND of several moderately-narrow conditions compounding multiplicatively. Full condition list: 2500 <= elevationM <= 3600 (0.865%), -5 <= temperatureC <= 3 (10.808%), variantNoise > 0.12 (26.964%), treeCoverage >= 0.6 (42.179%), snowy == False (95.433%).
- `biomesoplenty:coniferous_forest` (zone=mountain, rarity=1000.0): This rule's conditions are all individually satisfiable, but their conjunction only matches 0.0159% of sampled climate -- below the 0.50% bar. Tightest single condition: '3600 <= elevationM <= 4600' (0.517% alone), but no single condition is broken; it's the AND of several moderately-narrow conditions compounding multiplicatively. Full condition list: 3600 <= elevationM <= 4600 (0.517%), -5 <= temperatureC <= 3 (10.808%), variantNoise > 0.12 (26.964%), treeCoverage >= 0.6 (42.179%), snowy == False (95.433%).
- `biomesoplenty:coniferous_forest` (zone=mountain, rarity=1000.0): This rule's conditions are all individually satisfiable, but their conjunction only matches 0.0377% of sampled climate -- below the 0.50% bar. Tightest single condition: '2500 <= elevationM <= 3600' (0.865% alone), but no single condition is broken; it's the AND of several moderately-narrow conditions compounding multiplicatively. Full condition list: 2500 <= elevationM <= 3600 (0.865%), 3 <= temperatureC <= 10 (14.705%), variantNoise > 0.12 (26.964%), treeCoverage >= 0.6 (42.179%), snowy == False (95.433%).
- `biomesoplenty:coniferous_forest` (zone=mountain, rarity=1000.0): This rule's conditions are all individually satisfiable, but their conjunction only matches 0.0112% of sampled climate -- below the 0.50% bar. Tightest single condition: '3600 <= elevationM <= 4600' (0.517% alone), but no single condition is broken; it's the AND of several moderately-narrow conditions compounding multiplicatively. Full condition list: 3600 <= elevationM <= 4600 (0.517%), 3 <= temperatureC <= 10 (14.705%), variantNoise > 0.12 (26.964%), treeCoverage >= 0.6 (42.179%), snowy == False (95.433%).
- `biomesoplenty:coniferous_forest` (zone=mountain, rarity=1000.0): This rule's conditions are all individually satisfiable, but their conjunction only matches 0.0056% of sampled climate -- below the 0.50% bar. Tightest single condition: '3600 <= elevationM <= 4600' (0.517% alone), but no single condition is broken; it's the AND of several moderately-narrow conditions compounding multiplicatively. Full condition list: 3600 <= elevationM <= 4600 (0.517%), 10 <= temperatureC <= 18 (16.484%), variantNoise > 0.12 (26.964%), treeCoverage >= 0.6 (42.179%), snowy == False (95.433%).
- `biomesoplenty:crag` (zone=mountain, rarity=1000.0): This rule's conditions are all individually satisfiable, but their conjunction only matches 0.0238% of sampled climate -- below the 0.50% bar. Tightest single condition: 'bareSlope == True' (1.931% alone), but no single condition is broken; it's the AND of several moderately-narrow conditions compounding multiplicatively. Full condition list: bareSlope == True (1.931%), -5 <= temperatureC <= 3 (10.808%), variantNoise > 0.12 (26.964%), snowy == False (95.433%).
- `biomesoplenty:crag` (zone=mountain, rarity=1000.0): This rule's conditions are all individually satisfiable, but their conjunction only matches 0.0430% of sampled climate -- below the 0.50% bar. Tightest single condition: 'bareSlope == True' (1.931% alone), but no single condition is broken; it's the AND of several moderately-narrow conditions compounding multiplicatively. Full condition list: bareSlope == True (1.931%), 3 <= temperatureC <= 10 (14.705%), variantNoise > 0.12 (26.964%), snowy == False (95.433%).
- `biomesoplenty:crag` (zone=mountain, rarity=1000.0): This rule's conditions are all individually satisfiable, but their conjunction only matches 0.0130% of sampled climate -- below the 0.50% bar. Tightest single condition: 'bareSlope == True' (1.931% alone), but no single condition is broken; it's the AND of several moderately-narrow conditions compounding multiplicatively. Full condition list: bareSlope == True (1.931%), 10 <= temperatureC <= 18 (16.484%), variantNoise > 0.12 (26.964%), temperatureC < 12 (31.958%), snowy == False (95.433%).
- `biomesoplenty:fir_clearing` (zone=mountain, rarity=1000.0): This rule's conditions are all individually satisfiable, but their conjunction only matches 0.0038% of sampled climate -- below the 0.50% bar. Tightest single condition: '2500 <= elevationM <= 3600' (0.865% alone), but no single condition is broken; it's the AND of several moderately-narrow conditions compounding multiplicatively. Full condition list: 2500 <= elevationM <= 3600 (0.865%), -5 <= temperatureC <= 3 (10.808%), variantNoise > 0.12 (26.964%), 0.3 <= treeCoverage <= 0.4 (31.540%), snowy == False (95.433%).
- `biomesoplenty:fir_clearing` (zone=mountain, rarity=1000.0): This rule's conditions are all individually satisfiable, but their conjunction only matches 0.0049% of sampled climate -- below the 0.50% bar. Tightest single condition: '3600 <= elevationM <= 4600' (0.517% alone), but no single condition is broken; it's the AND of several moderately-narrow conditions compounding multiplicatively. Full condition list: 3600 <= elevationM <= 4600 (0.517%), -5 <= temperatureC <= 3 (10.808%), variantNoise > 0.12 (26.964%), 0.3 <= treeCoverage <= 0.4 (31.540%), snowy == False (95.433%).
- `biomesoplenty:fir_clearing` (zone=mountain, rarity=1000.0): This rule's conditions are all individually satisfiable, but their conjunction only matches 0.0157% of sampled climate -- below the 0.50% bar. Tightest single condition: '2500 <= elevationM <= 3600' (0.865% alone), but no single condition is broken; it's the AND of several moderately-narrow conditions compounding multiplicatively. Full condition list: 2500 <= elevationM <= 3600 (0.865%), 3 <= temperatureC <= 10 (14.705%), variantNoise > 0.12 (26.964%), 0.3 <= treeCoverage <= 0.4 (31.540%), snowy == False (95.433%).
- `biomesoplenty:fir_clearing` (zone=mountain, rarity=1000.0): This rule's conditions are all individually satisfiable, but their conjunction only matches 0.0041% of sampled climate -- below the 0.50% bar. Tightest single condition: '3600 <= elevationM <= 4600' (0.517% alone), but no single condition is broken; it's the AND of several moderately-narrow conditions compounding multiplicatively. Full condition list: 3600 <= elevationM <= 4600 (0.517%), 3 <= temperatureC <= 10 (14.705%), variantNoise > 0.12 (26.964%), 0.3 <= treeCoverage <= 0.4 (31.540%), snowy == False (95.433%).
- `biomesoplenty:fir_clearing` (zone=mountain, rarity=1000.0): This rule's conditions are all individually satisfiable, but their conjunction only matches 0.0037% of sampled climate -- below the 0.50% bar. Tightest single condition: '3600 <= elevationM <= 4600' (0.517% alone), but no single condition is broken; it's the AND of several moderately-narrow conditions compounding multiplicatively. Full condition list: 3600 <= elevationM <= 4600 (0.517%), 10 <= temperatureC <= 18 (16.484%), variantNoise > 0.12 (26.964%), 0.3 <= treeCoverage <= 0.4 (31.540%), snowy == False (95.433%).
- `biomesoplenty:grassland` (zone=mountain, rarity=1000.0): This rule's conditions are all individually satisfiable, but their conjunction only matches 0.1020% of sampled climate -- below the 0.50% bar. Tightest single condition: 'cherryNoise < -0.25' (10.446% alone), but no single condition is broken; it's the AND of several moderately-narrow conditions compounding multiplicatively. Full condition list: cherryNoise < -0.25 (10.446%), treeCoverage <= 0.01 (26.281%), temperatureC < 12 (31.958%), 0.15 <= moisture <= 0.6 (40.077%), snowy == False (95.433%), temperatureC >= -5 (97.478%), bareSlope == False (98.069%).
- `biomesoplenty:highland` (zone=mountain, rarity=1000.0): This rule's conditions are all individually satisfiable, but their conjunction only matches 0.0004% of sampled climate -- below the 0.50% bar. Tightest single condition: '2500 <= elevationM <= 3600' (0.865% alone), but no single condition is broken; it's the AND of several moderately-narrow conditions compounding multiplicatively. Full condition list: 2500 <= elevationM <= 3600 (0.865%), -5 <= temperatureC <= 3 (10.808%), treeCoverage <= 0.01 (26.281%), variantNoise > 0.12 (26.964%), moisture >= 0.25 (69.097%), snowy == False (95.433%), bareSlope == False (98.069%).
- `biomesoplenty:highland` (zone=mountain, rarity=1000.0): This rule's conditions are all individually satisfiable, but their conjunction only matches 0.0004% of sampled climate -- below the 0.50% bar. Tightest single condition: '3600 <= elevationM <= 4600' (0.517% alone), but no single condition is broken; it's the AND of several moderately-narrow conditions compounding multiplicatively. Full condition list: 3600 <= elevationM <= 4600 (0.517%), -5 <= temperatureC <= 3 (10.808%), treeCoverage <= 0.01 (26.281%), variantNoise > 0.12 (26.964%), moisture >= 0.25 (69.097%), snowy == False (95.433%), bareSlope == False (98.069%).
- `biomesoplenty:highland` (zone=mountain, rarity=1000.0): This rule's conditions are all individually satisfiable, but their conjunction only matches 0.0000% of sampled climate -- below the 0.50% bar. Tightest single condition: '2500 <= elevationM <= 3600' (0.865% alone), but no single condition is broken; it's the AND of several moderately-narrow conditions compounding multiplicatively. Full condition list: 2500 <= elevationM <= 3600 (0.865%), 3 <= temperatureC <= 10 (14.705%), treeCoverage <= 0.01 (26.281%), variantNoise > 0.12 (26.964%), moisture >= 0.25 (69.097%), snowy == False (95.433%), bareSlope == False (98.069%).
- `biomesoplenty:highland` (zone=mountain, rarity=1000.0): This rule's conditions are all individually satisfiable, but their conjunction only matches 0.0000% of sampled climate -- below the 0.50% bar. Tightest single condition: '3600 <= elevationM <= 4600' (0.517% alone), but no single condition is broken; it's the AND of several moderately-narrow conditions compounding multiplicatively. Full condition list: 3600 <= elevationM <= 4600 (0.517%), 3 <= temperatureC <= 10 (14.705%), treeCoverage <= 0.01 (26.281%), variantNoise > 0.12 (26.964%), moisture >= 0.25 (69.097%), snowy == False (95.433%), bareSlope == False (98.069%).
- `biomesoplenty:hot_springs` (zone=mountain, rarity=1.0): This rule's conditions are all individually satisfiable, but their conjunction only matches 0.0050% of sampled climate -- below the 0.50% bar. Tightest single condition: '2500 <= elevationM <= 3600' (0.865% alone), but no single condition is broken; it's the AND of several moderately-narrow conditions compounding multiplicatively. Full condition list: 2500 <= elevationM <= 3600 (0.865%), flowerNoise > 0.38 (2.516%), -5 <= temperatureC <= 10 (25.513%), moisture >= 0.4 (54.018%), slope <= 0.6 (90.793%), snowy == False (95.433%).
- `biomesoplenty:hot_springs` (zone=mountain, rarity=1.0): This rule's conditions are all individually satisfiable, but their conjunction only matches 0.0025% of sampled climate -- below the 0.50% bar. Tightest single condition: '3600 <= elevationM <= 4600' (0.517% alone), but no single condition is broken; it's the AND of several moderately-narrow conditions compounding multiplicatively. Full condition list: 3600 <= elevationM <= 4600 (0.517%), flowerNoise > 0.38 (2.516%), -5 <= temperatureC <= 10 (25.513%), moisture >= 0.4 (54.018%), slope <= 0.6 (90.793%), snowy == False (95.433%).
- `biomesoplenty:jade_cliffs` (zone=mountain, rarity=1000.0): This rule's conditions are all individually satisfiable, but their conjunction only matches 0.0106% of sampled climate -- below the 0.50% bar. Tightest single condition: 'bareSlope == True' (1.931% alone), but no single condition is broken; it's the AND of several moderately-narrow conditions compounding multiplicatively. Full condition list: bareSlope == True (1.931%), 10 <= temperatureC <= 18 (16.484%), variantNoise > 0.12 (26.964%), moisture >= 0.3 (63.430%), temperatureC >= 12 (68.042%), snowy == False (95.433%).
- `biomesoplenty:jade_cliffs` (zone=mountain, rarity=1000.0): This rule's conditions are all individually satisfiable, but their conjunction only matches 0.0430% of sampled climate -- below the 0.50% bar. Tightest single condition: 'bareSlope == True' (1.931% alone), but no single condition is broken; it's the AND of several moderately-narrow conditions compounding multiplicatively. Full condition list: bareSlope == True (1.931%), variantNoise > 0.12 (26.964%), 18 <= temperatureC <= 60 (55.480%), moisture >= 0.3 (63.430%), snowy == False (95.433%).
