"""Variety before (measured) and after (simulated niche table) on the fetched tiles.  Estimate only."""
import json, numpy as np, collections, sys
from scipy.ndimage import uniform_filter, map_coordinates, zoom
names=json.load(open('status.json'))['biomes']
co=json.load(open('coarse.json')); CH={k:np.array(v,dtype=float) for k,v in co['channels'].items()}
TILES={'A warm dry (2688,11136)':('belt.bin',14,3),'B cold wet (-8064,28032)':('wet.bin',36,-11),
       'C warm wet (25728,26496)':('t3.bin',34,33),'D cool steep (22656,17280)':('t4.bin',22,29)}
DEAD={'windswept_hills','stony_peaks','windswept_gravelly_hills','wasteland_steppe','cold_desert','crag','dryland'}
WHITE={'snowy_slopes','frozen_peaks','jagged_peaks'}
def coarse_at(name,ci,cj):
    zz,xx=np.mgrid[0:1024,0:1024]
    fi=(ci*768+384-512+zz)/768.0-0.5+40; fj=(cj*768+384-512+xx)/768.0-0.5+40
    return map_coordinates(CH[name],[fi,fj],order=1,mode='nearest')
rng=np.random.default_rng(7)
_nodes={}
def comp_noise(biome):
    # value noise, 1800-block wavelength, mapped to ~uniform through its empirical CDF
    if biome not in _nodes:
        _nodes[biome]=(rng.random((4,4)), rng.random(2))
    g,off=_nodes[biome]
    zz,xx=np.mgrid[0:1024,0:1024]
    v=map_coordinates(g,[1+off[0]+zz/1800.0,1+off[1]+xx/1800.0],order=1)
    return np.clip(0.5+(v-0.5)*1.35,1e-4,1-1e-4)   # bilinear value noise has sd .214 vs uniform .289
def metrics(counter):
    n=sum(counter.values()); p=np.array([v/n for v in counter.values()])
    eff=float(np.exp(-(p*np.log(p)).sum()))
    return dict(n1=int((p>=0.01).sum()), n5=int((p>=0.05).sum()), eff=eff, top=float(p.max()),
                dead=sum(v for k,v in counter.items() if k in DEAD)/n, white=sum(v for k,v in counter.items() if k in WHITE)/n)
def load(f):
    a=np.fromfile(f,dtype='<i2',count=4*1024*1024).reshape(4,1024,1024)
    return a[0].astype(float),a[1]/100.0,a[2]
def niche(cfg):
    """returns function(sample arrays) -> dict biome -> weight array"""
    B='B' in cfg; H='H' in cfg
    def f(s):
        E,T,m,sl,ex,bare,snow=s['E'],s['T'],s['m'],s['sl'],s['ex'],s['bare'],s['snow']
        frozen=snow|(T<-5)
        bT=np.select([T>18,T>8,T>3,T>1.5],[0,1,2,3],4); bE=np.select([E<2500,E<3600,E<4400,E<4800,E<5400],[0,1,2,3,4],5)
        band=np.maximum(bT,bE)
        wet=(m>=0.8)|((m>=0.5)&(ex>=0.15)); dry=((m<0.35)|((m<0.6)&(ex<=-0.15)))&~wet; mid=~wet&~dry
        gs=np.clip((s['gs']-60)/90,0,1); eff=m*gs
        medium=(sl>=0.62)&~bare
        forest=(eff>=0.5)&~bare&~medium; sparse=((eff>=0.2)&(eff<0.5)&~bare)|(medium&(eff>=0.2)); opn=~forest&~sparse&~bare
        trees=forest|sparse
        W=collections.defaultdict(lambda: np.zeros(E.shape))
        def add(k,w,cond,mod=None):
            if mod=='B' and not B: return
            if mod=='H' and not H: return
            W[k]+=w*cond
        fz=frozen; uf=~frozen
        # frozen
        steep=bare|(sl>0.75)
        add('jagged_peaks',4,fz&steep); add('frozen_peaks',2,fz&steep)
        gentle=fz&~steep&~trees&(sl<=0.45)
        add('snowy_slopes',3,gentle); add('frozen_peaks',3,gentle&(E>=4400)); add('ice_spikes',0.7,gentle&(E>=4000))
        add('auroral_garden',1.5,gentle,'B'); add('wintry_origin_valley',0.7,gentle&(E<4600),'B'); add('glacier',5,gentle&(E>=4000),'H')
        mids=fz&~steep&~trees&(sl>0.45)
        add('snowy_slopes',3,mids); add('frozen_peaks',3,mids&(E>=4400)); add('auroral_garden',1,mids,'B')
        ft=fz&~steep&trees
        add('grove',2.5,ft); add('snowy_taiga',2,ft); add('snowy_coniferous_forest',2,ft,'B'); add('snowy_fir_clearing',2,ft&sparse,'B')
        add('snowblossom_grove',1.5,ft&wet,'B'); add('snowy_maple_woods',1.5,ft&~dry,'B'); add('muskeg',0.7,ft&(sl<0.2),'B')
        # montane
        b=uf&(band<=1); nb=~bare
        c=b&nb&wet&trees
        add('old_growth_spruce_taiga',2,c&(T<12)); add('dark_forest',2,c&(T>=10)); add('old_growth_pine_taiga',2,c&(T<14)); add('forest',1.5,c)
        add('sparse_jungle',2,c&(T>=20)); add('rainforest',3,c&(T>=14),'B'); add('redwood_forest',2,c&(T<18),'B'); add('rocky_rainforest',2,c&(T>=18),'B')
        add('mystic_grove',0.5,c,'B'); add('cloud_forest',6,c,'H')
        c=b&nb&mid&trees
        add('forest',2,c); add('taiga',2,c&(T<12)); add('birch_forest',1.5,c); add('cherry_grove',0.5,c)
        add('maple_woods',2,c,'B'); add('seasonal_forest',2,c,'B'); add('coniferous_forest',2,c&(T<14),'B'); add('aspen_glade',1.5,c&sparse,'B'); add('woodland',1.5,c&sparse,'B')
        c=b&nb&dry
        add('wooded_badlands',2,c&(T>=10)); add('savanna_plateau',2,c&(T>=12)); add('windswept_savanna',1,c&(T>=14)); add('windswept_forest',2,c&(T<12))
        add('mediterranean_forest',3,c&(T>=10),'B'); add('shrubland',2,c,'B'); add('scrubland',2,c&(T>=14),'B'); add('rocky_shrubland',2,c,'B'); add('lush_savanna',1.5,c&(T>=16),'B')
        add('pinyon_juniper',6,c&(T>=5),'H')
        c=b&nb&~dry&opn
        add('meadow',2,c); add('highland',2,c,'B'); add('moor',1.5,c&(T<12),'B'); add('lavender_field',1,c,'B')
        c=b&bare
        add('stony_peaks',2,c); add('crag',2,c&(T<12),'B'); add('jade_cliffs',3,c&wet&(T>=10),'B'); add('eroded_badlands',2,c&dry&(T>=14))
        add('pinyon_juniper',5,c&dry&(T>=5),'H'); add('cloud_forest',5,c&wet,'H')
        # subalpine
        b=uf&(band==2)
        c=b&nb&wet&trees
        add('taiga',2,c); add('flower_forest',1.5,c); add('cherry_grove',1,c); add('fir_clearing',2,c,'B'); add('origin_valley',0.5,c,'B'); add('coniferous_forest',2,c,'B'); add('rhododendron_slopes',5,c,'H')
        c=b&nb&mid&trees
        add('taiga',2,c); add('windswept_forest',2,c); add('coniferous_forest',2,c,'B'); add('maple_woods',1.5,c,'B'); add('aspen_glade',2,c,'B'); add('seasonal_forest',1.5,c,'B'); add('golden_larch_slopes',6,c,'H')
        c=b&nb&dry
        add('windswept_forest',2,c); add('windswept_hills',2,c); add('highland',2,c&(m>=0.2),'B'); add('rocky_shrubland',2,c,'B'); add('shrubland',1.5,c,'B')
        add('wasteland_steppe',0.3,c,'B'); add('cold_desert',0.3,c,'B'); add('golden_larch_slopes',3,c,'H'); add('alpine_steppe',4,c,'H')
        c=b&nb&~dry&opn
        add('meadow',3,c); add('highland',2,c,'B'); add('moor',1.5,c,'B'); add('hot_springs',0.3,c,'B')
        c=b&bare
        add('stony_peaks',2,c); add('windswept_gravelly_hills',1,c); add('crag',2,c,'B'); add('jade_cliffs',2,c&wet&(T>=10),'B')
        # treeline
        b=uf&(band==3); c=b&nb
        add('windswept_forest',3,c); add('fir_clearing',2,c&~dry,'B'); add('meadow',1.5,c&~dry); add('windswept_hills',1.5,c&dry); add('krummholz',8,c,'H')
        c=b&bare; add('stony_peaks',2,c); add('windswept_gravelly_hills',1.5,c); add('crag',2,c,'B')
        # alpine
        b=uf&(band==4); c=b&nb&~dry
        add('meadow',4,c); add('highland',2,c,'B'); add('moor',1.5,c,'B'); add('lavender_field',0.7,c,'B'); add('origin_valley',0.4,c,'B'); add('alpine_meadow',6,c,'H')
        c=b&nb&dry
        add('windswept_hills',2,c); add('savanna_plateau',1.5,c&(T>=12)); add('highland',2,c&(m>=0.2),'B'); add('tundra',1.5,c&(T<3),'B'); add('rocky_shrubland',1,c,'B'); add('alpine_steppe',6,c,'H')
        c=b&bare; add('stony_peaks',2,c); add('windswept_gravelly_hills',2,c); add('crag',2,c,'B')
        # nival, unfrozen
        b=uf&(band==5)
        add('stony_peaks',3,b); add('windswept_gravelly_hills',2,b); add('crag',2,b,'B'); add('meadow',1,b&nb&~dry)
        return W
    return f
def simulate(el,T,ci,cj,cfg,orographic=True,wind=(1.0,0.0)):
    P=np.maximum(coarse_at('Precip',ci,cj),0); Ts=coarse_at('T std',ci,cj)/100; CV=coarse_at('Precip CV',ci,cj)
    sm=el
    for _ in range(3): sm=uniform_filter(sm,13,mode='nearest')
    gy,gx=np.gradient(sm,10.0); sl=np.hypot(gx,gy)
    Ec=np.maximum(CH['Elev'],0); Ecs=uniform_filter(Ec,3,mode='nearest'); cgy,cgx=np.gradient(Ecs,7680.0)
    CH['_gx'],CH['_gy']=cgx,cgy
    cex=np.clip((coarse_at('_gx',ci,cj)*wind[0]+coarse_at('_gy',ci,cj)*wind[1])/0.05,-1,1)
    lex=np.clip((gx*wind[0]+gy*wind[1])/0.5,-1,1)
    ex=np.clip(0.65*cex+0.35*lex,-1,1)*np.clip((el-800)/1000,0,1)
    if orographic:
        P=P*(1-0.5*np.maximum(0,-ex))+450*np.maximum(0,ex)*np.clip((el-1000)/1500,0,1)
    else: ex=ex*0
    tEff=np.maximum(0,T+0.5*Ts); pet=np.maximum(250,250+25*tEff+0.7*tEff**2); m=P/pet*(1-0.35*np.clip(CV/100,0,1))
    x=np.clip((5-T)/np.maximum(Ts*1.414,0.1),-1,1); gs=365*(0.5-np.arcsin(x)/np.pi)
    bareT=0.7+0.49*np.clip((m-0.35)/0.45,0,1); bare=sl>=bareT
    snow=((T<-0.5))&(P>150)
    s=dict(E=el,T=T,m=m,sl=sl,ex=ex,bare=bare,snow=snow,gs=gs)
    W=niche(cfg)(s)
    best=np.full(el.shape,-np.inf); idx=np.zeros(el.shape,dtype=int); keys=sorted(W)
    for i,k in enumerate(keys):
        w=W[k]; key=np.where(w>0,np.log(comp_noise(k))/np.maximum(w,1e-9),-np.inf)
        upd=key>best; best[upd]=key[upd]; idx[upd]=i
    return np.array(keys)[idx], s, np.isfinite(best)
if __name__=='__main__':
    rows=[]; pooled=collections.defaultdict(collections.Counter)
    for label,(f,ci,cj) in TILES.items():
        el,T,b=load(f)
        nm=np.vectorize(lambda k: names.get(str(k),str(k)).split(':')[1])(b)
        land=(el>=2500)&~np.isin(nm,['river','frozen_river'])
        before=collections.Counter(nm[land].tolist()); res={'before (measured)':before}
        for cfg,lab in (('V','after: vanilla only'),('VB','after: vanilla + BoP'),('VBH','after: + new biomes')):
            out,s,ok=simulate(el,T,ci,cj,cfg)
            res[lab]=collections.Counter(out[land&ok].tolist())
            if cfg=='VB':
                print(label,'exposure: windward',round(float((s['ex'][land]>0.15).mean()),2),'lee',round(float((s['ex'][land]<-0.15).mean()),2),'moisture p10/50/90',np.round(np.percentile(s['m'][land],[10,50,90]),2),'unmatched',round(float(1-ok[land].mean()),4))
        for lab,cnt in res.items():
            mt=metrics(cnt); pooled[lab].update(cnt)
            # after WP0 windswept_hills is grassy: not counted dead in "after" rows
            dead=mt['dead'] if 'before' in lab else mt['dead']-cnt.get('windswept_hills',0)/sum(cnt.values())
            print(f"{label:28s} {lab:24s} biomes>=1%: {mt['n1']:2d}  >=5%: {mt['n5']:2d}  effective: {mt['eff']:5.1f}  largest: {100*mt['top']:3.0f}%  rock/gravel/dead: {100*dead:3.0f}%  plain snow: {100*mt['white']:3.0f}%")
            if 'BoP' in lab or 'new' in lab or 'before' in lab:
                n=sum(cnt.values()); print('      ',', '.join(f"{k} {100*v/n:.0f}" for k,v in cnt.most_common(12)))
    print('POOLED (4 tiles)')
    for lab,cnt in pooled.items():
        mt=metrics(cnt); dead=mt['dead'] if 'before' in lab else mt['dead']-cnt.get('windswept_hills',0)/sum(cnt.values())
        print(f"  {lab:24s} biomes>=1%: {mt['n1']:2d}  >=5%: {mt['n5']:2d}  effective: {mt['eff']:5.1f}  largest: {100*mt['top']:3.0f}%  rock/gravel/dead: {100*dead:3.0f}%  plain snow: {100*mt['white']:3.0f}%")
