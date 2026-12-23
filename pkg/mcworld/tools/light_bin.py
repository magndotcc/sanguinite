#!/usr/bin/env python3
"""Makes the compact file golden_light_tests.blood reads from the recorded light.jsonl.

  light_bin.py [GOLDENS_DIR] [OUT]

All numbers are big-endian. For each case: id (u32 length, UTF-8), min_y, sections and sky as
i32, the number of operations as u32, the operations, then vanilla's answer (u32 length, bytes).
An operation is its name (as the id), its number of arguments as u32, and each argument: 'I' and
an i64, 'L' and a text (a seed), or 'A', a u32 count and that many i64.
"""
import json, os, struct, sys

ref = os.path.expanduser('~/.cache/bmc-ref')
src = sys.argv[1] if len(sys.argv) > 1 else ref + '/goldens'
out = sys.argv[2] if len(sys.argv) > 2 else ref + '/fixtures/mcworld/light_cases.bin'

def text(s):
    b = s.encode()
    return struct.pack('>I', len(b)) + b

os.makedirs(os.path.dirname(out), exist_ok=True)
with open(out + '.tmp', 'wb') as f:
    for line in open(src + '/light.jsonl'):
        case = json.loads(line)
        given = case['input']
        f.write(text(case['id']) + struct.pack('>iiiI', given['min_y'], given['sections'], given['sky'], len(given['ops'])))
        for op in given['ops']:
            f.write(text(op[0]) + struct.pack('>I', len(op) - 1))
            for a in op[1:]:
                if isinstance(a, str):
                    f.write(b'L' + text(a))
                elif isinstance(a, list):
                    f.write(b'A' + struct.pack('>I', len(a)) + struct.pack('>%dq' % len(a), *a))
                else:
                    f.write(b'I' + struct.pack('>q', a))
        blob, = case['out']
        f.write(struct.pack('>I', len(blob) // 2) + bytes.fromhex(blob))
os.replace(out + '.tmp', out)
