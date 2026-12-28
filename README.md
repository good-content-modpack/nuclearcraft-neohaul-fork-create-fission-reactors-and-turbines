# NuclearCraft Neohaul (fork): Create Fission Reactors & Turbines

Forge 47.4.29 · Minecraft 1.20.1 · Java 17. A selective Neohaul port for Good Content. Solid, liquid and pebble fuel run separate reactor families. Heat serves native coolant loops or Heat Pipes & Coolant Loops; turbines produce Create rotation only. Nothing here installs the mod into Good Content.

## Build and test

Build Heat Pipes & Coolant Loops first. Its `create-heat-pipes-and-coolant-loops-0.1.0.jar` is read from `../create-heat-pipes-and-coolant-loops/build/libs/`, or exclusively from `BC_CUSTOM_MOD_JAR_DIR` if set. Create 6.0.8 (slim build 289) and ZeroCore 2 (1.20.1-2.1.47, CurseForge file 5850671) are required on both sides, as is Heat Pipes & Coolant Loops. Power Grid 0.6.2 and Architectury are **test** dependencies, not dependencies of the turbine. Industrial Heat's GameTest discovery also needs PneumaticCraft 6.0.23.

```sh
./gradlew check                       # recipe audit, unit tests and GameTest/client probe compilation
./gradlew runGameTestServer           # disposable server under run/gameTestServer
./gradlew stageRuntimeJar             # reobfuscated build/libs/nuclearcraft-neohaul-fork-create-fission-reactors-and-turbines-0.1.0.jar
```

Python 3.10+ generates the resources from the checked-in catalogue. `python3 tools/import_neohaul.py /path/to/pinned/checkout` refreshes the imported data; it is not needed to build. EMI 1.1.24 is a client integration, not a server requirement. Standard Create recipes do the processing. One observer on successful Create Basin operations accounts for radiation from the 87 decay recipes, not simulations or failed operations.

`src/gameTest/resources/reference/reactor-grids.json` retains the original planner inputs in upstream names. `PlantGameTests` remaps and builds these grids, uses normal port interactions, supplies real fuel, toggles a lever and transfers fluids through capabilities. No validation flags, inventory NBT or artificial rotation are injected. The cycle tests use a transfer helper; separate routes exercise a real hopper and a motor-driven Create pump, pipe and tank. The runtime JAR excludes tests and templates.

## Ponder guide

Open **Getting started** in the Ponder Index, or hold the Ponder key over a reactor controller. Each family reuses one layout for construction, port setup, startup, shutdown and a plant tour. Tours are flow diagrams: supply your own powered pumps, pipes, drains and controls. The cooling categories show a starter example for each family. Open its family tag to compare all materials. Each placement card shows the **immediate** neighbors; prerequisite cooling blocks must also satisfy their own rules. Use EMI for exact recipes and fuel requirements.

`tools/ponder.py` reads the GameTest grids and generates vanilla structure NBT, ordered lessons, category membership and English captions in the normal resource task. `tools/ponder_workshop.py` covers material processing. `compat/PlantPonder.java` registers the lessons only on clients. `PlantPonderTest` checks reachability, component coverage and caption targets, not visual legibility or operating safety.

For visual checks, use a disposable [Ponder Harness](https://github.com/good-content-modpack/ponder-harness) checkout with its Forge dependency changed to this mod's required **47.4.29**. Preview the reobfuscated mod with Heat Pipes, Create slim, Registrate, ZeroCore, MixinExtras and PneumaticCraft. Example: `-Pitem=fission_reactors:solid_fuel_fission_controller -Pscene=fission_reactors:sfr_build -Pticks=35,145,250,360,465,565,670,805,925,1020`. Also check that opening that controller from Getting started, Safety & shutdown and Plant tours lands on construction, shutdown and the tour respectively. Single-scene captures bypass these routes.

## Building a plant

Leave space between machines. Build a closed rectangular shell 3–26 blocks on each axis, with casing-only edges and corners. Place a single matching controller and ports on flat faces. All three examples below use solid casing floors and roofs with **one middle layer**. Rows run north to south. Allow up to 20 ticks for ZeroCore. Use an empty hand on the controller for status, or on an empty reactor port to switch between input and output. Pipes and funnels attach to outward faces.

```text
Solid 7×3×5    Salt 7×3×5    Pebble 6×3×5
#I#C#O#        #I#C#O#       #IC#O#
#WK.KW#        #H...H#       #G...#
SFMMMF#        SVMMMV#       SPMMR#
#W...W#        #H...H#       #G...#
#A###B#        #A###B#       #A##B#
```

`#` reactor casing, `.` air, `C` controller, `I/O` fresh/spent fuel ports, `A/B` cold/hot ports, `M` heavy water moderator, `S` source aimed inward. Set **O and B to output before loading**. Keep both drained.

| Family | Interior and source | Fuel | Cooling and shaft route |
|---|---|---|---|
| Solid | F cell, W water sink, K copper sink; radium-beryllium | LEU-233 nitride | Vents: water → high-pressure steam → turbine → exhaust → condenser |
| Salt | V vessel, H standard heater; radium-beryllium | LEU-235 fluoride FLiBe | Standard heater ports: NaK → hot NaK → exchanger tube. Return NaK. Water on shell side → high-pressure steam → turbine |
| Pebble | P chamber, G oxygen cooler, R beryllium-carbon reflector; polonium-beryllium | LEU-235 TRISO | Oxygen cooler ports: oxygen → hot oxygen → turbine → oxygen exhaust → exchanger tube → oxygen. Supply water on shell side |

Prime by powering the west source. The lever is **not a shutdown switch**: a critical reactor sustains itself. Power the fission controller or its redstone port to trip. The source manager powers sources; the shield manager closes shielded neutron lines. Moderator lines reach four blocks (two to a reflector). Place an irradiator at a line end with its own pair of item ports. Adjacent vessels and chambers share flux in bunches. Cooling tooltips give the placement rules. Connected cooling transports heat; overcooling lowers efficiency, undercooling shortens fuel life, and isolated or overloaded clusters accumulate heat. An outward heat port extracts from the shared buffer only, with no insertion or double spending.

**Keep coolant flowing after shutdown.** Stored heat, partial charges, decay, iodine and poison persist. Emergency vent pairs use emergency coolant and require space for heated coolant. A full buffer or overheated cluster destroys the controller and replaces affected components with lava. Reactors, decay processing and exposed materials contaminate the area. Inspect ambient exposure at a fission monitor. Fit radiation lining to existing iron, diamond or netherite armor at an anvil. Shielding reduces dose; it does not clean up contamination. Do not dismantle hot or loaded machinery as a storage method.

### Exchanger and condenser

A tested 5×4×4 layout uses three connected copper tubes along X at local y=1,z=1 and inlet/outlet on the two end faces at x=0,4. Put the controller at x=2,y=2,z=0. For a heat exchanger, put another inlet/outlet pair directly above the tube ports at y=2 for the surrounding cold fluid. Leave interior space for shell flow. Baffles partition paths; each connected path needs its own inlet and outlet. For a condenser, omit the shell pair and leave open space around the tubes. A powered controller pauses transfer. Every 16 mB of turbine exhaust condenses to 1 mB of condensate. Warm condensate to preheated water in a separate exchanger before reuse. To recover fluid remaining in an assembled exchanger or condenser inlet, use a compatible fluid container on its outside face. Small remainders require a container that accepts partial fills; pipes still treat the port as an inlet.

### Fuel manufacturing

When installed with the pack integration, Ghostpitch and Embercrown deliver uranium and thorium nuggets. Fresh worlds only: small chunks melt to 1 mB, full chunks to 10 mB and processed chunks yield 20 or 40 mB. The mod owns both molten metals and their 10/90/810 mB stock. No additional deposits are generated. The Lineage integration supplies graphite and cooling minerals from crushed natural stone using Brass Mesh; without the pack’s crushed linings and Create Sifting, these mineral inputs need an external provider. Search EMI for a desired fuel and follow its inputs. An initial uranium assay supplies portions for uranium-238 and uranium-235. The decay catalyst route supplies radium. In the pack, cast the thorium irradiation target from 90 mB of molten thorium rather than cold-packing nuggets. LEU-235 oxide can use the solid layout before irradiation products are available. Further irradiation and recovery unlock additional isotopes.

Each of 27 fuel identities has oxide, nitride, zirconium alloy, TRISO and fluoride FLiBe forms. Compact nine matching depleted items for a single separation batch and any fabrication returns. For salt, press 144 mB of spent salt to return FLiBe and a cake, then press the cake to recover fluorine. Remelt the residue and cast one solid batch. Each stage has at most one fluid output to prevent two outputs competing for a single free tank. Use Crushing Wheels and filters for the six separation rolls. A nuclear portion represents 16 mB of a 144 mB batch, **not** 16 mB of ordinary metallurgical stock. No conversion from nuclear fluids to 90 mB stock is provided.

## Turbine fixture

Each 5×5 layer is viewed from above, north at the top, west on the left. The inlet and outlet are on opposing end faces. The middle three slices along the shaft are uniform steel stages. The four clear corners of each stage must be air.

```text
bottom  +1     +2     +3     top
#####   #####  ##C##  #####  #####
#####   I...O  #BBB#  #...#  #####
#####   #BBB#  RSSSR  #BBB#  #####
#####   #...#  #BBB#  #...#  #####
#####   #####  #####  #####  #####
```

`#` casing · `.` air · `C` controller · `I` inlet · `O` outlet · `R` rotor bearing · `S` rotor shaft · `B` steel blade.

1. Place a generating turbine bearing just east of the east rotor bearing, facing east. Attach a Create shaft to it. ZeroCore batches structure changes over 20 ticks. Use the controller with an empty hand for status.
2. Feed `fission_reactors:high_pressure_steam` into the west inlet. Drain `fission_reactors:exhaust_steam` from the east outlet. The solid-fuel and salt plants above supply this steam.
3. Power the controller with redstone from the north. Each mB consumed produces four mB of exhaust. Insufficient exhaust space or loss of redstone stops intake and the rotor coasts. Disassembly cuts shaft drive. Sustained overfeed can break the bearings.

The mechanical port retains stage expansion, zero-coil inertia, bearing tension and averaged, shared shaft speed. Expansion losses affect RPM rather than a separate electrical branch. Electricity is generated only by downstream machinery. The Power Grid test uses a real clutch, induction rotor, winding, commutator, device connector and field wires. It checks rotor motion, voltage and current. A second circuit checks positive finite power across a wired external resistor at ticks 70, 90 and 110. This is not a long-duration load test.

## Two-client regression fixture

`-PclientChecks` adds `src/clientTest` to `runClient` only. Use two separate working directories and a disposable loopback server, never an existing save. Launch development clients named `PlantCheck` and `CheckTwo` with `--quickPlayMultiplayer` pointing to that server. The probe performs a real interaction and closes the client on success.

1. Build the reference `sfr` grid with its lower northwest corner at `(2,5,3)`. Leave `(7,6,3)` empty and in input mode. Keep `(4,5,1)` air and provide a solid platform at Y=4 in front of the controller.
2. Wait for **both** consoles to print `BNE_EMI_OK` and `BNE_CLIENT_READY`. The probe checks fresh-input and spent-output lookup plus a workstation for every fuel, and a display with inputs and outputs for every loaded BNE Create manufacturing recipe.
3. Put `PlantCheck` at `(7.5,5,0.5)` and `CheckTwo` at `(6.5,5,0.5)` with empty hands. Once stationary, set `(4,5,1)` to a gold block. Only `PlantCheck` clicks the port. Require `BNE_SYNC_OK` from **both** clients and `data get block 7 6 3 zcvase_payload.Output` equal to `1b` on the server. A timeout, crash or missing marker is a failure.

## Dedicated persistence check

Use a fresh flat test world. Place the `sfr`, `pbr` and `msr` reference grids with lower northwest corners at `(509,5,510)`, `(541,5,510)` and `(573,5,510)` and the 5³ turbine at `(606,5,510)`. Each crosses chunk boundaries. Feed six items to each solid input with hoppers. For this **persistence-only** fixture, seed 500 mB in the salt port and 120,000 mB in the turbine inlet via NBT. Set the salt spent port to output. Briefly run the machines, then trip all three reactors and cut turbine power **before** reading the two tanks, so they are sampled on the same balance.

Record charge IDs, elapsed burn, remaining input inventories and both turbine fluids. Require positive stored heat and `4 × inlet + exhaust = 480000` with both tanks nonempty. Flush the save, remove all force-load tickets, verify every fixture chunk is absent with `execute unless loaded`, reload and compare. Repeat after a clean server stop and restart. Burn progress and inventories must match while tripped, not accumulated decay heat. Resume briefly, stop flow and verify that every machine advanced and the fluid balance still holds. Check the dimension's radiation save for finite positive fields before and after restart.

## Validation boundaries

Local checks cover all three fuel-to-shaft layouts, depletion, shutdown, emergency cooling, destructive failure, irradiation, thermal extraction, recovery through Create's Basin API and downstream rotation. The recipe audit checks prerequisites **assuming external stock and tags exist**, as well as batch quantities and individual chance rolls. A disposable dedicated-server check exercised a hopper-fed solid reactor spanning four chunks. With the reactor tripped, unloading all four chunks, reloading them and restarting the server preserved fuel progress and inventory while decay heat and poisoning continued on loaded ticks. Removing the trip resumed the burn. Two development clients joined a local server, loaded EMI and observed a blocked solid reactor resume when a player switched the spent port to output. These are preparation checks, not friends’ playtest results.

They do not qualify a full pack, every physical factory arrangement, unattended long-duration operation, or client synchronization across all layouts and chunk boundaries. Use fresh disposable worlds for integration. Preserve previous distributions and untouched saves for rollback. Production costs and pacing are deliberately unbalanced.

## Source and notices

The reactors, cooling rules, decay and radiation calculations, fuel and recovery data, `TurbineLogic`, Create bearing and thermal cycles are adapted from [NuclearCraft Neohaul](https://github.com/nathanrreed/Nuclearcraft-Neohaul/tree/a2b4bb75bd1ce0d5c60ad5a92508bc0d1e758009), with [NuclearCraft: Overhauled](https://github.com/tomdodd4598/NuclearCraft/tree/ef28c65e7e47f21ec9b23793f2ded639a54828ab) as reference. Their MIT notices and the original multiblock notice ship in `META-INF/licenses`. Neohaul's repository license and Modrinth listing say MIT, while its build metadata says All Rights Reserved. No Neohaul binary or art is bundled. The textures are original. ZeroCore is an external dependency, not vendored code.
