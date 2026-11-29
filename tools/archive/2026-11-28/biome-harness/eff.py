import td, sys, numpy as np, collections, math
# eff.py tag1 tag2 ... -- per tile: mountain-zone effective biome count (exp Shannon) and per band; 'ingame' = captured
tiles=[t for t in ['T1','T2','T3','T4','T5','T6','T7'] if __import__('os').path.exists(f'{td.S}/caps/cap-{td.TILES.get(t,(0,0))[0]}-{td.TILES.get(t,(0,0))[1]}.bin')]
def eff(a):
    c=collections.Counter(a.tolist()); n=sum(c.values())
    return math.exp(-sum(v/n*math.log(v/n) for v in c.values())) if n else 0
for tag in sys.argv[1:]:
    row=[]
    for t in tiles:
        cap=td.load_cap(t); m=cap['biome'] if tag=='ingame' else td.load_map(f'{td.S}/maps/{tag}-{t}.bin')
        e=cap['elev']; ok=(cap['water']==0)
        bands=[eff(m[ok&(e>=lo)&(e<hi)]) for lo,hi in zip(td.BANDS,td.BANDS[1:])]
        row.append(f"{t}: {eff(m[ok&(e>=2500)]):.1f} [{' '.join('%.1f'%b for b in bands)}]")
    print(f'{tag:8s}', ' | '.join(row))
