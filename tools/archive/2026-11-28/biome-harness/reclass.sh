#!/usr/bin/env bash
# reclass.sh <catalog.json|bundled> <tag> [tiles...] : reclassify captured tiles with a merged catalog override
S=/tmp/claude-1000/-home-derek-IdeaProjects-terrain-diffusion-plus/9cd00702-ea9f-423a-bbff-0fa9c064187a/scratchpad/h
cat=$1; tag=$2; shift 2
d=$S/rc/$tag; rm -rf $d; mkdir -p $d/config/terrain-diffusion-mc
[ "$cat" != bundled ] && cp "$cat" $d/config/terrain-diffusion-mc/biome_catalog.json
cp $S/run/config/terrain-diffusion-mc.properties $d/config/
args=()
for t in "$@"; do
  case $t in T1) xz="22528 16384";; T2) xz="2048 10240";; T3) xz="2048 6144";; T4) xz="22528 26624";; T5) xz="22528 24576";; T6) xz="-10240 26624";; T7) xz="-14336 22528";; esac
  set -- $xz; args+=("$S/caps/cap-$1-$2.bin" $1 $2 "$S/maps/$tag-$t.bin")
done
cd $d && java -Xmx8g -cp "$S/stub:$(cat $S/cp.txt)" harness.Reclassify "${args[@]}" 2>&1 | grep -v SLF4J
