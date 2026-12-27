"""Fail the build on inaccessible local components or drift from the imported recovery table."""
if not __debug__:
    raise RuntimeError('Nuclear recipe checks require Python validation assertions; disable optimization')

import collections, json
from pathlib import Path

root=Path(__file__).resolve().parents[1]
ns='fission_reactors:'
folder=root/'build/generated/nuclear'
recipes=folder/'data'/ns[:-1]/'recipes'
raw=json.loads((root/'tools/neohaul.json').read_text())
catalog=json.loads((folder/'nuclear_catalog.json').read_text())
files={p.relative_to(recipes).with_suffix('').as_posix():json.loads(p.read_text()) for p in recipes.rglob('*.json')}
assert set(catalog['fuels'])==set(raw['recovery']) and len(catalog['fuels'])==135

def quantities(results):
    return collections.Counter((o['item'].removeprefix(ns),o.get('count',1),round(o.get('chance',1)*100)) for o in results)

# Nuclear quantities are counted per item roll, not per output slot. Repeated outcomes matter.
for key,f in catalog['fuels'].items():
    salt=f['family']=='msr'
    base=key.removesuffix('_fluoride_flibe')
    batch=key+'_recovery_batch'
    press=files['compacting/'+batch]
    wheel=files['crushing/'+batch]
    assert wheel['ingredients']==[{'item':ns+batch}] and len(wheel['results'])==6
    assert press['results'][0]=={'item':ns+batch}
    if salt:
        assert files['compacting/'+base+'_carrier']['ingredients']==[{'fluid':ns+f['spent'],'amount':144}]
        assert files['compacting/'+base+'_carrier']['results'][1]=={'fluid':ns+'flibe','amount':144}
        assert files['compacting/'+base+'_fluorine']['results'][1]=={'fluid':ns+'fluorine','amount':1000}
        assert press['ingredients']==[{'fluid':ns+'depleted_'+base,'amount':144}]
        for output,_,_ in raw['recovery'][key]:
            assert files['compacting/'+output+'_portion']['ingredients']==[{'item':ns+output+'_portion'}]*9
    else:
        assert press['ingredients']==[{'item':ns+f['spent']}]*9
    expected=collections.Counter((n+('_portion' if salt else ''),qty,chance) for n,qty,chance in raw['recovery'][key])
    assert quantities(wheel['results']+press['results'][1:])==expected,key

# Reachability from pack stock. Deliberately do not assume legacy conversions, spent fuel or
# nuclear-specific ingredients exist. External item/tag availability still needs pack validation.
seen=set()
for metal in ('uranium','thorium'): seen.add(('item',ns+metal+'_nugget'))

def product(entry):
    return next((k,v) for k,v in entry.items() if k in ('tag','item','fluid'))

def available(entry):
    if isinstance(entry,list): return any(map(available,entry))
    kind,key=product(entry)
    assert not key.startswith(('creatingspace:','better_spaceflight:','chemlib:')),key
    return not key.startswith(ns) or (kind,key) in seen

for name,recipe in files.items():
    if recipe['type'] in ('create:compacting','create:mixing'):
        assert sum('fluid' in e for e in recipe['results'])<=1,name
        assert sum('fluid' in e for e in recipe['ingredients'])<=2,name
        assert all(e.get('amount',0)<=1000 for e in recipe['results']+recipe['ingredients'] if isinstance(e,dict)),name
    assert recipe['type']!='create:splashing',name

while True:
    before=len(seen)
    for name,r in files.items():
        if name.startswith('legacy/'):continue
        if all(available(e) for e in r.get('ingredients',r.get('key',{}).values())):
            seen.update(map(product,r.get('results',[r.get('result')])))
    for key,f in catalog['fuels'].items():
        kind='fluid' if f['family']=='msr' else 'item'
        if (kind,ns+key) in seen:seen.add((kind,ns+f['spent']))
    for name,r in catalog['irradiation'].items():
        if ('item',ns+name) in seen:seen.add(('item',ns+r['result']))
    if len(seen)==before:break

blocks=(root/'src/main/resources/assets'/ns[:-1]/'blockstates').glob('*.json')
required=set(catalog['items'])|set(catalog['blocks'])|{b.stem for b in blocks}
missing={k for k in required if ('item',ns+k) not in seen}
assert not missing,missing
for key,f in catalog['fuels'].items():
    assert ('fluid' if f['family']=='msr' else 'item',ns+key) in seen,key
for info in catalog['cooling'].values():
    if info['coolant']:assert ('fluid',ns+info['coolant']) in seen,info
print('Verified 135 fuel paths, 108 nine-item and 27 salt batches, chance rolls, carriers and local component reachability')
