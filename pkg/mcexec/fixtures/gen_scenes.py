#!/usr/bin/env python3
"""Writes scenes of random commands for CommandOps.java: gen_scenes.py OUT_DIR [SEED]. The same seed gives the same scenes.

Each group has templates; a word in <angle brackets> is made anew each time. Most commands make sense, some have limits
crossed, targets that are not there, or a sender without the right level."""
import random, re, sys, os

out, seed = sys.argv[1], int(sys.argv[2]) if len(sys.argv) > 2 else 1
r = random.Random(seed)
pick = r.choice

NAMES = ["Alice", "Bob", "Carol", "Dave"]
OBJ = ["x", "y", "kills", "a.b"]
TEAMS = ["red", "blue", "t3"]
BARS = ["a:b", "c", "minecraft:d"]
STORES = ["a:s", "b", "a:t"]
FUNCS = ["a:one", "a:two", "a:macro", "a:ret", "a:fail", "a:deep", "a:cond", "a:fork", "#a:all", "#a:none", "a:nothere"]
PATHS = ["a", "b", "a.b", "a.b.c", "l", "l[0]", "l[-1]", "l[]", "l[{k:1}]", "l[{k:1}].v", "{}", "a{b:1}", "\"q w\"", "s", "n", "l[5]", "ia", "ia[1]", "deep.er.path"]
VALUES = ["1", "2b", "3.5d", "-4L", "1.5f", "7s", "\"txt\"", "{b:1}", "{b:{c:2}}", "[1,2,3]", "[{k:1},{k:2,v:3}]", "[I;1,2,3]", "[B;1b,2b]", "[L;5L]", "{k:1,v:\"z\"}", "[]", "{}", "true", "'it\"s'"]
COMP = ["\"plain\"", "{text:\"red\",color:\"red\"}", "[\"a\",{text:\"b\",bold:true}]", "{selector:\"@a\"}", "{score:{name:\"Alice\",objective:\"x\"}}", "{score:{name:\"*\",objective:\"x\"}}", "{nbt:\"a\",storage:\"a:s\"}",
        "{nbt:\"l[]\",storage:\"a:s\",separator:\"; \"}", "{translate:\"a.b\",with:[\"q\",{selector:\"@s\"}]}", "{keybind:\"key.jump\"}", "{nbt:\"Tags\",entity:\"@e[type=pig,limit=1]\"}", "{nbt:\"Items\",block:\"1 0 5\"}", "\"\"",
        "{text:\"click\",click_event:{action:\"run_command\",command:\"/say hi\"},hover_event:{action:\"show_text\",value:{selector:\"@p\"}}}", "{selector:\"@e[type=pig]\",separator:{text:\"|\",color:\"blue\"}}"]
MOBS = ["minecraft:pig", "minecraft:zombie", "minecraft:armor_stand", "minecraft:marker", "minecraft:cow", "minecraft:villager"]
BLOCKS = ["stone", "dirt", "glass", "air", "oak_log[axis=x]", "oak_log", "barrel", "barrel[facing=up,open=true]", "furnace", "gold_block"]
EFFECTS = ["speed", "minecraft:strength", "poison", "instant_health", "saturation", "invisibility", "regeneration"]
RULES = ["send_command_feedback", "log_admin_commands", "minecraft:keep_inventory", "random_tick_speed", "max_command_forks", "command_block_output", "players_sleeping_percentage", "respawn_radius"]
COLORS = ["red", "dark_blue", "gold", "reset", "white"]

def n(lo, hi): return str(r.randint(lo, hi))
def f1(lo, hi): return pick([str(r.randint(int(lo), int(hi))), f"{r.uniform(lo, hi):.2f}", f"{r.uniform(lo, hi):.1f}"])
def coord(lo=-6, hi=6): return pick(["~", "~" + f1(-3, 3), f1(lo, hi), n(lo, hi)])
def vec(): return pick([lambda: " ".join(coord() for _ in range(3)), lambda: " ".join(coord() for _ in range(3)), lambda: "^" + " ^".join(pick(["", n(-3, 3), "1.5"]) for _ in range(3))])()
def bpos(): return pick([lambda: f"{n(-3, 4)} {n(0, 3)} {n(-3, 5)}", lambda: f"{n(-3, 4)} {n(0, 3)} {n(-3, 5)}", lambda: " ".join(pick(["~", "~" + n(-2, 2)]) for _ in range(3)), lambda: pick(["1 0 5", "2 0 5", "0 400 0", "300 0 0", "0 0 5"])])()
def rot(): return pick([f"{n(-200, 200)} {n(-90, 90)}", "~ ~", f"~{n(-90, 90)} ~5", "0 0", f"{f1(-180, 180)} ~"])
def rng(lo=-5, hi=20):
    a, b = sorted((r.randint(lo, hi), r.randint(lo, hi)))
    return pick([f"{a}..{b}", f"{a}..", f"..{b}", str(a)])

def option():
    return pick([
        lambda: "type=" + pick(["pig", "!pig", "zombie", "minecraft:player", "!player", "#minecraft:undead", "!#undead", "marker"]),
        lambda: "limit=" + pick(["1", "2", "3", "0"]), lambda: "sort=" + pick(["nearest", "furthest", "arbitrary", "random"]),
        lambda: "distance=" + pick(["..5", "3..", "..10.5", "2..8", "-1.."]), lambda: "tag=" + pick(["a", "!a", "b", "", "!"]), lambda: "name=" + pick(["Alice", "!Bob", "Zed", "\"Zed\"", "Pig"]),
        lambda: "scores={" + pick(OBJ) + "=" + rng() + "}", lambda: "team=" + pick(["red", "!red", "", "!", "blue"]), lambda: "gamemode=" + pick(["creative", "!creative", "survival"]), lambda: "level=" + rng(0, 9),
        lambda: "nbt={" + pick(["Tags:[\"a\"]", "Health:20f", "OnGround:1b", "Air:300s"]) + "}", lambda: "nbt=!{Tags:[\"b\"]}", lambda: f"x={n(-4, 4)},y=0,z={n(-4, 4)}", lambda: f"dx={n(-6, 6)}", lambda: f"dx={n(0, 6)},dy=3,dz={n(-6, 6)}",
        lambda: "x_rotation=" + rng(-90, 90), lambda: "y_rotation=" + pick(["-90..90", "170..-170", "..0"])])()
def selector(kinds="aeespnr"):
    k = pick(kinds)
    if r.random() < 0.45: return "@" + k
    opts, seen = [], set()
    for _ in range(r.randint(1, 3)):
        o = option(); key = o.split("=")[0]
        if key in seen: continue
        seen.add(key); opts.append(o)
    return f"@{k}[{','.join(opts)}]"
def one(kinds="aes"): return pick([lambda: "@s", lambda: "@p", lambda: pick(NAMES), lambda: "@e[type=pig,limit=1]", lambda: "@e[type=zombie,limit=1,sort=nearest]", lambda: "@n[type=!player]", lambda: "@e", lambda: "@e[type=marker,limit=1]", lambda: "Nobody", lambda: "0-0-0-0-1"])()
def ents(): return pick([selector, selector, one])()
def players(): return pick([lambda: "@a", lambda: "@s", lambda: "@p", lambda: pick(NAMES), lambda: selector("apr"), lambda: "@a[limit=2]", lambda: "Nobody", lambda: "@e[type=player]", lambda: "@r"])()
def holder(): return pick([ents, lambda: "*", lambda: "#fake", lambda: "some.one", lambda: pick(NAMES)])()
def num(): return pick([n(-20, 20), n(0, 9), n(0, 9), "2147483647", "-2147483648", "0"])
def store_target():
    return pick([lambda: f"score {holder()} {pick(OBJ)}", lambda: f"storage {pick(STORES)} {pick(PATHS)} {pick(['int', 'byte', 'short', 'long', 'float', 'double'])} {pick(['1', '0.5', '-2', '1000', '0.1'])}", lambda: f"bossbar {pick(BARS)} {pick(['value', 'max'])}",
                 lambda: f"entity {one()} {pick(['Air', 'Health', 'data.v', 'PortalCooldown'])} {pick(['short', 'float', 'int'])} {pick(['1', '2.5'])}", lambda: "block 1 0 5 Items[0].count int 1"])()
def target(): return pick([lambda: "storage " + pick(STORES), lambda: "storage a:s", lambda: "entity " + one(), lambda: "block " + pick(["1 0 5", "2 0 5", "0 0 5"])])()
def condition():
    return pick([lambda: f"entity {ents()}", lambda: f"score {holder()} {pick(OBJ)} matches {rng()}", lambda: f"score {holder()} {pick(OBJ)} {pick(['<', '<=', '=', '>=', '>'])} {holder()} {pick(OBJ)}", lambda: f"block {bpos()} {pick(BLOCKS + ['#minecraft:logs', 'barrel{Items:[]}', '#air'])}",
                 lambda: f"data {target()} {pick(PATHS)}", lambda: f"dimension {pick(['overworld', 'the_nether', 'the_end'])}", lambda: f"loaded {pick(['0 0 0', '100 0 0', '~ ~ ~', '500 0 0'])}", lambda: f"biome {pick(['0 0 0', '70 0 0', '~ ~ ~'])} {pick(['plains', 'desert', '#minecraft:is_overworld', '#is_nether'])}",
                 lambda: f"blocks {n(-2, 1)} 0 {n(4, 5)} {n(1, 3)} 1 6 {n(-2, 3)} 1 {n(3, 5)} {pick(['all', 'masked'])}", lambda: f"function {pick(FUNCS)}", lambda: f"stopwatch {pick(['a:w', 'b:w'])} {pick(['0..', '..3', '1.5..200'])}"])()
def sub():
    return pick([lambda: "as " + ents(), lambda: "as " + ents(), lambda: "at " + ents(), lambda: "at @s", lambda: "positioned " + vec(), lambda: "positioned as " + ents(), lambda: "positioned over " + pick(["world_surface", "motion_blocking", "ocean_floor"]), lambda: "rotated " + rot(), lambda: "rotated as " + ents(),
                 lambda: "facing " + vec(), lambda: f"facing entity {ents()} {pick(['eyes', 'feet'])}", lambda: "align " + pick(["xyz", "x", "zy", "xx"]), lambda: "anchored " + pick(["eyes", "feet"]), lambda: "in " + pick(["the_nether", "overworld", "the_end"]),
                 lambda: "on " + pick(["vehicle", "passengers", "owner", "target", "attacker", "controller", "leasher", "origin"]), lambda: pick(["if ", "if ", "unless "]) + condition(), lambda: "if " + condition(), lambda: f"store {pick(['result', 'success'])} {store_target()}", lambda: "summon " + pick(["pig", "marker"])])()
def leaf(): return pick([lambda: "say hi", lambda: f"scoreboard players add @s x {num()}", lambda: "tp @s " + vec(), lambda: "data get " + target(), lambda: f"scoreboard players get {one()} x", lambda: "tag @s add z", lambda: "function " + pick(FUNCS), lambda: "seed", lambda: "bogus", lambda: "return " + num(),
                 lambda: "data modify storage a:s a set value " + pick(VALUES), lambda: "setblock ~ ~ ~ stone", lambda: "tellraw @a " + pick(COMP), lambda: "random value 1..6", lambda: "kill @e[type=cow]"])()
def execute(): return "execute " + " ".join(sub() for _ in range(r.randint(1, 4))) + pick([lambda: " run " + leaf()] * 7 + [lambda: " " + pick(["if", "unless"]) + " " + condition()] * 2 + [lambda: ""])()
def source(): return pick([lambda: "value " + pick(VALUES), lambda: f"from {target()} {pick(PATHS)}", lambda: f"from {target()}", lambda: f"string {target()} {pick(PATHS)}", lambda: f"string {target()} {pick(PATHS)} {n(-3, 3)}", lambda: f"string {target()} s {n(0, 2)} {n(0, 5)}"])()
def style(): return pick(["add", "set"])
def fmt(): return pick(["", "blank", "fixed " + pick(COMP), "styled {color:\"red\",bold:true}", "styled {}"])

SOUNDS = ["a:b", "minecraft:block.anvil.land", "entity.pig.ambient"]
SOURCES = ["master", "music", "record", "weather", "block", "hostile", "neutral", "player", "ambient", "voice", "ui"]
EFFECT_IDS = ["a:b", "invert", "minecraft:creeper"]
DIALOGS = ["minecraft:server_links", "quick_actions", "custom_options", "a:none", "{type:\"minecraft:notice\",title:\"T\"}", "{type:\"minecraft:confirmation\",title:{text:\"Q\",color:\"red\"},yes:{label:\"y\"},no:{label:\"n\",width:100}}"]  # what is wrong with one written in place is told by the server's loader: mcload has the tests
DIMS = ["overworld", "the_nether", "the_end", "overworld"]
BIOMES = ["plains", "desert", "nether_wastes", "minecraft:the_void", "bogus"]
def column(): return f"{pick([n(-60, 60), n(-60, 60), '~', '~' + n(-9, 9)])} {pick([n(-60, 60), '~', '30000000' if r.random() < 0.1 else '5'])}"
def mode(): return pick(["", "", "strict "]) + pick(["", "replace", "masked", "filtered stone", "filtered #minecraft:logs", "filtered barrel", "replace force", "masked move", "filtered dirt move", "replace move", "masked normal", "masked force"])
def rgb(): return pick([str(r.randint(-16777216, 16777215)), "[1.0,0.5,0.2]", "[0.0,0.0,1.0]"])
def argb(): return pick([str(r.randint(-2147483648, 2147483647)), "[1.0,0.5,0.2,0.25]", "[0f,1f,1f,1f]"])
def state(): return pick(["dirt", "minecraft:oak_log", "{id:\"minecraft:oak_log\",properties:{axis:\"x\"}}", "{id:\"barrel\",properties:{facing:\"up\",open:\"nope\",q:\"1\"}}", "{id:\"stone\"}"])
PARTS = ["flame", "minecraft:heart", "cloud", "bogus", lambda: f"{pick(['block', 'block_marker', 'falling_dust', 'dust_pillar', 'block_crumble'])}{{block_state:{state()}}}", lambda: f"dust{{color:{rgb()},scale:{pick(['1', '0.01', '4f', '2.5', '5'])}}}", lambda: f"dust_color_transition{{from_color:{rgb()},to_color:{rgb()},scale:2}}", lambda: f"{pick(['geyser', 'geyser_plume'])}{{water_blocks:{pick(['3', '0'])}}}", lambda: f"{pick(['geyser_base', 'geyser_poof'])}{{water_blocks:3,burst_impulse_base:0.5}}",
  lambda: "dragon_breath" + pick(["", "{power:2.5}"]), lambda: pick(["effect", "instant_effect"]) + pick(["", "{color:" + rgb() + "}", "{power:0.5,color:" + rgb() + "}"]), lambda: f"{pick(['entity_effect', 'tinted_leaves', 'flash'])}{{color:{argb()}}}", "sculk_charge{roll:1.5}", "shriek{delay:300}", "shriek{delay:-1}", "item{item:diamond}", "item{item:{id:\"minecraft:egg\",count:5,components:{\"minecraft:damage\":3,\"!minecraft:rarity\":{}}}}",
  "vibration{destination:{type:\"block\",pos:[1,2,-3]},arrival_in_ticks:20}", "vibration{destination:{type:\"minecraft:block\",pos:[I;-1,64,3]},arrival_in_ticks:5}", lambda: f"trail{{target:[1.5,2.0,-3.25],color:{rgb()},duration:{pick(['5', '0'])}}}", "current_down{radius:1.5}", "bubble_column_up", "bubble_column_up{pop_chance:0.5}", "dust"]
def particle():
    x = pick(PARTS)
    return x() if callable(x) else x
ITEMS = ["stone", "dirt", "diamond_sword", "diamond_sword", "iron_axe", "bow", "book", "enchanted_book", "stick", "diamond_helmet", "elytra", "egg", "oak_log", "birch_log", "potion", "fishing_rod", "trident", "crossbow", "written_book"]
STACKS = ["{id:\"diamond_sword\",components:{damage:5}}", "{id:\"diamond_sword\",components:{enchantments:{sharpness:3}}}", "{id:\"diamond_sword\",components:{enchantments:{smite:1,looting:2},custom_name:\"Cutter\"}}", "{id:\"stone\",count:17,components:{custom_data:{a:1b,b:\"x\"}}}",
          "{id:\"stone\",count:3,components:{lore:[\"one\",{text:\"two\"}]}}", "{id:\"potion\",components:{potion_contents:{potion:\"minecraft:strong_healing\"}}}", "{id:\"enchanted_book\",components:{stored_enchantments:{mending:1}}}", "{id:\"bow\",components:{damage:100,unbreakable:{},enchantments:{infinity:1}}}",
          "{id:\"written_book\",components:{written_book_content:{title:\"Tale\",author:\"Bob\",pages:[\"p\"]}}}", "{id:\"egg\",count:16,components:{max_stack_size:99,rarity:\"epic\"}}", "{id:\"stick\",components:{enchantment_glint_override:true,custom_name:{text:\"Wand\",color:\"blue\"}}}", "{id:\"leather_boots\",components:{dyed_color:255}}"]
def stack(): return pick([lambda: pick(STACKS), lambda: "{id:\"minecraft:" + pick(ITEMS) + "\",count:" + n(1, 3) + "}", lambda: "{id:\"" + pick(["stone", "dirt", "oak_log", "stick"]) + "\",count:" + n(1, 64) + "}"])()
def item_term(): return pick(["", "", "", "!"]) + pick(["damage", "enchantments", "custom_name", "lore", "custom_data", "unbreakable", "count", "damage=5", "damage=0", "damage=100", "count=3", "count=1", "count~{min:2}", "count={max:10}", "count~5", "custom_name='\"Cutter\"'", "custom_name=\"Cutter\"", "enchantments={sharpness:3}", "enchantments={smite:1,looting:2}", "max_stack_size=64", "max_stack_size=99", "rarity=epic", "rarity=common", "unbreakable={}",
    "custom_data={a:1b,b:\"x\"}", "custom_data={a:1b}", "custom_data~{a:1b}", "custom_data~{}", "damage~{damage:{min:1}}", "damage~{durability:{max:300}}", "enchantments~[{enchantments:\"minecraft:sharpness\"}]", "enchantments~[{levels:{min:2}}]", "enchantments~[{enchantments:\"#minecraft:curse\"}]", "stored_enchantments~[{}]", "potion_contents~\"minecraft:strong_healing\"", "written_book_content~{title:\"Tale\"}", "lore=[\"one\",{text:\"two\"}]", "dyed_color=255", "dyed_color", "potion_contents", "max_damage", "tool", "minecraft:damage", "food", "attribute_modifiers~{modifiers:{size:{min:1}}}"])
def item_test():
    kind = pick(["*", "*", "stone", "diamond_sword", "#minecraft:swords", "#logs", "minecraft:stick", "bogus", "#a:bogus", "egg", "#minecraft:enchantable/durability", "bow"])
    if r.random() < 0.35: return kind
    return kind + pick(["[", "[", "[ "]) + pick([",", ",", "|", " , ", " | "]).join(item_term() for _ in range(r.randint(1, 3))) + pick(["]", "]", " ]"])
ENCHANTS = ["sharpness", "minecraft:smite", "unbreaking", "mending", "infinity", "protection", "looting", "vanishing_curse", "binding_curse", "silk_touch", "fortune", "power", "efficiency", "channeling", "riptide", "bogus"]
ATTRIBUTES = ["max_health", "minecraft:max_health", "movement_speed", "attack_damage", "armor", "follow_range", "scale", "luck", "gravity", "flying_speed", "spawn_reinforcements", "bogus", "block_interaction_range", "step_height", "attack_speed"]
MODIFIERS = ["a:m", "b", "minecraft:base_attack_damage", "minecraft:armor.boots", "c:n"]
RECIPES = ["stick", "minecraft:oak_planks", "bucket", "tipped_arrow", "minecraft:firework_rocket", "bogus", "stone_bricks_from_stone_stonecutting", "*", "cooked_beef", "armor_dye", "beacon"]
ADVANCEMENTS = ["story/root", "minecraft:story/mine_stone", "story/iron_tools", "story/enchant_item", "nether/root", "nether/all_effects", "adventure/adventuring_time", "husbandry/balanced_diet", "end/root", "recipes/misc/bucket", "recipes/root", "husbandry/plant_seed", "bogus", "story/shiny_gear", "adventure/kill_a_mob"]
CRITERIA = ["crafting_table", "get_stone", "minecraft:plains", "apple", "bogus", "has_the_recipe", "iron_helmet", "diamond_chestplate", "minecraft:zombie", "zombie", "wheat"]
SLOT = ["0", "1", "5", "8", "9", "20", "35", "98", "99", "100", "101", "102", "103", "500", "503", "499"]
RANGES = ["container.0", "container.1", "container.*", "hotbar.*", "hotbar.3", "inventory.5", "inventory.*", "weapon", "weapon.mainhand", "weapon.offhand", "weapon.*", "armor.head", "armor.*", "armor.feet", "armor.body", "saddle", "horse.0", "horse.chest", "enderchest.2", "enderchest.*", "mob.inventory.0", "player.cursor", "player.crafting.1", "player.crafting.*", "contents", "container.54", "container.40"]
FULL = ["{id:\"shulker_box\",components:{container:[{slot:0,item:{id:\"stone\",count:5}},{slot:3,item:{id:\"egg\",count:2}}]}}", "{id:\"bundle\",components:{bundle_contents:[{id:\"stone\",count:10},{id:\"dirt\",count:20}]}}", "{id:\"bundle\",components:{bundle_contents:[{id:\"stone\",count:30},{id:\"egg\",count:4},{id:\"stick\",count:9}]}}",
        "{id:\"crossbow\",components:{charged_projectiles:[{id:\"arrow\"},{id:\"spectral_arrow\"}]}}", "{id:\"shulker_box\",components:{container:[{slot:1,item:{id:\"bundle\",components:{bundle_contents:[{id:\"egg\",count:3}]}}},{slot:2,item:{id:\"bundle\"}}]}}", "{id:\"bundle\"}", "{id:\"shulker_box\"}", "{id:\"bundle\",components:{bundle_contents:[{id:\"bundle\",components:{bundle_contents:[{id:\"stone\",count:16}]}},{id:\"diamond_sword\"}]}}"]
def any_stack(): return pick(FULL) if r.random() < 0.4 else stack()
def filter_(): return pick(["{}", "{items:\"stone\"}", "{items:\"#minecraft:swords\"}", "{count:{min:2}}", "{items:[\"bundle\",\"shulker_box\"]}", "{components:{damage:5}}", "{predicates:{damage:{}}}", "{items:\"#logs\",count:3}"])
def holders(): return pick(["{items:\"bundle\"}", "{items:\"shulker_box\"}", "{items:[\"bundle\",\"shulker_box\",\"crossbow\"]}", "{items:[\"stone\",\"diamond_sword\"]}"])
def plain_source(d=0): return pick([lambda: "{type:\"slot_range\",slots:\"" + pick(RANGES[:22]) + "\"" + pick(["", "", "", ",source:\"container\"", ",source:\"this\""]) + "}"] * 3 + ([lambda: "{type:\"filtered\",slot_source:" + slot_source(d + 1) + ",item_filter:" + filter_() + "}", lambda: "{type:\"limit_slots\",slot_source:" + slot_source(d + 1) + ",limit:" + n(1, 4) + "}",
    lambda: "{type:\"group\",terms:[" + ",".join(slot_source(d + 1) for _ in range(r.randint(0, 3))) + "]}",
    # Vanilla changes the one empty item of the whole server when something is put into an empty slot's contents.
    lambda: "{type:\"contents\",component:\"" + pick(["container", "bundle_contents", "charged_projectiles", "minecraft:bundle_contents"]) + "\",slot_source:{type:\"filtered\",item_filter:" + holders() + ",slot_source:" + slot_source(d + 1) + "}}"] * 2 if d < 3 else []) + [lambda: "{type:\"empty\"}"])()
def slot_source(d=0): return plain_source(d)
def slots():
    x = r.random()
    if x < 0.55: return pick(RANGES)
    if x < 0.9: return plain_source()
    return pick(["[" + ",".join(plain_source(2) for _ in range(r.randint(0, 3))) + "]", "a:nothere", "{type:\"slot_range\",slots:\"hotbar.*\",source:\"attacker\"}", "{type:\"minecraft:slot_range\",slots:\"container.*\"}"])
def item_holder(): return pick([lambda: "entity " + ents(), lambda: "entity " + one(), lambda: "entity @s", lambda: "entity @a", lambda: "block " + pick(["1 0 5", "1 0 5", "3 0 5", "0 0 5", bpos()])])()
def item_arg(): return pick(["stone", "dirt", "diamond_sword", "egg", "bundle", "shulker_box", "stone[custom_name='\"N\"']", "diamond_sword[damage=5]", "bundle[bundle_contents=[{id:\"egg\",count:16}]]", "air", "stick", "apple", "coal"])
MODS = ["{function:\"set_count\",count:3}", "{type:\"set_count\",count:3}", "{type:\"set_count\",count:200}", "{type:\"set_count\",count:-1,add:true}", "{type:\"set_name\",name:\"Mod\"}", "[{type:\"set_count\",count:5},{type:\"set_components\",components:{max_stack_size:4}}]", "{type:\"set_damage\",damage:0.5}", "{type:\"enchant_randomly\"}",
        "{type:\"copy_name\",source:\"attacker\"}", "{type:\"set_components\",components:{\"!damage\":{},custom_data:{a:1b}}}", "a:nothere", "{type:\"set_item\",item:\"egg\"}", "{type:\"set_count\",count:0}", "{type:\"set_enchantments\",enchantments:{sharpness:2},condition:{type:\"random_chance\",chance:0.5}}"]
TABLES = ["chests/simple_dungeon", "minecraft:gameplay/fishing", "entities/zombie", "blocks/stone", "blocks/grass_block", "chests/spawn_bonus_chest", "gameplay/fishing/fish", "a:nothere", "chests/igloo_chest", "{}", "{pools:[{rolls:1,entries:[{type:\"item\",name:\"stone\"}]}]}", "{pools:[{rolls:3,entries:[{type:\"item\",name:\"egg\",modifier:{type:\"set_count\",count:5}}]}]}", "{pools:[{rolls:1,entries:[{type:\"item\",name:\"stone\",modifier:{type:\"set_count\",count:70}}]}]}", "{pools:[{rolls:1,entries:[{name:\"stone\"}]}]}", "{pools:3}"]
def tool(): return pick(["", "", " mainhand", " offhand", " diamond_pickaxe", " diamond_pickaxe[enchantments={silk_touch:1}]", " shears"])
def loot_from(): return pick([lambda: f"fish {pick(TABLES)} {bpos()}{tool()}", lambda: "loot " + pick(TABLES), lambda: "loot " + pick(TABLES), lambda: "kill " + one(), lambda: "kill " + pick(["@e[type=pig,limit=1]", "@e[type=zombie,limit=1]", "@e[type=armor_stand,limit=1]", "@e[type=cow,limit=1]"]), lambda: f"mine {pick(['0 0 5', '1 0 5', '2 0 5', '3 0 5', '0 9 0', bpos()])}{tool()}"])()
SINGLE = ["container.0", "container.5", "container.25", "container.26", "container.30", "hotbar.0", "weapon", "weapon.offhand", "armor.head", "armor.feet", "inventory.3", "enderchest.1", "player.cursor", "mob.inventory.2", "container.*"]
FEATURES = ["oak", "minecraft:lake_lava", "ore_diamond", "a:nothere", "{type:\"no_op\"}", "monster_room"]
POOLS = ["village/plains/houses", "minecraft:empty", "bastion/starts", "a:nothere"]
STRUCTURES = ["mansion", "minecraft:igloo", "village_plains", "fortress", "mineshaft", "a:nothere"]
TURNS = ["none", "clockwise_90", "180", "counterclockwise_90", "bogus"]
MIRRORS = ["none", "left_right", "front_back", "bogus"]
PACK_LIST = [("vanilla", "builtin", "-", 0, 0), ("trade_rebalance", "feature", "minecraft:trade_rebalance", 0, 1), ("redstone_experiments", "feature", "minecraft:redstone_experiments,minecraft:minecart_improvements", 0, 1), ("file/one", "world", "-", 0, 1), ("file/two.zip", "world", "minecraft:vanilla", 0, 1), ("top", "server", "-", 1, 1), ("bottom", "usual", "-", 1, 0), ("low", "usual", "-", 0, 0), ("a_SP_b", "usual", "-", 0, 1)]
PACKS = ["vanilla", "trade_rebalance", "redstone_experiments", "\"file/one\"", "\"file/one\"", "\"file/two.zip\"", "top", "bottom", "low", "\"a b\"", "nope"]
NEW_PACKS = ["mine", "mine", "a.b-c_1", "Upper", "\"x y\"", "\"..\"", "nul", "com1", "aux.txt", "clock", "\"dot.\"", "lpt9.a", "com10", "\"\""]
INTS = ["compostable/low", "minecraft:cooking/time_coal", "brewing/uses_default", "a:nothere", "5", "-7", "{type:\"sum\",inputs:[1,2,3]}", "{type:\"add\",inputs:[2147483647,1]}", "{type:\"mul\",inputs:[65536,65536]}", "{type:\"div\",left:7,right:0}", "{type:\"div\",left:-7,right:2}", "{type:\"floor_div\",left:-7,right:2}",
  "{type:\"floor_mod\",left:-7,right:0}", "{type:\"pow\",base:2,exponent:10}", "{type:\"pow\",base:2,exponent:-1}", "{type:\"abs\",input:-2147483648}", "{type:\"storage\",storage:\"a:s\",path:\"n\"}", "{type:\"storage\",storage:\"a:s\",path:\"zz\",fallback:9}", "{type:\"score\",target:{type:\"fixed\",name:\"#f\"},score:\"x\",fallback:-1}", "{type:\"score\",target:{type:\"context\",target:\"this\"},score:\"x\"}", "{type:\"score\",target:{type:\"context\",target:\"attacker\"},score:\"x\"}",
  "{type:\"from_float\",input:1e20}", "{type:\"from_float\",input:3.7}", "{type:\"nope\"}", "{}", "\"x\"", "{type:\"min\",inputs:[4,2]}", "{type:\"negate\",input:5}"]
FLOATS = ["cooking/speed_default", "minecraft:brewing/speed_default", "a:nothere", "5", "2.5", "-0.75", "1e30", "{type:\"add\",inputs:[1.5,2.25]}", "{type:\"div\",left:1,right:0}", "{type:\"div\",left:0,right:0}", "{type:\"div\",left:-1,right:0}", "{type:\"sqrt\",input:-1}", "{type:\"sqrt\",input:2}", "{type:\"from_int\",input:{type:\"mul\",inputs:[65536,65536]}}", "{type:\"from_int\",input:7}",
  "{type:\"storage\",storage:\"a:s\",path:\"n\"}", "{type:\"sin\",input:1}", "{type:\"mul\",inputs:[0.1,3]}", "{type:\"nope\"}", "{type:\"floor\",input:2.5}", "[1]"]
PREDICATES = ["block/fast_cooking", "tool/can_shear", "a:nothere", "{type:\"weather_check\",raining:false}", "{type:\"random_chance\",chance:0.5}", "{type:\"entity_scores\",entity:\"this\",scores:{x:{min:1,max:50}}}", "{type:\"entity_properties\",entity:\"this\",predicate:{}}", "{type:\"inverted\",term:{type:\"weather_check\"}}", "{type:\"any_of\",terms:[]}",
  "{type:\"location_check\",predicate:{position:{y:{min:100}}}}", "{condition:\"weather_check\"}", "{type:\"entity_properties\",entity:\"attacker\",predicate:{}}", "{type:\"value_check\",value:3,range:3}", "{}"]
def compute():
    where = pick(["default", "default", "default", "block " + pick(["1 0 5", "0 0 5", "300 0 0", bpos()]), "entity " + pick([one(), one(), "@e", "@e[type=pig]", "Nobody"])])
    if r.random() < 0.5: return f"compute {where} integer {pick(INTS)}"
    return f"compute {where} float {pick(FLOATS)} {pick(['', '', '10', '0.5', '-3', '1e20'])}".strip()
GROUPS = {
 "world": [
  lambda: f"{pick(['', '', '', 'execute as @a run ', 'return run '])}debug function {pick(FUNCS + ['a:deep', 'a:two', 'a:cond', 'a:one'])}", lambda: f"debug function {pick(['a:deep', 'a:cond', 'a:two', '#a:tag', 'a:macro'])}",
  lambda: f"place feature {pick(FEATURES)} {pick(['', bpos(), bpos(), '127 0 0', '900 0 0'])}".strip(), lambda: f"place jigsaw {pick(POOLS)} {pick(['a:start', 'bottom', 'minecraft:empty'])} {pick(['1', '7', '20', '21', '0'])} {pick(['', bpos()])}".strip(),
  lambda: f"place structure {pick(STRUCTURES)} {pick(['', bpos(), bpos(), '120 0 120', '900 0 0'])}".strip(), lambda: f"place structure {pick(STRUCTURES[:5])} {n(-120, 120)} 0 {n(-120, 120)}",
  lambda: f"place template {pick(['igloo/top', 'a:bad', 'minecraft:village/x', 'BAD'])} {pick(['', bpos(), '100 0 100', bpos() + ' ' + pick(TURNS), bpos() + ' ' + pick(TURNS) + ' ' + pick(MIRRORS), bpos() + ' 180 none ' + pick(['0.5', '1', '0', '1.5']), bpos() + ' none left_right 0.25 ' + pick(['77', '-5', '0']), bpos() + ' none front_back 1 5 strict', bpos() + ' none none 0.75 9 strict'])}".strip(),
  lambda: f"locate structure {pick(STRUCTURES + ['#village', '#minecraft:mineshaft', '#a:nothere'])}", lambda: f"locate biome {pick(['plains', 'minecraft:desert', '#is_forest', '#minecraft:is_ocean', 'a:nothere', '#nope'])}", lambda: f"locate poi {pick(['home', 'minecraft:meeting', '#village', '#acquirable_job_site', 'nope'])}",
  lambda: f"execute positioned {n(-900, 900)} {n(0, 99)} {n(-900, 900)} run locate {pick(['structure mansion', 'biome #is_forest', 'poi lodestone'])}", lambda: f"execute in the_nether run {pick(['locate structure fortress', 'locate biome crimson_forest', 'place feature oak 1 1 1', 'place structure igloo'])}",
  lambda: f"datapack enable {pick(PACKS)} {pick(['', '', 'first', 'last', 'after ' + pick(PACKS), 'before ' + pick(PACKS)])}".strip(), lambda: f"datapack enable {pick(PACKS)}", lambda: f"datapack disable {pick(PACKS)}", lambda: "datapack " + pick(["list", "list available", "list enabled"]),
  lambda: f"datapack create {pick(NEW_PACKS)} {pick(['x', '{text:Hello,color:red}', '[a,{selector:chr}]'.replace('chr', chr(34) + '@p' + chr(34)), '{translate:chr,with:[1]}'.replace('chr', chr(34) + 'a<b>&=' + chr(39) + chr(34)), '{}'])}", lambda: "reload", lambda: "debug " + pick(["start", "stop"]), lambda: "debug " + pick(["start", "stop"]), lambda: "perf " + pick(["start", "stop"]), lambda: "perf " + pick(["start", "stop"]), lambda: "jfr " + pick(["start", "stop"]),
  lambda: f"fetchprofile {pick(['name Alice', 'name Some One', 'name x' + chr(34) + 'y', 'id 00000001-0002-0003-0004-000000000005', 'id 1-2-3-4-5'])}", lambda: f"fetchprofile entity {pick(['@s', 'Alice', one(), '@e[type=pig,limit=1]', '@e[type=mannequin,limit=1]', '@a'])}"],
 "rules": [compute] * 5 + [lambda: f"data modify storage a:s {pick(['c', 'l', 's', 'a.b.c', 'l[0].v'])} {pick(['set', 'set', 'append', 'prepend', 'insert 1', 'merge'])} {compute()}", lambda: f"data modify {pick(['block 1 0 5', 'entity @e[type=marker,limit=1]'])} {pick(['data.n', 'components', 'x'])} set {compute()}",
  lambda: f"execute {pick(['if', 'if', 'unless'])} predicate {pick(PREDICATES)}{pick(['', '', ' run say yes'])}", lambda: f"execute {pick(['as @a', 'as @e at @s', 'positioned 1 200 1', 'in the_nether'])} {pick(['if', 'unless'])} predicate {pick(PREDICATES)}{pick(['', ' run say yes'])}",
  lambda: f"tag @e[predicate={pick(['', '', '!'])}{pick(['block/fast_cooking', 'tool/can_shear', 'a:nothere'])}{pick(['', ',limit=1', ',type=pig'])}] add {pick('ab')}", lambda: f"execute store {pick(['result', 'success'])} {pick(['score @s x', 'storage a:s n double 0.5'])} run {compute()}",
  lambda: f"scoreboard players set {pick(['@a', '#f', 'Alice', '@e[type=pig]'])} x {n(-9, 99)}", lambda: f"data merge storage a:s {{n:{pick(['4.7d', '12', '3b', '1e30d'])}}}"],
 "items": [
  lambda: f"give {pick(['@s', 'Alice', '@a'])} air {pick(['', '1', '3', '100', '101'])}".strip(), lambda: f"{pick(['execute as @a run ', 'execute as @a at @s store result score @s x run ', 'execute as @e run '])}loot replace block 1 0 5 container.{pick('26 25 24'.split())} {pick('123')} loot {pick(TABLES)}",
  lambda: f"!slot {pick('012012012012564')} {pick(SLOT)} {any_stack()}", lambda: f"!slot {n(0, 2)} {pick(['0', '1', '98', '3', '201', '499'])} {pick(FULL)}", lambda: f"!put 1 0 5 {n(0, 26)} {any_stack()}", lambda: f"!put 1 0 5 {n(0, 5)} {pick(FULL)}", lambda: f"!put 3 0 5 {n(0, 2)} {stack()}",
  lambda: f"item {pick(['replace', 'fill', 'override'])} {item_holder()} {slots()} with {item_arg()} {pick(['', '', '1', '16', '64', '99', '3'])}".strip(), lambda: f"item replace {item_holder()} {pick(RANGES)} with {item_arg()}", lambda: f"item {pick(['replace', 'fill', 'override'])} {item_holder()} {slots()} from {item_holder()} {slots()} {pick(['', '', '', pick(MODS)])}".strip(),
  lambda: f"item {pick(['replace', 'fill', 'override'])} {pick(['entity @s', 'entity @a', 'block 1 0 5'])} {plain_source()} from {pick(['entity @s', 'entity @a', 'block 1 0 5'])} {slots()}", lambda: f"item {pick(['replace', 'fill'])} {pick(['entity @s', 'block 1 0 5'])} {plain_source()} with {item_arg()} {pick(['', '4'])}".strip(), lambda: f"item modify {item_holder()} {slots()} {pick(MODS)}", lambda: f"item modify {pick(['entity @s', 'entity @a', 'block 1 0 5'])} {plain_source()} {pick(MODS)}",
  lambda: f"execute {pick(['if', 'unless'])} items {item_holder()} {slots()} {item_test()}", lambda: f"execute if items {pick(['entity @a', 'entity @s', 'block 1 0 5'])} {slots()} {item_test()}", lambda: f"execute {pick(['if', 'unless'])} slots {item_holder()} {slots()}", lambda: f"execute if items {item_holder()} {slots()} * run say yes", lambda: f"execute store result score @s x if items entity @s {slots()} *",
  lambda: f"loot give {players()} {loot_from()}", lambda: f"loot spawn {vec()} {loot_from()}", lambda: f"loot insert {pick(['1 0 5', '1 0 5', '3 0 5', bpos()])} {loot_from()}", lambda: f"loot replace entity {ents()} {pick(SINGLE)} {pick(['', '', '0 ', '1 ', '3 '])}{loot_from()}", lambda: f"loot replace block {pick(['1 0 5', '1 0 5', '3 0 5', '0 0 5'])} {pick(SINGLE)} {pick(['', '', '0 ', '1 ', '3 '])}{loot_from()}", lambda: f"loot give @s {loot_from()}"],
 "gear": [
  lambda: f"clear {pick(['', players(), players(), '@s'])}".strip() if r.random() < 0.3 else f"clear {players()} {item_test()}", lambda: f"clear {pick(['@a', '@s', 'Alice'])} {item_test()} {pick(['0', '0', '1', '5', '100', '-1'])}", lambda: f"clear {pick(['@a', 'Bob', 'Alice'])} {item_test()} {pick(['0', '1', '2', '20', '2147483647'])}", lambda: f"clear @a {item_test()} 0", lambda: f"clear @a {item_test()} 0",
  lambda: f"!slot {n(0, 2)} {pick(SLOT)} {stack()}", lambda: f"!slot {n(0, 2)} {pick(SLOT)} {stack()}", lambda: f"!slot {n(0, 2)} 98 {stack()}", lambda: f"!slot {pick('0145')} 98 {stack()}", lambda: f"!slot 4 98 {stack()}",
  lambda: f"enchant {pick([ents(), '@a', '@s', 'Alice'])} {pick(ENCHANTS)} {pick(['', '1', '2', '3', '5', '0', '-1', '9'])}".strip(), lambda: f"enchant {pick(['@s', 'Alice', 'Bob', '@e[type=zombie]'])} {pick(ENCHANTS)}", lambda: f"enchant {one()} {pick(ENCHANTS)} {n(1, 4)}",
  lambda: f"attribute {one()} {pick(ATTRIBUTES)} get {pick(['', '1', '0.5', '-10', '1e9', '1e300'])}".strip(), lambda: f"attribute {one()} {pick(ATTRIBUTES)} base {pick(['get', 'get 10', 'reset', 'set 5', 'set 0.25', 'set -3', 'set 1e10', 'set 1000'])}", lambda: f"attribute {pick(['@s', 'Alice', '@e[type=zombie,limit=1]'])} {pick(ATTRIBUTES)} modifier add {pick(MODIFIERS)} {pick(['1', '0.5', '-2', '1e3'])} {pick(['add_value', 'add_multiplied_base', 'add_multiplied_total'])}",
  lambda: f"attribute {one()} {pick(ATTRIBUTES)} modifier add {pick(MODIFIERS)} {pick(['1', '0.5', '-2'])} {pick(['add_value', 'add_multiplied_base', 'add_multiplied_total'])}", lambda: f"attribute {pick(['@s', 'Alice', one()])} {pick(ATTRIBUTES)} modifier {pick(['remove', 'value get'])} {pick(MODIFIERS)}", lambda: f"attribute {pick(['@s', 'Alice', one()])} {pick(ATTRIBUTES[:4])} modifier value get {pick(MODIFIERS)} {pick(['', '10', '-0.5'])}".strip(), lambda: f"attribute {pick(['@s', 'Alice'])} max_health modifier {pick(['remove a:m', 'add a:m 4 add_value', 'value get a:m 2'])}",
  lambda: f"recipe {pick(['give', 'give', 'take'])} {players()} {pick(RECIPES)}", lambda: f"recipe {pick(['give', 'take'])} {pick(['@a', '@s', 'Alice'])} {pick(RECIPES[:3])}",
  lambda: f"advancement {pick(['grant', 'grant', 'revoke'])} {players()} {pick(['only', 'only', 'from', 'until', 'through'])} {pick(ADVANCEMENTS)}", lambda: f"advancement {pick(['grant', 'revoke'])} {pick(['@a', '@s', 'Alice'])} only {pick(ADVANCEMENTS)}", lambda: f"advancement {pick(['grant', 'revoke'])} {players()} only {pick(ADVANCEMENTS)} {pick(CRITERIA)}",
  lambda: f"advancement {pick(['grant', 'revoke'])} {pick(['@a', '@s', 'Alice'])} only {pick(['adventure/adventuring_time minecraft:plains', 'husbandry/balanced_diet apple', 'story/shiny_gear iron_helmet', 'story/mine_stone get_stone', 'adventure/kill_a_mob minecraft:zombie'])}", lambda: f"advancement {pick(['grant', 'revoke', 'revoke'])} {pick(['Alice', '@a', '@s'])} everything",
  lambda: f"execute as @a[advancements={{{pick(['story/root=true', 'story/mine_stone=false', 'adventure/adventuring_time={minecraft:plains=true}'])}}}] run say has", lambda: f"team join {pick(TEAMS)} {holder()}", lambda: f"execute store result score @s x run {pick(['clear @a * 0', 'attribute @s max_health get', 'recipe give @a stick', 'enchant @a unbreaking'])}"],
 "scores": [
  lambda: f"scoreboard objectives add {pick(OBJ)} {pick(['dummy', 'dummy', 'trigger', 'playerKillCount', 'health', 'level', 'teamkill.red', 'minecraft.killed:minecraft.pig'])} {pick(['', '', pick(COMP)])}".strip(),
  lambda: "scoreboard objectives list", lambda: f"scoreboard objectives remove {pick(OBJ)}", lambda: f"scoreboard objectives setdisplay {pick(['sidebar', 'list', 'below_name', 'sidebar.team.red'])} {pick(OBJ + [''])}".strip(),
  lambda: f"scoreboard objectives modify {pick(OBJ)} displayname {pick(COMP)}", lambda: f"scoreboard objectives modify {pick(OBJ)} rendertype {pick(['hearts', 'integer'])}", lambda: f"scoreboard objectives modify {pick(OBJ)} displayautoupdate {pick(['true', 'false'])}",
  lambda: f"scoreboard objectives modify {pick(OBJ)} numberformat {fmt()}".strip(), lambda: "scoreboard players list", lambda: f"scoreboard players list {holder()}",
  lambda: f"scoreboard players {pick(['set', 'add', 'remove'])} {holder()} {pick(OBJ)} {num()}", lambda: f"scoreboard players {pick(['set', 'add', 'remove'])} {holder()} {pick(OBJ)} {num()}", lambda: f"scoreboard players get {holder()} {pick(OBJ)}", lambda: f"scoreboard players reset {holder()} {pick(OBJ + [''])}".strip(),
  lambda: f"scoreboard players enable {players()} {pick(OBJ)}", lambda: f"scoreboard players operation {holder()} {pick(OBJ)} {pick(['=', '+=', '-=', '*=', '/=', '%=', '<', '>', '><'])} {holder()} {pick(OBJ)}", lambda: f"scoreboard players display name {holder()} {pick(OBJ)} {pick(COMP + [''])}".strip(),
  lambda: f"scoreboard players display numberformat {holder()} {pick(OBJ)} {fmt()}".strip(), lambda: f"trigger {pick(OBJ)}", lambda: f"trigger {pick(OBJ)} {pick(['add', 'set'])} {num()}"],
 "teams": [
  lambda: f"team add {pick(TEAMS)}", lambda: f"team add {pick(TEAMS)} {pick(COMP)}", lambda: f"team remove {pick(TEAMS)}", lambda: "team list", lambda: f"team list {pick(TEAMS)}", lambda: f"team empty {pick(TEAMS)}", lambda: f"team join {pick(TEAMS)}", lambda: f"team join {pick(TEAMS)} {holder()}", lambda: f"team join {pick(TEAMS)} {holder()}", lambda: f"team leave {holder()}",
  lambda: f"team modify {pick(TEAMS)} {pick(['displayName', 'prefix', 'suffix'])} {pick(COMP)}", lambda: f"team modify {pick(TEAMS)} color {pick(COLORS)}", lambda: f"team modify {pick(TEAMS)} {pick(['friendlyFire', 'seeFriendlyInvisibles'])} {pick(['true', 'false'])}", lambda: f"team modify {pick(TEAMS)} {pick(['nametagVisibility', 'deathMessageVisibility'])} {pick(['always', 'never', 'hideForOtherTeams', 'hideForOwnTeam'])}",
  lambda: f"team modify {pick(TEAMS)} collisionRule {pick(['always', 'never', 'pushOtherTeams', 'pushOwnTeam'])}", lambda: "teammsg hello @a", lambda: "tm psst", lambda: f"tag {ents()} add {pick(['a', 'b', 'c d', 'new'])}", lambda: f"tag {ents()} remove {pick(['a', 'b', 'q'])}", lambda: f"tag {ents()} list",
  lambda: f"bossbar add {pick(BARS)} {pick(COMP)}", lambda: f"bossbar add {pick(BARS)} {pick(COMP)}", lambda: "bossbar list", lambda: f"bossbar remove {pick(BARS)}", lambda: f"bossbar get {pick(BARS)} {pick(['max', 'players', 'value', 'visible'])}", lambda: f"bossbar set {pick(BARS)} color {pick(['blue', 'pink', 'white'])}", lambda: f"bossbar set {pick(BARS)} max {n(1, 5)}",
  lambda: f"bossbar set {pick(BARS)} value {n(0, 9)}", lambda: f"bossbar set {pick(BARS)} players {pick([players(), ''])}".strip(), lambda: f"bossbar set {pick(BARS)} style {pick(['progress', 'notched_6'])}", lambda: f"bossbar set {pick(BARS)} visible {pick(['true', 'false'])}", lambda: f"bossbar set {pick(BARS)} name {pick(COMP)}",
  lambda: f"stopwatch create {pick(['a:w', 'b:w'])}", lambda: f"stopwatch query {pick(['a:w', 'b:w'])} {pick(['', '2.5', '-1'])}".strip(), lambda: f"stopwatch restart {pick(['a:w', 'b:w'])}", lambda: f"stopwatch remove {pick(['a:w', 'b:w'])}"],
 "data": [
  lambda: f"data get {target()}", lambda: f"data get {target()} {pick(PATHS + ['Tags', 'Items[0]', 'data', 'Pos[1]', 'Health'])}", lambda: f"data get {target()} {pick(PATHS + ['Pos[0]', 'Air'])} {pick(['1', '0.5', '-10', '1e3'])}", lambda: f"data merge {target()} {pick(['{a:{b:1}}', '{l:[{k:1},{k:2}],s:\"text\"}', '{Tags:[\"n\"]}', '{}', '{ia:[I;1,2]}', '{data:{v:3}}', '{Items:[]}'])}",
  lambda: f"data remove {target()} {pick(PATHS + ['Tags[0]', 'data'])}", lambda: f"data modify {target()} {pick(PATHS)} {pick(['set', 'append', 'prepend', 'merge', 'insert 0', 'insert -1', 'insert 9'])} {source()}", lambda: f"data modify storage a:s {pick(PATHS)} {pick(['set', 'append', 'prepend', 'merge', 'insert 1'])} {source()}", lambda: f"data modify storage a:s {pick(['l', 'a', 's'])} set value {pick(VALUES)}",
  lambda: f"data modify entity {one()} {pick(['Tags', 'data.x', 'Air', 'CustomName', 'Motion'])} {pick(['set', 'append'])} value {pick(VALUES + ['\"t\"', '[0.1d,0.0d,0.0d]'])}", lambda: "data modify block 1 0 5 Items append value {Slot:" + n(0, 30) + "b,id:\"minecraft:" + pick(["stone", "dirt", "bogus"]) + "\",count:" + n(1, 9) + "}"],
 "execute": [execute] * 8 + [lambda: f"scoreboard players set {holder()} {pick(OBJ)} {num()}", lambda: f"tag {ents()} add {pick(['a', 'b'])}", lambda: f"data modify storage a:s {pick(['a', 'l', 's'])} set value {pick(VALUES)}", lambda: f"gamerule max_command_forks {pick(['3', '10', '65536', '0'])}"],
 "functions": [
  lambda: f"function {pick(FUNCS)}", lambda: f"function {pick(FUNCS)}", lambda: "function a:macro {x:" + pick(["1", "\"say 1\"", "2.50d", "3b", "[1,2]"]) + ",y:" + pick(["\"@s\"", "\"Alice\"", "7L"]) + "}", lambda: "function a:macro {x:1}", lambda: f"function a:macro with storage {pick(STORES)}{pick(['', ' a', ' m'])}", lambda: "function a:one {}",
  lambda: "function a:macro with entity @e[type=marker,limit=1] data", lambda: "data modify storage a:s m set value {x:" + pick(["1", "\"w\""]) + ",y:\"@p\"}", lambda: f"execute as {ents()} run function {pick(FUNCS)}", lambda: f"execute store {pick(['result', 'success'])} score #r x run function {pick(FUNCS)}", lambda: f"execute if function {pick(FUNCS)} run say yes",
  lambda: f"schedule function {pick(FUNCS)} {pick(['1t', '5t', '2s', '0t', '0.5d'])} {pick(['append', 'replace', ''])}".strip(), lambda: f"schedule clear {pick(FUNCS)}", lambda: f"return {num()}", lambda: "return fail", lambda: "return run say x", lambda: f"scoreboard players get #r x", lambda: f"gamerule max_command_sequence_length {pick(['5', '20', '65536'])}", lambda: "!time"],
 "players": [
  lambda: f"tp {vec()}", lambda: f"tp {one()}", lambda: f"tp {ents()} {vec()}", lambda: f"teleport {ents()} {one()}", lambda: f"tp {ents()} {vec()} {rot()}", lambda: f"tp {ents()} {vec()} facing {vec()}", lambda: f"tp {ents()} {vec()} facing entity {one()} {pick(['', 'eyes', 'feet'])}".strip(), lambda: "tp @s 30000001 0 0",
  lambda: f"gamemode {pick(['survival', 'creative', 'adventure', 'spectator'])} {pick([players(), ''])}".strip(), lambda: f"kill {pick(['@e[type=pig,limit=1]', '@e[type=marker]', '@e[type=zombie,sort=nearest,limit=1]', '@e[type=cow]'])}", lambda: "list", lambda: "list uuids", lambda: f"give {players()} {pick(['stone', 'diamond_sword', 'stone[custom_name=\"N\"]', 'egg'])} {pick(['', '1', '70', '6400', '6401', '5'])}".strip(),
  lambda: f"experience {pick(['add', 'set'])} {players()} {n(-30, 60)} {pick(['', 'points', 'levels'])}".strip(), lambda: f"xp query {one()} {pick(['levels', 'points'])}", lambda: f"effect give {ents()} {pick(EFFECTS)} {pick(['', '5', '0', '1000000', 'infinite', '1000001'])} {pick(['', '1', '255', '256', '2 true'])}".strip(), lambda: f"effect clear {ents()} {pick(EFFECTS + [''])}".strip(), lambda: "effect clear",
  lambda: f"damage {one()} {pick(['1', '0', '0.5', '3.25'])} {pick(['', 'minecraft:magic', 'fall', 'out_of_world', 'magic at ' + vec(), 'mob_attack by ' + one(), 'arrow by ' + one() + ' from ' + one()])}".strip(), lambda: f"ride {one()} mount {one()}", lambda: "ride @e[type=armor_stand,limit=1] mount @e[type=pig,limit=1]", lambda: f"ride {one()} dismount", lambda: f"rotate {one()} {rot()}", lambda: f"rotate {one()} facing {vec()}", lambda: f"rotate {one()} facing entity {one()} {pick(['', 'eyes'])}".strip(),
  lambda: f"summon {pick(MOBS)}", lambda: f"summon {pick(MOBS)} {vec()}", lambda: f"summon {pick(MOBS)} {vec()} {pick(['{}', '{Tags:[a]}', '{CustomName:\"Q\"}', '{Passengers:[{id:\"minecraft:pig\"}]}', '{UUID:[I;1,2,3,4]}', '{Health:3f,NoAI:1b}'])}", lambda: "summon player", lambda: "summon pig 0 20000001 0",
  lambda: f"spawnpoint {players()} {bpos()} {pick(['', rot()])}".strip(), lambda: "spawnpoint", lambda: f"spawnpoint {players()}", lambda: "setworldspawn", lambda: f"setworldspawn {bpos()} {pick(['', rot()])}".strip(), lambda: f"tag {ents()} add a"],
 "blocks": [
  lambda: f"setblock {bpos()} {pick(BLOCKS)} {pick(['', '', 'keep', 'destroy', 'replace', 'strict'])}".strip(), lambda: "setblock " + bpos() + " barrel{Items:[{Slot:" + n(0, 20) + "b,id:\"minecraft:stone\",count:" + n(1, 64) + "}]}", lambda: "setblock " + bpos() + " barrel{CustomName:\"B\"} " + pick(["", "replace", "keep"]),
  lambda: f"fill {bpos()} {bpos()} {pick(BLOCKS)} {pick(['', '', 'hollow', 'outline', 'destroy', 'keep', 'strict', 'replace', 'replace stone', 'replace #minecraft:logs hollow', 'replace oak_log[axis=x] outline', 'replace dirt destroy', 'replace stone strict'])}".strip(), lambda: "fill 0 0 0 40 40 40 stone", lambda: f"gamerule max_block_modifications {pick(['10', '32768', '1'])}",
  lambda: f"data get block {bpos()}", lambda: f"execute if block {bpos()} {pick(BLOCKS + ['#logs', 'barrel{Items:[]}'])}", lambda: "execute if blocks -3 0 -3 1 2 1 " + bpos() + " " + pick(["all", "masked"]), lambda: "execute if blocks -40 -60 -40 40 60 40 0 0 0 all"],
 "server": [
  lambda: f"gamerule {pick(RULES)} {pick(['true', 'false', '3', '100', '-1'])}", lambda: f"gamerule {pick(RULES)}", lambda: f"difficulty {pick(['peaceful', 'easy', 'normal', 'hard', ''])}".strip(), lambda: f"defaultgamemode {pick(['survival', 'creative', 'spectator'])}", lambda: "seed", lambda: "save-all", lambda: "save-all flush", lambda: "save-on", lambda: "save-off", lambda: "stop",
  lambda: f"op {players()}", lambda: f"deop {players()}", lambda: f"op {pick(['Eve', 'Nobody2'])}", lambda: "whitelist " + pick(["on", "off", "list", "reload", "add " + players(), "add Eve", "remove " + pick(NAMES), "remove Eve"]), lambda: f"ban {pick([players(), 'Eve', 'Fay'])} {pick(['', 'bad manners', '@p did it'])}".strip(), lambda: f"pardon {pick(NAMES + ['Eve'])}",
  lambda: f"ban-ip {pick(['1.2.3.4', '10.0.0.7', '300.1.1.1', 'Alice', 'nope', '::1'])} {pick(['', 'spam'])}".strip(), lambda: f"pardon-ip {pick(['1.2.3.4', '10.0.0.7', 'x', '1.2.3'])}", lambda: f"banlist {pick(['', 'ips', 'players'])}".strip(), lambda: f"kick {players()} {pick(['', 'bye @s', 'now'])}".strip(),
  lambda: f"weather {pick(['clear', 'rain', 'thunder'])} {pick(['', '100', '5s', '0', '1d'])}".strip(), lambda: f"time {pick(['set', 'add'])} {pick(['100', '1d', '5s', '2.5d', '-5', '0'])}", lambda: f"time set {pick(['day', 'noon', 'night', 'midnight', 'bogus'])}", lambda: f"time query {pick(['gametime', 'time', 'day', 'day repetition', 'minecraft:day', 'moon repetition'])}", lambda: f"time {pick(['pause', 'resume', 'rate 2', 'rate 0.5'])}", lambda: f"time of {pick(['overworld', 'the_end'])} {pick(['set 5', 'add 10', 'pause', 'resume', 'rate 3', 'query time', 'set noon'])}",
  lambda: f"worldborder set {pick(['100', '5.5', '0.5', '59999969', '60000000'])} {pick(['', '10', '0', '5s'])}".strip(), lambda: f"worldborder add {pick(['10', '-5', '-100000000', '0'])} {pick(['', '3'])}".strip(), lambda: "worldborder get", lambda: f"worldborder center {pick(['0 0', '1.5 -3', '~ ~', '30000000 0', '10 10'])}", lambda: f"worldborder damage {pick(['amount', 'buffer'])} {pick(['1', '0.2', '5', '0'])}", lambda: f"worldborder warning {pick(['distance', 'time'])} {pick(['5', '15', '0', '3'])}",
  lambda: f"tick {pick(['query', 'freeze', 'unfreeze', 'rate 20', 'rate 40.5', 'rate 1', 'rate 0.5', 'step', 'step 5', 'step stop', 'sprint 100', 'sprint 5s', 'sprint stop', 'rate 10001'])}", lambda: f"random {pick(['value', 'roll'])} {pick(['1..6', '0..100', '5..5', '1..', '..5', '-3..3', '0..2147483647', '-2147483648..5'])} {pick(['', 'a:seq', 'b', 'minecraft:c'])}".strip(), lambda: f"random value 1..1000 {pick(['a:seq', 'b'])}", lambda: f"random reset {pick(['*', 'a:seq', 'b'])} {pick(['', '5', '-7 false', '9 true false', '0 false false'])}".strip(),
  lambda: "help", lambda: f"help {pick(['say', 'tp', 'execute as', 'nope', 'scoreboard players'])}"],
 "chat": [
  lambda: f"say {pick(['hi', 'hello @a', '@e[type=pig] oinks', '@s', '@bogus x', 'a @e[limit=1', 'mail@a.b', '@e[type=nope]'])}", lambda: f"me {pick(['waves', 'looks at @p', '@r'])}", lambda: f"msg {players()} {pick(['hi', 'to @s', '@a'])}", lambda: f"tell {players()} hey", lambda: f"w {players()} x @e[type=pig]", lambda: f"tellraw {players()} {pick(COMP)}", lambda: f"tellraw @a {pick(COMP)}",
  lambda: f"title {players()} {pick(['title', 'subtitle', 'actionbar'])} {pick(COMP)}", lambda: f"title {players()} {pick(['clear', 'reset', 'times 1 2 3', 'times 1s 0 5t'])}", lambda: "teammsg hi", lambda: f"scoreboard players set {holder()} x {num()}", lambda: f"data modify storage a:s {pick(['a', 'l'])} set value {pick(VALUES)}", lambda: f"tag {ents()} add a"],
 "show": [
  lambda: f"particle {particle()}", lambda: f"particle {particle()} {vec()}", lambda: f"particle {particle()} {vec()} {n(0, 2)} 0.5 ~ {pick(['0', '0.1', '2'])} {pick(['0', '1', '50'])} {pick(['', 'normal', 'force', 'force ' + players(), 'normal ' + players()])}".strip(),
  lambda: f"particle flame {pick(['40 0 0', '32 0 0', '200 0 0', '1000 0 0', '0.5 32 0.5'])} 0 0 0 0 1 {pick(['', 'force', 'normal @a', 'force @a[limit=1]'])}".strip(),
  lambda: f"playsound {pick(SOUNDS)}", lambda: f"playsound {pick(SOUNDS)} {pick(SOURCES)} {players()}", lambda: f"playsound {pick(SOUNDS)} {pick(SOURCES)} {players()} {pick([vec(), '40 0 0', '17 0 0'])} {pick(['', '1', '0.1', '3.5', '0'])}".strip(), lambda: f"playsound {pick(SOUNDS)} {pick(SOURCES)} @a {pick(['40 0 0', '17 3 0', vec()])} {pick(['1', '2'])} {pick(['1', '0.5', '2'])} {pick(['', '0.5', '0', '1'])}".strip(),
  lambda: f"stopsound {players()}", lambda: f"stopsound {players()} {pick(SOURCES + ['*'])} {pick(['', pick(SOUNDS)])}".strip(),
  lambda: f"transfer {pick(['example.org', 'localhost', chr(34) + 'a b' + chr(34)])} {pick(['', '25566', '1', '65536', '80 ' + players(), '80 ' + players()])}".strip(), lambda: f"swing {pick(['', ents(), ents() + ' offhand', ents() + ' mainhand ' + pick(['none', 'whack', 'stab', 'slap']), ents() + ' offhand stab ' + pick(['5', '2s', '0'])])}".strip(),
  lambda: "gamemode spectator " + players(), lambda: f"spectate {pick(['', one(), one() + ' ' + players(), one() + ' Bob'])}".strip(), lambda: f"spectate {one()} {pick(NAMES)}",
  lambda: f"posteffect {pick(['add', 'add', 'remove'])} {players()} {pick(EFFECT_IDS)}", lambda: f"posteffect add {players()} {pick(EFFECT_IDS)}", lambda: f"posteffect clear {players()}", lambda: f"posteffect list {players()}", lambda: f"posteffect list {pick(NAMES)}",
  lambda: f"dialog show {players()} {pick(DIALOGS)}", lambda: f"dialog clear {players()}", lambda: "waypoint list", lambda: f"waypoint modify {one()} color {pick(COLORS + ['hex F00', 'hex 12abCD', 'hex 12', 'reset'])}", lambda: f"waypoint modify {one()} color {pick(COLORS + ['hex 0F9', 'hex 000001', 'reset'])}", lambda: f"waypoint modify {one()} style {pick(['reset', 'set a:b', 'set bowtie'])}",
  lambda: "version", lambda: f"setidletimeout {pick(['0', '5', '-1'])}", lambda: "execute as @a run " + pick(["playsound a:b", "swing", "version", "transfer x", "spectate @e[type=pig,limit=1]", "particle flame"]), lambda: f"execute in {pick(['the_nether', 'the_end'])} run {pick(['waypoint list', 'particle flame', 'playsound a:b master @a', 'waypoint modify @e[type=cow,limit=1] color red'])}"],
 "area": [
  lambda: f"clone {bpos()} {bpos()} {bpos()} {mode()}".strip(), lambda: f"clone 0 0 5 3 1 6 {n(-3, 6)} {n(0, 4)} {n(-3, 6)} {mode()}".strip(), lambda: f"clone from {pick(DIMS)} {bpos()} {bpos()} {bpos()} {mode()}".strip(), lambda: f"clone from {pick(DIMS)} 0 0 5 3 0 5 to {pick(DIMS)} {bpos()} {mode()}".strip(), lambda: f"clone {bpos()} {bpos()} to {pick(DIMS)} {bpos()} {mode()}".strip(),
  lambda: "clone -20 0 -20 20 40 20 0 0 0", lambda: "clone 0 0 0 1 1 1 127 0 127", lambda: "clone 0 0 0 1 1 1 0 319 0", lambda: f"setblock {bpos()} {pick(BLOCKS + ['oak_slab', 'oak_stairs[facing=west]', 'glass', 'oak_fence', 'water', 'chest', 'torch', 'snow[layers=8]', 'leaf_litter', 'short_grass'])}", lambda: "setblock " + bpos() + " barrel{CustomName:\"B\",Items:[{Slot:3b,id:\"minecraft:egg\",count:2}]}", lambda: f"fill {bpos()} {bpos()} {pick(BLOCKS)}",
  lambda: f"fillbiome {bpos()} {bpos()} {pick(BIOMES)}", lambda: f"fillbiome {n(-20, 0)} {n(-4, 0)} {n(-20, 0)} {n(1, 20)} {n(1, 9)} {n(1, 5)} {pick(BIOMES)} {pick(['', 'replace plains', 'replace #minecraft:is_nether', 'replace desert', 'replace #is_overworld', 'replace #a:b'])}".strip(), lambda: f"fillbiome 60 0 0 70 3 3 {pick(BIOMES)}", lambda: "fillbiome -40 0 -40 40 40 40 desert", lambda: f"execute if biome {bpos()} {pick(['plains', 'desert', '#is_nether', 'nether_wastes'])}", lambda: "fillbiome 0 0 0 200 0 0 desert",
  lambda: f"forceload add {column()}", lambda: f"forceload add {column()} {column()}", lambda: f"forceload remove {column()}", lambda: f"forceload remove {column()} {column()}", lambda: "forceload remove all", lambda: "forceload query", lambda: "forceload query", lambda: f"forceload query {column()}", lambda: "forceload add 0 0 4000 4000", lambda: f"execute in {pick(DIMS)} run forceload {pick(['add 5 5', 'query', 'remove all', 'add 1 1 -40 40'])}",
  lambda: f"spreadplayers {n(-5, 5)} {pick(['~', '0.5', '3'])} {pick(['0', '1', '3', '2.5'])} {pick(['5', '8', '4.5'])} {pick(['true', 'false'])} {ents()}", lambda: f"spreadplayers 0 0 {pick(['1', '3'])} 8 {pick(['', 'under ' + pick(['0', '3', '10', '-65', '-64', '400'])])} {pick(['true', 'false'])} {pick(['@a', '@e', '@e[type=pig]'])}".replace("  ", " "), lambda: "spreadplayers " + pick(["0 0 20 5 false @a", "0 0 0 5 false @s", "~100 0 0 5 false @a"]),
  lambda: f"team join {pick(TEAMS)} {holder()}", lambda: f"gamerule max_block_modifications {pick(['10', '32768', '100', '32768'])}"],
}
# Sprints are ended in every way.
GROUPS["ticks"] = [lambda: f"tick {pick(['query', 'freeze', 'unfreeze', 'step', 'step 5', 'step 2s', 'step stop', 'sprint 1', 'sprint 100', 'sprint 5s', 'sprint 3', 'sprint stop', 'sprint stop'])}",
  lambda: f"tick rate {pick(['20', '40.5', '1', '3', '7.7', '60', '999', '10000', '0.99', '10001', '19.999'])}", lambda: f"execute store result score #t x run tick {pick(['sprint stop', 'freeze', 'sprint 9', 'step 3', 'step stop', 'query'])}"]
# Game tests; `!hit` and `!testticks` are steps of their own.
TESTS = ["gt:" + x for x in ["pass", "pass", "fail", "fail", "log", "nostart", "starts", "noaccept", "missing", "optional", "manual", "sky", "turned", "around", "back", "flaky", "flaky_one", "slow", "nether", "end", "inline", "nowhere", "function", "function_flaky", "function_none"]] + ["gt:env_*", "gt:many/*", "gt:f*", "gt:env_time", "gt:env_rain", "gt:env_calls", "always_pass", "gt:*", "a:nothere", "*:pass"]
GROUPS["tests"] = [lambda: f"test {pick(['run', 'run', 'run', 'runmultiple', 'locate', 'verify'])} {pick(TESTS)}", lambda: f"test run {pick(TESTS)} {pick(['1', '3', '0', '-1', '2'])} {pick(['', 'true', 'false', 'false 1', 'true 2 3', 'false 3 1', 'false 0 0', 'false 4'])}".strip(), lambda: f"test runmultiple {pick(TESTS)} {pick(['1', '2', '5', '0', '-2'])}",
  lambda: "test " + pick(["runfailed", "runfailed true", "runfailed false", "runfailed 2 false", "runfailed true 1 true", "runfailed false 2 false 1 2"]), lambda: f"test {pick(['runclosest', 'runthese', 'runthat'])} {pick(['', '', '2', '3 true', '0 false'])}".strip(), lambda: "test " + pick(["resetclosest", "resetthese", "resetthat", "stop", "stop"]),
  lambda: "test " + pick(["clearthat", "clearthese", "clearall", "clearall 9", "clearall -3", "clearall 5000"]), lambda: f"test pos {pick(['', '', 'x', 'my_name'])}".strip(), lambda: f"test create {pick(['gt:pass', 'gt:turned', 'a:new', 'new', 'gt:sky'])} {pick(['', '3', '49', '2 3 4', '5 49 1', '1 1 1', '0', '48 1 1', '-2'])}".strip(),
  lambda: f"execute {pick(['positioned 3 0 9', 'as Bob at @s', 'in the_nether', 'as @e[type=pig,limit=1] at @s', 'positioned 100 0 0', 'store result score #t x', 'rotated 0 40'])} run test {pick(['runclosest', 'locate gt:*', 'create a:new 3', 'run gt:pass', 'run gt:fail 2', 'resetthese', 'clearall 20', 'pos', 'runthat', 'runfailed'])}",
  lambda: f"tp {pick(['Alice', 'Bob'])} {n(-9, 9)} {pick('012')} {n(-9, 9)} {pick(['0 0', '0 30', '45 20', '-90 10', '180 60'])}", lambda: f"data merge block {bpos()} {{data:{{test:\"{pick(['gt:pass', 'a:gone'])}\",size:[I;2,2,2],rotation:\"none\",ignore_entities:0b,status:\"cleared\"}}}}",
  lambda: f"summon pig {n(-6, 6)} 1 {n(3, 12)}", lambda: "weather " + pick(["rain", "thunder", "clear"])] + [lambda: "!hit " + pick(["accept", "accept", "accept", "fail", "fail", "log"])] * 5 + [lambda: f"!testticks {pick(['1', '2', '3', '5', '9'])}"] * 9
SETUP = {
 "tests": ["scoreboard objectives add x dummy"],
 "rules": ["scoreboard objectives add x dummy", "data merge storage a:s {a:{b:{c:5}},l:[{k:1,v:2}],n:4.7d}"],
 "items": ["scoreboard objectives add x dummy"],
 "gear": ["scoreboard objectives add x dummy", "team add red", "team join red Bob"],
 "scores": ["scoreboard objectives add x dummy", "scoreboard objectives add y trigger"], "teams": ["team add red", "bossbar add a:b \"Bar\"", "scoreboard objectives add x dummy"],
 "data": ["data merge storage a:s {a:{b:{c:5}},l:[{k:1,v:2},{k:3}],s:\"string\",n:4.7d,ia:[I;4,5,6]}", "scoreboard objectives add x dummy"],
 "execute": ["scoreboard objectives add x dummy", "scoreboard objectives add y dummy", "scoreboard players set @a x 3", "bossbar add a:b \"Bar\"", "stopwatch create a:w", "data merge storage a:s {a:{b:1},l:[1,2,3]}", "ride @e[type=armor_stand,limit=1] mount @e[type=pig,limit=1]"],
 "area": ["team add red", "team add blue", "team join red Alice", "team join blue Bob"],
 "functions": ["scoreboard objectives add x dummy", "data merge storage a:s {a:{x:\"stored\",y:\"@a\"},x:9,y:\"Bob\"}"], "chat": ["scoreboard objectives add x dummy", "team add red", "team join red Alice", "team join red Bob"],
}
FUNCTIONS = ["function a:one say one|scoreboard players add @s x 1|tellraw @a \"f\"", "function a:two function a:one|return 7|say never", "function a:macro $say $(x) and $(y)|say plain|$scoreboard players set $(y) x 4", "function a:ret return run scoreboard players set #v x 12", "function a:fail say before|return fail",
             "function a:deep execute as @a run function a:two|execute if score #v x matches 1.. run return 5|function a:nil", "function a:cond execute unless entity @e[type=cow] run return 0|return 3", "function a:fork execute as @e run scoreboard players add #n x 1|execute as @a store result score @s x run function a:ret|execute as @e run return 6", "function a:nil # nothing", "function a:bad say ok|no such command", "functiontag a:all a:one a:two a:ret", "functiontag a:none"]

GEAR = ["gear", "items"]
SETUP["world"] = ["team add red", "team join red Bob"]
def scene(group, i):
    out = [f"scene {group}{i} {seed * 1000 + i}"]
    if group in GEAR: out.append("set gear true")
    if group == "items" and i == 0: out += ["problem minecraft:item_modifier " + m for m in MODS if m[0] in "{["] + ["problem minecraft:loot_table " + t for t in TABLES if t[0] == "{"]
    out += ["player Alice 0 1.5 0 2.5 30 10 0 4", f"player Bob 0 -3.5 0 2.5 -90 0 {pick('0123')} 2", f"player Carol {pick('001')} 0.5 {pick(['0', '3', '12'])} 0.5 0 0 0 0"]
    if r.random() < 0.4: out.append("player Dave 2 5 5 5 0 0 2 0")
    out += ["entity minecraft:pig 0 4.5 0 4.5 {Tags:[\"a\",\"b\"]}", "entity minecraft:zombie 0 5.5 0 -4.5 {CustomName:\"Zed\"}", "entity minecraft:armor_stand 0 0.5 0 -4.5 {}", "entity minecraft:marker 0 0.5 0 0.5 {data:{x:1b,y:\"Alice\",b:[1,2,3]}}", "entity minecraft:cow 1 0.5 0 0.5 {}", "entity minecraft:pig 0 -20.5 0 40.5 {Health:2f}"]
    out += ["block 0 0 0 5 minecraft:stone", "block 0 1 0 5 minecraft:barrel", "block 0 2 0 5 minecraft:oak_log[axis=x]", "block 0 3 0 5 minecraft:furnace"]
    if group == "area" and r.random() < 0.6: out.append("floor 0 -6 -6 6 6 0 minecraft:stone")
    if group in GEAR:
        for who in "012": out += [f"slot {who} {k} {stack()}" for k in r.sample(SLOT, 5)]
        out.append(f"slot 4 98 {stack()}")
        if group == "items": out += ["entity minecraft:donkey 0 2.5 0 -2.5 {ChestedHorse:1b,Tame:1b}", "entity minecraft:item_frame 0 -1.5 1 -1.5 {Item:{id:\"minecraft:stone\",count:1}}", "entity minecraft:item 0 -2.5 0 3.5 {Item:{id:\"minecraft:bundle\",count:1}}"] + [f"put 1 0 5 {k} {any_stack()}" for k in r.sample(range(27), 6)]
    if group == "tests": out += ["set tests true"] + [f"block {pick('0001')} {n(-9, 9)} {pick('01')} {n(-9, 9)} minecraft:test_instance_block" for _ in range(r.randint(0, 2))]
    if group == "world":
        out.append("set world true")
        out.append("entity minecraft:mannequin 0 -2.5 0 3.5 {profile:{name:\"Doll\"}}")
        some = [x for x in PACK_LIST if r.random() < 0.8] or PACK_LIST
        out += [f"pack {a} {b} {c} {d} {e} T_{a} About" for a, b, c, d, e in some]
        used = [x[0] for x in some if r.random() < 0.5 and "experiments" not in x[2] and "_SP_" not in x[0]] or [some[0][0]]
        r.shuffle(used)
        out.append(f"packs {','.join(used)} {pick(['-', 'low,top', some[-1][0]])}")
    if group == "rules" and i == 0:
        for of, all in [("context_int_provider", INTS), ("context_float_provider", FLOATS), ("predicate", PREDICATES)]: out += [f"problem minecraft:{of} {x}" for x in all if not re.match("[a-z]", x)]
    if r.random() < 0.3: out.append("set tellops true")
    if r.random() < 0.3: out.append("set rconops true")
    if r.random() < 0.15: out.append("set forced 1")
    if r.random() < 0.1: out.append("set saves false")
    out += FUNCTIONS
    out += ["as server - " + c for c in SETUP.get(group, [])]
    for _ in range(60):
        c = pick(GROUPS[group])()
        if r.random() < 0.06: c = "gamerule " + pick(["send_command_feedback", "log_admin_commands"]) + " " + pick(["true", "false"])
        if c == "!time" or r.random() < 0.04: out.append(f"time {pick('1159')} {pick(['50', '1234', '3000'])}"); continue
        if c.startswith("!slot") or c.startswith("!put") or c.startswith("!hit") or c.startswith("!testticks"): out.append(c[1:]); continue
        who = pick(["server"] * 6 + ["0"] * 6 + ["1", "1", "2", "rcon"] + (["block"] * 4 if seed > 1 else []))
        level = "-" if r.random() < 0.85 else pick("0234")
        out.append(f"as {who} {level} {c}")
    return out

# What the random scenes never came to: short stories, each told by the server, by Alice and by a sender drawn anew for each line.
Z = "@e[type=zombie,limit=1]"
GAPS = [
 [f"attribute {Z} max_health modifier add a:m 2 add_value", f"attribute {Z} max_health modifier value get a:m 2", f"attribute {Z} max_health modifier remove a:m", f"attribute {Z} max_health modifier remove a:m",
  "bossbar add a:b \"Bar\"", "bossbar set a:b max 50", "bossbar set a:b max 50", "bossbar set a:b players @a", "bossbar get a:b players", "bossbar set a:b players Alice", "bossbar get a:b players", "bossbar set a:b players", "bossbar set a:b players", "bossbar get a:b players", "bossbar set a:b players @e[type=player,name=Nobody]"],
 ["effect give @a speed 100", "effect give @a poison 100", "effect clear @a poison", "effect clear @a poison", "effect clear @a", "effect clear @a", "effect give Bob speed 5 1", "effect clear Bob", "effect clear Bob", "effect clear", "effect give @e[type=armor_stand] speed", "effect give @e[type=marker] speed", "effect give @a speed 100 5", "effect give @a speed 10 1", "effect give Bob speed 10 1",
  "effect give @a #minecraft:nothere", "effect clear Bob speed", "effect give @a saturation", "effect clear @a speed"],
 ["scoreboard objectives list", "scoreboard objectives add t trigger", "scoreboard objectives add d dummy", "scoreboard objectives setdisplay sidebar d", "scoreboard objectives setdisplay sidebar d", "scoreboard objectives setdisplay sidebar", "scoreboard objectives setdisplay sidebar", "scoreboard players enable @a t", "trigger t", "trigger t", "scoreboard players enable @a t", "trigger t add 5", "trigger t add 5",
  "scoreboard players enable @a t", "trigger t set 3", "scoreboard players enable @a t", "trigger d", "trigger d add 2", "scoreboard players get Alice t", "execute as Bob run trigger t add -4", "scoreboard players set @a d 4", "scoreboard players display numberformat @a d blank", "scoreboard players display numberformat @a d", "scoreboard players display numberformat Bob d", "scoreboard players display name @a d \"N\"", "scoreboard players display name @a d", "scoreboard objectives list"],
 ["stopsound @a", "stopsound @a * minecraft:block.stone.break", "stopsound Alice * minecraft:block.stone.break", "stopsound @a master", "stopsound @a master minecraft:block.stone.break", "tag Alice list", "tag @a list", "tag @a add q", "tag @a add q", "tag Alice list", "tag @a add r", "tag @a list", "tag @a remove q", "tag @a remove q", "tag Bob remove r", "tag Bob list", "tag @e[type=marker] list"],
 ["team add red", "team modify red color gold", "team modify red color gold", "team modify red color reset", "team modify red color reset", "team modify red friendlyFire false", "team modify red friendlyFire false", "team modify red friendlyFire true", "team modify red friendlyFire true", "team modify red seeFriendlyInvisibles false", "team modify red seeFriendlyInvisibles false", "team modify red seeFriendlyInvisibles true", "team modify red seeFriendlyInvisibles true",
  "team modify red displayName \"N\"", "team modify red displayName \"N\"", "team modify red prefix \"p\"", "team modify red suffix \"s\"", "team modify red collisionRule never", "team modify red collisionRule never", "team modify red nametagVisibility never", "team modify red nametagVisibility never", "team modify red deathMessageVisibility never", "team modify red deathMessageVisibility never", "team empty red", "team join red @a", "team list red", "team empty red", "team empty red", "team remove red", "team list"],
 ["worldborder set 100", "worldborder set 200 10", "worldborder get", "worldborder set 50 10", "worldborder add 10 5", "worldborder add -10 5", "worldborder add 0", "worldborder set 60000000", "worldborder add 1", "worldborder center 3 3", "worldborder center 3 3", "worldborder center 40000000 0", "worldborder damage amount 1", "worldborder damage amount 1", "worldborder damage buffer 2", "worldborder damage buffer 2", "worldborder warning distance 3", "worldborder warning distance 3", "worldborder warning time 4", "worldborder warning time 4"],
 ["whitelist list", "whitelist on", "whitelist on", "whitelist add Alice", "whitelist add Alice", "whitelist add @a", "whitelist list", "whitelist remove Alice", "whitelist remove Alice", "whitelist remove @a", "whitelist list", "whitelist reload", "whitelist off", "whitelist off", "ban Bob because", "ban Bob", "banlist", "banlist players", "ban-ip 1.2.3.4 why not", "ban-ip 1.2.3.4", "banlist ips", "banlist", "pardon Bob", "pardon Bob", "pardon-ip 1.2.3.4", "pardon-ip 1.2.3.4", "pardon-ip x", "ban-ip nobody", "ban-ip Carol", "banlist ips", "op Carol", "op Carol", "deop Carol", "deop Carol"],
 ["data get block 1 0 5", "data get block 1 0 5 id", "data get block 1 0 5 x", "data get block 1 0 5 x 2.5", "data get block 0 0 5", "data merge storage a:s {n:4,l:[1,2],s:\"abc\",c:{x:1,y:2}}", "data get storage a:s nope", "data get storage a:s nope 2", "data get storage a:s l[]", "data get storage a:s l[] 2", "data get storage a:s s 2", "data get storage a:s s", "data get storage a:s l", "data get storage a:s c", "data get storage a:s n 2", "data get storage a:s", "data get entity Alice Pos[0] 10", "data get entity Alice Nope", "data remove block 1 0 5 Items", "data remove storage a:s c", "data remove storage a:s c",
  "function a:macro with storage a:s n", "function a:macro with storage a:s nope", "function a:macro with storage a:s l[]", "function a:macro with entity Alice", "function a:macro with block 1 0 5", "function a:macro {x:1,y:\"\"}", "function a:macro {x:1,y:\"a b c\"}", "function a:macro {x:1}", "function a:macro {x:1,y:[1,2]}", "execute if function a:macro run say x", "execute if function a:ret run say x", "execute unless function a:fail run say x", "schedule function a:macro 1"],
 ["ride Alice mount @e[type=pig,limit=1,sort=nearest]", "ride Alice dismount", "ride Alice dismount", "ride @e[type=armor_stand,limit=1] mount @e[type=pig,limit=1,sort=nearest]", "ride @e[type=armor_stand,limit=1] mount @e[type=pig,limit=1,sort=nearest]", "ride @e[type=armor_stand,limit=1] mount @e[type=armor_stand,limit=1]", "ride @e[type=pig,limit=1,sort=nearest] mount @e[type=armor_stand,limit=1]", "ride @e[type=pig,limit=1,sort=nearest] mount Bob", "ride @e[type=cow,limit=1] mount @e[type=pig,limit=1,sort=nearest]", "ride @e[type=armor_stand,limit=1] dismount",
  "summon pig 1 0 1 {UUID:[I;1,2,3,4]}", "summon pig 1 0 1 {UUID:[I;1,2,3,4]}", "difficulty peaceful", "difficulty peaceful", "summon zombie 1 0 1", "summon ghast", "summon pig 40000000 0 0", "summon player", "summon nope", "difficulty hard", "summon zombie 2 0 2 {}", "summon lightning_bolt 1 0 1", "execute summon pig run tag @s add new", "execute summon zombie at @s run say born"],
 ["tick rate 100", "tick query", "tick freeze", "tick query", "tick unfreeze", "tick step 3", "tick freeze", "tick step 3", "tick step stop", "tick step stop", "tick unfreeze", "tick rate 20", "tick query", "execute in the_nether run time set 5", "execute in the_nether run time query time", "execute in the_nether run time add 5", "execute in the_end run time query time", "time of the_end query minecraft:day", "time query minecraft:day", "time of overworld query minecraft:moon repetition", "time of the_end set day", "time set day", "time set day", "time set noon", "time set nope",
  "time set 400", "time set 400", "time add 1d", "time query gametime", "time pause", "time pause", "time resume", "time resume", "time rate 2", "time rate 2", "time rate 1", "time of the_end rate 3", "time of the_end pause", "time of nothere pause"],
 ["loot give Alice mine 1 0 5 mainhand", "execute as @e[type=marker] run loot give Alice mine 1 0 5 mainhand", "execute as @e[type=armor_stand] run loot give Alice mine 1 0 5 mainhand", "item replace entity @a container.0 with stone", "item replace entity @e[type=marker] container.0 with stone", "item replace entity @e[type=pig] weapon.mainhand with stone 3", "item replace block 1 0 5 container.40 with stone", "item replace block 0 0 5 container.0 with stone", "item replace block 1 0 5 container.3 with dirt 64", "item replace entity Alice container.40 from block 1 0 5 container.3", "item replace entity Alice container.1 from block 1 0 5 container.3", "item replace entity Bob weapon.offhand from entity Alice container.1",
  "clear Alice", "clear Alice", "clear @a", "clear @a dirt 0", "give @a stone 5", "clear @a stone 0", "clear @a stone 2", "clear @a", "enchant Alice sharpness", "enchant @a sharpness", "enchant @e[type=marker] sharpness"],
 ["transfer a.example", "transfer a.example 70000", "transfer a.example 25 @a", "transfer a.example 25 Bob", "transfer a.example 25 @e[type=player,name=Nobody]", "kick Bob", "kick @a out", "kick Nobody", "gamerule nope", "gamerule keep_inventory", "gamerule keep_inventory true", "gamerule keep_inventory 3", "gamerule random_tick_speed -1", "gamerule max_command_forks 3", "execute as @e as @e as @e run say x", "gamerule max_command_sequence_length 5", "function a:deep", "gamerule max_command_sequence_length 60000",
  "stopwatch create a:w", "stopwatch create a:w", "stopwatch query a:w", "stopwatch restart a:w", "stopwatch remove a:w", "stopwatch remove a:w", "stopwatch query a:w", "random reset *", "random reset a:q", "random value 1..1", "random value 5..1", "random value 1..2147483647", "random roll 1..6", "version", "seed", "list uuids", "help nope", "setidletimeout 5"],
 ["test create a:new 4 3 2", "tp Alice 3 0 5 0 60", "test pos", "test pos here", "tp Alice 0 -63 0 0 40", "test pos", "test pos it", "test runclosest", "test resetclosest", "test locate *:*", "test create gt:pass 3", "execute as Alice at @s run test runclosest", "!testticks 9", "!hit accept", "!testticks 5", "execute as Alice at @s run test runthat", "!testticks 3", "!hit fail", "!testticks 9", "execute as Alice at @s run test resetthat", "execute as Alice at @s run test clearthat", "test clearall 3", "test resetthese", "test resetclosest", "test runthese", "test clearall"],
 ["setblock 3 -64 3 bedrock", "tp Alice 3.5 -63 1.5 0 55", "test create gt:pass 3 3 3", "tp Alice 4.5 -63 3.5 0 30", "test pos", "test pos spot", "tp Alice 4.5 -61 4.5 0 90", "test pos", "test run gt:fail", "!testticks 4", "data remove block 4 -63 5 mode", "setblock 4 -63 5 air", "!testticks 5", "test run gt:pass", "!testticks 2", "setblock 5 -63 5 air", "!testticks 3", "test run gt:pass 0 true", "!testticks 5", "!hit accept", "!testticks 5", "!testticks 9", "test stop"],
 ["team add red", "team modify red color red", "team modify red prefix \"p\"", "team join red @e[type=!player]", "scoreboard objectives add x dummy", "scoreboard players set @e x 4", "team list red", "damage @e[type=marker,limit=1] 5", "damage @e[type=armor_stand,limit=1] 1", "summon item 1 0 1 {UUID:[I;1,2,3,4],Item:{id:stone}}", "summon minecart 2 0 1 {UUID:[I;1,2,3,5]}", "team join red @e[type=item]", "team join red @e[type=minecart]", "scoreboard players set @e[type=item] x 3", "damage @e[type=item,limit=1] 50", "damage @e[type=minecart,limit=1] 50",
  "team list red", "kill @e[type=marker]", "team list red", "scoreboard players get @e[type=zombie,limit=1] x", "kill @e[type=zombie,limit=1]", "team list red", "kill @e[type=armor_stand]", "summon item 1 0 1 {UUID:[I;1,2,3,6],Item:{id:stone}}", "team join red @e[type=item]", "execute in the_nether run tp @e[type=item] 0 5 0 facing entity @e[type=item,limit=1]", "execute in the_end run tp @e[type=pig] 1 2 3 facing entity @e[type=pig,limit=1] eyes", "kill @e[type=item]", "kill @e[type=pig]", "kill Alice", "team list red", "scoreboard players list"],
 ["place feature {type:\"minecraft:simple_block\",to_place:{type:\"minecraft:simple_state_provider\",state:{Name:\"minecraft:stone\"}}} 2 0 2",
  "place feature {type:\"minecraft:simple_block\",config:{to_place:{type:\"minecraft:simple_state_provider\",state:{Name:\"minecraft:stone\"}}}} 2 0 2",
  "place feature {type:\"minecraft:no_op\"} 2 0 2", "place feature {type:\"minecraft:no_op\",config:{}} 2 0 2", "place feature {} 2 0 2",
  "dialog show @a {type:\"minecraft:notice\",title:\"T\"}", "dialog show Alice {type:\"minecraft:notice\",title:{text:\"x\",bold:true}}", "dialog show @a {type:\"minecraft:notice\"}", "dialog clear @a"],
]
def gap(i):
    story, who = GAPS[i // 3], ["server", "0", None][i % 3]
    out = scene("gaps", i)
    out = out[:next(k for k, l in enumerate(out) if l.startswith("as "))]
    if "test " in story[0] + story[2]: out.append("set tests true")
    if re.match("attribute|loot", story[0]): out.insert(1, "set gear true")
    for c in story: out.append(c[1:] if c[0] == "!" else f"as {who or pick(['server', '0', '0', 'rcon', 'block', '1'])} {pick(['-', '4'])} {c}")
    return out
GROUPS["gaps"] = [lambda: "list"]

# Scenes for the running server (LIVE=1, tools/bot/replay): only what one can bring about there. Everyone keeps their own
# level, no command block speaks, time stands still, and at the end the scene asks for all it changed.
ASK = ["scoreboard objectives list", "scoreboard players list", "execute as @e run scoreboard players list @s", "scoreboard players list #fake", "scoreboard players list some.one", "team list", "execute as @a run team list red", "team list blue", "team list t3", "bossbar list",
       "data get storage a:s", "data get storage b", "data get storage a:t", "forceload query", "gamerule keep_inventory", "gamerule random_tick_speed", "worldborder get", "difficulty", "whitelist list", "banlist", "list", "stopwatch query a:w", "waypoint list"] + [
       f"execute as @a run data get entity @s {x}" for x in ["Pos", "Rotation", "Dimension", "Inventory", "equipment", "playerGameType", "XpLevel", "XpTotal", "active_effects", "Tags", "Health", "respawn", "EnderItems", "RootVehicle", "attributes"]] + [
       "execute as @e[type=!player] run data get entity @s", "execute as @a run posteffect list @s"] + [f"data get block {x} {y} {z}" for x, y, z in [(1, 0, 5), (3, 0, 5)]]
LIVE = os.environ.get("LIVE") == "1"
def live(lines):
    rows, last = [], []
    for l in lines:
        if re.match("problem |time |testticks|hit |set (tests|world)|pack", l): continue
        if l.startswith("as "):
            _, who, level, c = l.split(" ", 3)
            if who == "block": who = "rcon"
            l = f"as {who} - {c}"
        # After these the server and the recording go apart (`ENDINGS` in tools/bot/replay/unlike.mjs), so they come last.
        c = l[l.index(" - ") + 3:] if l.startswith("as ") else ""
        apart = re.search(r"@r\b|sort=random|(^|run )(spreadplayers|kick|ban|ban-ip|stop|transfer|kill|damage)\b", c) and not re.search(r"(^|run )(kill|damage) @[en]\[[^\]]*type=(?!player)", c)
        (last if apart else rows).append(l)
    # First what is told by all, then what throws people out, and what ends the server at the very end.
    last.sort(key=lambda l: 2 if re.search(r"- (.*run )?stop$", l) else 1 if re.search(r"(- |run )(kick|ban|ban-ip|transfer)\b", l) else 0)
    return rows + [f"as rcon - {c}" for c in ["gamerule send_command_feedback true"] + ASK] + last
os.makedirs(out, exist_ok=True)
count = int(os.environ.get("SCENES", "20"))
for g in os.environ.get("ONLY", " ".join(GROUPS)).split():
    r.seed(f"{seed} {g}")
    lines = []
    for i in range(3 * len(GAPS) if g == "gaps" else count): lines += (live if LIVE else list)(gap(i) if g == "gaps" else scene(g, i))
    open(f"{out}/{g}.txt", "w").write("\n".join(lines) + "\n")
    print(g, sum(l.startswith("as ") for l in lines))
