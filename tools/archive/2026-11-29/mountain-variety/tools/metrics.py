"""metrics.py <out/tag> <snap> [--maps] [--vs other_tag]: variety table per probe range from Probe dumps."""
import sys, os, json, collections, numpy as np
H = '/tmp/claude-1000/-home-derek-IdeaProjects-terrain-diffusion-plus/a3cdd135-64d4-4707-b9fe-27fdc467314d/scratchpad/agents/mountain-variety/h'
RANGES = {'A warm dry': [(0, 8192), (2048, 8192), (0, 10240), (2048, 10240)],
          'B cold wet': [(-10240, 26624), (-8192, 26624), (-10240, 28672), (-8192, 28672)],
          'C warm mixed': [(24576, 24576), (26624, 24576), (24576, 26624), (26624, 26624)],
          'D cool steep': [(20480, 14336), (22528, 14336), (20480, 16384), (22528, 16384)]}
CENTRE = {'A warm dry': (2688, 11136), 'B cold wet': (-8064, 28032), 'C warm mixed': (25728, 26496), 'D cool steep': (22656, 17280)}
LOW = {'L1': [(0, 0)], 'L2': [(-6144, 4096)]}
DEAD = {'windswept_hills', 'stony_peaks', 'windswept_gravelly_hills', 'wasteland_steppe', 'cold_desert', 'crag', 'dryland'}
WHITE = {'snowy_slopes', 'frozen_peaks', 'jagged_peaks'}
RIVER = {'river', 'frozen_river'}

def catalog(snap):
    r = f'{H}/snap/{snap}/res'
    ents = json.load(open(f'{r}/biome_catalog.json')) + json.load(open(f'{r}/biome_catalog_BoP.json'))
    return {e['index']: e['key'].split(':')[1] for e in ents}, {e['index']: e.get('color', 0x888888) for e in ents}

def load(tag, x, z):
    raw = open(f'{H}/out/{tag}/tile-{x}-{z}.bin', 'rb').read()
    W, Hh = np.frombuffer(raw[:8], '<i4'); n = W * Hh; o = 8
    el = np.frombuffer(raw, '<i2', n, o).reshape(Hh, W); o += 2 * n
    bi = np.frombuffer(raw, '<i2', n, o).reshape(Hh, W); o += 2 * n
    ws = np.frombuffer(raw, '<i2', n, o).reshape(Hh, W); o += 2 * n
    wm = np.frombuffer(raw, 'u1', n, o).reshape(Hh, W)
    return el, bi, ws, wm

def mosaic(tag, tiles):
    xs = sorted({t[0] for t in tiles}); zs = sorted({t[1] for t in tiles})
    rows = []
    for z in zs:
        parts = [load(tag, x, z) for x in xs]
        rows.append([np.hstack([p[k] for p in parts]) for k in range(4)])
    return [np.vstack([r[k] for r in rows]) for k in range(4)], (xs[0], zs[0])

def metrics(cnt, grassy):
    n = sum(cnt.values()); p = np.array(sorted(cnt.values(), reverse=True)) / n
    dead = DEAD - ({'windswept_hills'} if grassy else set())
    return dict(n=n, n1=int((p >= 0.01).sum()), eff=float(np.exp(-(p * np.log(p)).sum())), top=float(p[0]),
                dead=sum(v for k, v in cnt.items() if k in dead) / n, white=sum(v for k, v in cnt.items() if k in WHITE) / n)

def table(tag, snap, grassy, floor=2500, core=False):
    names, _ = catalog(snap); res = {}; pooled = collections.Counter()
    for lab, tiles in RANGES.items():
        (el, bi, ws, wm), (x0, z0) = mosaic(tag, tiles)
        if core:   # the design's measured 1024-block tile round the range centre
            cx, cz = CENTRE[lab]; r0, c0 = cz - 512 - z0, cx - 512 - x0
            el, bi, ws, wm = [a[r0:r0 + 1024, c0:c0 + 1024] for a in (el, bi, ws, wm)]
        nm = np.vectorize(lambda k: names.get(int(k), str(k)))(bi)
        land = (el >= floor) & ~np.isin(nm, list(RIVER)) & (wm == 0)
        cnt = collections.Counter(nm[land].tolist()); pooled.update(cnt)
        m = metrics(cnt, grassy); m['tops'] = cnt.most_common(14); m['elev'] = (int(el.min()), int(el.max())); res[lab] = m
    res['POOLED'] = metrics(pooled, grassy); res['POOLED']['tops'] = pooled.most_common(14)
    return res

def show(res):
    for lab, m in res.items():
        tot = m['n']
        print(f"{lab:13s} >=1%: {m['n1']:2d}  eff {m['eff']:5.1f}  largest {100*m['top']:3.0f}%  rock/dead {100*m['dead']:3.0f}%  plain snow {100*m['white']:3.0f}%  (px {tot})")
        print('      ' + ', '.join(f"{k} {100*v/tot:.0f}" for k, v in m['tops'] if v / tot >= 0.01))

def biome_png(tag, snap, tiles, path, ds=4):
    from PIL import Image
    names, colors = catalog(snap)
    (el, bi, ws, wm), _ = mosaic(tag, tiles)
    lut = np.zeros((max(colors) + 2, 3), np.float32)
    for k, c in colors.items(): lut[k] = [(c >> 16) & 255, (c >> 8) & 255, c & 255]
    rgb = lut[np.clip(bi, 0, len(lut) - 1)]
    e = el.astype(np.float32); gy, gx = np.gradient(e)
    shade = np.clip(0.75 + 0.25 * np.clip((-gx - gy) / 6.0, -1, 1), 0.4, 1.1)
    rgb = rgb * shade[..., None]
    rgb[wm > 0] = [40, 90, 200]
    img = rgb[::ds, ::ds].clip(0, 255).astype(np.uint8)
    Image.fromarray(img).save(path)

if __name__ == '__main__':
    tag, snap = sys.argv[1], sys.argv[2]; grassy = '--grassy' in sys.argv
    print('--- design tiles (1024 blocks round each range centre, land >= 2500 m, rivers out)')
    core = table(tag, snap, grassy, core=True); show(core)
    print('--- whole ranges (4096 x 4096 blocks, 2 x 2 canonical tiles)')
    res = table(tag, snap, grassy); show(res)
    json.dump({'core': core, 'range': res}, open(f'{H}/out/{tag}/metrics.json', 'w'), indent=1)
    if '--maps' in sys.argv:
        for lab, tiles in RANGES.items():
            biome_png(tag, snap, tiles, f'{H}/out/{tag}/map-{lab[0]}.png')
