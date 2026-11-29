#!/usr/bin/env bash
# End-to-end verification: static validators, surface-biome reachability, and the soundness of
# every candidate-filter range the explorer will hand the user.
set -uo pipefail

REPO=/home/derek/IdeaProjects/td-catalog-mountains
LAB=$REPO/tools/biome-lab
CATALOG=${1:-$HOME/.local/share/PrismLauncher/instances/JapanCraft/minecraft/config/terrain-diffusion-mc/biome_catalog.json}
PIPELINE=$HOME/.local/share/PrismLauncher/instances/JapanCraft/minecraft/terrain-diffusion-models/pipeline_data.json
GSON=/home/derek/.gradle/caches/modules-2/files-2.1/com.google.code.gson/gson/2.10/dd9b193aef96e973d5a11ab13cd17430c2e4306b/gson-2.10.jar
N=${2:-2000000}
OUTDIR=${OUTDIR:-/tmp/claude-1000/-home-derek-IdeaProjects-terrain-diffusion-plus/9cd00702-ea9f-423a-bbff-0fa9c064187a/scratchpad/labout}

mkdir -p "$OUTDIR"; cd "$REPO"

echo "=============================================================="
echo "1. biome-lab: static validators + Monte Carlo"
echo "=============================================================="
( cd tools/biome-lab && python3 run.py --catalog "$CATALOG" --pipeline-data "$PIPELINE" \
    --min-samples "$N" --force-montecarlo --report "$OUTDIR/final.md" 2>&1 | tail -6 )

echo
echo "=============================================================="
echo "2. Surface-biome reachability"
echo "=============================================================="
python3 "$LAB/analysis/status.py" "$CATALOG" "$OUTDIR/final.md"
STATUS_RC=$?

echo
echo "=============================================================="
echo "3. Candidate-filter soundness (explorer 'Show on Map')"
echo "=============================================================="
rm -rf "$OUTDIR/out" && mkdir -p "$OUTDIR/out"
javac -nowarn -d "$OUTDIR/out" -cp "$GSON" -sourcepath common/src/main/java \
    common/src/main/java/com/github/xandergos/terraindiffusionmc/biome/BiomeCandidateFilterCalculator.java \
    "$LAB/analysis/CandProbe.java" || exit 1
python3 "$LAB/analysis/check_soundness.py" "$CATALOG" "$PIPELINE" "$N" "$GSON:$OUTDIR/out" 2>&1 | tail -6
SOUND_RC=${PIPESTATUS[0]}

echo
echo "=============================================================="
echo "verdict: reachability rc=$STATUS_RC  soundness rc=$SOUND_RC"
echo "=============================================================="
