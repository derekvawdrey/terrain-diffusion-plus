#!/usr/bin/env bash
# End-to-end verification: static validators, surface-biome reachability, and the soundness of
# every candidate-filter range the explorer will hand the user.
set -uo pipefail

REPO=/home/derek/IdeaProjects/td-mountain-variety
LAB=$REPO/tools/biome-lab
CATALOG=${1:-$HOME/.local/share/PrismLauncher/instances/JapanCraft/minecraft/config/terrain-diffusion-mc/biome_catalog.json}
PIPELINE=/home/derek/IdeaProjects/terrain-diffusion-plus/terrain-diffusion-models/pipeline_data.json
GSON=/home/derek/.gradle/wrapper/dists/gradle-8.14.3-bin/cv11ve7ro1n3o1j4so8xd9n66/gradle-8.14.3/lib/gson-2.10.jar
N=${2:-2000000}
OUTDIR=${OUTDIR:-/tmp/claude-1000/-home-derek-IdeaProjects-terrain-diffusion-plus/a3cdd135-64d4-4707-b9fe-27fdc467314d/scratchpad/agents/mountain-variety/tools/../lab}

cd "$REPO"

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
python3 /tmp/claude-1000/-home-derek-IdeaProjects-terrain-diffusion-plus/a3cdd135-64d4-4707-b9fe-27fdc467314d/scratchpad/agents/mountain-variety/tools/check_soundness.py "$CATALOG" "$PIPELINE" "$N" "$GSON:$OUTDIR/out" 2>&1 | tail -6
SOUND_RC=${PIPESTATUS[0]}

echo
echo "=============================================================="
echo "verdict: reachability rc=$STATUS_RC  soundness rc=$SOUND_RC"
echo "=============================================================="
