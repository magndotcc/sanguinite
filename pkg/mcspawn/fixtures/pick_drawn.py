# Takes the saved mobs out of the drawn recordings: `TYPE SNBT` a line, 3000 of them, kinds evenly.
import glob,os,random,collections
F=os.path.expanduser('~/.cache/bmc-ref/fixtures/mcentity-drawn/traces/')
S=os.path.expanduser('~/.t3/projects/bmc/pkg/mcentity/fixtures/scenarios/')
kinds=collections.defaultdict(set)
for f in sorted(glob.glob(F+'*.trace')):
    n=os.path.basename(f)[:-6]
    if n in('look','wildlook') or not os.path.exists(S+n+'.txt'): continue
    who={};c=None
    for l in open(S+n+'.txt'):
        w=l.split()
        if not w: continue
        if w[0]=='case': c=w[1];who[c]=[]
        elif w[0]=='player': who[c].append('player')
        elif w[0]=='spawn': who[c].append(w[1])
    c=None
    for l in open(f):
        if l.startswith('case '): c=l.split()[1]
        elif l.startswith('N '):
            _,k,s=l.rstrip('\n').split(' ',2); kinds[who[c][int(k)-1]].add(s)
r=random.Random(1);out=[]
q={k:r.sample(sorted(v),len(v)) for k,v in kinds.items()}
while len(out)<3000 and any(q.values()):
    for k in sorted(q):
        if q[k] and len(out)<3000: out.append(k+' '+q[k].pop())
print({k:len(v) for k,v in kinds.items()});open(os.path.expanduser('~/.cache/bmc-ref/fixtures/mcspawn/drawn_in.txt'),'w').write('\n'.join(out)+'\n');print(len(out))
