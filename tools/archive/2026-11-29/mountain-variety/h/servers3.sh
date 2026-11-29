#!/usr/bin/env bash
cd ~/.cache/td-work/mv-server
for j in "$@"; do
./run.sh ~/.cache/td-work/mv-jars/$j.jar srv-$j "3712 10624 3967 10879" "2688 11136 2943 11391" "23680 16384 23935 16639"
done
