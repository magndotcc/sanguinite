#!/usr/bin/env python3
"""Writes store_put.blood and store_get.blood: how each of mcitem's table types is written into start.dat and read back.

Run it in pkg/mcitem after changing a type that a table holds, then raise STORED_VERSION in restore.blood.
It reads the type definitions from the package itself, so a new field or variant is picked up at once.
"""
import glob, re, sys

ROOTS = ['RuleBook', 'Enchantments', 'BookIds', 'MenuItems', 'RecipeTable', 'Vec<ItemInfo>', 'LootBook', 'TradeBook', 'EffectBook', 'FuelBook']
# Fields that aren't stored: how the reader makes them.
MADE = {
    ('RuleBook', 'names'): 'names',
    ('RuleBook', 'waves'): 'if s.bool() { .Some(mcphys.SinTable.new()) } else { .None }',
    ('RuleBook', 'depth'): '0',
    ('RuleBook', 'seen'): 'Option<Map<Vec<u8>, i32>>.None',
}
PUT_MADE = {('RuleBook', 'waves'): 's.bool(v.waves is .Some(_))'}
# Values with a form of their own: writer in store.blood, reader in restore.blood.
OWN = {'IdSet': 1, 'mcslot.ItemStack': 3, 'mcslot.ComponentPatch': 1, 'mcslot.Component': 1, 'mcslot.RawNbt': 1, 'mcnbt.Tag': 1,
       'mcslot.TrimPatternHolder': 1, 'mcslot.Food': 6}
IDS = {'mcslot.DyeColor': ('dye_from_id', 15), 'mcslot.ConsumeAnimation': ('consume_animation_from_id', None),
       'mcslot.EquipmentSlot': ('equipment_slot_from_id', 7), 'mcslot.FireworkShape': ('firework_shape_from_id', 4),
       'mcslot.AttributeOperation': ('attribute_operation_from_id', 2), 'mcslot.SlotGroup': ('slot_group_from_id', 10)}
PLAIN = {'i32': ('s.int({}.to_i64())', 'get_i32(mut s)', 1), 'i64': ('s.int({})', 's.int()', 1),
         'u32': ('s.uint({}.to_u64())', 's.uint_to(0xFFFF_FFFF).to_u32()', 1), 'u8': ('s.uint({}.to_u64())', 's.uint_to(255).to_u8()', 1),
         'f32': ('s.f32({})', 's.f32()', 4), 'f64': ('s.f64({})', 's.f64()', 8), 'bool': ('s.bool({})', 's.bool()', 1),
         'str': ('s.text({})', 's.text()', 1)}
LISTS = {'i32': 'i32s', 'u32': 'u32s', 'f32': 'f32s'}


def split(text):
    out, depth, cur = [], 0, ''
    for c in text:
        if c in '<([': depth += 1
        if c in '>)]': depth -= 1
        if c == ',' and depth == 0: out.append(cur.strip()); cur = ''
        else: cur += c
    if cur.strip(): out.append(cur.strip())
    return out


types = {}
for name in sorted(glob.glob('*.blood')):
    if 'test' in name or 'bench' in name or name.startswith('store_'): continue
    text = open(name).read()
    for m in re.finditer(r'^(?:pub |priv )?(struct|enum) (\w+)(<T[^>]*>)?[^\n{]*\{(?: ([^\n]*) \}$|\n(.*?)^\})', text, re.M | re.S):
        lines = [l.strip().rstrip(',') for l in (m[4] or m[5] or '').split('\n')]
        lines = [l for l in lines if l and not l.startswith('//')]
        if m[1] == 'struct':
            body = [re.fullmatch(r'(?:pub |priv )?(\w+): (.+)', l) for l in lines]
            if None in body: sys.exit(f'{name}: {m[2]}: a field I cannot read')
            types[m[2]] = ('struct', bool(m[3]), [(f[1], f[2].rstrip(',')) for f in body])
        else:
            body = [re.fullmatch(r'(\w+)(?:\((.*)\))?', l) for l in lines]
            if None in body: types[m[2]] = ('odd', False, []); continue
            types[m[2]] = ('enum', False, [(f[1], split(f[2] or '')) for f in body])


def generic(t, name):
    return t[len(name) + 1:-1] if t.startswith(name + '<') else None


def parts(t):
    """The type arguments a type is made of."""
    if t.startswith('('): return split(t[1:-1])
    if t.startswith('['): return [t[1:-1].split(';')[0]]
    for g in ('Vec', 'Option', 'Box'):
        if generic(t, g): return [generic(t, g)]
    return []


def fields(t):
    """What a named type holds, as (kind, rows), with a type argument put in."""
    base, arg = re.fullmatch(r'(\w+)(?:<(.*)>)?', t).groups()
    kind, takes, rows = types[base]
    if kind == 'odd': sys.exit(f'{t}: an enum I cannot read')
    fill = lambda x: re.sub(r'\bT\b', arg, x) if takes else x
    if kind == 'struct': return kind, [(n, fill(x)) for n, x in rows if (t, n) not in MADE]
    return kind, rows


def known(t): return t in PLAIN or t in OWN or t in IDS
def named(t): return not known(t) and not parts(t)
def mangle(t): return re.sub(r'_+', '_', re.sub(r'(?<=[a-z0-9])(?=[A-Z])', '_', re.sub(r'[^\w]', '_', t.replace('mcslot.', '').replace('mcnbt.', ''))).lower()).strip('_')


def below(t):
    if known(t): return []
    if not named(t): return parts(t)
    kind, rows = fields(t)
    return [x for _, x in rows] if kind == 'struct' else [x for _, l in rows for x in l]


# Every type in use, and the ones that can hold themselves.
seen, order = set(), []
def walk(t):
    if t in seen: return
    seen.add(t)
    for x in below(t): walk(x)
    order.append(t)
for r in ROOTS: walk(r)


def reach(t):
    out, todo = set(), below(t)
    while todo:
        x = todo.pop()
        if x not in out: out.add(x); todo += below(x)
    return out
loops = {t for t in order if t in reach(t)}
deep = {t for t in order if t in loops or reach(t) & loops}


def least(t, stack=()):
    """The fewest bytes a value takes."""
    if t in PLAIN: return PLAIN[t][2]
    if t in OWN: return OWN[t]
    if t in IDS or generic(t, 'Vec') or generic(t, 'Option') or t in stack: return 1
    if t.startswith('['): return least(parts(t)[0]) * int(t[1:-1].split(';')[1])
    if generic(t, 'Box'): return least(parts(t)[0], stack)
    if parts(t): return sum(least(x, stack) for x in parts(t))
    kind, rows = fields(t)
    if kind == 'struct': return max(1, sum(least(x, stack + (t,)) for _, x in rows))
    return 1


def put(t, v, pad):
    if t in PLAIN: return [pad + PLAIN[t][0].format(v)]
    if t in OWN: return [f'{pad}put_{mangle(t)}({v}, mut s)']
    if t in IDS: return [f'{pad}s.uint({v}.id().to_u64())']
    if generic(t, 'Option'):
        inner = put(generic(t, 'Option'), 'x', pad + '        ')
        return [f'{pad}match {v} {{', f'{pad}    .Some(x) => {{', f'{pad}        s.bool(true)', *inner, f'{pad}    }},', f'{pad}    .None => {{ s.bool(false) }},', f'{pad}}}']
    if generic(t, 'Box'): return put(generic(t, 'Box'), f'{v}.view()', pad)
    if t.startswith('['):
        n = int(t[1:-1].split(';')[1])
        return [x for i in range(n) for x in put(parts(t)[0], f'{v}[{i}]', pad)]
    if t.startswith('('): return [x for i, p in enumerate(parts(t)) for x in put(p, f'{v}.{i}', pad)]
    e = generic(t, 'Vec')
    if e in LISTS: return [f'{pad}s.{LISTS[e]}({v})']
    if e: return [f'{pad}put_{mangle(e)}_list({v}, mut s)']
    return [f'{pad}put_{mangle(t)}({v}, mut s)']


def get(t, left):
    more = f', {left}' if t in deep else ''
    if t in PLAIN: return PLAIN[t][1]
    if t in OWN: return f'get_{mangle(t)}(mut s)'
    if t in IDS: return f'mcslot.{IDS[t][0]}(s.uint_to({IDS[t][1] or most_animation}).to_i32())'
    if generic(t, 'Option'): return f'if s.bool() {{ .Some({get(generic(t, "Option"), left)}) }} else {{ .None }}'
    if generic(t, 'Box'): return f'Box.new({get(generic(t, "Box"), left)})'
    e = generic(t, 'Vec')
    if e in LISTS: return f's.{LISTS[e]}()'
    if e: return f'get_{mangle(e)}_list(mut s{more})'
    return f'get_{mangle(t)}(mut s{more})'


animations = re.search(r'pub enum ConsumeAnimation \{(.*?)\n\}', open('../mcslot/types.blood').read(), re.S)[1]
most_animation = len(re.findall(r'^    \w+', animations, re.M)) - 1

HEAD = '''// Made by fixtures/store_code.py from the types themselves: run it again instead of changing this file.
{}
namespace mcitem
'''
outs, ins = [HEAD.format('// How the values in our tables are written into `start.dat`.')], [HEAD.format('// How the values in our tables are read from `start.dat`. A broken value marks the reader as failed.')]
for t in order:
    if known(t): continue
    name = mangle(t)
    e = generic(t, 'Vec')
    takes = ', deep: u32' if t in deep else ''
    if e and e not in LISTS:
        outs.append(f'fn put_{mangle(e)}_list(v: {t}, mut s: mcdata.StoreOut) {{\n    s.uint(v.len())\n    for i in 0..v.len() {{\n' + '\n'.join(put(e, 'v[i]', '        ')) + '\n    }\n}\n')
        ins.append(f'fn get_{mangle(e)}_list(mut s: mcdata.StoreIn{takes}) -> {t} {{\n    let n = s.count({least(e)})\n    let v: {t} = Vec.with_capacity(n)\n    for _ in 0..n {{\n        let x: {e} = {get(e, "deep")}\n        v.push(x)\n    }}\n    v\n}}\n')
    elif t.startswith('('):
        ins.append(f'fn get_{name}(mut s: mcdata.StoreIn{takes}) -> {t} {{\n' + ''.join(f'    let x{i}: {p} = {get(p, "deep")}\n' for i, p in enumerate(parts(t))) + '    (' + ', '.join(f'x{i}' for i in range(len(parts(t)))) + ')\n}\n')
    elif t.startswith('['):
        n = int(t[1:-1].split(';')[1])
        ins.append(f'fn get_{name}(mut s: mcdata.StoreIn) -> {t} {{\n' + ''.join(f'    let x{i} = {get(parts(t)[0], "deep")}\n' for i in range(n)) + '    [' + ', '.join(f'x{i}' for i in range(n)) + ']\n}\n')
    elif named(t):
        kind, rows = fields(t)
        if kind == 'struct':
            made = [n for (o, n) in MADE if o == t]
            extra = ', move names: RuleNames' if t == 'RuleBook' else ''
            lines = [x for n, ty in rows for x in put(ty, f'v.{n}', '    ')] + ['    ' + PUT_MADE[(t, n)] for n in made if (t, n) in PUT_MADE]
            outs.append(f'fn put_{name}(v: {t}, mut s: mcdata.StoreOut) {{\n' + '\n'.join(lines) + '\n}\n')
            if t in ('LootBook', 'EffectBook', 'FuelBook', 'TradeBook'): extra = ', move names: RuleNames'
            fix = lambda ty, g: g.replace('(mut s', '(mut s, names', 1) if ty in ('RuleBook', 'LootBook') else g
            ins.append(f'fn get_{name}(mut s: mcdata.StoreIn{extra}{takes}) -> {t} {{\n' + ''.join(f'    let {n}: {ty} = {fix(ty, get(ty, "deep"))}\n' for n, ty in rows)
                       + ''.join(f'    let {n} = {MADE[(t, n)]}\n' for n in made if MADE[(t, n)] != n) .replace('let waves =', 'let waves: Option<mcphys.SinTable> =').replace('let depth =', 'let depth: i32 =')
                       + f'    {t} {{ ' + ', '.join([n for n, _ in rows] + made) + ' }\n}\n')
        else:
            arms, back = [], []
            for i, (n, args) in enumerate(rows):
                names = [f'a{k}' for k in range(len(args))]
                pat = f'.{n}' + (f'({", ".join(names)})' if args else '')
                arms += [f'        {pat} => {{', f'            s.uint({i})', *[x for a, ty in zip(names, args) for x in put(ty, a, '            ')], '        },']
                lets = [f'            let {a}: {ty} = {get(ty, "left")}' for a, ty in zip(names, args)]
                back.append((i, [f'            {pat}'], lets))
            outs.append(f'fn put_{name}(v: {t}, mut s: mcdata.StoreOut) {{\n    match v {{\n' + '\n'.join(arms) + '\n    }\n}\n')
            code = f'fn get_{name}(mut s: mcdata.StoreIn{takes}) -> {t} {{\n'
            if t in deep: code += '    if deep == 0 { s.fail_now() }\n    let left = if deep == 0 { 0 } else { deep - 1 }\n'
            code += f'    match s.uint_to({len(rows) - 1}) {{\n'
            # The first one also stands for everything after a failure, so it must be one that ends.
            for i, r, lets in back[1:] + back[:1]:
                key = '_' if i == 0 else str(i)
                code += f'        {key} => {r[0].strip()},\n' if not lets else f'        {key} => {{\n' + '\n'.join(lets) + '\n' + r[0] + '\n        },\n'
            ins.append(code + '    }\n}\n')
open('store_put.blood', 'w').write('\n'.join(outs))
open('store_get.blood', 'w').write('\n'.join(ins))
print(len(order), 'types;', len(deep), 'can be nested')
