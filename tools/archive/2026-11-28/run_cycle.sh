#!/usr/bin/env bash
# run_cycle.sh <merged catalog|none> <tag> "x z r"... : one overworld cycle on the shared caves dev server with the
# catalog override in place only while our cycle holds the lock; region dir copied to scratchpad/cycles/<tag>.
S=/tmp/claude-1000/-home-derek-IdeaProjects-terrain-diffusion-plus/9cd00702-ea9f-423a-bbff-0fa9c064187a/scratchpad
R=/home/derek/IdeaProjects/td-natural-wonders; CFG=$R/caves/fabric/runs/server/config/terrain-diffusion-mc
LOCK=$R/tools/out/.caves_cycle.lock
cat=$1; tag=$2; shift 2
cleanup() { rm -f "$CFG/biome_catalog.json"; rmdir "$CFG" 2>/dev/null; }
trap cleanup EXIT
while true; do
  until flock -n "$LOCK" true; do sleep 30; done
  if [ "$cat" != none ]; then mkdir -p "$CFG"; cp "$cat" "$CFG/biome_catalog.json"; fi
  out=$(cd $R && TDCONF="${TDCONF:-}" DIM=minecraft:overworld SEED=7388679366529028951 caves/tools/deep_cycle.sh "$@" 2>&1)
  cleanup
  echo "$out" | tail -15
  echo "$out" | grep -q "another caves cycle is running\|a caves dev server is already running" && { sleep 60; continue; }
  break
done
rm -rf $S/cycles/$tag; mkdir -p $S/cycles/$tag && cp -r $R/caves/fabric/runs/server/world/region $S/cycles/$tag/ && ls $S/cycles/$tag/region | wc -l
