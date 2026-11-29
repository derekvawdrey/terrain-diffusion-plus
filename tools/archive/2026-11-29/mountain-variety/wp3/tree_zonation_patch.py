WT = '/tmp/claude-1000/-home-derek-IdeaProjects-terrain-diffusion-plus/a3cdd135-64d4-4707-b9fe-27fdc467314d/scratchpad/agents/mountain-variety/wp3/tree/'
def rep(path, a, b, n=1):
    s = open(path).read(); assert s.count(a) == n, (path, a[:80], s.count(a)); open(path, 'w').write(s.replace(a, b))
SIDES = '''
# Wet side and dry side (exposure: windward +1 .. lee -1, see ExposureField). Windward flanks also get orographic rain
# (climate.orographic.enabled), so they hold more forest; these put side-only biomes on each flank.
WET, LEE = [c('exposure', 'gte', 0.15)], [c('exposure', 'lte', -0.15)]
add(V + 'old_growth_pine_taiga', WA, NS + TC_FOREST + WET + T_(3, 14), N_('clearingNoise', 'gt', 0.1))
add(V + 'dark_forest', WA, NS + TC_FOREST + WET + T_(10, 22), N_('paleNoise', 'gt', 0.1))
add(V + 'flower_forest', WA, NS + WET + TC_WOOD + T_(4, 18), N_('flowerNoise', 'gt', 0.1))
add(V + 'windswept_savanna', WA, NS + LEE + [c('treeCoverage', 'lte', 0.4), c('bareSlope', 'eq', False)] + T_(10), N_('clearingNoise', 'lt', -0.1))
add(B + 'rainforest', WA, NS + TC_FOREST + WET + T_(14), N_('cherryNoise', 'gt', 0.1))
add(B + 'redwood_forest', WA, NS + TC_FOREST + WET + T_(6, 18), N_('cherryNoise', 'lt', -0.1))
add(B + 'jade_cliffs', 6.0, NS + BARE + WET + T_(8) + [c('moisture', 'gte', 0.3)])
add(B + 'mystic_grove', WA, NS + TC_FOREST + WET + T_(8, 20), N_('paleNoise', 'lt', -0.3))
add(B + 'lush_savanna', WA, NS + LEE + [c('treeCoverage', 'lte', 0.7), c('bareSlope', 'eq', False)] + T_(14), N_('flowerNoise', 'lt', -0.1))
'''
rep(WT + 'tools/biome-lab/analysis/mountain_zonation.py', "\n\ndef main(res):", SIDES + "\n\ndef main(res):")
PROPS = '''climate.warm_mountains.enabled=true
climate.warm_mountains.lapse_c_per_km=-1.5

# Wet side and dry side of mountain ranges. A prevailing wind (one direction per region, changing
# over tens of kilometres) gives every range a windward and a lee flank, divided by its crest.
# With this on, windward flanks get up to 450 mm more precipitation and lee flanks up to half less,
# for choosing biomes only: windward slopes grow forest, lee slopes stay open grass and scrub.
# Rivers, lakes and the terrain keep the model's own precipitation and do not move. Side-specific
# biomes (old-growth pine on wet flanks, savanna on dry ones) appear with it on or off. Changes
# biomes above about 1000 m: pick it before creating a world and keep it for that world's lifetime.
climate.orographic.enabled=true
'''
for v in ('1.20.1', '1.21.1', '1.21.11'):
    rep(WT + f'versions/{v}/common/src/main/resources/terrain-diffusion-mc.properties',
        'climate.warm_mountains.enabled=true\nclimate.warm_mountains.lapse_c_per_km=-1.5\n', PROPS)
print('zonation + props patched')
rep(WT + 'README.md', '''climate.warm_mountains.enabled=true
climate.warm_mountains.lapse_c_per_km=-1.5

''', '''climate.warm_mountains.enabled=true
climate.warm_mountains.lapse_c_per_km=-1.5

# Wet and dry sides of mountain ranges: windward flanks get more rain for biome choice (more
# forest), lee flanks less (open grass and scrub). Rivers and terrain do not move. Changes
# biomes above ~1000 m; pick it before creating a world and keep it.
climate.orographic.enabled=true

''')
print('readme patched')
