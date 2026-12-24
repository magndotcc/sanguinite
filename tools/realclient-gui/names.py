"""names.py REGISTRIES_REPORT OUT : the numbers of entities, items and sounds as names, for proxy.mjs (NAMES=OUT) and scenes.py.
The report is vanilla's generated/reports/registries.json; put OUT at DIR/names.json."""
import json, sys

report, out = json.load(open(sys.argv[1])), {}
for kind in ("entity_type", "item", "sound_event", "villager_profession", "villager_type", "mob_effect", "map_decoration_type", "particle_type"):
    entries = report[f"minecraft:{kind}"]["entries"]
    out[kind] = [k.split(":", 1)[1] for k, v in sorted(entries.items(), key=lambda e: e[1]["protocol_id"])]
json.dump(out, open(sys.argv[2], "w"))
