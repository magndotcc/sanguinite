import re, json, sys
src=open('/tmp/calcite-ref/src/src/world/entity_data.calx').read()
# tail from define_entity
i=src.index('fn define_entity(')
body=src[i:]
# get functions blocks (very simple brace matching)
funcs={}
pos=0
pat=re.compile(r'(?:pub\s+)?fn\s+(\w+)\s*\(([^)]*)\)(?:\s*->\s*EntityData)?\s*\{')
while True:
    m=pat.search(body,pos)
    if not m: break
    name=m.group(1); params=[p.strip().split(':')[0].strip() for p in m.group(2).split(',') if p.strip()]
    j=m.end(); depth=1
    while depth>0:
        if body[j]=='{': depth+=1
        elif body[j]=='}': depth-=1
        j+=1
    funcs[name]=(params, body[m.end():j-1])
    pos=j

# parse value expr to symbolic string; we resolve Blood literals ourselves
def parse_val(expr):
    expr=expr.strip()
    return expr

# Evaluate function with args -> list of (id_override or None, serializer name, value blood expr)
SER_MAP={
 'BYTE':'0','INT':'1','LONG':'2','FLOAT':'3','STRING':'4','COMPONENT':'5','OPTIONAL_COMPONENT':'6','ITEM_STACK':'7',
 'BOOLEAN':'8','ROTATIONS':'9','BLOCK_POS':'10','OPTIONAL_BLOCK_POS':'11','DIRECTION':'12','OPTIONAL_LIVING_ENTITY_REFERENCE':'13',
 'BLOCK_STATE':'14','OPTIONAL_BLOCK_STATE':'15','PARTICLE':'16','PARTICLES':'17','VILLAGER_DATA':'18','OPTIONAL_UNSIGNED_INT':'19',
 'POSE':'20','CAT_VARIANT':'21','CAT_SOUND_VARIANT':'22','COW_VARIANT':'23','COW_SOUND_VARIANT':'24','WOLF_VARIANT':'25',
 'WOLF_SOUND_VARIANT':'26','FROG_VARIANT':'27','PIG_VARIANT':'28','PIG_SOUND_VARIANT':'29','CHICKEN_VARIANT':'30',
 'CHICKEN_SOUND_VARIANT':'31','ZOMBIE_NAUTILUS_VARIANT':'32','PAINTING_VARIANT':'34','SNIFFER_STATE':'35','ARMADILLO_STATE':'36',
 'COPPER_GOLEM_STATE':'37','WEATHERING_COPPER_STATE':'38','VECTOR3':'39','QUATERNION':'40','RESOLVABLE_PROFILE':'41',
 'HUMANOID_ARM':'42','DYE_COLOR':'43'
}
# defaults for functions with variant args
arg_defaults={
 'cow_data':[1,0], 'pig_data':[1,1], 'chicken_data':[1,0], 'cat_data':[1,0], 'wolf_data':[3,2],
 'frog_data':[1], 'zombie_nautilus_data':[0], 'cloud_data':[0], 'block_display_data':[0], 'tnt_data':[0], 'minecart_data':[6],
}
# evaluate into list of dicts: kind define/redefine/set, id optional, ser name, value text
# We map calcite Value.* to our Value variant textual constructors
def conv_value(v, args):
    v=v.strip()
    # resolve arg references
    if v in args:
        return f'Value.Number({args[v]})'
    if v.startswith('Value.'):
        # particles list etc
        return v
    if v.startswith('Tag.Str') or v.startswith('Tag.'):
        return v
    if v.startswith('['):
        return f'Value.Stack({v})'
    return v

def eval_func(name, args, depth=0):
    if name=='EntityData': return []
    if name not in funcs:
        raise Exception('no func '+name)
    params, b = funcs[name]
    env={}
    for p,a in zip(params, args):
        env[p]=a
    # defaults wrong number
    out=[]
    # strip comments
    b='\n'.join(line.split('//')[0] for line in b.split('\n'))
    # tokenize statements crudely; handle for loops
    i=0
    # remove "var d = EntityData()" and "var d = fn(args)"
    m=re.search(r'var\s+d\s*=\s*(\w+)\(([^)]*)\)', b)
    if m:
        fn=m.group(1)
        cargs=[eval_arg(x.strip(),env) for x in m.group(2).split(',') if x.strip()]
        if fn=='EntityData':
            pass
        else:
            out += eval_func(fn,cargs,depth+1)
    # find for loops
    for fm in re.finditer(r'for\s+_\s+in\s+0\.\.(\d+)\s*\{(.*?)\}', b, re.S):
        cnt=int(fm.group(1)); inner=fm.group(2)
        for _ in range(cnt):
            out += parse_stmts(inner,env,depth)
    # remove for loop contents so not double parsed
    b2=re.sub(r'for\s+_\s+in\s+0\.\.(\d+)\s*\{(.*?)\}', '', b, flags=re.S)
    out += parse_stmts(b2,env,depth)
    # sort operations? preserve order is okay except base fn ops must come before but loop removal may reorder; functions only loop at end typically. Let's sort by index instead.
    return out

def eval_arg(s, env):
    s=s.strip()
    if s in env: return env[s]
    try: return int(s)
    except: return s

def parse_stmts(b, env, depth):
    out=[]
    # define calls with possible multi-line value? Values are single-line except Text(...) with string, okay until ')'
    for m in re.finditer(r'd\.(define|redefine|set)\(([^;]*?)\)\s*(?:$|\n)', b, re.S):
        kind=m.group(1); inner=m.group(2).strip()
        # split top-level comma (not inside parens/brackets)
        parts=[]; cur=''; dep=0; instr=False; esc=False
        for ch in inner:
            if instr:
                cur+=ch
                if esc: esc=False
                elif ch=='\\': esc=True
                elif ch=='"': instr=False
            else:
                if ch=='"': instr=True; cur+=ch
                elif ch in '([{': dep+=1; cur+=ch
                elif ch in ')]}': dep-=1; cur+=ch
                elif ch==',' and dep==0:
                    parts.append(cur.strip()); cur=''
                else: cur+=ch
        if cur.strip(): parts.append(cur.strip())
        if kind in ('define','redefine'):
            ser=parts[0]
            val=parts[1]
            if kind=='redefine':
                # parts[0] is const id name e.g AIR_SUPPLY
                idname=ser
                ser='INT'
                out.append({'kind':'redefine','id':idname,'ser':int(SER_MAP.get(ser,ser)),'ser_name':ser,'val':resolve_val(val, env)})
            else:
                out.append({'kind':'define','ser':SER_MAP.get(ser,ser),'ser_name':ser,'val':resolve_val(val, env)})
        else:
            out.append({'kind':'set','id':parts[0],'val':resolve_val(parts[1], env)})
    return out

def resolve_val(val, env):
    # replace top-level bare arg names inside Value.Number(variant) etc
    v=val.strip()
    def repl(m):
        name=m.group(1)
        if name in env and isinstance(env[name], int):
            return str(env[name])
        return name
    # replace identifiers that are env ints, not inside strings/Value.
    # simple: word boundary token not preceded by '.' and not in quotes
    out=''; i=0; instr=False; esc=False
    while i<len(v):
        c=v[i]
        if instr:
            out+=c
            if esc: esc=False
            elif c=='\\': esc=True
            elif c=='"': instr=False
            i+=1; continue
        if c=='"': instr=True; out+=c; i+=1; continue
        if c.isalpha() or c=='_':
            j=i
            while j<len(v) and (v[j].isalnum() or v[j]=='_'): j+=1
            word=v[i:j]
            if word in env and isinstance(env[word], int):
                out+=str(env[word])
            else:
                out+=word
            i=j
        else:
            out+=c; i+=1
    # convert literals to Blood syntax
    v=out
    # Value.Number(-1) etc: suffix ints? Blood infers from constructor? Value.Number expects i32; literal -1 inferred. fine
    # float suffix
    v=re.sub(r'(\d+\.\d+)f32', r'\1f32', v)
    # Value.Float(1.0f32) okay; Value.Byte(0i8) Blood supports 0i8? Skill says suffix form? Existing code uses 0i8? check. Blood examples maybe `0i8` works? mcphys uses f32. Let's keep and adjust if needed.
    # Tag.Str(String("")) in text_display -> our Value.Component("")
    v=v.replace('Value.Component(Tag.Str(String("")))', 'Value.Component("")')
    v=v.replace('Value.Name(Tag.Compound(...))', 'Value.Empty')
    return v

# fix parsing order for functions with loop removal reordering: let's redo eval_func more simply by splitting statements in order including loops
def eval_func2(name, args, depth=0):
    if name=='EntityData': return []
    if name not in funcs: raise Exception('no func '+name)
    params,b=funcs[name]
    env={p:a for p,a in zip(params,args)}
    b='\n'.join(line.split('//')[0] for line in b.split('\n'))
    out=[]
    # find base var init line and remove
    m=re.search(r'var\s+d\s*=\s*(\w+)\(([^)]*)\)', b)
    if m:
        fn=m.group(1)
        cargs=[eval_arg(x.strip(),env) for x in m.group(2).split(',') if x.strip()]
        if fn!='EntityData': out+=eval_func2(fn,cargs,depth+1)
        b=b[:m.start()]+b[m.end():]
    for cm in re.finditer(r'(\w+)\(mut\s+d\)', b):
        fn=cm.group(1)
        if fn in funcs:
            out+=eval_func2(fn,[],depth+1)
    b=re.sub(r'(\w+)\(mut\s+d\)', '', b)
    rm=re.search(r'return\s+(\w+)\(([^)]*)\)', b)
    if rm and rm.group(1)!='d':
        fn=rm.group(1)
        if fn!='EntityData':
            cargs=[eval_arg(x.strip(),env) for x in rm.group(2).split(',') if x.strip()]
            out+=eval_func2(fn,cargs,depth+1)
    # process remaining in order: match either for loop or define stmt
    pat2=re.compile(r'for\s+_\s+in\s+0\.\.(\d+)\s*\{(.*?)\}|d\.(define|redefine|set)\(([^;]*?)\)\s*(?=\n|$)', re.S)
    for mm in pat2.finditer(b):
        if mm.group(1):
            cnt=int(mm.group(1))
            for _ in range(cnt):
                out+=parse_stmts(mm.group(2),env,depth)
        else:
            seg='d.'+mm.group(3)+'('+mm.group(4)+')\n'
            out+=parse_stmts(seg,env,depth)
    return out

# entity class names map from entity_classes
cls_src=open('/tmp/calcite-ref/src/src/world/entity_classes.calx').read()
classes=re.findall(r'\("([^"]+)",\s*"([^"]+)"\)', cls_src)
assert len(classes)==163, len(classes)

# mob species function mapping: use data_of mapping from mob.calx manually by parsing conditions in data_of
mob_src=open('/tmp/calcite-ref/src/src/world/mob.calx').read()
# map entity name -> data function
name_to_fn={}
# non-mobs
special={
 'armor_stand':'armor_stand_data','arrow':'arrow_data','spectral_arrow':'spectral_data','trident':'trident_data',
 'area_effect_cloud':'cloud_data','end_crystal':'crystal_data','tnt':'tnt_data','falling_block':'falling_block_data',
 'fishing_bobber':'hook_data','item_frame':'frame_data','glow_item_frame':'frame_data','painting':'painting_data',
 'cushion':'cushion_data','leash_knot':'knot_data','ominous_item_spawner':'omen_data','marker':'marker_data',
 'interaction':'interaction_data','block_display':'block_display_data','item_display':'item_display_data',
 'text_display':'text_display_data','player':'player_data','mannequin':'mannequin_data',
}
# boats/rafts/chest boats
for n,_ in classes:
    short=n.split(':')[1]
    if short.endswith('_boat') or short.endswith('_raft') or short.endswith('_chest_boat') or short.endswith('_chest_raft'):
        special[short]='boat_data'
# minecarts
for n,_ in classes:
    if 'minecart' in n:
        special[n.split(':')[1]]='minecart_data'
# projectiles/simple entities from vanilla: item, experience_orb, throwable items
special['item']='item_data'
special['experience_orb']='orb_data'
special['firework_rocket']='firework_data'
special['wither_skull']='wither_skull'
special['fireball']='fireball'
special['small_fireball']='small_fireball'
special['falling_block']='falling_block'
special['command_block_minecart']='command_block_minecart'
special['furnace_minecart']='furnace_minecart'
special['mooshroom']='mooshroom_data'
for n in ['egg','ender_pearl','experience_bottle','eye_of_ender','ice_ball','lingering_potion','splash_potion','snowball']:
    special.setdefault(n,'thrown_data')
# fallback non-mob entity types all use floating_data (entity only)
# mob species mapping: parse data_of block
dataof=mob_src[mob_src.index('fn data_of('):]
# parse if species == X / cube_kind / llama_kind / camel_kind lines and return fn
# do sequential scan: find conditions, capture return fn
lines=dataof.split('\n')
cur_cond=[]
species_to_fn={}
# simpler manually from text: each block "if <cond> {\n ... return <fn>\n ... }"
# find regex `if ([^{]+)\{([^{}]*?)return (\w+)\(` maybe nested comments removed
# do brace parser
def strip_comments(s):
    return '\n'.join(l.split('//')[0] for l in s.split('\n'))
do=strip_comments(dataof)
i=0
while True:
    m=re.search(r'if\s+([^{]+?)\{', do[i:])
    if not m: break
    start=i+m.start(); cond=m.group(1).strip(); brace=i+m.end()-1
    depth=1; j=brace+1
    while depth>0:
        if do[j]=='{': depth+=1
        elif do[j]=='}': depth-=1
        j+=1
    body=do[brace+1:j-1]
    rm=re.search(r'return\s+(\w+)\(', body)
    if rm:
        fn=rm.group(1)
        # map conditions: species == NAME or NAME, cube_kind, llama_kind, camel_kind
        names=re.findall(r'\b([A-Z][A-Z0-9_]+)\b', cond)
        for nm in names:
            if nm not in ('TRUE','FALSE'):
                species_to_fn.setdefault(nm, fn)
        if 'cube_kind' in cond: species_to_fn['__CUBE__']=fn
        if 'llama_kind' in cond: species_to_fn['__LLAMA__']=fn
        if 'camel_kind' in cond: species_to_fn['__CAMEL__']=fn
    i=j
print('species map count', len(species_to_fn), file=sys.stderr)
# map mob entity names to Calcite constants uppercase: allay->ALLAY etc. Special aliases
mob_names={}
for n,c in classes:
    if c.startswith('net.minecraft.world.entity.') and not c.startswith('net.minecraft.world.entity.decoration') and not c.startswith('net.minecraft.world.entity.vehicle') and not c.startswith('net.minecraft.world.entity.projectile') and not c.startswith('net.minecraft.world.entity.item.'):
        mob_names[n]=n
# override all living types from LIVING_TYPES maybe but mapping via uppercase should work
# special mobs whose Calcite constants differ:
alias={'mooshroom':'MOOSHROOM','wither':'WITHER_BOSS','skeleton_horse':'SKELETON_HORSE','zombie_horse':'ZOMBIE_HORSE','snow_golem':'SNOW_GOLEM','giant':'GIANT','mannequin':'MANNEQUIN','magma_cube':'MAGMA_CUBE','slime':'SLIME','sulfur_cube':'SULFUR_CUBE','zombified_piglin':'ZOMBIFIED_PIGLIN','zombie_villager':'ZOMBIE_VILLAGER','wandering_trader':'WANDERING_TRADER','trader_llama':'TRADER_LLAMA'}
# add cube kinds etc: magma_cube & slime
for n in mob_names:
    short=n.split(':')[1]
    if n in special: continue
    sos=short.upper()
    if short=='wither': sos='WITHER_BOSS'
    if short=='mooshroom': sos='MOOSHROOM'
    if short=='magma_cube': sos='MAGMA_CUBE'
    if short in ['trader_llama']: sos='TRADER_LLAMA'
    if sos in species_to_fn:
        name_to_fn[n]=species_to_fn[sos]; continue
    if short in ('slime','magma_cube') and '__CUBE__' in species_to_fn:
        name_to_fn[n]=species_to_fn['__CUBE__']; continue
    if short in ('llama','trader_llama') and '__LLAMA__' in species_to_fn:
        name_to_fn[n]=species_to_fn['__LLAMA__']; continue
    if short in ('camel','camel_husk') and '__CAMEL__' in species_to_fn:
        name_to_fn[n]=species_to_fn['__CAMEL__']; continue
    # if living type? error later
# special item/orb data definitions
item_data=[{'kind':'define','ser':'7','ser_name':'ITEM_STACK','val':'Value.Stack([0u8])'}]
orb_data=[{'kind':'define','ser':'1','ser_name':'INT','val':'Value.Number(0)'}]
# throwable item stack: entity + ITEM_STACK id 8 with default stack (empty or default item; vanilla default item stack nonempty for egg etc!) Calcite omitted; approximate default empty/named item unknown. We'll use empty stack for now.
thrown_data=None

def get_defs(n):
    short=n.split(':')[1]
    if short=='item': return eval_func2('define_entity',[])+item_data
    if short=='experience_orb': return eval_func2('define_entity',[])+orb_data
    if short in special:
        fn=special[short]
        if fn=='command_block_minecart':
            return eval_func2('minecart_data',[6])+[
              {'kind':'define','ser':'4','ser_name':'STRING','val':'Value.Text("")'},
              {'kind':'define','ser':'5','ser_name':'COMPONENT','val':'Value.Component("")'},
            ]
        if fn=='furnace_minecart':
            return eval_func2('minecart_data',[6])+[{'kind':'define','ser':'8','ser_name':'BOOLEAN','val':'Value.Bool(false)'}]
        if short in ('fireball','small_fireball'):
            return eval_func2('define_entity',[])+[{'kind':'define','ser':'7','ser_name':'ITEM_STACK','val':'Value.Stack([0u8])'}]
        if fn=='wither_skull':
            return eval_func2('define_entity',[])+[{'kind':'define','ser':'8','ser_name':'BOOLEAN','val':'Value.Bool(false)'}]
        if fn=='falling_block':
            return eval_func2('define_entity',[])+[{'kind':'define','ser':'10','ser_name':'BLOCK_POS','val':'Value.Place(0, 0, 0)'}]
        if fn=='firework_data':
            return eval_func2('define_entity',[])+[{'kind':'define','ser':'7','ser_name':'ITEM_STACK','val':'Value.Stack([0u8])'},{'kind':'define','ser':'19','ser_name':'OPTIONAL_UNSIGNED_INT','val':'Value.Empty'},{'kind':'define','ser':'8','ser_name':'BOOLEAN','val':'Value.Bool(false)'}]
        if fn=='thrown_data':
            return eval_func2('define_entity',[])+[{'kind':'define','ser':'7','ser_name':'ITEM_STACK','val':'Value.Stack([0u8])'}]
        if fn=='minecart_data':
            offset=6
            if short=='chest_minecart': offset=8
            if short=='hopper_minecart': offset=1
            # actual offsets differ: furnace/chest/hopper? Calcite calls with kind offset; use 6 default; check later
            return eval_func2(fn,[offset])
        if fn in arg_defaults: return eval_func2(fn,arg_defaults[fn])
        return eval_func2(fn,[])
    if n in name_to_fn:
        fn=name_to_fn[n]
        # special consts: mannequin needs args -> use description empty component, empty profile stack
        if fn=='mannequin_data':
            return eval_func2('define_living',[])+[
              {'kind':'define','ser':'42','ser_name':'HUMANOID_ARM','val':'Value.Number(1)'},
              {'kind':'define','ser':'0','ser_name':'BYTE','val':'Value.Byte(0i8)'},
              {'kind':'define','ser':'41','ser_name':'RESOLVABLE_PROFILE','val':'Value.Profile([0u8])'},
              {'kind':'define','ser':'8','ser_name':'BOOLEAN','val':'Value.Bool(false)'},
              {'kind':'define','ser':'6','ser_name':'OPTIONAL_COMPONENT','val':'Value.Name("")'},
              {'kind':'set','id':'MODE_CUSTOMISATION','val':'Value.Byte(127i8)'},
            ]
        if fn=='dragon_data': pass
        if fn in arg_defaults: return eval_func2(fn,arg_defaults[fn])
        return eval_func2(fn,[])
    # living mob fallback error
    return eval_func2('floating_data',[])

all_defs=[]
for n,c in classes:
    defs=get_defs(n)
    # apply redefine/set by id resolution constants
    idmap={'MODE_CUSTOMISATION':16,'AIR_SUPPLY':1}
    items=[]
    for op in defs:
        if op['kind']=='define':
            items.append({'ser':int(op['ser']),'val':op['val']})
        elif op['kind']=='redefine':
            idx=idmap.get(op['id'])
            if idx is None:
                # find const value from calcite
                con=re.search(rf'pub const {op["id"]}: usize = (\d+)', open('/tmp/calcite-ref/src/src/world/entity_data.calx').read())
                idx=int(con.group(1))
            items[idx]={'ser':op['ser'],'val':op['val']}
        elif op['kind']=='set':
            idx=idmap.get(op['id'])
            if idx is None:
                con=re.search(rf'pub const {op["id"]}: usize = (\d+)', open('/tmp/calcite-ref/src/src/world/entity_data.calx').read())
                idx=int(con.group(1))
            # only set value, keep existing serializer
            items[idx]['val']=op['val']
    all_defs.append((n,items))
    if len(items)>60: print('WARN many',n,len(items),file=sys.stderr)

# print summary max fields, errors
maxf=max(len(x[1]) for x in all_defs)
print('max fields',maxf,file=sys.stderr)
for n,items in all_defs:
    if not items: print('EMPTY',n,file=sys.stderr)
json.dump(all_defs,open('/tmp/entity_data_defs.json','w'),indent=1)
# show one
for n,items in all_defs[:5]+[x for x in all_defs if x[0].endswith(':cow') or x[0].endswith(':player') or x[0].endswith(':item') or x[0].endswith(':tnt')]:
    print(n, items)
