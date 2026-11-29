#!/usr/bin/env bash
# Runs one server command over RCON, e.g. ./cmd.sh list   or   ./cmd.sh chunky progress
cd "$(dirname "$0")"
PW=$(grep '^rcon.password=' server.properties | cut -d= -f2)
PORT=$(grep '^rcon.port=' server.properties | cut -d= -f2)
python3 rcon.py --port "$PORT" --password "$PW" "$*"
