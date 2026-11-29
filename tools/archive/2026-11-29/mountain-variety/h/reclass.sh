#!/usr/bin/env bash
# reclass.sh <snap> <catdir|bundled> <tag> : CPU only. Reclassify the captured tiles with the merged catalog of <catdir>
# (biome_catalog.json + biome_catalog_BoP.json) and write probe-format dumps to out/<tag>/ (elevation from the capture).
H=/tmp/claude-1000/-home-derek-IdeaProjects-terrain-diffusion-plus/a3cdd135-64d4-4707-b9fe-27fdc467314d/scratchpad/agents/mountain-variety/h
CAPS=/home/derek/.cache/td-work/mv-caps
SNAP=$1; CAT=$2; TAG=$3; EXTRA=${EXTRA_JAVA:-}
d=$H/rc/$TAG; rm -rf $d; mkdir -p $d/config/terrain-diffusion-mc $H/out/$TAG
cp $H/run/config/terrain-diffusion-mc.properties $d/config/
if [ "$CAT" != bundled ]; then python3 -c "
import json; r='$CAT'
json.dump(json.load(open(r+'/biome_catalog.json'))+json.load(open(r+'/biome_catalog_BoP.json')),open('$d/config/terrain-diffusion-mc/biome_catalog.json','w'))"; fi
args=()
for f in $CAPS/cap-*.bin; do b=$(basename $f .bin); xz=${b#cap-}; x=${xz%-*}; z=${xz##*-}
  # names like cap--10240-26624: x may be negative
  x=$(echo $b | sed -E 's/^cap-(-?[0-9]+)-(-?[0-9]+)$/\1/'); z=$(echo $b | sed -E 's/^cap-(-?[0-9]+)-(-?[0-9]+)$/\2/')
  args+=("$f" $x $z "$d/map-$x-$z.bin"); done
cd $d && java -Xmx8g -Dtd.scale=3 $EXTRA -cp "$(bash $H/cp.sh $SNAP)" harness.Reclassify "${args[@]}" 2>&1 | grep -v SLF4J | grep -E "TIME|fallbacks|Exception|Error" | tail -40
python3 - <<PY
import numpy as np, glob, os, re
for f in glob.glob('$CAPS/cap-*.bin'):
    x, z = re.match(r'.*cap-(-?\d+)-(-?\d+)\.bin', f).groups()
    raw = open(f, 'rb').read(); W, H, C = np.frombuffer(raw[:12], '<i4'); n = W * H; o = 12
    el = np.frombuffer(raw, '<f4', n, o); o += 4 * n + 16 * n
    o += 2 * n; wm = np.frombuffer(raw, 'u1', n, o)
    bm = np.fromfile('$d/map-%s-%s.bin' % (x, z), '<i2')
    out = np.int32([W, H]).tobytes() + np.round(el).astype('<i2').tobytes() + bm.astype('<i2').tobytes() + np.zeros(n, '<i2').tobytes() + wm.tobytes()
    open('$H/out/$TAG/tile-%s-%s.bin' % (x, z), 'wb').write(out)
PY
rm -f $d/map-*.bin
