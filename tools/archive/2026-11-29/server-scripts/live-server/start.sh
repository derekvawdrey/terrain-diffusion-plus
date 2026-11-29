#!/usr/bin/env bash
# Starts the server in the background (log: logs/latest.log, console output: server.out). Send commands with ./cmd.sh.
cd "$(dirname "$0")"
if pgrep -af java | grep -q "$(pwd)/fabric-server-launch.jar"; then echo "already running"; exit 0; fi
setsid nohup java -Xms6G -Xmx10G -jar "$(pwd)/fabric-server-launch.jar" nogui < /dev/null > server.out 2>&1 &
echo "started (pid $!); join at localhost:25565 once logs/latest.log says Done"
