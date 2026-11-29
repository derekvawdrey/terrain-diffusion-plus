#!/usr/bin/env bash
# run.sh <jar> <label> "x0 z0 x1 z1" ... : fresh world, take a GPU slot, forceload the block boxes, save, stop.
# World kept as worlds/<label>. Terrain cache kept per jar hash (terrain-diffusion-cache).
set -u
SV=$(cd "$(dirname "$0")" && pwd); cd "$SV"
JAR=$1; LABEL=$2; shift 2
rm -f mods/terrain-diffusion-mc-*.jar mods/td-under-test-*.jar; cp "$JAR" mods/td-under-test-$(basename "$JAR")
rm -rf world logs; : > cmds.txt
got=""
while [ -z "$got" ]; do
  for i in 0 1; do exec 8>/tmp/td-wonders-slots/slot$i; if flock -n 8; then got=$i; break; fi; done
  [ -n "$got" ] || sleep 15
done
echo "slot $got $(date +%T)"
tail -n +1 -f cmds.txt | java -Xms4G -Xmx10G -jar fabric-server-launch.jar nogui > server.log 2>&1 &
for i in $(seq 1 900); do grep -q 'Done (' server.log && break; grep -q 'Exception in server tick loop\|Failed to start' server.log && break; sleep 1; done
grep -o 'Done ([0-9.]*s)' server.log || { tail -40 server.log; exit 1; }
PID=$(pgrep -f 'fabric-server-launch[.]jar nogui' | while read p; do [ "$(readlink /proc/$p/cwd)" = "$SV" ] && echo $p; done | head -1)
echo "pid $PID"
cpu() { awk '{print $14+$15}' /proc/$PID/stat; }
HZ=$(getconf CLK_TCK)
wait_idle() {
  local prev=$(cpu) last_busy=$(date +%s.%N)
  while :; do
    sleep 0.25
    local now=$(cpu) ts=$(date +%s.%N)
    if (( $(echo "($now-$prev)/$HZ/0.25 > 0.30" | bc -l) )); then last_busy=$ts; fi
    prev=$now
    if (( $(echo "$ts - $last_busy > 20" | bc -l) )); then return; fi
  done
}
echo "save-off" >> cmds.txt
sleep 10
for a in "$@"; do
  echo "forceload add $a" >> cmds.txt
  echo "area $a $(date +%T)"
done
wait_idle
echo "save-all flush" >> cmds.txt; sleep 15
echo "stop" >> cmds.txt
for i in $(seq 1 180); do kill -0 $PID 2>/dev/null || break; sleep 1; done
pkill -f 'tail -n [+]1 -f cmds.txt' || true
mkdir -p worlds; rm -rf worlds/$LABEL; mv world worlds/$LABEL; cp server.log worlds/$LABEL/
grep -cE "ERROR" worlds/$LABEL/server.log; echo "done $(date +%T)"
