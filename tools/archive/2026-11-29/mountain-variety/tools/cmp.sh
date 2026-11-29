# cmp.sh tagA tagB : elevation / water / biome checksum comparison of two probe logs
H=/tmp/claude-1000/-home-derek-IdeaProjects-terrain-diffusion-plus/a3cdd135-64d4-4707-b9fe-27fdc467314d/scratchpad/agents/mountain-variety/h/out
paste <(grep PROBE $H/$1/log.txt | awk '{print $2,$3,$8,$9,$10}') <(grep PROBE $H/$2/log.txt | awk '{print $8,$9,$10}') | awk '{printf "%7s %6s elev %s water %s biome %s\n",$1,$2,($3==$6)?"same":"DIFF",($4==$7)?"same":"DIFF",($5==$8)?"same":"changed"}'
