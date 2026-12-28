"""Generate Forge 1.20.1 data, Create processing and original item/block sprites."""
if not __debug__:
    raise RuntimeError('Nuclear resource generation requires Python validation assertions; disable optimization')

from pathlib import Path
import json, re, struct, tempfile, zlib
from nuclear_data_io import publish_generated

root=Path(__file__).resolve().parents[1]
catalog=json.loads((root/'tools/neohaul.json').read_text())
destination=root/'build/generated/nuclear'
destination.parent.mkdir(parents=True, exist_ok=True)
staging=tempfile.TemporaryDirectory(prefix='.nuclear-', dir=destination.parent)
out=Path(staging.name)/'nuclear'
ns='fission_reactors'
mc='minecraft:'
cr='create:'
assets=out/'assets'/ns
data=out/'data'/ns
items=set()
fluids=set()
blocks={}
recipes={}
lang={f'emi.category.{ns}.{k}':v for k,v in dict(sfr='Solid fuel fission',msr='Molten salt fission',pbr='Pebble bed fission',
    cooling_sfr='Reactor vent',cooling_msr='Coolant heater',cooling_pbr='Gas cooler',emergency='Emergency cooling',
    irradiation='Irradiation',tube='Heat exchanger: tube',shell='Heat exchanger: shell',condense='Condenser',rotor='Turbine',
    mixing='Nuclear mixing',compacting='Nuclear compacting',crushing='Nuclear crushing',
    filling='Nuclear filling',mechanical_crafting='Nuclear mechanical crafting').items()}

def write(path,obj):
    path.parent.mkdir(exist_ok=True,parents=True)
    path.write_text(json.dumps(obj,separators=(',',':'),sort_keys=True)+'\n')

def loc(s): return s if ':' in s else ns+':'+s

def item(s,count=1,chance=100):
    if s.startswith('#'):return {'tag':s[1:]}
    if ':' not in s:items.add(s)
    result={'item':loc(s)}
    if count!=1:result['count']=count
    if chance!=100:result['chance']=chance/100
    return result

def fluid(s,amount):
    if ':' not in s:fluids.add(s)
    return {'fluid':loc(s),'amount':amount}

def recipe(key,body):
    assert key not in recipes,key
    recipes[key]=body
    write(data/'recipes'/(key+'.json'),body)

def process(machine,key,ingredients,results,heat=False):
    body={'type':'create:'+machine,'ingredients':[item(i) if isinstance(i,str) else i for i in ingredients],
          'results':[item(i) if isinstance(i,str) else i for i in results]}
    if heat:body['heatRequirement']='heated'
    if machine=='crushing':body['processingTime']=150
    recipe(machine+'/'+key,body)

def mix(key,ins,outs):process('mixing',key,ins,outs,True)
def compact(key,ins,outs):process('compacting',key,ins,outs)
def crush(key,ins,outs):process('crushing',key,[ins],outs)
def craft(key,pattern,keys,count=1,mechanical=False):
    recipe('fabrication/'+key,{'type':'create:mechanical_crafting' if mechanical else 'minecraft:crafting_shaped',
        'pattern':pattern,'key':{c:item(i) for c,i in keys.items()},'result':item(key,count)})

def block(key,role,family='',material=''):
    assert key not in blocks,key
    blocks[key]=dict(role=role,family=family,material=material)

# Structural and control components. Family is checked on assembly, not inferred from port contents.
for controller,family,fuel in [('solid_fuel','sfr','cell'),('molten_salt','msr','vessel'),('pebble_bed','pbr','chamber')]:
    block(controller+'_fission_controller','control',family)
    block('fission_fuel_'+fuel,'fuel',family)
    block('fission_fuel_'+fuel+'_port','fuel_port',family)
for key,role in [('fission_reactor_casing','casing'),('fission_glass','glass'),('fission_conductor','conductor'),
        ('fission_monitor','monitor'),('fission_vent','vent'),('fission_heat_port','heat'),('fission_irradiator','irradiator'),
        ('fission_irradiator_port','irradiator_port'),('fission_shield_manager','shield_manager'),('fission_source_manager','source_manager'),
        ('fission_redstone_port','scram'),('fission_emergency_vent','emergency'),('boron_silver_shield','shield'),('gadolinium_samarium_shield','shield')]:block(key,role)
for kind in ['moderator','reflector']:
    for key in catalog[kind]:block(key,kind)
for key in ['radium_beryllium','polonium_beryllium','californium']:block(key+'_source','source')
for key,c in catalog['cooling'].items():
    fam={'heater':'msr','cooler':'pbr','sink':'sfr'}[c['kind']]
    block(key,'cooling',fam,c['coolant'])
    if c['coolant']:
        block(key+'_port','coolant_port',fam,c['coolant'])
        fluids.update([c['coolant'],c['coolant']+'_hot'])
        if fam=='pbr':fluids.add(c['coolant']+'_exhaust')
for key,role in [('heat_exchanger_controller','control'),('condenser_controller','control'),('heat_exchanger_casing','casing'),
        ('heat_exchanger_glass','glass'),('heat_exchanger_inlet','inlet'),('heat_exchanger_outlet','outlet'),
        ('heat_exchanger_shell_baffle','baffle'),('heat_exchanger_redstone_port','scram')]:block(key,role,'cond' if key=='condenser_controller' else 'hx')
for mat in ('copper','hard_carbon','thermoconducting_alloy'):block(mat+'_heat_exchanger_tube','tube','hx',mat)
fluids.update(['high_pressure_steam','exhaust_steam','low_pressure_steam','low_quality_steam','steam','condensate_water','preheated_water','emergency_coolant','emergency_coolant_heated'])

# Never interchange 144 mB nuclear batches with 90 mB pack ingots. A portion is 1/9 of a nuclear batch.
compact('uranium_assay',['uranium_nugget']*10,['uranium_assay'])
crush('uranium_assay','uranium_assay',[item('uranium_238_portion',9),'uranium_235_portion'])
stock_blocks=set()
for key in ('uranium','thorium'):
    # Standalone presses; Lineage replaces the presses with hot casting.
    compact(key+'_ingot',[key+'_nugget']*9,[key+'_ingot'])
    compact(key+'_dust',[key+'_dust'],[key+'_ingot'])
    crush(key+'_dust',key+'_ingot',[key+'_dust'])
    stock_blocks.add(key+'_block')
    fluids.add('molten_'+key)
    for group,form in [('nuggets','nugget'),('ingots','ingot'),('dusts','dust'),('storage_blocks','block')]:
        for tag in (group,group+'/'+key):
            for kind in (('items','blocks') if form=='block' else ('items',)):
                path=out/f'data/forge/tags/{kind}'/(tag+'.json')
                values=json.loads(path.read_text())['values'] if path.exists() else []
                write(path,{'replace':False,'values':values+[loc(key+'_'+form)]})
    write(out/f'data/forge/tags/fluids/molten_{key}.json',dict(replace=False,values=[loc('molten_'+key)]))
for key,c in catalog['decay'].items():
    # A dedicated reagent separates these blends from isotope and coating recipes.
    choices=[item(i) for i in c['inputs']]
    mix('decay/'+key,[choices if len(choices)>1 else choices[0],'decay_catalyst'],[c['result']])
for k,v in catalog['irradiation'].items():items.update([k,v['result']])
for fuel,blend in catalog['blends'].items():
    mix(fuel,[n for n,count,_ in blend for _ in range(count)],[item(fuel,9)])
for base in sorted(set(catalog['blends'])|{'tbu'}):
    for variant,gas in (('_ox','oxygen'),('_ni','nitrogen')):
        process('filling',base+variant,[base,fluid(gas,1000)],[base+variant])
    mix(base+'_za',[base,'zirconium_dust'],[base+'_za'])
    mix(base+'_c',[base,'graphite_dust'],[base+'_c'])
    craft(base+'_tr',['CCCG','CCCP','CCCS'],dict(C=base+'_c',G='graphite_dust',P='pyrolytic_carbon',S='silicon_carbide_alloy'),9,True)
    mix(base+'_fluoride',[base,fluid('fluorine',1000)],[fluid(base+'_fluoride',144)])
    mix(base+'_salt',[fluid(base+'_fluoride',144),fluid('flibe',144)],[fluid(base+'_fluoride_flibe',144)])
    # Do not ask a Create 6.0.8 Basin to reserve two outputs against the same empty tank.
    # A solid cake carries the fluoride into the second press; neither fluid is optional.
    compact(base+'_carrier',[fluid('depleted_'+base+'_fluoride_flibe',144)],['depleted_'+base+'_fluoride_cake',fluid('flibe',144)])
    compact(base+'_fluorine',['depleted_'+base+'_fluoride_cake'],['depleted_'+base+'_residue',fluid('fluorine',1000)])
    mix(base+'_remelt',['depleted_'+base+'_residue'],[fluid('depleted_'+base,144)])

returned={'graphite_dust','silicon_carbide_alloy','zirconium_dust'}
portions=set()
coated=set()
for key,products in catalog['recovery'].items():
    batch=key+'_recovery_batch'
    if key.endswith('_fluoride_flibe'):
        compact(batch,[fluid('depleted_'+key.removesuffix('_fluoride_flibe'),144)],[batch])
        portions.update(p[0] for p in products)
        separated=[item(n+'_portion',count,chance) for n,count,chance in products]
    else:
        compact(batch,['depleted_'+key]*9,[item(batch)]+[item(*p) for p in products if p[0] in returned])
        separated=[item(*p) for p in products if p[0] not in returned]
        coated.update(n for n,_,_ in products if n.endswith(('_ox','_ni','_za','_c')))
    assert len(separated)==6
    crush(batch,batch,separated)
for n in portions:
    full=n+'_dust' if n.startswith(('caesium','strontium','promethium','ruthenium','europium','molybdenum')) else n
    compact(n+'_portion',[n+'_portion']*9,[full])
for coated_item in sorted(coated|{s for s in items if re.search(r'_\d+_(ox|ni|za|c)$',s) and not s.startswith('depleted_')}):
    isotope,form=coated_item.rsplit('_',1)
    if isotope in catalog['blends'] or isotope=='tbu':continue
    process('filling','strip_'+coated_item,[coated_item,fluid(mc+'water',100)],[isotope])
    if form in ('ni','ox'):process('filling',coated_item,[isotope,fluid('oxygen' if form=='ox' else 'nitrogen',1000)],[coated_item])
    else:mix(coated_item,[isotope,'graphite_dust' if form=='c' else 'zirconium_dust'],[coated_item])

# Reagents derived from renewable factory inputs, not new deposits or space machinery.
sheet=cr+'iron_sheet'
copper=cr+'copper_sheet'
brass=cr+'brass_sheet'
shaft=cr+'shaft'
pipe=cr+'fluid_pipe'
valve=cr+'fluid_valve'
glass=mc+'glass'
red=mc+'redstone'
steel='#forge:ingots/steel'
lead='#forge:ingots/lead'
compact('radiation_lining',[lead,'boron_dust',mc+'leather'],['radiation_lining'])
compact('decay_catalyst',[red,mc+'glowstone_dust',mc+'blaze_powder'],[item('decay_catalyst',4)])
# Optional pack integration: exact hosts, never a generic stone tag. The
# crushed item is consumed instead of (not in addition to) the grout route.
mineral_hosts={
    'graphite_dust':'dark_slate cobbled_dark_slate schist',
    'zirconium_dust':'granodiorite deep_granodiorite',
    'beryllium_dust':'white_granite deep_white_granite',
    'lithium_blend':'rhyolite deep_rhyolite weathered_rhyolite deep_weathered_rhyolite',
    'magnesium_blend':'gabbro deep_gabbro pillow_basalt',
    'boron_dust':'mudstone deep_mudstone slate cobbled_slate',
    'fluorite_dust':' '.join(prefix+color+'limestone' for prefix in ('','deep_','cobbled_','cobbled_deep_') for color in ('','grey_','beige_')),
    'manganese_blend':'siltstone deep_siltstone',
    'arsenopyrite_dust':'phyllite deep_phyllite cobbled_phyllite cobbled_deep_phyllite'
}
for product,hosts in mineral_hosts.items():
    for host in hosts.split():
        feed='kubejs:crushed_lining_unearthed_'+host
        for wet in (False,True):
            recipe('geology/'+host+('_wet' if wet else '_dry'),{
                'type':'createsifter:sifting','waterlogged':wet,'processingTime':500,
                'conditions':[{'type':'forge:mod_loaded','modid':'createsifter'},{'type':'forge:item_exists','item':feed}],
                'ingredients':[item(feed),item('createsifter:brass_mesh')],'results':[item(product)]})
mix('pyrolytic_carbon',['graphite_dust',mc+'blaze_powder'],['pyrolytic_carbon'])
mix('silicon_carbide_alloy',['graphite_dust',mc+'quartz'],['silicon_carbide_alloy'])
mix('flibe',['beryllium_dust','fluorite_dust','lithium_blend',fluid('fluorine',250)],[fluid('flibe',576)])
mix('nak',[mc+'kelp',mc+'bone_meal',mc+'blaze_powder',fluid(mc+'water',250)],[fluid('nak',250)])
mix('emergency_coolant',[mc+'snowball','boron_dust',fluid(mc+'water',500)],[fluid('emergency_coolant',500)])
compact('emergency_recovery',[fluid('emergency_coolant_heated',500),mc+'ice'],[fluid('emergency_coolant',500)])
compact('compressed_air',[mc+'glass_bottle',mc+'kelp'],['air_sample'])
compact('fractionation',['air_sample'],['nitrogen_sample',fluid('oxygen',250)])
compact('nitrogen',['nitrogen_sample'],[mc+'glass_bottle',fluid('nitrogen',750)])
mix('fluorine',['fluorite_dust',fluid(mc+'water',250)],[fluid('fluorine',500)])
# Distinct pairs make all of the upstream coolants accessible without a gas collector.
for gas,feed,other in [('hydrogen',mc+'redstone','oxygen'),('helium',mc+'amethyst_shard','hydrogen'),('methane',mc+'wheat','hydrogen'),
        ('carbon_dioxide',mc+'charcoal','oxygen'),('carbon_monoxide',mc+'coal','carbon_dioxide'),('ethene',mc+'sugar','methane'),
        ('ethyne','graphite_dust','ethene'),('fluoromethane',mc+'sugar','fluorine'),('ammonia',mc+'bone_meal','nitrogen'),
        ('diborane','boron_dust','hydrogen'),('sulfur_dioxide',mc+'gunpowder','oxygen'),('sulfur_trioxide',mc+'gunpowder','sulfur_dioxide'),
        ('sulfur_hexafluoride',mc+'gunpowder','fluorine')]:mix(gas,[feed,fluid(other,250)],[fluid(gas,250)])

# Material-coded modules share a casing. Special salts use the pack stock or a distinct mineral blend.
materials={'water':mc+'ice','standard':pipe,'iron':sheet,'copper':copper,'redstone':red,'quartz':mc+'quartz','obsidian':mc+'obsidian',
    'nether_brick':mc+'nether_brick','glowstone':mc+'glowstone_dust','lapis':mc+'lapis_lazuli','gold':cr+'golden_sheet',
    'prismarine':mc+'prismarine_shard','slime':mc+'slime_ball','end_stone':mc+'end_stone','purpur':mc+'purpur_block','diamond':mc+'diamond',
    'emerald':mc+'emerald','tin':'#forge:ingots/tin','lead':lead,'boron':'boron_dust','silver':'#forge:ingots/silver','aluminum':'#forge:ingots/aluminum',
    'fluorite':'fluorite_dust','liquid_nitrogen':mc+'packed_ice','liquid_helium':mc+'blue_ice'}
# NaK supplies both alkalis. Recover both fluorides from one charge.
mix('alkali_fluorides',[fluid('nak',250),fluid('fluorine',500)],['villiaumite_blend','carobbiite_blend'])
mix('arsenic_blend',['arsenopyrite_dust',fluid('oxygen',250)],['arsenic_blend'])
mix('enderium_blend',[lead,'#forge:ingots/tin',mc+'ender_pearl'],['enderium_blend'])
compact('cryotheum_blend',[mc+'blue_ice',mc+'snowball',fluid('nitrogen',500)],['cryotheum_blend'])
for salt in ('lithium','magnesium','manganese','villiaumite','carobbiite','arsenic','enderium','cryotheum'):
    materials[salt]=salt+'_blend'
for key,c in catalog['cooling'].items():
    if c['kind']=='cooler':
        process('filling',key,['gas_cooler_frame',fluid(c['coolant'],250)],[key])
    else:
        mat=materials[c['material']]
        if c['kind']=='sink':craft(key,[' P ','PMP',' P '],dict(P=copper,M=mat))
        else:
            craft(key,[' P ','HMH',' P '],dict(P=pipe,H=copper,M=mat))
            if c['coolant']!='nak':mix(c['coolant'],[mat,fluid('nak',144)],[fluid(c['coolant'],144)])
    if c['coolant']:craft(key+'_port',['MV'],dict(M=key,V=valve))

# Components made with existing Create intermediates; no controller cost targets.
fc='fission_reactor_casing'; hx='heat_exchanger_casing'; tc='turbine_casing'
for case,core in [(fc,lead),(hx,pipe),(tc,shaft)]:craft(case,['ISI','SCS','ISI'],dict(I=sheet,S=steel,C=core),4)
for key,case,center in [('solid_fuel_fission_controller',fc,'fission_fuel_cell'),('molten_salt_fission_controller',fc,'fission_fuel_vessel'),
        ('pebble_bed_fission_controller',fc,'fission_fuel_chamber'),('heat_exchanger_controller',hx,'copper_heat_exchanger_tube'),
        ('condenser_controller',hx,mc+'packed_ice'),('turbine_controller',tc,'turbine_rotor_bearing')]:
    craft(key,[' BC ','CLMC',' BC '],dict(B=brass,C=case,L=cr+'precision_mechanism',M=center),mechanical=True)
for key,case,core in [('fission_glass',fc,glass),('heat_exchanger_glass',hx,glass),('fission_monitor',fc,cr+'display_link'),
        ('fission_conductor',fc,copper),('fission_vent',fc,valve),('fission_heat_port',fc,mc+'copper_block'),('fission_irradiator',fc,mc+'amethyst_shard'),
        ('fission_emergency_vent',fc,mc+'packed_ice'),('fission_redstone_port',fc,mc+'repeater'),('fission_source_manager',fc,mc+'comparator'),
        ('fission_shield_manager',fc,cr+'redstone_link'),('fission_fuel_cell',fc,'zirconium_dust'),('fission_fuel_vessel',fc,pipe),
        ('fission_fuel_chamber',fc,'silicon_carbide_alloy'),('gas_cooler_frame',fc,cr+'copper_casing'),('heat_exchanger_shell_baffle',hx,sheet),
        ('heat_exchanger_redstone_port',hx,mc+'repeater'),('turbine_rotor_bearing',tc,cr+'mechanical_bearing'),('turbine_rotor_shaft',tc,shaft),
        ('standard_turbine_rotor_stator',tc,sheet)]:craft(key,[' P ','PCP',' P '],dict(P=case,C=core))
for key,core in [('fission_irradiator_port','fission_irradiator'),('fission_fuel_cell_port','fission_fuel_cell'),('fission_fuel_vessel_port','fission_fuel_vessel'),('fission_fuel_chamber_port','fission_fuel_chamber')]:
    craft(key,['MC'],dict(M=core,C=valve if 'vessel' in key else cr+'brass_funnel'))
for key,mat in [('steel',steel),('extreme_alloy','thermoconducting_alloy'),('sic','silicon_carbide_alloy')]:
    craft(key+'_turbine_rotor_blade',[' M','MS'],dict(M=mat,S=shaft),2)
craft('create_turbine_rotor_bearing',['BSB','RPR','BSB'],dict(B=brass,S=shaft,R='turbine_rotor_bearing',P=cr+'precision_mechanism'))
for prefix,case in [('turbine',tc),('heat_exchanger',hx)]:
    craft(prefix+'_inlet',['VP',' C'],dict(V=valve,P=pipe,C=case))
    craft(prefix+'_outlet',[' C','VP'],dict(V=valve,P=pipe,C=case))
mix('thermoconducting_alloy',[copper,steel,'graphite_dust'],['thermoconducting_alloy'])
for mat,feed in [('copper',copper),('hard_carbon','pyrolytic_carbon'),('thermoconducting_alloy','thermoconducting_alloy')]:
    craft(mat+'_heat_exchanger_tube',['MMM','PPP','MMM'],dict(M=feed,P=pipe),3)
for key,first,second in [('graphite_block','graphite_dust','graphite_dust'),('beryllium_block','beryllium_dust','beryllium_dust'),
        ('heavy_water_moderator',mc+'ice',glass),('beryllium_carbon_reflector','beryllium_dust','graphite_dust'),('lead_steel_reflector',lead,steel),
        ('boron_silver_shield','boron_dust','#forge:ingots/silver'),('gadolinium_samarium_shield','gadolinium_dust','samarium_alloy'),
        ('radium_beryllium_source','radium_dust','beryllium_dust'),('polonium_beryllium_source','polonium_dust','beryllium_dust'),('californium_source','californium_252',lead)]:
    craft(key,['ABA','BAB','ABA'],dict(A=first,B=second))

assert 'mineral_sample' not in items
lang['tag.item.forge.nuggets.thorium']='Thorium Nuggets'
for kind in ('helmet','chestplate','leggings','boots'):
    lang[f'tag.item.{ns}.shielding_{kind}']='Radiation lining: '+kind
    write(data/f'tags/items/shielding_{kind}.json',dict(replace=False,values=[mc+'netherite_'+kind,mc+'diamond_'+kind,mc+'iron_'+kind]))

# Derive registry lists and names from the same recipe inputs the build ships.
turbine={i.stem for i in (root/'src/main/resources/assets'/ns/'blockstates').glob('*.json')}
items-=set(blocks)|turbine
catalog.update(blocks=blocks,items=sorted(items),fluids=sorted(fluids))
write(out/'nuclear_catalog.json',catalog)

def title(s):
    names={'ox':'Oxide','ni':'Nitride','za':'Zirconium Alloy','c':'Carbide','tr':'TRISO','flibe':'FLiBe','nak':'NaK','tbu':'TBU','tbp':'TBP'}
    return ' '.join(names.get(w,w.upper() if w in catalog['fuelCodes'] else w.title()) for w in s.split('_'))

catalog['fuelCodes']={k.split('_')[0] for k in catalog['blends']}
def texture(key,base,kind):
    seed=zlib.crc32(key.encode());accent=tuple(74+(seed>>s)%156 for s in (0,8,16))
    def pixel(x,y):
        dx,dy=abs(x-7.5),abs(y-7.5)
        edge=max(dx,dy);shade=1.09-y*.017
        if kind=='block':
            if edge==7.5:rgb=(38,48,54)
            elif edge==6.5:rgb=(151,166,173)
            elif dx==dy==5.5:rgb=(33,43,44)
            elif base in ('inlet','outlet','vent','emergency','coolant_port','fuel_port','irradiator_port','heat','tube'):
                r=dx**2+dy**2;rgb=(25,32,36) if r<10 else accent if r<24 else (81,90,96)
            elif base in ('control','monitor','shield_manager','source_manager','scram'):
                rgb=accent if y in (4,5,9) and 3<=x<13 and x%4!=0 else (31,43,48)
            elif base=='cooling':rgb=accent if x%3 else (42,59,64)
            elif base=='glass' and edge<5:return bytes([153,221,228,70])
            else:rgb=accent if edge<4 else (98,111,116)
        else:
            dust=key.endswith(('_dust','_portion','_nugget','_blend'))
            radius=6 if dust or key.endswith(('_tr','_batch','_cake')) else 4
            if dy>6 or dx>radius or dx+dy>9:return bytes(4)
            if dy>5 or dx>radius-1 or dx+dy>8:rgb=(44,53,59)
            elif y==4 and key.endswith(('_ox','_ni','_za','_tr')):
                rgb={'ox':(119,188,242),'ni':(247,216,102),'za':(206,224,226),'tr':(43,54,65)}[key[-2:]]
            elif x==6:rgb=(209,228,207)
            elif y in (5,9) and key.startswith('depleted_'):rgb=(46,39,36)
            else:rgb=accent
        return bytes([*(int(v*shade) for v in rgb),255])
    def chunk(t,b):return struct.pack('>I',len(b))+t+b+struct.pack('>I',zlib.crc32(t+b))
    raw=b''.join(b'\0'+b''.join(pixel(x,y) for x in range(16)) for y in range(16))
    path=assets/'textures'/kind/(key+'.png');path.parent.mkdir(exist_ok=True,parents=True)
    path.write_bytes(b'\x89PNG\r\n\x1a\n'+chunk(b'IHDR',struct.pack('>IIBBBBB',16,16,8,6,0,0,0))+chunk(b'IDAT',zlib.compress(raw,9))+chunk(b'IEND',b''))

for k in items:
    lang[f'item.{ns}.{k}']=title(k)
    texture(k,k,'item')
    write(assets/'models/item'/(k+'.json'),dict(parent='minecraft:item/generated',textures={'layer0':loc('item/'+k)}))
for k in fluids:lang[f'fluid.{ns}.{k}']=title(k)
for metal in ('lithium','magnesium','manganese'):
    lang[f'item.{ns}.{metal}_blend']=metal.title()+' Mineral Concentrate'
for k,info in (blocks|{k:{'role':'stock'} for k in sorted(stock_blocks)}).items():
    lang[f'block.{ns}.{k}']=title(k)
    model=loc('block/'+k)
    texture(k,info['role'],'block')
    write(assets/'blockstates'/(k+'.json'),dict(variants={'':{'model':model}}))
    write(assets/'models/item'/(k+'.json'),dict(parent=model))
    obj=dict(parent='minecraft:block/cube_all',textures={'all':model})
    if info['role']=='glass':obj['render_type']='minecraft:translucent'
    write(assets/'models/block'/(k+'.json'),obj)
    write(data/'loot_tables/blocks'/(k+'.json'),dict(type='minecraft:block',pools=[dict(rolls=1,entries=[dict(type='minecraft:item',name=loc(k))],conditions=[dict(condition='minecraft:survives_explosion')])]))
for tag in ('mineable/pickaxe','needs_stone_tool'):
    file=Path('data/minecraft/tags/blocks')/(tag+'.json')
    write(out/file,dict(replace=False,values=[loc(k) for k in sorted(set(blocks)|turbine|stock_blocks)]))
lang.update(json.loads((root/'tools/turbine-lang.json').read_text()))
from ponder import generate
generate(root, out, assets, catalog, lang, title)
write(assets/'lang/en_us.json',lang)
publish_generated(out, destination)
staging.cleanup()
print(f'Generated {len(blocks)} plant components, {len(items)} items, {len(fluids)} fluids, {len(recipes)} recipes')
