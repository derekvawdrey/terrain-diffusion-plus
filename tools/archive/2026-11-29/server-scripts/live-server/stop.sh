#!/usr/bin/env bash
# Saves and stops the server cleanly.
cd "$(dirname "$0")"
./cmd.sh stop
for i in $(seq 1 120); do pgrep -af java | grep -q "$(pwd)/fabric-server-launch.jar" || { echo stopped; exit 0; }; sleep 1; done
echo "still running after 2 minutes"
