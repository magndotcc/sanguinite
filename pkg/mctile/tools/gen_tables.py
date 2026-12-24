#!/usr/bin/env python3
"""Writes tables.blood: vanilla's game events, which are code and no data pack changes.

Usage: tools/gen_tables.py EVENTS > tables.blood
EVENTS is what tools/Events.java writes.
"""
import sys

events = open(sys.argv[1]).read().splitlines()
out = ["// Made by tools/gen_tables.py from vanilla 26.4.1's game events. Do not edit.", "namespace mctile", ""]
out += ["/// Every game event, by its registry id: its name, and the frequency sculk hears it at (0 for not at all).", f"const GAME_EVENTS: [(str, i32); {len(events)}] = ["]
for line in events:
    name, frequency, _ = line.split()
    out.append(f'    ("{name}", {frequency}),')
out += ["]"]
print("\n".join(out))
