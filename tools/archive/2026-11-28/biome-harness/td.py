"""Shared helpers: load captures, biome maps, catalog names/colors; tallies and plan maps."""
import json, os, sys, collections
import numpy as np
S = os.path.dirname(os.path.abspath(__file__))
TILES = {'T1': (22528, 16384), 'T2': (2048, 10240), 'T3': (2048, 6144), 'T4': (22528, 26624), 'T5': (22528, 24576), 'T6': (-10240, 26624), 'T7': (-14336, 22528)}
# test windows: name -> (tile, block x, block z)
AREAS = [('belt 22660,16950', 'T1', 22660, 16950), ('belt 2660,10950', 'T2', 2660, 10950), ('belt 3660,10950', 'T2', 3660, 10950),
         ('cold 3660,7950', 'T3', 3660, 7950), ('cold 3660,7700', 'T3', 3660, 7700), ('cold 3400,7950', 'T3', 3400, 7950)]
BANDS = [2500, 3500, 4500, 5500, 99999]

def load_cap(tile):
    x0, z0 = TILES[tile]
    raw = open(f'{S}/caps/cap-{x0}-{z0}.bin', 'rb').read()
    W, H, C = np.frombuffer(raw[:12], '<i4'); n = W * H; o = 12
    elev = np.frombuffer(raw, '<f4', n, o).reshape(H, W); o += 4 * n
    clim = np.frombuffer(raw, '<f4', 4 * n, o).reshape(4, H, W); o += 16 * n
    biome = np.frombuffer(raw, '<i2', n, o).reshape(H, W); o += 2 * n
    water = np.frombuffer(raw, 'u1', n, o).reshape(H, W)
    return dict(x0=x0, z0=z0, W=W, H=H, elev=elev, clim=clim, biome=biome, water=water)

def load_map(path, H=2048, W=2048):
    return np.fromfile(path, '<i2').reshape(H, W)

def catalog(path):
    ents = json.load(open(path))
    if os.path.basename(path) == 'biome_catalog.json' and os.path.exists(os.path.join(os.path.dirname(path), 'biome_catalog_BoP.json')):
        ents = ents + json.load(open(os.path.join(os.path.dirname(path), 'biome_catalog_BoP.json')))
    names = {e['index']: e['key'].replace('minecraft:', '').replace('biomesoplenty:', 'bop:') for e in ents}
    colors = {e['index']: e.get('color', 0x888888) for e in ents}
    return names, colors

def tally(cap, bm, names, x=None, z=None, r=128):
    elev = cap['elev']; H, W = elev.shape
    if x is not None:
        c0, r0 = x - cap['x0'] - r, z - cap['z0'] - r
        sl = (slice(max(0, r0), r0 + 2 * r), slice(max(0, c0), c0 + 2 * r))
    else:
        sl = (slice(32, H - 32), slice(32, W - 32))
    e = elev[sl]; b = bm[sl]; wt = cap['water'][sl]
    out = []
    for lo, hi in zip(BANDS, BANDS[1:]):
        m = (e >= lo) & (e < hi) & (wt == 0)
        cnt = collections.Counter(b[m].tolist()); tot = m.sum()
        out.append((lo, hi, tot, [(names.get(k, k), v / tot) for k, v in cnt.most_common(8)] if tot else []))
    return out

def fmt_tally(t, minshare=0.02):
    lines = []
    for lo, hi, tot, top in t:
        if tot == 0: continue
        lines.append(f'  {lo}-{hi if hi < 99999 else "+"} m ({tot} px): ' + ', '.join(f'{n} {100*s:.0f}%' for n, s in top if s >= minshare))
    return '\n'.join(lines)

FIELDS = ['elev', 'temp', 'precip', 'moist', 'tc', 'slope', 'snowy', 'bare', 'gsd', 'region', 'variant', 'cherry', 'pale', 'clearing', 'flower', 'winner', 'tseason']
def load_der(tile):
    raw = open(f'{S}/der/{tile}.bin', 'rb').read()
    sw, sh, F = np.frombuffer(raw[:12], '<i4')
    a = np.frombuffer(raw, '<f4', sw * sh * F, 12).reshape(sh, sw, F)
    return {k: a[..., i] for i, k in enumerate(FIELDS)}
