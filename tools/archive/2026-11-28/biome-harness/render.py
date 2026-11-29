#!/usr/bin/env python3
"""render.py <tile> <biome map .bin | 'ingame'> <catalog> <out.png> [x0 z0 size] : biome colour plan map, hill-shaded,
2500 m (mountain zone) contour in black, 3500/4500/5500 m contours in white, legend of the top biomes."""
import sys, collections, numpy as np
from PIL import Image, ImageDraw
sys.path.insert(0, __import__('os').path.dirname(__file__))
import td
tile, mp, catp, outp = sys.argv[1:5]
cap = td.load_cap(tile)
bm = cap['biome'] if mp == 'ingame' else td.load_map(mp)
names, colors = td.catalog(catp)
elev = cap['elev']
if len(sys.argv) > 7:
    x, z, size = map(int, sys.argv[5:8]); c0, r0 = x - cap['x0'], z - cap['z0']
    sl = (slice(r0, r0 + size), slice(c0, c0 + size))
else:
    sl = (slice(0, 2048), slice(0, 2048))
e = elev[sl].astype(np.float32); b = bm[sl]; w = cap['water'][sl]
lut = np.zeros((max(colors) + 2, 3), np.float32)
for k, c in colors.items(): lut[k] = [(c >> 16) & 255, (c >> 8) & 255, c & 255]
rgb = lut[np.clip(b, 0, len(lut) - 1)]
gy, gx = np.gradient(e, 10.0)
shade = np.clip(0.75 + 0.35 * (-(gx - gy) / np.sqrt(1 + gx * gx + gy * gy)), 0.35, 1.15)
rgb = rgb * shade[..., None]
rgb[w > 0] = [40, 80, 200]
for lvl, col in [(2500, (0, 0, 0)), (3500, (255, 255, 255)), (4500, (255, 255, 255)), (5500, (255, 255, 255))]:
    above = e >= lvl
    edge = above ^ np.roll(above, 1, 0) | above ^ np.roll(above, 1, 1)
    rgb[edge] = col
img = Image.fromarray(np.clip(rgb, 0, 255).astype(np.uint8))
scale = max(1, 768 // img.width)
if img.width > 768: img = img.resize((768, 768), Image.BILINEAR)
if scale > 1: img = img.resize((img.width * scale, img.height * scale), Image.NEAREST)
cnt = collections.Counter(b[e >= 2500].tolist()).most_common(14)
tot = max(1, sum(v for _, v in cnt))
leg = Image.new('RGB', (img.width + 260, img.height), (30, 30, 30)); leg.paste(img, (0, 0))
d = ImageDraw.Draw(leg)
d.text((img.width + 8, 4), 'mountain zone (>=2500 m)', fill=(255, 255, 255))
for i, (k, v) in enumerate(cnt):
    y = 22 + i * 18
    d.rectangle([img.width + 8, y, img.width + 22, y + 12], fill=tuple(int(t) for t in lut[k]))
    d.text((img.width + 28, y), f'{names.get(k, k)} {100 * v / tot:.0f}%', fill=(255, 255, 255))
leg.save(outp)
print(outp)
