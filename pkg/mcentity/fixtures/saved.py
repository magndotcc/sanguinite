"""Writes scenarios/saved.txt: one or two of every kind of mob without a brain, wild, owned, angry, hurt or in love,
are saved and loaded again in the middle of what they do. Usage: python3 -I saved.py > scenarios/saved.txt"""
LAND = """bat bee bogged cat cave_spider chicken cow creeper donkey enderman endermite evoker fox ghast blaze horse husk
illusioner iron_golem llama magma_cube mooshroom mule ocelot panda parched parrot phantom pig pillager polar_bear rabbit ravager sheep
silverfish skeleton skeleton_horse slime snow_golem spider stray strider sulfur_cube trader_llama vex vindicator wandering_trader witch
wither_skeleton wolf zombie zombie_horse zombie_villager zombified_piglin frostbite shulker""".split()
WATER = "cod salmon tropical_fish pufferfish squid glow_squid dolphin turtle drowned guardian elder_guardian".split()
MORE = {
    "wolf": [("pet", "owner=1", ""), ("sitting", "owner=1 call=setOrderedToSit,1", "")],
    "cat": [("pet", "owner=1", "")], "parrot": [("pet", "owner=1", "")],
    "fox": [("snowy", "fox=1 trust=1", "")], "rabbit": [("killer", "kind=99", "")], "horse": [("tame", "owner=1", "")],
    "panda": [("weak", "gene=5,5", ""), ("cross", "gene=6,6", "")], "zombie_villager": [("cured", "cure=400", "")], "skeleton": [("armed", "equip=mainhand,bow", "")],
}
print("# Made by saved.py: do not change it by hand.")
seed = 71000


def scene(name, kind, words, water, k):
    global seed
    seed += 7
    print(f"case {name} {seed}\nworld data=1 fresh=1 time={1000 + k} light=7")
    print("fill -20 60 -20 20 60 20 grass_block")
    if water:
        print("fill -12 53 -12 12 60 12 stone\nfill -11 54 -11 11 60 11 water\nfill -11 53 -11 11 53 11 sand")
    else:
        print("fill 6 61 -4 6 62 6 stone\nfill -5 61 7 3 61 7 short_grass\nfill -9 60 -9 -7 60 -7 water")
    y = 57 if water else 61
    print(f"player 7.5 {y + 1 if water else 61} 9.5 180")
    print(f"spawn {kind} 0.5 {y} 0.5 {k * 37 % 360} {words}".rstrip())
    print(f"spawn {kind} 3.5 {y} -2.5 {k * 91 % 360} {'baby ' if k % 2 else ''}{words}".rstrip())
    print("tick 60\nsave 2\ntick 40\nhurt 3 player_attack 2 1\ntick 7\nsave 2 3\ntick 60\nhurt 2 in_fire 1\ntick 3\nsave 3 2\nrun 140 10\nsave 2\ntick 30")


for k, kind in enumerate(LAND + WATER):
    scene(kind, kind, "", kind in WATER, k)
    for name, words, _ in MORE.get(kind, []):
        scene(f"{kind}_{name}", kind, words, False, k)
