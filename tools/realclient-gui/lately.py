"""Scenes about what versions 29 to 31 changed, for scenes.py (`t` is that module): where the client's own guess and the server's word can part.
`truth` finds ghosts: a picture of what the client believes, then everything is sent anew (a trip to the Nether), and the same picture again.
DELAY=ms (each way) in the environment plays them over a slow line."""
import math, os, random, re, time
import battle, f3read, hands, returns, seldom, wild

t = None
NETHER = "execute in minecraft:the_nether run"
LAG = int(os.environ.get("DELAY", 0))


def begin(mode="survival"):
    seldom.begin(mode)
    for line in ("gamerule advance_time false", "gamerule advance_weather false", "time set noon", "weather clear", "gamerule send_command_feedback true"):
        t.con(line, 0.03)
    t.rc("ask", f"delay {LAG}")


def end():
    t.rc("ask", "delay 0")
    t.con("fill 0 151 0 20 170 20 air", 0.05)
    t.con(f"clear {t.N}", 0.05)
    t.con(f"gamemode survival {t.N}", 0.05)
    seldom.end()


def off(item, n=1):
    t.con(f"item replace entity {t.N} weapon.offhand with {item} {n}", 0.15)


def main(item, n=1):
    """Into the first slot of the hotbar, which is chosen."""
    t.con(f"item replace entity {t.N} hotbar.0 with {item} {n}", 0.15)
    t.play("tap 1; wait 0.2")


def holds(where, item):
    return t.ask_or_none(f"items entity {t.N} {where} {item}")


def said(path):
    return t.con(f"data get entity {t.N} {path}", 0.1).partition("entity data:")[2].strip()


def corrected(name, mark, most=0):
    """The server put the player nowhere since the mark: no rubber band."""
    puts = [[round(f[c], 2) for c in "xyz"] for f in t.since(mark, "put")]
    return t.check(f"{name}: the server does not pull the player back", len(puts) <= most, f"{len(puts)} times: {puts[:4]}")


def agree(name, near=0.25):
    """Client and server have the player at the same place, when they stand still."""
    time.sleep(0.4 + LAG / 500)
    t.poll()
    p = [float(v) for v in re.findall(r"-?[\d.]+(?=d)", said("Pos"))]
    c = t.last("at")
    far = math.dist(p, (c["x"], c["y"], c["z"])) if len(p) == 3 and c else 99
    return t.check(f"{name}: both have the player at the same place", far < near, f"{far:.2f} apart: the client {[round(c[k], 2) for k in 'xyz']}, the server {[round(v, 2) for v in p]}")


def pixels(name):
    return f3read.png(open(f"{t.D}/shots/{name}.png", "rb").read())[2]


def apart(a, b, box):
    """The share of pixels in the box x0 y0 x1 y1 that differ clearly, and where they lie."""
    x0, y0, x1, y1 = box
    a, b = pixels(a), pixels(b)
    bad = [(x, y) for y in range(y0, min(y1, len(a))) for x in range(x0, min(x1, len(a[0]))) if max(abs(p - q) for p, q in zip(a[y][x], b[y][x])) > 45]
    where = (min(x for x, _ in bad), min(y for _, y in bad), max(x for x, _ in bad), max(y for _, y in bad)) if bad else None
    return len(bad) / ((x1 - x0) * (y1 - y0)), where


def truth(name, cam=(10.5, 163, 21.5, 180, 52), bar=True, most=0.004):
    """What the client shows, against the same after the server has sent all chunks and the inventory anew."""
    def both(when):
        if bar:
            t.tp(1.5, 151, 19.5, 180, 90, settle=1.5)  # to the ground: clouds shine through the hotbar
            t.play(f"wait 0.5; shot {name}-bar-{when}")
        t.con(f"gamemode spectator {t.N}", 0.05)
        t.tp(*cam, settle=1.5)
        t.play(f"tap f1; wait 0.5; shot {name}-{when}; tap f1; wait 0.2")
    both("a")
    t.con(f"{NETHER} tp {t.N} 8.5 140 8.5", 3.5)
    t.con(f"execute in minecraft:overworld run tp {t.N} {cam[0]} {cam[1]} {cam[2]}", 4)
    t.con(f"gamemode survival {t.N}", 0.05)
    both("b")
    t.con(f"gamemode survival {t.N}", 0.05)
    share, where = apart(f"{name}-a", f"{name}-b", (20, 20, 1260, 700))
    t.check(f"{name}: no ghost blocks", share < most, f"{share:.2%} of the picture differs, at {where}: shots/{name}-a.png and -b.png")
    if bar:
        share, where = apart(f"{name}-bar-a", f"{name}-bar-b", (404, 662, 820, 700))
        t.check(f"{name}: no ghost items", share < 0.005, f"{share:.2%} of the hotbar differs, at {where}: shots/{name}-bar-a.png and -b.png")


# ---- the scenes

def both_hands():
    """A click with something in each hand: which one acts, and what is left."""
    begin()
    t.con("gamerule natural_health_regeneration false", 0.05)
    n = 0
    for first, second, keys, laid, left in (  # hand, other hand, what is done, block that must lie there, what both hold afterwards
            ("oak_planks 5", "torch 5", "click right", "oak_planks", ("oak_planks[count=4]", "torch[count=5]")),
            ("diamond_pickaxe 1", "torch 5", "click right", "torch", ("diamond_pickaxe", "torch[count=4]")),
            ("bread 3", "cobblestone 5", "click right", "cobblestone", ("bread[count=3]", "cobblestone[count=4]")),
            ("bow 1", "cobblestone 5", "click right", "cobblestone", ("bow", "cobblestone[count=4]")),
            ("shield 1", "cobblestone 5", "click right", "air", ("shield", "cobblestone[count=5]")),
            ("air 1", "cobblestone 5", "click right", "cobblestone", ("air", "cobblestone[count=4]")),
            ("cobblestone 5", "bread 3", "tap f; wait 0.3; click right", "cobblestone", ("bread[count=3]", "cobblestone[count=4]")),
            ("snowball 5", "cobblestone 5", "click right", "air", ("snowball[count=4]", "cobblestone[count=5]")),
            ("cobblestone 1", "stone 5", "click right; wait 0.5; look 0 -6; click right", "cobblestone", None)):
        x = 2 + 2 * n
        n += 1
        name = f"{first} and {second}"
        t.con(f"clear {t.N}", 0.05)
        main(*first.split())
        off(*second.split())
        hands.face(x + 0.5, 151, 8.5, at=(x + 0.5, 11.5))
        mark = t.poll()
        t.play(f"{keys}; wait 0.6")
        t.told(f"{name}: what lies there", f"block {x} 151 8 {laid}", seconds=0.5)
        if left:
            for where, item in zip(("weapon.mainhand", "weapon.offhand"), left):
                good = holds(where, item) if item != "air" else not holds(where, "*")
                t.check(f"{name}: {item} left", good, said("SelectedItem") + " / " + said("equipment.offhand"))
    t.play("shot n1-both-hands")
    # Eating from the other hand, the sword in the first.
    t.con(f"clear {t.N}", 0.05)
    mark = t.poll()
    t.con(f"effect give {t.N} hunger 3 255 true")
    t.wait(mark, "health", 5, lambda f: f["food"] <= 12)
    t.con(f"effect clear {t.N}", 0.1)
    main("diamond_sword")
    off("bread", 3)
    t.tp(10.5, 151, 14.5, 0, -30)
    before, mark = t.last("health")["food"], t.poll()
    t.play("hold right; wait 0.9; shot n2-eating-other-hand; wait 1.1; release right; wait 0.5")
    t.check("sword and bread: the bread is eaten", holds("weapon.offhand", "bread[count=2]") and t.wait(mark, "health", 1, lambda f: f["food"] == before + 5), (before, t.last("health"), said("equipment.offhand")))
    # A chest is opened whatever the hands hold; sneaking, the block goes beside it.
    t.con("setblock 10 151 16 chest", 0.05)
    t.con(f"clear {t.N}", 0.05)
    main("stone", 5)
    off("torch", 5)
    hands.face(10.5, 151.5, 16.1, at=(10.5, 13.6))
    mark = t.poll()
    t.play("click right; wait 0.8")
    t.check("a chest opens with both hands full", t.wait(mark, "open", 1) and holds("weapon.mainhand", "stone[count=5]") and holds("weapon.offhand", "torch[count=5]"))
    t.play("tap esc; wait 0.4; down shift; wait 0.3; click right; wait 0.3; up shift; wait 0.4")
    t.told("sneaking puts the stone against it", "block 10 151 15 stone", seconds=0.5)
    truth("n3-both-hands")
    t.con("gamerule natural_health_regeneration true", 0.05)
    end()


def quick_turns():
    """Placing and throwing in the middle of quick turns: where the client looked is where it happens."""
    begin()
    main("observer", 64)
    t.tp(10.5, 151, 10.5, 0, 50)
    mark = t.poll()
    t.play("hold right; " + "look 180 0; look 180 0; " * 5 + "look 180 14; look 180 -30; " * 3 + "release right; wait 0.6")
    corrected("spinning", mark)
    said_ = t.con("fill 0 151 0 20 155 20 stone replace observer", 0.3)  # counted, then put back for the picture
    laid = int((re.search(r"filled (\d+)", said_) or [0, 0])[1])
    left = int((re.search(r"count: (\d+)", said("SelectedItem")) or [0, 0])[1])
    t.check(f"spinning: {laid} blocks laid, as many gone from the hand", laid > 5 and laid + left == 64, (laid, left))
    t.con("fill 0 151 0 20 155 20 air", 0.1)
    main("observer", 64)
    t.tp(10.5, 151, 10.5, 0, 50)
    t.play("hold right; " + "look 170 0; look 170 0; " * 5 + "look 170 14; look 170 -30; " * 3 + "release right; wait 0.8")
    truth("n4-spinning")
    t.con("fill 0 151 0 20 155 20 air", 0.05)
    # A tower under the own feet.
    main("gold_block", 64)
    t.tp(10.5, 151, 10.5, 0, 90)
    mark = t.poll()
    t.play("down space; hold right; wait 5; release right; up space; wait 0.8")
    high = t.last("at")["y"] - 151
    corrected("a tower", mark)
    agree("a tower")
    t.check(f"a tower: {high:.1f} high", high > 4, high)
    t.told("a tower: the block under the feet", f"block 10 {150 + round(high)} 10 gold_block")
    t.con("fill 10 151 10 10 170 10 air", 0.05)
    # Thrown in the very moment of the turn.
    t.con(f"clear {t.N}", 0.05)
    main("snowball", 16)
    off_by = []
    for turn in (90, -135, 180, 60, -90):
        t.tp(10.5, 151, 10.5, 0, -10, settle=0.5)
        mark = t.poll()
        t.play(f"look {turn} 0; click right; wait 0.35")
        ball = t.wait(mark, "add", 1, name="snowball")
        m = next((m for m in wild.mobs(["snowball"]) if ball and m["id"] == ball["id"]), None)
        if m and m["way"] > 1:
            yaw = math.degrees(math.atan2(-(m["x"] - 10.5), m["z"] - 10.5))
            off_by.append(round((yaw - t.since(mark, "use_item")[-1]["yaw"] + 180) % 360 - 180, 1))
    t.check("thrown after a quick turn: it flies where the player looks", len(off_by) >= 3 and max(map(abs, off_by)) < 4, off_by)
    end()


def shoved():
    """Pistons move the player: the client reckons it itself, the server must agree and not pull back."""
    begin()
    t.con(f"clear {t.N}", 0.05)
    t.con("fill 0 150 0 20 150 20 obsidian", 0.05)  # slime sticks to grass
    for name, setup, at, power, moved in (
            ("sideways", ("10 151 10 piston[facing=west]",), (9.5, 151, 10.5), "11 151 10", lambda p: p["x"] < 8.8),
            ("sideways with a stone", ("10 151 10 piston[facing=west]", "9 151 10 stone"), (8.5, 151, 10.5), "11 151 10", lambda p: p["x"] < 7.8),
            ("upwards", ("5 151 5 piston[facing=up]",), (5.5, 152, 5.5), "5 151 6", lambda p: p["y"] > 152.9),
            ("by slime sideways", ("15 151 15 piston[facing=west]", "14 151 15 slime_block"), (13.5, 151, 15.5), "16 151 15", lambda p: p["x"] < 12),
            ("by slime upwards", ("5 151 15 piston[facing=up]", "5 152 15 slime_block"), (5.5, 153, 15.5), "5 151 16", None),
            ("standing on what slides", ("10 151 5 piston[facing=west]", "9 151 5 slime_block"), (9.5, 152, 5.5), "11 151 5", None)):
        for turn in range(3):
            t.con("fill 0 151 0 20 155 20 air", 0.3)
            for block in setup:
                t.con(f"setblock {block}", 0.03)
            t.tp(*at, 0, 0, settle=0.8)
            mark = t.poll()
            t.con(f"setblock {power} redstone_block", 0.05)
            if turn == 1:
                t.play("wait 0.05; shot n5-shoved-" + name.replace(" ", "-"))
            time.sleep(2.2)
            t.poll()
            ats = t.since(mark, "at")
            top = max([p["y"] for p in ats] or [0])
            if moved:
                t.check(f"pushed {name}, {turn + 1}: the client is moved", ats and moved(ats[-1]), ats[-1:] or "the client told of no step")
            elif "upwards" in name:
                t.check(f"pushed {name}, {turn + 1}: the client flies up", top > at[1] + 2, f"{top - at[1]:.2f} high")
            corrected(f"pushed {name}, {turn + 1}", mark)
            agree(f"pushed {name}, {turn + 1}")
        t.con("fill 0 151 0 20 155 20 air", 0.1)
    # To and fro between two pistons, ten times, while the player walks against it.
    for block in ("7 151 10 piston[facing=east]", "10 151 10 piston[facing=west]"):
        t.con(f"setblock {block}", 0.05)
    t.tp(8.5, 151, 10.5, -90, 0)
    mark = t.poll()
    t.play("down w")
    for _ in range(8):
        t.con("setblock 11 151 10 redstone_block", 0.25)
        t.con("setblock 11 151 10 air", 0.25)
    t.play("up w; wait 0.5")
    corrected("walking against a beating piston", mark)
    agree("walking against a beating piston")
    truth("n6-pistons", bar=False)
    t.con("fill 0 150 0 20 150 20 grass_block", 0.05)
    end()


def arms():
    """Swings and sounds that the client makes itself must not come from the server as well."""
    begin()
    t.with_second()
    t.con("tp Second 16.5 151 16.5", 0.2)
    t.con("setblock 10 151 8 lever[face=floor]", 0.03)
    t.con("setblock 8 151 8 chest", 0.03)
    t.con("setblock 12 151 8 note_block", 0.03)
    got = {}

    def act(name, item, keys, look, n=1, wait=0.8):
        t.con(f"clear {t.N}", 0.05)
        if item:
            main(item, n)
        hands.face(*look, at=(look[0], look[2] + 2.6))
        mark = t.poll()
        t.play(f"{keys}; wait {wait}")
        swings = [f["rest"] for f in t.since(mark, "swing") if f["id"] in t.mine()]
        got[name] = (len(swings), sorted({str(f["name"]) for f in t.since(mark, "sound")}), [f["event"] for f in t.since(mark, "level")])
        print(f"        {name}: own swings told {len(swings)} {swings[:2]}, sounds {got[name][1]}, level events {got[name][2]}", flush=True)
        if name == "chest":
            t.play("tap esc; wait 0.4")

    act("lever", None, "click right", (10.5, 151.2, 8.5))
    act("stone placed", "stone", "click right", (5.5, 151, 8.5), 5)
    act("stone dug", "diamond_pickaxe", "hold left; wait 0.7; release left", (5.5, 151.5, 8.5))
    act("chest", None, "click right", (8.5, 151.5, 8.5))
    act("note block played", None, "click", (12.5, 151.5, 8.5))
    act("note block tuned", None, "click right", (12.5, 151.5, 8.5))
    act("snowball", "snowball", "click right", (15.5, 152, 8.5), 5)
    act("air struck", None, "click", (15.5, 153, 8.5))
    act("bucket poured", "water_bucket", "click right", (3.5, 151, 8.5))
    act("flint and steel", "flint_and_steel", "click right", (17.5, 151, 8.5))
    for name in ("stone placed", "stone dug"):
        t.check(f"{name}: no second sound from the server", not any("block.stone" in s for s in got[name][1]) and 2001 not in got[name][2], got[name])
    for name in ("lever", "chest", "air struck", "note block played"):
        t.check(f"{name}: the client is not told of its own arm", got[name][0] == 0, got[name])
    t.check("note block: heard once", got["note block played"][1] and all("note_block" in s for s in got["note block played"][1]), got["note block played"])
    # Another player's arm is seen.
    t.con("setblock 16 150 15 stone", 0.03)
    mark = t.poll()
    t.bot("use 16 150 15")
    t.check("the other's arm swings", t.wait(mark, "swing", 2, type="player"), "no swing_animation")
    end()


def pieces(where="distance=..12"):
    """How many things lie about, by the server: a number."""
    m = re.search(r"count: (\d+)|(\d+) (?:entities|entity)|found (\d+)", t.con(f"execute positioned 10 151 10 if entity @e[type=item,{where}]", 0.1), re.I)
    return int(next((g for g in m.groups() if g), 0)) if m else 0


def broken_open():
    """The box whose window is open is broken by somebody else: the window goes, what was held comes back, nothing is lost or doubled."""
    begin()
    t.with_second()
    t.con("tp Second 1.5 151 1.5", 0.1)
    inside = '{Items:[{Slot:0b,id:"minecraft:diamond",count:7},{Slot:1b,id:"minecraft:gold_ingot",count:9}]}'
    for block in ("chest", "barrel", "shulker_box", "hopper", "dispenser", "furnace", "double chest", "crafting_table"):
        t.con("kill @e[type=item]", 0.05)
        t.con(f"clear {t.N}", 0.05)
        t.con("fill 9 151 7 12 153 9 air", 0.05)
        if block == "double chest":
            t.con(f"setblock 10 151 8 chest[facing=south,type=left]{inside}", 0.05)
            t.con("setblock 11 151 8 chest[facing=south,type=right]", 0.05)
        else:
            t.con(f"setblock 10 151 8 {block}{'' if block == 'crafting_table' else inside}", 0.05)
        t.give("apple", 6)
        hands.face(10.5, 151.5, 8.5, at=(10.5, 11))
        mark = t.poll()
        t.play("click right; wait 0.8")
        if not t.check(f"{block}: opens", t.wait(mark, "open", 1)):
            continue
        # The apples on the cursor; their slot lies in the same row in every window of the usual height.
        rows = 6 if block == "double chest" else 3
        low = {"double chest": 716 - 72, "hopper": 0}.get(block, 0)
        x = 497 + 35.6 * t.slot("apple")
        y = {"double chest": 550, "hopper": 463}.get(block, 496)
        t.play(f"at {x:.0f} {y}; click; wait 0.4; shot n7-open-{block.replace(' ', '-')}")
        held = t.since(mark, "clicks")
        t.con("setblock 10 151 8 air destroy", 0.8)
        t.check(f"{block}: the window is closed by the server", t.wait(mark, "shut", 1), "no container_close")
        t.play(f"shot n8-gone-{block.replace(' ', '-')}")
        t.check(f"{block}: apples taken up, and back in the inventory", held and holds("container.*", "apple[count=6]"), (len(held), said("Inventory")))
        t.play("wait 0.3; down w; wait 0.25; up w; wait 0.4")  # were a window still open, this would not walk
        z = t.last("at")["z"]
        t.check(f"{block}: the client can walk again", z < 10.9, z)
        t.con(f"tp {t.N} 10.5 151 8.5", 0.8)
        for x_, z_ in ((9.5, 7.5), (11.5, 7.5), (11.5, 9.5), (9.5, 9.5), (12.5, 8.5), (8.5, 8.5), (10.5, 6.5), (10.5, 10.5)):
            t.con(f"tp {t.N} {x_} 151 {z_}", 0.15)
        time.sleep(0.5)
        if block != "crafting_table":
            got = {k: t.server_has(k) for k in ("diamond", "gold_ingot")}
            want = {"diamond": 7, "gold_ingot": 9}
            if block == "furnace":
                want["gold_ingot"] = 9
            if block == "shulker_box":
                got, want = t.have("shulker_box"), 1
            t.check(f"{block}: what was in it can be picked up, once", got == want, f"{got}, wanted {want}")
    truth("n9-broken-open")
    end()


def brew():
    """The brewing stand's and the furnace's screens while they work."""
    begin()
    t.con("setblock 10 151 8 brewing_stand", 0.05)
    for item, n in (("blaze_powder", 2), ("nether_wart", 3)):
        t.give(item, n)
    for _ in range(3):
        t.con(f"give {t.N} potion[potion_contents={{potion:\"minecraft:water\"}}] 1", 0.15)
    hands.face(10.5, 151.4, 8.5, at=(10.5, 11))
    bar = {i: k for k, (i, _) in t.inventory().items() if k < 9}
    mark = t.poll()
    t.play("click right; wait 0.8")
    t.need("the stand opens", t.wait(mark, "open", 2))
    slots = [k for k, (i, _) in sorted(t.inventory().items()) if k < 9]
    t.play("down shift; " + "; ".join(f"{returns.gui(8 + 18 * k, 142)}; click; wait 0.4" for k in slots) + "; up shift; wait 0.3; shot n10-brewing-begins")
    began = time.time()
    t.told("the stand holds three bottles", "block 10 151 8 brewing_stand[has_bottle_0=true,has_bottle_1=true,has_bottle_2=true]", seconds=1)
    time.sleep(9)
    t.play("shot n11-brewing-half")
    m = t.con("data get block 10 151 8 BrewTime", 0.1)
    print("        ", m.strip()[-60:])
    done = None
    while time.time() - began < 25:
        if 'awkward' in t.con("data get block 10 151 8 Items", 0.1):
            done = time.time() - began
            break
        time.sleep(0.3)
    t.check("brewed after 20 s", done and 18 < done < 22.5, done)
    t.play(f"wait 0.5; shot n12-brewed; down shift; {returns.gui(56, 51)}; click; wait 0.3; {returns.gui(79, 58)}; click; wait 0.3; {returns.gui(102, 51)}; click; wait 0.3; up shift; wait 0.3; tap esc; wait 0.4")
    t.check("three awkward potions in the hand", said("Inventory").count("awkward") == 3, said("Inventory")[:300])
    # The furnace: half way, and left alone for a while.
    t.con(f"clear {t.N}", 0.05)
    t.con("setblock 13 151 8 blast_furnace", 0.05)
    t.con("setblock 7 151 8 furnace", 0.05)
    for x, name, secs in ((7, "furnace", 10), (13, "blast_furnace", 5)):
        t.con(f"clear {t.N}", 0.1)
        t.give("raw_iron", 2)
        t.give("coal", 1)
        ore, coal = t.slot("raw_iron"), t.slot("coal")
        hands.face(x + 0.5, 151.5, 8.5, at=(x + 0.5, 11))
        t.play(f"click right; wait 0.8; down shift; {returns.gui(8 + 18 * ore, 142)}; click; wait 0.2; {returns.gui(8 + 18 * coal, 142)}; click; up shift; wait {secs / 2}; shot n13-{name}-half")
        f = t.con(f"data get block {x} 151 8", 0.1)
        print("        ", re.findall(r"(\w+_time\w*|cook\w+|lit\w+): (\d+)", f)[:6])
        mark = t.poll()
        t.check(f"{name}: iron comes out", t.wait(mark, "box", secs, at=2, id=t.ITEM["iron_ingot"]))
        t.play(f"wait 0.5; shot n14-{name}-one; down shift; {returns.gui(116, 35)}; click; up shift; wait 0.4; tap esc; wait 0.4")
        t.check(f"{name}: one ingot taken", t.server_has("iron_ingot") == 1, t.server_has("iron_ingot"))  # the client reckons it itself: `truth` below compares
    truth("n15-furnaces")
    end()


def elytra():
    """Gliding, with a rocket, into water, and where it is refused."""
    begin()
    t.con(f"item replace entity {t.N} armor.chest with elytra", 0.2)
    t.con("gamerule fall_damage false", 0.05)
    main("firework_rocket[fireworks={flight_duration:1b}]", 5)
    glides = lambda: "1b" in said("FallFlying")
    for name, pitch, rocket in (("flat", 5, False), ("steep", 45, False), ("with a rocket", -10, True)):
        t.tp(10.5, 230, 10.5, 0, pitch, settle=0.5)
        mark = t.poll()
        t.play("tap space; wait 0.3")
        if not glides():
            t.play("tap space; wait 0.3")
        t.check(f"gliding {name}: begins", glides(), said("FallFlying"))
        if rocket:
            t.play("click right; wait 0.3")
            t.check("a rocket is used", t.wait(mark, "add", 1, name="firework_rocket"))
        t.play(f"wait 1; look 60 0; wait 0.6; look -90 0; wait 0.6; shot n16-glide-{pitch}")
        puts = [f for f in t.since(mark, "put")]
        t.check(f"gliding {name}: the server does not pull back", not puts, puts[:3])
        at = t.since(mark, "at")
        print(f"        {name}: {math.dist([at[0][c] for c in 'xz'], [at[-1][c] for c in 'xz']):.1f} blocks far, {at[0]['y'] - at[-1]['y']:.1f} down, glides still: {glides()}")
        t.check(f"gliding {name}: goes on", glides())
    # Down into the platform from 20 above.
    t.con("fill 0 150 0 20 150 90 grass_block", 0.05)
    t.tp(10.5, 172, 5.5, 0, 35, settle=0.3)
    mark = t.poll()
    t.play("tap space; wait 0.2; tap space; wait 6")
    corrected("landing", mark)
    t.check("landing ends the glide", not glides())
    agree("landing")
    # Refused: levitation; in water.
    t.con(f"effect give {t.N} levitation 5 1 true", 0.1)
    t.tp(10.5, 156, 5.5, 0, 0, settle=0.3)
    mark = t.poll()
    t.play("tap space; wait 0.3; tap space; wait 0.5; shot n17-levitating")
    poses = [f["pose"] for f in t.since(mark, "pose")]
    t.check("levitating: nobody glides", not glides(), poses)
    t.con(f"effect clear {t.N}", 0.5)
    t.con("fill 5 151 5 15 156 15 glass hollow", 0.05)
    t.con("fill 6 152 6 14 156 14 water", 0.05)
    t.tp(10.5, 162, 10.5, 0, 30, settle=0.1)
    mark = t.poll()
    t.play("tap space; wait 0.1; tap space; wait 2.5; shot n18-into-water")
    corrected("into water", mark)
    agree("in water", 0.6)  # who glides into water goes on gliding there, as in vanilla (`updateFallFlying`)
    t.con(f"item replace entity {t.N} armor.chest with air", 0.3)
    t.con(f"item replace entity {t.N} armor.chest with elytra", 0.8)
    t.play("tap space; wait 0.2; tap space; wait 0.3")
    t.check("in water: nobody begins to glide", not glides())
    t.con("gamerule fall_damage true", 0.05)
    t.con(f"item replace entity {t.N} armor.chest with air", 0.1)
    t.con("fill 0 150 21 20 150 90 air", 0.05)
    end()


def riptide():
    """A trident with riptide out of water and in the rain, from the ground."""
    begin()
    t.con("gamerule fall_damage false", 0.05)
    t.con("fill 4 151 0 16 158 20 glass hollow", 0.05)
    t.con("fill 5 152 1 15 156 19 water", 0.05)
    main("trident[enchantments={riptide:3}]")
    for name, pitch in (("in water", 0), ("out of water", -50)):
        t.tp(10.5, 152, 3.5, 0, pitch, settle=1)
        mark = t.poll()
        t.play(f"hold right; wait 0.9; release right; wait 0.4; shot n19-riptide{pitch}; wait 0.8")
        at = t.since(mark, "at")
        far = max([math.dist((10.5, 3.5), (p["x"], p["z"])) for p in at] or [0])
        t.check(f"riptide {name}: the player is flung", far > 4, f"{far:.1f} blocks")
        corrected(f"riptide {name}", mark)
        agree(f"riptide {name}", 0.6)
    t.con("fill 4 151 0 16 158 20 air", 0.05)
    t.con("fill 4 150 0 16 150 80 grass_block", 0.05)
    mark = t.poll()
    t.con("weather rain")
    t.wait(mark, "game", 8, lambda f: f["event"] == 7 and f["param"] > 0.9)
    time.sleep(2)
    for turn in range(3):
        t.tp(10.5, 151, 5.5, 0, -30, settle=1)
        mark = t.poll()
        t.play("hold right; wait 0.9; release right; wait 0.3; shot n20-riptide-rain; wait 3")
        at = t.since(mark, "at")
        t.check(f"riptide from the ground in the rain, {turn + 1}: flung", at and max(p["z"] for p in at) > 12, at[-1:] )
        corrected(f"riptide from the ground, {turn + 1}", mark)
        agree(f"riptide from the ground, {turn + 1}")
    # Through a mob: the player bounces off it.
    battle.one("zombie", z=11.5, more="{NoAI:1b,Tags:[foe],equipment:{head:{id:\"minecraft:stone\",count:1}}}")
    before = hands.hp("foe")
    t.tp(10.5, 151, 5.5, 0, 0, settle=0.8)
    mark = t.poll()
    t.play("hold right; wait 0.9; release right; wait 2")
    t.check("riptide strikes the mob in its way", (hands.hp("foe") or 0) < before, (before, hands.hp("foe")))
    corrected("riptide into a mob", mark)
    agree("riptide into a mob")
    t.con("weather clear", 0.05)
    t.con("gamerule fall_damage true", 0.05)
    t.con("fill 4 150 21 16 150 80 air", 0.05)
    end()


def suggestions():
    """What the chat offers while a command is typed, with the notes beside it. For the eye; the counts are what the server answered."""
    begin()
    t.con("scoreboard objectives add sheep dummy", 0.05)
    t.con("bossbar add tour:one \"One\"", 0.05)
    t.con("team add reds", 0.05)
    for i, text in enumerate(("/gamem", "/gamemode ", "/give @s diamond_s", "/effect give @s ", "/tp ", "/tp @e[", "/tp @e[type=", "/scoreboard players set ", "/scoreboard players set @s ", "/bossbar set ",
                              "/team join ", "/execute as @a at @s if ", "/time set ", "/setblock ", "/setblock ~ ~ ~ oak_stairs[", "/locate structure ", "/advancement grant @s only ", "/data get entity @s ",
                              "/loot give @s loot ", "/recipe give @s ", "/enchant @s ", "/particle ", "/gamerule ", "/summon ", "/attribute @s ", "/item replace entity @s ", "/function ", "/nonsense x", "/gamemode creativ x")):
        mark = t.poll()
        t.play(f"tap t; wait 0.5; tap ctrl+a; tap backspace; text {text.rstrip()}" + ("; tap space" if text.endswith(" ") else "") + f"; wait 0.6; shot s{i:02d}")
        got = t.since(mark, "suggest")
        print(f"        s{i:02d} {text!r}: the server answered {[f['n'] for f in got]}", flush=True)
        t.play("tap ctrl+a; tap backspace; tap esc; wait 0.2")
    notes()
    t.con("scoreboard objectives remove sheep", 0.05)
    t.con("bossbar remove tour:one", 0.05)
    t.con("team remove reds", 0.05)
    end()


def notes():
    """The notes beside suggestions, which show only under the mouse: answered by the server, and known to the client."""
    for i, (text, x, y) in enumerate((("/scoreboard players set ", 300, 519), ("/scoreboard players set ", 300, 590), ("/tp ", 130, 519), ("/tp @e[", 130, 470), ("/summon ", 150, 470))):
        t.play(f"tap t; wait 0.5; tap ctrl+a; tap backspace; text {text.rstrip()}" + ("; tap space" if text.endswith(" ") else "") + f"; wait 0.6; at {x} {y}; wait 0.2; at {x + 3} {y}; wait 0.3; shot t{i}; at 1000 300; tap ctrl+a; tap backspace; tap esc; wait 0.2")


def hover():
    begin()
    notes()
    end()


def bolts():
    """Crossbows: loading, a shot in the moment of a turn, three at once, and out of a boat."""
    begin()
    way = lambda ids: {m["id"]: m for m in wild.mobs(["arrow"]) if m["id"] in ids}

    def shoot(name, turn, want, where=(10.5, 151, 10.5), still=True):
        t.con("kill @e[type=arrow]", 0.05)
        mark = t.poll()
        t.play("hold right; wait 1.5; release right; wait 0.4")
        loaded = "charged_projectiles" in said("SelectedItem")
        t.check(f"{name}: loaded", loaded, said("SelectedItem")[:200])
        mark = t.poll()
        t.play(f"look {turn} 0; {'wait 0.3; ' if still else ''}click right; wait 0.25")
        new = [f["id"] for f in t.since(mark, "add", name="arrow")]
        t.check(f"{name}: {want} fly", len(new) == want, len(new))
        p = t.last("at") or dict(x=where[0], z=where[2])
        offs = []
        for f in t.since(mark, "add", name="arrow"):
            m = way(new).get(f["id"])
            if m and m["way"] > 0.5:
                yaw = math.degrees(math.atan2(-(m["x"] - f["x"]), m["z"] - f["z"]))
                offs.append(round((yaw - t.since(mark, "use_item")[-1]["yaw"] + 180) % 360 - 180, 1))
        # In the middle of a turn a bolt flies where the head was at the player's last tick (`getViewYRot` is `yHeadRot`), in vanilla too.
        t.check(f"{name}: they fly where the player looks", offs and min(map(abs, offs)) < (4 if still else 50), offs)
        print(f"        {name}: degrees beside the look {offs}")
        t.check(f"{name}: shot off", "charged_projectiles" not in said("SelectedItem") or "charged_projectiles\": []" in said("SelectedItem"), said("SelectedItem")[:200])

    t.con(f"item replace entity {t.N} hotbar.4 with arrow 32", 0.05)
    main("crossbow")
    t.tp(10.5, 151, 10.5, 0, -20)
    shoot("crossbow", 90, 1)
    shoot("crossbow again", -150, 1)
    shoot("crossbow in the turn", 90, 1, still=False)
    t.play("shot n21-crossbow")
    main("crossbow[enchantments={multishot:1,quick_charge:2}]")
    shoot("multishot", 120, 3)
    # From a boat on water.
    t.con("fill 0 149 0 20 150 20 stone", 0.05)
    t.con("fill 1 150 1 19 150 19 water", 0.05)
    b = battle.one("oak_chest_boat", 10.5, 10.5)
    main("crossbow")
    hands.face(10.5, 151, 10.5, at=(10.5, 0.5))
    t.con(f"tp {t.N} 10.5 151 8.6 0 40", 0.4)
    mark = t.poll()
    t.play("click right; wait 0.6")
    if t.check("the player sits in the chest boat", t.wait(mark, "riders", 1, lambda f: f["ids"], on=b["id"])):
        t.play("look 0 -50; wait 0.2")
        shoot("from a boat", 60, 1)
        mark = t.poll()
        t.play("tap e; wait 0.8; shot n22-boat-chest; tap esc; wait 0.3")
        t.check("E opens the boat's chest", t.wait(mark, "open", 1))
        mark = t.poll()
        t.play("down w; down a; hold right; wait 1.5; release right; up w a; wait 0.5; shot n23-boat")
        t.check("rowing while loading: the server does not push it back", not t.since(mark, "vehicle", **{"from": "server"}), t.since(mark, "vehicle", **{"from": "server"})[:2])
        end_ = t.last("vehicle", **{"from": "client"})
        t.told("both have the boat at one place", f"entity @e[type=oak_chest_boat,x={end_['x']},y={end_['y']},z={end_['z']},distance=..0.7]")
        mark = t.poll()
        t.con("kill @e[type=oak_chest_boat]", 0.6)
        t.check("the boat is broken under the player", t.wait(mark, "gone", 1, lambda f: b["id"] in f["ids"]))
        time.sleep(0.6)
        agree("after the boat", 0.6)
        t.play("down w; wait 0.5; up w; wait 0.4; shot n24-boat-gone")
        corrected("after the boat", mark, 1)
    t.con("fill 0 150 0 20 150 20 grass_block", 0.05)
    end()


def away_with(loaded=False):
    """A tame wolf and a float in the water while their owner goes to the Nether and comes back."""
    begin()
    t.con("forceload " + ("add 0 0 20 20" if loaded else "remove all"), 0.3)
    owner = returns.explore.uuid_of_player()
    t.con(f"summon wolf 6.5 151 6.5 {{Owner:[I; {owner}],Sitting:0b,PersistenceRequired:1b}}", 0.2)
    t.con("fill 5 146 8 16 150 19 stone", 0.05)
    t.con("fill 6 147 9 15 150 18 water", 0.05)
    main("fishing_rod")
    hands.face(10.5, 151, 13.5)
    mark = t.poll()
    t.play("click right; wait 1.5; shot n25-float")
    float_ = t.need("the float lies in the water", t.wait(mark, "add", 1, name="fishing_bobber"))
    t.told("the wolf is there", "entity @e[type=wolf]")
    mark = t.poll()
    t.con(f"{NETHER} fill 6 129 6 12 129 12 stone", 0.2)
    t.con(f"{NETHER} tp {t.N} 8.5 130 8.5 0 30", 4)
    t.need("in the Nether", t.wait(mark, "respawn", 3))
    t.play("shot n26-nether-rod")
    there = t.ask_or_none("entity @e[type=fishing_bobber]")
    print(f"        the float on the server while its owner is away: {there}; wolf: {t.ask_or_none('entity @e[type=wolf]')}")
    mark = t.poll()
    t.play("click right; wait 1; shot n27-nether-cast")
    if loaded:
        t.check("the float is there while its owner is less than 32 blocks off by the numbers", there, there)
        t.check("the first click in the Nether draws it in", not t.since(mark, "add", name="fishing_bobber") and not t.ask_or_none("entity @e[type=fishing_bobber]"))
        mark = t.poll()
        t.play("click right; wait 1; shot n27-nether-cast")
        t.check("the second one casts anew", len(t.since(mark, "add", name="fishing_bobber")) == 1)
    t.check("a new cast in the Nether is one float, or the old one is drawn in", len(t.since(mark, "add", name="fishing_bobber")) <= 1)
    print(f"        floats shown in the Nether: {len(t.since(mark, 'add', name='fishing_bobber'))}")
    t.con(f"execute in minecraft:overworld run tp {t.N} 10.5 151 5.5 0 30", 4)
    t.told("the wolf waits", "entity @e[type=wolf]")
    seen = [m["type"] for m in wild.mobs(["wolf", "fishing_bobber"])]
    t.check("the client sees its wolf again, once", seen.count("wolf") == 1, seen)
    server = len(re.findall("YES", " ")) or t.ask_or_none("entity @e[type=fishing_bobber]")
    t.check("floats: client and server agree", bool(seen.count("fishing_bobber")) == bool(server), (seen, server))
    t.play("shot n28-home-rod; click right; wait 1.2; shot n29-home-cast")
    seen = [m["type"] for m in wild.mobs(["fishing_bobber"])]
    if not seen:
        t.play("click right; wait 1.2; shot n29-home-cast")
        seen = [m["type"] for m in wild.mobs(["fishing_bobber"])]
    t.check("casting works at home", len(seen) == 1, seen)
    t.play("click right; wait 0.6")
    t.check("and drawing in", not wild.mobs(["fishing_bobber"]))
    # A click on the wolf makes it sit: it still knows its owner.
    t.con(f"clear {t.N}", 0.05)
    t.con("data merge entity @e[type=wolf,limit=1] {NoAI:1b}", 0.05)
    t.con("tp @e[type=wolf,limit=1] 2.5 151 5.5", 0.3)
    hands.face(2.5, 151.4, 5.5, at=(2.5, 3.6))
    t.play("click right; wait 0.5; shot n30-wolf-sits")
    t.check("the wolf sits down at a click", seldom.told("wolf", "Sitting") == "1b", seldom.told("wolf", "Sitting"))
    t.con("data merge entity @e[type=wolf,limit=1] {NoAI:0b}", 0.8)
    t.play("shot n30-wolf-sits")
    t.con("fill 5 146 8 16 149 19 air", 0.05)
    t.con("forceload remove all", 0.05)
    end()


def away_loaded():
    """The same with the land at home kept loaded."""
    away_with(True)


def heaps():
    """A thousand things on the ground, taken up: the client counts what the server counts."""
    begin()
    t.con("gamerule block_drops true", 0.05)
    t.con("fill 3 151 3 16 154 16 white_wool", 0.1)
    n = 14 * 14 * 4
    mark = t.poll()
    begun = time.time()
    t.tp(1.5, 151, 1.5, -45, 25)
    t.con("fill 3 151 3 16 154 16 air destroy", 1.5)
    t.play("shot n31-heap")
    print(f"        {len(t.since(mark, 'add', name='item'))} items shown")
    time.sleep(2)
    known = {m["id"] for m in wild.mobs(["item"])}
    t.play("shot n32-heap-merged")
    server = pieces("distance=..40")
    t.check("client and server know as many heaps", abs(len(known) - server) <= max(3, server // 20), (len(known), server))
    for z in range(3, 18, 2):
        t.con(f"tp {t.N} 2.5 151 {z}.5 -90 20", 0.1)
        t.play("down ctrl; down w; wait 2.4; up w; up ctrl")
    time.sleep(1)
    t.con(f"tp @e[type=item] {t.N}", 1.5)
    client, server = sum(n_ for i, n_ in t.inventory().values() if i == t.ITEM["white_wool"]), t.server_has("white_wool")
    left = pieces("distance=..40")
    t.check(f"all {n} are in the inventory", client == server == n and not left, f"client {client}, server {server}, {left} heaps left, wanted {n}")
    t.play("tap e; wait 0.6; shot n33-inventory; tap esc; wait 0.3")
    # Different ones, which do not merge.
    t.con(f"clear {t.N}", 0.05)
    for k in range(400):
        t.con(f"summon item {4 + k % 20 * 0.6:.1f} 151 {4 + k // 20 * 0.6:.1f} {{PickupDelay:40s,Item:{{id:\"minecraft:stick\",count:1,components:{{\"minecraft:custom_name\":\"n{k}\"}}}}}}", 0)
    time.sleep(1)
    t.tp(10.5, 151, 1.5, 0, 25)
    t.play("shot n34-single; wait 0.3")
    known = len(wild.mobs(["item"]))
    server = pieces("distance=..40")
    t.check("four hundred single things: client and server", abs(known - server) < 5 and server > 350, (known, server))
    t.con(f"tp {t.N} 10.5 151 10.5", 2)
    t.con(f"tp @e[type=item] {t.N}", 1.5)
    full = sum(1 for k, _ in t.inventory().items() if k < 36)
    t.check("a full inventory takes 36 and leaves the rest", full == 36 and pieces("distance=..40") == server - 36, (full, pieces("distance=..40")))
    t.con("kill @e[type=item]", 0.5)
    t.check("they are gone for the client too", not wild.mobs(["item"]), len(wild.mobs(["item"])))
    truth("n35-after-heaps")
    end()


def cannon():
    """A TNT cannon of water and obsidian, fired at a wall three times: the crater is the same for client and server."""
    begin("creative")
    t.con("fill -10 150 0 90 150 20 stone", 0.05)
    t.con("fill -10 151 0 90 165 20 air", 0.05)
    t.con("fill 50 151 2 54 162 18 stone_bricks", 0.05)
    t.con("gamerule block_drops true", 0.05)

    def load():
        for line in ("fill 8 150 8 20 150 12 obsidian", "fill 9 151 9 19 152 11 obsidian", "fill 10 151 10 18 152 10 air", "setblock 19 152 10 air", "setblock 10 151 10 water"):
            t.con(line, 0.03)
        time.sleep(2.5)

    t.con(f"gamemode spectator {t.N}", 0.05)
    booms = []
    for shot in range(3):
        load()
        t.tp(22.5, 160, 26.5, -120, 25, settle=1.5)
        mark = t.poll()
        t.con("fill 11 151 10 17 151 10 tnt", 0.02)
        t.con("fill 11 152 10 17 152 10 redstone_block", 1.9)
        t.con("fill 11 152 10 17 152 10 air", 0.05)
        t.con("setblock 19 152 10 tnt", 0.02)
        t.con("setblock 19 153 10 redstone_block", 0.05)
        t.con("setblock 19 153 10 air", 0.3)
        shown = t.since(mark, "add", name="tnt")
        time.sleep(0.9)
        t.play(f"shot n36-cannon-{shot}")
        time.sleep(3.8)
        b = [(round(f["x"], 1), round(f["y"], 1), round(f["z"], 1)) for f in t.since(mark, "boom")]
        gone = {i for f in t.since(mark, "gone") for i in f["ids"]}
        booms.append(b)
        t.check(f"shot {shot + 1}: eight TNT shown, eight bursts, all gone", len(shown) == 8 and len(b) == 8 and all(f["id"] in gone for f in shown), (len(shown), len(b), len([f for f in shown if f["id"] in gone])))
        print("        bursts", b)
    t.check("the last one flew", all(b and max(x for x, _, _ in b) > 24 for b in booms), booms)
    truth("n37-crater", cam=(38.5, 168, 10.5, -90, 35), bar=False)
    t.con("kill @e[type=!player]", 0.05)
    t.con("fill -10 150 0 90 165 20 air", 0.1)
    t.con("fill 0 150 0 20 150 20 grass_block", 0.05)
    end()


def mortal():
    """Dying with a window open and something on the cursor, in the Nether, by an explosion; and coming back."""
    begin()
    t.con("setblock 10 151 8 chest{Items:[{Slot:0b,id:\"minecraft:diamond\",count:7}]}", 0.05)
    for n, name in enumerate(("with a chest open", "again")):
        t.con("kill @e[type=item]", 0.05)
        t.con(f"clear {t.N}", 0.05)
        t.give("apple", 6)
        hands.face(10.5, 151.5, 8.5, at=(10.5, 11))
        mark = t.poll()
        t.play(f"click right; wait 0.8; at {497 + 35.6 * t.slot('apple'):.0f} 496; click; wait 0.3")
        t.con(f"kill {t.N}", 0.2)
        t.check(f"{name}: dies", t.wait(mark, "died", 2))
        t.play(f"wait 1.2; shot n38-dead-{n}")
        t.respawn()
        t.tp(10.5, 151, 13.5, 180, 30, settle=1)
        apples = sum(int(v) for v in re.findall(r'YES', '')) or pieces("distance=..20")
        t.play(f"shot n39-back-{n}")
        t.check(f"{name}: the apples lie there", apples >= 1 or t.server_has("apple") == 6, (apples, t.server_has("apple")))
        seen = len(wild.mobs(["item"]))
        t.check(f"{name}: the client sees them once", seen == pieces("distance=..40"), (seen, pieces("distance=..40")))
        for x, z in ((10.5, 11), (9, 10), (12, 10), (9, 12.5), (12, 12.5), (10.5, 14)):
            t.con(f"tp {t.N} {x} 151 {z}", 0.3)
        t.con(f"tp @e[type=item] {t.N}", 1.2)
        t.check(f"{name}: six apples again, no more", t.server_has("apple") == 6 == t.have("apple"), (t.server_has("apple"), t.have("apple")))
    mark = t.poll()
    t.con(f"{NETHER} fill 6 129 6 12 129 12 stone", 0.2)
    t.con(f"{NETHER} tp {t.N} 8.5 130 8.5 0 30", 4)
    mark = t.poll()
    t.con(f"execute at {t.N} run summon tnt ~ ~ ~ {{fuse:1,explosion_power:9.0f}}", 0.4)
    t.check("in the Nether: a blast kills", t.wait(mark, "died", 3), t.since(mark, "health")[-3:])
    t.play("wait 1.2; shot n40-dead-nether")
    mark = t.respawn()
    r = t.since(mark, "respawn")
    t.check("back in the overworld", r and r[-1]["dim"].endswith("overworld"), r)
    t.play("down w; wait 1; up w; wait 0.4; shot n41-back-from-nether")
    agree("after coming back from the Nether")
    truth("n42-after-deaths")
    end()


def pushes():
    """The five piston scenes of PUSH/scenes.mjs, for a bot to learn from: run it with TRACE=1. TRIES each."""
    import subprocess
    begin()
    subprocess.run(["node", os.environ["PUSH"] + "/scenes.mjs", "pack", f"{t.RUN}/world/datapacks/c"], check=True)
    t.con("reload", 1.5)
    t.con("gamerule log_admin_commands false", 0.05)
    for name in ("plain", "slime", "up", "row", "wall"):
        backs = 0
        for k in range(int(os.environ.get("TRIES", 5))):
            t.con(f"function c:r/{name}/set", 1 + LAG / 250 + random.random())  # who stands still says where every 20 ticks: at any moment
            mark = t.poll()
            t.con(f"function c:r/{name}/go", 1.6 + LAG / 250 + k * 0.013)
            backs += len(t.since(mark, "put"))
            at = t.last("at")
            print(f"        {name} {k}: from {mark} to {t.poll()}, put back {len(t.since(mark, 'put'))}, ends {at['x']:.2f} {at['y']:.2f} {at['z']:.2f}", flush=True)
        print(f"        {name}: put back {backs}", flush=True)
    end()


def tries(name, before, act, moved=None, n=0, most=0, near=0.25, vehicle=False):
    """The same movement several times over the slow line: one check for all of them, with the figures of each."""
    backs, wrong, far, short = [], [], [], []
    n = n or int(os.environ.get("TRIES", 5))
    for k in range(n):
        before(k)
        mark = t.poll()
        act(k)
        time.sleep(0.5 + LAG / 250)
        t.poll()
        puts = t.since(mark, "vehicle", **{"from": "server"}) if vehicle else t.since(mark, "put")
        backs.append(len(puts))
        if len(puts) > most:
            wrong.append([[round(f[c], 2) for c in "xyz"] for f in puts[:3]])
        where = t.con(f"data get entity @e[type={vehicle},limit=1] Pos", 0.1) if vehicle else said("Pos")
        p = [float(v) for v in re.findall(r"-?[\d.]+(?=d)", where)]
        c = (t.since(mark, "vehicle", **{"from": "client"}) if vehicle else t.since(mark, "at"))[-1:] or [t.last("at")]
        far.append(round(math.dist(p, [c[0][q] for q in "xyz"]), 2) if len(p) == 3 and c[0] else 99)
        if moved:
            short.append(round(moved(mark), 2))
    print(f"        {name}: put back {backs}, apart {far}, moved {short}", flush=True)
    t.check(f"{name}, {LAG} ms: not pulled back", not wrong, f"{len(wrong)} of {n}: {wrong[:3]}")
    if near:
        t.check(f"{name}, {LAG} ms: both have the player at the same place", max(far) < near, far)
    if moved:
        t.check(f"{name}, {LAG} ms: it moves the player", min(short) > 0, short)


def way(mark, axes="xyz", kind="at"):
    """How far the player got from where they were, at most."""
    a = t.since(mark, kind)
    return max([math.dist([a[0][c] for c in axes], [f[c] for c in axes]) for f in a]) if a else 0


def floor(block="obsidian", length=20):
    t.con(f"fill 0 151 0 20 165 {length} air", 0.05)
    t.con(f"fill 0 150 0 20 150 {length} {block}", 0.05)


def lag_thrown():
    """Knockback, explosions and wind charges over a slow line."""
    begin()
    floor()
    t.con("gamerule fall_damage false", 0.05)
    t.con(f"effect give {t.N} resistance infinite 3 true", 0.05)
    t.con(f"effect give {t.N} regeneration infinite 4 true", 0.05)
    t.con("summon husk 10.5 151 6.5 {NoAI:1b,Silent:1b,PersistenceRequired:1b}", 0.3)

    hits = []

    def struck(k):
        mark = t.poll()
        t.con(f"damage {t.N} 1 minecraft:mob_attack by @e[type=husk,limit=1]", 0.9)
        hits.append(len(t.since(mark, "hurt", id=t.me(), by="mob_attack")))

    tries("struck, standing", lambda k: t.tp(10.5, 151, 8.5, 180, 0, settle=1 + random.random() / 2), struck, way)

    def walking(k):
        t.play("down w")
        struck(k)
        t.play("up w; wait 0.2")

    tries("struck, walking against it", lambda k: t.tp(10.5, 151, 12.5, 180, 0, settle=1), walking, way)
    t.con("fill 5 151 10 15 153 10 stone", 0.05)
    tries("struck, a wall behind", lambda k: t.tp(10.5, 151, 9.6, 180, 0, settle=1), struck)
    t.con("fill 5 151 10 15 153 10 air", 0.05)
    t.con("kill @e[type=husk]", 0.05)
    t.check(f"struck, {LAG} ms: every blow landed", hits and min(hits) > 0, hits)

    def boom(k):
        t.con("summon tnt 10.5 151 7.5 {fuse:1}", 1.6)

    tries("thrown by TNT", lambda k: t.tp(10.5 + 0.2 * k, 151, 10.5, 180, 0, settle=1 + random.random() / 2), boom, way)
    t.con("fill 5 151 13 15 155 13 stone", 0.05)
    tries("thrown by TNT against a wall", lambda k: t.tp(10.5, 151, 11.5, 180, 0, settle=1), boom)
    t.con("fill 5 151 13 15 155 13 air", 0.05)

    def wind(k):
        main("wind_charge", 4)
        t.play(("tap space; wait 0.1; " if k % 2 else "") + "click right; wait 2.2")

    tries("wind charge at the feet", lambda k: t.tp(10.5, 151, 10.5, 0, 90, settle=1), wind, lambda m: way(m, "y"))
    t.con("fill 5 151 13 15 155 13 stone", 0.05)
    tries("wind charge at a wall", lambda k: t.tp(10.5, 151, 11.7, 0, 30, settle=1), lambda k: (main("wind_charge", 4), t.play("click right; wait 1.5")), way)
    t.con(f"effect clear {t.N}", 0.05)
    floor("grass_block")
    end()


def lag_ridden():
    """Boats and a horse over a slow line."""
    begin()
    t.con(f"tp {t.N} 10.5 151 40.5", 1.5)
    floor("stone", 80)
    t.con("fill 1 150 1 19 150 40 water", 0.05)
    t.con("fill 0 149 0 20 149 80 stone", 0.05)
    kill = lambda kind: t.con(f"kill @e[type={kind}]", 0.1)

    def mounted(kind, nbt, x, y, z):
        def go(k):
            t.con(f"ride {t.N} dismount", 0.1)
            kill(kind)
            t.tp(x, y + 1, z, 0, 0, settle=0.4)
            t.con(f"summon {kind} {x} {y} {z} {nbt}".strip(), 0.3)
            t.con(f"ride {t.N} mount @e[type={kind},limit=1]", 1.0)
        return go

    far = lambda m: way(m, "xz", "vehicle") - 2
    keys = lambda text: lambda k: t.play(text)
    tries("a boat on water", mounted("oak_boat", "", 10.5, 150.6, 4.5), keys("down w; wait 2; down a; wait 0.7; up a; wait 0.7; up w; wait 0.5"), far, near=0.7, vehicle="oak_boat")
    tries("a boat against the shore", mounted("oak_boat", "", 4.5, 150.6, 34.5), keys("down w; wait 2.5; up w; wait 0.4"), far, n=3, near=0.7, vehicle="oak_boat")
    t.con("fill 1 150 1 19 150 78 blue_ice", 0.05)
    tries("a boat on blue ice", mounted("oak_boat", "", 10.5, 151, 4.5), keys("down w; wait 1.8; up w; down s; wait 0.8; up s; wait 0.4"), far, near=0.9, vehicle="oak_boat")
    t.con(f"ride {t.N} dismount", 0.1)
    kill("oak_boat")  # or the step would be built into it
    t.con("fill 0 150 0 20 150 80 grass_block", 0.05)
    t.con("fill 0 151 30 20 151 80 stone", 0.05)  # a step up
    saddled = "{Tame:1b,attributes:[{id:\"minecraft:movement_speed\",base:0.25d},{id:\"minecraft:jump_strength\",base:0.8d}]," + seldom.SADDLE + "}"
    tries("a horse, up a step", mounted("horse", saddled, 10.5, 151, 18.5), keys("down w; wait 2.2; up w; wait 0.5"), far, near=0.7, vehicle="horse")
    tries("a horse that jumps", mounted("horse", saddled, 10.5, 151, 4.5), keys("down w; wait 0.6; down space; wait 0.6; up space; wait 1.2; up w; wait 0.6"), lambda m: way(m, "y", "vehicle") - 1, near=0.7, vehicle="horse")
    t.con(f"ride {t.N} dismount", 0.1)
    kill("horse")
    t.con(f"tp {t.N} 10.5 152 10.5", 1)
    floor("air", 80)
    t.con("fill 0 149 0 20 149 80 air", 0.05)
    floor("grass_block")
    end()


def lag_flown():
    """Starting to glide, ender pearls and bubble columns over a slow line."""
    begin()
    t.con("gamerule fall_damage false", 0.05)
    t.con(f"effect give {t.N} resistance infinite 4 true", 0.05)
    t.con("fill 0 150 0 20 150 80 grass_block", 0.05)
    t.con(f"item replace entity {t.N} armor.chest with elytra", 0.2)
    glided = []

    def glide(text):
        def go(k):
            t.play(text)
            glided.append("1b" in said("FallFlying"))
        return go

    tries("gliding, begun while falling", lambda k: t.tp(10.5, 230, 10.5, 0, 5, settle=0.3 + 0.07 * k), glide("tap space; wait 1.2"), lambda m: way(m, "xz") - 4, near=0)
    t.con("fill 9 180 0 12 180 12 stone", 0.1)
    tries("gliding, begun with a jump off an edge", lambda k: t.tp(10.5, 181, 6.5, 0, 0, settle=0.8), glide("down ctrl; down w; wait 1; tap space; wait 0.4; tap space; wait 1.2; up w; up ctrl"), lambda m: way(m, "xz") - 8, near=0)
    t.check(f"gliding, {LAG} ms: the server has it gliding every time", all(glided), glided)
    t.con("fill 9 180 0 12 180 12 air", 0.1)
    t.con(f"item replace entity {t.N} armor.chest with air", 0.1)

    def pearl(text):
        def go(k):
            main("ender_pearl", 4)
            t.play(text)
        return go

    tries("an ender pearl, standing", lambda k: t.tp(10.5, 151, 4.5, 0, 10, settle=0.8), pearl("click right; wait 2.2"), lambda m: way(m, "xz") - 5, most=1)
    tries("an ender pearl, walking on", lambda k: t.tp(10.5, 151, 4.5, 0, 20, settle=0.8), pearl("down w; wait 0.4; click right; wait 1.8; up w; wait 0.4"), lambda m: way(m, "xz") - 5, most=1)
    t.con("fill 4 151 24 16 160 24 stone", 0.05)
    tries("an ender pearl at a wall", lambda k: t.tp(10.5, 151, 14.5, 0, -10, settle=0.8), pearl("click right; wait 1.8"), lambda m: way(m, "xz") - 5, most=1)
    t.con("fill 4 151 24 16 160 24 air", 0.05)
    for name, block, at, moved in (("rising", "soul_sand", 151, lambda m: way(m, "y") - 6), ("sinking", "magma_block", 160, lambda m: way(m, "y") - 6)):
        t.con("fill 9 150 9 12 162 12 glass", 0.05)
        t.con("fill 10 151 10 11 162 11 water", 0.05)
        t.con(f"fill 10 150 10 11 150 11 {block}", 1.5)
        tries(f"a bubble column, {name}", lambda k: t.tp(11, at, 11, 0, 0, settle=0.02), lambda k: time.sleep(3), moved, near=0 if name == "rising" else 0.25)
        t.con("fill 9 151 9 12 162 12 air", 0.05)
    t.con(f"effect clear {t.N}", 0.05)
    t.con("fill 0 150 0 20 150 80 air", 0.05)
    t.con("fill 0 150 0 20 150 20 grass_block", 0.05)
    end()


SCENES = [pushes, lag_thrown, lag_ridden, lag_flown, both_hands, quick_turns, shoved, arms, broken_open, brew, elytra, riptide, suggestions, hover, bolts, away_with, away_loaded, heaps, cannon, mortal]
