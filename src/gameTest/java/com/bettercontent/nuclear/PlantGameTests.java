package com.bettercontent.nuclear;

import com.bettercontent.betterindustrialheat.api.ThermalCapabilities;
import com.bettercontent.nuclear.plant.PlantEntity;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.items.IItemHandler;
import java.io.InputStreamReader;
import java.util.*;
import static com.bettercontent.nuclear.TurbineGameTests.port;
import static net.minecraft.core.Direction.*;
import static net.minecraftforge.fluids.capability.IFluidHandler.FluidAction.*;

@GameTestHolder(BetterNuclearEngineering.ID)
@PrefixGameTestTemplate(false)
public final class PlantGameTests {
    private static final BlockPos START=new BlockPos(11,1,2), HX=new BlockPos(2,1,10), COND=new BlockPos(11,1,10);
    private static final JsonObject REF=JsonParser.parseReader(new InputStreamReader(Objects.requireNonNull(
            PlantGameTests.class.getResourceAsStream("/reference/reactor-grids.json")))).getAsJsonObject();
    private static final class Grid {
        final GameTestHelper t;
        final String family;
        final Map<Character,BlockPos> at=new HashMap<>();
        final JsonObject streams;
        Grid(GameTestHelper t,String family) {
            this.t=t;this.family=family;
            var grid=REF.getAsJsonObject("reactors").getAsJsonObject(family);
            streams=grid.getAsJsonObject("streams");
            var palette=REF.getAsJsonObject("common").deepCopy();
            grid.getAsJsonObject("palette").entrySet().forEach(e->palette.add(e.getKey(),e.getValue()));
            int y=0;
            for(var layer:grid.getAsJsonArray("layers")) {
                int z=0;
                for(var row:layer.getAsJsonArray()) {
                    String line=row.getAsString();
                    for(int x=0;x<line.length();x++) {
                        char symbol=line.charAt(x);if(symbol=='.') continue;
                        var pos=START.offset(x,y,z);at.putIfAbsent(symbol,pos);
                        t.setBlock(pos,NuclearContent.plant(palette.get(String.valueOf(symbol)).getAsString().split(":")[1]));
                    }
                    z++;
                }
                y++;
            }
            t.setBlock(at.get('S').west(),Blocks.LEVER.defaultBlockState().setValue(LeverBlock.FACE,AttachFace.WALL).setValue(LeverBlock.FACING,WEST));
        }
        String key(String stream) { return streams.getAsJsonObject(stream).entrySet().iterator().next().getValue().getAsString().split(":")[1]; }
        IFluidHandler tank(char c) { return port(t,at.get(c),c=='I'||c=='O'?NORTH:SOUTH); }
        IItemHandler items(char c) { return t.getBlockEntity(at.get(c)).getCapability(ForgeCapabilities.ITEM_HANDLER,NORTH).orElseThrow(IllegalStateException::new); }
        void fill(int water) {
            t.assertTrue(((PlantEntity)t.getBlockEntity(at.get('C'))).isMachineAssembled(),family+" did not assemble");
            t.useBlock(at.get('O'),t.makeMockPlayer());t.useBlock(at.get('B'),t.makeMockPlayer());
            if(family.equals("msr")) t.assertTrue(tank('I').fill(stack(key("fuel"),200),EXECUTE)==200,"MSR fuel rejected");
            else t.assertTrue(items('I').insertItem(0,new ItemStack(Catalog.item(key("fuel")),4),false).isEmpty(),"Fuel rejected");
            if(water>0) t.assertTrue(tank('A').fill(stack(key("coolant"),water),EXECUTE)==water,"Coolant rejected");
        }
        void prime() { t.useBlock(at.get('S').west(),t.makeMockPlayer()); }
        void trip() { t.setBlock(at.get('C').north(),Blocks.REDSTONE_BLOCK); }
        double burn() {
            var state=t.getBlockEntity(at.get(switch(family){case "sfr"->'F';case "msr"->'V';default->'P';})).saveWithoutMetadata();
            return state.getCompound("zcvase_payload").getCompound("Fuel").getDouble("Elapsed");
        }
    }
    private static FluidStack stack(String name,int n) { return new FluidStack(Catalog.fluid(name),n); }
    private static void buildHx(GameTestHelper t,BlockPos start,boolean condenser) {
        for(int x=0;x<5;x++) for(int y=0;y<4;y++) for(int z=0;z<4;z++) {
            String name;
            if(z==0 && y==2 && x==2) name=condenser?"condenser_controller":"heat_exchanger_controller";
            else if(z==1 && (y==1 || !condenser && y==2) && (x==0 || x==4)) name=x==0?"heat_exchanger_inlet":"heat_exchanger_outlet";
            else if(x==0 || x==4 || y==0 || y==3 || z==0 || z==3) name="heat_exchanger_casing";
            else if(z==1 && y==1) name="copper_heat_exchanger_tube";
            else continue;
            t.setBlock(start.offset(x,y,z),NuclearContent.plant(name));
        }
    }
    private static IFluidHandler hx(GameTestHelper t,BlockPos pos,boolean out,boolean shell) {
        return port(t,pos.offset(out?4:0,shell?2:1,1),out?EAST:WEST);
    }
    private static int pump(GameTestHelper t,IFluidHandler from,IFluidHandler to) {
        var s=from.drain(64000,SIMULATE);if(s.isEmpty()) return 0;
        int n=to.fill(s,SIMULATE);
        t.assertTrue(n>0 && to.fill(from.drain(n,EXECUTE),EXECUTE)==n,"Transfer failed: "+s.getDisplayName().getString());return n;
    }
    private static void cycle(GameTestHelper t,String family) {
        Grid g=new Grid(t,family);TurbineGameTests.build(t);
        boolean salt=family.equals("msr"),gas=family.equals("pbr");
        if(salt || gas) buildHx(t,HX,false);
        if(!gas) buildHx(t,COND,true);
        int[] sent={0},used={0};double[] stopped={0};
        t.runAtTickTime(27,()->{
            g.fill(12000);
            if(salt || gas) hx(t,HX,false,true).fill(stack("water",8000),EXECUTE);
            t.setBlock(new BlockPos(3,3,0),Blocks.REDSTONE_BLOCK);
        });
        t.runAtTickTime(32,()->{t.assertTrue(g.tank('B').getFluidInTank(0).isEmpty(),"Started without a source");g.prime();});
        t.runAtTickTime(42,()->{
            t.assertTrue(g.tank('B').getFluidInTank(0).getFluid()==Catalog.fluid(g.key("hot")),family+" no hot fluid");g.prime();
        });
        for(int tick=43;tick<=145;tick++) t.runAtTickTime(tick,()->{
            var input=port(t,new BlockPos(1,2,2),WEST);
            if(salt) { pump(t,g.tank('B'),hx(t,HX,false,false));sent[0]+=pump(t,hx(t,HX,true,true),input); }
            else sent[0]+=pump(t,g.tank('B'),input);
            used[0]+=pump(t,port(t,new BlockPos(5,2,2),EAST),hx(t,gas?HX:COND,false,false));
        });
        t.runAtTickTime(128,()->{
            var shaft=(KineticBlockEntity)t.getBlockEntity(new BlockPos(7,3,3));
            t.assertTrue(shaft.getSpeed()>0 && !shaft.isOverStressed(),family+" no rotation, sent "+sent[0]);
            t.assertTrue(used[0]>0,"No turbine exhaust");
            var returned=hx(t,gas?HX:COND,true,false).getFluidInTank(0);
            t.assertTrue(returned.getFluid()==Catalog.fluid(gas?"oxygen":"condensate_water"),"Missing cycle return");
            if(salt) {
                t.assertTrue(hx(t,HX,true,false).getFluidInTank(0).getFluid()==Catalog.fluid("nak"),"Lost carrier");
                t.assertTrue(g.tank('O').drain(100,SIMULATE).getFluid()==Catalog.fluid(g.key("spent")),"Missing spent salt");
            }
            g.trip();
        });
        t.runAtTickTime(137,()->stopped[0]=g.burn());
        t.runAtTickTime(155,()->{
            t.assertTrue(g.burn()>0 && g.burn()==stopped[0],"Burn continued after trip");
            t.assertTrue(used[0]==sent[0]*(gas?2:4),"Exhaust balance");
            var recovered=hx(t,gas?HX:COND,true,false).getFluidInTank(0);
            t.assertTrue(recovered.getAmount()==used[0]/(gas?4:16),"Coolant balance");
            t.succeed();
        });
    }
    @GameTest(template="plant",timeoutTicks=180) public static void solidFuelToShaft(GameTestHelper t) { cycle(t,"sfr"); }
    @GameTest(template="plant",timeoutTicks=180) public static void moltenSaltToShaft(GameTestHelper t) { cycle(t,"msr"); }
    @GameTest(template="plant",timeoutTicks=180) public static void pebbleBedToShaft(GameTestHelper t) { cycle(t,"pbr"); }

    @GameTest(template="plant",timeoutTicks=220) public static void undercooledCoreMelts(GameTestHelper t) { failure(t,"sfr",'F'); }
    @GameTest(template="plant",timeoutTicks=220) public static void undercooledVesselsMelt(GameTestHelper t) { failure(t,"msr",'V'); }
    @GameTest(template="plant",timeoutTicks=220) public static void undercooledChamberMelts(GameTestHelper t) { failure(t,"pbr",'P'); }
    private static void failure(GameTestHelper t,String family,char rod) {
        var g=new Grid(t,family);
        t.runAtTickTime(27,()->{
            t.useBlock(g.at.get('O'),t.makeMockPlayer());
            // Two severely undercooled vessels can each consume an entire mB every tick.
            if(rod=='V') t.assertTrue(g.tank('I').fill(stack("hecf_249_fluoride_flibe",200),EXECUTE)==200,"Salt refused");
            else t.assertTrue(g.items('I').insertItem(0,new ItemStack(Catalog.item(rod=='P'?"hecf_249_tr":"hecf_249_ni"),2),false).isEmpty(),"Fuel refused");
            // These charges self-prime; no source lever.
        });
        t.runAtTickTime(55,()->t.assertTrue(g.burn()>0,"Undercooled fixture never started"));
        // The smaller chamber fails earlier. Check destruction before flowing lava refills the breach.
        t.runAtTickTime(rod=='P'?104:rod=='V'?122:153,()->{
            var controller=t.getBlockState(g.at.get('C'));
            var fuel=t.getBlockState(g.at.get(rod));
            t.assertTrue(controller.isAir() && fuel.is(Blocks.LAVA),"Core did not fail destructively: "+controller+" / "+fuel);
            t.assertTrue(Radiation.ambient(t.getLevel(),t.absolutePos(g.at.get('C')))>1,"No contamination on failure");
            t.succeed();
        });
    }

    @GameTest(template="plant",timeoutTicks=5000) public static void solidFuelDepletes(GameTestHelper t) { deplete(t,"sfr",3348,2); }
    @GameTest(template="plant",timeoutTicks=5000) public static void pebbleFuelDepletes(GameTestHelper t) { deplete(t,"pbr",4800,1); }
    private static void deplete(GameTestHelper t,String family,int time,int n) {
        var g=new Grid(t,family);
        t.runAtTickTime(27,()->{g.fill(48000);g.prime();});
        t.runAtTickTime(time,()->t.assertTrue(g.items('O').extractItem(0,64,true).isEmpty(),"Early depletion"));
        t.runAtTickTime(time+50,()->{
            var spent=g.items('O').extractItem(0,64,false);
            t.assertTrue(spent.getCount()==n && spent.is(Catalog.item(g.key("spent"))),"Wrong depleted fuel: "+spent);
            t.assertTrue(g.items('I').getStackInSlot(0).getCount()==4-2*n,"Refill balance");
            if(family.equals("sfr")) {
                t.assertTrue(g.tank('B').getFluidInTank(0).getAmount()==64000,"Steam outlet did not fill");
                t.assertTrue(g.tank('A').getFluidInTank(0).getAmount()==32000,"Blocked outlet continued to consume water");
                g.tank('B').drain(4000,EXECUTE);
            }
            g.trip();
        });
        t.runAtTickTime(time+80,()->{
            t.assertTrue(g.burn()>0,"Second charge missing");
            if(family.equals("sfr")) t.assertTrue(g.tank('B').getFluidInTank(0).getAmount()==64000,"Shutdown cooling did not recover");
            t.succeed();
        });
    }
    @GameTest(template="plant",timeoutTicks=250)
    public static void emergencyVentsProtectChamber(GameTestHelper t) {
        var g=new Grid(t,"pbr");BlockPos inlet=START.offset(1,2,2),outlet=inlet.east();
        t.setBlock(inlet,NuclearContent.plant("fission_emergency_vent"));t.setBlock(outlet,NuclearContent.plant("fission_emergency_vent"));
        t.runAtTickTime(27,()->{
            t.useBlock(outlet,t.makeMockPlayer());t.useBlock(g.at.get('O'),t.makeMockPlayer());
            port(t,inlet,UP).fill(stack("emergency_coolant",6000),EXECUTE);
            g.items('I').insertItem(0,new ItemStack(Catalog.item("hecf_249_tr"),3),false);
        });
        t.runAtTickTime(183,()->{
            t.assertTrue(g.burn()>100,"Emergency cooling failed");
            t.assertTrue(g.items('O').getStackInSlot(0).is(Catalog.item("depleted_hecf_249_tr")),"Undercooling did not shorten fuel life");g.trip();
            var returned=port(t,outlet,UP).drain(64000,EXECUTE);
            t.assertTrue(returned.getFluid()==Catalog.fluid("emergency_coolant_heated") && returned.getAmount()+port(t,inlet,UP).getFluidInTank(0).getAmount()==6000,"Emergency inventory mismatch");
            t.succeed();
        });
    }
    @GameTest(template="plant",timeoutTicks=1350)
    public static void exchangerRequiresBothPaths(GameTestHelper t) {
        buildHx(t,HX,false);
        t.runAtTickTime(28,()->{
            var tube=hx(t,HX,false,false);
            t.assertTrue(tube.fill(stack("water",1),SIMULATE)==0,"Tube accepted shell fluid");
            t.assertTrue(tube.fill(stack("nak_hot",4010),EXECUTE)==4010,"Hot NaK not accepted");
        });
        t.runAtTickTime(35,()->{
            t.assertTrue(hx(t,HX,false,false).getFluidInTank(0).getAmount()==4010,"Tube cooled without shell demand");
            hx(t,HX,false,true).fill(stack("water",16040),EXECUTE);
        });
        t.runAtTickTime(1250,()->{
            var tube=hx(t,HX,false,false);var shell=hx(t,HX,false,true);
            t.assertTrue(hx(t,HX,true,true).getFluidInTank(0).getAmount()==64000,"Shell outlet never filled");
            t.assertTrue(tube.getFluidInTank(0).getAmount()==10 && shell.getFluidInTank(0).getAmount()==40,"Blocked shell consumed an input");
            hx(t,HX,true,true).drain(160,EXECUTE);
        });
        t.runAtTickTime(1263,()->{
            t.assertTrue(hx(t,HX,true,false).getFluidInTank(0).getAmount()==4010 && hx(t,HX,true,true).getFluidInTank(0).getAmount()==64000,"Unblocked heat balance");
            t.succeed();
        });
    }
    @GameTest(template="plant",timeoutTicks=1700)
    public static void irradiationNeedsLiveFlux(GameTestHelper t) {
        // A second three-moderator line points south from the west cell to an irradiator.
        var g=new Grid(t,"sfr");
        for(int z=3;z<=7;z++) for(int y=0;y<=2;y++) for(int x=0;x<7;x++) {
            boolean wall=y!=1 || x==0 || x==6 || z==7;
            var pos=START.offset(x,y,z);
            if(wall) t.setBlock(pos,NuclearContent.plant("fission_reactor_casing"));
            else if(x==1) t.setBlock(pos,NuclearContent.plant(z==6?"fission_irradiator":"heavy_water_moderator"));
            else if(x!=5 || z!=3) t.setBlock(pos,Blocks.AIR);
        }
        var entry=START.offset(1,1,7);var exit=entry.east();
        for(var p:List.of(entry,exit)) t.setBlock(p,NuclearContent.plant("fission_irradiator_port"));
        var cold=START.offset(1,2,2);var hot=cold.east();
        for(var p:List.of(cold,hot)) t.setBlock(p,NuclearContent.plant("fission_emergency_vent"));
        t.runAtTickTime(27,()->{
            for(var p:List.of(exit,hot,g.at.get('O'))) t.useBlock(p,t.makeMockPlayer());
            var feed=t.getBlockEntity(entry).getCapability(ForgeCapabilities.ITEM_HANDLER,SOUTH).orElseThrow(IllegalStateException::new);
            t.assertTrue(feed.insertItem(0,new ItemStack(Catalog.item("thorium_ingot")),false).isEmpty(),"Target rejected");
            port(t,cold,UP).fill(stack("emergency_coolant",10000),EXECUTE);
            g.items('I').insertItem(0,new ItemStack(Catalog.item("leu_235_ox"),2),false);
        });
        t.runAtTickTime(100,g::prime);
        t.runAtTickTime(1500,()->{
            var out=t.getBlockEntity(exit).getCapability(ForgeCapabilities.ITEM_HANDLER,SOUTH).orElseThrow(IllegalStateException::new);
            t.assertTrue(out.extractItem(0,64,true).isEmpty(),"Irradiated without enough flux");
        });
        t.runAtTickTime(1600,()->{
            var out=t.getBlockEntity(exit).getCapability(ForgeCapabilities.ITEM_HANDLER,SOUTH).orElseThrow(IllegalStateException::new);
            var result=out.extractItem(0,64,false);
            t.assertTrue(result.is(Catalog.item("tbp_dust")) && result.getCount()==1,"Irradiation product missing");t.succeed();
        });
    }
    @GameTest(template="plant",timeoutTicks=240)
    public static void shutdownHeatIsFinite(GameTestHelper t) {
        Grid g=new Grid(t,"sfr");var port=START.offset(2,2,2);
        t.setBlock(port,NuclearContent.plant("fission_heat_port"));
        t.runAtTickTime(27,()->{g.fill(0);g.prime();});
        t.runAtTickTime(140,g::trip);
        t.runAtTickTime(145,()->{
            var body=t.getBlockEntity(port).getCapability(ThermalCapabilities.BODY,UP).orElseThrow(IllegalStateException::new);
            double total=body.availableHeatHU();
            t.assertTrue(total>1000 && body.insertHeatHU(100,false)==0,"Heat port not output-only");
            t.assertTrue(body.extractHeatHU(total,true)==total && body.availableHeatHU()==total,"Simulation mutated heat");
            t.assertTrue(body.extractHeatHU(total,false)==total && body.extractHeatHU(1,false)==0,"Double debit");
            t.runAtTickTime(170,()->{
                t.assertTrue(body.availableHeatHU()>0 && body.availableHeatHU()<64,"Missing residual heat or still fissioning");
                t.setBlock(START,Blocks.AIR);
            });
            t.runAtTickTime(199,()->{
                t.assertTrue(body.extractHeatHU(1,false)==0,"Detached port leaked heat");t.setBlock(START,NuclearContent.plant("fission_reactor_casing"));
            });
            t.runAtTickTime(226,()->{
                t.assertTrue(g.burn()>0,"Lost partial charge");
                t.assertTrue(g.tank('B').getFluidInTank(0).isEmpty(),"Exported heat was also used for steam");t.succeed();
            });
        });
    }
}
