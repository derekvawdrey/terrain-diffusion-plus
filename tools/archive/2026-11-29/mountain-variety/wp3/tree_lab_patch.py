"""WP3: biome-lab learns the exposure variable and orographic rain."""
import sys
R = '/tmp/claude-1000/-home-derek-IdeaProjects-terrain-diffusion-plus/a3cdd135-64d4-4707-b9fe-27fdc467314d/scratchpad/agents/mountain-variety/wp3/tree/tools/biome-lab/biomelab/'
def rep(path, a, b, n=1):
    s = open(R + path).read(); assert s.count(a) == n, (path, a, s.count(a)); open(R + path, 'w').write(s.replace(a, b))
rep('catalog.py', '''    "sparsity": (0.0, 1.0),
}''', '''    "sparsity": (0.0, 1.0),
    "exposure": (-1.0, 1.0),
}''')
rep('catalog.py', '''    "slope", "growingSeasonDays",
)''', '''    "slope", "growingSeasonDays", "exposure",
)''')
rep('climate.py', '''# BiomeClassifier.STAYS_VEGETATED_VARIANT_MIN''', '''# ExposureField / climate.orographic.enabled (wet side and dry side of a range, 2026-11-29). The real field is
# the wind (one ~24,000-block angle field) dotted with the coarse-map and landform elevation gradients; the lab
# stands both terms in with uniform draws, which matches the measured split of mountain cells (~45 % windward
# beyond +0.15, ~40 % lee beyond -0.15).
OROGRAPHIC_ENABLED = True
OROGRAPHIC_GAIN_MM, OROGRAPHIC_LEE_LOSS = 450.0, 0.5
EXPOSURE_COARSE_WEIGHT, EXPOSURE_LOCAL_WEIGHT = 0.65, 0.35


def smoothstep_between(lo, hi, v):
    t = np.clip((v - lo) / (hi - lo), 0.0, 1.0)
    return t * t * (3.0 - 2.0 * t)


# BiomeClassifier.STAYS_VEGETATED_VARIANT_MIN''')
rep('climate.py', '''    growingSeasonDays: np.ndarray
    ocean''', '''    growingSeasonDays: np.ndarray
    exposure: np.ndarray
    ocean''')
rep('climate.py', '''    precip = np.maximum(0.0, precip_raw) * precip_noise_factor
''', '''    precip = np.maximum(0.0, precip_raw) * precip_noise_factor
    exposure = np.clip(EXPOSURE_COARSE_WEIGHT * rng.uniform(-1, 1, n) + EXPOSURE_LOCAL_WEIGHT * rng.uniform(-1, 1, n),
                       -1.0, 1.0) * smoothstep_between(800.0, 1800.0, altM)
    if OROGRAPHIC_ENABLED:   # BiomeClassifier.classifyPixel: classification only, hydrology keeps the model's precip
        precip = precip * (1.0 - OROGRAPHIC_LEE_LOSS * np.maximum(0.0, -exposure)) \\
            + OROGRAPHIC_GAIN_MM * np.maximum(0.0, exposure) * smoothstep_between(1000.0, 2500.0, altM)
''')
rep('climate.py', '''        growingSeasonDays=growingSeason,
''', '''        growingSeasonDays=growingSeason,
        exposure=exposure,
''')
print('lab patched')
