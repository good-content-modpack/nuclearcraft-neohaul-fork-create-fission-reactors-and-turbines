package com.goodcontent.fissionreactors;

import com.google.gson.JsonParser;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.fluids.spout.FillingBySpout;
import java.io.InputStreamReader;
import com.simibubi.create.content.processing.basin.BasinBlockEntity;
import com.simibubi.create.content.processing.basin.BasinRecipe;
import com.simibubi.create.content.processing.burner.BlazeBurnerBlock;
import com.simibubi.create.content.processing.recipe.ProcessingRecipe;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.items.ItemHandlerHelper;
import java.util.*;
import static net.minecraftforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE;

@GameTestHolder(BetterNuclearEngineering.ID)
@PrefixGameTestTemplate(false)
public final class ManufacturingGameTests {
    private static final BlockPos POS=new BlockPos(3,2,3);
    private static ProcessingRecipe<?> process(GameTestHelper t,String key) {
        return (ProcessingRecipe<?>)t.getLevel().getRecipeManager().byKey(Catalog.id(key)).orElseThrow(()->new IllegalStateException("Not loaded: "+key));
    }
    private static BasinBlockEntity basin(GameTestHelper t) {
        t.setBlock(POS,Blocks.AIR);
        t.setBlock(POS.below(),AllBlocks.BLAZE_BURNER.getDefaultState().setValue(BlazeBurnerBlock.HEAT_LEVEL,BlazeBurnerBlock.HeatLevel.KINDLED));
        t.setBlock(POS,AllBlocks.BASIN.get());
        return (BasinBlockEntity)t.getBlockEntity(POS);
    }
    private static void apply(GameTestHelper t,String name,String input,int n,boolean fluidIn,String itemOut,String fluidOut,int volume) {
        var basin=basin(t);
        var items=basin.getCapability(ForgeCapabilities.ITEM_HANDLER).orElseThrow(IllegalStateException::new);
        var fluids=basin.getCapability(ForgeCapabilities.FLUID_HANDLER).orElseThrow(IllegalStateException::new);
        var recipe=process(t,name);
        if(fluidIn) t.assertTrue(fluids.fill(new FluidStack(Catalog.fluid(input),n),EXECUTE)==n,"Fluid not accepted: "+input);
        else t.assertTrue(ItemHandlerHelper.insertItemStacked(items,new ItemStack(Catalog.item(input),n),false).isEmpty(),"Item not accepted: "+input);
        t.assertTrue(BasinRecipe.match(basin,recipe) && BasinRecipe.apply(basin,recipe),"Failed Basin processing "+name);
        t.assertTrue(!BasinRecipe.match(basin,recipe),"Input reused: "+name);
        if(itemOut!=null) {
            int count=0;
            for(int i=0;i<items.getSlots();i++) {
                var s=items.getStackInSlot(i);
                if(s.is(Catalog.item(itemOut))) count+=items.extractItem(i,64,false).getCount();
            }
            t.assertTrue(count==1,"Missing or duplicate intermediate "+itemOut);
        }
        if(fluidOut!=null) {
            var returned=fluids.drain(Integer.MAX_VALUE,EXECUTE);
            t.assertTrue(returned.getFluid()==Catalog.fluid(fluidOut) && returned.getAmount()==volume,"Incorrect "+fluidOut+" recovery");
        }
        t.assertTrue(fluids.drain(Integer.MAX_VALUE,EXECUTE).isEmpty(),"Unexpected fluid remaining: "+name);
    }
    @GameTest(template="turbine",timeoutTicks=100)
    public static void spoutsSelectAllCoatings(GameTestHelper t) {
        int checked=0;
        for(var fuel:Catalog.DATA.fuels().keySet()) {
            if(!fuel.endsWith("_ni") && !fuel.endsWith("_ox")) continue;
            var pellet=new ItemStack(Catalog.item(fuel.substring(0,fuel.length()-3)));
            var gas=new FluidStack(Catalog.fluid(fuel.endsWith("_ni")?"nitrogen":"oxygen"),1000);
            int required=FillingBySpout.getRequiredAmountForItem(t.getLevel(),pellet,gas);
            t.assertTrue(required==1000,"Spout charge: "+fuel);
            var result=FillingBySpout.fillItem(t.getLevel(),required,pellet,gas);
            t.assertTrue(pellet.isEmpty() && gas.isEmpty() && result.is(Catalog.item(fuel)) && result.getCount()==1,"Wrong coating: "+fuel);
            checked++;
        }
        t.assertTrue(checked==54,"Missing gas coatings");t.succeed();
    }
    @GameTest(template="turbine",timeoutTicks=100)
    public static void createRecovery(GameTestHelper t) {
        var expected=JsonParser.parseReader(new InputStreamReader(Objects.requireNonNull(
                ManufacturingGameTests.class.getResourceAsStream("/nuclear_catalog.json")))).getAsJsonObject().getAsJsonObject("recovery");
        int salt=0,solid=0;
        for(var entry:Catalog.DATA.fuels().entrySet()) {
            String key=entry.getKey(),spent=entry.getValue().spent(),batch=key+"_recovery_batch";
            if(entry.getValue().family().equals("msr")) {
                String base=key.substring(0,key.indexOf("_fluoride"));
                String cake="depleted_"+base+"_fluoride_cake",residue="depleted_"+base+"_residue";
                apply(t,"compacting/"+base+"_carrier",spent,144,true,cake,"flibe",144);
                apply(t,"compacting/"+base+"_fluorine",cake,1,false,residue,"fluorine",1000);
                apply(t,"mixing/"+base+"_remelt",residue,1,false,null,"depleted_"+base,144);
                apply(t,"compacting/"+batch,"depleted_"+base,144,true,batch,null,0);salt++;
            } else {
                apply(t,"compacting/"+batch,spent,9,false,batch,null,0);solid++;
            }
            var wheel=process(t,"crushing/"+batch);
            t.assertTrue(wheel.getIngredients().size()==1 && wheel.getIngredients().get(0).test(new ItemStack(Catalog.item(batch))) &&
                    wheel.getRollableResults().size()==6,"Wheel input/output shape: "+key);
            t.assertTrue(wheel.getRollableResults().stream().allMatch(r->r.getChance()>0 && !r.getStack().isEmpty()),"Lost separation roll");
            var rolls=new ArrayList<>(wheel.getRollableResults());
            var returned=process(t,"compacting/"+batch).getRollableResults();
            rolls.addAll(returned.subList(1,returned.size()));
            for(var product:expected.getAsJsonArray(key)) {
                var row=product.getAsJsonArray();
                String id=row.get(0).getAsString()+(entry.getValue().family().equals("msr")?"_portion":"");
                var roll=rolls.stream().filter(r->r.getStack().is(Catalog.item(id)) && r.getStack().getCount()==row.get(1).getAsInt()
                        && Math.abs(r.getChance()-row.get(2).getAsFloat()/100f)<1e-6).findFirst();
                t.assertTrue(roll.isPresent(),"Missing recovery roll "+key+" → "+id);rolls.remove(roll.orElseThrow());
            }
            t.assertTrue(rolls.isEmpty(),"Extra recovery products: "+key);
        }
        t.assertTrue(salt==27 && solid==108,"Incomplete processing catalogue");t.succeed();
    }
    @GameTest(template="turbine",timeoutTicks=100)
    public static void decayEmitsOnce(GameTestHelper t) {
        var basin=basin(t);
        var recipe=process(t,"mixing/decay/radium_from_238");
        basin.inputInventory.insertItem(0,new ItemStack(Catalog.item("uranium_238")),false);
        basin.inputInventory.insertItem(1,new ItemStack(Catalog.item("decay_catalyst")),false);
        var world=t.getLevel();var pos=basin.getBlockPos();double before=Radiation.ambient(world,pos);
        t.assertTrue(BasinRecipe.match(basin,recipe) && Radiation.ambient(world,pos)==before,"Simulation emitted radiation");
        t.assertTrue(BasinRecipe.apply(basin,recipe),"Decay did not run");
        double increase=Radiation.ambient(world,pos)-before;
        t.assertTrue(Math.abs(increase-Catalog.DATA.decay().get("radium_from_238").radiation())<1e-13,"Wrong operating radiation: "+increase);
        t.succeed();
    }
}
