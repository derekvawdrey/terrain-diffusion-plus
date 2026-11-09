#!/usr/bin/env python3
"""Close the 0.01-wide holes between adjacent climate bands, and give deep warm water a biome.

Rules were authored as ``between 12, 19.99`` next to ``between 20, 25.99``. Both ends of
``between`` are inclusive, so every value in (19.99, 20) -- and likewise 4.99..5, 11.99..12,
25.99..26, and precipitation 1100..1100.01 -- matched neither band and fell through to the
catalog's default biome (plains). Climate fields are continuous, so that is a thin but
systematic stripe of plains along every isotherm.

Deep water warmer than the lukewarm band had no rule at all: ``warm_ocean`` was gated on
``elevationM >= -250`` and vanilla has no deep warm ocean. Measured on a 16k x 16k block map,
52% of seafloor between -3000 and -2000 m and 81% below -3000 m came out as *plains*. Vanilla's
overworld builder uses warm_ocean for warm water at every depth; this does the same.

Band edges are moved onto the integer (19.99 -> 20, 1100.01 -> 1100). A value exactly on an
edge then matches both neighbours, which the weighted selection resolves like any overlap.

Humid subtropical forest had no biome either: 20-26 C with dense cover (>= 0.8) but moisture
under rainforest's 1.3 matched nothing, because forest stops at 20 C, sparse_jungle caps cover at
0.7 and jungle starts at 26 C. It was 0.8% of a 16k x 16k map, all plains. Filled with the
gradient the neighbouring bands already imply: forest up to 23 C, sparse_jungle (the jungle edge)
from 22 C, blending through the weighted competition in the 22-23 C overlap.

Two baseline holes hid behind province gates (rule ``noiseConditions``): cold (-5..12 C), moist
(> 1.1) dense lowland forest was covered only by old_growth_pine_taiga (province B) and, at cover
>= 0.95, old_growth_spruce_taiga (province A), so province C fell back to plains; and the mountain
zone had no rule for the 0.62 ("forest") cover class at -5..20 C unless snowy. Both are filled with
the ungated baseline -- taiga, forest -- the moist one at a low weight so the province accents
still win ~94% of the ground they cover.

Wetland-type Biomes O' Plenty biomes (bayou, bog, marsh, muskeg, wetland, floodplain) had no
terrain gate, and the lowland zone is everything below 2500 m, so an independent review of the
rendered maps found wetland draped over rugged ridges. With the classifier's slope now measured
at landform scale (BiomeClassifier.SLOPE_SMOOTHING_RADIUS) it is a meaningful signal: these rules
now also require slope <= 0.18 (about 10 degrees). The ungated baselines take the slopes.

Marsh, wetland and floodplain also required open ground (treeCoverage <= 0.35 / 0.7), and on
these maps open ground was mostly ground made treeless by steepness -- which is why they sat on
ridges. With the flat gate added they all but vanished, so their openness no longer depends on
slope: tree cover up to 0.85 (wet woodland), plus elevation <= 700 m (floodplain keeps its 900).

Volcanic districts (user request): volcano and volcanic_plains only existed as hot lowland, so
there were no volcanic mountains. In the cores of the warm-mountain belts (regionNoise > 0.33,
province C, where the eased lapse rate already keeps ranges hot) patches picked by variantNoise
turn mountain-zone peaks into volcano and high flanks and steep rock into volcanic_plains. The
mountain and steep-rock rules override, so volcanic ranges are wholly volcanic; Biomes O' Plenty only.

Wet tropics (user request: "what about jungles?"): in hot, wet land (>= 24 C, >= 1200 mm) jungle
was only 14% -- the tree-cover model's PET grows with temperature squared, so hot ground rarely
reaches jungle's dense-cover class -- while mangrove swamp (any lowland under 200 m at weight 10)
took 39% of the wettest band and an ungated dark_forest rule put temperate dark oak in the tropics.
Now: jungle wherever it is >= 24 C and >= 1800 mm with ordinary forest cover; mangroves only
within ~30 m of sea level; that dark_forest rule capped at 20 C; bamboo jungle and rainforest get
precipitation-based rules (still province-gated) so they appear as patches in the wettest jungle.

Deserts (user: "what about deserts?"): the desert rule demanded lowland == false (elevation >=
200 m), < 180 mm and >= 20 C, so low and coastal hot deserts went to savanna (50-95% of hot land
under 250 mm) and cool arid ground went to plains (no rule below 20 C). Now desert claims hot
ground under 250 mm at any elevation, outweighing savanna, and cool ground (12-20 C) under
160 mm -- a Gobi-style sand desert; 160-250 mm cool ground stays steppe grassland.

usage: close_threshold_gaps.py <biome_catalog.json> [...]   (rewrites in place, idempotent)
"""
import json
import sys

UPPER_EDGES = {4.99: 5.0, 11.99: 12.0, 19.99: 20.0, 25.99: 26.0}
LOWER_EDGES = {1100.01: 1100.0}

BASELINE_FILLS = [
    # Province-gated so it never competes with the old-growth accents: a low-weight competitor
    # only wins scattered small blobs inside them (a second review found taiga patches doubled).
    # Province C has no accent here; province A's spruce accent needs cover >= 0.95.
    ('minecraft:taiga', {
        'zone': 'lowland',
        'conditions': [
            {'variable': 'temperatureC', 'op': 'between', 'value': -5, 'value2': 12.0},
            {'variable': 'moisture', 'op': 'gt', 'value': 1.1},
            {'variable': 'treeCoverage', 'op': 'gte', 'value': 0.8},
            {'variable': 'snowy', 'op': 'eq', 'bool': False},
        ],
        'noiseConditions': [{'variable': 'regionNoise', 'op': 'gt', 'value': 0.0967}],
        'rarity': 1.0,
    }),
    ('minecraft:taiga', {
        'zone': 'lowland',
        'conditions': [
            {'variable': 'temperatureC', 'op': 'between', 'value': -5, 'value2': 12.0},
            {'variable': 'moisture', 'op': 'gt', 'value': 1.1},
            {'variable': 'treeCoverage', 'op': 'between', 'value': 0.8, 'value2': 0.9},
            {'variable': 'snowy', 'op': 'eq', 'bool': False},
        ],
        'noiseConditions': [{'variable': 'regionNoise', 'op': 'lt', 'value': -0.0967}],
        'rarity': 1.0,
    }),
    ('minecraft:taiga', {
        'zone': 'mountain',
        'conditions': [
            {'variable': 'treeCoverage', 'op': 'between', 'value': 0.55, 'value2': 0.7},
            {'variable': 'temperatureC', 'op': 'between', 'value': -5, 'value2': 12.0},
            {'variable': 'snowy', 'op': 'eq', 'bool': False},
        ],
        'rarity': 1.0,
    }),
    ('minecraft:forest', {
        'zone': 'mountain',
        'conditions': [
            {'variable': 'treeCoverage', 'op': 'between', 'value': 0.55, 'value2': 0.7},
            {'variable': 'temperatureC', 'op': 'between', 'value': 12.0, 'value2': 20.0},
        ],
        'rarity': 1.784,
    }),
]

SUBTROPICAL_FOREST = {
    'minecraft:forest': {
        'zone': 'lowland',
        'conditions': [
            {'variable': 'temperatureC', 'op': 'between', 'value': 20.0, 'value2': 23.0},
            {'variable': 'treeCoverage', 'op': 'gte', 'value': 0.8},
        ],
        'rarity': 1.784,
    },
    'minecraft:sparse_jungle': {
        'zone': 'lowland',
        'conditions': [
            {'variable': 'temperatureC', 'op': 'between', 'value': 22.0, 'value2': 26.0},
            {'variable': 'treeCoverage', 'op': 'gte', 'value': 0.8},
            {'variable': 'snowy', 'op': 'eq', 'bool': False},
        ],
        'rarity': 1.288,
    },
}


WETLAND_KEYS = {'minecraft:swamp', 'biomesoplenty:bayou', 'biomesoplenty:bog', 'biomesoplenty:marsh', 'biomesoplenty:muskeg',
                'biomesoplenty:wetland', 'biomesoplenty:floodplain'}
OPEN_WETLANDS = {'biomesoplenty:marsh', 'biomesoplenty:wetland', 'biomesoplenty:floodplain'}
WETLAND_SLOPE = {'variable': 'slope', 'op': 'lte', 'value': 0.18}


def _district(region):
    return [{'variable': 'regionNoise', 'op': 'gt', 'value': region},
            {'variable': 'variantNoise', 'op': 'gt', 'value': -0.15}]


# The district edge used to be one regionNoise contour: a smooth arc cutting straight across ridges.
# Higher ground now counts as volcanic further out from the core, so the edge reaches out along
# ridges and pulls back in valleys -- it follows the terrain.
VOLCANIC_TIERS = [(2900, 0.33), (3300, 0.28), (3700, 0.23)]
VOLCANIC_RULES = {
    'biomesoplenty:volcano': [
        {'zone': 'mountain', 'conditions': [{'variable': 'elevationM', 'op': 'gte', 'value': elev}],
         'noiseConditions': _district(region), 'rarity': 12.0, 'override': True}
        for elev, region in VOLCANIC_TIERS
    ],
    'biomesoplenty:volcanic_plains': [
        {'zone': 'mountain', 'conditions': [{'variable': 'elevationM', 'op': 'lt', 'value': 2900}],
         'noiseConditions': _district(0.33), 'rarity': 12.0, 'override': True},
        {'zone': 'mountain', 'conditions': [{'variable': 'elevationM', 'op': 'between', 'value': 2650, 'value2': 2900}],
         'noiseConditions': _district(0.30), 'rarity': 12.0, 'override': True},
        {'zone': 'lowland', 'conditions': [{'variable': 'elevationM', 'op': 'gte', 'value': 1600},
                                           {'variable': 'snowy', 'op': 'eq', 'bool': False}],
         'noiseConditions': _district(0.33), 'rarity': 20.0},
        {'zone': 'lowland', 'conditions': [{'variable': 'elevationM', 'op': 'gte', 'value': 2100},
                                           {'variable': 'snowy', 'op': 'eq', 'bool': False}],
         'noiseConditions': _district(0.30), 'rarity': 20.0},
        {'zone': 'bareSlope', 'conditions': [{'variable': 'elevationM', 'op': 'gte', 'value': 1600}],
         'noiseConditions': _district(0.33), 'rarity': 12.0, 'override': True},
    ],
}

TROPICAL_RULES = {
    'minecraft:jungle': [
        {'zone': 'lowland', 'conditions': [{'variable': 'temperatureC', 'op': 'gte', 'value': 24},
                                           {'variable': 'precipitationMm', 'op': 'gte', 'value': 1800},
                                           {'variable': 'treeCoverage', 'op': 'gte', 'value': 0.6},
                                           {'variable': 'snowy', 'op': 'eq', 'bool': False}],
         'rarity': 2.095},
    ],
    'minecraft:bamboo_jungle': [
        {'zone': 'lowland', 'conditions': [{'variable': 'temperatureC', 'op': 'gte', 'value': 24},
                                           {'variable': 'precipitationMm', 'op': 'gte', 'value': 2300},
                                           {'variable': 'treeCoverage', 'op': 'gte', 'value': 0.6}],
         'noiseConditions': [{'variable': 'regionNoise', 'op': 'gt', 'value': 0.0967}],
         'rarity': 1.0},
    ],
    'biomesoplenty:rainforest': [
        {'zone': 'lowland', 'conditions': [{'variable': 'temperatureC', 'op': 'gte', 'value': 22},
                                           {'variable': 'precipitationMm', 'op': 'gte', 'value': 2300},
                                           {'variable': 'treeCoverage', 'op': 'gte', 'value': 0.6}],
         'noiseConditions': [{'variable': 'regionNoise', 'op': 'between', 'value': -0.0967, 'value2': 0.0967}],
         'rarity': 2.5},
    ],
}
TROPICAL_RULES['minecraft:desert'] = [
    {'zone': 'lowland', 'conditions': [{'variable': 'temperatureC', 'op': 'gte', 'value': 20},
                                       {'variable': 'precipitationMm', 'op': 'lt', 'value': 250},
                                       {'variable': 'treeCoverage', 'op': 'lte', 'value': 0.05},
                                       {'variable': 'snowy', 'op': 'eq', 'bool': False}],
     'rarity': 3.0},
    {'zone': 'lowland', 'conditions': [{'variable': 'temperatureC', 'op': 'between', 'value': 12, 'value2': 20},
                                       {'variable': 'precipitationMm', 'op': 'lt', 'value': 160},
                                       {'variable': 'treeCoverage', 'op': 'lte', 'value': 0.05},
                                       {'variable': 'snowy', 'op': 'eq', 'bool': False}],
     'rarity': 2.0},
]
MANGROVE_COAST = {'variable': 'elevationM', 'op': 'lte', 'value': 30}
DARK_FOREST_CAP = {'variable': 'temperatureC', 'op': 'lte', 'value': 20}
# forest's dense-cover rule had no temperature bound either, so hot dense ground became oak forest.
TEMPERATURE_CAPS = {'minecraft:dark_forest': DARK_FOREST_CAP,
                    'minecraft:forest': {'variable': 'temperatureC', 'op': 'lte', 'value': 23}}


def patch(path):
    with open(path) as f:
        catalog = json.load(f)
    edges = 0
    filled = 0
    deep_warm = False
    for entry in catalog:
        for rule in entry['rules']:
            for cond in rule['conditions']:
                if cond.get('op') != 'between':
                    continue
                if cond.get('value2') in UPPER_EDGES:
                    cond['value2'] = UPPER_EDGES[cond['value2']]
                    edges += 1
                if cond.get('value') in LOWER_EDGES:
                    cond['value'] = LOWER_EDGES[cond['value']]
                    edges += 1
        superseded = {'zone': 'lowland', 'conditions': [
            {'variable': 'temperatureC', 'op': 'between', 'value': -5, 'value2': 12.0},
            {'variable': 'moisture', 'op': 'gt', 'value': 1.1},
            {'variable': 'treeCoverage', 'op': 'gte', 'value': 0.8},
            {'variable': 'snowy', 'op': 'eq', 'bool': False}], 'rarity': 0.25}
        if entry['key'] == 'minecraft:taiga' and superseded in entry['rules']:
            entry['rules'].remove(superseded)
        for key, rule in BASELINE_FILLS:
            if entry['key'] == key and rule not in entry['rules']:
                entry['rules'].append(rule)
                filled += 1
        for rule in VOLCANIC_RULES.get(entry['key'], []):
            if rule not in entry['rules']:
                entry['rules'].append(json.loads(json.dumps(rule)))
                filled += 1
        for rule in TROPICAL_RULES.get(entry['key'], []):
            if rule not in entry['rules']:
                entry['rules'].append(json.loads(json.dumps(rule)))
                filled += 1
        if entry['key'] == 'minecraft:mangrove_swamp':
            for rule in entry['rules']:
                if rule.get('zone') == 'lowland' and MANGROVE_COAST not in rule['conditions']:
                    rule['conditions'].append(dict(MANGROVE_COAST))
                    filled += 1
        if entry['key'] in TEMPERATURE_CAPS:
            for rule in entry['rules']:
                if rule.get('zone') == 'lowland' and not any(c['variable'] == 'temperatureC' for c in rule['conditions']):
                    rule['conditions'].append(dict(TEMPERATURE_CAPS[entry['key']]))
                    filled += 1
        if entry['key'] in WETLAND_KEYS:
            for rule in entry['rules']:
                if rule.get('zone') == 'lowland' and WETLAND_SLOPE not in rule['conditions']:
                    rule['conditions'].append(dict(WETLAND_SLOPE))
                    filled += 1
        if entry['key'] in OPEN_WETLANDS:
            for rule in entry['rules']:
                if rule.get('zone') != 'lowland':
                    continue
                for cond in rule['conditions']:
                    if cond['variable'] == 'treeCoverage' and cond['op'] == 'lte' and cond['value'] < 0.85:
                        cond['value'] = 0.85
                        filled += 1
                if entry['key'] != 'biomesoplenty:floodplain' and not any(
                        c['variable'] == 'elevationM' for c in rule['conditions']):
                    rule['conditions'].append({'variable': 'elevationM', 'op': 'lte', 'value': 700})
                    filled += 1
        extra = SUBTROPICAL_FOREST.get(entry['key'])
        if extra is not None and extra not in entry['rules']:
            entry['rules'].append(extra)
            filled += 1
        if entry['key'] == 'minecraft:warm_ocean':
            has_deep = any(any(c['variable'] == 'elevationM' and c['op'] == 'lt' for c in r['conditions'])
                           for r in entry['rules'])
            if not has_deep:
                entry['rules'].append({
                    'zone': 'ocean',
                    'conditions': [
                        {'variable': 'temperatureC', 'op': 'gte', 'value': 26},
                        {'variable': 'elevationM', 'op': 'lt', 'value': -250},
                    ],
                    'rarity': 1.0,
                })
                deep_warm = True
    with open(path, 'w') as f:
        json.dump(catalog, f, indent=2)
        f.write('\n')
    print(f"{path}: {edges} band edges closed, deep warm_ocean rule {'added' if deep_warm else 'present'}, "
          f"{filled} gap-filling rules added")


if __name__ == '__main__':
    for p in sys.argv[1:]:
        patch(p)
