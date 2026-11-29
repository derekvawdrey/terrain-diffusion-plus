#!/usr/bin/env bash
# Usage: run.sh <mode: true|false|verify> <label>
# Fresh world (terrain disk cache kept), forceloads fixed 16x16-chunk areas one at a time,
# reports wall time and server CPU seconds per area (excluding the 20 s quiet window).
set -u
W=$(cd "$(dirname "$0")" && pwd)
cd "$W"
MODE=$1; LABEL=$2
OUT="$W/results/$LABEL"; mkdir -p "$OUT"
rm -rf world logs
mkdir -p config
echo "worldgen.bounded_noise_fill=$MODE" > config/terrain-diffusion-mc.properties
: > cmds.txt
# area list: x z (block min corner of a 256x256 block / 16x16 chunk square)
IFS=";" read -r -a AREAS <<< "${AREA_LIST:-}"

tail -n +1 -f cmds.txt | java -Xms6G -Xmx10G -jar fabric-server-launch.jar nogui > "$OUT/server.log" 2>&1 &
sleep 2
PID=$(pgrep -f 'fabric-server-launch[.]jar' | head -1)
echo "pid $PID"
for i in $(seq 1 600); do grep -q 'Done (' "$OUT/server.log" && break; sleep 1; done
grep -o 'Done ([0-9.]*s)' "$OUT/server.log"

cpu() { awk '{print $14+$15}' /proc/$PID/stat; }
HZ=$(getconf CLK_TCK)
wait_idle() { # prints seconds until the 20 s quiet window began
  local quiet=0 prev=$(cpu) t0=$(date +%s.%N) last_busy=$(date +%s.%N)
  while :; do
    sleep 0.25
    local now=$(cpu) ts=$(date +%s.%N)
    local cores=$(echo "($now-$prev)/$HZ/0.25" | bc -l)
    prev=$now
    if (( $(echo "$cores > 0.30" | bc -l) )); then last_busy=$ts; fi
    if (( $(echo "$ts - $last_busy > 20" | bc -l) )); then
      echo "$last_busy - $t0" | bc -l; return
    fi
  done
}
echo "save-off" >> cmds.txt
sleep 25  # let post-start work settle
if [ -n "${LOCATE_FROM:-}" ]; then
  AREAS=()
  for o in $LOCATE_FROM; do
    ox=${o%,*}; oz=${o#*,}
    n0=$(grep -c "nearest" "$OUT/server.log")
    echo "execute positioned $ox 64 $oz run locate structure ${LOCATE_TARGET:-#minecraft:village}" >> cmds.txt
    for i in $(seq 1 120); do [ "$(grep -c "nearest\|Could not find" "$OUT/server.log")" -gt "$n0" ] && break; sleep 1; done
    line=$(grep "nearest" "$OUT/server.log" | tail -1)
    echo "locate from $ox,$oz: $line" | tee -a "$OUT/summary.txt"
    xz=$(echo "$line" | sed -nE 's/.*\[(-?[0-9]+), [^,]+, (-?[0-9]+)\].*/\1 \2/p')
    [ -n "$xz" ] && set -- $xz && AREAS+=("$(( ($1 >> 4 << 4) - 128 )) $(( ($2 >> 4 << 4) - 128 ))")
  done
fi
for a in "${AREAS[@]}"; do
  set -- $a
  c0=$(cpu)
  echo "forceload add $1 $2 $(( $1 + 255 )) $(( $2 + 255 ))" >> cmds.txt
  wall=$(wait_idle)
  c1=$(cpu)
  cpus=$(echo "($c1-$c0)/$HZ" | bc -l)
  printf "area %s %s: wall %.1f s, cpu %.1f s (incl. quiet window)\n" "$1" "$2" "$wall" "$cpus" | tee -a "$OUT/summary.txt"
done
echo "stop" >> cmds.txt
for i in $(seq 1 120); do kill -0 $PID 2>/dev/null || break; sleep 1; done
pkill -f 'tail -n [+]1 -f cmds.txt' || true
grep -E "Bounded noise fill|Chunk generation waited" "$OUT/server.log" | tail -30 >> "$OUT/summary.txt"
cat "$OUT/summary.txt"
