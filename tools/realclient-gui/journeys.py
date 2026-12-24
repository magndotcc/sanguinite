"""Scenes about portals, loads carried by animals and carts, dialogs, structure blocks, the dragon and a second real client,
for scenes.py (`t` is that module). They need DIR/names.json."""
import math, os, re, subprocess, sys, time
import battle, hands, realms, wild

t = None
IN_END = "execute in minecraft:the_end"


def back(seconds=4):
    """Home to the platform, from wherever."""
    t.con(f"gamemode spectator {t.N}", 0.05)
    t.con(f"execute in minecraft:overworld run tp {t.N} 8.5 151 12.5")
    time.sleep(seconds)


# ---- portals

def gate():
    """Lights a portal, walks through it, steps out, and walks back."""
    hands.stage()
    t.con("fill 14 151 4 17 155 4 obsidian", 0.05)
    t.con("fill 15 152 4 16 154 4 air", 0.05)
    t.con("fill 14 151 3 17 155 3 stone", 0.05)  # one stays standing in it
    t.con("fill 14 151 5 17 151 6 stone", 0.05)  # no jump needed
    hands.get("flint_and_steel")
    hands.face(15.5, 152, 4.5, at=(15.5, 6.5), feet=152)
    t.play("shot g0-before-lighting; click right; wait 0.6; shot g0-lit")
    t.need("the portal is lit by hand", t.ask("block 15 152 4 nether_portal"), (t.last("put"), t.have("flint_and_steel"), t.con("data get entity " + t.N + " SelectedItem", 0.1)[-160:]))
    t.tp(15.5, 152, 6.5, 180, 0)
    mark, began = t.poll(), time.time()
    t.play("down w; wait 0.9; up w; shot a0-in-portal")
    f = t.wait(mark, "respawn", 20, lambda f: f["dim"].endswith("the_nether"))
    t.need("walking in leads to the Nether", f, "no other dimension within 20 s")
    t.check("after 4 seconds in it", 3.5 < f["t"] / 1000 - began < 9, f"{f['t'] / 1000 - began:.1f} s")
    time.sleep(4)
    t.play("shot a1-nether-side")
    t.told("a portal stands there", "block ~ ~ ~ nether_portal", f"at {t.N}")
    left = None
    for go, come in (("w", "s"), ("s", "w"), ("a", "d"), ("d", "a")):
        t.play(f"down {go}; wait 0.45; up {go}; wait 1.2")
        if t.ask(f"block ~ ~ ~ nether_portal", f"at {t.N}") is False:
            left = come
            break
    t.need("the player steps out", left, "still in the portal after a step to each side")
    mark = t.poll()
    t.play(f"down {left}; wait 0.45; up {left}")
    f = t.wait(mark, "respawn", 14, lambda f: f["dim"].endswith("overworld"))
    if t.check("walking in again leads back", f, "no other dimension within 14 s"):
        p = t.wait(mark, "put", 3)
        t.check("out of the same portal", p and math.dist((p["x"], p["z"]), (16, 4.5)) < 3 and abs(p["y"] - 152) < 2, p)
        time.sleep(2)
        t.play("shot a2-back")
    back()


def ferry():
    """Through a Nether portal: a pig, a thing dropped, a cart with a pig in it, and the player in a boat with a pig."""
    hands.stage()
    t.con("fill 14 151 4 17 155 4 obsidian", 0.05)
    t.con("fill 15 152 4 16 154 4 air", 0.05)
    t.con("fill 14 151 3 17 155 3 stone", 0.05)
    t.con("fill 13 151 5 18 151 11 stone", 0.05)
    hands.get("flint_and_steel")
    hands.face(15.5, 152, 4.5, at=(15.5, 6.5), feet=152)
    t.play("click right; wait 0.6")
    t.need("the portal is lit", t.ask("block 15 152 4 nether_portal"))
    there = "in minecraft:the_nether"
    near = "x=2,y=100,z=0,distance=..200"
    for what, more, who in (("pig", '{Tags:["alone"]}', "type=pig,tag=alone"),
                            ("item", '{Tags:["thing"],Item:{id:"minecraft:emerald",count:7}}', "type=item,tag=thing"),
                            ("minecart", '{Tags:["cart"],Passengers:[{id:"minecraft:pig",Tags:["rider"]}]}', "type=minecart,tag=cart")):
        t.con(f"summon {what} 15.5 152 4.5 {more}", 0.05)
        t.told(f"a {what} goes through", f"entity @e[{who},{near}]", there, seconds=22)
    t.told("the cart's pig comes along", f"entity @e[type=pig,tag=rider,{near}]", there, seconds=2)
    t.told("and still sits in it", "entity @s", f"{there} as @e[type=pig,tag=rider,{near}] on vehicle", seconds=1)
    t.check("nothing stays behind", t.ask_or_none("entity @e[type=!player,x=15.5,y=152,z=4.5,distance=..6]") is False, "something still stands at the portal")
    t.con('summon oak_boat 16.0 152 8.0 {Tags:["ferry"],Rotation:[180f,0f],Passengers:[{id:"minecraft:pig",Tags:["guest"]}]}', 0.3)
    hands.face(16, 152.3, 8.6, at=(16, 10.6), feet=152)
    mark = t.poll()
    t.play("click right; wait 0.6; shot d1-in-boat")
    t.need("the player sits in the boat with the pig", t.wait(mark, "riders", 1, lambda f: len(f["ids"]) == 2 and t.me() in f["ids"]), t.since(mark, "riders"))
    mark = t.poll()
    for _ in range(6):
        t.play("down w; wait 1.8; up w")
        if t.wait(mark, "respawn", 1.2):
            break
    t.need("rowing in leads to the Nether", t.wait(mark, "respawn", 8, lambda f: f["dim"].endswith("the_nether")), t.last("vehicle"))
    time.sleep(4)
    t.play("shot d2-boat-in-nether")
    t.check("the client is told who sits in the boat", t.wait(mark, "riders", 1, lambda f: len(f["ids"]) == 2 and t.me() in f["ids"]), t.since(mark, "riders"))
    t.told("the server has both in it", "entity @s[tag=ferry]", f"as {t.N} on vehicle")
    t.told("the pig too", "entity @s[tag=ferry]", "as @e[type=pig,tag=guest] on vehicle")
    mark = t.poll()
    t.play("tap shift 0.3; wait 0.8")
    t.check("the player can get out", t.wait(mark, "riders", 1, lambda f: t.me() not in f["ids"]))
    t.con("kill @e[type=!player]", 0.05)
    back()


def strong():
    """An End portal: the last eye put in by hand, then in by a jump."""
    hands.stage()
    for x, z, way in [(x, 8, "south") for x in (9, 10, 11)] + [(x, 12, "north") for x in (9, 10, 11)] + [(8, z, "east") for z in (9, 10, 11)] + [(12, z, "west") for z in (9, 10, 11)]:
        t.con(f"setblock {x} 151 {z} end_portal_frame[facing={way},eye={'false' if (x, z) == (10, 12) else 'true'}]", 0.03)
    hands.get("ender_eye")
    hands.face(10.5, 151.8, 12.5, at=(10.5, 14.5))
    t.play("click right; wait 0.6; shot a3-end-portal")
    if not t.check("the twelfth eye opens the portal", t.ask("block 10 151 10 end_portal"), "no portal, laid by command instead"):
        t.con("fill 9 151 9 11 151 11 end_portal")
    t.con("fill 9 150 9 11 150 11 stone", 0.05)
    t.tp(10.5, 151, 14.5, 180, 0)
    mark = t.poll()
    t.play("down w; wait 0.1; down space; wait 1.3; up w space")
    t.need("jumping in leads to the End", t.wait(mark, "respawn", 12, lambda f: f["dim"].endswith("the_end")))
    p = t.wait(mark, "put", 4)
    t.check("onto the platform", p and math.dist((p["x"], p["z"]), (100.5, 0.5)) < 1 and 48 < p["y"] < 51, p)
    time.sleep(3)
    t.told("the platform is of obsidian", "block 100 48 0 obsidian", "in minecraft:the_end")
    t.play("shot a4-end")
    back()


# ---- loads

def loads():
    """What was put by hand into a chest minecart and a donkey, and onto a horse, over a restart."""
    hands.stage()
    at = {"chest_minecart": 5.5, "donkey": 10.5, "horse": 15.5}
    battle.one("chest_minecart", at["chest_minecart"], 8.5)
    battle.one("donkey", at["donkey"], 8.5, "{Tame:1b,ChestedHorse:1b,NoAI:1b,PersistenceRequired:1b}")
    battle.one("horse", at["horse"], 8.5, "{Tame:1b,NoAI:1b,PersistenceRequired:1b}")
    held = {}

    def opened(kind, shot):
        hands.face(at[kind], 151.5 if "cart" in kind else 152, 8.5, at=(at[kind], 6.6))
        mark = t.poll()
        t.play(f"{'' if 'cart' in kind else 'down shift; wait 0.2; '}click right; wait 0.7; up shift; shot {shot}")
        return mark if t.wait(mark, "open", 0.5) or t.wait(mark, "mount", 0.5) else None

    for kind, item, n in (("chest_minecart", "coal", 21), ("donkey", "wheat", 33), ("horse", "saddle", 1)):
        t.con(f"clear {t.N}", 0.2)
        t.give(item, n)
        if not t.check(f"the {kind} opens its window", opened(kind, f"a5-{kind}"), "neither open_screen nor mount_screen_open"):
            t.play("up shift")
            continue
        y = 508 if "cart" in kind else 494
        t.play(f"at {480 + 36 * t.slot(item)} {y}; wait 0.2; down shift; wait 0.1; click; wait 0.1; up shift; wait 0.4; shot a6-{kind}; tap esc; wait 0.4")
        # the client moves it by itself and is told nothing, so the server is asked
        if t.check(f"{item} goes into it", t.ask_or_none(f"items entity {t.N} container.* {item}") is False, "the player still has it"):
            held[kind] = (item, n)
    t.bounce()
    time.sleep(3)
    for kind, (item, n) in held.items():
        mark = opened(kind, f"a7-{kind}-after")
        t.check(f"the {kind} still has its {item}", mark and t.wait(mark, "box", 1, id=t.ITEM[item], n=n), mark and t.since(mark, "box")[:3])
        mark and t.play("tap esc; wait 0.4")  # without a window it would open the pause menu


# ---- dialogs and structure blocks

def dialogs():
    """A notice, a question and one with a field to fill in; pressed with the mouse. They use /trigger: chat commands such as /me
    are refused by the client itself when a dialog asks for them."""
    hands.stage()
    t.con("scoreboard objectives add tour trigger", 0.05)

    def show(rest):
        t.con(f"scoreboard players set {t.N} tour 0", 0.05)
        t.con(f"scoreboard players enable {t.N} tour", 0.05)
        mark = t.poll()
        said = t.con(f"dialog show {t.N} {{{rest}}}", 0.4)
        return t.wait(mark, "dialog", 1), said.strip()[-160:]

    act = lambda n: f'{{type:"minecraft:run_command",command:"trigger tour set {n}"}}'
    seen, said = show(f'type:"minecraft:notice",title:"Tour",body:{{type:"minecraft:plain_message",contents:"Is this seen?"}},action:{{label:"Yes",action:{act(1)}}}')
    if not t.check("a notice is shown", seen, said):
        return
    t.play("wait 0.5; shot b0-notice; at 640 672; wait 0.1; click; wait 0.6; shot b1-notice-pressed")
    t.told("its button runs the command", f"score {t.N} tour matches 1")
    show(f'type:"minecraft:confirmation",title:"Choose",yes:{{label:"Yes",action:{act(2)}}},no:{{label:"No",action:{act(3)}}}')
    t.play("wait 0.5; shot b2-question; at 794 672; wait 0.1; click; wait 0.6")
    t.told("the second button of a question", f"score {t.N} tour matches 3")
    show('type:"minecraft:notice",title:"Number",inputs:[{type:"minecraft:text",key:"word",label:"Number"}],action:{label:"Go",action:{type:"minecraft:dynamic/run_command",template:"trigger tour set $(word)"}}')
    t.play("wait 0.5; at 640 188; wait 0.1; click; wait 0.2; text 47; wait 0.2; shot b3-field; at 640 672; wait 0.1; click; wait 0.6")
    t.told("a filled in field comes along", f"score {t.N} tour matches 47")
    show('type:"minecraft:notice",title:"Gone"')
    mark = t.poll()
    t.con(f"dialog clear {t.N}")
    t.check("a dialog can be taken away", t.wait(mark, "undialog", 1))
    mark = t.poll()
    t.play("wait 0.3; shot b4-cleared; down w; wait 0.4; up w; wait 0.2")
    t.check("the player can walk again", len({f["z"] for f in t.since(mark, "at")}) > 2, "a window still stands in the way")


def structures():
    """Saves a little house with one structure block and loads it with another, by their windows, which close themselves."""
    hands.stage("creative")
    t.con(f"op {t.N}")
    t.con("fill 5 151 9 7 152 11 oak_planks hollow", 0.05)
    t.con("setblock 6 153 10 gold_block", 0.05)
    t.con('setblock 4 151 8 structure_block[mode=save]{name:"tour:hut",mode:"SAVE",posX:1,posY:0,posZ:1,sizeX:3,sizeY:3,sizeZ:3}', 0.05)
    t.con('setblock 13 151 8 structure_block[mode=load]{name:"tour:hut",mode:"LOAD",posX:1,posY:0,posZ:1,sizeX:3,sizeY:3,sizeZ:3}', 0.05)
    hands.face(4.5, 151.5, 8.5, at=(4.5, 6.3))
    mark = t.poll()
    t.play("click right; wait 0.8; shot b5-structure-save; at 897 405; click; wait 0.8; shot b6-saved")
    t.check("saving is confirmed", any("structure_block.save_success" in x or "saved" in x.lower() for x in realms.chats(mark)), realms.chats(mark)[-2:])
    hands.face(13.5, 151.5, 8.5, at=(13.5, 6.3))
    mark = t.poll()
    t.play("click right; wait 0.8; shot b7-structure-load; at 897 405; click; wait 0.8")
    if not t.ask("block 15 153 10 gold_block"):  # the first press may only show how big it is
        t.play("click right; wait 0.8; at 897 405; click; wait 0.8")
    t.told("the house stands again", "block 15 153 10 gold_block")
    t.told("with its walls", "block 14 151 9 oak_planks")
    t.play("shot b8-loaded")


# ---- the dragon

def dragon():
    """The fight to its end: bar, crystals, death, experience, exit portal, egg, credits and the way home. In a world of its own."""
    hands.items()
    t.con("difficulty normal", 0.05)
    t.con(f"gamemode creative {t.N}", 0.05)
    begin = t.poll()
    t.con(f"{IN_END} run tp {t.N} 100 50 0 90 0")
    t.need("the client goes to the End", t.wait(begin, "respawn", 8, lambda f: f["dim"].endswith("the_end")))
    time.sleep(3)
    t.con(f"{IN_END} positioned 20 0 0 positioned over motion_blocking run tp {t.N} ~ ~1 ~ 90 -15")
    if not t.check("the dragon is there", t.wait(begin, "add", 20, name="ender_dragon"), "none within 20 s"):
        return back()
    t.check("with its bar", t.wait(begin, "boss", 3, op=0))
    t.check("and ten crystals", len({f["id"] for f in t.since(begin, "add", name="end_crystal")}) == 10, len(t.since(begin, "add", name="end_crystal")))
    time.sleep(3)
    m = wild.mobs(["ender_dragon"])
    t.check("it flies about", m and m[0]["way"] > 15, m and round(m[0]["way"], 1))
    if m:  # looks at it
        p = t.last("at") or t.last("put")
        dx, dy, dz = m[0]["x"] - p["x"], m[0]["y"] - p["y"], m[0]["z"] - p["z"]
        t.play(f"con execute as {t.N} at @s facing entity @e[type=ender_dragon,limit=1] eyes run tp @s ~ ~ ~ ~ ~; wait 0.4; shot b9-dragon")
    t.con("kill @e[type=end_crystal]")
    t.check("the crystals go", t.wait(begin, "gone", 3, lambda f: "end_crystal" in f["types"]))
    mark = t.poll()
    t.con(f"damage @e[type=ender_dragon,limit=1] 100 minecraft:player_attack by {t.N}")
    f = t.wait(mark, "boss", 2, op=2)
    t.check("a hit shows in the bar", f and 0.5 < f["left"] < 1, f)
    t.con(f"damage @e[type=ender_dragon,limit=1] 2000 minecraft:player_attack by {t.N}")
    t.play("wait 1; shot c0-dying")
    gone = t.wait(mark, "gone", 75, lambda f: "ender_dragon" in f["types"])
    if not t.check("it flies home and dies", gone, "still there after 75 s"):
        return back()
    t.play("shot c1-dead")
    t.check("its death is heard everywhere", t.wait(mark, "level", 1, event=1028))
    t.check("it leaves much experience", len(t.since(mark, "add", name="experience_orb")) >= 10, len(t.since(mark, "add", name="experience_orb")))
    t.check("the bar goes", t.wait(mark, "boss", 3, op=1))
    y = next((y for y in range(50, 80) if t.ask_or_none(f"block 1 {y} 0 end_portal", "in minecraft:the_end")), None)
    if not t.check("the exit portal opens", y, "no end_portal at x 1, z 0"):
        return back()
    t.told("the egg is on top", f"block 0 {y + 4} 0 dragon_egg", "in minecraft:the_end")
    gateways()
    t.con(f"gamemode survival {t.N}", 0.05)
    mark = t.poll()
    t.con(f"{IN_END} run tp {t.N} 1.5 {y + 1.5} 0.5 0 0")
    t.check("the credits come", t.wait(mark, "game", 5, event=4))
    t.play("wait 3; shot c2-credits; tap esc; wait 1.5")
    if not t.since(mark, "respawn"):
        t.play("tap esc; wait 1.5")
    t.check("and lead home", t.wait(mark, "respawn", 5, lambda f: f["dim"].endswith("overworld")), "no way back to the overworld")
    time.sleep(3)
    t.play("shot c3-home")
    back()


def gateways():
    ring = [(math.floor(96 * math.cos(2 * (-math.pi + math.pi / 20 * k))), math.floor(96 * math.sin(2 * (-math.pi + math.pi / 20 * k)))) for k in range(20)]
    n = sum(bool(t.ask_or_none(f"block {x} 75 {z} end_gateway", "in minecraft:the_end")) for x, z in ring)
    t.check("a gateway stands", n, "none of the 20 places at y 75 holds an end_gateway")


def again():
    """After `dragon`, in the same world: four crystals put on the exit portal by hand bring it back, and the server keeps its pace."""
    hands.items()
    t.con(f"gamemode creative {t.N}", 0.05)
    t.con(f"{IN_END} run tp {t.N} 0.5 90 8.5")
    time.sleep(5)
    y = next((y for y in range(50, 80) if t.ask_or_none(f"block 1 {y} 0 end_portal", "in minecraft:the_end")), None)
    t.need("the exit portal is open", y)
    gateways()
    t.con("kill @e[type=end_crystal]", 0.1)
    for a, b in ((4, 0), (0, 4), (-4, 0), (0, -4)):  # the ground may be higher than the rim
        t.con(f"{IN_END} run fill {a} {y + 1} {b} {a * 7 // 4} {y + 3} {b * 7 // 4} air", 0.05)
        t.con(f"{IN_END} run fill {a // 4 * 3} {y + 1} {b // 4 * 3} {a} {y + 2} {b} air", 0.05)
    t.con("kill @e[type=experience_orb]", 0.1)  # nothing may lie where a crystal is put, not even an orb
    t.con(f"clear {t.N}", 0.1)
    t.give("end_crystal", 4)
    t.hold("end_crystal")
    begin = t.poll()
    for k, (x, z) in enumerate(((3, 0), (0, 3), (-3, 0), (0, -3))):
        px, pz = x * 2, z * 2
        t.con(f"{IN_END} run fill {px} {y} {pz} {px} {y} {pz} end_stone", 0.05)
        t.con(f"{IN_END} run fill {px} {y + 1} {pz} {px} {y + 2} {pz} air", 0.05)
        yaw = math.degrees(math.atan2(px - x, z - pz))
        t.con(f"{IN_END} run tp {t.N} {px + 0.5} {y + 1} {pz + 0.5} {yaw:.0f} {math.degrees(math.atan2(hands.EYE, 3)):.0f}", 0.9)
        mark = t.poll()
        t.play(f"shot c{4 + k}-crystal-{k}; click right; wait 0.5")
        t.check(f"crystal {k + 1} stands", t.wait(mark, "add", 1, name="end_crystal"),
                f"on the rim at {x} {y} {z}: bedrock {t.ask_or_none(f'block {x} {y} {z} bedrock', 'in minecraft:the_end')}, air above {t.ask_or_none(f'block {x} {y + 1} {z} air', 'in minecraft:the_end')}")
        if k == 2:
            t.check("three crystals do nothing", t.ask(f"block 1 {y} 0 end_portal", "in minecraft:the_end"))
    t.play("shot c8-four-crystals")
    t.need("the fourth begins it: the exit portal closes", t.ask(f"block 1 {y} 0 air", "in minecraft:the_end", 3), "still open")
    t.con(f"{IN_END} run setblock 42 99 0 obsidian", 0.05)
    t.con(f"{IN_END} run tp {t.N} 42.5 100 0.5 90 10", 0.05)
    growl = t.poll()
    slow, was = [], None
    mark, end = t.poll(), time.time() + 45
    while time.time() < end and not t.since(mark, "add", name="ender_dragon"):
        said, now = t.con("time query gametime", 0.05), time.time()
        n = [int(x) for x in "".join(c if c.isdigit() else " " for c in said.rsplit("]:", 1)[-1]).split()]
        if n and was:
            slow.append((n[-1] - was[0]) / (now - was[1]))
        was = (n[-1], now) if n else was
        time.sleep(2.5)
        if len(slow) == 5:
            t.rc("shot", "c9-pillars")
    t.check("the dragon is back", t.since(mark, "add", name="ender_dragon"), "none within 45 s")
    t.check("it growls from above", t.since(growl, "level", event=3001))  # sent within 64 blocks of 0 128 0
    t.check("the server keeps its pace", slow and min(slow) > 18, f"ticks a second: {[round(x, 1) for x in slow]}")
    t.check("its bar is back", t.wait(mark, "boss", 3, op=0))
    time.sleep(2)
    t.check("the pillars have crystals again", len([m for m in wild.mobs(["end_crystal"]) if m["y"] > 72]) == 10, len(wild.mobs(["end_crystal"])))
    t.play("shot d0-dragon-back")
    back()


def beast():
    """The dragon by the server's word: x, y, z, yaw, health and phase."""
    one = "@e[type=ender_dragon,limit=1]"

    def num(path):
        for _ in range(3):  # another line of the log may come first
            said = t.con(f"data get entity {one} {path}", 0.05).partition("entity data:")[2].partition("\n")[0]
            if said:
                break
        return [float(x) for x in re.findall(r"-?\d+\.?\d*(?:E-?\d+)?", said)]

    pos, turn, left, phase = num("Pos"), num("Rotation"), num("Health"), num("DragonPhase")
    if not (len(pos) == 3 and turn and left):
        raise t.Broken("there is no dragon")
    return dict(x=pos[0], y=pos[1], z=pos[2], yaw=math.radians(turn[0]), hp=left[0], phase=int(phase[0]) if phase else None)


def facing(point, at, feet, settle=0.25):
    """In the End: stands on a block of obsidian and looks at a point."""
    x, z = math.floor(at[0]) + 0.5, math.floor(at[1]) + 0.5
    dx, dy, dz = point[0] - x, point[1] - feet - hands.EYE, point[2] - z
    t.con(f"{IN_END} run setblock {math.floor(x)} {feet - 1} {math.floor(z)} obsidian", 0.05)
    t.con(f"{IN_END} run tp {t.N} {x} {feet} {z} {math.degrees(math.atan2(-dx, dz)):.1f} {-math.degrees(math.atan2(dy, math.hypot(dx, dz))):.1f}", settle)


def parts(d):
    """Middle of the head and of the body, the head's way and the way to the side (it flies with its head where others have their back)."""
    way = (math.sin(d["yaw"]), -math.cos(d["yaw"]))
    return (d["x"] + 6.5 * way[0], d["y"] - 0.5, d["z"] + 6.5 * way[1]), (d["x"] + 0.5 * way[0], d["y"] + 1.2, d["z"] + 0.5 * way[1]), way, (-way[1], way[0])


def strike(name, part, bow, reach, shot, tries):
    """Tries at a part that may move. Health and bar must both go down, and by as much as that part allows."""
    mark, before = t.poll(), beast()["hp"]
    for _ in range(tries):
        if bow:  # arrows bounce off it while it sits, and hovering it flies up to 16 blocks a second: so time stands still while one aims
            lands()
            t.con("tick freeze", 0.2)
        d = beast()
        head, body, way, side = parts(d)
        point, go, off = (head, way, reach) if part == "head" else (body, side, reach + 2.6)
        facing((point[0], point[1] + (0.2 if bow else 0), point[2]), (point[0] + go[0] * off, point[2] + go[1] * off), math.floor(point[1] - 1.2), 0.3 if bow else 0.25)
        if bow:
            t.play("hold right; wait 1.2; release right; wait 0.2")
            t.con(f"data merge entity {DRAGON} {{Motion:[0.0d,0.0d,0.0d],DragonPhase:10}}", 0.05)
            t.con("tick step 4", 0.6)
            t.con("tick unfreeze", 0.1)
        else:
            t.play("click; wait 0.7")
        if beast()["hp"] < before:
            break
    t.rc("shot", shot)
    after = beast()
    bar, lost = t.since(mark, "boss", op=2), before - after["hp"]
    t.check(f"{name}: its health goes down", lost > 0, f"{before} before and after, phase {after['phase']}")
    whole, quarter = 5.9 < lost < 12, 2.4 < lost < 4  # head and neck take all of it, the rest a quarter and one more
    t.check(f"{name}: by what a part allows", whole or quarter if bow else whole if part == "head" else quarter, f"{lost:.2f}")  # an arrow may meet another part
    t.check(f"{name}: the bar too", bar and bar[-1]["left"] < before / 200 + 0.001, [f["left"] for f in bar[-3:]])
    print(f"        {before:.2f} -> {after['hp']:.2f}, phase {after['phase']}", flush=True)


DRAGON = "@e[type=ender_dragon,limit=1]"


def lands():
    """Sends the dragon to its perch; with only a creative player about it leaves again after 5 seconds."""
    t.con(f"data merge entity {DRAGON} {{DragonPhase:2}}", 0.05)
    end = time.time() + 45
    while time.time() < end:
        d = beast()
        if d["phase"] in (5, 6, 7) and math.hypot(d["x"], d["z"]) < 6:
            return
        time.sleep(0.2)
    raise t.Broken("it does not land on the portal")


def slay():
    """After `again`, with the dragon alive: a crystal by the bow, then the dragon itself by bow and sword, on head and body."""
    hands.items()
    t.con(f"gamemode creative {t.N}", 0.05)
    mark = t.poll()
    t.con(f"{IN_END} run tp {t.N} 20.5 90 0.5", 0.05)
    t.wait(mark, "respawn", 8)
    time.sleep(4)
    t.con(f"clear {t.N}", 0.2)
    t.give("arrow", 64)
    hands.get("bow")
    c = max((m for m in wild.mobs(["end_crystal"]) if m["y"] > 72), key=lambda m: m["y"], default=None)
    if c:  # none are left when the scene runs a second time
        far = math.hypot(c["x"], c["z"])
        mark = t.poll()
        for _ in range(3):
            facing((c["x"], c["y"] + 1.4, c["z"]), (c["x"] * (1 - 14 / far), c["z"] * (1 - 14 / far)), math.floor(c["y"]))
            t.play("shot d3-crystal; hold right; wait 1.2; release right; wait 0.8")
            if t.wait(mark, "gone", 0.5, lambda f: c["id"] in f["ids"]):
                break
        t.check("an arrow blows up a crystal", t.wait(mark, "gone", 0.5, lambda f: c["id"] in f["ids"]), f"crystal {c['id']} still stands")
    t.con("kill @e[type=end_crystal]", 0.05)
    t.con(f"clear {t.N}", 0.2)
    hands.get("iron_sword")

    lands()
    strike("sword on the head", "head", False, 2.2, "d6-sword-head", 2)
    lands()
    strike("sword on the body", "body", False, 1.2, "d7-sword-body", 2)
    t.con(f"clear {t.N}", 0.1)
    t.give("arrow", 64)
    hands.get("bow")
    for name, part, reach, shot in (("bow from ahead", "head", 4, "d4-bow-head"), ("bow from the side", "body", 4, "d5-bow-body")):
        strike(name, part, True, reach, shot, 3)
    back()


def darts():
    """After `slay`, with the dragon alive: arrows from the console, beginning where the dragon is in that very tick, from four sides and above."""
    hands.items()
    t.con(f"gamemode creative {t.N}", 0.05)
    mark = t.poll()
    t.con(f"{IN_END} run tp {t.N} 8.5 75 0.5", 0.05)
    t.wait(mark, "respawn", 8)
    time.sleep(4)
    t.con(f"{IN_END} run fill -20 62 -20 20 74 20 air replace obsidian", 0.1)  # what other scenes stood on would stop arrows
    # only what a player has shot hurts it
    owner = "[I;" + ",".join(re.findall(r"-?\d+", t.con(f"data get entity {t.N} UUID", 0.1).split("[I;")[-1].split("]")[0])) + "]"
    for name, x, y, z in (("the west", -8, 1.5, 0), ("the east", 8, 1.5, 0), ("the north", 0, 1.5, -8), ("the south", 0, 1.5, 8), ("above", 0, 7, 0)):  # not 8: at 5 a tick it would begin its second tick just on the edge, which is no hit
        lands()
        t.con("tick freeze", 0.2)  # perched it keeps the speed it landed with, and hovering it slides on by it, out of an arrow's way
        t.con(f"data merge entity {DRAGON} {{Motion:[0.0d,0.0d,0.0d],DragonPhase:10}}", 0.05)  # it does not heed arrows while it sits
        a = beast()
        way = [-v / 1.6 for v in (x, 0 if x or z else y, z)]
        t.con(f"execute at {DRAGON} run summon arrow ~{x} ~{y} ~{z} {{Motion:[{way[0]}d,{way[1]}d,{way[2]}d],damage:1d,Owner:{owner}}}", 0.05)
        t.con("tick step 4", 0.6)
        t.con("tick unfreeze", 0.05)
        b = beast()
        if b["hp"] >= a["hp"]:
            print("        the arrow:", re.sub(r"\s+", " ", " ".join(t.con(f"execute as @e[type=arrow] run data get entity @s {k}", 0.1).split("data:", 1)[-1] for k in ("Pos", "Motion", "inGround", "inBlockState"))), flush=True)
        t.con("kill @e[type=arrow]", 0.05)
        t.check(f"an arrow from {name} hurts it", b["hp"] < a["hp"], f"{a} then {b}")
        print(f"        {a['hp']:.2f} -> {b['hp']:.2f}, phase {b['phase']}", flush=True)
    back()


def blast():
    """After `slay`, with the dragon alive: a bed and a crystal burst at the head of the perched dragon, by the player's hand."""
    hands.items()
    t.con(f"gamemode creative {t.N}", 0.05)
    mark = t.poll()
    t.con(f"{IN_END} run tp {t.N} 8.5 75 0.5", 0.05)
    t.wait(mark, "respawn", 8)
    time.sleep(4)
    t.con(f"clear {t.N}", 0.1)
    for name in ("bed", "crystal"):
        for _ in range(3):  # it may leave before the click
            lands()
            mark, d = t.poll(), beast()
            head, _, way, side = parts(d)
            x, y, z = (math.floor(head[0] + 2 * way[0]), math.floor(head[1]), math.floor(head[2] + 2 * way[1]))
            t.con(f"{IN_END} run fill {x - 1} {y - 1} {z - 1} {x + 1} {y - 1} {z + 1} obsidian", 0.02)
            if name == "bed":
                t.con(f"{IN_END} run setblock {x} {y} {z} red_bed[part=foot,facing=north]", 0.02)
                t.con(f"{IN_END} run setblock {x} {y} {z - 1} red_bed[part=head,facing=north]", 0.02)
            else:
                t.con(f"{IN_END} run summon end_crystal {x + 0.5} {y} {z + 0.5}", 0.02)
            facing((x + 0.5, y + (0.4 if name == "bed" else 1), z + 0.5), (x + 0.5 + 3 * way[0], z + 0.5 + 3 * way[1]), y, 0.2)
            t.play(f"shot d8-{name}; click {'right' if name == 'bed' else 'left'}; wait 0.5")
            after = beast()["hp"]
            if t.since(mark, "boom") and after < d["hp"]:
                break
        t.check(f"the {name} bursts", t.since(mark, "boom"))
        t.check(f"and hurts the dragon", after < d["hp"] - 1, f"{d['hp']} before, {after} after")
        t.check("its bar shows it", t.since(mark, "boss", op=2))
        print(f"        {d['hp']:.2f} -> {after:.2f}", flush=True)
        t.con("kill @e[type=item]", 0.05)
    back()


# ---- a second real client

OTHER, DESK = "BmcOther", os.environ.get("SESSION", "bmcgui") + "2"


def other(*args):
    env = dict(os.environ, SESSION=DESK, PORT=t.PORT, PROOF="0")  # it does not go through the proxy
    return subprocess.run([sys.executable, "-I", f"{t.HERE}/rc.py", t.D, *args], env=env, capture_output=True, text=True)


def room():
    """Raises Missing when the machine is too busy for a second client."""
    free = next(int(x.split()[1]) // 1024 for x in open("/proc/meminfo") if x.startswith("MemAvailable"))
    load, cores = os.getloadavg()[0], os.cpu_count()
    if free < 7000 or load > cores * float(os.environ.get("ROOM", "0.5")):  # ROOM=9 where our programs go before the others
        raise t.Missing(f"no room for a second client: {free} MB free, load {load:.1f} on {cores} cores")


def pair():
    """Two real clients see each other: walking, held things, arms, chat, a blow. Only when the machine is quiet enough."""
    room()
    hands.stage()
    mark = t.poll()
    try:
        out = other("client", OTHER)
        if not t.check("the second client joins", t.wait_log(f"{OTHER} joined the game", 60), (out.stdout + out.stderr)[-300:]):
            return
        time.sleep(6)
        t.con(f"gamemode survival {OTHER}", 0.05)
        t.con(f"give {OTHER} iron_sword", 0.05)
        t.con(f"item replace entity {OTHER} armor.chest with iron_chestplate", 0.05)
        t.con(f"tp {OTHER} 10.5 151 8.2 180 0", 0.05)
        t.tp(10.5, 151, 5.5, 0, 0, settle=1.5)
        t.check("the first is told of the other", t.wait(mark, "add", 3, name="player"))
        t.play("shot c4-first-sees")
        other("shot", "c5-second-sees")
        mark = t.poll()
        them = [m["id"] for m in wild.mobs(["player"])]
        other("play", "click; wait 0.6")
        t.check("the other's arm swings here", t.wait(mark, "swing", 1, lambda f: f["id"] in them), t.since(mark, "swing")[:2])
        t.check("their blow hurts", t.wait(mark, "hurt", 1, lambda f: f["id"] in t.mine() and f["by"] == "player_attack"))
        other("play", "down s; wait 1; up s; wait 0.4")
        m = wild.mobs(["player"])
        t.check("their walk is seen", m and m[0]["z"] > 10, m and m[0]["z"])
        other("play", "cmd hello from two")
        t.check("their words arrive", "hello from two" in t.log())
        t.play("shot c6-chat")
        other("play", "con say done; tap shift 0.1; shot c7-second-chat")
        log = f"{t.D}/game-{OTHER}/logs/latest.log"
        bad = [x.strip() for x in open(log, errors="replace") if "/ERROR]" in x and not any(w in x for w in ("user properties", "arrator", "ealms", "SoundSystem", "Failed to create backend Vulkan"))]
        t.check("no errors in the second client's log", not bad, bad[:2])
    finally:
        other("stop", "client", OTHER)
