#!/usr/bin/env bash
# tests.sh <snap> : standalone checks (BiomeCatalogSmokeTest 3 modes, LapseRateTest)
H=/tmp/claude-1000/-home-derek-IdeaProjects-terrain-diffusion-plus/a3cdd135-64d4-4707-b9fe-27fdc467314d/scratchpad/agents/mountain-variety/h
CP="$(bash $H/cp.sh $1)"
for m in bundled minimal apply; do d=$H/tests/$m; rm -rf $d; mkdir -p $d
  (cd $d && java -cp "$CP" com.github.xandergos.terraindiffusionmc.biome.BiomeCatalogSmokeTest $m $d 2>&1 | grep -v SLF4J | tail -2); done
d=$H/tests/lapse; rm -rf $d; mkdir -p $d; (cd $d && java -cp "$CP" com.github.xandergos.terraindiffusionmc.pipeline.LapseRateTest 2>&1 | grep -v SLF4J | tail -2)
