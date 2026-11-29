"""Variety on four real mountain tiles: measured, then the CURRENT catalog re-simulated in Python (calibration),
then the catalog with each proposed lever applied.  Estimates: noise fields are statistical stand-ins."""
import json, copy, numpy as np, collections, sys
from scipy.ndimage import uniform_filter, map_coordinates, gaussian_filter
R='/home/derek/IdeaProjects/terrain-diffusion-plus/versions/1.21.1/common/src/main/resources/'
CAT=json.load(open(R+'biome_catalog.json'))+json.load(open(R+'biome_catalog_BoP.json'))
names=json.load(open('status.json'))['biomes']
co=json.load(open('coarse.json')); CH={k:np.array(v,dtype=float) for k,v in co['channels'].items()}
TILES={'A warm dry':('belt.bin',14,3),'B cold wet':('wet.bin',36,-11),'C warm, mixed':('t3.bin',34,33),'D cool steep':('t4.bin',22,29)}
DEAD={'windswept_hills','stony_peaks','windswept_gravelly_hills','wasteland_steppe','cold_desert','crag','dryland'}
WHITE={'snowy_slopes','frozen_peaks','jagged_peaks'}
S=2; N=1024//S
def coarse_at(name,ci,cj):
    zz,xx=np.mgrid[0:1024:S,0:1024:S]
    return map_coordinates(CH[name],[(ci*768-128+zz)/768.0-0.5+40,(cj*768-128+xx)/768.0-0.5+40],order=1,mode='nearest')
def field(seed,wavelength,sd):
    r=np.random.default_rng(seed); big=r.standard_normal((N+200,N+200)); g=gaussian_filter(big,wavelength/S/4.0)
    return (g/g.std()*sd)[100:100+N,100:100+N]
def unif(seed):   # competition noise: 1800-block value noise mapped to uniform
    r=np.random.default_rng(seed); g=r.random((5,5)); off=r.random(2)
    zz,xx=np.mgrid[0:1024:S,0:1024:S]
    v=map_coordinates(g,[1+off[0]+zz/1800.0,1+off[1]+xx/1800.0],order=1)
    return np.clip(0.5+(v-0.5)*1.35,1e-4,1-1e-4)
def load(f):
    a=np.fromfile(f,dtype='<i2',count=4*1024*1024).reshape(4,1024,1024)
    return a[0].astype(float),a[1]/100.0,a[2]
def sample(el_full,T_full,ci,cj,tileseed,orographic=False,wind=(1,0),veg_relax=False):
    sm=el_full
    for _ in range(3): sm=uniform_filter(sm,13,mode='nearest')
    gy,gx=np.gradient(sm,10.0); gx,gy=gx[::S,::S],gy[::S,::S]; sl=np.hypot(gx,gy)
    el=el_full[::S,::S]; T=T_full[::S,::S]
    P=np.maximum(coarse_at('Precip',ci,cj),0); Ts=coarse_at('T std',ci,cj)/100; CV=coarse_at('Precip CV',ci,cj)
    Ecs=uniform_filter(np.maximum(CH['Elev'],0),3,mode='nearest'); cgy,cgx=np.gradient(Ecs,7680.0); CH['_gx'],CH['_gy']=cgx,cgy
    cex=np.clip((coarse_at('_gx',ci,cj)*wind[0]+coarse_at('_gy',ci,cj)*wind[1])/0.05,-1,1)
    ex=np.clip(0.65*cex+0.35*np.clip((gx*wind[0]+gy*wind[1])/0.5,-1,1),-1,1)*np.clip((el-800)/1000,0,1)
    if orographic: P=P*(1-0.5*np.maximum(0,-ex))+450*np.maximum(0,ex)*np.clip((el-1000)/1500,0,1)
    vN=field(tileseed+1,650,0.25)
    tEff=np.maximum(0,T+0.5*Ts); pet=np.maximum(250,250+25*tEff+0.7*tEff**2); arid=P/pet; tm=arid*(1-0.35*np.clip(CV/100,0,1))
    x=np.clip((5-T)/np.maximum(Ts*1.414,0.1),-1,1); gs=365*(0.5-np.arcsin(x)/np.pi)
    eff=tm*np.clip((gs-60)/90,0,1); bareT=0.7+0.49*np.clip((tm-0.35)/0.45,0,1)
    none=eff<0.2; sp=~none&(eff<0.5); fo=~none&(eff>=0.5)&(eff<0.8); de=~none&(eff>=0.8)&(eff<1.3); rf=~none&(eff>=1.3)
    med=(sl>=0.62)&(sl<bareT); bare=sl>=bareT
    sp=np.where(med&(fo|de|rf),True,sp); fo=fo&~med; de=de&~med; rf=rf&~med
    stays=bare&(sl<bareT+0.35)&(tm>0.15)&((vN>-0.2) if veg_relax else (vN>0.3))
    sp=np.where(stays&(fo|de|rf),True,sp); fo=fo&~stays; de=de&~stays; rf=rf&~stays
    bare=bare&~stays; none=none|bare; sp=sp&~bare; fo=fo&~bare; de=de&~bare; rf=rf&~bare
    tc=np.select([rf,de,fo,sp],[1.0,0.85,0.62,0.35],0.0)
    st=T+field(tileseed+7,400,1.0); snow=((st<-2)|((el>800)&(st<-0.5)))&(P>150)
    return dict(elevationM=el,temperatureC=T,temperatureSeasonality=Ts*100,precipitationMm=P,precipitationCv=CV,moisture=tm,aridity=arid,
                treeMoisture=tm,treeCoverage=tc,sparsity=1-tc,slope=sl,growingSeasonDays=gs,snowy=snow,bareSlope=bare,exposure=ex,
                variantNoise=vN,cherryNoise=field(tileseed+2,320,0.25),paleNoise=field(tileseed+3,280,0.25),clearingNoise=field(tileseed+4,260,0.25),
                flowerNoise=field(tileseed+5,220,0.25),regionNoise=np.zeros_like(el))
def cond(c,s):
    v=s[c['variable']]
    if 'bool' in c: return v==c['bool']
    a=c['value']; op=c['op']
    if op=='between': return (v>=a)&(v<=c['value2'])
    return {'eq':np.abs(v-a)<1e-6,'gt':v>a,'gte':v>=a,'lt':v<a,'lte':v<=a}[op]
def classify(cat,s,seed0=1000):
    best=np.full(s['elevationM'].shape,-np.inf); idx=np.full(best.shape,-1); keys=[]
    for bi,b in enumerate(cat):
        k=b['key'].split(':')[1]; keys.append(k); u=None
        for r in b['rules']:
            if r['zone']!='mountain' or r.get('rarity',1)<=0: continue
            m=np.ones(best.shape,bool)
            for c in r.get('conditions',[])+r.get('noiseConditions',[]): m&=cond(c,s)
            if not m.any(): continue
            if u is None: u=np.log(unif(seed0+hash(k)%100000))
            key=np.where(m,u/r.get('rarity',1),-np.inf); upd=key>best; best[upd]=key[upd]; idx[upd]=bi
    out=np.array(keys+['(none)'])[idx]; return out
def C(var,op,v,v2=None):
    d={'variable':var,'op':op}
    if isinstance(v,bool): d['bool']=v
    else: d['value']=v
    if v2 is not None: d['value2']=v2
    return d
def entry(cat,key):
    for b in cat:
        if b['key']==key: return b
    b={'key':key,'rules':[]}; cat.append(b); return b
def addrule(cat,key,w,conds,noise=None):
    entry(cat,key)['rules'].append({'zone':'mountain','rarity':w,'conditions':conds,'noiseConditions':noise or []})
NS=[C('snowy','eq',False)]; OPEN=[C('treeCoverage','lte',0.01),C('bareSlope','eq',False)]; BARE=[C('bareSlope','eq',True)]
LO=[C('variantNoise','lt',-0.12)]; HI=[C('variantNoise','gt',0.12)]
def lever_live(cat,bop=True):
    """L1: dead biomes out of the open niches; live vanilla/BoP biomes into the freed slots; red rock on dry cliffs."""
    cat=copy.deepcopy(cat)
    for b in cat:
        k=b['key'].split(':')[1]
        if k in ('wasteland_steppe','cold_desert','dryland'): b['rules']=[r for r in b['rules'] if r['zone']!='mountain']
        if k=='windswept_gravelly_hills': b['rules']=[r for r in b['rules'] if r['zone']!='mountain' or any(c['variable']=='bareSlope' and c.get('bool') for c in r['conditions'])]
        if k=='meadow':
            for r in b['rules']:
                for c in r['conditions']:
                    if c['variable']=='moisture' and c.get('value')==0.4: c['value']=0.2
    dry=[C('moisture','lt',0.4)]
    # open + dry, all thermal classes: vanilla base alternatives
    addrule(cat,'minecraft:savanna_plateau',2,NS+OPEN+dry+[C('temperatureC','gte',8)])
    addrule(cat,'minecraft:meadow',1000,NS+OPEN+[C('moisture','between',0.1,0.4),C('temperatureC','lt',12)],[C('flowerNoise','gt',0.15)])
    addrule(cat,'minecraft:sunflower_plains',1000,NS+OPEN+dry+[C('temperatureC','gte',6)],[C('clearingNoise','gt',0.25)])
    # red rock cliffs on the dry side
    addrule(cat,'minecraft:eroded_badlands',4,NS+BARE+[C('moisture','lt',0.3),C('temperatureC','gte',6)])
    addrule(cat,'minecraft:badlands',1000,NS+OPEN+[C('moisture','lt',0.2),C('temperatureC','gte',6)],[C('paleNoise','gt',0.2)])
    addrule(cat,'minecraft:wooded_badlands',1000,NS+OPEN+[C('moisture','between',0.1,0.4),C('temperatureC','gte',6)],[C('paleNoise','lt',-0.2)])
    if bop:
        addrule(cat,'biomesoplenty:prairie',1000,NS+OPEN+dry+[C('temperatureC','gte',0)],HI)
        addrule(cat,'biomesoplenty:rocky_shrubland',1000,NS+OPEN+dry+[C('temperatureC','lt',10)],LO)
        addrule(cat,'biomesoplenty:shrubland',3,NS+OPEN+dry)
        addrule(cat,'biomesoplenty:mediterranean_forest',1000,NS+OPEN+[C('moisture','between',0.1,0.4),C('temperatureC','gte',10)],[C('cherryNoise','gt',0.2)])
        addrule(cat,'biomesoplenty:lavender_field',1000,NS+OPEN+[C('temperatureC','between',4,16)],[C('flowerNoise','lt',-0.3)])
        addrule(cat,'biomesoplenty:grassland',1000,NS+OPEN+[C('moisture','between',0.15,0.6),C('temperatureC','lt',12)],[C('cherryNoise','lt',-0.25)])
        addrule(cat,'biomesoplenty:pasture',1000,NS+OPEN+[C('temperatureC','between',2,12)],[C('clearingNoise','lt',-0.3)])
    return cat
def lever_frozen(cat,bop=True):
    """L4: more answers for frozen ground."""
    cat=copy.deepcopy(cat); FZ=[C('snowy','eq',True)]; open_=[C('treeCoverage','lte',0.01)]
    addrule(cat,'minecraft:ice_spikes',1000,FZ+open_+[C('slope','lte',0.45)],[C('flowerNoise','gt',0.2)])
    addrule(cat,'minecraft:grove',1000,FZ+open_+[C('slope','lte',0.6),C('elevationM','lte',4800)],[C('clearingNoise','gt',0.2)])
    if bop:
        addrule(cat,'biomesoplenty:auroral_garden',1000,FZ+open_+[C('slope','lte',0.9),C('elevationM','gte',4600)],[C('paleNoise','gt',0.15)])
        addrule(cat,'biomesoplenty:wintry_origin_valley',1000,FZ+open_+[C('slope','lte',0.4)],[C('cherryNoise','gt',0.25)])
        addrule(cat,'biomesoplenty:snowblossom_grove',1000,FZ+[C('treeCoverage','gte',0.3)],[C('flowerNoise','lt',-0.2)])
        addrule(cat,'biomesoplenty:snowy_maple_woods',1000,FZ+[C('treeCoverage','gte',0.3)],[C('cherryNoise','lt',-0.2)])
        addrule(cat,'biomesoplenty:muskeg',1000,FZ+[C('slope','lte',0.25),C('elevationM','lte',4600)],[C('paleNoise','lt',-0.25)])
    return cat
def lever_sides(cat,bop=True):
    """L3b: side-specific accents that only exist once exposure exists."""
    cat=copy.deepcopy(cat); wet=[C('exposure','gte',0.15)]; lee=[C('exposure','lte',-0.15)]; F=[C('treeCoverage','gte',0.6)]
    addrule(cat,'minecraft:old_growth_pine_taiga',1000,NS+F+wet+[C('temperatureC','between',3,14)],[C('clearingNoise','gt',0.1)])
    addrule(cat,'minecraft:dark_forest',1000,NS+F+wet+[C('temperatureC','between',10,22)],[C('paleNoise','gt',0.1)])
    addrule(cat,'minecraft:flower_forest',1000,NS+wet+[C('treeCoverage','between',0.3,0.7),C('temperatureC','between',4,18)],[C('flowerNoise','gt',0.1)])
    addrule(cat,'minecraft:windswept_savanna',1000,NS+lee+[C('treeCoverage','lte',0.4),C('bareSlope','eq',False),C('temperatureC','gte',10)],[C('clearingNoise','lt',-0.1)])
    if bop:
        addrule(cat,'biomesoplenty:rainforest',1000,NS+F+wet+[C('temperatureC','gte',14)],[C('cherryNoise','gt',0.1)])
        addrule(cat,'biomesoplenty:redwood_forest',1000,NS+F+wet+[C('temperatureC','between',6,18)],[C('cherryNoise','lt',-0.1)])
        addrule(cat,'biomesoplenty:jade_cliffs',6,NS+BARE+wet+[C('temperatureC','gte',8),C('moisture','gte',0.3)])
        addrule(cat,'biomesoplenty:mystic_grove',1000,NS+F+wet+[C('temperatureC','between',8,20)],[C('paleNoise','lt',-0.3)])
        addrule(cat,'biomesoplenty:lush_savanna',1000,NS+lee+[C('treeCoverage','lte',0.7),C('bareSlope','eq',False),C('temperatureC','gte',14)],[C('flowerNoise','lt',-0.1)])
    return cat
def lever_new(cat,which):
    """L5: new Highlands biomes, plain weights against whatever holds the niche."""
    cat=copy.deepcopy(cat); k='td_highlands:'
    T=lambda a,b:[C('temperatureC','between',a,b)]; E=lambda a,b:[C('elevationM','between',a,b)]
    if 'glacier' in which: addrule(cat,k+'glacier',1000,[C('snowy','eq',True),C('treeCoverage','lte',0.01),C('slope','lte',0.45),C('elevationM','gte',4000)],[C('variantNoise','gt',-0.15)])
    if 'alpine_steppe' in which:
        addrule(cat,k+'alpine_steppe',1000,NS+OPEN+[C('moisture','lt',0.35),C('elevationM','gte',3600)],[C('variantNoise','between',-0.12,0.12)])
    if 'alpine_meadow' in which:
        addrule(cat,k+'alpine_meadow',1000,NS+OPEN+[C('moisture','gte',0.2),C('elevationM','gte',4600)],[C('variantNoise','between',-0.12,0.12)])
        addrule(cat,k+'alpine_meadow',1000,NS+OPEN+[C('moisture','gte',0.2)]+T(-1,3),[C('variantNoise','between',-0.12,0.12)])
    if 'krummholz' in which:
        addrule(cat,k+'krummholz',1000,NS+[C('bareSlope','eq',False),C('treeCoverage','gte',0.3)]+E(4300,4800),[C('variantNoise','gt',-0.12)])
        addrule(cat,k+'krummholz',1000,NS+[C('bareSlope','eq',False),C('treeCoverage','between',0.3,0.4)]+T(1.5,4),[C('variantNoise','gt',-0.12)])
    if 'cloud_forest' in which:
        addrule(cat,k+'cloud_forest',1000,NS+[C('exposure','gte',0.15),C('moisture','gte',0.5),C('treeCoverage','gte',0.3)]+T(8,24)+E(2500,3600),[C('variantNoise','between',-0.12,0.3)])
        addrule(cat,k+'cloud_forest',8,NS+BARE+[C('exposure','gte',0.15),C('moisture','gte',0.5)]+T(8,24)+E(2500,3600))
    if 'golden_larch' in which:
        addrule(cat,k+'golden_larch_slopes',1000,NS+[C('bareSlope','eq',False),C('treeCoverage','gte',0.3),C('moisture','lt',1.0)]+E(3600,4400),[C('variantNoise','between',-0.12,0.12)])
        addrule(cat,k+'golden_larch_slopes',1000,NS+[C('bareSlope','eq',False),C('treeCoverage','gte',0.3),C('moisture','lt',1.0)]+T(3,8),[C('flowerNoise','gt',0.1)])
    if 'rhododendron' in which:
        addrule(cat,k+'rhododendron_slopes',1000,NS+[C('exposure','gte',0),C('moisture','gte',0.6),C('treeCoverage','between',0.3,0.7),C('slope','lte',0.8)]+T(4,18)+E(3000,4400),[C('cherryNoise','gt',0.0)])
    if 'pinyon_juniper' in which:
        addrule(cat,k+'pinyon_juniper',1000,NS+[C('moisture','lt',0.45),C('exposure','lte',0.1),C('bareSlope','eq',False)]+T(5,20)+E(2500,3600),[C('variantNoise','between',-0.12,0.12)])
        addrule(cat,k+'pinyon_juniper',6,NS+BARE+[C('moisture','lt',0.45)]+T(5,20)+E(2500,3600))
    return cat
def metrics(cnt,grassy_hills):
    n=sum(cnt.values()); p=np.array([v/n for v in cnt.values()]); dead=set(DEAD)-({'windswept_hills'} if grassy_hills else set())
    return dict(n1=int((p>=0.01).sum()),n5=int((p>=0.05).sum()),eff=float(np.exp(-(p*np.log(p)).sum())),top=float(p.max()),
                dead=sum(v for k,v in cnt.items() if k in dead)/n,white=sum(v for k,v in cnt.items() if k in WHITE)/n)
if __name__=='__main__':
    ALLNEW=['glacier','alpine_steppe','alpine_meadow','krummholz','cloud_forest','golden_larch','rhododendron','pinyon_juniper']
    def vanilla(cat): return [b for b in cat if b['key'].startswith('minecraft:') or b['key'].startswith('td_')]
    L1=lever_live(CAT); L14=lever_frozen(L1); L134=lever_sides(L14)
    STEPS=[ # label, catalog, sample kwargs, grassy
      ('0 current catalog, re-simulated',CAT,{},False),
      ('1 WP0 grassy windswept hills',CAT,{},True),
      ('2 +live biomes in dead slots, red-rock cliffs',L1,{},True),
      ('3 +frozen variety',L14,{},True),
      ('4 +vegetated steeps',L14,dict(veg_relax=True),True),
      ('5 +exposure, orographic rain, side accents',L134,dict(veg_relax=True,orographic=True),True),
      ('6 +glacier, alpine_steppe (2 new)',lever_new(L134,['glacier','alpine_steppe']),dict(veg_relax=True,orographic=True),True),
      ('7 +all 8 new biomes',lever_new(L134,ALLNEW),dict(veg_relax=True,orographic=True),True),
      ('5v step 5, vanilla only',vanilla(lever_sides(lever_frozen(lever_live(CAT,False),False),False)),dict(veg_relax=True,orographic=True),True),
      ('7v step 7, vanilla only + 8 new',lever_new(vanilla(lever_sides(lever_frozen(lever_live(CAT,False),False),False)),ALLNEW),dict(veg_relax=True,orographic=True),True),
    ]
    data={l:load(f)+(ci,cj) for l,(f,ci,cj) in TILES.items()}
    table=collections.defaultdict(dict); pooled=collections.defaultdict(collections.Counter)
    for ti,(lab,(el,T,b,ci,cj)) in enumerate(data.items()):
        nm=np.vectorize(lambda k: names.get(str(k),str(k)).split(':')[1])(b[::S,::S]); els=el[::S,::S]
        land=(els>=2500)&~np.isin(nm,['river','frozen_river'])
        cnt=collections.Counter(nm[land].tolist()); table['measured'][lab]=metrics(cnt,False); pooled['measured'].update(cnt)
        for name,cat,kw,grassy in STEPS:
            cnt=collections.Counter()
            winds=[(1,0),(-1,0),(0,1),(0,-1)] if kw.get('orographic') else [(1,0)]
            for w in winds:
                s=sample(el,T,ci,cj,100*ti,wind=w,**kw); out=classify(cat,s)
                cnt.update(out[land].tolist())
            table[name][lab]=metrics(cnt,grassy); pooled[name].update(cnt)
            table[name][lab]['none']=cnt.get('(none)',0)/sum(cnt.values())
            if name[0] in '057': table[name][lab]['top']=', '.join(f"{k} {100*v/sum(cnt.values()):.0f}" for k,v in cnt.most_common(14))
    res={}
    for name in ['measured']+[s[0] for s in STEPS]:
        grassy=name not in ('measured','0 current catalog, re-simulated')
        pm=metrics(pooled[name],grassy)
        print(f"\n{name}")
        for lab in TILES:
            m=table[name][lab]
            print(f"   {lab:14s} >=1%: {m['n1']:2d}  >=5%: {m['n5']:2d}  eff {m['eff']:5.1f}  rock/dead {100*m['dead']:3.0f}%  plain snow {100*m['white']:3.0f}%  unmatched {100*m.get('none',0):.1f}%")
            if isinstance(m.get('top'),str): print('        ',m['top'])
        print(f"   POOLED         >=1%: {pm['n1']:2d}  >=5%: {pm['n5']:2d}  eff {pm['eff']:5.1f}  rock/dead {100*pm['dead']:3.0f}%  plain snow {100*pm['white']:3.0f}%")
        res[name]={'tiles':{l:{k:v for k,v in table[name][l].items() if k!='top'} for l in TILES},'pooled':pm}
    json.dump(res,open('variety.json','w'),indent=1)
