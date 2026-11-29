# mountain-variety: WP0-WP3 of the varied-mountains design (Terrain Diffusion repo)

Worktree `~/IdeaProjects/td-mountain-variety` (a worktree of `~/IdeaProjects/terrain-diffusion-plus`), branch
`agent/mountain-variety` (from natural-wonders-api a3fb9ef). Work only there. Never touch the main checkout.

User: "For height, there is not enough variance of biomes. On a mountain I want beauty, not everything is dead."
then "I would honestly just like more varied biomes in the large mountain areas." Earlier the same day: snow on
every peak was a bug (fixed in a3fb9ef: no vanilla altitude cooling); "some should be cold, some shouldn't."

## Read first
- The design (Fable designer, measured and simulated):
  `/tmp/claude-1000/-home-derek-IdeaProjects-terrain-diffusion-plus/a3cdd135-64d4-4707-b9fe-27fdc467314d/scratchpad/agents/mountain-design/DESIGN.md`
  and its work folder (`work/sim2.py` holds the exact simulated rules `lever_live` / `lever_frozen`, `bands.py`,
  `variety.json`, the four measured tiles).
- Background notes (read-only, from earlier sessions): `/home/derek/.claude/projects/-home-derek-IdeaProjects-terrain-diffusion-plus/memory/`
  `warm-mountain-belts.md`, `biome-catalog-region-design.md`, `hydrology-benchmark-workflow.md`,
  `mc-server-benchmark-harness.md`, `biome-cohesion-and-lake-seams.md`, `optional-mod-integration.md`.

## Do, in order (each verified and committed before the next)
WP0, WP1, WP2, WP3 exactly as section 6 of the design says, with its verification targets. Coordinator decisions:
- WP3 orographic rain: implement behind `climate.orographic.enabled`, default **true** if the four-probe numbers
  meet the design's targets and a Fable reviewer passes the explorer maps / renders; otherwise default false and say why.
- Snow caps on warm ranges above 5400 m: **no** for now (the user complained about snow everywhere).
- Stop after WP3 (WP4 is a decision point with the user). No new biomes, no companion-mod work.
- Terrain, rivers and lakes must not move: elevation and water checksums of probe tiles identical before/after
  every package. Lowland probes bit-identical where the design says so.

## Rules
- Keep all three version trees (1.20.1, 1.21.1, 1.21.11) in step where the design touches shared resources; the
  live server is 1.21.1 Fabric. Build: in `versions/1.21.1`, `../../gradlew :buildCuda` (CUDA jar). Run unit tests.
- GPU: the user games on this machine and other agents run dev servers. Before any GPU run (benchmark probes, test
  servers, explorer tiles) take a slot: `flock /tmp/td-wonders-slots/slot0` or `slot1` (whichever is free; hold it
  only while running). Never touch the live server at `~/minecraft-servers/terrain-diffusion` (no requests to its
  explorer either; use your own test server or the benchmark harness).
- Independent review uses Fable: spawn the reviewer with the Agent tool, `model: "fable"`, given before/after maps,
  renders and the numbers, asked for SHIP / ALMOST / REWORK + the most visible problem + a fix, "do not modify files".
- Commit on your branch: `git -c user.name="Derek Vawdrey" -c user.email="derek.vawdrey@gmail.com" commit`,
  message ending `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`. Never push or merge. WIP-commit before
  stopping for any reason.

## Final report (your last message, under ~400 words)
Per WP: what changed, the measured table (biomes >= 1 %, effective biomes, rock/dead %, plain snow %) per probe
before/after, checksums, Fable verdict, commit hash, and the orographic default you chose and why.
