import td, sys
tag=sys.argv[1]; tiles=sys.argv[2:]
names,_=td.catalog(f'{td.S}/cand1.json' if len(sys.argv)<0 else '/home/derek/IdeaProjects/td-catalog-mountains/versions/1.21.1/common/src/main/resources/biome_catalog.json')
for t in tiles:
    cap=td.load_cap(t); m=td.load_map(f'{td.S}/maps/{tag}-{t}.bin')
    print('=====',t,'whole tile'); print(td.fmt_tally(td.tally(cap,m,names),0.03))
    for a in td.AREAS:
        if a[1]==t: print('--',a[0]); print(td.fmt_tally(td.tally(cap,m,names,a[2],a[3]),0.03))
