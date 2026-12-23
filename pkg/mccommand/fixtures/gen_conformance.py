#!/usr/bin/env python3
"""Builds mccommand conformance fixtures from vanilla's recorded answers.

Inputs:
  --commands  /tmp/mc-ref-26/generated/reports/commands.json
  --registries /tmp/mc-ref-26/generated/reports/registries.json
  --goldens   $BMC_GOLDENS/command_parse.jsonl
  --lookup    directory written by LookupOracle.java (resources.tsv, blockprops.tsv)
Outputs under --out:
  tree.tsv             the vanilla command tree (nodes, permissions, parsers, properties)
  shards/shard_N.tsv   expected parse results split round-robin
"""
import argparse, json, os, struct, sys, contextlib

def esc(s):
    return s.replace('\\', '\\\\').replace('\t', '\\t').replace('\n', '\\n').replace('\r', '\\r')

def mutf(b):
    out = []
    i = 0
    n = len(b)
    while i < n:
        c = b[i]
        if c < 0x80:
            out.append(chr(c)); i += 1
        elif c & 0xE0 == 0xC0 and i + 1 < n:
            out.append(chr(((c & 0x1F) << 6) | (b[i+1] & 0x3F))); i += 2
        elif c & 0xF0 == 0xE0 and i + 2 < n:
            out.append(chr(((c & 0x0F) << 12) | ((b[i+1] & 0x3F) << 6) | (b[i+2] & 0x3F))); i += 3
        else:
            out.append('\ufffd'); i += 1
    return ''.join(out)

def parse_error_blob(data):
    pos = 0
    def take(n):
        nonlocal pos
        s = data[pos:pos+n]; pos += n; return s
    def u16(): return int.from_bytes(take(2), 'big')
    def i32(): return int.from_bytes(take(4), 'big', signed=True)
    def string(): return mutf(take(u16()))
    def payload(t):
        nonlocal pos
        if t == 1: return int.from_bytes(take(1), 'big', signed=True)
        if t == 2: return int.from_bytes(take(2), 'big', signed=True)
        if t == 3: return i32()
        if t == 4: return int.from_bytes(take(8), 'big', signed=True)
        if t == 5: return struct.unpack('>f', take(4))[0]
        if t == 6: return struct.unpack('>d', take(8))[0]
        if t == 7: return list(take(i32()))
        if t == 8: return string()
        if t == 9:
            et = take(1)[0]; n = i32(); return [payload(et) for _ in range(n)]
        if t == 10:
            d = {}
            while True:
                tt = take(1)[0]
                if tt == 0: break
                k = string(); d[k] = payload(tt)
            return d
        if t == 11: return [i32() for _ in range(i32())]
        if t == 12: return [int.from_bytes(take(8), 'big', signed=True) for _ in range(i32())]
        raise ValueError(t)
    t = take(1)[0]
    return payload(t)

def error_text(msg):
    if isinstance(msg, bool): return 'true' if msg else 'false'
    if isinstance(msg, dict): return msg.get('text', msg.get('translate', ''))
    if isinstance(msg, float):
        return repr(msg)
    return str(msg)

def decode_error(out):
    if not out:
        return '', []
    tree = parse_error_blob(bytes.fromhex(out[0]))
    if not isinstance(tree, dict):
        return error_text(tree), []
    key = tree.get('translate', tree.get('text', ''))
    args = tree.get('with', [])
    if not isinstance(args, list):
        args = []
    return key, [error_text(a) for a in args]

PERM = {'all': 0, 'moderators': 1, 'gamemasters': 2, 'admins': 3, 'owners': 4}
SUGGEST = {
    'minecraft:ask_server': 0, 'minecraft:available_sounds': 1,
    'minecraft:summonable_entities': 2, 'minecraft:post_effects': 3,
    'minecraft:literal': 4,
}
CONTEXT = {
    'minecraft:empty': 0, 'minecraft:generic': 1, 'minecraft:chest': 2,
    'minecraft:command_predicate': 3, 'minecraft:command_modifier': 4,
    'minecraft:command_slot_source': 5, 'minecraft:command_compute_default': 6,
    'minecraft:command_compute_position': 7, 'minecraft:command_compute_entity': 8,
    'minecraft:selector': 9, 'minecraft:villager_trade': 10, 'minecraft:fishing': 11,
    'minecraft:entity': 12, 'minecraft:equipment': 13, 'minecraft:archaeology': 14,
    'minecraft:gift': 15, 'minecraft:barter': 16, 'minecraft:vault': 17,
    'minecraft:advancement_reward': 18, 'minecraft:advancement_entity': 19,
    'minecraft:advancement_location': 20, 'minecraft:block_use': 21, 'minecraft:block': 22,
    'minecraft:shearing': 23, 'minecraft:entity_interact': 24, 'minecraft:block_interact': 25,
    'minecraft:container_process': 26, 'minecraft:enchanted_damage': 27,
    'minecraft:enchanted_item': 28, 'minecraft:enchanted_location': 29,
    'minecraft:enchanted_entity': 30, 'minecraft:block_hit': 31, 'minecraft:hit_block': 31,
}

def node_permission(n):
    p = n.get('permissions')
    if not isinstance(p, dict): return 0
    if p.get('type') == 'minecraft:always_pass': return 0
    if p.get('type') == 'minecraft:require':
        perm = p.get('permission') or {}
        if perm.get('type') == 'minecraft:command_level':
            return PERM.get(perm.get('level'), 0)
    return 0

def spec_fields(arg, parser_id):
    f = dict(has_min=0, has_max=0, min_i=0, max_i=0, min_f=0.0, max_f=0.0,
             tmin=-2147483648, tmax=2147483647, entity_flags=0, score_flags=0,
             center=1, registry='', context=0, pattern='')
    t = arg.get('type', '')
    if t in ('minecraft:double', 'minecraft:float', 'minecraft:integer', 'minecraft:long', 'minecraft:time'):
        if 'min' in arg: f['has_min'] = 1
        if 'max' in arg: f['has_max'] = 1
        if t == 'minecraft:time':
            if 'min' in arg: f['tmin'] = int(arg['min'])
            if 'max' in arg: f['tmax'] = int(arg['max'])
        elif t in ('minecraft:double', 'minecraft:float'):
            if 'min' in arg: f['min_f'] = float(arg['min'])
            if 'max' in arg: f['max_f'] = float(arg['max'])
        else:
            if 'min' in arg: f['min_i'] = int(arg['min'])
            if 'max' in arg: f['max_i'] = int(arg['max'])
    elif t == 'minecraft:entity':
        flags = 0
        if arg.get('single_result'): flags |= 1
        if arg.get('players_only'): flags |= 2
        f['entity_flags'] = flags
    elif t == 'minecraft:score_holder':
        f['score_flags'] = 1 if arg.get('multiple') else 0
    elif t in ('minecraft:vec2', 'minecraft:vec3'):
        f['center'] = 1 if arg.get('auto_center', True) else 0
    elif t in ('minecraft:resource', 'minecraft:resource_or_tag', 'minecraft:resource_selector'):
        f['registry'] = arg.get('registry', '')
    elif t in ('minecraft:context_float_provider', 'minecraft:context_int_provider',
               'minecraft:loot_modifier', 'minecraft:loot_predicate', 'minecraft:loot_table',
               'minecraft:slot_source'):
        f['context'] = CONTEXT.get(arg.get('context', ''), -1)
    return f

def calcite_child_order(path):
    if not path or not os.path.exists(path):
        return {}
    import re
    txt = open(path, encoding='utf-8').read()
    m = re.search(r'pub fn node_parents\(\) -> List<i32> \{.*?let values: List<i32> = \[(.*?)\]', txt, re.S)
    parents = [int(x) for x in re.findall(r'-?\d+', m.group(1))]
    m2 = re.search(r'pub fn node_names\(\) -> List<str> \{.*?\[(.*?)\]', txt, re.S)
    names = re.findall(r'"([^"]*)"', m2.group(1))
    paths = {}
    for i in range(len(parents)):
        p = parents[i]
        paths[i] = () if p < 0 else paths[p] + (names[i],)
    kids = {}
    for i, p in enumerate(parents):
        if p < 0:
            continue
        pp = paths[p]
        if pp and pp[0] == '':
            pp = pp[1:]
        kids.setdefault(pp, []).append(names[i])
    return kids

def dump_tree(commands_path, registries_path, out_path, order_path=None):
    regs = json.load(open(registries_path))
    parser_names = sorted(((e['protocol_id'], name) for name, e in regs['minecraft:command_argument_type']['entries'].items()))
    ids = {name: pid for pid, name in parser_names}
    tree = json.load(open(commands_path))
    child_order = calcite_child_order(order_path)
    nodes = []
    paths = {}
    def walk(name, node, parent, path):
        nid = len(nodes)
        kind = 0 if node.get('type') == 'root' else (1 if node.get('type') == 'literal' else 2)
        if name is not None:
            paths[path] = nid
        arg = node.get('argument') if kind == 2 else None
        pid = ids[arg.get('type')] if arg else -1
        f = spec_fields(arg or {}, pid)
        sug = node.get('custom_suggestion')
        provider = -1; literals = []
        if isinstance(sug, dict):
            provider = SUGGEST.get(sug.get('type'), -1)
            if provider == 4:
                literals = sug.get('values', [])
        rec = dict(id=nid, parent=parent, kind=kind, name=name or '', path=path, executable=1 if node.get('executable') else 0,
                   level=5 if (len(path) == 1 and path[0] in ('publish', 'unpublish')) else node_permission(node), redirect_path=node.get('redirect'),
                   pid=pid, provider=provider, literals=literals)
        rec.update(f)
        nodes.append(rec)
        cdict = node.get('children') or {}
        cnames = list(cdict.keys())
        ord_list = child_order.get(path if path is not None else (), [])
        if ord_list:
            pos = {nm: i for i, nm in enumerate(ord_list)}
            orig = {nm: i for i, nm in enumerate(cnames)}
            cnames.sort(key=lambda nm: (pos.get(nm, len(pos)), orig.get(nm, 0)))
        for cname in cnames:
            child = cdict[cname]
            npath = (path if path is not None else ()) + (cname,)
            walk(cname, child, nid, npath)
    walk(None, tree, -1, ())
    # resolve redirects
    for rec in nodes:
        rp = rec['redirect_path']
        rec['redirect'] = -1
        if rp is not None:
            key = tuple(rp)
            if key in paths:
                rec['redirect'] = paths[key]
            else:
                # path might be nested relative to root literal? find unique suffix
                cands = [v for k, v in paths.items() if k[-len(key):] == key and len(k) >= len(key)]
                if cands: rec['redirect'] = cands[0]
        # Vanilla's report omits redirects to the root; these are the two commands that have them.
        if rec['path'] in (('execute', 'run'), ('return', 'run')):
            rec['redirect'] = 0
    with open(out_path, 'w', encoding='utf-8') as w:
        for rec in nodes:
            cols = [rec['id'], rec['parent'], rec['kind'], esc(rec['name']), rec['executable'], rec['level'],
                    rec['redirect'], rec['pid'], rec['has_min'], rec['has_max'], rec['min_i'], rec['max_i'],
                    repr(rec['min_f']), repr(rec['max_f']), rec['tmin'], rec['tmax'], rec['entity_flags'],
                    rec['score_flags'], esc(rec['registry']), rec['context'], esc(rec['pattern']), rec['center'],
                    rec['provider'], esc(','.join(rec['literals']))]
            w.write('\t'.join(str(x) for x in cols) + '\n')
    return len(nodes)

def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--commands', default='/tmp/mc-ref-26/generated/reports/commands.json')
    ap.add_argument('--registries', default='/tmp/mc-ref-26/generated/reports/registries.json')
    ap.add_argument('--goldens', default=os.path.join(os.environ.get('BMC_GOLDENS', os.path.expanduser('~') + '/.cache/bmc-ref/goldens'), 'command_parse.jsonl'))
    ap.add_argument('--out', default=os.path.expanduser('~') + '/.cache/bmc-ref/fixtures/mccommand')
    ap.add_argument('--lookup', default=os.path.expanduser('~') + '/.cache/bmc-ws/mccommand-lookup')
    ap.add_argument('--generated', default='/tmp/mc-ref-26/generated')
    ap.add_argument('--calcite-tree', default='/tmp/calcite-ref/src/src/command/tree.calx')
    ap.add_argument('--shards', type=int, default=16)
    args = ap.parse_args()
    os.makedirs(os.path.join(args.out, 'shards'), exist_ok=True)
    n = dump_tree(args.commands, args.registries, os.path.join(args.out, 'tree.tsv'), args.calcite_tree)
    sys.stderr.write(f'tree nodes={n}\n')
    # Copy lookup tables and build tag table from the generated data report.
    for fn in ('resources.tsv', 'blockprops.tsv'):
        srcp = os.path.join(args.lookup, fn)
        if os.path.exists(srcp):
            with open(srcp, encoding='utf-8') as rf, open(os.path.join(args.out, fn), 'w', encoding='utf-8') as wf:
                wf.write(rf.read())
    tagroot = os.path.join(args.generated, 'data', 'minecraft', 'tags')
    with open(os.path.join(args.out, 'tags.tsv'), 'w', encoding='utf-8') as wf:
        if os.path.isdir(tagroot):
            for base, dirs, files in os.walk(tagroot):
                dirs.sort()
                for fn in sorted(files):
                    if not fn.endswith('.json'):
                        continue
                    rel = os.path.relpath(os.path.join(base, fn), tagroot).replace(os.sep, '/')[:-5]
                    parts = rel.split('/')
                    if parts[0] == 'worldgen':
                        reg = 'minecraft:worldgen/' + parts[1]
                    else:
                        reg = 'minecraft:' + parts[0]
                    wf.write(f'{reg}\ttag\tminecraft:{rel}\n')
    total = 0
    with open(args.goldens, encoding='utf-8') as f, contextlib.ExitStack() as stack:
        ws = [stack.enter_context(open(os.path.join(args.out, 'shards', f'shard_{i}.tsv'), 'w', encoding='utf-8')) for i in range(args.shards)]
        for i, line in enumerate(f):
            g = json.loads(line)
            if not g.get('verified', True):
                continue
            cid = g['id']
            cat = cid.split('-')[0]
            inp = g['input']
            text = inp['input']; level = inp['level']
            out = g['output']
            success = 1 if out.get('error') is None else 0
            cursor = out.get('cursor', 0)
            er = out.get('error')
            ecursor = -1 if er is None else er.get('cursor', -1)
            key, pargs = decode_error(g.get('out') or [])
            contexts = []
            for c in out.get('contexts', []):
                parts = [('1' if c.get('command') else '0'),
                         '~'.join(f"{nm},{st},{en}" for nm, st, en in c.get('nodes', [])),
                         '~'.join(f"{nm},{st},{en}" for nm, st, en in c.get('arguments', []))]
                contexts.append('|'.join(parts))
            cols = [esc(cat), esc(cid), str(level), esc(text), str(cursor), str(ecursor), str(success),
                    esc(key), str(len(pargs))] + [esc(x) for x in pargs[:4]] + [''] * max(0, 4 - len(pargs)) + [';'.join(contexts)]
            ws[i % args.shards].write('\t'.join(cols) + '\n')
            total += 1
    sys.stderr.write(f'cases={total} shards={args.shards}\n')

if __name__ == '__main__':
    main()
