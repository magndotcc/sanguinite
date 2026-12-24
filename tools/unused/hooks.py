# hooks.py ROOT: trait methods with a default body that no `impl` outside tests fills in, and whether anything calls them.
import re,sys,os,collections
root=sys.argv[1]; files=[]
for d,dn,fs in os.walk(root):
    dn[:]=[x for x in dn if x not in('.blood','tools','fixtures','logs','testdata')]
    for f in fs:
        if f.endswith('.blood') and not f.endswith('_tests.blood') and 'bench' not in f: files.append(os.path.join(d,f))
def clean(l): return re.sub(r'"(?:\\.|[^"\\])*"','""',l).split('//')[0]
def blocks(t):
    i=0
    while i<len(t):
        m=re.match(r'\s*(?:pub |priv )?(trait|impl)\b(.*)\{\s*$',t[i])
        one=re.match(r'\s*impl\b.*\{.*\}\s*$',t[i])
        if m and not one:
            depth=1;j=i+1
            while j<len(t) and depth>0: depth+=t[j].count('{')-t[j].count('}'); j+=1
            yield m.group(1),m.group(2).strip(),i,j; i=j
        else: i+=1
traits={}; impl=collections.defaultdict(set); by=collections.defaultdict(lambda: collections.defaultdict(set)); text=[]
for f in files:
    t=[clean(l) for l in open(f,errors='replace').read().split('\n')]; pkg=os.path.relpath(f,root).split('/')[0]; text+=t
    for k,h,a,b in blocks(t):
        if k=='trait':
            n=re.match(r'(\w+)',h).group(1); depth=0; ms={}
            for x in range(a+1,b-1):
                m=re.match(r'\s*fn (\w+)',t[x])
                if m and depth==0:
                    sig=re.sub(r'needs \{[^}]*\}|fails \{[^}]*\}|from \{[^}]*\}','',t[x]); ms[m.group(1)]=('{' in sig, os.path.relpath(f,root)+':'+str(x+1), t[x].strip())
                depth+=t[x].count('{')-t[x].count('}')
            traits[(pkg,n)]=ms
        else:
            m=re.match(r'(?:<.*?> *)?(?:(\w+)\.)?(\w+)(?:<.*>)? for ([\w.]+)',h)
            if m:
                for x in range(a+1,b):
                    q=re.match(r'\s*fn (\w+)',t[x])
                    if q: impl[(m.group(1) or pkg,m.group(2))].add(q.group(1)); by[(m.group(1) or pkg,m.group(2))][pkg+':'+m.group(3)].add(q.group(1))
src='\n'.join(text)
for (p,n),ms in sorted(traits.items()):
    if not impl.get((p,n)): print(f'NOIMPL {p}.{n} ({len(ms)} methods)'); continue
    for m,(d,at,line) in ms.items():
        if d and m not in impl[(p,n)]:
            c=len(re.findall(r'(?:\.)'+m+r'\(',src)); print(f"{'called' if c else 'unused'} {c:3} {p}.{n}.{m}  {at}  {line[:150]}")

if len(sys.argv)>2:
    print('--- filled in by one, empty in another')
    for k,ms in sorted(traits.items()):
        for ty,have in sorted(by.get(k,{}).items()):
            miss=[m for m,(d,at,l) in ms.items() if d and m not in have and m in impl[k]]
            if miss: print(f"{k[0]}.{k[1]} for {ty}: {' '.join(miss)}")
