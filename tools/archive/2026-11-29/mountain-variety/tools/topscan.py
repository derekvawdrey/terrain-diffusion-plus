"""topscan.py <world_dir> x0 z0 x1 z1 [biome...] : ground block (top solid, leaves/plants skipped) per column, by surface biome."""
import sys, struct, zlib, numpy as np
from collections import Counter, defaultdict
sys.path.insert(0, '/home/derek/IdeaProjects/td-natural-wonders/tools')
from cave_views import RegionWorld, read_nbt
w = RegionWorld(sys.argv[1] + '/region', max_chunks=5000)
x0, z0, x1, z1 = map(int, sys.argv[2:6]); want = set(sys.argv[6:])
def biome_secs(cx, cz):
    data = w._region(cx >> 5, cz >> 5)
    idx = 4 * ((cx & 31) + (cz & 31) * 32)
    off = (data[idx] << 16 | data[idx + 1] << 8 | data[idx + 2]) * 4096
    length = struct.unpack_from('>i', data, off)[0]
    root = read_nbt(zlib.decompress(data[off + 5:off + 4 + length])); out = {}
    for sec in root.get('sections', []):
        b = sec.get('biomes')
        if not b: continue
        pal = b['palette']
        if len(pal) == 1: out[int(sec['Y'])] = np.zeros(64, int), pal; continue
        bits = max(1, (len(pal) - 1).bit_length()); per = 64 // bits
        longs = np.asarray(b['data']).astype(np.uint64)
        sh = np.arange(per, dtype=np.uint64) * np.uint64(bits)
        out[int(sec['Y'])] = ((longs[:, None] >> sh[None, :]) & np.uint64((1 << bits) - 1)).reshape(-1)[:64].astype(int), pal
    return out
SKIP = ('leaves', 'log', 'wood', 'snow', 'grass', 'fern', 'flower', 'bush', 'vine', 'sapling', 'air', 'petal', 'mushroom', 'berry', 'moss_carpet', 'water', 'lily')
def ground(n): return not any(k in n for k in SKIP) or n.endswith('grass_block') or n.endswith('snow_block') or n.endswith('mud') or n.endswith('moss_block')
_lut = {}
def GROUND_LUT(n):
    if n not in _lut:
        _lut.clear(); _lut[n] = np.array([ground(w.names[i]) for i in range(n)], bool)
    return _lut[n]
top = defaultdict(Counter); cols = Counter(); missing = 0
for cz in range(z0 >> 4, (z1 >> 4) + 1):
    for cx in range(x0 >> 4, (x1 >> 4) + 1):
        ch = w.chunk(cx, cz)
        if ch is None or ch[1] is None: missing += 1; continue
        secs, surf = ch; bs = biome_secs(cx, cz)
        def blk(yy, z, x):
            s = secs.get(yy >> 4)
            return 0 if s is None else (s if isinstance(s, (int, np.integer)) else int(s[yy & 15, z, x]))
        # ground per column: highest block that is not air/plant/leaves/log/snow layer (heightmaps are not
        # decoded right for 2032-tall worlds by cave_views, so scan the sections instead)
        isg = GROUND_LUT(len(w.names))
        gy = np.full((16, 16), -10**6)
        for sy in sorted(secs, reverse=True):
            arr = secs[sy]
            a3 = np.full((16, 16, 16), arr, np.int64) if isinstance(arr, (int, np.integer)) else arr.astype(np.int64)
            g = isg[a3]                       # [y, z, x]
            hit = g.any(axis=0) & (gy < -10**5)
            if hit.any():
                tp = 15 - np.argmax(g[::-1], axis=0)
                gy = np.where(hit, sy * 16 + tp, gy)
            if (gy > -10**5).all(): break
        for z in range(16):
            for x in range(16):
                y = int(gy[z, x])
                if y < -10**5: continue
                n = w.names[blk(y, z, x)]
                e = bs.get(y >> 4)
                if e is None: continue
                v, pal = e; bi = pal[v[((y & 15) >> 2) * 16 + (z >> 2) * 4 + (x >> 2)]].split(':')[1]
                top[bi][n.split(':')[1]] += 1; cols[bi] += 1
print(f'missing chunks {missing}')
for bi, n in cols.most_common():
    if want and bi not in want: continue
    if n < 500: continue
    t = top[bi]
    print(f'{bi:28s} {n:7d} cols  ' + ', '.join(f'{k} {100*v/n:.0f}%' for k, v in t.most_common(6)))
