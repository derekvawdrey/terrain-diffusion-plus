#!/usr/bin/env bash
# tune3.sh <tag> "<java -D flags>" : reclassify with exposure overrides, print design-tile + pooled metrics
H=/tmp/claude-1000/-home-derek-IdeaProjects-terrain-diffusion-plus/a3cdd135-64d4-4707-b9fe-27fdc467314d/scratchpad/agents/mountain-variety/h
EXTRA_JAVA="$2" bash $H/reclass3.sh ${SNAP:-wp3dev} $1 ${ORO:-true} >/dev/null 2>&1
cd $H/.. && python3 tools/metrics.py $1 ${SNAP:-wp3dev} --grassy | grep -v "^      " | head -6
