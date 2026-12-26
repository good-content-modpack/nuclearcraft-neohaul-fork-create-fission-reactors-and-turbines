"""Station-by-station material handling. EMI owns individual recipe variants."""


def register(Stage, topic, lesson, catalog, aliases):
    topic('fuel','leu_235_ox','Fuel workshop','Make your first charge and recover spent material.')
    def workshop(*operations):
        stage = Stage(7)
        for i,(machine,text) in enumerate(operations):
            g = str(i)
            x,z = [(1,4),(4,4),(4,1),(1,1)][i]
            if machine in ('mechanical_press','mechanical_mixer','spout'):
                stage.put(g,(x,3,z),'create:'+machine)
                stage.put(g,(x,1,z),'create:depot' if machine=='spout' else 'create:basin')
            elif machine=='crushing_wheel':
                for dx in (0,2): stage.put(g,(x+dx,2,z),'create:crushing_wheel[axis=z]')
            else: stage.put(g,(x,1,z),machine)
            stage.step(g,text)
        return stage

    lesson('assay','From Ghostpitch to fuel',workshop(
        ('mechanical_press','In Good Content, sift Ghostpitch for uranium. Press ten nuggets into an assay.'),
        ('crushing_wheel','Crush the assay. Press nine matching portions into each whole isotope.'),
        ('mechanical_mixer','Heat a basin. Mix eight uranium-238 with one uranium-235 to make LEU 235.'),
        ('spout','Fill LEU 235 with oxygen at a spout. Use the oxide in your first solid reactor.')),
        ['uranium_nugget','uranium_assay','uranium_235_portion','uranium_238_portion','leu_235','leu_235_ox'],'fuel start')
    lesson('source','A source for your first core',workshop(
        ('mechanical_mixer','In a heated basin, mix uranium-238 with decay catalyst to get radium dust.'),
        ('minecraft:crafting_table','Combine radium and beryllium dust. Check EMI for the crafting pattern.'),
        ('radium_beryllium_source','Install the source in the wall facing the first fuel cell.')),
        ['radium_beryllium_source','decay_catalyst','radium_dust'],'fuel')
    lesson('forms','Choosing a fuel form',workshop(
        ('spout','Solid fuel: use oxygen for oxide or nitrogen for nitride. Check flux in EMI before switching.'),
        ('mechanical_mixer','For solid zirconium alloy fuel, mix the blend with zirconium dust instead.'),
        ('create:mechanical_crafter','Pebbles: mix with graphite for carbide. Use mechanical crafters for TRISO.'),
        ('mechanical_mixer','Salt: mix the blend with fluorine, then mix the fluoride with FLiBe. Pipe it to vessels.')),
        ['leu_235_ox','leu_235_ni','leu_235_za','leu_235_tr','leu_235_c','fission_fuel_vessel_port'],'fuel')
    lesson('reclaim','Separating spent fuel',workshop(
        ('mechanical_press','Compact nine matching depleted items. Collect the batch and any returned materials.'),
        ('crushing_wheel','Crush the recovery batch. Leave room for several different products.'),
        ('spout','Sort with filters. Strip coated isotopes with water at a spout before reusing them.')),
        ['depleted_leu_235_'+m for m in ('ox','ni','za','tr')]+['leu_235_'+m+'_recovery_batch' for m in ('ox','ni','za','tr')],'fuel')
    lesson('salt_recovery','Recovering the salt carrier',workshop(
        ('mechanical_press','Press 144 mB of spent salt. Return FLiBe to the fuel line and keep the cake.'),
        ('mechanical_press','Press the cake separately. Collect fluorine and move the residue onward.'),
        ('mechanical_mixer','Remelt the residue in a heated basin. Compact it into a recovery batch.'),
        ('crushing_wheel','Crush the batch. Sort the portions and press nine of a kind together.')),
        ['depleted_leu_235_fluoride_cake','depleted_leu_235_residue','leu_235_fluoride_flibe_recovery_batch','fission_fuel_vessel_port'],'fuel')
    # The assay is specific to LEU-235. Use a different solid as the shared
    # forms representative so other oxide items don't point to the assay.
    for base in sorted(set(catalog['blends'])|{'tbu'}):
        if base=='leu_235': continue
        for pattern in ['{}_ni','{}_za','{}_tr','{}_c','{}_ox','depleted_{}_fluoride_cake','depleted_{}_residue',
                        'depleted_{}_ox','depleted_{}_ni','depleted_{}_za','depleted_{}_tr',
                        *['{}_'+m+'_recovery_batch' for m in ('ox','ni','za','tr','fluoride_flibe')]]:
            alias = pattern.format(base)
            assert alias in catalog['items'], alias
            aliases[alias] = 'leu_235_ni' if pattern=='{}_ox' else pattern.format('leu_235')
