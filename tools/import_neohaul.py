"""Refresh the checked-in simulation and fuel inputs from a pinned MIT Neohaul checkout."""
if not __debug__:
    raise RuntimeError('Neohaul import requires Python validation assertions; disable optimization')

from pathlib import Path
import json, re, sys
from pinned_neohaul import PinnedTree

root = Path(__file__).resolve().parents[1]
checkout = Path(sys.argv[1])
revision = 'a2b4bb75bd1ce0d5c60ad5a92508bc0d1e758009'
tree = PinnedTree(checkout, revision)
src = 'src/main/java/com/nred/nuclearcraft'
data = 'src/generated/resources/data/nuclearcraftneohaul'
config = tree.read(f'{src}/config/NCConfig.java')
placement = tree.read(f'{src}/multiblock/fisson/FissionPlacement.java')

def recipes(name):
    for path in tree.json_files(f'{data}/recipe/{name}'):
        yield Path(path).stem, json.loads(tree.read(path))

def name(value):
    return next(iter(value.values())).split(':')[-1]

def output(value):
    units = value['count'] if 'count' in value else value['amount']//16
    assert 'amount' not in value or value['amount'] == 16*units and value.get('increment',16)==16
    return [name(value['ingredient']), units, value.get('chancePercent',100)]

catalog = dict(revision=revision, fuels={}, blends={}, recovery={}, decay={}, cooling={}, irradiation={}, activity={})
for family, folder in [('sfr','solid_fission'),('msr','salt_fission'),('pbr','pebble_fission')]:
    key = 'fluid' if family=='msr' else 'item'
    for _,recipe in recipes(folder):
        fuel = name(recipe[key+'Ingredient']['ingredient'])
        spent = name(recipe[key+'Product']['ingredient'])
        assert spent == 'depleted_'+fuel
        catalog['fuels'][fuel] = dict(family=family, spent=spent, intrinsic=recipe.get('intrinsic_flux',0),
            **{k:recipe[k] for k in ['criticality','time','heat','efficiency','radiation','decayFactor','selfPriming']})
separation = dict(recipes('separator'))
for fuel,_ in recipes('assembler'):
    if fuel!='tbu':catalog['blends'][fuel]=[output(i) for i in separation[fuel]['itemProducts']]
for fuel,j in recipes('fuel_reprocessor'):
    assert j['itemIngredients'][0]['count']==9
    catalog['recovery'][fuel]=[output(p) for p in j['itemProducts']]
for _,j in recipes('centrifuge'):
    if len(j['fluidProducts'])!=6:continue
    ingredient=j['fluidIngredients'][0]
    assert ingredient['amount']==144
    fuel = name(ingredient['ingredient']).removeprefix('depleted_')
    catalog['recovery'][fuel+'_fluoride_flibe']=[output(p) for p in j['fluidProducts']]
for key,j in recipes('decay_hastener'):
    ins=j['itemIngredients'][0]['ingredient']
    catalog['decay'][key]=dict(inputs=[name(i) for i in (ins if isinstance(ins,list) else [ins])],result=output(j['itemProducts'][0])[0],radiation=j['radiation'])
for key,j in recipes('fission_irradiator'):
    i=j['itemIngredient']['ingredient']
    catalog['irradiation'][name(i[0] if isinstance(i,list) else i)]=dict(result=key,flux=j['irradiatorFluxRequired'],radiation=j['irradiatorBaseProcessRadiation'])
for kind,suffix in [('sink','heat_sink'),('heater','coolant_heater'),('cooler','gas_cooler')]:
    def values(field):
        return json.loads('['+re.search(r'"fission_'+kind+'_'+field+r'", List.of\((.*?)\)',config)[1]+']')
    names = re.findall(r'addRule\("(\w+)_'+kind+r'", fission_'+kind+r'_rule\[(\d+)\]',placement)
    for (material,index),rate,rule in zip(names,values('cooling_rate'),values('rule'),strict=True):
        assert names[int(index)][0]==material
        coolant = '' if kind=='sink' else material if kind=='cooler' else 'nak' if material=='standard' else material+'_nak'
        catalog['cooling'][material+'_fission_'+suffix]=dict(kind=kind,material=material,rate=rate,rule=rule,coolant=coolant)
for kind in ('moderator','reflector'):
    catalog[kind]={k.split(':')[1]:v for k,v in json.loads(tree.read(f'{data}/data_maps/block/fission_{kind}_data.json'))['values'].items()}
# Extract constants, never execute source text.
activity = catalog['activity']
def number(s):
    s=s.strip().removesuffix('D')
    return activity[s.lower()] if s.lower() in activity else float(s)
for key,expr in re.findall(r'public static final double (\w+) = (.*?);',tree.read(f'{src}/radiation/RadSources.java')):
    if re.fullmatch(r'[\d.D]+(?: / [\d.D]+)?',expr):
        a,_,b=expr.partition(' / '); activity[key.lower()]=number(a)/number(b or '1')
    elif expr.startswith(('getFuelRadiation(', 'getDepletedFuelRadiation(')):
        args=[number(x) for x in expr[expr.index('(')+1:-1].split(',')]
        rad=sum(a*b for a,b in zip(args[:8:2],args[1:8:2]))
        if len(args)==12:rad+=(args[8]*args[11]+args[9]*(1-args[11]))*args[10]
        activity[key.lower()]=rad/9
for k,count in dict(fuels=135,blends=26,recovery=135,decay=87,cooling=80,irradiation=3).items():assert len(catalog[k])==count,k
assert set(catalog['fuels'])==set(catalog['recovery'])
(root/'tools/neohaul.json').write_text(json.dumps(catalog,indent=1,sort_keys=True)+'\n')
