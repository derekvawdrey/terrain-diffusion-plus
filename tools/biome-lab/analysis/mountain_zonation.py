#!/usr/bin/env python3
"""Rebuild the mountain zone (elevation > 2500 m) of the bundled biome catalog as an altitudinal zonation.

usage: mountain_zonation.py <resources dir holding biome_catalog.json + biome_catalog_BoP.json>   (idempotent)

Every `zone: mountain` rule in both files is replaced by the rule set below (cherry_grove's own mountain rules are
kept as they are: an accent with its own noise gate). The design (user, 2026-11-28: "in the high mountains biomes
should be varied more, but still make sense grouped together"):

  * a pixel's THERMAL CLASS comes from its temperature -- frozen (snowy, or below -5 C), cold (-5..3), cool (3..10),
    temperate (10..18), warm (18+) -- plus an ARID overlay (moisture < 0.2);
  * its BAND comes from elevation: montane 2500-3600 m, subalpine 3600-4600 m, alpine 4600 m+.  Outside the warm
    mountain belts temperature already falls with height, so the classes stack into bands by themselves; inside a
    belt the lapse rate is shallow and the elevation bands carry the zonation;
  * within a (class, band) the tree cover and the bare-slope flag pick forest / open woodland / open ground / rock,
    and 2-4 compatible alternatives share each niche on weight, so the rule engine's per-biome competition field
    (1800-block patches) lays them out as whole mountainsides of one kind.  Every niche keeps a vanilla candidate,
    so a vanilla-only install still gets a complete zonation; BoP adds alternatives.
  * frozen / jagged peaks only on frozen summits; volcano and volcanic plains only inside a rare volcanic region
    (regionNoise >= VOLCANIC_REGION, the hottest core of province C), applied to the matching lowland rules too so
    the volcanic foothills meet the volcanic summits; hot springs become a small flowerNoise-gated accent.
"""
import json, os, sys

VOLCANIC_REGION = 0.52      # ~0.9% of the world by area (regionNoise quantiles); was 0.23-0.33 (~16%)
M, S, A = (2500, 3600), (3600, 4600), (4600, 99999)
A1, A2 = (4600, 5000), (5000, 99999)   # alpine: last krummholz / open woodland, then none
FROZEN, COLD, COOL, TEMPERATE, WARM = 'frozen', (-5, 3), (3, 10), (10, 18), (18, 60)


def c(var, op, v, v2=None):
    d = {'variable': var, 'op': op}
    if op == 'eq' and isinstance(v, bool): d['bool'] = v
    else: d['value'] = v
    if v2 is not None: d['value2'] = v2
    return d

def band(b):
    lo, hi = b
    return [c('elevationM', 'gte', lo)] if hi >= 99999 else [c('elevationM', 'between', lo, hi)]

TC_FOREST = [c('treeCoverage', 'gte', 0.6)]
TC_SPARSE = [c('treeCoverage', 'between', 0.3, 0.4)]
TC_WOOD = [c('treeCoverage', 'between', 0.3, 0.7)]
TC_OPEN = [c('treeCoverage', 'lte', 0.01), c('bareSlope', 'eq', False)]
BARE = [c('bareSlope', 'eq', True)]

RULES = {}   # key -> list of rules

def add(key, rarity, conds, noise=None, cls=None, bands=(None,), override=False):
    """cls: a (lo, hi) temperature window -> also requires snowy=False; FROZEN -> two rules (snowy, or < -5 C)."""
    for b in bands:
        bc = band(b) if b else []
        variants = []
        if cls == FROZEN:
            variants = [[c('snowy', 'eq', True)], [c('temperatureC', 'lt', -5), c('snowy', 'eq', False)]]
        elif cls is not None:
            variants = [[c('temperatureC', 'between', cls[0], cls[1]), c('snowy', 'eq', False)]]
        else:
            variants = [[]]
        for v in variants:
            r = {'zone': 'mountain', 'rarity': rarity, 'conditions': v + bc + conds}
            if noise: r['noiseConditions'] = noise
            if override: r['override'] = True
            RULES.setdefault(key, []).append(r)

V, B = 'minecraft:', 'biomesoplenty:'

# Flavour patches: within a niche the vanilla base competes everywhere, and one alternative takes the patches where
# variantNoise (650-block wavelength) is high (X) and another where it is low (Y). The same field selects the
# flavour in every band, so a patch reads top to bottom as one kind of mountainside (e.g. X: coniferous forest ->
# fir clearings / highland -> crag; Y: old-growth spruce -> meadow / moor -> gravel), and neighbouring patches differ.
X = [c('variantNoise', 'gt', 0.12)]
Y = [c('variantNoise', 'lt', -0.12)]
MEADOW_MOIST = 0.2   # 2026-11-29: was 0.4; mountain meadows reach into the drier half of the open niche
WB, WA = 2.0, 1000.0  # base weight, flavour-alternative weight. The competition field is smooth (1800-block patches), so a
                      # merely larger weight still loses wherever its own field runs low; 1000 makes the noise gate decide
                      # inside its patch while volcano (override) still beats it.

# ---------------- frozen: snowy or below -5 C ----------------
add(V + 'snowy_taiga', WB, [c('treeCoverage', 'gte', 0.8)], cls=FROZEN, bands=(M, S))
add(B + 'snowy_coniferous_forest', WA, [c('treeCoverage', 'gte', 0.6)], X, cls=FROZEN, bands=(M, S))
add(V + 'grove', 2.5, TC_WOOD, cls=FROZEN, bands=(M, S))
add(V + 'grove', 1.5, [c('treeCoverage', 'gte', 0.8)], cls=FROZEN, bands=(M, S))
# treeline: above 4600 m frozen tree cover is only krummholz
add(V + 'grove', 2.5, [c('treeCoverage', 'gte', 0.3)], cls=FROZEN, bands=(A,))
add(B + 'snowy_fir_clearing', WA, [c('treeCoverage', 'gte', 0.3)], X, cls=FROZEN, bands=(A,))
add(B + 'snowy_fir_clearing', WA, TC_SPARSE, X, cls=FROZEN, bands=(M, S))
add(V + 'grove', WA, [c('treeCoverage', 'gte', 0.8)], Y, cls=FROZEN, bands=(M, S))   # (no broadleaf above the conifers)
add(V + 'snowy_taiga', WA, TC_WOOD, Y, cls=FROZEN, bands=(M, S))
add(V + 'snowy_slopes', 3.0, [c('treeCoverage', 'lte', 0.01)], cls=FROZEN, bands=(M, S))
add(V + 'snowy_slopes', 1.5, [c('treeCoverage', 'lte', 0.01), c('slope', 'lte', 0.6), c('elevationM', 'lte', 5200)], cls=FROZEN, bands=(A,))
add(B + 'auroral_garden', 10.0, [c('treeCoverage', 'lte', 0.01), c('slope', 'lte', 0.9)], [c('paleNoise', 'gt', 0.15)], cls=FROZEN, bands=(M, S))
add(V + 'jagged_peaks', 4.0, [c('treeCoverage', 'lte', 0.01), c('slope', 'gt', 0.75), c('elevationM', 'gte', 4000)], cls=FROZEN)
add(V + 'frozen_peaks', 4.0, [c('treeCoverage', 'lte', 0.01), c('slope', 'lte', 0.9)], cls=FROZEN, bands=(A,))
add(V + 'frozen_peaks', 3.0, [c('treeCoverage', 'lte', 0.01), c('elevationM', 'gte', 5500)], cls=FROZEN)

# ---------------- cold (-5..3 C) and cool (3..10 C): conifer montane -> clearings/meadows -> rock ----------------
for cls in (COLD, COOL):
    add(V + 'taiga', WB, TC_FOREST, cls=cls, bands=(M, S))
    add(B + 'coniferous_forest', WA, TC_FOREST, X, cls=cls, bands=(M, S))
    add(V + 'old_growth_spruce_taiga', WA, TC_FOREST, Y, cls=cls, bands=(M, S))
    add(V + 'windswept_forest', 3.0, TC_SPARSE + [c('slope', 'gt', 0.38)], cls=cls, bands=(M, S))
    add(V + 'taiga', WB, TC_SPARSE + [c('slope', 'lte', 0.38)], cls=cls, bands=(M, S))
    add(B + 'fir_clearing', WA, TC_SPARSE, X, cls=cls, bands=(M, S))
    add(V + 'meadow', WB, TC_OPEN + [c('moisture', 'gte', MEADOW_MOIST)], cls=cls, bands=(M, S))
    add(V + 'windswept_hills', WB, TC_OPEN + [c('moisture', 'lt', 0.4)], cls=cls, bands=(M, S))
    add(B + 'highland', WA, TC_OPEN + [c('moisture', 'gte', 0.25)], X, cls=cls, bands=(M, S))
    add(V + 'windswept_hills', WB, TC_OPEN, cls=cls, bands=(A,))
    add(B + 'tundra', WA, TC_OPEN, X, cls=cls, bands=(A,))
    add(V + 'meadow', WA, TC_OPEN + [c('moisture', 'gte', MEADOW_MOIST), c('slope', 'lte', 0.6)], Y, cls=cls, bands=(A,))
    add(V + 'stony_peaks', WB, BARE, cls=cls)
    add(B + 'crag', WA, BARE, X, cls=cls)
    add(V + 'windswept_gravelly_hills', WA, BARE, Y, cls=cls)
add(B + 'tundra', WA, TC_OPEN, Y, cls=COLD, bands=(M, S))
add(B + 'moor', WA, TC_OPEN + [c('moisture', 'gte', 0.4)], Y, cls=COOL, bands=(M, S))
add(B + 'maple_woods', 1.5, TC_FOREST + [c('temperatureC', 'gte', 7)], cls=COOL, bands=(M,))   # broadleaf only at the warm foot

# ---------------- temperate (10..18 C): broadleaf montane -> meadows -> rock / karst cliffs ----------------
T = TEMPERATE
add(V + 'forest', WB, TC_FOREST, cls=T, bands=(M,))
add(B + 'seasonal_forest', WA, TC_FOREST, X, cls=T, bands=(M,))
add(V + 'birch_forest', WA, TC_FOREST, Y, cls=T, bands=(M,))
add(B + 'maple_woods', 1.5, TC_FOREST, cls=T, bands=(M,))
add(V + 'taiga', WB, TC_FOREST, cls=T, bands=(S,))
add(B + 'coniferous_forest', WA, TC_FOREST, X, cls=T, bands=(S,))
add(V + 'windswept_forest', 3.0, TC_SPARSE + [c('slope', 'gt', 0.38)], cls=T, bands=(M, S))
add(V + 'meadow', WB, TC_SPARSE + [c('slope', 'lte', 0.38)], cls=T, bands=(M, S))
add(B + 'woodland', WA, TC_SPARSE, X, cls=T, bands=(M,))
add(B + 'aspen_glade', WA, TC_SPARSE, Y, cls=T, bands=(M,))
add(B + 'fir_clearing', WA, TC_SPARSE, X, cls=T, bands=(S,))
add(V + 'windswept_hills', WA, TC_SPARSE, Y, cls=T, bands=(S,))
add(V + 'meadow', WB, TC_OPEN + [c('moisture', 'gte', MEADOW_MOIST)], cls=T)
add(V + 'windswept_hills', WB, TC_OPEN + [c('moisture', 'lt', 0.4)], cls=T)
add(B + 'highland', WA, TC_OPEN + [c('moisture', 'gte', 0.25)], X, cls=T)
add(B + 'rocky_shrubland', WA, TC_OPEN, Y, cls=T, bands=(M, S))
add(V + 'stony_peaks', WB, BARE, cls=T)
add(B + 'jade_cliffs', WA, BARE + [c('moisture', 'gte', 0.3), c('temperatureC', 'gte', 12)], X, cls=T)
add(B + 'crag', WA, BARE + [c('temperatureC', 'lt', 12)], X, cls=T)
add(V + 'windswept_gravelly_hills', WA, BARE, Y, cls=T)

# ---------------- warm (18 C+): montane jungle / savanna woodland -> scrub -> rock / badlands ----------------
W = WARM
add(V + 'forest', WB, TC_FOREST + [c('temperatureC', 'lte', 24)], cls=W, bands=(M, S))
add(V + 'sparse_jungle', WB, TC_FOREST + [c('temperatureC', 'gte', 20)], cls=W, bands=(M, S))
add(B + 'rocky_rainforest', WA, TC_FOREST + [c('moisture', 'gte', 0.7)], X, cls=W, bands=(M, S))
add(V + 'wooded_badlands', WA, TC_WOOD + [c('moisture', 'lt', 0.7)], Y, cls=W, bands=(M, S))
add(V + 'windswept_forest', WB, TC_SPARSE + [c('slope', 'gt', 0.38)], cls=W, bands=(M, S))
add(V + 'savanna_plateau', 2.5, [c('treeCoverage', 'lte', 0.4), c('bareSlope', 'eq', False), c('slope', 'lte', 0.45)], cls=W, bands=(M,))
add(V + 'windswept_savanna', WB, [c('treeCoverage', 'lte', 0.4), c('bareSlope', 'eq', False)], cls=W)
add(B + 'scrubland', WA, [c('treeCoverage', 'lte', 0.4), c('bareSlope', 'eq', False)], X, cls=W, bands=(M,))
add(B + 'highland', WA, TC_OPEN + [c('moisture', 'gte', 0.25)], X, cls=W, bands=(S, A))
add(B + 'rocky_shrubland', WA, [c('treeCoverage', 'lte', 0.4), c('bareSlope', 'eq', False)], Y, cls=W)
add(V + 'badlands', WA, TC_OPEN + [c('moisture', 'lt', 0.35)], Y, cls=W, bands=(S, A))
add(V + 'stony_peaks', WB, BARE, cls=W)
add(B + 'jade_cliffs', WA, BARE + [c('moisture', 'gte', 0.3)], X, cls=W)
add(V + 'eroded_badlands', WA, BARE + [c('moisture', 'lt', 0.35)], Y, cls=W)
add(V + 'windswept_gravelly_hills', WA, BARE + [c('moisture', 'gte', 0.35)], Y, cls=W)

# ---------------- treeline (non-frozen classes): any tree cover above 4600 m is wind-cropped open woodland up
# to 5000 m and open ground above it, so no forest ever sits above the rock belt ----------------
for cls in (COLD, COOL, TEMPERATE, WARM):
    add(V + 'windswept_forest', WB, [c('treeCoverage', 'gte', 0.3)], cls=cls, bands=(A1,))
    add(V + 'windswept_hills', WB, [c('treeCoverage', 'gte', 0.3)], cls=cls, bands=(A2,))
    add(V + 'meadow', WA, [c('treeCoverage', 'gte', 0.3), c('moisture', 'gte', MEADOW_MOIST)], Y, cls=cls, bands=(A2,))

# ---------------- arid overlay (moisture < 0.2, any non-frozen class): steppe -> gravel -> rock ----------------
ARID = [c('moisture', 'lt', 0.2), c('temperatureC', 'gte', -5), c('snowy', 'eq', False)]
OPEN_ANY = [c('treeCoverage', 'lte', 0.01), c('bareSlope', 'eq', False)]
add(V + 'badlands', WA, ARID + OPEN_ANY + [c('temperatureC', 'gt', 12)], Y, bands=(M, S))
add(B + 'shrubland', WA, ARID + TC_SPARSE, X, bands=(M, S))
add(V + 'eroded_badlands', WA, ARID + BARE + [c('temperatureC', 'gt', 12)], Y)

# ---------------- accents ----------------
# cherry_grove keeps its own mountain rules (weight 10, competing in neutral patches); this extra rule lets the
# core of each cherry patch through the flavour alternatives too, so temperate wet ranges keep their groves.
add(V + 'cherry_grove', 1.0, [c('temperatureC', 'between', 8, 18.5), c('moisture', 'gte', 0.58), c('slope', 'lte', 0.52),
                                 c('bareSlope', 'eq', False)], [c('cherryNoise', 'gt', 0.3)], bands=(M, S), override=True)
add(B + 'hot_springs', 1.0, [c('temperatureC', 'between', -5, 10), c('moisture', 'gte', 0.4), c('snowy', 'eq', False),
                             c('slope', 'lte', 0.6)], [c('flowerNoise', 'gt', 0.38)], bands=(M, S), override=True)
add(B + 'volcano', 12.0, [c('elevationM', 'gte', 3300)], [c('regionNoise', 'gt', VOLCANIC_REGION), c('variantNoise', 'gt', -0.1)], override=True)
add(B + 'volcanic_plains', 12.0, [c('elevationM', 'lt', 3300)], [c('regionNoise', 'gt', VOLCANIC_REGION), c('variantNoise', 'gt', -0.1)], override=True)

# ---------------- 2026-11-29 varied mountains (user: "on a mountain I want beauty, not everything is dead") ----------------
# Open ground used to fall to dead biomes (wasteland steppe, cold desert, gravel) wherever it was dry, and dry is most of
# a high range, because the model's precipitation collapses inside mountains. Those slots now hold live open biomes, each
# on its own noise field so several show on one mountainside; dry cliffs get red rock instead of grey.
NS = [c('snowy', 'eq', False)]
NF = [c('temperatureC', 'gte', -5)] + NS        # not frozen: the class floor every non-frozen rule above keeps
DRY = [c('moisture', 'lt', 0.4)]
def T_(lo, hi=None): return [c('temperatureC', 'gte', lo)] if hi is None else [c('temperatureC', 'between', lo, hi)]
def N_(var, op, v): return [c(var, op, v)]
add(V + 'savanna_plateau', WB, NS + TC_OPEN + DRY + T_(8))
add(V + 'meadow', WA, NF + TC_OPEN + [c('moisture', 'between', 0.1, 0.4), c('temperatureC', 'lt', 12)], N_('flowerNoise', 'gt', 0.15))
add(V + 'sunflower_plains', WA, NS + TC_OPEN + DRY + T_(6), N_('clearingNoise', 'gt', 0.25))
add(V + 'eroded_badlands', 4.0, NS + BARE + [c('moisture', 'lt', 0.3)] + T_(6))
add(V + 'badlands', WA, NS + TC_OPEN + [c('moisture', 'lt', 0.2)] + T_(6), N_('paleNoise', 'gt', 0.2))
add(V + 'wooded_badlands', WA, NS + TC_OPEN + [c('moisture', 'between', 0.1, 0.4)] + T_(6), N_('paleNoise', 'lt', -0.2))
add(B + 'prairie', WA, NS + TC_OPEN + DRY + T_(0), X)                       # golden grass: wasteland steppe's old slot
add(B + 'rocky_shrubland', WA, NF + TC_OPEN + DRY + [c('temperatureC', 'lt', 10)], Y)   # cold desert's old slot
add(B + 'shrubland', 3.0, NF + TC_OPEN + DRY)
add(B + 'mediterranean_forest', WA, NS + TC_OPEN + [c('moisture', 'between', 0.1, 0.4)] + T_(10), N_('cherryNoise', 'gt', 0.2))
add(B + 'lavender_field', WA, NS + TC_OPEN + T_(4, 16), N_('flowerNoise', 'lt', -0.22))
add(B + 'grassland', WA, NF + TC_OPEN + [c('moisture', 'between', 0.15, 0.6), c('temperatureC', 'lt', 12)], N_('cherryNoise', 'lt', -0.25))
add(B + 'pasture', WA, NS + TC_OPEN + T_(2, 12), N_('clearingNoise', 'lt', -0.3))

# Frozen ground had one answer per band (snowy slopes, then frozen peaks); these give it several. The treed accents stay
# below 4600 m on gentle ground, so they read as belts under the summits rather than specks on the peaks.
FZ = [c('snowy', 'eq', True)]
FZ_OPEN = FZ + [c('treeCoverage', 'lte', 0.01)]
add(V + 'ice_spikes', WA, FZ_OPEN + [c('slope', 'lte', 0.6)], N_('flowerNoise', 'gt', 0.15))
add(V + 'grove', WA, FZ_OPEN + [c('slope', 'lte', 0.6), c('elevationM', 'lte', 4800)], N_('clearingNoise', 'gt', 0.2))
add(B + 'auroral_garden', WA, FZ_OPEN + [c('slope', 'lte', 0.9), c('elevationM', 'gte', 4600)], N_('paleNoise', 'gt', 0.15))
add(B + 'wintry_origin_valley', WA, FZ_OPEN + [c('slope', 'lte', 0.6)], N_('cherryNoise', 'gt', 0.2))
add(B + 'snowblossom_grove', WA, FZ + [c('treeCoverage', 'gte', 0.3), c('elevationM', 'lte', 4600), c('slope', 'lte', 0.6)], N_('flowerNoise', 'lt', -0.32))
add(B + 'snowy_maple_woods', WA, FZ + [c('treeCoverage', 'gte', 0.3), c('elevationM', 'lte', 4600), c('slope', 'lte', 0.6)], N_('cherryNoise', 'lt', -0.15))
add(B + 'muskeg', WA, FZ + [c('slope', 'lte', 0.35), c('elevationM', 'lte', 4000)], N_('paleNoise', 'lt', -0.25))


# Green cliffs (2026-11-29, WP2): most steep mountain slopes past the bare threshold now keep their vegetation
# (BiomeClassifier.deriveSample), which took the moist cliffs out of jade cliffs' rock slot. Jade cliffs is itself a
# wooded cliff biome, so on warm, moist ground it keeps that slot on the steep slopes that stayed green too.
STEEP_GREEN = [c('bareSlope', 'eq', False), c('slope', 'gte', 0.8), c('moisture', 'gte', 0.3)]
add(B + 'jade_cliffs', WA, STEEP_GREEN + [c('temperatureC', 'gte', 12)], X, cls=TEMPERATE)
add(B + 'jade_cliffs', WA, STEEP_GREEN, X, cls=WARM)
# Wet side and dry side (exposure: windward +1 .. lee -1, see ExposureField). Windward flanks also get orographic rain
# (climate.orographic.enabled), so they hold more forest; these put side-only biomes on each flank. Only clearly
# exposed faces (|exposure| >= 0.3) take them, so the neutral band along crests and valley floors keeps the zonation's
# own biomes instead of thin slivers. Review 2026-11-29: dark forest (giant mushrooms up to the summits), BoP lush
# savanna (orange sand) and windswept savanna (bare stone) read as noise on a mountainside; the lee takes grassy
# savanna and savanna plateau instead.
WET, LEE = [c('exposure', 'gte', 0.3)], [c('exposure', 'lte', -0.3)]
add(V + 'old_growth_pine_taiga', WA, NS + TC_FOREST + WET + T_(3, 14), N_('clearingNoise', 'gt', 0.1))
add(V + 'flower_forest', WA, NS + WET + TC_WOOD + T_(4, 18), N_('flowerNoise', 'gt', 0.1))
add(B + 'rainforest', WA, NS + TC_FOREST + WET + T_(14), N_('cherryNoise', 'gt', 0.1))
add(B + 'redwood_forest', WA, NS + TC_FOREST + WET + T_(6, 18), N_('cherryNoise', 'lt', -0.1))
add(B + 'jade_cliffs', 6.0, NS + BARE + WET + T_(8) + [c('moisture', 'gte', 0.3)])
add(B + 'mystic_grove', WA, NS + TC_FOREST + WET + T_(8, 20), N_('paleNoise', 'lt', -0.3))
add(V + 'savanna_plateau', WA, NS + LEE + [c('treeCoverage', 'lte', 0.4), c('bareSlope', 'eq', False)] + T_(10), N_('clearingNoise', 'lt', -0.1))
add(V + 'savanna', WA, NS + LEE + [c('treeCoverage', 'lte', 0.7), c('bareSlope', 'eq', False)] + T_(14), N_('flowerNoise', 'lt', -0.1))


def main(res):
    files = {f: json.load(open(os.path.join(res, f))) for f in ('biome_catalog.json', 'biome_catalog_BoP.json')}
    seen = set()
    for f, ents in files.items():
        for e in ents:
            key = e['key']
            # cherry_grove keeps its own mountain rules, but not a copy of the accent generated below (re-runs would
            # otherwise append it again each time)
            keep = [r for r in e['rules'] if r['zone'] != 'mountain'
                    or (key == V + 'cherry_grove' and r not in RULES.get(key, []))]
            if key in RULES:
                seen.add(key)
                keep += RULES[key]
            # volcanic lowland/bareSlope rules follow the same rare region as the summits
            if key in (B + 'volcanic_plains',):
                for r in keep:
                    for nc in r.get('noiseConditions', []):
                        if r['zone'] in ('lowland', 'bareSlope') and nc['variable'] == 'regionNoise' and nc['op'] == 'gt' and nc['value'] >= 0.25:
                            nc['value'] = VOLCANIC_REGION
            e['rules'] = keep
    missing = set(RULES) - seen
    if missing: sys.exit(f'unknown biome keys: {sorted(missing)}')
    for f, ents in files.items():
        with open(os.path.join(res, f), 'w') as out:
            json.dump(ents, out, indent=2)
            out.write('\n')
    print(f'mountain rules: {sum(len(v) for v in RULES.values())} over {len(RULES)} biomes')


if __name__ == '__main__':
    main(sys.argv[1])
