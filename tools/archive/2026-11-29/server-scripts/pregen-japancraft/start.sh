#!/usr/bin/env bash
cd "$(dirname "$0")"
exec > server.out 2>&1
tail -n +1 -f cmds.txt | java -Xms8G -Xmx14G -jar fabric-server-launch.jar nogui
