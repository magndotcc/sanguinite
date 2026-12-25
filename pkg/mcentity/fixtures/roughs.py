#!/usr/bin/env python3
"""Writes scenarios/roughs.txt: drawn scenes of wilds.py on uneven ground, with many more kinds of blocks and more animals; in
half of them what is worn wears out. `roughs.py SEED COUNT FILE` writes COUNT others to FILE, to look for more faults."""
import random, sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
g = {"__file__": str(HERE / "wilds.py"), "__name__": "wilds"}
args, sys.argv = sys.argv[1:], ["wilds.py"]
exec((HERE / "wilds.py").read_text().split("\nfor k, (theme, name)")[0], g)
# Big dripleaves, turtle eggs and sculk answer whoever steps on them, which is mcblock's part: they are not here.
MORE = """campfire[lit=true] soul_campfire[lit=true] magma_block slime_block honey_block hay_block pointed_dripstone[vertical_direction=up] bee_nest cactus fire lava water powder_snow wither_rose
oak_stairs[facing=east,half=bottom] oak_stairs[facing=north,half=bottom] stone_stairs[facing=south,half=top] oak_slab[type=bottom] oak_slab[type=top] oak_trapdoor[half=bottom,open=false]
oak_trapdoor[half=top,open=true,facing=north] oak_fence_gate[facing=north,open=false] oak_fence_gate[facing=north,open=true] white_carpet snow[layers=1] snow[layers=4] snow[layers=7] soul_sand mud dirt_path
farmland[moisture=0] glass_pane chest anvil cauldron composter lantern scaffolding oak_door[half=lower,open=false,facing=north] oak_door[half=lower,open=true,facing=east] nether_brick_fence azalea moss_carpet
ice blue_ice packed_ice cobweb rail oak_sign torch lily_pad kelp seagrass bubble_coral end_rod flower_pot""".split()


class Rough(g["Scene"]):
    def __init__(self, r, name, seed, theme):
        super().__init__(r, name, seed, theme)
        k = next(i for i, l in enumerate(self.out) if l.startswith("world "))
        more = []
        for _ in range(r.randint(4, 14)):
            x, z = self.spot()
            y = r.choice([61, 61, 61, 61, 62, 63])
            more.append(f"fill {x} {y} {z} {x + r.choice([0, 0, 1, 3])} {y} {z + r.choice([0, 0, 1, 3])} {r.choice(MORE)}")
        # Hills and ditches.
        for _ in range(r.randint(0, 4)):
            x, z = self.spot()
            h, a, b = r.choice([-2, -1, 1, 1, 2, 3]), r.randint(1, 6), r.randint(1, 6)
            more.append(f"fill {x} {61 + h} {z} {x + a} 60 {z + b} air" if h < 0 else f"fill {x} 61 {z} {x + a} {60 + h} {z + b} dirt")
        self.out[k:k] = more
        for _ in range(r.randint(0, 6)): self.mob()


seed, count = (int(args[0]), int(args[1])) if args else (700, 14)
r, out = random.Random(seed), ["# Drawn scenes on uneven ground, written by roughs.py."]
for n in range(count):
    g["SAVES"] = n % 3 == 1
    scene = Rough(r, f"{'wildlook' if args else 'roughs'}{n + 1}", seed * 1000 + n * 7, ["homes", "wilds", "homes", "waters"][n % 4]).run()
    if n % 2: scene = [l.replace(" fresh=1", "") if l.startswith("world drawn") else l for l in scene]
    out += scene
(Path(args[2]) if args else HERE / "scenarios/roughs.txt").write_text("\n".join(out) + "\n")
print(sum(int(l.split()[1]) for l in out if l.startswith("run ")), "ticks")
