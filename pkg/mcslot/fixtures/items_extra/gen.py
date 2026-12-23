#!/usr/bin/env python3
"""gen.py DIR writes DIR/extra.json, DIR/pack.json and DIR/text.json, inputs for vanilla's item codecs that
Calcite's `items` cases leave out, and DIR/pack, the data pack that pack.json's cases are read with.

record.sh runs them through vanilla and keeps the answers outside the repository, in the goldens
directory.
"""
import json, os, struct, sys
import gen_text

cases = []

def add(name, src, value=None, blob=None, to=("nbt",)):
    for t in to:
        c = {"id": f"{name}-{t}", "input": {"from": src, "to": t}}
        if value is not None: c["input"]["value"] = value
        if blob is not None: c["blob"] = blob.hex()
        cases.append(c)

# ---- wire helpers ----
def vi(n):
    n &= 0xFFFFFFFF
    out = b""
    while True:
        if n < 128: return out + bytes([n])
        out += bytes([n & 127 | 128]); n >>= 7
def s(t):
    b = t if isinstance(t, bytes) else t.encode()
    return vi(len(b)) + b
def f(x): return struct.pack(">f", x)
def i4(x): return struct.pack(">i", x)
def ns(t):
    b = t if isinstance(t, bytes) else t.encode()
    return struct.pack(">H", len(b)) + b
def stack(*added, removed=(), item=1, count=1):
    return vi(count) + vi(item) + vi(len(added)) + vi(len(removed)) + b"".join(vi(i) + v for i, v in added) + b"".join(vi(i) for i in removed)
def comp(*entries): return b"\x0a" + body(*entries)
def body(*entries): return b"".join(bytes([t]) + ns(k) + v for t, k, v in entries) + b"\0"
def wire(name, *added, **kw): add(name, "wire", blob=stack(*added, **kw), to=("wire", "nbt", "hash"))
def tail(name, blob): add(name, "wire", blob=blob, to=("wire",))

# ---- raw NBT ----
I = lambda n: struct.pack(">i", n)
wire("data-order", (0, comp((3, "zebra", I(1)), (3, "alpha", I(2)), (3, "m", I(3)), (3, "Aa", I(4)), (3, "BB", I(5)))))
wire("data-twice", (0, comp((3, "a", I(1)), (3, "a", I(2)))))
wire("data-empty-typed-list", (0, comp((9, "l", b"\x03" + I(0)))))
wire("data-empty-odd-list", (0, comp((9, "l", b"\x63" + I(0)))))
wire("data-wrapped-list", (0, comp((9, "l", b"\x0a" + I(2) + body((3, "", I(1))) + body((3, "", I(2)))))))
wire("data-mixed-list", (0, comp((9, "l", b"\x0a" + I(2) + body((3, "", I(1))) + body((8, "", ns("x")))))))
wire("data-zero-byte", (0, comp((8, "s", ns(b"a\0b")))))
wire("data-overlong", (0, comp((8, "s", ns(b"\xc1\x81\xe0\x81\x81")))))
wire("data-surrogates", (0, comp((8, "s", ns(b"\xed\xa0\xbd\xed\xb8\x80")))))
wire("data-four-bytes", (0, comp((8, "s", ns(b"\xf0\x9f\x98\x80")))))
wire("data-cut-char", (0, comp((8, "s", ns(b"a\xc3")))))
for t, k in ((7, "bytes"), (11, "ints"), (12, "longs")):
    wire(f"data-negative-{k}", (0, comp((t, "a", I(-3)))))
    wire(f"data-huge-{k}", (0, comp((t, "a", I(0x7FFFFFFF)))))
    wire(f"data-short-{k}", (0, comp((t, "a", I(4) + b"\0"))))
wire("data-negative-list", (0, comp((9, "a", b"\x01" + I(-3)))))
wire("data-huge-list", (0, comp((9, "a", b"\x01" + I(0x7FFFFFFF)))))
wire("data-large-list", (0, comp((9, "a", b"\x01" + I(400000)))))
wire("data-list-without-type", (0, comp((9, "a", b"\0" + I(3)))))
wire("data-list-odd-type", (0, comp((9, "a", b"\x20" + I(1)))))
wire("data-odd-type", (0, comp((99, "a", b""))))
wire("data-end", (0, b"\0"))
tail("data-missing", stack((0, b"")))
wire("data-int", (0, b"\x03" + I(7)))
wire("data-snbt", (0, b"\x08" + ns("{b:1,a:[1,2]}")))
wire("data-bad-snbt", (0, b"\x08" + ns("{b:")))
wire("data-quota-names", (0, comp((8, "abc", ns("de")), (10, "x", body()), (7, "a", I(2097152 - 300)))))
wire("data-quota-just-over", (0, comp((7, "a", I(2097152 - 48 - 28 - 2 - 24 + 1)))))
wire("data-quota-at", (0, comp((7, "a", I(2097152 - 48 - 28 - 2 - 24)))))
for n in (510, 511, 512, 513):
    wire(f"data-deep-{n}", (0, b"\x0a" + b"\x0a\0\x01a" * n + b"\0" * (n + 1)))
    wire(f"data-deep-lists-{n}", (0, b"\x0a\x09\0\x01a" + (b"\x09" + I(1)) * (n - 1) + b"\x01" + I(1) + b"\x05" + b"\0"))
wire("bucket-string", (62, b"\x08" + ns("x")))
wire("bucket-list", (62, b"\x09\x03" + I(2) + I(1) + I(2)))
wire("bucket", (62, comp((3, "b", I(1)), (3, "a", I(2)))))
wire("entity", (61, vi(3) + comp((3, "b", I(1)))))
wire("entity-unknown", (61, vi(999) + comp()))
wire("entity-int", (61, vi(3) + b"\x03" + I(1)))
wire("block-entity", (63, vi(3) + comp((3, "b", I(1)))))
wire("block-entity-unknown", (63, vi(120) + comp()))

# ---- text ----
wire("name-plain", (6, b"\x08" + ns("hi")))
wire("name-compound", (6, comp((8, "text", ns("hi")), (1, "bold", b"\1"), (8, "color", ns("red")))))
wire("name-order", (6, comp((8, "color", ns("#00ff00")), (1, "italic", b"\0"), (1, "bold", b"\1"), (8, "text", ns("hi")))))
wire("name-only-text", (6, comp((8, "text", ns("hi")))))
wire("name-junk", (6, comp((8, "text", ns("hi")), (3, "junk", I(1)))))
wire("name-list", (6, b"\x09\x08" + I(2) + ns("a") + ns("b")))
wire("name-empty-list", (6, b"\x09\0" + I(0)))
wire("name-bad-color", (6, comp((8, "text", ns("hi")), (8, "color", ns("nope")))))
wire("name-empty-compound", (6, comp()))
wire("name-int", (9, b"\x03" + I(4)))
wire("name-end", (9, b"\0"))
wire("lore-mixed", (11, vi(2) + b"\x08" + ns("a") + comp((8, "translate", ns("a.b")))))
wire("sign-bad", (119, b"\x08" + ns("a") + b"\x03" + I(1)))
wire("sign", (119, (b"\x08" + ns("a")) * 4 + b"\1" + (b"\x08" + ns("b")) * 4 + vi(3) + b"\1"))

# ---- components without a codec for the wire ----
wire("intangible", (22, comp((3, "a", I(1)))))
wire("intangible-bad", (22, b"\x03" + I(1)))
wire("lock-empty", (82, comp()))
wire("lock-items", (82, comp((8, "items", ns("#minecraft:logs")))))
wire("lock-tag-unknown", (82, comp((8, "items", ns("#w:nope")))))
wire("lock-count", (82, comp((10, "count", body((3, "min", I(3)), (3, "max", I(1)))))))
wire("lock-count-one", (82, comp((10, "count", body((3, "min", I(3)), (3, "max", I(3)))))))
wire("loot", (83, comp((8, "loot_table", ns("a/b")), (4, "seed", struct.pack(">q", 5)))))
wire("loot-seedless", (83, comp((8, "loot_table", ns("w:a/b")), (4, "seed", struct.pack(">q", 0)))))
wire("loot-bad", (83, comp((8, "loot_table", ns("A")))))
wire("recipes", (69, b"\x09\x08" + I(2) + ns("a") + ns("w:b")))
wire("recipes-bad", (69, b"\x08" + ns("a")))
wire("map-decorations", (50, comp((10, "a", body((8, "type", ns("player")), (6, "x", struct.pack(">d", 1)), (3, "z", I(2)), (5, "rotation", f(3)))))))
wire("map-decorations-bad", (50, comp((10, "a", body((8, "type", ns("player")))))))
wire("debug-stick", (60, comp((8, "oak_log", ns("axis")))))
wire("debug-stick-bad", (60, comp((8, "oak_log", ns("facing")))))
wire("dispense-name", (45, b"\x08" + ns("boat")))
wire("dispense-unknown", (45, b"\x08" + ns("w:boat")))
wire("dispense-list", (45, b"\x09\x0a" + I(1) + body((8, "type", ns("drop_item")), (3, "x", I(1)))))

# ---- registry entries ----
for name, i, before, after in (("effect", 54, b"\0\0" + vi(1), vi(0) + vi(5) + b"\0\1\1\0" + b"\0"), ("potion", 54, b"\1", b"\0\0\0"),
                               ("stew", 56, vi(1), vi(3)), ("enchantment", 13, vi(1), vi(1)),
                               ("attribute", 16, vi(1), s("w:a") + struct.pack(">d", 1) + vi(0) + vi(0) + vi(0)),
                               ("trim", 59, b"", b""), ("instrument", 64, b"", b""), ("sound", 84, b"", b""), ("hidden", 18, b"\0\0" + vi(1), b"")):
    for v in (5000, -1):
        wire(f"{name}-id-{v}", (i, before + vi(v) + after))
for i in (8, 43, 89, 90, 91, 101, 102, 103, 104, 105, 106, 107, 108, 110, 113, 114, 118, 65, 67, 88, 68, 27,
          12, 40, 41, 47, 51, 76, 92, 93, 94, 95, 96, 97, 98, 99, 100, 109, 111, 112, 115, 116, 117, 122):
    for v in (0, 1, 5000, -1): wire(f"variant-{i}-{v}", (i, vi(v) + (vi(6) if i in (40, 41) else b"")))
wire("bees-unknown-type", (80, vi(1) + vi(999) + comp() + vi(1) + vi(2)))
wire("banner-id", (75, vi(1) + vi(5000) + vi(3)))
wire("banner-color", (75, vi(1) + vi(3) + vi(99)))
wire("firework-shape", (71, vi(99) + vi(0) + vi(0) + b"\0\1"))
wire("equip-slot", (32, vi(99) + vi(1) + b"\0\0\0\1\1\1\0\0" + vi(1)))
wire("attribute-names", (16, vi(1) + vi(1) + s("w:a") + struct.pack(">d", 1) + vi(77) + vi(77) + vi(0)))
wire("consume-animation", (24, f(1) + vi(99) + vi(1) + b"\1" + vi(0)))
wire("consume-kind", (24, f(1) + vi(1) + vi(1) + b"\1" + vi(1) + vi(77)))
wire("enchant-level-zero", (13, vi(1) + vi(2) + vi(0)))
wire("enchant-twice", (13, vi(2) + vi(2) + vi(1) + vi(2) + vi(4)))
wire("enchant-bad-then-good", (13, vi(2) + vi(2) + vi(300) + vi(2) + vi(4)))
wire("hidden-effect", (54, b"\0\0" + vi(1) + vi(0) + vi(2) + vi(5) + b"\0\1\1\1" + vi(1) + vi(9) + b"\0\1\1\0" + b"\0"))
wire("effect-amplifier", (54, b"\0\0" + vi(1) + vi(0) + vi(400) + vi(5) + b"\0\1\1\0" + b"\0"))
for k in (0, 1, 3, 9, -1):
    wire(f"modifier-display-{k}", (16, vi(1) + vi(1) + s("w:a") + struct.pack(">d", 1.5) + vi(0) + vi(0) + vi(k)))

# ---- strings and identifiers ----
for n, t in enumerate(("Stone", "a/b", "a/b:c", ":x", "a:", "", "a:b:c", "..:x", ".:x", "a b", 'a"\\\n\u00e9\u007f:b', "x:\U0001F600", "stone")):
    wire(f"model-{n}", (10, s(t)))
wire("model-long", (10, s("a" * 300)))
wire("string-negative", (10, vi(-1)))
wire("string-missing", (10, vi(5) + b"ab"))
wire("string-too-many-bytes", (57, vi(1) + vi(3073) + b"a" * 10))
wire("string-too-long", (57, vi(1) + s("a" * 1025) + b"\0"))
wire("string-too-long-pairs", (57, vi(1) + s("\U0001F600" * 513) + b"\0"))
wire("string-fits-pairs", (57, vi(1) + s("\U0001F600" * 512) + b"\0"))
for n, t in enumerate((b"a\xffb", b"\xc3", b"\xe2\x82", b"\xed\xa0\x80", b"\xf0\x9f\x98", b"\xc0\x80", b"\xf5\x80\x80\x80", b"\xe2\x28\xa1")):
    wire(f"string-not-utf8-{n}", (57, vi(1) + s(t) + b"\0"))
wire("varint-long", (3, b"\xff\xff\xff\xff\xff\x01"))
wire("varint-extra-bits", (3, b"\x85\x80\x80\x80\x70"))
wire("varint-minus-one", (3, b"\xff\xff\xff\xff\x7f"))

# ---- counts ----
for name, i, before in (("enchantments", 13, b""), ("tooltip", 18, b"\0\0"), ("block-state", 79, b""), ("lore", 11, b""), ("attributes", 16, b""),
                        ("tool", 28, b""), ("properties", 73, b"\0\0\0"), ("effects", 54, b"\0\0"), ("fireworks", 72, vi(1)), ("model-data", 17, b""),
                        ("container", 78, b""), ("bees", 80, b""), ("pages", 57, b""), ("bundle", 53, b""), ("banner", 75, b""), ("break", 15, b""),
                        ("projectiles", 52, b""), ("holders", 33, b"")):
    for n in (-1, -2147483648, 2147483647, 70000, 257):
        wire(f"count-{name}-{n}", (i, before + vi(n)))
wire("properties-negative-whole", (73, b"\0\0\0" + vi(-1) + b"\0\0\0\0"))
tail("patch-counts-cancel", vi(1) + vi(1) + vi(-1) + vi(1) + vi(3))
tail("patch-negative-removed", vi(1) + vi(1) + vi(0) + vi(-2))
tail("patch-negative-added", vi(1) + vi(1) + vi(-3) + vi(2))
wire("patch-twice", (3, vi(1)), (2, vi(7)), (3, vi(2)))
wire("patch-added-removed", (3, vi(1)), removed=(3,), item=900)
wire("block-state", (79, vi(7) + b"".join(s(a) + s(b) for a, b in (("axis", "x"), ("facing", "north"), ("lit", "true"), ("waterlogged", "false"), ("half", "top"), ("", "e"), ("axis", "y")))))
wire("block-state-many", (79, vi(40) + b"".join(s(f"property_{n}") + s(str(n)) for n in range(40))))

# ---- templates and other checks ----
wire("template-negative", (25, vi(1) + vi(-4) + vi(0) + vi(0)))
wire("template-air-then-bad", (25, vi(0) + vi(1) + vi(1) + vi(0) + vi(9999)))
wire("template-unknown", (25, vi(5000) + vi(0)))
wire("generation-4", (58, s("t") + b"\0" + s("a") + vi(4) + vi(0) + b"\0"))
wire("generation-minus", (58, s("t") + b"\0" + s("a") + vi(-1) + vi(0) + b"\0"))
wire("generation-4-cut", (58, s("t") + b"\0" + s("a") + vi(4) + vi(0)))
wire("enchantable-0", (31, vi(0)))
wire("enchantable-minus", (31, vi(-5)))
wire("cut-float", (7, b"\1\2"))
wire("cut-uuid", (73, b"\1" + b"\1" * 11))
wire("cut-uuid-early", (73, b"\1" + b"\1" * 3))
wire("cut-double", (16, vi(1) + vi(1) + s("w:a") + b"\0" * 5))
P = lambda *tests: vi(1) + b"\0\0\0" + vi(0) + vi(len(tests)) + b"".join(tests)
wire("test-damage", (15, P(b"\1" + vi(0) + comp((10, "damage", body((3, "min", I(1))))))))
wire("test-damage-one", (15, P(b"\1" + vi(0) + comp((3, "damage", I(1))))))
wire("test-bad", (15, P(b"\1" + vi(0) + b"\x03" + I(1))))
wire("test-unknown", (15, P(b"\1" + vi(99) + comp())))
wire("test-present", (15, P(b"\0" + vi(3) + comp((3, "x", I(1))))))
wire("test-present-bad", (15, P(b"\0" + vi(3) + b"\x03" + I(1))))
wire("test-present-unknown", (15, P(b"\0" + vi(999) + comp())))
wire("test-nbt-string", (15, vi(1) + b"\0\0\1" + b"\x08" + ns("{}")))
wire("test-twice", (15, P(b"\0" + vi(3) + comp(), b"\0" + vi(3) + comp())))

# ---- saved form ----
def data(name, text, to=("nbt", "hash")): add(name, "json", text, to=to)
def item(c): return '{"id":"stone","components":{%s}}' % c
beh = lambda t: item('"dispense_behavior":%s' % t)
snd = lambda v: beh('[{"type":"shoot_projectile","offset":[0,1,2],"scale":1,"uncertainty":0,"power":1.1,"sound":%s}]' % v)
D = {
    "name": '"boat"', "unknown": '"w:boat"', "bad-name": '"Boat"', "number": "4", "empty": "[]", "map": '{"type":"drop_item"}',
    "list": '[{"type":"drop_item"},{"type":"minecraft:equip"}]', "extra": '[{"type":"drop_item","x":1}]', "untyped": "[{}]",
    "type-unknown": '[{"type":"w:x"}]', "type-bad": '[{"type":"X"}]', "type-number": '[{"type":1}]', "one-bad": '[{"type":"drop_item"},{"type":"w:x"}]',
    "transform": '[{"type":"transform_block","transformer":"honeycomb"}]', "transform-unknown": '[{"type":"transform_block","transformer":"w:x"}]',
    "transform-inline": '[{"type":"transform_block","transformer":[]}]', "transform-none": '[{"type":"transform_block"}]',
    "shoot": '[{"type":"shoot_projectile","offset":[0,0.1,0],"scale":0.7,"uncertainty":6,"power":1.1}]',
    "shoot-none": '[{"type":"shoot_projectile"}]',
    "shoot-ranges": '[{"type":"shoot_projectile","offset":[0,0.1],"scale":0.7,"uncertainty":-1,"power":129}]',
    "shoot-long-offset": '[{"type":"shoot_projectile","offset":[0,0.1,1,2],"scale":0.7,"uncertainty":1,"power":1}]',
}
for k, v in D.items(): data("dispense-saved-" + k, beh(v))
P2 = lambda p: '{"sound":"entity.pig.ambient","volume":%s,"pitch":1}' % p
F = {
    "number": "0.5", "constant": '{"type":"constant","value":2}', "uniform": '{"type":"uniform","min_inclusive":1,"max_exclusive":2}',
    "uniform-bad": '{"type":"uniform","min_inclusive":2,"max_exclusive":2}', "normal": '{"type":"clamped_normal","mean":1,"deviation":2,"min":0,"max":3}',
    "normal-bad": '{"type":"clamped_normal","mean":1,"deviation":2,"min":4,"max":3}', "trapezoid": '{"type":"trapezoid","min":0,"max":3,"plateau":1}',
    "trapezoid-bad": '{"type":"trapezoid","min":4,"max":3,"plateau":1}', "trapezoid-wide": '{"type":"trapezoid","min":0,"max":3,"plateau":4}',
    "unknown": '{"type":"w:x"}', "untyped": "{}", "string": '"x"', "cut": '{"type":"uniform","min_inclusive":2}',
}
for k, v in F.items(): data("float-provider-" + k, snd(P2(v)))
data("dispense-sound-inline", snd('{"sound":{"sound_id":"w:x","range":3},"volume":1,"pitch":1}'))
data("dispense-sound-none", snd("{}"))

for n, v in enumerate(("1e400", "-0.0", "1.5", "2147483648", "-2147483649", "1e9", "99999999999999999999", "true", '"1"', "0.1", "3.9", "-3.9", "1E2", "null")):
    data(f"int-{n}", item('"damage":%s' % v))
    data(f"float-{n}", item('"minimum_attack_charge":%s' % v))
    data(f"long-{n}", item('"container_loot":{"loot_table":"a","seed":%s}' % v))
data("same-key-twice", item('"damage":1,"minecraft:damage":2'))
data("removed-and-added", item('"damage":1,"!damage":{}'))
data("count-float", '{"id":"stone","count":1.9}')
data("id-list", '{"id":["stone"]}')
for n, v in enumerate(('"b"', "[]", "{}", '{"a":{}}', '["a"]', '{"a":[1,"x"]}', '"{a:1b,b:[I;1,2]}"', '"{a:"')):
    data(f"custom-{n}", item('"custom_data":%s' % v))
for depth in (10, 200):
    data(f"custom-deep-{depth}", item('"custom_data":{"a":%s}' % ("[" * depth + "]" * depth)))
    inner = '{"id":"stone"}'
    for _ in range(depth // 10): inner = '{"id":"bundle","components":{"bundle_contents":[%s]}}' % inner
    data(f"bundle-deep-{depth}", inner)
    text = '"a"'
    for _ in range(depth // 4): text = '{"text":"b","extra":[%s]}' % text
    data(f"name-deep-{depth}", item('"custom_name":%s' % text))


# ---- errors that name what they are about ----
wire("enchant-level-256", (13, vi(2) + vi(3) + vi(1) + vi(5) + vi(256)))
wire("enchant-level-minus", (46, vi(1) + vi(0) + vi(-1)))
for i in range(43): add(f"enchant-name-{i}", "wire", blob=stack((13, vi(1) + vi(i) + vi(256))), to=("wire",))
for n, c in enumerate(('"enchantments":{"sharpness":1,"minecraft:sharpness":2}', '"stored_enchantments":{"mending":1,"minecraft:mending":1}',
        '"enchantments":{"sharpness":1,"minecraft:sharpness":2,"unbreaking":0}',
        '"debug_stick_state":{"oak_log":"axis","minecraft:oak_log":"axis"}',
        '"custom_data":{},"minecraft:custom_data":{}', '"lock":{"components":{"damage":1,"minecraft:damage":2}}',
        '"lock":{"predicates":{"damage":{},"minecraft:damage":{}}}', '"map_decorations":{"a":{"type":"player","x":1,"z":1,"rotation":0},"a":{"type":"player","x":2,"z":1,"rotation":0}}',
        '"lock":{"predicates":{"potion_contents":{"effects":{"contains":[{"speed":{},"minecraft:speed":{"ambient":true}}]}}}}')):
    data(f"twice-{n}", item(c))

# ---- strings over 65,535 bytes ----
L = "a" * 65536
for name, t in (("plain", L), ("fits", "a" * 65535), ("two-bytes", "\u00e9" * 32768), ("zero", "\\u0000" * 32768), ("pairs", "\U0001F600" * 10923)):
    data(f"long-name-{name}", item('"custom_name":"%s"' % t), to=("nbt", "wire", "hash"))
    data(f"long-data-{name}", item('"custom_data":{"a":"%s","b":1}' % t), to=("nbt", "wire", "hash"))
data("long-name-inner", item('"custom_name":{"text":"%s","bold":true,"extra":["x",{"text":"%s"}]}' % (L, L + "b")), to=("nbt", "wire", "hash"))
data("long-name-bad", item('"custom_name":{"text":"%s","color":"nope"}' % L), to=("nbt",))
data("long-name-bad-color", item('"custom_name":{"text":"x","color":"%s"}' % L), to=("nbt",))
data("long-lore", item('"lore":["x","%s"]' % L), to=("nbt", "wire", "hash"))
data("long-key", item('"custom_data":{"%s":"x"}' % L), to=("wire", "hash"))
data("long-list", item('"custom_data":{"a":["%s","b"]}' % L), to=("nbt", "wire", "hash"))
data("long-in-bundle", item('"bundle_contents":[{"id":"stone","components":{"custom_name":"%s"}}]' % L), to=("nbt", "wire", "hash"))
data("long-entity-data", item('"entity_data":{"id":"pig","a":"%s"}' % L), to=("nbt", "wire", "hash"))
data("long-writable-page", item('"writable_book_content":{"pages":["%s"]}' % L))
data("long-author", item('"written_book_content":{"title":"t","author":"%s"}' % L), to=("nbt", "wire", "hash"))
data("long-block-state", item('"block_state":{"a":"%s"}' % L), to=("nbt", "wire", "hash"))
every = ("nbt", "wire", "hash", "creative")
data("long-in-lock", item('"lock":{"components":{"custom_name":"%s"}}' % L), to=every)
data("long-in-lock-data", item('"lock":{"predicates":{"custom_data":{"a":"%s"}}}' % L), to=every)
data("long-in-lock-author", item('"lock":{"predicates":{"written_book_content":{"author":"%s"}}}' % L), to=every)
data("long-can-break", item('"can_break":{"blocks":"stone","nbt":{"a":"%s"}}' % L), to=every)
data("long-translate", item('"custom_name":{"translate":"%s","with":["x","%s",{"text":"%s","italic":true}]}' % (L, L + "b", L + "c")), to=every)
data("long-insertion", item('"item_name":{"text":"x","insertion":"%s","click_event":{"action":"copy_to_clipboard","value":"%s"}}' % (L, L + "b")), to=every)
data("long-hover", item('"item_name":{"text":"x","hover_event":{"action":"show_text","value":{"text":"%s","bold":true}}}' % L), to=every)
data("long-two", item('"custom_data":{"b":"%s","a":"%s","c":""}' % (L + "b", L + "a")), to=every)
data("long-two-keys", item('"custom_data":{"%s":"1","%s":{"x":1}}' % (L + "b", L + "a")), to=("wire", "hash", "creative"))
data("long-array", item('"custom_data":{"a":[1,"%s",{"b":2}]}' % L), to=every)
data("long-sign", item('"sign_text_front":{"messages":["","%s","",""]}' % L), to=every)
data("long-page", item('"written_book_content":{"title":"t","author":"a","pages":["%s"]}' % ("\u20ac" * 21846)), to=every)
data("long-page-over", item('"written_book_content":{"title":"t","author":"a","pages":["%s"]}' % L), to=("nbt",))
data("long-remainder", item('"use_remainder":{"id":"stone","components":{"lore":["%s"]}}' % L), to=every)

# ---- what a look at the code raised ----
data("pred-data-twice", item('"lock":{"predicates":{"custom_name":{},"minecraft:custom_name":{}}}'), to=every)
data("break-data-twice", item('"can_break":{"predicates":{"custom_name":{},"minecraft:custom_name":{},"damage":{}}}'), to=("nbt", "hash"))
for n, v in enumerate(('{"a":1}', '{"a":[1,"x"],"b c":{"d":1.5}}', '"{a:1b,\'b c\':[I;1,2]}"', '{}')):
    data(f"pred-custom-data-{n}", item('"lock":{"predicates":{"custom_data":%s}}' % v), to=every)
    data(f"break-nbt-{n}", item('"can_break":{"blocks":"stone","nbt":%s,"predicates":{"custom_data":%s}}' % (v, v)), to=every)
    data(f"place-nbt-{n}", item('"can_place_on":[{"nbt":%s},{"blocks":"dirt"}]' % v), to=every)
for n, v in enumerate(("\\ud83d", "\\ude00\\ud83d", "x\\udbff\\udfffy", "\\udbfe\\udffe", "~0", "~~1", "\\ud83d\\ude00")):
    data(f"half-author-{n}", item('"written_book_content":{"title":"t","author":"%s"}' % v), to=every)
    data(f"half-name-{n}", item('"custom_name":"%s","custom_data":{"%s":"%s"}' % (v, v, v)), to=every)
    data(f"half-state-{n}", item('"block_state":{"%s":"%s"}' % (v, v)), to=every)
data("long-tilde", item('"custom_data":{"a":"%s","b":"~0","c":"~~0","~":"%s"}' % (L, "~" + L)), to=every)
wire("high-author", (58, s("t") + b"\0" + s("\U0010FFFF\U0010F800a") + vi(0) + vi(0) + b"\0"))
wire("high-state", (79, vi(1) + s("\U0010FFFF") + s("\U0010F801")))

# ---- the length-prefixed form clients send in creative mode ----
def sized(*added, removed=(), item=1, count=1, pad=b"", size=None):
    out = vi(count) + vi(item) + vi(len(added)) + vi(len(removed))
    for i, v in added: out += vi(i) + vi(len(v + pad) if size is None else size) + v + pad
    return out + b"".join(vi(i) for i in removed)
def creative(name, blob): add("creative-" + name, "creative", blob=blob, to=("creative", "nbt"))
creative("damage", sized((3, vi(5)), (2, vi(9)), removed=(1,)))
creative("rest", sized((3, vi(5)), pad=b"abc") + b"xy")
creative("empty-value", sized((3, b"")))
creative("cut-float", sized((7, b"\1\2")))
creative("cut-float-second", sized((3, vi(5)), (7, b"\1\2")))
creative("cut-profile", sized((73, b"\1" + b"\1" * 11)))
creative("cut-varint", sized((3, b"\xff\xff")))
creative("string-missing", sized((10, vi(9) + b"ab")))
creative("size-zero", sized((4, b"")))
creative("size-short", sized((3, vi(300)), size=1))
for n in (-1, -2147483648, 50, 2147483647): creative(f"size-{n}", sized((3, vi(5)), size=n))
creative("size-missing", vi(1) + vi(1) + vi(1) + vi(0) + vi(3))
creative("id-unknown", sized((999, b"")))
creative("item-unknown", sized(item=9999))
creative("counts-cut", vi(1) + vi(1) + vi(1))
creative("negative", vi(1) + vi(1) + vi(-1) + vi(0))
creative("not-compound", sized((62, b"\x08" + ns("x"))))
creative("bad-value", sized((0, b"\x08" + ns("x"))))
creative("bad-text", sized((3, vi(5)), (6, b"\x03" + I(4))))
creative("bad-id", sized((10, s("A B"))))
creative("bundle", sized((53, vi(1) + vi(1) + vi(2) + vi(1) + vi(0) + vi(3) + vi(7))))
creative("bundle-cut", sized((53, vi(1) + vi(1) + vi(2) + vi(1) + vi(0) + vi(7) + b"\1")))
creative("level", sized((13, vi(1) + vi(0) + vi(256))))
creative("nbt-cut", sized((0, b"\x0a\x03")))
creative("nbt-missing", sized((0, b"")))
creative("removed-cut", vi(1) + vi(1) + vi(0) + vi(2) + vi(3))
creative("none", vi(0) + b"rest")
creative("lore-many", sized((11, vi(257))))

extra, cases = cases, []

# ---- with a data pack that adds an entry to every registry items refer to ----
REG = ("banner_pattern", "block_transformer", "cat_sound_variant", "cat_variant", "chicken_sound_variant", "chicken_variant", "cow_sound_variant",
       "cow_variant", "damage_type", "decorated_pot_pattern", "dispense_behavior", "enchantment", "frog_variant", "instrument", "jukebox_song",
       "painting_variant", "pig_sound_variant", "pig_variant", "trim_material", "trim_pattern", "wolf_sound_variant", "wolf_variant",
       "zombie_nautilus_variant")
ONE = {"damage_type": 8, "block_transformer": 43, "cat_variant": 113, "cat_sound_variant": 114, "chicken_variant": 105, "chicken_sound_variant": 106,
       "cow_variant": 103, "cow_sound_variant": 104, "pig_variant": 101, "pig_sound_variant": 102, "wolf_variant": 90, "wolf_sound_variant": 91,
       "frog_variant": 108, "zombie_nautilus_variant": 107, "decorated_pot_pattern": 118}
HOLD = {"painting_variant": 110, "trim_material": 65, "instrument": 64, "jukebox_song": 67}
KEY = {8: "damage_type", 43: "block_transformer", 113: "cat/variant", 114: "cat/sound_variant", 105: "chicken/variant", 106: "chicken/sound_variant",
       103: "cow/variant", 104: "cow/sound_variant", 101: "pig/variant", 102: "pig/sound_variant", 90: "wolf/variant", 91: "wolf/sound_variant",
       108: "frog/variant", 107: "zombie_nautilus/variant", 118: "provides_pottery_pattern", 110: "painting/variant", 65: "provides_trim_material",
       64: "instrument", 67: "jukebox_playable"}
for v in (0, 1, 2, 3, 40, 43, 44, 51, 52, 53, 200):
    for r, i in ONE.items(): wire(f"pack-{r}-{v}", (i, vi(v)))
    for r, i in HOLD.items(): wire(f"pack-{r}-{v}", (i, vi(v)))
    wire(f"pack-enchantment-{v}", (13, vi(1) + vi(v) + vi(3)))
    wire(f"pack-trim-{v}", (59, vi(1) + vi(v)))
    wire(f"pack-banner-{v}", (75, vi(1) + vi(v) + vi(2)))
for r, i in list(ONE.items()) + list(HOLD.items()):
    for e in ("aaa:zap", "zzz:zap", "w:nope"):
        data(f"pack-{r}-{e[0]}", item('"%s":"%s"' % (KEY[i], e)), to=("nbt", "wire", "hash"))
for e in ("aaa:zap", "zzz:zap", "w:nope"):
    data(f"pack-enchantment-{e[0]}", item('"enchantments":{"%s":2,"sharpness":1}' % e))
    # Vanilla sends two enchantments in the order of Java's identity hashes, which no run shares
    # with the next: on the wire there is one.
    data(f"pack-enchantment-one-{e[0]}", item('"enchantments":{"%s":2}' % e), to=("wire",))
    data(f"pack-trim-{e[0]}", item('"trim":{"material":"%s","pattern":"%s"}' % (e, e)), to=("nbt", "wire", "hash"))
    data(f"pack-banner-{e[0]}", item('"banner_patterns":[{"pattern":"%s","color":"red"}]' % e), to=("nbt", "wire", "hash"))
    data(f"pack-dispense-{e[0]}", item('"dispense_behavior":"%s"' % e), to=("nbt", "wire", "hash"))
    data(f"pack-resist-{e[0]}", item('"damage_resistant":{"types":["%s","arrow"]}' % e), to=("nbt", "wire", "hash"))
    data(f"pack-lock-{e[0]}", item('"lock":{"predicates":{"enchantments":[{"enchantments":"%s"}],"trim":{"material":"%s"},"jukebox_playable":{"song":"%s"}}}' % (e, e, e)), to=("nbt", "wire", "hash"))
    data(f"pack-exact-{e[0]}", item('"lock":{"components":{"instrument":"%s"}}' % e), to=("nbt", "hash"))
TAGS = {"item": ("repairable", '{"items":"%s"}'), "mob_effect": ("death_protection", '{"death_effects":[{"type":"remove_effects","effects":"%s"}]}'),
        "damage_type": ("damage_resistant", '{"types":"%s"}'), "block": ("tool", '{"rules":[{"blocks":"%s"}]}'), "entity_type": ("equippable", '{"slot":"head","allowed_entities":"%s"}'),
        "banner_pattern": ("provides_banner_patterns", '"%s"'), "enchantment": ("lock", '{"predicates":{"enchantments":[{"enchantments":"%s"}]}}')}
for r, (c, v) in TAGS.items():
    for t in ("rig:mine", "rig:nope"): data(f"pack-tag-{r}-{t[4:]}", item('"%s":%s' % (c, v % ("#" + t))), to=("nbt", "wire", "hash"))
wire("pack-tag-wire", (33, vi(0) + s("rig:mine")))
wire("pack-tag-wire-nope", (33, vi(0) + s("rig:nope")))
# An item's own values follow the shifted ids: sending them again changes nothing.
for name in ("music_disc_cat", "music_disc_13", "amethyst_shard", "netherite_ingot", "goat_horn", "angler_pottery_sherd", "diamond_axe", "honeycomb", "wind_charge", "creeper_banner_pattern"):
    for c in ("jukebox_playable", "provides_trim_material", "instrument", "provides_pottery_pattern", "block_transformer", "dispense_behavior", "damage_type"):
        for e in ("aaa:zap", "minecraft:cat", "minecraft:13", "minecraft:amethyst", "minecraft:netherite", "minecraft:angler", "minecraft:axe", "minecraft:honeycomb", "minecraft:wind_charge"):
            if (e[0] == "a") or (e[10:] in name) or (e[10:] == "axe" and "axe" in name):
                data(f"pack-own-{name}-{c}-{e[-6:].replace(':', '')}", '{"id":"%s","components":{"%s":"%s"}}' % (name, c, e), to=("nbt", "wire"))
creative("pack", sized((13, vi(1) + vi(0) + vi(3)), (67, vi(1))))
wire("pack-level", (13, vi(1) + vi(0) + vi(300)))
data("pack-twice", item('"enchantments":{"aaa:zap":1,"aaa:zap":2,"sharpness":1}'))

pack, cases = cases, []
gen_text.text_cases(add, stack, vi, s, ns, body, comp)

out = sys.argv[1]
for name, cs in (("extra", extra), ("pack", pack), ("text", cases)):
    assert len({c["id"] for c in cs}) == len(cs)
    with open(f"{out}/{name}.json", "w") as fh: json.dump({"cases": cs}, fh, ensure_ascii=False)
    print(name, len(cs), "cases")

# The pack copies one of vanilla's own entries for each registry, from the data generator's report.
data_dir = sys.argv[2]
for r in REG:
    d = f"{data_dir}/{r}"
    text = open(f"{d}/{sorted(os.listdir(d))[0]}").read()
    for ns_ in ("aaa", "zzz"):
        os.makedirs(f"{out}/pack/data/{ns_}/{r}", exist_ok=True)
        open(f"{out}/pack/data/{ns_}/{r}/zap.json", "w").write(text)
for r, v in (("item", "stone"), ("mob_effect", "speed"), ("damage_type", "aaa:zap"), ("block", "stone"), ("entity_type", "pig"), ("banner_pattern", "base"), ("enchantment", "aaa:zap")):
    os.makedirs(f"{out}/pack/data/rig/tags/{r}", exist_ok=True)
    json.dump({"values": [v]}, open(f"{out}/pack/data/rig/tags/{r}/mine.json", "w"))
