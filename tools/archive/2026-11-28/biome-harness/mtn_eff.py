import re, sys, math
for p in sys.argv[1:]:
    s = open(p).read()
    blk = s.split('**mountain**')[1].split('**', 1)[0]
    fr = [float(x) / 100 for x in re.findall(r'\| `[^`]+` \| ([0-9.]+)%', blk)]
    names = re.findall(r'\| `([^`]+)` \| ([0-9.]+)%', blk)
    H = -sum(f * math.log(f) for f in fr if f > 0)
    print(p.split('/')[-2], 'mountain-zone effective biomes %.1f over %d' % (math.exp(H), len(fr)), names[:12])
