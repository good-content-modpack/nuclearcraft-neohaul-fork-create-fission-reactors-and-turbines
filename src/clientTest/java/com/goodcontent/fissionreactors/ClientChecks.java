package com.goodcontent.fissionreactors;

import com.simibubi.create.content.kinetics.crafter.MechanicalCraftingRecipe;
import com.simibubi.create.content.processing.recipe.ProcessingRecipe;
import dev.emi.emi.api.EmiApi;
import dev.emi.emi.api.recipe.EmiRecipeManager;
import dev.emi.emi.api.stack.EmiStack;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Opt-in disposable two-client fixture only. Not part of the runtime JAR. */
@Mod.EventBusSubscriber(modid=BetterNuclearEngineering.ID, value=Dist.CLIENT)
public final class ClientChecks {
    private static final BlockPos PORT=new BlockPos(7,6,3);
    private static boolean ready,clicked,done;
    private static int ticks;

    private static void verifyEmi(Minecraft mc, EmiRecipeManager manager) {
        Catalog.DATA.fuels().forEach((name,fuel)->{
            boolean salt=fuel.family().equals("msr");
            var input=salt?EmiStack.of(Catalog.fluid(name)):EmiStack.of(Catalog.item(name));
            var output=salt?EmiStack.of(Catalog.fluid(fuel.spent())):EmiStack.of(Catalog.item(fuel.spent()));
            var recipe=manager.getRecipe(Catalog.id("/burn/"+name));
            if(recipe==null || !manager.getRecipesByInput(input).contains(recipe) || !manager.getRecipesByOutput(output).contains(recipe)
                    || manager.getWorkstations(recipe.getCategory()).isEmpty()) throw new AssertionError("Missing EMI burn route: "+name);
        });
        int count=0;
        for(var recipe:mc.level.getRecipeManager().getRecipes()) {
            if(!recipe.getId().getNamespace().equals(BetterNuclearEngineering.ID)) continue;
            if(!(recipe instanceof ProcessingRecipe<?> || recipe instanceof MechanicalCraftingRecipe)) continue;
            var display=manager.getRecipe(Catalog.id("/factory/"+recipe.getId().getPath()));
            if(display==null || display.getOutputs().isEmpty() || display.getInputs().isEmpty()) throw new AssertionError("Missing EMI display: "+recipe.getId());
            count++;
        }
        if(count==0) throw new AssertionError("No BNE manufacturing recipes loaded");
        System.out.println("BNE_EMI_OK fuels="+Catalog.DATA.fuels().size()+" manufacturing="+count);
    }

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e) {
        if(done || e.phase!=TickEvent.Phase.END) return;
        var mc=Minecraft.getInstance();
        if(mc.level==null || mc.player==null || mc.gameMode==null) return;
        if(++ticks>2400) throw new AssertionError("Timed out waiting for BNE fixture");
        var port=mc.level.getBlockEntity(PORT);
        if(port==null || !port.getBlockState().is(NuclearContent.plant("fission_fuel_cell_port"))) return;
        var state=port.saveWithoutMetadata().getCompound("zcvase_payload");
        if(!ready) {
            var manager=EmiApi.getRecipeManager();
            if(manager==null || manager.getRecipe(Catalog.id("/burn/leu_233_ni"))==null) return;
            verifyEmi(mc,manager);
            if(!state.contains("Output") || state.getBoolean("Output")) throw new AssertionError("Unexpected initial port mode");
            ready=true;
            System.out.println("BNE_CLIENT_READY");
        }
        if(!clicked && mc.player.getGameProfile().getName().equals("PlantCheck") && mc.level.getBlockState(new BlockPos(4,5,1)).is(Blocks.GOLD_BLOCK)) {
            clicked=true;
            mc.gameMode.useItemOn(mc.player,InteractionHand.MAIN_HAND,new BlockHitResult(PORT.getCenter().add(0,0,-.5),Direction.NORTH,PORT,false));
        }
        if(state.getBoolean("Output")) {
            done=true;
            System.out.println("BNE_SYNC_OK "+mc.player.getGameProfile().getName());
            mc.stop();
        }
    }
}
