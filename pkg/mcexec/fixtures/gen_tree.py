#!/usr/bin/env python3
"""Writes tree_data.blood: vanilla's command tree in a short form.

Usage: gen_tree.py TREE.tsv OUT.blood
TREE.tsv is mccommand's fixture, made by its gen_conformance.py from vanilla's own report (commands.json).
"""
import sys
FIELDS = "kind has_min has_max min_i max_i min_f max_f tmin tmax entity score registry context pattern center suggestion literals".split()
USUAL = [None, '0', '0', '0', '0', '0.0', '0.0', '-2147483648', '2147483647', '0', '0', '', '0', '', '1', '-1', '']
rows = [l.rstrip('\n').split('\t') for l in open(sys.argv[1])]
specs, lines, depth, number, at = [], [], {0: 0}, {0: 0}, 1
for r in rows[1:]:
    i, parent = int(r[0]), int(r[1])
    depth[i] = depth[parent] + 1
    number[i] = at; at += 1
for r in rows[1:]:
    line = str(depth[int(r[0])]) + ' '
    if r[2] == '2':
        spec = ' '.join([r[7]] + ['%s=%s' % (FIELDS[k], r[7 + k]) for k in range(1, 17) if r[7 + k] != USUAL[k]])
        if spec not in specs: specs.append(spec)
        line += '%d:' % specs.index(spec)
    line += r[3]
    if r[4] == '1': line += ' *'
    if r[5] != '0': line += ' !' + r[5]
    if int(r[6]) >= 0: line += ' >' + str(number[int(r[6])])
    lines.append(line)
assert not any(' ' in r[3] or '"' in r[3] or '$' in r[3] for r in rows)
def text(ls): return '\n'.join('    ' + l.replace('\\', '\\\\').replace('$', '$$') for l in ls)
open(sys.argv[2], 'w').write('''// Written by fixtures/gen_tree.py from vanilla's report of its commands: do not edit.
namespace mcexec

/// The argument types: parser id, then the settings that are not the usual ones.
priv const TREE_ARGUMENTS: str = """
%s
    """

/// The nodes in depth-first order: depth, argument type and colon, name, `*` if it can end a
/// command, `!` and the permission level if it needs one, `>` and the node it redirects to.
priv const TREE_NODES: str = """
%s
    """
''' % (text(specs), text(lines)))
