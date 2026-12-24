"""Scenes about signs and lecterns with names and scores, the jigsaw's button, golems built by hand, advancements that work earns, items
a client may not send, bundles and statistics by vehicle, for scenes.py (`t` is that module). They need DIR/names.json."""
import re, time
import battle, hands, novel, wild

t = None
SCORED = '[{text:"Hi "},{selector:"@p"},{text:" "},{score:{name:"@p",objective:"tour"}}]'


def signs():
    """A sign and a lectern's book with a player's name and score, put into the world by command."""
    hands.stage()
    t.con("scoreboard objectives add tour dummy", 0.05)
    t.con(f"scoreboard players set {t.N} tour 815", 0.1)
    t.tp(10.5, 151, 7.5, 0, 25)
    t.con("setblock 9 151 10 oak_sign[rotation=8]{allow_op_features:1b,front_text:{messages:[" + SCORED + ',"","",""]}}', 0.2)
    said = re.sub(r"\s+", " ", t.con("data get block 9 151 10 front_text", 0.2))
    t.check("the sign holds name and score", t.N in said.split("block data")[-1] and "815" in said and "selector" not in said, said[-220:])
    t.con("setblock 7 151 10 oak_sign[rotation=8]{front_text:{messages:[" + SCORED + ',"","",""]}}', 0.2)
    t.check("one without the right to it does not", "815" not in t.con("data get block 7 151 10 front_text", 0.2))
    t.con('setblock 11 151 10 lectern[has_book=true,facing=north]{Book:{id:"minecraft:written_book",count:1,components:{"minecraft:written_book_content":{title:"Tour",author:"Us",pages:[' + SCORED + "]}}}}", 0.3)
    t.play("shot m0-signs")
    hands.face(11.5, 151.8, 10.5, at=(11.5, 8.2))
    mark = t.poll()
    t.play("click right; wait 1; shot m1-lectern; tap esc; wait 0.3")
    t.check("the lectern opens", t.wait(mark, "open", 1))
    said = re.sub(r"\s+", " ", t.con("data get block 11 151 10 Book", 0.2))
    t.check("its book holds name and score", "815" in said and "selector" not in said, said[-260:])


def jigsaw():
    """The generate button of a jigsaw block builds a village's middle on it."""
    hands.stage("creative")
    t.con(f"op {t.N}", 0.2)
    t.con('setblock 10 151 10 jigsaw[orientation=up_north]{name:"minecraft:tour",target:"minecraft:bottom",pool:"minecraft:village/plains/town_centers",final_state:"minecraft:gold_block",joint:"rollable"}', 0.1)
    hands.face(10.5, 151.5, 10.2, at=(10.5, 7))
    mark = t.poll()
    t.play("click right; wait 0.8; at 366 405; wait 0.2; click; wait 0.3; at 860 405; wait 0.2; shot m2-jigsaw; click; wait 1.5")
    f = t.wait(mark, "generate", 1)
    t.check("the client asks for it, some levels deep", f and f["levels"] > 0, f)  # with none vanilla builds nothing
    t.con(f"gamemode spectator {t.N}", 0.05)
    t.tp(-4, 162, -4, -45, 35, settle=1)
    t.play("shot m3-generated")
    t.check("something stands there", t.ask("blocks -10 152 -10 30 162 30 -10 170 -10 all") is False)
    t.con("fill -10 151 -10 30 166 30 air", 0.3)
    t.con("fill 0 150 0 20 150 20 grass_block", 0.1)
    t.tp(10.5, 151, 5.5)  # onto the ground, before the next scene ends flying


def golems():
    """An iron golem and a copper golem: the head is put on by hand."""
    hands.stage()
    t.con(f"advancement revoke {t.N} only adventure/summon_iron_golem", 0.1)
    for line in ("fill 9 152 10 11 152 10 iron_block", "setblock 10 151 10 iron_block", "fill 10 151 8 10 152 8 stone"):
        t.con(line, 0.05)
    hands.get("carved_pumpkin")
    hands.face(10.5, 153, 10.3, at=(10.5, 8.5), feet=153)
    mark = t.poll()
    t.play("click right; wait 0.8; shot m4-iron-golem")
    t.check("an iron golem stands up", t.wait(mark, "add", 1, name="iron_golem"), t.since(mark, "add"))
    t.told("its blocks are gone", "blocks 9 151 10 11 153 10 9 156 10 all")
    t.told("it is the player's own", "entity @e[type=iron_golem,nbt={PlayerCreated:1b}]")
    t.told("which is an advancement", f"entity @a[name={t.N},advancements={{minecraft:adventure/summon_iron_golem=true}}]")
    t.con("kill @e[type=iron_golem]", 0.05)
    t.con("fill 9 151 8 11 154 10 air", 0.05)
    t.con("setblock 10 151 10 copper_block", 0.05)
    t.con("setblock 10 151 8 stone", 0.05)
    t.con(f"clear {t.N}", 0.2)
    hands.get("carved_pumpkin")
    hands.face(10.5, 152, 10.3, at=(10.5, 8.5), feet=152)
    mark = t.poll()
    t.play("click right; wait 0.8; shot m5-copper-golem")
    t.check("a copper golem stands up", t.wait(mark, "add", 1, name="copper_golem"), t.since(mark, "add"))
    t.told("and leaves a copper chest", "block 10 151 10 copper_chest")


def won(name, mark, seconds=2):
    """An advancement: told to the client, and the server has it."""
    t.check(f"{name} is told to the client", t.wait(mark, "awards", seconds, lambda f: name in f["names"]), [f["names"][:4] for f in t.since(mark, "awards")])
    t.told(f"the server has {name}", f"entity @a[name={t.N},advancements={{minecraft:{name}=true}}]", seconds=0.5)
    t.play(f"wait 0.3; shot n-{name.split('/')[1]}; wait 0.3")


def earned():
    """Advancements by enchanting, brewing, a beacon, the nether and a long way through it."""
    hands.stage()
    t.con(f"advancement revoke {t.N} everything", 0.3)
    t.con(f"clear {t.N}", 0.2)
    t.con(f"experience set {t.N} 30 levels", 0.05)
    t.con("setblock 10 151 10 enchanting_table", 0.05)
    t.give("iron_sword")
    t.give("lapis_lazuli", 9)
    sword, lapis = t.slot("iron_sword"), t.slot("lapis_lazuli")
    hands.face(10.5, 151.5, 10.3, at=(10.5, 7.5))
    mark = t.poll()
    t.play(f"click right; wait 0.8; down shift; wait 0.1; at {480 + 36 * sword} 494; wait 0.1; click; wait 0.3; at {480 + 36 * lapis} 494; wait 0.1; click; wait 0.2; up shift; wait 0.5; at 664 240; wait 0.3; shot m6-enchanting; click; wait 0.8; tap esc; wait 0.4")
    won("story/enchant_item", mark)
    t.con(f"clear {t.N}", 0.2)
    t.con("setblock 10 151 10 brewing_stand", 0.05)
    t.con(f'give {t.N} potion[potion_contents={{potion:"minecraft:water"}}]', 0.3)
    t.give("blaze_powder")
    t.give("nether_wart")
    at = [480 + 36 * t.slot(i) for i in ("potion", "blaze_powder", "nether_wart")]
    hands.face(10.5, 151.4, 10.4, at=(10.5, 7.8))
    mark = t.poll()
    t.play("click right; wait 0.8; down shift; wait 0.1; " + "; ".join(f"at {x} 494; wait 0.1; click; wait 0.3" for x in at) + "; up shift; wait 0.3; shot m7-brewing")
    t.con("tick sprint 420", 4)
    t.play("shot m8-brewed; down shift; wait 0.1; at 592 312; wait 0.1; click; wait 0.3; up shift; wait 0.3; tap esc; wait 0.4")
    won("nether/brew_potion", mark)
    t.con("fill 9 150 9 11 150 11 iron_block", 0.05)
    t.con("setblock 10 151 10 air", 0.05)
    t.con(f"clear {t.N}", 0.2)
    hands.get("beacon")
    hands.face(10.5, 151, 10.5, at=(10.5, 7.8))
    mark = t.poll()
    t.play("click right; wait 0.5")
    t.told("the beacon stands", "block 10 151 10 beacon")
    won("nether/create_beacon", mark, 14)
    t.con("setblock 10 151 10 air", 0.05)
    t.con("fill 9 150 9 11 150 11 grass_block", 0.05)
    t.con(f"gamemode creative {t.N}", 0.05)
    mark = t.poll()
    t.con(f"execute in minecraft:the_nether run tp {t.N} 1.5 129 1.5", 3)
    won("story/enter_the_nether", mark, 5)
    t.con(f"execute in minecraft:the_nether run tp {t.N} 1000.5 129 1.5", 3)
    mark = t.poll()
    t.con(f"execute in minecraft:overworld run tp {t.N} 8000.5 200 12.5", 3)
    won("nether/fast_travel", mark, 5)
    t.play("tap l; wait 1; shot m9-screen; tap esc; wait 0.3")
    t.con(f"tp {t.N} 8.5 151 12.5", 4)


def bred():
    """Breeding and trading by hand, as `farm` and `trade` do, are advancements too."""
    hands.items()
    for name, scene in (("husbandry/breed_an_animal", hands.farm), ("adventure/trade", hands.trade)):
        t.con(f"advancement revoke {t.N} everything", 0.3)
        mark = t.poll()
        scene()
        won(name, mark)


def refused():
    """What a creative client may not send: more than fit in a stack is not heeded, and no real stack at all ends the connection."""
    hands.stage()
    t.with_second()
    t.con("gamemode creative Second", 0.3)
    t.bot("creative 36 1 64")
    t.bot("creative 37 1 65")
    time.sleep(0.5)
    t.told("64 stone are accepted", "items entity Second hotbar.0 stone")
    t.check("65 are not", t.ask("items entity Second hotbar.1 *") is False)
    t.told("the player is still there", "entity @a[name=Second]")
    t.bot("creative 37 1 100")
    time.sleep(1.5)
    t.check("100 end the connection", t.ask("entity @a[name=Second]") is False)
    print("       ", open(f"{t.RUN}/second.log").read().strip().splitlines()[-1][:200])
    t.second = None


def bundle():
    """Scrolling in a bundle, then using it: it throws out what was chosen."""
    hands.stage()
    hands.get('bundle[bundle_contents=[{id:"minecraft:diamond",count:3},{id:"minecraft:emerald",count:3},{id:"minecraft:coal",count:3}]]')
    t.tp(10.5, 151, 10.5, 0, 0)
    mark = t.poll()
    t.play("tap e; wait 0.6; at 480 494; wait 0.3; scroll 1; wait 0.3; scroll 1; wait 0.4; shot n0-bundle; tap esc; wait 0.4")
    chosen = [f["at"] for f in t.since(mark, "chooses")]
    t.check("the client tells what it scrolls to", any(n >= 0 for n in chosen), chosen)
    last = chosen[-1] if chosen else -1
    print("        chosen:", chosen, flush=True)
    t.play("click right; wait 0.5; shot n1-thrown")
    want = ("diamond", "emerald", "coal")[max(last, 0)]
    t.told(f"{want} is thrown out", f"entity @e[type=item,nbt={{Item:{{id:\"minecraft:{want}\"}}}}]")
    # chosen and taken out within the window, where the choice still holds
    t.con("kill @e[type=item]", 0.05)
    mark = t.poll()
    t.play("tap e; wait 0.6; at 480 494; wait 0.3; scroll 1; wait 0.3; scroll 1; wait 0.3; click right; wait 0.4; shot n2-taken; at 200 200; wait 0.1; click; wait 0.4; tap esc; wait 0.3")
    chosen = [f["at"] for f in t.since(mark, "chooses") if f["at"] >= 0]
    print("        chosen:", chosen, flush=True)
    t.check("what was scrolled to comes out into the hand and falls", t.wait(mark, "add", 1, name="item"))


VEHICLES = {"boat": "8:15", "minecart": "8:14", "horse": "8:18", "pig": "8:16"}  # from vanilla's registries report


def vehicles():
    """The statistics count the way by boat, minecart, horse and pig, each on its own."""
    hands.stage()
    t.con("fill 0 151 0 20 153 20 air", 0.05)
    t.con("fill 2 150 2 5 150 19 water", 0.05)
    t.con("fill 2 149 2 5 149 19 stone", 0.05)
    t.con("fill 8 150 2 8 150 19 redstone_block", 0.05)
    t.con("fill 8 151 2 8 151 19 powered_rail[powered=true]", 0.05)
    t.con("fill 0 151 19 20 153 19 glass", 0.05)  # a horse is fast
    novel.shown("n3-before")
    for kind, line in (("boat", "oak_boat 4 151 4"), ("minecart", "minecart 8.5 151 3.5 {Motion:[0.0,0.0,0.4]}"), ("horse", 'horse 12.5 151 4.5 {Tame:1b,equipment:{saddle:{id:"minecraft:saddle",count:1}}}'),
                       ("pig", 'pig 16.5 151 4.5 {equipment:{saddle:{id:"minecraft:saddle",count:1}}}')):
        name = line.split()[0]
        t.con(f"clear {t.N}", 0.1)
        if kind == "pig":
            hands.get("carrot_on_a_stick")
        t.tp(*[float(v) for v in line.split()[1:4]], 0, 10, settle=0.4)
        t.con(f"summon {line}", 0.1)
        t.con(f"ride {t.N} mount @e[type={name},limit=1]", 0.5)
        t.play("look 0 10; down w; wait 2; up w; wait 0.2; tap shift 0.3; wait 0.3")
        t.con(f"kill @e[type={name}]", 0.1)
    all_ = novel.shown("n4-vehicles")
    for kind, key in VEHICLES.items():
        t.check(f"some way by {kind} is counted", all_.get(key, 0) > 100, all_.get(key))
    t.con("fill 0 151 0 20 153 20 air", 0.05)
    t.con("fill 0 150 0 20 150 20 grass_block", 0.05)
