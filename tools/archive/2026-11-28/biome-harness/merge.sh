#!/usr/bin/env bash
r=/home/derek/IdeaProjects/td-catalog-mountains/versions/1.21.1/common/src/main/resources/
python3 -c "
import json
json.dump(json.load(open('$r/biome_catalog.json'))+json.load(open('$r/biome_catalog_BoP.json')),open('$1','w'),indent=2)"
