#!/usr/bin/env python3
"""scenes.py DIR [SCENE ...]: plays scenes with the real client and judges them itself: nobody has to look at a picture.

Three witnesses: the server's console (`execute if ...`), the packets between client and server (proxy.mjs), and for F3 the
client's own text (f3read.py). Every check ends as
  ok       seen as vanilla would have it
  FAILED   the feature answered, but wrongly or not at all
  MISSING  the server says itself that it does not have a command the check needs
The exit code is 0 only when every check is ok. Without SCENE the basic tour runs; `all` runs everything. Pictures still land
in DIR/shots, for looking into a failure. BOT is the folder of our bot (default ../bot), KEEP=1 leaves everything running,
and a later call plays on with what still runs.
"""
import bisect, functools, json, math, os, re, subprocess, sys, time

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import battle, dims, explore, extras, f3read, handmade, hands, journeys, kept, looks, novel, quest, realms, returns, seldom, steps, wild

D = os.path.abspath(sys.argv[1])
RUN, N = f"{D}/run", "BmcTester"
BOT = os.path.abspath(os.environ.get("BOT", f"{HERE}/../bot"))
PORT = os.environ.get("PORT", "25871")
VIA = str(int(PORT) + 1)
# Numbers of 26.4.1, from vanilla's registries report.
ITEM = dict(stone=1, oak_planks=75, gold_block=140, oak_button=881, oak_boat=998, flint_and_steel=1028, apple=1030, coal=1033, diamond=1035,
            raw_iron=1040, iron_ingot=1041, raw_gold=1044, gold_ingot=1045, iron_sword=1068, diamond_shovel=1074, bread=1090, cookie=1260)
ENTITY = dict(item=74, oak_boat=92, zombie=156, player=161)
MENU = dict(chest=2, crafting=13, furnace=15)
SLEEPING, DEATH = 2, 3
results = []


class Missing(Exception):
    pass


class Broken(Exception):
    pass


def check(name, good, note=""):
    results.append(("ok" if good else "FAILED", name, "" if good else str(note)))
    print(f"{results[-1][0]:8}{name}" + (f"   ({note})" if not good and note != "" else ""), flush=True)
    return good


def missing(name, why):
    results.append(("MISSING", name, why))
    print(f"MISSING {name}   ({why})", flush=True)


def need(name, value, note=""):
    """A check that the rest of the scene cannot do without."""
    if not check(name, value, note):
        raise Broken
    return value


# ---- the witnesses

def rc(*args, port=PORT, ok=True):
    r = subprocess.run([sys.executable, "-I", f"{HERE}/rc.py", D, *args], env=dict(os.environ, PORT=port), capture_output=True, text=True)
    if r.returncode and ok:
        raise SystemExit(f"rc.py {args[0]}: {(r.stdout + r.stderr).strip()[-1500:]}")
    return r.stdout


def play(steps):
    rc("play", " ".join(steps.split()))


def log():
    try:
        return open(f"{RUN}/server.log", errors="replace").read()
    except OSError:
        return ""


def con(text, wait=0.25):
    """Types a line into the server's console and returns what the server's log gained."""
    before = len(log())
    with open(f"{RUN}/console", "w") as f:
        f.write(text + "\n")
    end = time.time() + 3
    while time.time() < end and len(log()) == before:
        time.sleep(0.03)
    time.sleep(wait)
    return log()[before:]


asked = 0


def ask(condition, context="", seconds=0.0):
    """Whether `execute CONTEXT if CONDITION` holds, or comes to hold within so many seconds."""
    global asked
    end = time.time() + seconds
    context = f"{context} ".lstrip()
    while True:
        asked += 1
        said = con(f"execute {context}if {condition} run say YES{asked}\nexecute {context}unless {condition} run say NO{asked}", 0.1)  # one of them is silent
        if f"] YES{asked}\n" in said:
            return True
        if f"] NO{asked}\n" not in said:
            lines = [re.sub(r"^\[.*?\] \[.*?\]: ", "", x) for x in said.splitlines() if x.strip()]
            raise Missing(f"execute if {condition}: {' / '.join(lines[:2])[:160] or 'no answer, as for a place that is not loaded'}")
        if time.time() >= end:
            return False
        time.sleep(0.4)


def ask_or_none(condition, context="", seconds=0.0):
    try:
        return ask(condition, context, seconds)
    except Missing:
        return None


def told(name, condition, context="", seconds=0.0, note=""):
    """A check by the server's console alone."""
    try:
        return check(name, ask(condition, context, seconds), note or f"not so: {condition}")
    except Missing as e:
        missing(name, e)


facts, facts_at = [], 0


kinds = {}  # kind: (places in facts, those facts), since a long session has hundreds of thousands


def poll():
    global facts_at
    with open(f"{RUN}/facts.jsonl", "rb") as f:
        f.seek(facts_at)
        data = f.read()
    whole = data[:data.rfind(b"\n") + 1]
    facts_at += len(whole)
    for x in whole.splitlines():
        f = json.loads(x)
        kinds.setdefault(f["k"], ([], []))
        kinds[f["k"]][0].append(len(facts))
        kinds[f["k"]][1].append(f)
        facts.append(f)
    return len(facts)


def since(mark, kind, **want):
    poll()
    at, found = kinds.get(kind, ((), ()))
    return [f for f in found[bisect.bisect_left(at, mark):] if all(f.get(k) == v for k, v in want.items())]


def wait(mark, kind, seconds, test=lambda f: True, **want):
    """The first such fact after the mark, waiting for it; None when it does not come."""
    end = time.time() + seconds
    while True:
        for f in since(mark, kind, **want):
            if test(f):
                return f
        if time.time() > end:
            return None
        time.sleep(0.1)


def last(kind, **want):
    found = since(0, kind, **want)
    return found[-1] if found else None


def me():
    return last("join")["me"]


def mine():
    """Every number the server has used for the player. It ought to be one, see same_number."""
    poll()
    return players(*(len(kinds.get(k, ((), ()))[0]) for k in ("join", "hurt", "died")))


@functools.lru_cache(1)
def players(*_):  # worked out again when one of these kinds has grown
    self = me()
    now = [f["id"] for f in since(0, "hurt") if f.get("type") is None and f["id"] >= self]
    return {self} | {f["who"] for f in since(0, "died")} | set(now)


def inventory():
    """{slot: (item, count)} as the client was told: 0-8 is the hotbar."""
    poll()
    out = {}
    for f in facts:
        if f["k"] == "join" or f["k"] == "respawn" and not f["keep"] & 1:
            out = {}
        elif f["k"] == "item" and f["at"] < 36:
            out[f["at"]] = (f["id"], f["n"])
    return {k: v for k, v in out.items() if v[1]}


def have(item):
    return sum(n for i, n in inventory().values() if i == ITEM[item])


counts = None  # whether the server's `clear NAME ITEM 0` counts rightly


def server_has(item, move=False):
    """How many the server itself says the player has. When its `clear NAME ITEM 0` cannot count, opening a chest makes the server
    send the whole inventory anew; that moves the player, so only with `move`. Otherwise None."""
    if counts:
        m = re.search(r"Found (\d+) matching", con(f"clear {N} {item} 0"))
        return int(m[1]) if m else 0
    if not move:
        return None
    con("setblock 19 151 18 air", 0.05)
    con("setblock 19 151 18 chest", 0.05)
    tp(19.5, 151, 20.5, 180, 30)
    mark = poll()
    play("click right; wait 0.7; tap esc; wait 0.3")
    if not since(mark, "open", type=MENU["chest"]):
        raise Broken("no chest opened to count the player's items")
    return have(item)


def can_count():
    global counts
    give("apple", 2)
    found = re.search(r"Found (\d+) matching", con(f"clear {N} apple 0"))
    counts = bool(found) and int(found[1]) == have("apple") > 0
    con(f"clear {N}")
    if not counts or have("apple"):
        missing("clear", "`clear NAME` and `clear NAME ITEM 0` do not work, items are counted by opening a chest")


def slot(item):
    at = [k for k, (i, _) in inventory().items() if i == ITEM[item] and k < 9]
    if not at:
        raise Missing(f"the client was never told of {item} in its hotbar: {inventory()}")
    return min(at)


def hold(item):
    play(f"tap {slot(item) + 1}; wait 0.3")


def give(item, n=1):
    before = have(item)
    con(f"give {N} {item} {n}")
    end = time.time() + 2
    while time.time() < end and have(item) < before + n:
        time.sleep(0.1)


def tp(x, y, z, yaw=0, pitch=0, settle=0.8):
    mark = poll()
    con(f"tp {N} {x} {y} {z} {yaw} {pitch}", 0.05)
    if not wait(mark, "put", 5):
        raise Broken("the client was not teleported")
    time.sleep(settle)


def clean(mode="survival"):
    """Whole and empty platform, empty hands."""
    con("fill 0 150 0 20 150 20 grass_block", 0.05)
    con("fill 0 151 0 20 155 20 air", 0.05)
    con(f"gamemode {mode} {N}")
    con(f"clear {N}")
    full = [k + 1 for k in inventory() if k < 9]
    if full:  # `clear` does not work yet: throw the hotbar away by hand
        play("; ".join(f"tap {k}; wait 0.1; tap ctrl+q; wait 0.1" for k in full))
    con("kill @e[type=item]", 0.05)


# ---- the scenes

second = None


def start():
    free = int(re.search(r"MemAvailable:\s+(\d+)", open("/proc/meminfo").read())[1]) // 1024
    if "server runs as" in (rc("status") if os.path.isdir(RUN) else ""):
        poll()
        if since(0, "left") and since(0, "left")[-1]["t"] > last("join")["t"]:
            raise SystemExit("the client has left the game that still runs: stop it first")
        can_count()
        return
    if free < 3000:
        raise SystemExit(f"only {free} MB of memory free, the client needs about 3000")
    os.makedirs(RUN, exist_ok=True)
    rc("fresh")
    print(rc("server").strip())
    rc("proxy", BOT, VIA)
    join()
    con("gamerule spawn_monsters false")
    con("time set noon")
    con("weather clear")
    con(f"gamemode spectator {N}")
    tp(8.5, 151, 12.5, settle=6)
    con("fill 0 150 0 20 150 20 grass_block")
    con(f"gamemode survival {N}")
    tp(8.5, 151, 12.5)
    told("platform", "block 8 150 10 grass_block")
    can_count()


def join():
    mark = poll()
    rc("client", port=VIA)
    if not check("join", wait(mark, "join", 70) and wait(mark, "at", 20), "the client did not join"):
        raise SystemExit(rc("status"))
    time.sleep(4)


def walk():
    clean()
    tp(10.5, 151, 18.5, 180, 0)
    mark = poll()
    play("down w; wait 2; up w; wait 0.6")
    at = since(mark, "at")
    far = 18.5 - at[-1]["z"] if at else 0
    check("walk", 7 < far < 10.5, f"{far:.2f} blocks in 2 s, about 8.6 expected")
    if at:
        p = at[-1]
        told("server agrees where", f"entity @a[name={N},x={p['x']},y={p['y']},z={p['z']},distance=..0.3]")


def dig():
    clean()
    con("fill 8 150 10 8 150 10 grass_block")
    give("diamond_shovel")
    tp(8.5, 151, 12.5, 180, 45)
    hold("diamond_shovel")
    play("hold left; wait 1.5; release left; wait 0.4; shot 03-dug")
    told("dug", "block 8 150 10 air")
    give("oak_planks", 64)
    con("setblock 5 151 10 air")
    tp(5.5, 151, 12.5, 180, 45)
    hold("oak_planks")
    planks = have("oak_planks")
    play("click right; wait 0.6")
    told("placed by hand", "block 5 151 10 oak_planks")
    check("one plank used", have("oak_planks") == planks - 1, f"the client was told of {have('oak_planks')}, before {planks}")


def menus():
    clean()
    con("setblock 8 151 10 crafting_table")
    con("setblock 11 151 10 chest")
    give("oak_planks", 5)
    tp(8.5, 151, 12.5, 180, 30)
    had, mark = have("oak_button"), poll()
    play("click right; wait 0.8")
    if check("crafting opens", wait(mark, "open", 1, type=MENU["crafting"])):
        x = 497 + 35.6 * slot("oak_planks")
        play(f"at {x:.0f} 496; click; wait 0.2; at 576 279; click right; wait 0.2; at {x:.0f} 496; click; wait 0.4; shot 04-crafting")
        made = wait(mark, "box", 1, at=0, id=ITEM["oak_button"])
        check("recipe found", made, "no button in the result slot")
        play("down shift; at 728 279; click; wait 0.3; up shift; wait 0.2; tap esc; wait 0.4")
        n = server_has("oak_button", move=True)
        check("crafted item taken", n == had + 1, f"the server has {n}, before {had}")
    tp(11.5, 151, 12.5, 180, 30)
    mark = poll()
    play("click right; wait 0.8; shot 05-chest; tap esc; wait 0.3")
    check("chest opens", since(mark, "open", type=MENU["chest"]))


def chat():
    con(f"gamemode survival {N}")
    play("cmd /gamemode creative")
    told("chat command", f"entity @a[name={N},gamemode=creative]", seconds=1)
    mark = poll()
    con("weather rain")
    check("rain", wait(mark, "game", 5, lambda f: f["event"] == 1 or f["event"] == 7 and f["param"] > 0), "the client was not told of rain")
    play("wait 3; shot 06-rain")
    mark = poll()
    con("weather clear")
    check("rain ends", wait(mark, "game", 12, lambda f: f["event"] == 2 or f["event"] == 7 and f["param"] == 0))


def letters():
    """Letters outside ASCII in commands and chat: the server stays, and they come back whole."""
    clean()
    seen = lambda: [x.split("[CHAT] ", 1)[1].rstrip("\n") for x in open(f"{D}/game-{N}/logs/latest.log", errors="replace") if "[CHAT] " in x]
    for typed, want in (("/me \u00e9", f"* {N} \u00e9"), (f"/msg {N} hi \U0001f600", f"{N} whispers to you: hi \U0001f600"),
                        ("/say \u00e9\U0001f600 x", f"[{N}] \u00e9\U0001f600 x"), ("\u00e9 \U0001f600", f"<{N}> \u00e9 \U0001f600")):
        before = len(seen())
        play(f"cmd {typed}; wait 0.3")
        check(f"{typed} is shown whole", want in seen()[before:], seen()[before:])
    play("shot 07-letters")
    mark = poll()
    play("cmd /\u00e9\U0001f600; cmd /gamemode \u00e9; cmd /give @s \U0001f600; cmd /tp \u00e9 \U0001f600")  # nonsense, refused
    told("the server still answers", f"entity @a[name={N}]", seconds=2)
    play("shot 08-refused")


def items():
    clean()
    tp(3.5, 151, 18.5, 180, 0)
    give("apple", 3)
    if have("apple") != 3:
        con(f"give {N} apple 1")
    start_n = have("apple")
    need("given items reach the client", start_n >= 3, f"told of {start_n} apples")
    hold("apple")
    mark = poll()
    play("tap q; wait 0.5")
    dropped = wait(mark, "add", 1, type=ENTITY["item"])
    check("dropped item appears", dropped, "no item entity was sent")
    n = server_has("apple")
    if n is not None:
        check("server counts the drop", n == start_n - 1, f"{n} left of {start_n}")
    play("wait 2.2; down w; wait 1.4; up w; wait 0.8; shot 10-pickup")
    check("pickup is shown", since(mark, "take", by=me()), "no take_item_entity for the player")
    client, server = have("apple"), server_has("apple", move=True)
    check("pickup", client == server == start_n, f"client told of {client}, server has {server}, before {start_n}")


def redstone():
    con(f"gamemode survival {N}")
    for c in ("2 151 3 lever[face=floor]", "2 151 2 redstone_wire", "2 151 1 redstone_lamp"):
        con(f"setblock {c}")
    tp(2.5, 151, 5.2, 180, 35)
    play("click right; wait 0.6; shot 11-redstone")
    told("redstone on", "block 2 151 1 redstone_lamp[lit=true]", seconds=1)
    play("click right; wait 0.6")
    told("redstone off", "block 2 151 1 redstone_lamp[lit=false]", seconds=1)


def furnace():
    clean()
    con("setblock 5 151 3 air")
    con("setblock 5 151 3 furnace")
    give("raw_gold")
    give("coal")
    tp(5.5, 151, 5.5, 180, 30)
    ore, coal, had = slot("raw_gold"), slot("coal"), have("gold_ingot")
    mark = poll()
    play("click right; wait 0.8")
    need("furnace opens", since(mark, "open", type=MENU["furnace"]))
    play(f"down shift; at {496 + 35.8 * ore:.0f} 493; click; wait 0.2; at {496 + 35.8 * coal:.0f} 493; click; up shift; wait 0.5")
    told("furnace burns", "block 5 151 3 furnace[lit=true]")
    check("furnace smelted", wait(mark, "box", 13, at=2, id=ITEM["gold_ingot"]), "no ingot in the output slot within 13 s")
    mark = poll()
    play("shot 12-furnace; down shift; at 712 279; click; up shift; wait 0.3; tap esc; wait 0.5")
    got = since(mark, "add") or since(mark, "xp")
    n = server_has("gold_ingot", move=True)
    check("ingot taken out", n == had + 1, f"the server has {n}, before {had}")
    check("smelting gives experience", got, "neither an orb nor experience was sent")


def with_second():
    global second
    if second and second.poll() is None:
        return
    second = subprocess.Popen(["node", f"{HERE}/second.mjs", BOT, PORT], stdin=subprocess.PIPE, stdout=open(f"{RUN}/second.log", "w"),
                              stderr=subprocess.STDOUT, text=True)
    if not need("second player joins", wait_log("Second joined the game", 15), "see run/second.log"):
        raise Broken
    con("op Second")  # else the protection of the spawn point, 16 blocks about it, refuses their clicks


def bot(line):
    second.stdin.write(line + "\n")
    second.stdin.flush()


def wait_log(text, seconds):
    end = time.time() + seconds
    while text not in log():
        if time.time() > end:
            return False
        time.sleep(0.2)
    return True


def two():
    con(f"gamemode survival {N}")
    tp(15.5, 151, 19.5, 180, 10)
    mark = poll()
    with_second()
    con("tp Second 18.5 151 12.5")
    check("second player seen", wait(mark, "add", 6, type=ENTITY["player"]), "the client was not told of the player")
    bot("circle 15.5 151 12.5")
    play("wait 3; shot 13-second-player")
    told("second player walks", "entity @a[name=Second,x=15.5,y=151,z=12.5,distance=..3.5]")
    bot("stand")


def heal():
    """Full health for the next scene, however the server can do it."""
    if (last("health") or {"health": 20})["health"] < 20:
        con(f"effect give {N} instant_health 1 10")
        time.sleep(0.5)


def fall():
    clean()
    heal()
    con("difficulty normal")
    tp(10.5, 151, 5.5)
    mark = poll()
    tp(10.5, 154, 5.5, settle=1.5)
    check("3 blocks do not hurt", not since(mark, "hurt", id=me()) and all(f["health"] == 20 for f in since(mark, "health")))
    mark = poll()
    tp(10.5, 161, 5.5, settle=2)
    low = [f["health"] for f in since(mark, "health")]
    check("10 blocks take 7 points", low and low[0] == 13, f"health sent: {low[:4] or 'never'}")
    give("diamond", 5)
    mark = poll()
    tp(10.5, 191, 5.5, settle=0)
    died = wait(mark, "died", 6)
    if not check("40 blocks kill", died, f"no death; health sent: {[f['health'] for f in since(mark, 'health')][:4] or 'never'}"):
        return
    check("health 0 is sent", any(f["health"] <= 0 for f in since(mark, "health")))
    check("the death names the client's own number", died["who"] == me(), f"the client is {me()}, player_combat_kill says {died['who']}")
    check("death message", died["text"].startswith("death.fell.accident.generic"), died["text"])
    check("the console tells of the death", wait_log(f"{N} fell from a high place", 1), "nothing in the server's log")
    check("the items are dropped", wait(mark, "add", 1, type=ENTITY["item"]), "no item entity was sent")
    play("wait 1.5; shot 20-death")
    told("the server's selectors find those items", "entity @e[type=item,x=10,y=151,z=5,distance=..9]")  # they fly up to seven blocks
    respawn()
    con("kill @e[type=item]")
    n = server_has("diamond", move=True)
    check("inventory is empty", not inventory() and not n, f"client told of {inventory()}, server has {n} diamonds")
    same_number("after a respawn")


def same_number(when):
    """The client keeps the entity number of its first login for good, so the server has to as well."""
    con(f"gamemode survival {N}")
    tp(10.5, 151, 5.5)
    mark = poll()
    tp(10.5, 157, 5.5, settle=1.8)
    hurt = since(mark, "hurt")
    check(f"the player's entity number stays, {when}", hurt and hurt[0]["id"] == me(), f"the client is {me()}, damage came for {[h['id'] for h in hurt]}")


def respawn():
    """Presses the death screen's first button and checks what comes."""
    mark = poll()
    play("at 640 344; click; wait 1.5")
    if not since(mark, "asks", action=0):
        play("tap tab; wait 0.2; tap enter; wait 1.5")
    need("respawn button works", since(mark, "asks", action=0), "the client sent no respawn request, see shots/20-death.png")
    need("respawned", wait(mark, "respawn", 3))
    check("full health again", wait(mark, "health", 3, lambda f: f["health"] == 20), f"last sent: {last('health')}")
    check("put at a spawn point", wait(mark, "put", 5))
    time.sleep(2)
    return mark


def drown():
    clean()
    heal()
    con("difficulty normal")
    con("fill 8 151 4 12 155 8 glass")
    con("fill 9 151 5 11 155 7 water")
    mark = poll()
    tp(10.5, 151, 6.5, settle=0)
    began = time.time() * 1000
    hurt = wait(mark, "hurt", 19, id=me())
    air = [f["air"] for f in since(mark, "air")]
    check("the air goes down", air and min(air) < 100, f"air sent: {air[:3]}")
    if check("drowning hurts", hurt, "no damage within 19 s"):
        check("after 16 seconds", 14.5 < (hurt["t"] - began) / 1000 < 17.5, f"after {(hurt['t'] - began) / 1000:.1f} s")
        low = [f["health"] for f in since(mark, "health")]
        check("by 2 points", low and low[0] == 18, f"health sent: {low[:3]}")
    play("shot 26-drowning")
    mark = poll()
    tp(10.5, 151, 15.5, settle=4.5)
    air = [f["air"] for f in since(mark, "air")]
    check("the air comes back", air and air[-1] == 300, f"air sent: {air[-3:]}")
    con("fill 8 151 4 12 155 8 air")


def eat():
    clean()
    heal()
    con("difficulty normal")
    tp(10.5, 151, 5.5, 0, 0)
    mark = poll()
    con(f"effect give {N} hunger 3 255 true")
    food, gives, fills = "bread", 5, 6
    if not wait(mark, "health", 4, lambda f: f["food"] <= 14):
        # No hunger effect: healing makes hungry too, down to 17, where a cookie fits.
        missing("hunger effect", "`effect give NAME hunger` does not lower the food bar")
        food, gives, fills = "cookie", 2, 0.4
        tp(10.5, 168, 5.5, settle=0)
        check("healing makes hungry", wait(mark, "health", 40, lambda f: f["food"] == 17), f"last sent: {last('health')}")
    con(f"effect clear {N}")
    time.sleep(1.2)
    give(food, 3)
    hold(food)
    had = have(food)
    before = last("health")
    if not before["food"] <= 17:
        raise Broken(f"food is {before['food']}")
    mark = poll()
    play("hold right; wait 1.2; release right; wait 0.4")
    check("stopping early eats nothing", have(food) == had and not [f for f in since(mark, "health") if f["food"] > before["food"]])
    before, mark = last("health"), poll()
    play("hold right; wait 1.9; shot 21-eating; release right; wait 0.6")
    check("the client uses the item", since(mark, "use_item"), "no use_item was sent")
    fed = [f for f in since(mark, "health") if f["food"] > before["food"]]
    check(f"{food} gives {gives} food", fed and fed[0]["food"] == before["food"] + gives, f"from {before['food']} to {fed[0]['food'] if fed else 'the same'}")
    check(f"{food} gives {fills} saturation", fed and abs(fed[0]["saturation"] - min(before["saturation"] + fills, fed[0]["food"])) < 0.1, f"{before} -> {fed[:1]}")
    check("one is gone", have(food) == had - 1, f"the client was told of {have(food)}, before {had}")


def fight():
    clean()
    heal()
    con("difficulty normal")
    con("time set midnight")
    con("kill @e[type=zombie]")
    give("iron_sword")
    tp(10.5, 151, 8.5, 0, 12)
    hold("iron_sword")
    for a in ("9 151 7 11 153 7", "9 151 8 9 153 14", "11 151 8 11 153 14"):  # a lane, so that knocks do not end in the sea
        con(f"fill {a} glass", 0.05)
    mark = poll()
    con("summon zombie 10.5 151 13.5 {CanPickUpLoot:0b}")  # with data it gets no weapon by chance: one in a hundred has a shovel or a sword
    z = wait(mark, "add", 3, type=ENTITY["zombie"])
    if not z:
        raise Missing("summon zombie shows the client no zombie")
    check("zombie comes and hurts", wait(mark, "hurt", 12, lambda f: f["id"] in mine()), "no damage to the player within 12 s")
    hits = [f["health"] for f in since(mark, "health") if f["health"] < 20]
    check("health drops by a zombie's hit", hits and hits[0] in (17, 16.5), f"health sent: {hits[:3]}")
    mark = poll()
    for _ in range(4):
        play("click; wait 0.7; click; wait 0.7; click; wait 0.7; click; wait 0.5")
        if since(mark, "event", id=z["id"], event=DEATH):
            break
    play("shot 22-fight")
    need("the client attacks", since(mark, "attack", id=z["id"]), "no attack on the zombie was sent")
    need("the zombie is hurt", since(mark, "hurt", id=z["id"]))
    check("the zombie dies", since(mark, "event", id=z["id"], event=DEATH), f"after {len(since(mark, 'hurt', id=z['id']))} hits")
    check("and is removed", wait(mark, "gone", 3, lambda f: z["id"] in f["ids"]))
    left = ask_or_none("entity @e[type=zombie,x=10,y=151,z=10,distance=..20]")
    check("the server has none left", left is False, f"answer: {left}")
    check("experience for the kill", wait(mark, "xp", 4, lambda f: f["total"] > 0) or since(mark, "add"), "neither orb nor experience")
    con("time set noon")


def boat():
    clean()
    con("fill 0 149 -24 20 150 -4 stone")
    con("fill 1 150 -23 19 150 -5 water")
    con("fill 0 151 -24 20 154 -4 air")
    con("kill @e[type=oak_boat]")
    give("oak_boat")
    tp(10.5, 151, -3.5, 180, 40)
    hold("oak_boat")
    boats, mark = have("oak_boat"), poll()
    play("click right; wait 0.8; shot 23-boat")
    b = wait(mark, "add", 1, type=ENTITY["oak_boat"])
    if check("boat placed by hand", b, "no boat was sent to the client"):
        check("the boat item is gone", have("oak_boat") == boats - 1, f"the client was told of {have('oak_boat')}")
    else:
        con("summon oak_boat 10.5 151 -5.6")
        b = wait(mark, "add", 2, type=ENTITY["oak_boat"])
        if not b:
            raise Missing("summon oak_boat shows no boat either")
    play("click right; wait 0.8")
    need("the player sits in it", wait(mark, "riders", 2, lambda f: me() in f["ids"], on=b["id"]), "no set_passengers with the player")
    mark = poll()
    play("down w; wait 1.6; up w; wait 0.3; shot 24-rowing")
    way = since(mark, "vehicle", **{"from": "client"})
    far = math.dist((way[0]["x"], way[0]["z"]), (way[-1]["x"], way[-1]["z"])) if way else 0
    check("rowing moves it", far > 3, f"{far:.1f} blocks")
    check("the server does not push it back", not since(mark, "vehicle", **{"from": "server"}), "it sent move_vehicle corrections")
    mark = poll()
    play("down a; wait 1; up a; wait 1")
    turn = since(mark, "vehicle", **{"from": "client"})
    yaw = abs((turn[-1]["yaw"] - turn[0]["yaw"] + 180) % 360 - 180) if turn else 0
    check("steering turns it", yaw > 15, f"{yaw:.0f} degrees")
    check("the paddles are reported", [f for f in since(mark, "paddle") if f["left"] != f["right"]])
    end = last("vehicle", **{"from": "client"})
    if end:
        told("server agrees where the boat is", f"entity @e[type=oak_boat,x={end['x']},y={end['y']},z={end['z']},distance=..0.7]")
    mark = poll()
    play("tap shift 0.3; wait 0.8")
    check("getting out", wait(mark, "riders", 1, lambda f: not f["ids"], on=b["id"]) and wait(mark, "at", 1))


def clocks():
    """Every clock's ticks now, as a client reckons them: the last value sent for it, carried on with the game time."""
    out = {}
    for f in since(0, "time"):
        for c in f["clocks"]:
            out[c[0]] = (c[1], c[2], f["game"])
    now = last("time")["game"]
    return {k: ticks + (now - game) * rate for k, (ticks, rate, game) in out.items()}


def clock_near(value):
    """The clock that stands near this time of day."""
    near = [k for k, c in clocks().items() if abs(c % 24000 - value) < 400]
    if not near:
        raise Missing(f"no clock near {value} is sent to the client after `time set`: {clocks()}")
    return near[0]


def sleep():
    clean()
    con("difficulty peaceful")
    con("gamerule players_sleeping_percentage 100")
    for x in (3, 6):
        con(f"setblock {x} 151 13 red_bed[part=head,facing=south]")
        con(f"setblock {x} 151 12 red_bed[part=foot,facing=south]")
    with_second()
    bot("stand")
    tp(3.5, 151, 10.5, 0, 38)
    con("tp Second 6.5 151 10.5")
    con("time set noon")
    mark = poll()
    play("click right; wait 0.6")
    check("no sleep by day", not since(mark, "pose", pose=SLEEPING))
    check("the bed sets the spawn point", [f for f in since(mark, "chat") if "set_spawn" in f["text"] or "Respawn point set" in f["text"]], "no message about it")
    con("time set 14000")
    time.sleep(1.2)
    clock = clock_near(14000)
    now = lambda: clocks()[clock] % 24000
    mark = poll()
    play("click right; wait 1.5; shot 25-bed")
    lies = wait(mark, "pose", 2, pose=SLEEPING)
    need("the player lies in bed", lies, f"no sleeping pose; messages: {[f['text'] for f in since(mark, 'chat')][-2:]}")
    check("1 of 2 sleeping is told", [f for f in since(mark, "chat") if "sleep" in f["text"].lower() and "1" in f["text"]])
    time.sleep(7)
    check("one sleeper does not end the night", 14000 < now() < 15000, f"time {now():.0f}")
    mark = poll()
    bot("use 6 151 12")
    morning = wait(mark, "time", 12, lambda f: any(c[0] == clock and c[1] % 24000 < 1000 for c in f["clocks"]))
    check("two sleepers end the night", morning, f"time {now():.0f}")
    check("the player gets up", wait(mark, "pose", 3, lambda f: f["pose"] != SLEEPING))
    check("and is told to wake up", wait(mark, "animate", 1, action=0, type="player"), f"animate: {since(mark, 'animate')}")
    play("shot 28-morning")
    told("the server's player is at the bed", f"entity @a[name={N},x=3.5,y=151,z=12.5,distance=..3]")
    mark = poll()
    con(f"kill {N}")
    if check("kill works", wait(mark, "died", 3, who=me())):
        time.sleep(1.5)
        mark = respawn()
        p = last("put")
        check("respawn beside the bed", abs(p["x"] - 3.5) < 4 and abs(p["z"] - 12.5) < 4, f"at {p['x']:.1f} {p['y']:.1f} {p['z']:.1f}")


SPOTS = [("open platform", 10, 151, 10), ("shade under the platform", 10, 146, 10), ("beside a glowstone in the shade", 10, 146, 14), ("plains", -536, 70, 58),
         ("cave", -560, 40, 262), ("far out", 2000, 90, 2000), ("deep down", 300, -20, -300)]


def f3():
    con("time set noon")
    con("weather clear")
    con(f"gamemode spectator {N}")
    con("setblock 10 146 16 glowstone")
    jar = f"{D}/mc/versions/{json.load(open(f'{D}/mc/launch.json'))['version']}.jar"

    def text():
        rc("shot", "30-f3")
        return "\n".join(f3read.read(f"{D}/shots/30-f3.png", jar))

    server_light = True
    later = []
    tapped = False
    for name, x, y, z in SPOTS:
        # One chunk aside and back: F3 keeps an empty chunk after a teleport until another chunk is entered.
        tp(x + 16.5, y, z + 0.5, settle=4)
        tp(x + 0.5, y, z + 0.5, settle=1.5)
        seen = text()
        if "Biome:" not in seen and not tapped:
            tapped = True
            play("tap f3; wait 0.8")
            seen = text()
        biome = re.search(r"Biome: (\S+)", seen)
        light = re.search(r"Light: (\d+) \((\d+) sky, (\d+) block\)", seen)
        if not check(f"F3 can be read, {name}", biome and light, "see shots/30-f3.png"):
            continue
        biome, (total, sky, block) = biome[1], map(int, light.groups())
        cell = sent(x, y, z)
        told(f"biome, {name}", f"biome {x} {y} {z} {biome}", note=f"F3 shows {biome}, the chunk sent says {cell.get('biome')}")
        if "shade" in name:  # changed since the chunk was sent: the client reckoned this light itself, compare when it is sent anew
            later.append((name, x, y, z, sky, block))
        else:
            same_light(f"light as sent, {name}", sky, block, cell)
        if server_light:
            p = json.dumps({"type": "minecraft:location_check", "predicate": {"light": {"light": total}}})
            try:
                check(f"light at the server, {name}", ask(f"predicate {p}", f"positioned {x} {y} {z}"), f"not {total}, which F3 shows")
            except Missing as e:
                server_light = False
                missing("light at the server", e)
    for name, x, y, z, sky, block in later:
        tp(x + 0.5, y, z + 0.5, settle=4 if name == later[0][0] else 0.5)
        same_light(f"client and server reckon the same light, {name}", sky, block, sent(x, y, z))
    con("setblock 10 146 16 air")


def sent(x, y, z):
    """Biome and light the client was sent for a block."""
    mark = poll()
    rc("ask", f"cell {x} {y} {z}")
    return wait(mark, "cell", 3) or {}


def same_light(name, sky, block, cell):
    check(name, (sky, block) == (cell.get("sky"), cell.get("block")), f"F3: sky {sky}, block {block}; sent: {cell.get('sky')}, {cell.get('block')}")


def portals():
    clean("creative")
    con("fill 14 151 4 17 155 4 obsidian")
    con("fill 15 152 4 16 154 4 air")
    give("flint_and_steel")
    tp(15.5, 151, 6.5, 180, 17.2, settle=0.5)
    hold("flint_and_steel")
    play("click right; wait 0.8; shot 07-portal")
    told("portal lit", "block 15 152 4 nether_portal")
    mark = poll()
    con(f"tp {N} 15.5 152 4.5")
    check("nether", wait(mark, "respawn", 14, lambda f: f["dim"].endswith("the_nether")), "the client was sent to no other dimension")
    told("server agrees", "dimension minecraft:the_nether", f"as {N} at @s")
    play("wait 3; shot 08-nether")
    mark = poll()
    con(f"execute in minecraft:the_end run tp {N} 100 50 0 90 0")
    check("end", wait(mark, "respawn", 6, lambda f: f["dim"].endswith("the_end")))
    play("wait 4; shot 09-end")
    mark = poll()
    con(f"execute in minecraft:overworld run tp {N} 8.5 151 12.5")
    check("back in the overworld", wait(mark, "respawn", 6, lambda f: f["dim"].endswith("overworld")))
    time.sleep(3)
    same_number("after changing dimension")


def bounce(meanwhile=None, first=None):
    """Stops the server by its own command, starts it and joins again; `meanwhile` is called while it is down, `first` before joining."""
    global second
    if second:
        bot("quit")
        second = None
    mark = poll()
    con("stop")
    end = time.time() + 40
    while "server runs as" in rc("status") and time.time() < end:
        time.sleep(0.5)
    need("the server stops by itself", "server runs as" not in rc("status"), "still running 40 s after `stop`")
    check("the client is told", wait(mark, "kicked", 2) or wait(mark, "left", 2))
    rc("stop", "client")
    if meanwhile:
        meanwhile()
    print(rc("server").strip())
    if first:
        first()
    mark = poll()
    join()
    return mark


def restart():
    clean()
    con("setblock 1 151 19 gold_block")
    give("diamond", 7)
    give("bread", 2)
    mark = poll()
    con(f"experience set {N} 5 levels")
    xp = wait(mark, "xp", 2, level=5)
    tp(17.5, 151, 17.5, 90, 20, settle=2)
    kept, health, day = inventory(), last("health"), last("time")
    mark = bounce()
    p = wait(mark, "put", 5)
    check("same place", p and math.dist((p["x"], p["y"], p["z"]), (17.5, 151, 17.5)) < 0.6, f"put at {p and [round(p[c], 1) for c in 'xyz']}")
    check("same items", kept and inventory() == kept, f"before {kept}, after {inventory()}")
    if check("experience set is shown", xp, "no set_experience with level 5 came before the restart"):
        check("same experience", wait(mark, "xp", 2, level=5), f"{last('xp')}")
    if health:
        h = wait(mark, "health", 2)
        check("same health and food", h and (h["health"], h["food"]) == (health["health"], health["food"]), f"{health} -> {h}")
    tp(17.5, 151, 17.5, 90, 20, settle=5)  # when it is not the same place, these chunks still have to load
    told("placed block is still there", "block 1 151 19 gold_block")
    told("platform is still there", "block 8 150 14 grass_block")
    t = wait(mark, "time", 3)
    check("the time went on", t and day and t["game"] >= day["game"], f"{day and day['game']} -> {t and t['game']}")
    told("still in survival", f"entity @a[name={N},gamemode=survival]")


def home():
    """A scene starts alive and on the platform, whatever the one before left behind."""
    poll()
    life = [f["k"] for f in facts if f["k"] in ("died", "respawn", "join")]
    if life[-1] == "died":
        play("tap esc; wait 0.3; at 640 344; click; wait 2")
        if [f["k"] for f in facts[:poll()] if f["k"] in ("died", "respawn", "join")][-1] == "died":
            raise SystemExit("the player is dead and the respawn button does nothing")
    con(f"gamemode survival {N}")
    p = last("at") or last("put")
    if math.dist((p["x"], p["z"]), (10, 10)) > 60 or p["y"] < 100:
        con(f"gamemode spectator {N}")
        tp(8.5, 151, 12.5, settle=5)
        con(f"gamemode survival {N}")


TOUR = [walk, dig, menus, chat, items, redstone, furnace, two, portals]
MORE = [fall, drown, eat, fight, boat, sleep, f3, restart]
MORE += [wild.wild, wild.village, wild.night, wild.melee, wild.roam, wild.herd, wild.reload]
MORE += [battle.skeleton, battle.creeper, battle.lives, battle.orders, battle.tab, battle.summons, battle.zoo]
MORE += [hands.meals, hands.blows, hands.hunt, hands.guard, hands.throws, hands.fishing, hands.buckets, hands.farm, hands.cart, hands.decor, hands.trade, hands.keeping, hands.vessels]
MORE += [realms.bed, realms.awards, realms.ghost, realms.nether, realms.end, realms.taken]
MORE += [letters, journeys.gate, journeys.ferry, journeys.strong, journeys.loads, journeys.dialogs, journeys.structures, journeys.dragon, journeys.again, journeys.slay, journeys.darts, journeys.blast, journeys.pair]
MORE += [explore.maps, explore.shared, explore.treasure, explore.raid, explore.locator, explore.bar, explore.rules, explore.packed, explore.phantoms, explore.parrot, explore.farmer, explore.wither, explore.spawner, explore.bees, explore.windows, explore.switcher]
MORE += [extras.pack, extras.siege, extras.trap, extras.ink, extras.door, extras.explorer, extras.place, extras.packaward]
MORE += [novel.sparks, novel.eyes, novel.rods, novel.books, novel.picks, novel.carried, novel.seek, novel.creaking, novel.shriek, novel.counts]
MORE += [handmade.signs, handmade.jigsaw, handmade.golems, handmade.earned, handmade.bred, handmade.refused, handmade.bundle, handmade.vehicles]
MORE += [quest.journey, quest.chosen, quest.carved, quest.shown, quest.named, quest.strangers, looks.bottles, looks.clouds, looks.tipped, looks.rockets, seldom.arrives, seldom.allay, seldom.offended, seldom.jockeys, seldom.riding, seldom.pace, seldom.strides, seldom.homecoming, seldom.haggling, seldom.newborn, seldom.homemade, returns.boosted, returns.aboard, returns.below, returns.turning, returns.mounted, returns.ended, returns.benches, returns.pets, returns.pets_restart, returns.pets_later, returns.aloft, returns.rolled_burning, returns.rolled_flying, returns.abed, returns.bursting_dust]
MORE += [returns.crated, returns.hopping, returns.afoot, returns.shouldered, returns.spilled, returns.settled, returns.rolled_leaving, dims.dims, dims.dims_gates, dims.dims_kept, dims.dims_shared]
MORE += [kept.rebuilt, kept.reload_below, kept.grudges, kept.pets_nether, kept.pets_dead, kept.crossing, kept.reborn]
MORE += [steps.footsteps, steps.trodden, steps.half_bed, steps.on_cursor, steps.locate, steps.terralith, steps.caves, steps.hollow, steps.flat_noon, steps.leather, steps.mourned, steps.old_world, steps.many_ways, steps.highest, steps.sent_off, steps.pack_sounds, steps.in_order, steps.mount_effects]
SCENES = {s.__name__: s for s in TOUR + MORE}
steps.t = kept.t = dims.t = returns.t = quest.t = seldom.t = looks.t = handmade.t = novel.t = extras.t = explore.t = wild.t = battle.t = hands.t = realms.t = journeys.t = sys.modules[__name__]


def ending():
    """What the whole session has to be free of."""
    unread = sorted({f"{f['name']}: {f['why']}" for f in since(0, "unread")})
    check("every packet can be read", not unread, "; ".join(unread[:4]))
    kicked = [f["text"] for f in since(0, "kicked") if "clos" not in f["text"].lower() and "shutdown" not in f["text"].lower()]
    check("never disconnected", not kicked, kicked[:2])
    try:
        bad = [x.strip() for x in open(f"{D}/game-{N}/logs/latest.log", errors="replace") if re.search(r"/(ERROR|FATAL)\]", x)]
    except OSError:
        bad = ["no log"]
    bad = [x for x in bad if not re.search(r"user properties|narrator|Realms|SoundSystem|Failed to create backend Vulkan$", x)]
    check("no errors in the client's log", not bad, bad[:2])


def main():
    wanted = sys.argv[2:] or [s.__name__ for s in TOUR]
    wanted = list(SCENES) if wanted == ["all"] else wanted
    unknown = [w for w in wanted if w not in SCENES]
    if unknown:
        raise SystemExit(f"no scene {unknown[0]}; there are: {' '.join(SCENES)}, or all")
    try:
        start()
        for name in wanted:
            print(f"-- {name}", flush=True)
            try:
                home()
                SCENES[name]()
            except Missing as e:
                missing(name, e)
            except Broken as e:
                if e.args:
                    check(name, False, e)
            play("up w a s d shift; release left; release right")
        ending()
    finally:
        if second and second.poll() is None:
            second.terminate()
        if not os.environ.get("KEEP"):
            print(rc("stop", ok=False).strip())
    count = {k: sum(r[0] == k for r in results) for k in ("ok", "FAILED", "MISSING")}
    print(f"\n{count['ok']} of {len(results)} ok, {count['FAILED']} failed, {count['MISSING']} missing")
    sys.exit(count["ok"] != len(results))


main()
