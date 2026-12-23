#!/usr/bin/env python3
"""Writes tables.blood: the songs and trial spawner configurations of vanilla's data pack.

Usage: tools/gen_tables.py /tmp/mc-ref-26/generated/data/minecraft EVENTS > tables.blood
EVENTS is what tools/Events.java writes.
"""
import json
import pathlib
import sys

root = pathlib.Path(sys.argv[1])
out = ["// Made by tools/gen_tables.py from vanilla 26.4.1's data pack. Do not edit.", "namespace mctile", ""]
songs = sorted((root / "jukebox_song").glob("*.json"))
out += ["/// Every song by name: how many ticks it lasts and its comparator signal.", f"const SONGS: [(str, i32, i32); {len(songs)}] = ["]
for f in songs:
    song = json.loads(f.read_text())
    ticks = song["length_in_seconds"] * 20
    assert ticks == int(ticks)
    out.append(f'    ("minecraft:{f.stem}", {int(ticks)}, {song["comparator_output"]}),')
out += ["]", ""]


def snbt(v):
    if isinstance(v, dict):
        return "{" + ",".join(f'"{k}":{snbt(x)}' for k, x in v.items()) + "}"
    if isinstance(v, list):
        return "[" + ",".join(map(snbt, v)) + "]"
    if isinstance(v, bool):
        return "1b" if v else "0b"
    if isinstance(v, float):
        return f"{v}f"
    return json.dumps(v)


base = root / "trial_spawner"
configs = sorted(base.rglob("*.json"))
out += ["/// Every trial spawner configuration by name, as SNBT.", f"const TRIAL_CONFIGS: [(str, str); {len(configs)}] = ["]
for f in configs:
    name = "minecraft:" + str(f.relative_to(base))[:-5]
    out.append(f'    ("{name}", r#"{snbt(json.loads(f.read_text()))}"#),')
events = open(sys.argv[2]).read().splitlines()
out += ["]", "", "/// Every game event, by its registry id: its name, and the frequency sculk hears it at (0 for not at all).", f"const GAME_EVENTS: [(str, i32); {len(events)}] = ["]
for line in events:
    name, frequency, _ = line.split()
    out.append(f'    ("{name}", {frequency}),')
out += ["]"]
print("\n".join(out))
