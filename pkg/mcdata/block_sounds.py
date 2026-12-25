#!/usr/bin/env python3
# Writes fixtures/mcdata/block_sounds.tsv for sound_sets_tests.blood from vanilla's own data pack (block_sound_set):
# name, volume, pitch, then the sounds for breaking, stepping, placing, hitting and falling ("-" for none).
import glob, json, os, sys
source = sys.argv[1] if len(sys.argv) > 1 else "/tmp/mc-ref-26/generated/data/minecraft/block_sound_set"
out = os.path.expanduser("~/.cache/bmc-ref/fixtures/mcdata/block_sounds.tsv")
rows = []
for path in sorted(glob.glob(source + "/*.json")):
    with open(path) as f: j = json.load(f)
    sounds = [j.get(k + "_sound", "-") for k in ("break", "step", "place", "hit", "fall")]
    sounds = [s["sound_id"] if isinstance(s, dict) else s for s in sounds]  # one of fire's is written out in place
    rows.append("\t".join(["minecraft:" + os.path.basename(path)[:-5], str(j.get("volume", 1.0)), str(j.get("pitch", 1.0))] + sounds))
assert len(rows) > 100
with open(out, "w") as f: f.write("\n".join(rows) + "\n")
print(len(rows), "sound sets")
