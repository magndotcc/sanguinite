"""Scenes about the required resource pack, server links, sieges, trap horses, ink, doors, bought maps, /place and advancements of
a data pack, for scenes.py (`t` is that module). They need DIR/names.json."""
import hashlib, http.server, io, json, math, os, re, struct, threading, time, zipfile, zlib
import battle, explore, hands, journeys, realms, wild

t = None
WEB = int(os.environ.get("PORT", "25871")) + 2  # our own small web server, on this machine only


def again_with(*props):
    """Stops server and client and starts the server with these settings; the client stays out."""
    t.con("stop")
    end = time.time() + 40
    while "server runs as" in t.rc("status") and time.time() < end:
        time.sleep(0.5)
    t.need("the server stops by itself", "server runs as" not in t.rc("status"))
    t.rc("stop", "client")
    print(t.rc("server", *props).strip())


# ---- the resource pack

def picture(rgb):
    """A 16x16 PNG of one colour."""
    part = lambda kind, data: struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))
    rows = b"".join(b"\0" + bytes(rgb) * 16 for _ in range(16))
    return b"\x89PNG\r\n\x1a\n" + part(b"IHDR", struct.pack(">IIBBBBB", 16, 16, 8, 2, 0, 0, 0)) + part(b"IDAT", zlib.compress(rows)) + part(b"IEND", b"")


def make_pack():
    out = io.BytesIO()
    with zipfile.ZipFile(out, "w") as z:
        z.writestr("pack.mcmeta", json.dumps({"pack": {"description": "tour", "min_format": 104, "max_format": 104}}))
        z.writestr("assets/minecraft/lang/en_us.json", json.dumps({"menu.returnToGame": "PACK IS ON"}))
        z.writestr("assets/minecraft/textures/block/gold_block.png", picture((255, 0, 255)))
    return out.getvalue()


def pack():
    """A required resource pack out of our own web server: refused it throws out, accepted it is loaded. And the server's link."""
    body, asked = make_pack(), []

    class Web(http.server.BaseHTTPRequestHandler):
        def do_GET(self):
            asked.append(self.path)
            self.send_response(200)
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)

        def log_message(self, *_):
            pass

    web = http.server.ThreadingHTTPServer(("127.0.0.1", WEB), Web)
    threading.Thread(target=web.serve_forever, daemon=True).start()
    try:
        again_with(f"resource-pack=http://127.0.0.1:{WEB}/tour.zip", f"resource-pack-sha1={hashlib.sha1(body).hexdigest()}",
                   "require-resource-pack=true", "bug-report-link=http://127.0.0.1/bugs")
        for name in ("servers.dat", "servers.dat_old"):  # there the client keeps an earlier yes, and would not ask again
            if os.path.exists(f"{t.D}/game-{t.N}/{name}"):
                os.remove(f"{t.D}/game-{t.N}/{name}")
        for answer, x in (("refuse", 797), ("accept", 482)):
            mark = t.poll()
            t.rc("client", port=t.VIA)
            f = t.wait(mark, "pack", 70)
            t.need(f"the client is offered the pack ({answer})", f and f["required"] and f["url"].endswith("tour.zip"), f)
            time.sleep(2)
            t.play(f"shot i2-{answer}; at {x} 412; wait 0.3; click; wait 1.5; shot i3-{answer}")
            if answer == "refuse":
                # the real client hangs up by itself; that the server throws out one that says no and stays is for the bot
                t.check("who refuses does not get in", not t.wait(mark, "join", 4) and t.since(mark, "left"), "it joined all the same, or is still connected")
                t.rc("stop", "client")
            else:
                t.need("it joins with the pack", t.wait(mark, "join", 30), [f["action"] for f in t.since(mark, "answer")])
                t.check("the pack is loaded", t.wait(mark, "answer", 5, action="loaded"), [f["action"] for f in t.since(mark, "answer")])
                t.check("our web server was asked", asked, asked)
                t.check("the server's link is told", any("127.0.0.1/bugs" in x for f in t.since(mark, "links") for x in f["text"]), t.since(mark, "links"))
        time.sleep(4)
        hands.stage("creative")
        t.con("setblock 10 152 9 gold_block", 0.05)
        t.tp(10.5, 151, 5.5, 0, 0, settle=1)
        t.play("shot i4-pack-on; tap esc; wait 0.8; shot i5-links; tap esc; wait 0.3")
    finally:
        web.shutdown()
        web.server_close()
        again_with()
        t.join()


# ---- the night

def siege():
    """Zombies besiege a village. Vanilla throws the die once a night, one in ten: here midnight comes again and again."""
    hands.items()
    t.con("difficulty normal", 0.05)
    t.con(f"gamemode creative {t.N}", 0.05)
    t.con("gamerule spawn_monsters true", 0.05)
    x, y, z = explore.VILLAGE
    t.con(f"tp {t.N} {x} {y + 10} {z} 0 40", 6)
    y = explore.top(x, z)
    t.tp(x + 0.5, y, z + 0.5, 0, 20, settle=2)
    came = []
    for turn in range(70):
        # By day the last siege is forgotten; its place and its twenty tries would else stay. Every midnight throws the die anew and ends a
        # siege that has begun, so after one there must be time: a try each three ticks.
        t.con("time set noon", 0.15)
        mark = t.poll()
        t.con("time set 17997", 0.1)
        near = lambda f: f["name"] == "zombie" and 20 < math.hypot(f["x"] - x, f["z"] - z) < 48
        if t.wait(mark, "add", 1.2, near):
            time.sleep(5)
            came = [f for f in t.since(mark, "add") if near(f)]
            if len(came) >= 4:
                break
    if t.check("a siege begins", len(came) >= 4, f"none in {turn + 1} midnights"):
        mx, mz = sum(f["x"] for f in came) / len(came), sum(f["z"] for f in came) / len(came)
        t.check("no more than its twenty", len(came) <= 23, len(came))  # each of 20 tries may fail; some others may be about
        t.check("some 32 blocks away, together", 15 < math.hypot(mx - x, mz - z) < 45 and max(math.hypot(f["x"] - mx, f["z"] - mz) for f in came) < 24, (round(mx - x), round(mz - z)))
        t.play("shot i6-siege")
    t.con("gamerule spawn_monsters false", 0.05)
    t.con("kill @e[type=zombie]", 0.05)
    t.con("time set noon", 0.05)
    journeys.back()


def trap():
    """A skeleton horse that is a trap: lightning, and four riders."""
    hands.stage()
    t.con("time set midnight", 0.05)
    t.con("effect give @a resistance 60 4", 0.05)
    t.tp(3.5, 151, 3.5, 0, 0)
    mark = t.poll()
    t.con("summon skeleton_horse 14.5 151 14.5 {SkeletonTrap:1b}", 1.5)
    t.check("nothing happens from afar", not t.since(mark, "add", name="lightning_bolt"))
    t.tp(10.5, 151, 9.5, -45, 5)
    t.check("lightning strikes near by", t.wait(mark, "add", 4, name="lightning_bolt"), "none within 4 s")
    time.sleep(1.5)
    m = wild.mobs(["skeleton", "skeleton_horse"])
    kinds = [x["type"] for x in m]
    t.check("four horses and four riders", kinds.count("skeleton") == 4 and kinds.count("skeleton_horse") == 4, kinds)
    t.check("the riders sit", len([f for f in t.since(mark, "riders") if f["ids"]]) >= 4, t.since(mark, "riders")[:5])
    t.play("shot i7-trap")
    t.con("kill @e[type=!player]", 0.05)
    t.con("effect clear @a", 0.05)


def ink():
    """A squid that is hit squirts ink, a glow squid its own."""
    hands.stage()
    for kind, drops in (("squid", "squid_ink"), ("glow_squid", "glow_squid_ink")):
        t.con("fill 7 151 10 13 153 14 glass", 0.05)
        t.con("fill 8 151 11 12 153 13 water", 0.05)
        t.con("fill 8 152 10 12 153 10 air", 0.05)
        battle.one(kind, 10.5, 12, '{NoAI:1b,Tags:["ours"]}')
        hands.get("wooden_sword")
        t.con("tp @e[tag=ours] 10.5 152 11.6", 0.3)
        hands.face(10.5, 152.4, 11.6, at=(10.5, 9), feet=151)
        mark = t.poll()
        t.play(f"click; wait 0.5; shot i8-{kind}")
        t.check(f"the {kind} is hit", t.wait(mark, "hurt", 1, type=kind), t.since(mark, "attack"))
        t.check("ink is seen", t.wait(mark, "particles", 1, what=drops), t.since(mark, "particles")[:2])
        t.check("and heard", [f for f in t.since(mark, "sound") if "squirt" in str(f.get("name"))])
        t.con(f"kill @e[type={kind}]", 0.05)
        t.con(f"clear {t.N}", 0.05)
    t.con("fill 7 151 10 13 153 14 air", 0.05)


def door():
    """A zombie beats on a wooden door till it breaks: cracks, blows and splinters; only on hard."""
    hands.stage()
    t.con("time set midnight", 0.05)
    t.con("difficulty hard", 0.05)
    t.con("fill 8 151 6 12 154 15 stone", 0.05)
    t.con("fill 9 151 7 11 153 14 air", 0.05)
    t.con("fill 9 151 11 11 153 11 stone", 0.05)
    t.con("setblock 10 151 11 oak_door[half=lower,facing=south]", 0.02)
    t.con("setblock 10 152 11 oak_door[half=upper,facing=south]", 0.05)
    t.con("effect give @a resistance 60 4", 0.05)
    t.tp(10.5, 151, 8.5, 0, 5)
    mark = t.poll()
    t.con('summon zombie 10.5 151 13.5 {CanBreakDoors:1b,equipment:{head:{id:"stone"}}}', 0.1)
    for _ in range(4):  # it cannot see the player through the door and would only stroll about: a blow makes it come
        t.con(f"damage @e[type=zombie,limit=1] 1 minecraft:player_attack by {t.N}", 0.1)
        if t.wait(mark, "crack", 5):
            break
    crack = t.wait(mark, "crack", 10, lambda f: f["stage"] >= 3)
    t.check("the door cracks", crack, t.since(mark, "crack")[:3])
    t.play("shot i9-door")
    t.check("blows are heard", t.wait(mark, "level", 2, event=1019))
    t.check("it breaks", t.wait(mark, "level", 25, event=1021), f"last crack {(t.since(mark, 'crack') or [None])[-1]}")
    t.told("the door is gone", "block 10 151 11 air", seconds=1)
    stages = [f["stage"] for f in t.since(mark, "crack")]
    t.check("the cracks grow one by one", [x for x in stages if x < 10] == sorted(x for x in stages if x < 10) and len(stages) >= 9, stages)
    t.con("difficulty normal", 0.05)
    t.con("kill @e[type=zombie]", 0.05)
    t.con("effect clear @a", 0.05)


# ---- a bought map

def explorer():
    """A cartographer sells a map to some structure; bought by hand, it shows the place's mark."""
    hands.stage()
    names = {i: n for n, i in t.ITEM.items()}
    for turn in range(8):
        battle.one("villager", 10.5, 8, '{NoAI:1b,VillagerData:{profession:"minecraft:cartographer",level:2,type:"minecraft:plains"}}')
        hands.face(10.5, 152.3, 8, at=(10.5, 6))
        mark = t.poll()
        t.play("click right; wait 0.8")
        f = t.wait(mark, "offers", 10)
        t.need("the cartographer trades", f and f["offers"], "no offers within 10 s")
        k = next((k for k, o in enumerate(f["offers"]) if names[o["sell"]["id"]].endswith("_map")), None)
        if k is not None:
            break
        t.play("tap esc; wait 0.3")
        t.con("kill @e[type=villager]", 0.3)
    t.need("one of them sells a map", k is not None, [[names[o["sell"]["id"]] for o in f["offers"]]])
    offer = f["offers"][k]
    name = names[offer["sell"]["id"]]
    print(f"        {name} for {offer['buy']['n']} {names[offer['buy']['id']]}, seen after {turn + 1}", flush=True)
    t.play("tap esc; wait 0.3")
    t.give("emerald", 64)
    t.give("compass", 1)
    mark = t.poll()
    t.play(f"click right; wait 0.8; at 462 {250 + 40 * k}; wait 0.2; click; wait 0.6; shot j0-explorer; at 820 284; wait 0.2; down shift; click; up shift; wait 0.6; tap esc; wait 0.4")
    t.need("the map is bought", t.ask_or_none(f"items entity {t.N} container.* {name}"), t.inventory())
    t.check("the compass is paid", t.ask_or_none(f"items entity {t.N} container.* compass") is False)
    t.con(f"clear {t.N} emerald", 0.3)
    slot = next((s for s, (i, n) in t.inventory().items() if i == t.ITEM[name]), None)
    if slot is None or slot > 8:  # taken with shift it lands at the hotbar's end, and the client moved it by itself
        slot = 8
    t.play(f"tap {slot + 1}; wait 1; look 0 50; wait 0.6; shot j1-explorer-map; look 0 -50")
    marks = [m[0] for g in t.since(mark, "map") for m in g.get("marks", [])]
    t.check("it shows the place", [m for m in marks if not m.startswith("player")], marks)


# ---- /place and a pack's advancement

def place():
    """/place structure, jigsaw, template and feature, seen in the world."""
    hands.items()
    t.con(f"gamemode spectator {t.N}", 0.05)
    x, _, z = explore.MEADOW
    x += 60
    t.con(f"tp {t.N} {x} 110 {z} 0 60", 5)
    said = t.con(f"place structure desert_pyramid {x} 70 {z}", 3)
    t.check("a pyramid is placed", "enerated" in said, said[-160:])
    t.con(f"tp {t.N} {x - 30} 110 {z - 30} -45 40", 3)
    t.play("shot j2-pyramid")
    count = t.con(f"fill {x - 16} 50 {z - 16} {x + 31} 63 {z + 31} glass replace blue_terracotta", 0.5) + t.con(f"fill {x - 16} 64 {z - 16} {x + 31} 77 {z + 31} glass replace blue_terracotta", 0.5)
    t.check("with its blue middle", re.search(r"filled [1-9]", count), count[-160:])
    for line, what in ((f"place jigsaw village/plains/town_centers bottom 3 {x + 90} 90 {z}", "a village's middle by jigsaw"),
                       (f"place template village/plains/houses/plains_small_house_1 {x + 60} 90 {z + 60}", "a house by template"),
                       (f"place feature oak {x - 40} {{top}} {z + 40}", "an oak")):
        if "{top}" in line:
            t.con(f"fill {x - 45} 89 {z + 35} {x - 35} 89 {z + 45} grass_block", 0.05)
            line = line.replace("{top}", "90")
        if "jigsaw" in line:
            t.con(f"tp {t.N} {x + 80} 110 {z + 20} 180 40", 3)
        said = t.con(line, 1.5)
        t.check(what, "enerated" in said or "laced" in said or "oaded" in said, said[-160:])
        if "template" in line:
            t.play("shot j3-placed")
    journeys.back()


GIFT = {"display": {"icon": {"id": "minecraft:emerald"}, "title": "Tour's own", "description": "Hold an emerald", "frame": "goal", "background": "minecraft:gui/advancements/backgrounds/stone"},
        "criteria": {"has": {"trigger": "minecraft:inventory_changed", "conditions": {"items": [{"items": "minecraft:emerald"}]}}},
        "rewards": {"experience": 100}}


def packaward():
    """An advancement out of a data pack: loaded by /reload, won, told, rewarded, on the screen, and kept over a restart."""
    hands.stage()
    wild.write_pack({"pack.mcmeta": wild.PACK["pack.mcmeta"], "data/tour/advancement/own.json": GIFT})
    t.con('datapack enable "file/tour"', 0.5)
    t.con("reload", 3)
    t.con(f"advancement revoke {t.N} only tour:own", 0.3)
    t.con(f"xp set {t.N} 0 levels", 0.05)
    t.con(f"xp set {t.N} 0 points", 0.2)
    mark, had = t.poll(), t.last("xp")["total"]
    t.give("emerald", 1)
    t.check("the client is told of it", t.wait(mark, "awards", 3, lambda f: "tour:own" in f["names"]), [f["names"][:4] for f in t.since(mark, "awards")])
    t.play("wait 0.6; shot j4-own-toast")
    t.check("the chat tells of it", [x for x in realms.chats(mark) if "goal" in x or "Tour's own" in x], realms.chats(mark)[-3:])
    t.check("its reward comes", t.wait(mark, "xp", 2, lambda f: f["total"] == had + 100), t.since(mark, "xp")[-2:])
    t.told("the server has it", f"entity @a[name={t.N},advancements={{tour:own=true}}]")
    t.play("wait 4; tap l; wait 1; shot j5-own-screen; tap esc; wait 0.3")
    mark = t.bounce()
    t.told("the server keeps it", f"entity @a[name={t.N},advancements={{tour:own=true}}]")
    t.check("the client is told again", t.wait(mark, "awards", 3, lambda f: "tour:own" in f["names"]))
