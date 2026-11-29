#!/usr/bin/env bash
# capture.sh "x z" ... : acquire a GPU slot, capture 2048 tiles at those block origins (scale 3, seed fixed)
S=/tmp/claude-1000/-home-derek-IdeaProjects-terrain-diffusion-plus/9cd00702-ea9f-423a-bbff-0fa9c064187a/scratchpad/h
slot_dir=/tmp/td-wonders-slots; got=""
while [ -z "$got" ]; do
  for i in 0 1; do exec 8>"$slot_dir/slot$i"; if flock -n 8; then got=$i; break; fi; done
  [ -n "$got" ] || sleep 10
done
echo "slot $got"
cd $S/run
for a in "$@"; do set -- $a
  f=$S/caps/cap-$1-$2.bin
  [ -f $f ] && { echo "have $f"; continue; }
  java -Xmx12g -Dtd.scale=3 -DterrainDiffusion.devModelDirectory=/home/derek/IdeaProjects/terrain-diffusion-plus/terrain-diffusion-models \
    -cp "$S/stub:$(cat $S/cp.txt)" harness.Capture $1 $2 2048 7388679366529028951 $f 2>&1 | grep -v "^\s*at \|DEBUG" | tail -5
done
