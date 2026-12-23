#!/usr/bin/env python3
"""Writes looks_data.blood from the vanilla reports: looks_data.py [DATA FOLDER] > ../looks_data.blood"""
import glob, json, os, sys
root = sys.argv[1] if len(sys.argv) > 1 else '/tmp/mc-ref-26/generated/data/minecraft'
print('// Generated from vanilla 26.4.1\'s data pack by fixtures/looks_data.py. Do not edit by hand.\nnamespace mcspawn\n')
print('/// The `spawn_conditions` of vanilla\'s variants, for data sets without the files themselves: registry, variant, conditions.')
rows = []
for kind in ['cow', 'pig', 'chicken', 'cat', 'wolf', 'frog', 'zombie_nautilus']:
    files = sorted(glob.glob(f'{root}/{kind}_variant/*.json'))
    assert files, kind
    for f in files:
        conditions = json.dumps({'spawn_conditions': json.load(open(f))['spawn_conditions']}, separators=(',', ':'))
        rows.append(f'    ("{kind}", "{os.path.basename(f)[:-5]}", {json.dumps(conditions)}),')
print(f'const LOOKS: [(str, str, str); {len(rows)}] = [')
print('\n'.join(rows))
print(']')
