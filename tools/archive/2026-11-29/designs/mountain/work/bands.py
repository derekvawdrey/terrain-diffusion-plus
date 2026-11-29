import numpy as np, json, sys, collections
f=sys.argv[1]
names=json.load(open('status.json'))['biomes']
a=np.fromfile(f,dtype='<i2',count=4*1024*1024).reshape(4,1024,1024)
el,t,b,ws=a[0].astype(float),a[1]/100.0,a[2],a[3]
gy,gx=np.gradient(el,10.0); slope=np.hypot(gx,gy)
print('elev range',el.min(),el.max(),'temp range',t.min(),t.max())
edges=[0,500,1000,1500,2000,2500,3000,3600,4000,4600,5000,6000,9000]
for lo,hi in zip(edges,edges[1:]):
    m=(el>=lo)&(el<hi)
    n=m.sum()
    if n==0: continue
    c=collections.Counter(b[m].tolist())
    top=', '.join(f"{names.get(str(k),k).split(':')[1]} {100*v/n:.0f}%" for k,v in c.most_common(7))
    s=slope[m]
    print(f"{lo}-{hi} m  n={n} ({100*n/m.size:.1f}%)  T mean {t[m].mean():.1f} [{np.percentile(t[m],5):.1f},{np.percentile(t[m],95):.1f}]  slope med {np.median(s):.2f} >0.62: {100*(s>0.62).mean():.0f}% >1.0: {100*(s>1).mean():.0f}%\n     {top}")
