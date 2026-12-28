"""Generate Ponder stages from the same reactor grids used by PlantGameTests."""
import gzip
import json
from struct import pack


def structure(size, blocks):
    # Vanilla structure NBT: uncompressed compound payloads inside typed lists.
    def string(s):
        raw = s.encode('ascii')
        return pack('>H', len(raw)) + raw

    def integers(name, *values):
        return b'\x09' + string(name) + pack('>Bi', 3, len(values)) + pack('>'+'i'*len(values), *values)

    def compounds(name, entries):
        return b'\x09' + string(name) + pack('>Bi', 10, len(entries)) + b''.join(e+b'\0' for e in entries)

    palette = {name: i for i, name in enumerate(dict.fromkeys(blocks.values()))}
    states = []
    for name in palette:
        block, _, props = name.partition('[')
        state = b'\x08'+string('Name')+string(block if ':' in block else 'fission_reactors:'+block)
        if props:
            state += b'\x0a'+string('Properties')
            for prop in props.rstrip(']').split(','):
                key, value = prop.split('=')
                state += b'\x08'+string(key)+string(value)
            state += b'\0'
        states.append(state)
    cells = [integers('pos', *p)+b'\x03'+string('state')+pack('>i', palette[v]) for p,v in blocks.items()]
    data = (b'\x0a\0\0\x03'+string('DataVersion')+pack('>i', 3465)
            + integers('size', size, 1+max(p[1] for p in blocks), size)
            + compounds('palette', states)+compounds('blocks', cells)+compounds('entities', [])+b'\0')
    return gzip.compress(data, mtime=0)


class Stage:
    def __init__(self, size):
        self.size = size
        self.blocks = {(x,0,z):'minecraft:smooth_stone' for x in range(size) for z in range(size)}
        self.groups = {}
        self.beats = []
        self.visible = set()

    def put(self, group, pos, block):
        assert pos not in self.blocks and 0 <= pos[0] < self.size and 0 <= pos[2] < self.size, pos
        self.blocks[pos] = block
        self.groups.setdefault(group, []).append(pos)

    def replace(self, group, pos, block):
        assert pos not in self.visible
        for cells in self.groups.values():
            if pos in cells:
                cells.remove(pos)
                break
        del self.blocks[pos]
        self.put(group, pos, block)

    def step(self, groups, text='', focus=None, color='GREEN', turn=0):
        def positions(keys):
            return [p for k in keys.split() for p in self.groups[k]]
        reveal = [p for p in positions(groups) if p not in self.visible]
        self.visible.update(reveal)
        target = positions(focus or groups) if text else []
        assert set(target) <= self.visible and (not text or target), text
        self.beats.append(dict(reveal=reveal, focus=target, text=text, color=color, turn=turn))
        return self


def baffle_passages(stage, tube):
    for hot, cold in ((1, 2), (5, 4)):
        for x in range(1, 6):
            stage.put('tube', (x, 1, hot), tube)
        for x, role in ((0, 'inlet'), (6, 'outlet')):
            stage.put('tube', (x, 1, hot), 'heat_exchanger_' + role)
            stage.put('shell', (x, 1, cold), 'heat_exchanger_' + role)


def generate(root, out, assets, catalog, lang, title):
    ref = json.loads((root/'src/gameTest/resources/reference/reactor-grids.json').read_text())
    folder = assets/'ponder'
    folder.mkdir(exist_ok=True)
    topics, lessons, aliases = {}, {}, {}
    prefix = 'fission_reactors.ponder.'

    def topic(key, icon, label, description, indexed=True):
        topics[key] = dict(id=key, icon=icon, title=label, description=description, indexed=indexed)
        lang[prefix+'tag.'+key] = label
        lang[prefix+'tag.'+key+'.description'] = description

    def lesson(key, label, stage, items, tags):
        assert key not in lessons and set(tags.split()) <= topics.keys(), key
        assert all('block.fission_reactors.'+i in lang or 'item.fission_reactors.'+i in lang for i in items), items
        lessons[key] = dict(id=key, title=label, size=stage.size, items=list(dict.fromkeys(items)),
                            tags=tags.split(), beats=stage.beats)
        (folder/(key+'.nbt')).write_bytes(structure(stage.size, stage.blocks))
        lang[prefix+key+'.header'] = label
        for n, text in enumerate((b['text'] for b in stage.beats if b['text']), 1):
            lang[prefix+key+'.text_'+str(n)] = text

    def reactor(family):
        grid = ref['reactors'][family]
        palette = {k:v.split(':')[1] for k,v in (ref['common'] | grid['palette']).items()}
        stage = Stage(9)
        for y, layer in enumerate(grid['layers']):
            for z, row in enumerate(layer):
                for x, symbol in enumerate(row):
                    if symbol == '.': continue
                    group = ('floor','wall','roof')[y] if symbol == '#' else symbol
                    stage.put(group, (x+1,y+1,z+2), palette[symbol])
        return stage, palette

    topic('start', 'fission_reactor_casing', 'Getting started', 'Build your first working plant.')
    for fam, name, fuel, cooling in [('sfr','Solid-fuel','F','W K'), ('msr','Molten-salt','V','H'), ('pbr','Pebble-bed','P','G')]:
        s, p = reactor(fam)
        topic(fam, p['C'], name+' reactors', 'Build, connect and run a '+name.lower()+' reactor.')
        s.step('floor', 'Lay a solid '+('6' if fam=='pbr' else '7')+' × 5 floor of reactor casing.')
        s.step(fuel, {'sfr':'Place two fuel cells, one inside each short wall.',
                      'msr':'Place two fuel vessels, one inside each short wall.',
                      'pbr':'Place a fuel chamber one block inside the short wall.'}[fam])
        s.step('M', 'Fill the gap with three heavy water moderators.' if fam!='pbr' else 'Run two heavy water moderators out from the chamber.', color='BLUE')
        if fam=='pbr': s.step('R','End the line with a beryllium carbon reflector.')
        s.step(cooling.split()[0], {'sfr':'Place water heat sinks on both sides of each cell.',
              'msr':'Place standard coolant heaters on both sides of each vessel.',
              'pbr':'Place an oxygen gas cooler on each side of the chamber.'}[fam])
        if fam=='sfr': s.step('K','Add two copper heat sinks touching the water sinks as shown.')
        s.step('S', 'Place the '+title(p['S'])+' in the wall, aligned with the fuel.')
        s.step('I C O', 'Install the controller between two '+title(p['I']).lower()+'s.', 'C')
        s.step('A B', 'On the opposite wall, fit two '+title(p['A']).lower()+'s.', turn=180)
        s.step('wall roof', 'Close the walls and roof with casing. Keep every edge solid.', 'roof')
        s.step('', 'Wait a second. Use an empty hand on the controller to check assembly.', 'C', turn=180)
        lesson(fam+'_build', 'Building a '+name.lower()+' reactor', s,
               [p['C'],p[fuel]] + ([p['#'],'fission_glass'] if fam=='sfr' else []), fam+(' start' if fam=='sfr' else ''))

    topic('core','heavy_water_moderator','Neutron paths','Line up the source, fuel and moderators.')
    topic('cooling','water_fission_heat_sink','Reactor cooling','Find a working placement for each cooling block.')
    topic('safety','fission_monitor','Safety & shutdown','Stop the reaction, remove residual heat and protect yourself.')
    topic('ports','fission_vent','Connecting ports','Set directions before loading.',False)
    for fam, fuel, coolant, hot, groups in [
            ('sfr','LEU 235 Oxide','water','high pressure steam','F M W K'),
            ('msr','LEU 235 Fluoride FLiBe','NaK','hot NaK','V M H'),
            ('pbr','LEU 235 TRISO','oxygen','hot oxygen','P M R G')]:
        def cutaway():
            stage, _ = reactor(fam)
            return stage.step('floor wall S I C O A B '+groups)
        _, p = reactor(fam)
        s = cutaway()
        s.step('', 'Before loading anything, empty-hand click this fuel port once. Check it says Output.', 'O', 'OUTPUT')
        s.step('', 'Leave the other fuel port on Input. Connect only to the outside faces.', 'I', 'INPUT')
        s.step('', 'Turn this empty '+title(p['B']).lower()+' to Output too.', 'B', 'OUTPUT', 180)
        s.step('', 'Pump '+coolant+' in here. Keep the supply running even after shutdown.', 'A', 'INPUT')
        s.step('', 'Pump '+hot+' out here. A full outlet stops heat removal.', 'B', 'OUTPUT')
        lesson(fam+'_ports','Setting up the four ports',s,[p['C'],p['I'],p['A']],fam+' ports')
        s = cutaway()
        s.step('', 'Close the roof again. Check coolant supply and both drains before loading.', 'A B',turn=180)
        s.step('roof', 'Feed '+fuel+(' by pipe.' if fam=='msr' else ' by hopper or funnel.'), 'I','INPUT',180)
        s.step('', 'Keep the depleted '+('salt' if fam=='msr' else 'fuel')+' outlet clear so the next charge can load.', 'O','OUTPUT')
        s.put('switch',(0,2,4),'minecraft:lever[face=wall,facing=west,powered=true]')
        s.step('switch','Power the source to start. Switching it off will NOT stop the reaction.','switch','RED')
        s.step('', 'Empty-hand click the controller. Look for '+('1/1' if fam=='pbr' else '2/2')+' active and check the hot outlet.', 'C')
        lesson(fam+'_run','Starting on '+fuel,s,[p['C'],p['I'],p['S']],fam)

    s,p = reactor('sfr')
    s.step('floor F M W K wall S I C O A B')
    s.step('', 'Face the first fuel cell with the source. Leave a clear path.', 'S F')
    s.step('', 'Keep the three heavy water moderators touching in a straight line.', 'M','BLUE')
    s.step('', 'Load both cells. One empty cell breaks this starter layout.', 'F')
    lesson('line','Checking a fuel line',s,['fission_fuel_cell',*catalog['moderator'],'fission_source_manager',
           'radium_beryllium_source','polonium_beryllium_source','californium_source'],'core')
    s,p = reactor('pbr')
    s.step('floor P S M G').step('R','Use a reflector instead of a second chamber. Leave just two moderators between them.')
    s.step('wall I C O A B','Aim the source at the chamber, not the reflector.', 'S')
    lesson('return','Returning the line',s,[p['P'],*catalog['reflector']],'core pbr')

    for fam, groups in [('sfr','F M W K'),('msr','V M H'),('pbr','P M R G')]:
        s,p = reactor(fam)
        s.step('floor wall I C O S A B roof '+groups)
        s.put('trip',(4 if fam!='pbr' else 3,2,1),'minecraft:lever[face=wall,facing=north,powered=true]')
        s.step('trip','Power the controller to stop fission. Leave this switch ON.', 'trip','RED')
        s.step('', 'Check for zero active fuel. Heat can still rise after shutdown.', 'C')
        s.step('', 'Keep coolant moving in and hot fluid moving out until cold.', 'A B','BLUE',180)
        s.step('', 'Do not dismantle a hot or loaded reactor. Leave the trip powered.', 'C','RED',180)
        lesson(fam+'_stop','Stopping safely',s,[p['C'],p['S']],'safety '+fam)
    s,p = reactor('sfr')
    s.step('floor wall S I C O A B F M W K')
    for x in (2,3):
        s.replace('reserve'+str(x),(x+1,3,4),'fission_emergency_vent')
    s.step('roof reserve2 reserve3','Fit two emergency vents before starting up.', 'reserve2 reserve3')
    s.step('', 'Set one empty vent to Output. Pipe heated emergency coolant into a spare tank.', 'reserve3','OUTPUT')
    s.step('', 'Fill the other with emergency coolant. Keep normal cooling running too.', 'reserve2','INPUT')
    lesson('reserve','Adding emergency cooling',s,['fission_emergency_vent',p['C']],'safety')

    topic('exchange','heat_exchanger_controller','Heat exchange','Recover coolant and condense turbine exhaust.')
    topic('steam','condenser_controller','Steam return','Follow the exhaust back to the boiler.',False)
    tubes = [m+'_heat_exchanger_tube' for m in ('copper','hard_carbon','thermoconducting_alloy')]
    machines = {}
    for cond in [False,True]:
        s = Stage(7)
        controller = 'condenser_controller' if cond else 'heat_exchanger_controller'
        for x in range(5):
            for y in range(4):
                for z in range(4):
                    if (x,y,z)==(2,2,0): g,b = 'control',controller
                    elif z==1 and x in (0,4) and (y==1 or (y==2 and not cond)):
                        g = ('tube' if y==1 else 'shell')+('In' if x==0 else 'Out')
                        b = 'heat_exchanger_'+('inlet' if x==0 else 'outlet')
                    elif y in (0,3) or x in (0,4) or z in (0,3):
                        g,b = ('base' if y==0 else 'case'),'heat_exchanger_casing'
                    elif z==1 and y==1: g,b = 'pipe',tubes[0]
                    else: continue
                    s.put(g,(x+1,y+1,z+1),b)
        s.step('base','Start with a 5 × 4 floor of heat exchanger casing.')
        s.step('tubeIn pipe tubeOut','Join opposite inlet and outlet blocks with three copper tubes.', 'pipe')
        if not cond:
            s.step('shellIn shellOut','Add a second pair above the first. Leave open space between them.', color='BLUE')
        s.step('control case','Fit the '+title(controller).lower()+' and close the shell. Total height: four blocks.', 'control')
        if cond:
            s.step('', 'Pipe turbine exhaust steam into the tube inlet. No second stream is needed.', 'tubeIn','INPUT')
            s.step('', 'Drain condensate here. Warm it in a separate exchanger before reuse.', 'tubeOut','OUTPUT',180)
        else:
            s.step('', 'Send hot NaK through the lower inlet. Return the cooled NaK to the reactor.', 'tubeIn','INPUT')
            s.step('', 'Pump water into the upper inlet. Without this stream the NaK stays hot.', 'shellIn','BLUE')
            s.step('', 'Drain high pressure steam here. Keep both outlets clear.', 'shellOut','OUTPUT',180)
        machines['cond' if cond else 'hx'] = s
        lesson('condense' if cond else 'exchange', 'Recovering condensate' if cond else 'Making steam from hot NaK',s,
               [controller,'heat_exchanger_casing','heat_exchanger_glass','heat_exchanger_inlet','heat_exchanger_outlet',*tubes],
               'exchange steam' if cond else 'exchange')

    topic('turbine','turbine_controller','Turbines','Turn steam or hot gas into Create rotation.')
    s = Stage(8)
    for x in range(5):
        for y in range(5):
            for z in range(5):
                if (x,y,z)==(2,2,0): g,b = 'control','controller'
                elif x in (0,4) and (y,z)==(1,1): g=b='inlet' if not x else 'outlet'
                elif (y,z)==(2,2): g=b='rotor_bearing' if x in (0,4) else 'rotor_shaft'
                elif x in (0,4) or y in (0,4) or z in (0,4): g,b = ('base' if y==0 else 'shell'),'casing'
                elif y==2 or z==2:
                    s.put('stage'+str(x),(x+1,y+1,z+1),'steel_turbine_rotor_blade')
                    continue
                else: continue
                s.put(g,(x+1,y+1,z+1),'turbine_'+b)
    s.put('coupling',(6,3,3),'create_turbine_rotor_bearing[facing=east]')
    s.put('shaft',(7,3,3),'create:shaft[axis=x]')
    s.put('switch',(3,3,0),'minecraft:lever[face=wall,facing=north,powered=true]')
    s.step('base','Build a 5 × 5 turbine casing floor.')
    s.step('rotor_bearing rotor_shaft','Center a bearing on each end wall. Join them with three rotor shafts.')
    s.step('stage1','Wrap the first shaft in four steel blades. Leave the corners empty.')
    s.step('stage2 stage3','Repeat on both remaining shafts. Never mix materials in one slice.')
    s.step('inlet outlet','Place the inlet and outlet on opposite ends, below and beside the bearings.')
    s.step('control shell','Complete the 5 × 5 × 5 casing. Check assembly at the controller.', 'control')
    s.step('coupling shaft','Attach a generating bearing facing outwards and a Create shaft.', 'coupling',turn=180)
    s.step('', 'Drain exhaust here before feeding steam. A full outlet stops intake.', 'outlet','OUTPUT')
    s.step('', 'Pump high pressure steam or hot oxygen into the inlet.', 'inlet','INPUT',180)
    s.step('switch','Power the turbine controller to run. Reduce flow if bearing tension rises.', 'switch')
    lesson('drive','Building a working turbine',s,['turbine_'+n for n in ('controller','casing','rotor_bearing','rotor_shaft','inlet','outlet')]
           +['create_turbine_rotor_bearing','standard_turbine_rotor_stator']+[m+'_turbine_rotor_blade' for m in ('steel','extreme_alloy','sic')], 'turbine steam')

    machines['rotor'] = s
    topic('plants','create_turbine_rotor_bearing','Plant tours','See how the machines work together.',False)
    # Preserve the footprint and orientation of each tutorial machine. These are
    # flow diagrams, not simulated pipe networks or factory blueprints.
    for fam, label in [('sfr','Steam from a single shell'),('msr','Two loops, one turbine'),('pbr','A gas turbine with a steam byproduct')]:
        core, p = reactor(fam)
        s = Stage(17)
        def install(name, machine, dx, dz):
            for (x,y,z),block in machine.blocks.items():
                if y: s.put(name,(x+dx,y,z+dz),block)
        install('reactor',core,0,0)
        install('drive',machines['rotor'],8,0)
        s.step('reactor', 'Plant tour: follow the fluid routes. Pumps and pipes are omitted.')
        if fam=='msr':
            install('exchange',machines['hx'],0,9)
            s.step('exchange','Route hot NaK through the tubes and send the cooled NaK back to the heaters.')
            s.step('drive','Water on the shell side makes high pressure steam for the turbine.')
        elif fam=='sfr':
            s.step('drive','The vents supply high pressure steam directly to the turbine.')
        else:
            s.step('drive','Hot oxygen drives this turbine directly. Keep it separate from steam.')
        if fam=='pbr':
            install('exchange',machines['hx'],8,9)
            s.step('exchange','Cool oxygen exhaust in the tubes. Return oxygen to the gas coolers.')
            s.step('', 'Feed water on the shell side. The steam can run a second turbine!', 'exchange')
        else:
            install('cond',machines['cond'],8,9)
            s.step('cond','Drain turbine exhaust into the condenser. Collect the condensate separately.')
            s.step('', 'Preheat condensate in another exchanger before returning it to the water supply.', 'cond','BLUE')
        lesson(fam+'_tour',label,s,[p['C'],'create_turbine_rotor_bearing'],fam+' plants')

    from ponder_workshop import register
    register(Stage, topic, lesson, catalog, aliases)
    s,p = reactor('sfr')
    s.replace('monitor',(3,2,2),'fission_monitor')
    s.step('floor F M W K S wall I C O A B monitor','Empty-hand click the monitor to check local contamination.', 'monitor')
    s.put('anvil',(6,1,1),'minecraft:anvil')
    s.step('anvil','Apply radiation lining to iron, diamond or netherite armor at an anvil.')
    s.step('', 'Wear lined pieces and limit time here. Protection reduces dose, not contamination.', 'monitor')
    lesson('exposure','Working around radiation',s,['radiation_lining','fission_monitor'],'safety start')
    s,p = reactor('sfr')
    s.replace('trip',(3,2,2),'fission_redstone_port')
    s.replace('manager',(5,2,2),'fission_source_manager')
    s.replace('shield',(4,2,4),'boron_silver_shield')
    s.replace('close',(4,2,6),'fission_shield_manager')
    s.step('floor wall I C O A B S F M W K manager','A powered source manager primes all sources together.', 'manager')
    s.step('shield close','A powered shield manager closes lines containing shields. Leave starter lines intact.', 'shield close')
    s.step('trip','For a full shutdown, power a redstone port or the controller instead.', 'trip','RED')
    lesson('switches','Choosing the right switch',s,['fission_redstone_port','fission_source_manager','fission_shield_manager',
        'boron_silver_shield','gadolinium_samarium_shield'],'core safety')
    s,p = reactor('sfr')
    s.replace('heat',(3,2,2),'fission_heat_port')
    s.put('bridge',(4,2,3),'fission_conductor')
    s.step('floor wall S F M W K I C O A B','Cooling must reach the casing. These sinks already touch the floor.', 'W K')
    s.step('bridge','In taller cores, use conductors to connect interior heat clusters to casing.')
    s.step('heat','Connect heat pipes outside. This port exports shared heat only, not trapped heat.')
    lesson('heat','Taking heat out',s,['fission_heat_port','fission_conductor','fission_vent'],'cooling')
    s,p = reactor('sfr')
    s.put('feed',(2,2,7),'create:fluid_pipe[north=true,south=true]')
    s.step('floor wall S F M W K I C O A B feed',turn=180)
    lesson('dry_run','What could go wrong?',s,['fission_vent'],'safety')

    s = Stage(7)
    s.put('cell',(1,1,3),'fission_fuel_cell')
    for x in range(2,5): s.put('line',(x,1,3),'heavy_water_moderator')
    s.put('target',(5,1,3),'fission_irradiator')
    for z in (3,4): s.put('ports',(6,1,z),'fission_irradiator_port')
    s.step('cell line','Add a second line from a running cell. Keep the original fuel line intact.')
    s.step('target','Finish this branch with an irradiator. Allow for the extra heat.')
    s.step('ports','Install two irradiator ports in the wall. Set one to Output before loading.')
    s.step('', 'Feed a cast thorium ingot. Leave the reactor running until TBP dust comes out.', 'target')
    lesson('irradiate','Adding an irradiation branch',s,['fission_irradiator','fission_irradiator_port','thorium_ingot','tbp_dust'],'core fuel')
    s = Stage(7)
    baffle_passages(s, tubes[0])
    for x in range(1,6): s.put('divider',(x,1,3),'heat_exchanger_shell_baffle')
    s.put('pause',(3,1,0),'heat_exchanger_redstone_port')
    s.step('tube','Inside a one-layer exchanger, connect each tube run to its own inlet and outlet.')
    s.step('divider','A continuous baffle divides the open space into two cold paths.')
    s.step('shell','Give each cold path its own inlet and outlet. Leave the channel open.', color='BLUE')
    s.step('pause','Power the exchanger redstone port to pause both paths. Keep reactor cooling available.')
    lesson('baffles','Dividing shell flow',s,['heat_exchanger_shell_baffle','heat_exchanger_redstone_port','heat_exchanger_controller'],'exchange')

    # Placement cards show the six face contacts, not a second, misleading full core.
    materials = {(c['kind'],c['material']):key for key,c in catalog['cooling'].items()}
    basics = dict(cell='fission_fuel_cell',vessel='fission_fuel_vessel',chamber='fission_fuel_chamber',
                  casing='fission_reactor_casing',moderator='heavy_water_moderator',reflector='beryllium_carbon_reflector')
    for kind, name, icon in [('sink','Heat sinks','water'),('heater','Coolant heaters','standard'),('cooler','Gas coolers','oxygen')]:
        topic(kind,materials[kind,icon],name,'Compare placement requirements.',False)
    for key,c in catalog['cooling'].items():
        kind = c['kind']
        s = Stage(5)
        contacts = iter([(1,1,2),(3,1,2),(2,1,3)])
        for i, clause in enumerate(c['rule'].split(' && ')):
            words = clause.replace('exactly ','').replace('axial ','').split()
            material = words[1].rstrip('s') if len(words)==2 else words[1]
            block = basics.get(material) or materials[kind,material]
            group = str(i)
            for _ in range({'one':1,'two':2,'three':3}[words[0]]):
                s.put(group, next(contacts), block)
            label = clause.replace('_',' ').replace('axial ','')
            if 'axial' in clause: label += ' on opposite faces'
            s.step(group, ('Start with ' if i==0 else 'Also touch ')+label+'.', color='BLUE')
        s.put('target',(2,1,2),key)
        s.step('target','Place the '+title(key).lower()+' here. Its neighbors must be active.')
        entries = [key]
        if c['coolant']:
            entries.append(key+'_port')
            s.step('', 'Use a pair of matching ports for '+title(c['coolant'])+'. Set one to Output.', 'target')
        overview = c['material'] in ('water','standard','oxygen')
        lesson('place_'+key,'Placing a '+title(key),s,entries,kind+(' cooling' if overview else ''))

    covered = {i for entry in lessons.values() for i in entry['items']}
    assert catalog['blocks'].keys() <= covered, catalog['blocks'].keys()-covered
    assert set(aliases.values()) <= covered and not covered.intersection(aliases)
    assert all(t['icon'] in covered for t in topics.values())
    print(f'Ponder: {len(lessons)} lessons for {len(covered)} subjects and {len(aliases)} variants')
    (out/'plant_ponder.json').write_text(json.dumps(dict(topics=list(topics.values()), lessons=list(lessons.values()), aliases=aliases)))
