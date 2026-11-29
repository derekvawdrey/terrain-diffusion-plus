#!/usr/bin/env bash
# snap.sh <name> : copy the worktree's compiled 1.21.1 common classes + resources into snap/<name>
H=$(cd "$(dirname "$0")" && pwd); WT=/home/derek/IdeaProjects/td-mountain-variety/versions/1.21.1
rm -rf $H/snap/$1; mkdir -p $H/snap/$1
cp -r $WT/common/build/classes/java/main $H/snap/$1/classes
cp -r $WT/common/build/resources/main $H/snap/$1/res
rm -rf $H/snap/$1/classes/com/github/xandergos/terraindiffusionmc/world/WorldScaleManager.class
echo "snap $1: $(cd /home/derek/IdeaProjects/td-mountain-variety && git rev-parse --short HEAD) $(cd /home/derek/IdeaProjects/td-mountain-variety && git status --short | wc -l) dirty"
