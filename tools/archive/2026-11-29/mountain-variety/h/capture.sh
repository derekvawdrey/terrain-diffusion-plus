#!/usr/bin/env bash
H=/tmp/claude-1000/-home-derek-IdeaProjects-terrain-diffusion-plus/a3cdd135-64d4-4707-b9fe-27fdc467314d/scratchpad/agents/mountain-variety/h
mkdir -p /home/derek/.cache/td-work/mv-caps
got=""
while [ -z "$got" ]; do
  for i in 0 1; do exec 8>/tmp/td-wonders-slots/slot$i; if flock -n 8; then got=$i; break; fi; done
  [ -n "$got" ] || sleep 15
done
echo "slot $got $(date +%T)"
cd $H/run && java -Xmx11g -Dtd.scale=3 -DterrainDiffusion.devModelDirectory=/home/derek/IdeaProjects/terrain-diffusion-plus/terrain-diffusion-models \
  -cp "$(bash $H/cp.sh base)" harness.Capture 7388679366529028951 2048 /home/derek/.cache/td-work/mv-caps \
  0 8192 2048 8192 0 10240 2048 10240  -10240 26624 -8192 26624 -10240 28672 -8192 28672  24576 24576 26624 24576 24576 26624 26624 26624  20480 14336 22528 14336 20480 16384 22528 16384  0 0 -6144 4096 2>&1 | grep -E "captured|Exception|Error"
echo "done $(date +%T)"
