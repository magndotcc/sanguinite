#!/usr/bin/env python3
"""Writes scenes with every form of the commands that the random scenes of gen_scenes.py seldom or never come to, for
CommandOps.java: gen_forms.py OUT_DIR. The same scenes come out each time.

Every form is run by the server, once as it should be and once with something wrong, and what it changed is asked for."""
import itertools, os, sys

out = sys.argv[1]
START = ["player Alice 0 1.5 0 2.5 30 10 0 4", "player Bob 0 -3.5 0 2.5 -90 0 0 2", "player Carol 1 0.5 3 0.5 0 0 0 0",
         "entity minecraft:pig 0 4.5 0 4.5 {Tags:[\"a\",\"b\"]}", "entity minecraft:marker 0 0.5 0 0.5 {data:{x:1b,y:\"Alice\",b:[1,2,3],m:{k:1},n:7}}", "entity minecraft:cow 1 0.5 0 0.5 {}",
         "block 0 0 0 5 minecraft:stone", "block 0 1 0 5 minecraft:barrel", "block 0 2 0 5 minecraft:oak_log[axis=x]", "block 0 3 0 5 minecraft:barrel"]
MARKER = "@e[type=marker,limit=1]"
PIG = "@e[type=pig,limit=1]"
scenes = {}

def scene(name, commands, extra=()):
    at = len(scenes)
    scenes[f"{name}{at}"] = [f"scene {name}{at} {7000 + at}", *extra, *START, *[c[1:] if c.startswith("!") else f"as server - {c}" for c in commands]]

# data modify TARGET PATH OPERATION SOURCE
FILL = ["data merge storage a:s {n:4,s:\"abcdef\",l:[1,2,3],c:{x:1,y:{z:2}},b:5b}", "data merge storage a:t {l:[4,5],s:\"q\",c:{w:9}}",
        "data merge block 1 0 5 {CustomName:\"Box name\",Items:[{Slot:0b,id:\"minecraft:stone\",count:3},{Slot:5b,id:\"minecraft:stick\",count:9}]}",
        "data merge block 3 0 5 {CustomName:\"Other\",Items:[{Slot:1b,id:\"minecraft:dirt\",count:2}]}", "execute store result score Alice x run data get storage a:s n"]
# What is changed: how it is named, a list in it, a compound in it, a single value in it.
TARGETS = {"block": ("block 1 0 5", "Items", "Items[0]", "CustomName"), "entity": (f"entity {MARKER}", "data.b", "data.m", "data.y"), "storage": ("storage a:s", "l", "c", "s")}
FROM = {"block": [("block 3 0 5", ["Items", "Items[0]", "CustomName", "Items[].Slot", "nope"])], "entity": [(f"entity {MARKER}", ["data", "data.b", "data.y", "data.n", "nope"]), (f"entity {PIG}", ["Tags", "Tags[0]"]), ("entity @e[type=ghast,limit=1]", ["Tags"])],
        "storage": [("storage a:t", ["l", "l[0]", "s", "c", "nope"])]}
PROVIDERS = {"integer": ["5", "{type:\"add\",inputs:[3,4]}", "{type:\"storage\",storage:\"a:s\",path:\"n\"}", "a:nothere"], "float": ["2.5", "{type:\"mul\",inputs:[0.5,3]}", "{type:\"from_int\",input:7}", "a:nothere"]}
PLACES = {"block": ["block 1 0 5", "block 0 0 5", "block 300 0 0"], "default": ["default"], "entity": [f"entity {PIG}", "entity Alice", "entity @e[type=ghast,limit=1]"]}

def sources():
    """Every kind of source, with a few of each: (kind, texts)."""
    for kind, all_ in FROM.items():
        yield f"from {kind}", [f"from {w}" for w, _ in all_]
        yield f"from {kind} path", [f"from {w} {p}" for w, ps in all_ for p in ps]
        yield f"string {kind}", [f"string {w}" for w, _ in all_]
        yield f"string {kind} path", [f"string {w} {p}" for w, ps in all_ for p in ps]
        yield f"string {kind} start", [f"string {w} {ps[k]} {n}" for w, ps in all_ for k in (min(2, len(ps) - 1),) for n in (0, 1, -2, 90)]
        yield f"string {kind} end", [f"string {w} {ps[k]} {a} {b}" for w, ps in all_ for k in (min(2, len(ps) - 1),) for a, b in ((0, 1), (1, -1), (-3, -1), (3, 1), (0, 90))]
    for place, wheres in PLACES.items():
        for number, all_ in PROVIDERS.items(): yield f"compute {place} {number}", [f"compute {w} {number} {p}" for w in wheres[:1] for p in all_] + [f"compute {w} {number} {all_[1]}" for w in wheres[1:]]

for target, (who, a_list, a_map, single) in TARGETS.items():
    for op in ["append", "prepend", "insert 0", "insert 1", "insert -1", "insert 99", "merge", "set"]:
        commands = []
        for kind, texts in sources():
            for t in texts:
                paths = {"merge": [a_map, a_list], "set": [single, "fresh" if target != "entity" else "data.fresh"]}.get(op, [a_list, single])
                commands += [f"data modify {who} {p} {op} {t}" for p in paths] + [f"data get {who} {a_list}", f"data get {who} {a_map}"]
        # Fresh data now and then, for a target that was made a mess of refuses everything.
        for k in range(0, len(commands), 40): scene(f"data_{target}", FILL + [f"data modify entity {MARKER} data set value {{x:1b,y:\"Alice\",b:[1,2,3],m:{{k:1}},n:7}}"] + commands[k:k + 40])

# execute store WHAT WHERE PATH TYPE SCALE
stores = []
for what, (kind, (who, *_)) in itertools.product(["result", "success"], TARGETS.items()):
    path = {"block": "CustomName", "entity": "data.stored", "storage": "stored"}[kind]
    for number, (scale, run) in itertools.product(["byte", "short", "int", "long", "float", "double"], [("1", "data get storage a:s n"), ("0.5", "data get storage a:s n"), ("-300", "data get storage a:s n"), ("1", "data get storage a:s nope"), ("1e30", "data get storage a:s n")]):
        stores += [f"execute store {what} {kind} {who.split(' ', 1)[1]} {path} {number} {scale} run {run}", f"data get {who} {path}"]
    stores += [f"execute store {what} {kind} {'9 9 9' if kind == 'block' else '@e[type=ghast,limit=1]' if kind == 'entity' else 'a:new'} x long 2 run seed"]
for k in range(0, len(stores), 60): scene("store", FILL + stores[k:k + 60])
scene("condition", FILL + ["scoreboard objectives add x dummy", "scoreboard objectives add y dummy", "scoreboard players set Alice x 5", "scoreboard players set Bob x 3", "scoreboard players set Alice y 5"]
      + [f"execute {w} data {t} {p}{r}" for w in ["if", "unless"] for t, p in [("storage a:s", "n"), ("storage a:s", "nope"), ("storage a:s", "l[]"), ("block 1 0 5", "Items"), ("block 0 0 5", "Items"), (f"entity {MARKER}", "data.b[1]"), (f"entity {MARKER}", "nope")] for r in ["", " run say yes"]]
      + [f"execute {w} score {a} x {op} {b} {o}{r}" for w in ["if", "unless"] for op in ["=", ">=", "<=", "<", ">"] for a, b, o in [("Alice", "Bob", "x"), ("Alice", "Alice", "y"), ("Bob", "Alice", "x"), ("Alice", "Carol", "x"), ("Alice", "Bob", "nope")] for r in [" run say yes"]]
      + [f"execute unless score Alice x {op} Bob x" for op in ["=", ">=", "<=", "<", ">"]])

# clone: every way from, to and how; the blocks stand by themselves.
def boxes(): return ["setblock 0 1 0 minecraft:stone", "setblock 1 1 0 minecraft:barrel", "setblock 0 1 1 minecraft:oak_log[axis=x]", "setblock 1 2 1 minecraft:gold_block"]
MODES = ["", "replace", "masked", "filtered stone", "filtered #minecraft:logs", "filtered barrel", "filtered diamond_block"]
HOWS = ["", "force", "move", "normal"]
for from_, to, strict in itertools.product(["", "from overworld", "from the_nether"], ["", "to overworld", "to the_nether"], ["", "strict"]):
    source = "minecraft:the_nether" if "nether" in from_ else "minecraft:overworld"
    commands = []
    for m, h in itertools.product(MODES, HOWS):
        if h and not m: continue
        for where in ["4 1 0", "1 1 0"]:
            commands += [f"execute in {source} run {c}" for c in ["fill 0 1 0 7 3 3 air", *boxes()]]
            commands.append(" ".join(f"clone {from_} 0 1 0 1 2 1 {to} {where} {strict} {m} {h}".split()))
    for k in range(0, len(commands), 6 * 15): scene("clone", commands[k:k + 6 * 15])

# A barrel with things in it goes along.
FULL = ["item replace block 1 0 5 container.3 with stick 4", "data merge block 1 0 5 {CustomName:\"Box\"}"]
for to in ["", "to overworld", "to the_nether"]:
    for strict, m, h in itertools.product(["", "strict"], ["replace", "masked", "filtered barrel", "filtered stone"], ["", "force", "move", "normal"]):
        scene("clonebox", FULL + [" ".join(f"clone 0 0 5 2 0 5 {to} 0 4 5 {strict} {m} {h}".split()), "data get block 1 4 5", "execute in the_nether run data get block 1 4 5", "data get block 1 0 5"], ["set gear true"])

# gamerule: asked for, set, asked again, set to the same and to what it cannot be.
BOOLS = """advance_time advance_weather allow_entering_nether_using_portals block_drops block_explosion_drop_decay command_block_output command_blocks_work drowning_damage elytra_movement_check ender_pearls_vanish_on_death entity_drops
 fall_damage fire_damage forgive_dead_players freeze_damage global_sound_events immediate_respawn keep_inventory lava_source_conversion limited_crafting locator_bar log_admin_commands mob_drops mob_explosion_drop_decay mob_griefing natural_health_regeneration
 player_movement_check projectiles_can_break_blocks pvp raids reduced_debug_info show_advancement_messages show_death_messages spawn_mobs spawn_monsters spawn_patrols spawn_phantoms spawn_wandering_traders spawn_wardens spawner_blocks_work
 spectators_generate_chunks spread_vines tnt_explodes tnt_explosion_drop_decay universal_anger water_source_conversion""".split()
NUMBERS = """fire_spread_radius_around_player max_block_modifications max_command_forks max_command_sequence_length max_entity_cramming max_snow_accumulation_height players_nether_portal_creative_delay players_nether_portal_default_delay
 players_sleeping_percentage random_tick_speed respawn_radius""".split()
for k in range(0, len(BOOLS), 8): scene("gamerule", [f"gamerule {c}" for b in BOOLS[k:k + 8] for c in [b, f"{b} false", b, f"{b} false", f"{b} true", f"minecraft:{b}", f"{b} 1"]])
scene("gamerule", [f"gamerule {c}" for b in NUMBERS for c in [b, f"{b} 7", b, f"{b} 0", f"{b} -1", b, f"{b} 9", f"{b} true", f"{b} 2147483648", f"{b} 100000"]])
scene("gamerule", ["gamerule send_command_feedback", "gamerule send_command_feedback true", "gamerule send_command_feedback false", "gamerule send_command_feedback"])

scene("bossbar", ["bossbar add a:b \"Bar\""] + [c for v in ["blue", "green", "pink", "purple", "red", "white", "yellow", "black"] for c in [f"bossbar set a:b color {v}", f"bossbar set a:b color {v}"]]
      + [c for v in ["progress", "notched_6", "notched_10", "notched_12", "notched_20", "notched_7"] for c in [f"bossbar set a:b style {v}", f"bossbar set a:b style {v}"]] + ["bossbar set a:none color red", "bossbar set a:none style notched_10", "bossbar list"])
facing = ["facing 0 0 0", "facing 9 5 9", "facing ~ ~5 ~", f"facing entity {PIG}", f"facing entity {PIG} eyes", f"facing entity {PIG} feet", "facing entity @e[type=ghast,limit=1]", "facing entity @s eyes", "30 40", "~5 ~-5", "400 100"]
scene("teleport", [f"{c} {who} {at} {f}" for c in ["teleport", "tp"] for who in ["Alice", "@a", MARKER, PIG, "Nobody"] for at in ["2 0 2", "~1 ~ ~1"] for f in facing] + ["execute as Alice at @s run tp ^ ^ ^2", "execute in the_nether run tp Alice 1 5 1 facing 0 0 0", "tp Bob 40000000 0 0 1 1"])
MODS = ["", " {function:\"set_count\",count:7}", " [{function:\"set_count\",count:2},{function:\"set_name\",name:\"N\"}]", " a:nothere"]
scene("item", ["item replace block 1 0 5 container.0 with stone 5", "item replace block 1 0 5 container.1 with diamond_sword[damage=4]", "item replace block 1 0 5 container.2 with stick 64"]
      + [f"item replace block 3 0 5 container.{a} from block 1 0 5 container.{b}{m}" for a, b in [("0", "0"), ("1", "1"), ("2", "2"), ("*", "0"), ("3", "9"), ("40", "0"), ("0", "40")] for m in MODS]
      + ["item replace block 0 0 5 container.0 from block 1 0 5 container.0", "item replace block 3 0 5 container.0 from block 0 0 5 container.0", "data get block 3 0 5 Items"], ["set gear true"] + [f"problem minecraft:item_modifier {m.strip()}" for m in MODS if m.strip()[:1] in ("{", "[")])
scene("mine", ["item replace entity Alice weapon.mainhand with diamond_pickaxe", "item replace entity Alice weapon.offhand with shears"]
      + [c for t in ["", "mainhand", "offhand", "stick", "diamond_pickaxe[enchantments={silk_touch:1}]"] for at in ["0 0 5", "2 0 5", "1 0 5", "0 9 0"] for w in ["Alice", "@a", PIG]
         for c in [f"execute as Alice run loot replace entity {w} container.0 3 mine {at} {t}".strip(), f"execute as Alice run loot replace entity {w} weapon.offhand mine {at} {t}".strip()]], ["set gear true"])
scene("swing", [" ".join(f"swing {w} {h} {a} {d}".split()) for w in ["Alice", "@a", PIG, MARKER, "Nobody"] for h in ["", "mainhand", "offhand"] for a in ["", "whack", "stab", "none", "nope"] for d in ["", "0", "1", "20", "-1"] if (h or not a) and (a or not d)])

# For the running server (LIVE=1, tools/bot/replay, see gen_scenes.py): what a form changed is asked for at the end.
if os.environ.get("LIVE") == "1":
    ASK = ["gamerule send_command_feedback true", "data get storage a:s", "data get storage a:new", "bossbar list", "scoreboard players list", "data get block 1 0 5", "data get block 3 0 5"] + [
           f"execute as @a run data get entity @s {x}" for x in ["Pos", "Rotation", "Dimension", "Inventory", "equipment"]] + ["execute as @e[type=!player] run data get entity @s"]
    for name in scenes: scenes[name] = [l for l in scenes[name] if not l.startswith(("problem ", "set "))] + [f"as rcon - {c}" for c in ASK]

os.makedirs(out, exist_ok=True)
# Loot written out in commands: what vanilla has to say against it.
INLINE = [] if os.environ.get("LIVE") == "1" else [f"problem minecraft:context_{'int' if k == 'integer' else 'float'}_provider {p}" for k, ps in PROVIDERS.items() for p in ps if p[0] == "{"]
files = {}
for name, lines in scenes.items(): files.setdefault(name.rstrip("0123456789"), []).extend(lines if files.get(name.rstrip("0123456789")) or not name.startswith("data") else lines[:1] + INLINE + lines[1:])
for name, lines in files.items(): open(f"{out}/{name}.txt", "w").write("\n".join(lines) + "\n")
print({n: sum(l.startswith("as ") for l in ls) for n, ls in files.items()})
