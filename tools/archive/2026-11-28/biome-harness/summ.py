import td, numpy as np, sys
names,colors=td.catalog('/home/derek/IdeaProjects/td-catalog-mountains/versions/1.21.1/common/src/main/resources/biome_catalog.json')
for t in sys.argv[1:]:
    d=td.load_der(t); e=d['elev']; cap=td.load_cap(t)
    print('=====',t,'elev',e.min(),e.max(),'frac mountain',round(float((e>=2500).mean()),3))
    for lo,hi in zip(td.BANDS,td.BANDS[1:]):
        m=(e>=lo)&(e<hi)
        if m.sum()<50: continue
        q=lambda k: np.percentile(d[k][m],[5,50,95]).round(2).tolist()
        print(lo,hi,m.sum(),'temp',q('temp'),'precip',q('precip'),'moist',q('moist'),'slope',q('slope'),'region',q('region'))
        print('   tc', {v:round(float((d['tc'][m]==v).mean()),3) for v in np.unique(d['tc'][m]).tolist()}, 'snowy',round(float(d['snowy'][m].mean()),3),'bare',round(float(d['bare'][m].mean()),3))
    print(td.fmt_tally(td.tally(cap,cap['biome'],names)))
    for a in td.AREAS:
        if a[1]==t: print(a[0]); print(td.fmt_tally(td.tally(cap,cap['biome'],names,a[2],a[3])))
