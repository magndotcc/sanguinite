"""Cases for Drops.java: python3 drops.py REGISTRIES.json > drops_in.txt. Every kind of living thing with random gear, chances and
bags, killed by nobody, by mobs and by players with and without looting."""
import json, random, sys
r = random.Random(20261224)
kinds = [k for k in json.load(open(sys.argv[1]))["minecraft:entity_type"]["entries"] if k not in ("minecraft:player", "minecraft:armor_stand", "minecraft:mannequin", "minecraft:ender_dragon")]
SLOTS = ["mainhand", "offhand", "feet", "legs", "chest", "head", "body", "saddle"]
CHANCES = [None, None, None, "0.0f", "0.05f", "0.5f", "1.0f", "1.001f", "2.0f", "2.0f", "100.0f", "0.999f"]
ITEMS = {
    "mainhand": ["iron_sword", "bow", "trident", "crossbow", "stick", "golden_axe", "sweet_berries", "wind_charge", "egg", "golden_pickaxe"],
    "offhand": ["shield", "totem_of_undying", "torch", "nautilus_shell", "tipped_arrow", "gold_ingot"],
    "feet": ["iron_boots", "leather_boots", "golden_boots"], "legs": ["diamond_leggings", "golden_leggings"],
    "chest": ["elytra", "netherite_chestplate", "chainmail_chestplate"], "head": ["carved_pumpkin", "turtle_helmet", "leather_helmet", "zombie_head", "white_banner"],
    "body": ["iron_horse_armor", "wolf_armor", "white_carpet", "white_harness", "leather_horse_armor"], "saddle": ["saddle"],
}
STACKS = {"stick", "torch", "sweet_berries", "egg", "wind_charge", "tipped_arrow", "gold_ingot", "nautilus_shell", "white_carpet"}

def item(name, slot=None):
    parts = []
    c = []
    if name not in STACKS:
        ench = []
        if r.random() < 0.18: ench.append('"minecraft:vanishing_curse":1')
        if r.random() < 0.15: ench.append('"minecraft:binding_curse":1')
        if r.random() < 0.15: ench.append('"minecraft:unbreaking":%d' % r.randint(1, 3))
        if ench: c.append('"minecraft:enchantments":{%s}' % ",".join(ench))
        if r.random() < 0.3 and name not in ("saddle", "carved_pumpkin", "zombie_head", "white_banner", "totem_of_undying", "white_harness", "iron_horse_armor", "leather_horse_armor"):
            c.append('"minecraft:damage":%d' % r.randint(1, 60))
        if r.random() < 0.05: c.append('"minecraft:unbreakable":{}')
    if r.random() < 0.15: c.append('"minecraft:custom_name":"Old thing %d"' % r.randint(1, 9))
    if slot is not None: parts.append("Slot:%db" % slot)
    parts += ['id:"minecraft:%s"' % name, "count:%d" % (r.randint(1, 16) if name in STACKS else 1)]
    if c: parts.append("components:{%s}" % ",".join(c))
    return "{%s}" % ",".join(parts)

LOADS = ["diamond", "stick", "iron_sword", "torch", "saddle", "apple", "chest"]
def mob(kind, n):
    k = kind[10:]
    out = ['id:"%s"' % kind, "Pos:[0.5d,61.0d,0.5d]", 'DeathLootTable:"minecraft:empty"']
    worn = [s for s in SLOTS if r.random() < 0.55]
    if n == 0: worn = SLOTS
    if worn: out.append("equipment:{%s}" % ",".join('%s:%s' % (s, item(r.choice(ITEMS[s]))) for s in worn))
    chances = [(s, r.choice(CHANCES)) for s in SLOTS]
    chances = ["%s:%s" % (s, c) for s, c in chances if c]
    if chances: out.append("drop_chances:{%s}" % ",".join(chances))
    if r.random() < 0.25: out.append(r.choice(["Age:-5000", "IsBaby:1b"]))
    if k in ("donkey", "mule", "llama", "trader_llama"):
        if k.endswith("llama"): out.append("Strength:%d" % r.randint(1, 5))
        if r.random() < 0.75:
            out.append("ChestedHorse:1b")
            out.append("Items:[%s]" % ",".join(item(r.choice(LOADS), slot) for slot in range(15) if r.random() < 0.3))
    if k in ("horse", "donkey", "mule", "wolf", "cat"): out.append("Tame:%db" % r.randint(0, 1))
    if k in ("piglin", "pillager", "villager", "allay", "wandering_trader") and r.random() < 0.8:
        room = {"piglin": 8, "allay": 1, "pillager": 5}.get(k, 8)
        out.append("Inventory:[%s]" % ",".join(item(r.choice(LOADS)) for _ in range(r.randint(1, room))))
    if k == "chicken" and r.random() < 0.4: out.append("IsChickenJockey:1b")
    if k in ("slime", "magma_cube"): out.append("Size:%d" % r.randint(0, 3))
    return "{%s}" % ",".join(out)

n = 0
for kind in kinds:
    for i in range(36):
        killer = r.choice(["-", "player", "player", "player", "minecraft:zombie", "minecraft:skeleton"])
        # A zombie makes a zombie villager of it, by the level's chance: those have tests of their own.
        if kind == "minecraft:villager" and killer == "minecraft:zombie": killer = "minecraft:skeleton"
        weapon = "-"
        if killer != "-" and r.random() < 0.7:
            level = r.choice([1, 2, 3, 3, 5, 255])
            weapon = '{id:"minecraft:diamond_sword",count:1,components:{"minecraft:enchantments":{"minecraft:looting":%d}}}' % level
        hit = "1" if killer == "player" and r.random() < 0.95 or killer != "player" and r.random() < 0.3 else "0"
        print("\t".join([str(n), str(1000 + n * 7919), "0" if r.random() < 0.12 else "1", killer, weapon, hit, mob(kind, i)]))
        n += 1
