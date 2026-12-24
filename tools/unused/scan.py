# scan.py ROOT: functions whose name occurs in no non-test source line but their own definition; those a test calls are marked T.
import re,sys,os,collections
root=sys.argv[1];src=collections.Counter();tst=collections.Counter();defs=[]
w=re.compile(r'[A-Za-z_]\w*');d=re.compile(r'^\s*(?:@\w+(?:\([^)]*\))?\s+)*(?:pub |priv )?fn (?:\w+(?:\[[^\]]*\])?\.)?(\w+)')
for dp,dn,fn in os.walk(root):
    dn[:]=[x for x in dn if x not in('.blood','tools','fixtures','logs','testdata')]
    for f in fn:
        if not f.endswith('.blood'):continue
        p=os.path.join(dp,f);t=f.endswith(('_tests.blood','_test.blood')) or 'bench' in f
        for i,l in enumerate(open(p,errors='replace'),1):
            l=l.split('//')[0]
            m=d.match(l)
            (tst if t else src).update(w.findall(l))
            if m and not t: defs.append((m.group(1),os.path.relpath(p,root),i))
n=collections.Counter(x[0] for x in defs)
for a,p,i in sorted(defs,key=lambda x:x[1:]):
    if src[a]==n[a]: print(f"{'T' if tst[a] else '-'} {p}:{i} {a}")
