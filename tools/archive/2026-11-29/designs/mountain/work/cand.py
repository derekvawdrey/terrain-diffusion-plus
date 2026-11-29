import json,math,sys
R='/home/derek/IdeaProjects/terrain-diffusion-plus/versions/1.21.1/common/src/main/resources/'
cat=json.load(open(R+'biome_catalog.json'))+json.load(open(R+'biome_catalog_BoP.json'))
def clamp01(v): return max(0,min(1,v))
def derive(elev,temp,tSeason,precip,pCV,slope,variantNoise=0.0,snowNoise=0):
    tStd=tSeason/100; tEff=max(0,temp+0.5*tStd); pet=max(250,250+25*tEff+0.7*tEff*tEff)
    arid=precip/max(1,pet); tm=arid*(1-0.35*clamp01(pCV/100))
    amp=tStd*1.414; x=(5-temp)/amp
    gs=365 if x<=-1 else 0 if x>=1 else 365*(0.5-math.asin(x)/math.pi)
    eff=tm*clamp01((gs-60)/90)
    bareT=0.7+0.49*clamp01((tm-0.35)/0.45)
    none=eff<0.2; sp=not none and eff<0.5; fo=not none and 0.5<=eff<0.8; de=not none and 0.8<=eff<1.3; rf=not none and eff>=1.3
    med=0.62<=slope<bareT; bare=slope>=bareT
    if med:
        if fo or de or rf: sp=True
        fo=de=rf=False
    if bare:
        if slope<bareT+0.35 and tm>0.15 and variantNoise>0.3:
            bare=False
            if fo or de or rf: sp=True
            fo=de=rf=False
        else: none=True; sp=fo=de=rf=False
    tc=1.0 if rf else 0.85 if de else 0.62 if fo else 0.35 if sp else 0.0
    st=temp+snowNoise; snow=(st<-2 or (elev>800 and st<-0.5)) and precip>150 and not (slope>0.78 and elev<=1500)
    return dict(elevationM=elev,temperatureC=temp,temperatureSeasonality=tSeason,precipitationMm=precip,precipitationCv=pCV,moisture=tm,aridity=arid,treeMoisture=tm,treeCoverage=tc,sparsity=1-tc,slope=slope,growingSeasonDays=gs,ocean=elev<0,snowy=snow,bareSlope=bare,mountain=elev>2500,lowland=elev<200)
def ok(c,s):
    if c['variable'] not in s: return True
    v=s[c['variable']]
    if 'bool' in c: return v==c['bool']
    op=c['op'];a=c['value']
    return {'eq':abs(v-a)<1e-6,'gt':v>a,'gte':v>=a,'lt':v<a,'lte':v<=a,'between':a<=v<=c.get('value2',a)}[op]
def cands(s):
    zone='mountain' if s['mountain'] else 'lowland'
    out=[]
    for b in cat:
        for r in b['rules']:
            zs=[zone]+(['bareSlope'] if s['bareSlope'] and zone=='lowland' else [])
            if r['zone'] in zs and all(ok(c,s) for c in r.get('conditions',[])):
                n=','.join(f"{c['variable'][:4]}{c['op']}{c['value']}" for c in r.get('noiseConditions',[]))
                out.append((r['zone'][0],b['key'].split(':')[1],r.get('rarity',1),n))
    return out
if __name__=='__main__':
    for elev in (1200,1800,2300):
      for temp in (14,8,2):
        for precip in (150,400,900,1800):
          for slope in (0.3,0.66,1.0):
            s=derive(elev,temp,700,precip,50,slope)
            cs=cands(s)
            print(f"E{elev} T{temp} P{precip} sl{slope} moist{s['moisture']:.2f} tc{s['treeCoverage']} snow{int(s['snowy'])} bare{int(s['bareSlope'])}: "+'; '.join(f"{z}:{k}*{w:g}{'['+n+']' if n else ''}" for z,k,w,n in cs))
