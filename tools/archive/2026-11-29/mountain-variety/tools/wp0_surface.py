"""WP0: windswept_hills gets vanilla's grassy surface (stone only on steep columns and high surface noise)."""
import json, sys, copy
STONE = {"type": "minecraft:block", "result_state": {"Name": "minecraft:stone"}}
HILLS = {"type": "minecraft:condition",
         "if_true": {"type": "minecraft:biome", "biome_is": ["minecraft:windswept_hills"]},
         "then_run": {"type": "minecraft:sequence", "sequence": [
             {"type": "minecraft:condition", "if_true": {"type": "minecraft:steep"}, "then_run": STONE},
             {"type": "minecraft:condition",
              "if_true": {"type": "minecraft:noise_threshold", "noise": "minecraft:surface",
                          "min_threshold": 1.0 / 8.25, "max_threshold": 1.7976931348623157e308},
              "then_run": STONE}]}}
for path in sys.argv[1:]:
    d = json.load(open(path))
    seqs = [e['then_run']['sequence'] for e in d['surface_rule']['sequence']
            if e.get('type') == 'minecraft:condition' and e['if_true'].get('type') == 'minecraft:stone_depth'
            and e['then_run'].get('type') == 'minecraft:sequence']
    assert len(seqs) == 2, len(seqs)
    changed = 0
    for seq in seqs:
        for i, r in enumerate(seq):
            b = r.get('if_true', {})
            if b.get('type') == 'minecraft:biome' and 'minecraft:windswept_hills' in b['biome_is'] and r['then_run'] == STONE:
                rest = [k for k in b['biome_is'] if k != 'minecraft:windswept_hills']
                if rest:
                    b['biome_is'] = rest
                    seq.insert(i + 1, copy.deepcopy(HILLS))
                else:
                    seq[i] = copy.deepcopy(HILLS)
                changed += 1
                break
    assert changed == 2, changed
    with open(path, 'w') as f:
        json.dump(d, f, indent=2); f.write('\n')
    print(path, 'patched')
