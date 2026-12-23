"""Cases for text in items, for item components inside text, and for values larger than 2 MiB:
gen.py writes them to text.json.

`kept` answers what is left of a stack that has an error beside the error. A value may hold
`{{WIDTH*COUNT}}`, which stands for COUNT strings of WIDTH times `a`: whoever reads it fills it in.
"""
import json, random

IN_ITEM = {
    "none": "{}", "damage": '{"damage":3}', "damage-bad": '{"damage":-1}', "damage-byte": '{"damage":3.0}', "away": '{"!damage":{}}',
    "unknown": '{"w:x":1}', "bad-key": '{"A b":1}', "list": "[]", "number": "4", "two-bad": '{"damage":-1,"max_damage":0}',
    "one-bad": '{"damage":-1,"rarity":"epic"}', "transient": '{"creative_slot_lock":{}}', "twice": '{"damage":1,"minecraft:damage":2}',
    "enchant": '{"enchantments":{"sharpness":5,"unbreaking":3}}', "enchant-unknown": '{"enchantments":{"w:x":5,"mending":1}}',
    "enchant-level": '{"enchantments":{"sharpness":256}}',
    "unbreakable": '{"unbreakable":{}}', "tooltip": '{"tooltip_display":{"hide_tooltip":true,"hidden_components":["damage"]}}',
    "tooltip-default": '{"tooltip_display":{"hide_tooltip":false}}', "glint": '{"enchantment_glint_override":true}',
    "food": '{"food":{"nutrition":3,"saturation":1.5,"can_always_eat":true}}', "food-bad": '{"food":{"nutrition":-3,"saturation":1.5}}',
    "consumable": '{"consumable":{"consume_seconds":1.25,"has_consume_particles":false,"on_consume_effects":[{"type":"clear_all_effects"}]}}',
    "data": '{"custom_data":{"a":true,"b":[1,2.5,"x"],"c":{"d":1}}}', "data-text": '{"custom_data":"{a:1b,b:[I;1,2]}"}',
    "name": '{"custom_name":{"text":"in","bold":true,"color":"red"}}', "name-plain": '{"custom_name":{"text":"in"}}',
    "name-bad": '{"custom_name":{"text":"in","color":"nope"}}', "lore": '{"lore":["a",{"text":"b","italic":false}]}',
    "lore-bad": '{"lore":["a",{"text":"b","italic":"x"},{"no":1}]}',
    "bundle": '{"bundle_contents":[{"id":"stone","components":{"damage":2}},{"id":"dirt","count":3}]}',
    "bundle-bad": '{"bundle_contents":[{"id":"stone","count":0},{"id":"w:x"}]}',
    "container": '{"container":[{"slot":3,"item":{"id":"stone","count":2}}]}',
    "potion": '{"potion_contents":{"potion":"swiftness","custom_effects":[{"id":"speed","duration":5,"ambient":true}]}}',
    "attributes": '{"attribute_modifiers":[{"type":"armor","id":"w:a","amount":1.5,"operation":"add_value","display":{"type":"override","value":{"text":"x","bold":true}}}]}',
    "lock": '{"lock":{"items":"stone","predicates":{"damage":{"damage":{"min":1}}}}}', "lock-names": '{"lock":{"predicates":{"custom_name":{},"minecraft:custom_name":{}}}}',
    "trim": '{"trim":{"material":"gold","pattern":"wild"}}', "trim-bad": '{"trim":{"material":"w:x","pattern":"wild"}}',
    "profile": '{"profile":{"name":"abc"}}', "map": '{"map_id":4,"map_color":255}', "tool": '{"tool":{"rules":[{"blocks":"#logs","speed":2,"correct_for_drops":true}]}}',
    "book": '{"written_book_content":{"title":"t","author":"a","pages":[{"raw":"p"},{"text":"q","bold":true}],"resolved":true}}',
    "fireworks": '{"fireworks":{"explosions":[{"shape":"star","colors":[1,2],"has_trail":true}],"flight_duration":2}}',
    "entity": '{"entity_data":{"id":"pig","NoAI":true}}', "block-state": '{"block_state":{"lit":"true"}}', "model": '{"custom_model_data":{"flags":[true,false],"floats":[1,2.5]}}',
    "weight": '{"minimum_attack_charge":0.5}', "stack": '{"max_stack_size":100}', "stack-damage": '{"max_stack_size":5,"max_damage":5}',
}
def hover(components, rest='"id":"stone"'):
    return '{"text":"x","hover_event":{"action":"show_item",%s%s}}' % (rest, "" if components is None else ',"components":' + components)

BROKEN = {
    "color": '{"text":"Loot","color":"nope"}', "bold": '{"text":"Loot","bold":"x"}', "two": '{"text":"Loot","bold":"x","color":"nope","italic":true}',
    "extra": '{"text":"a","extra":["b",{"no":1},{"text":"c","color":"nope"}]}', "extra-empty": '{"text":"a","extra":[]}',
    "list": '["a",{"text":"b","color":"nope"},"c"]', "list-first": '[{"no":1},"b"]', "list-all": '[{"no":1}]', "list-empty": "[]",
    "arg": '{"type":"translatable","translate":"k","with":[{"a":1}]}', "arg-one": '{"translate":"k","with":["x",{"a":1},{"text":"y","bold":3.5}]}',
    "type": '{"type":"w:x","text":"a"}', "contents": '{"color":"red"}', "number": "5", "empty": "{}", "font": '{"text":"a","font":"A B"}',
    "shadow": '{"text":"a","shadow_color":"x"}', "click": '{"text":"a","click_event":{"action":"open_url","url":"file:x"}}',
    "click-type": '{"text":"a","click_event":{"action":"nope"}}', "dialog": '{"text":"a","click_event":{"action":"show_dialog","dialog":"w:x"}}',
    "hover-text": '{"text":"a","hover_event":{"action":"show_text","value":{"text":"b","color":"nope"}}}', "hover-none": '{"text":"a","hover_event":{"action":"show_text"}}',
    "hover-type": '{"text":"a","hover_event":{"action":"nope"}}', "entity": '{"text":"a","hover_event":{"action":"show_entity","id":"pig","uuid":"x"}}',
    "selector": '{"selector":"@z"}', "separator": '{"selector":"@a","separator":{"text":",","color":"nope"}}',
}
GOOD = {
    "plain": '"hi"', "styled": '{"text":"hi","bold":true,"color":"#00ff00","shadow_color":-1,"font":"w:a","insertion":"i"}',
    "args": '{"translate":"k","fallback":"f","with":["x",{"text":"y","italic":true},1,true,2.5]}', "keybind": '{"keybind":"key.jump","underlined":false}',
    "score": '{"score":{"name":"@s","objective":"o"}}', "selector": '{"selector":"@a","separator":{"text":",","bold":true}}',
    "nbt": '{"nbt":"a.b","storage":"w:s","interpret":true}', "object": '{"sprite":"item/apple"}',
    "entity": '{"text":"a","hover_event":{"action":"show_entity","id":"pig","uuid":[1,2,3,4],"name":{"text":"n","bold":true}}}',
    "click": '{"text":"a","click_event":{"action":"custom","id":"w:x","payload":{"a":[true,1]}}}', "dialog": '{"text":"a","click_event":{"action":"show_dialog","dialog":"server_links"}}',
}
def dialog(body): return '{"text":"a","click_event":{"action":"show_dialog","dialog":{"type":"notice","title":{"text":"t","bold":true},"body":%s}}}' % body
GOOD["dialog-inline"] = dialog('[{"type":"plain_message","contents":{"text":"m","bold":true}}]')
for k in ("damage", "tooltip", "name", "consumable"):
    GOOD["dialog-item-" + k] = dialog('[{"type":"item","item":{"id":"stone","components":%s},"show_tooltip":false}]' % IN_ITEM[k])
for k in ("damage-bad", "name-bad", "unknown"):
    BROKEN["dialog-item-" + k] = dialog('[{"type":"item","item":{"id":"stone","components":%s}}]' % IN_ITEM[k])

CARRIERS = {
    "name": '"custom_name":%s', "item-name": '"item_name":%s', "lore": '"lore":["first",%s,"last"]',
    "page": '"written_book_content":{"title":"t","author":"a","pages":["first",%s]}',
    "page-filtered": '"written_book_content":{"title":"t","author":"a","pages":[{"raw":"r","filtered":%s}]}',
    "sign": '"sign_text_front":{"messages":["",%s,"",""]}', "sign-filtered": '"sign_text_front":{"messages":["","","",""],"filtered_messages":[%s,"","",""]}',
    "attribute": '"attribute_modifiers":[{"type":"armor","id":"w:a","amount":1,"operation":"add_value","display":{"type":"override","value":%s}}]',
    "instrument": '"instrument":{"sound_event":"entity.pig.ambient","use_duration":1,"range":1,"description":%s}',
    "bundle": '"bundle_contents":["dirt",{"id":"stone","components":{"custom_name":%s,"damage":1}}]'.replace('"dirt"', '{"id":"dirt"}'),
    "container": '"container":[{"slot":1,"item":{"id":"stone","components":{"lore":[%s]}}},{"slot":2,"item":{"id":"dirt"}}]',
    "remainder": '"use_remainder":{"id":"stone","components":{"item_name":%s}}', "beside": '"custom_name":%s,"damage":-1,"rarity":"epic"',
    "lock": '"lock":{"predicates":{"written_book_content":{"pages":{"contains":[%s]}}}}', "exact": '"lock":{"components":{"custom_name":%s}}',
    "painting": '"painting/variant":{"width":1,"height":1,"asset_id":"a","title":%s,"author":%s}',
}
def carried(kind, text): return '{"id":"stone","components":{%s}}' % CARRIERS[kind].replace("%s", text)

def text_cases(add, stack, vi, s, ns, body, comp):
    both = ("json", "snbt")
    def case(name, value, to=("kept", "hash", "wire", "json")):
        for src in both: add(f"{name}-{src}", src, value, to=to)
    for k, t in {**{"bad-" + k: v for k, v in BROKEN.items()}, **GOOD}.items():
        for kind in CARRIERS:
            # Every text on its own in a name; the other places only decide what becomes of the result.
            case(f"text-{kind}-{k}", carried(kind, t), ("kept", "hash", "wire", "json") if kind == "name" else ("kept", "hash"))
    for k, c in IN_ITEM.items():
        case(f"hover-{k}", carried("name", hover(c)))
        case(f"hover-lore-{k}", carried("lore", hover(c)), ("kept", "hash"))
    for k, rest in (("no-id", '"count":1'), ("bad-id", '"id":"w:x"'), ("air", '"id":"air"'), ("count-0", '"id":"stone","count":0'), ("count-100", '"id":"stone","count":100'),
                    ("count-1", '"id":"stone","count":1'), ("count", '"id":"stone","count":7'), ("both", '"id":"w:x","count":0')):
        case(f"hover-item-{k}", carried("name", hover(None, rest)))
        case(f"hover-item-{k}-damage", carried("name", hover('{"damage":-1}', rest)))
    # Text in items in text.
    for depth in (2, 5, 20):
        for end in ("damage", "damage-bad", "tooltip"):
            t = hover(IN_ITEM[end])
            for _ in range(depth): t = hover('{"custom_name":%s}' % t)
            case(f"hover-deep-{depth}-{end}", carried("name", t))

    # Whatever comes out of the pieces above.
    rnd = random.Random(26)
    def some_text(depth):
        roll = rnd.random()
        if depth > 3 or roll < 0.25: return rnd.choice(('"p"', '""', '{"text":"q"}', '"\\u00e9"', "3", "{}", "true"))
        if roll < 0.35: return "[%s]" % ",".join(some_text(depth + 1) for _ in range(rnd.randint(1, 3)))
        f = [rnd.choice(('"text":"t"', '"translate":"k","with":[%s]' % ",".join(some_text(depth + 1) for _ in range(rnd.randint(0, 3))), '"keybind":"b"', '"text":4', '"selector":"@a","separator":%s' % some_text(depth + 1)))]
        for g in ('"bold":true', '"italic":0', '"color":"red"', '"color":"#12"', '"underlined":"no"', '"font":"w:f"', '"junk":1', '"shadow_color":[1,0,0.5,1]',
                  '"extra":[%s]' % ",".join(some_text(depth + 1) for _ in range(rnd.randint(0, 2)))):
            if rnd.random() < 0.2: f.append(g)
        if rnd.random() < 0.45:
            c = '{%s}' % ",".join(rnd.choice(list(IN_ITEM.values()))[1:-1] for _ in range(1)) if rnd.random() < 0.6 else '{"%s":%s}' % (rnd.choice(("custom_name", "item_name")), some_text(depth + 1))
            f.append('"hover_event":{"action":"show_item","id":"%s","count":%d,"components":%s}' % (rnd.choice(("stone", "stone", "bundle", "w:x")), rnd.choice((1, 1, 2, 0)), c))
        elif rnd.random() < 0.2: f.append('"hover_event":{"action":"show_text","value":%s}' % some_text(depth + 1))
        return "{%s}" % ",".join(f)
    for n in range(700):
        case(f"random-{n}", carried(rnd.choice(("name", "name", "lore", "bundle", "page")), some_text(0)))

    # Names no identifier can have: the message quotes them twice, once escaped.
    for n, v in enumerate(("\u00e9\U0001F600", "\u00c9:a", 'a\\"b', "a\\\\b", "a\\tb", "a\u007fb", "\u20ac/x", "a:b:c", "..:\u00e9")):
        for k, c in (("model", '"item_model":"%s"'), ("key", '"%s":1'), ("away", '"!%s":{}'), ("enchant", '"enchantments":{"%s":1}'), ("lock", '"lock":{"items":"%s"}'),
                     ("tag", '"lock":{"items":"#%s"}'), ("test", '"lock":{"predicates":{"%s":{}}}'), ("damage", '"damage_type":"%s"'), ("sound", '"note_block_sound":"%s"'),
                     ("hover", '"custom_name":{"text":"x","hover_event":{"action":"show_item","id":"stone","components":{"item_model":"%s"}}}')):
            case(f"ident-{k}-{n}", '{"id":"stone","components":{%s}}' % (c % v), ("kept",))

    # On the wire.
    st = lambda t: b"\x08" + ns(t)
    named = lambda *fields: comp((8, "text", ns("x")), (10, "hover_event", body((8, "action", ns("show_item")), *fields)))
    wires = {"ok": named((8, "id", ns("stone")), (10, "components", body((3, "damage", b"\0\0\0\3")))),
             "bad-value": named((8, "id", ns("stone")), (10, "components", body((3, "damage", b"\xff\xff\xff\xff")))),
             "bad-item": named((8, "id", ns("w:x")), (10, "components", body((3, "damage", b"\0\0\0\3")))),
             "unknown": named((8, "id", ns("stone")), (10, "components", body((3, "w:x", b"\0\0\0\3")))),
             "flag": named((8, "id", ns("stone")), (10, "components", body((1, "enchantment_glint_override", b"\1"))))}
    paint = lambda t, a=b"\0": vi(0) + vi(1) + vi(1) + s("a") + b"\1" + t + a
    for k, t in wires.items():
        add(f"wire-hover-{k}", "wire", blob=stack((6, t)), to=("wire", "nbt", "hash"))
        add(f"wire-hover-lore-{k}", "wire", blob=stack((11, vi(2) + st("a") + t)), to=("wire", "nbt", "hash"))
        add(f"wire-hover-paint-{k}", "wire", blob=stack((110, paint(t))), to=("wire", "nbt", "hash"))

    # ---- how much NBT one value may hold ----
    # Strings of one letter in a list weigh 42 bytes each and take 3: 49932 of them are over 2 MiB.
    letters = lambda n: b"\x09\x08" + n.to_bytes(4, "big") + ns("a") * n
    limit = (2097152 - 36) // 42
    for n in (limit, limit + 1):
        for k, i, b in (("name", 6, letters(n)), ("lore", 11, vi(1) + letters(n)), ("paint-title", 110, paint(letters(n))), ("paint-author", 110, vi(0) + vi(1) + vi(1) + s("a") + b"\0\1" + letters(n)),
                        ("data", 0, b"\x0a" + b"\x09" + ns("a") + letters(n)[1:] + b"\0")):
            add(f"quota-{k}-{n}", "wire", blob=stack((i, b)), to=("wire", "nbt", "hash"))
    for name, fill in (("under", "{{60000*30}}"), ("over", "{{60000*40}}"), ("small-ones", "{{3*200000}}"), ("far", "{{60000*75}}")):
        case(f"large-data-{name}", '{"id":"stone","components":{"custom_data":{"a":[%s]}}}' % fill, ("nbt", "hash", "wire"))
        case(f"large-name-{name}", '{"id":"stone","components":{"custom_name":[%s]}}' % fill, ("nbt", "hash", "wire"))
    case("large-entity", '{"id":"stone","components":{"entity_data":{"id":"pig","a":[{{60000*40}}]}}}', ("nbt", "hash", "wire"))
    case("large-lock", '{"id":"stone","components":{"lock":{"predicates":{"custom_data":{"a":[{{60000*40}}]}}}}}', ("nbt", "wire"))
    case("large-hover", carried("name", hover('{"custom_data":{"a":[{{60000*40}}]}}')), ("nbt", "hash", "wire"))
    # Text in SNBT may nest deeper than NBT that is read.
    for depth in (500, 509, 510, 511, 512, 513, 600, 1000):
        add(f"deep-lists-{depth}", "snbt", '{"id":"stone","components":{"custom_data":{"a":%s}}}' % ("[" * depth + "]" * depth), to=("nbt", "hash", "wire"))
        add(f"deep-maps-{depth}", "snbt", '{"id":"stone","components":{"custom_data":%s}}' % ('{"a":' * depth + "1" + "}" * depth), to=("nbt", "hash", "wire"))
