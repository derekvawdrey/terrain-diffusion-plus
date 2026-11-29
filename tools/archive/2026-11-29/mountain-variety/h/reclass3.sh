#!/usr/bin/env bash
# reclass3.sh <snap> <tag> [orographic true|false] : CPU. Reclassify captures with exposure (snap's bundled catalog).
H=/tmp/claude-1000/-home-derek-IdeaProjects-terrain-diffusion-plus/a3cdd135-64d4-4707-b9fe-27fdc467314d/scratchpad/agents/mountain-variety/h
CAPS=/home/derek/.cache/td-work/mv-caps
SNAP=$1; TAG=$2; ORO=${3:-true}
d=$H/rc/$TAG; rm -rf $d; mkdir -p $d/config $H/out/$TAG
grep -v "^climate.orographic" $H/run/config/terrain-diffusion-mc.properties > $d/config/terrain-diffusion-mc.properties
echo "climate.orographic.enabled=$ORO" >> $d/config/terrain-diffusion-mc.properties
args=()
for f in $CAPS/cap-*.bin; do b=$(basename $f .bin)
  x=$(echo $b | sed -E 's/^cap-(-?[0-9]+)-(-?[0-9]+)$/\1/'); z=$(echo $b | sed -E 's/^cap-(-?[0-9]+)-(-?[0-9]+)$/\2/')
  args+=("$f" "$CAPS/coarse-$x-$z.bin" $x $z "$d/map-$x-$z.bin"); done
cd $d && java -Xmx8g -Dtd.scale=3 $EXTRA_JAVA -cp "$H/stub3:$(bash $H/cp.sh $SNAP)" harness.Reclassify3 "${args[@]}" 2>&1 | grep -v SLF4J | grep -E "TIME|fallbacks|Exception|Error|at " | tail -40
python3 - <<PY
import numpy as np, glob, re, os
for f in glob.glob('$CAPS/cap-*.bin'):
    x, z = re.match(r'.*cap-(-?\d+)-(-?\d+)\.bin', f).groups()
    raw = open(f, 'rb').read(); W, H, C = np.frombuffer(raw[:12], '<i4'); n = W * H; o = 12
    el = np.frombuffer(raw, '<f4', n, o); o += 4 * n + 16 * n
    o += 2 * n; wm = np.frombuffer(raw, 'u1', n, o)
    bm = np.fromfile('$d/map-%s-%s.bin' % (x, z), '<i2')
    out = np.int32([W, H]).tobytes() + np.round(el).astype('<i2').tobytes() + bm.astype('<i2').tobytes() + np.zeros(n, '<i2').tobytes() + wm.tobytes()
    open('$H/out/$TAG/tile-%s-%s.bin' % (x, z), 'wb').write(out)
    e = '$d/map-%s-%s.bin.exposure' % (x, z)
    if os.path.exists(e): os.replace(e, '$H/out/$TAG/exposure-%s-%s.bin' % (x, z))
PY
rm -f $d/map-*.bin
