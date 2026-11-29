"""isobox.py <world_dir> <out.png> x0 z0 x1 z1 [scale] : two isometric views + top view of a block box from region files."""
import sys, os, numpy as np
os.environ.setdefault('RENDER_EXTRA_JARS', '/home/derek/.cache/td-work/mv-server/mods/BiomesOPlenty-fabric-1.21.1-21.1.0.14.jar')
sys.path.insert(0, '/home/derek/IdeaProjects/td-natural-wonders/tools')
import render_region as rr
from PIL import Image, ImageDraw
wd, out = sys.argv[1], sys.argv[2]; x0, z0, x1, z1 = map(int, sys.argv[3:7]); s = int(sys.argv[7]) if len(sys.argv) > 7 else 3
world, pal = rr.World(wd), rr.Palette()
# y range from the region: scan the box top-down cheaply by loading a tall volume
vol, missing = world.volume(x0, 150, z0, x1, 760, z1)
solid = (vol != 0).any(axis=(1, 2)); ys = np.nonzero(solid)[0]
lo = max(0, ys.min() if len(ys) else 0); hi = ys.max() if len(ys) else vol.shape[0] - 1
# keep only the top ~220 blocks of relief to bound the image
lo = max(lo, hi - int(os.environ.get("DEPTH", "140")))
vol = vol[lo:hi + 1]
iso = [rr.render_iso(vol, world.names, pal, s), rr.render_iso(vol, world.names, pal, s, flip=True)]
topv = rr.render_top(vol, world.names, pal, s=2)
W = sum(i.width for i in iso) + topv.width + 20; Hh = max([i.height for i in iso] + [topv.height]) + 24
sheet = Image.new('RGBA', (W, Hh), (26, 30, 36, 255)); xo = 0
for im in iso + [topv]: sheet.paste(im, (xo, 24)); xo += im.width + 10
ImageDraw.Draw(sheet).text((6, 4), f'{os.path.basename(wd)}  x {x0}..{x1}  z {z0}..{z1}  y {150+lo}..{150+hi}  (SE view, NW view, top)', fill=(230, 230, 230, 255))
sheet.convert('RGB').save(out); print(out, vol.shape, 'missing', missing)
