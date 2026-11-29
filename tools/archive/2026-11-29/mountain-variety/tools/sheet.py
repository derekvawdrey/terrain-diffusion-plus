"""sheet.py <out.png> <range letter> <tagA:snapA:label> <tagB:snapB:label> [...]: biome maps side by side with a legend."""
import sys, collections, numpy as np
sys.path.insert(0, '/tmp/claude-1000/-home-derek-IdeaProjects-terrain-diffusion-plus/a3cdd135-64d4-4707-b9fe-27fdc467314d/scratchpad/agents/mountain-variety/tools')
import metrics as M
from PIL import Image, ImageDraw
out, letter = sys.argv[1], sys.argv[2]
lab = [k for k in M.RANGES if k[0] == letter][0]
panels = []; legend = collections.Counter(); colors = {}
for spec in sys.argv[3:]:
    tag, snap, title = spec.split(':', 2)
    names, cols = M.catalog(snap)
    (el, bi, ws, wm), (x0, z0) = M.mosaic(tag, M.RANGES[lab])
    tmp = f'/tmp/claude-1000/-home-derek-IdeaProjects-terrain-diffusion-plus/a3cdd135-64d4-4707-b9fe-27fdc467314d/scratchpad/agents/mountain-variety/h/out/{tag}/map-{letter}.png'
    M.biome_png(tag, snap, M.RANGES[lab], tmp, ds=4)
    im = Image.open(tmp)
    d = ImageDraw.Draw(im)
    cx, cz = M.CENTRE[lab]; r0, c0 = (cz - 512 - z0) // 4, (cx - 512 - x0) // 4
    d.rectangle([c0, r0, c0 + 256, r0 + 256], outline=(255, 255, 255), width=2)
    panels.append((title, im))
    land = (el >= 2500) & (wm == 0)
    for k, v in collections.Counter(bi[land].tolist()).items():
        legend[names[k]] += v; colors[names[k]] = cols[k]
W = sum(p[1].width for p in panels) + 10 * (len(panels) - 1)
items = [k for k, v in legend.most_common() if v / sum(legend.values()) / len(panels) >= 0.0015]
rows = (len(items) + 3) // 4
img = Image.new('RGB', (W, panels[0][1].height + 30 + rows * 22 + 10), (24, 26, 30)); d = ImageDraw.Draw(img)
x = 0
for title, im in panels:
    img.paste(im, (x, 26)); d.text((x + 6, 6), f'{title}  ({lab}, {M.RANGES[lab][0]}.. 4096 blocks; white box = design tile)', fill=(235, 235, 235)); x += im.width + 10
y0 = panels[0][1].height + 34
for i, k in enumerate(items):
    c = colors[k]; cx_ = (i % 4) * (W // 4) + 8; cy = y0 + (i // 4) * 22
    d.rectangle([cx_, cy, cx_ + 16, cy + 16], fill=((c >> 16) & 255, (c >> 8) & 255, c & 255)); d.text((cx_ + 22, cy + 3), k, fill=(220, 220, 220))
img.save(out); print(out)
