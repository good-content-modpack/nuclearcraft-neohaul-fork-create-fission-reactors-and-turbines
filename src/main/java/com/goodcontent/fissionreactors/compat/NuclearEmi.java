package com.goodcontent.fissionreactors.compat;

import com.goodcontent.fissionreactors.BetterNuclearEngineering;
import com.goodcontent.fissionreactors.Catalog;
import com.goodcontent.fissionreactors.ThermalRecipes;
import com.simibubi.create.content.kinetics.crafter.MechanicalCraftingRecipe;
import com.simibubi.create.content.processing.recipe.ProcessingRecipe;
import dev.emi.emi.api.EmiEntrypoint;
import dev.emi.emi.api.EmiPlugin;
import dev.emi.emi.api.EmiRegistry;
import dev.emi.emi.api.recipe.BasicEmiRecipe;
import dev.emi.emi.api.recipe.EmiRecipeCategory;
import dev.emi.emi.api.recipe.EmiInfoRecipe;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.api.widget.WidgetHolder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraftforge.registries.ForgeRegistries;
import java.util.*;

/** Client entry point discovered by EMI. No JEI bridge or server-side client class loading. */
@EmiEntrypoint
public final class NuclearEmi implements EmiPlugin {
    private final Map<String,EmiRecipeCategory> categories=new HashMap<>();
    private EmiRecipeCategory category(EmiRegistry registry,String key,String station) {
        return categories.computeIfAbsent(key,k->{
            var icon=EmiStack.of(Objects.requireNonNull(ForgeRegistries.ITEMS.getValue(station.contains(":")?ResourceLocation.parse(station):Catalog.id(station))));
            var category=new EmiRecipeCategory(Catalog.id(key),icon);
            registry.addCategory(category);registry.addWorkstation(category,icon);return category;
        });
    }
    private static EmiStack stack(String name,boolean fluid,int count) {
        return fluid?EmiStack.of(Catalog.fluid(name),count):EmiStack.of(Catalog.item(name),count);
    }
    @Override public void register(EmiRegistry registry) {
        categories.clear();
        var families=Map.of("sfr","solid_fuel_fission_controller","msr","molten_salt_fission_controller","pbr","pebble_bed_fission_controller");
        Catalog.DATA.fuels().forEach((name,f)->{
            var cat=category(registry,f.family(),families.get(f.family()));
            boolean liquid=f.family().equals("msr");
            var recipe=new Display(cat,"burn/"+name,String.format(Locale.ROOT,"%.2f t | %d H/t | %.0f%%",f.time(),f.heat(),100*f.efficiency()),
                    String.format(Locale.ROOT,"Flux %d +%d | decay %.1f%%",f.criticality(),f.intrinsic(),100*f.decayFactor()),
                    String.format(Locale.ROOT,"%.3g Rad/t | %s",f.radiation(),f.selfPriming()?"self priming":"source"));
            recipe.in(stack(name,liquid,1));recipe.out(stack(f.spent(),liquid,1));registry.addRecipe(recipe);
        });
        Catalog.DATA.irradiation().forEach((name,r)->{
            var recipe=new Display(category(registry,"irradiation","fission_irradiator"),"irradiate/"+name,r.flux()+" neutron flux",String.format(Locale.ROOT,"%.3g Rad",r.radiation()));
            recipe.in(stack(name,false,1));recipe.out(stack(r.result(),false,1));registry.addRecipe(recipe);
        });
        for(var step:ThermalRecipes.FISSION.values()) {
            String family=step.in().endsWith("nak")?"msr":step.in().endsWith("water")?"sfr":"pbr";
            thermal(registry,"cooling_"+family,families.get(family),step,"Reactor coolant");
        }
        thermal(registry,"emergency","fission_emergency_vent",ThermalRecipes.EMERGENCY,"Emergency vent");
        ThermalRecipes.COOL.values().forEach(s->thermal(registry,"tube","heat_exchanger_controller",s,"Hot tube: releases heat"));
        ThermalRecipes.HEAT.values().forEach(s->thermal(registry,"shell","heat_exchanger_controller",s,"Cold shell: needs heat"));
        ThermalRecipes.CONDENSE.values().forEach(s->thermal(registry,"condense","condenser_controller",s,"Ambient cooling"));
        ThermalRecipes.TURBINE.values().forEach(s->thermal(registry,"rotor","turbine_controller",s,"Create shaft | x"+s.give()+" expansion"));
        info(registry,"startup",List.copyOf(families.values()),
                "Put the controller, source and paired ports on casing faces. Keep frames solid. Empty hand toggles an empty port. Supply coolant before priming. Power the source inward along a fuel line. Power the controller to shut down. Continue cooling: stored heat, decay and poison persist.");
        info(registry,"exchange",List.of("heat_exchanger_controller","condenser_controller"),
                "Connect a tube inlet to its outlet with continuous tubes. Supply hot fluid inside. For exchangers, run the cold stream through the surrounding cavity with separate ports. Baffles divide paths. Condensers need only tubes with free surface area.");
        info(registry,"drive",List.of("turbine_controller","create_turbine_rotor_bearing"),
                "Center opposed bearings on square ends. Join with a shaft and matching blades at each depth. Leave corners clear. Place a generating bearing on the outside, facing away. Supply redstone to run. Drain exhaust; avoid prolonged overfeed.");
        info(registry,"protection",List.of("radiation_lining"),
                "Combine one lining and one iron, diamond or netherite armor piece in an anvil. Wear multiple lined pieces. Exposure persists after leaving a contaminated area.");
        for(var r:registry.getRecipeManager().getRecipes()) {
            if(!r.getId().getNamespace().equals(BetterNuclearEngineering.ID)) continue;
            if(r instanceof ProcessingRecipe<?> || r instanceof MechanicalCraftingRecipe) manufacturing(registry,r);
        }
    }
    private void info(EmiRegistry registry,String key,List<String> names,String text) {
        List<EmiIngredient> stacks=new ArrayList<>();
        for(String name:names) stacks.add(stack(name,false,1));
        registry.addRecipe(new EmiInfoRecipe(stacks,List.of(Component.translatableWithFallback("emi.fission_reactors.guide."+key,text)),Catalog.id("/guide/"+key)));
    }
    private void thermal(EmiRegistry registry,String key,String station,ThermalRecipes.Step step,String description) {
        var recipe=new Display(category(registry,key,station),key+"/"+step.in(),description,
                step.fromK()+" → "+step.toK()+" K"+(step.heat()>0?" | "+step.heat()+" H":""));
        recipe.in(stack(step.in(),true,step.take()));recipe.out(stack(step.out(),true,step.give()));registry.addRecipe(recipe);
    }
    private void manufacturing(EmiRegistry registry,Recipe<?> r) {
        String type=Objects.requireNonNull(ForgeRegistries.RECIPE_SERIALIZERS.getKey(r.getSerializer())).getPath();
        String station=switch(type) {
            case "compacting"->"mechanical_press";case "crushing"->"crushing_wheel";case "mixing"->"mechanical_mixer";
            case "filling"->"spout";case "mechanical_crafting"->"mechanical_crafter";default->null;
        };
        if(station==null) return;
        var cat=category(registry,type,"create:"+station);
        String note=switch(type) {
            case "compacting", "mixing" -> {
                String heat = r instanceof ProcessingRecipe<?> process ? switch (process.getRequiredHeat()) {
                    case NONE -> "Basin";
                    case HEATED -> "Heated Basin";
                    case SUPERHEATED -> "Superheated Basin";
                } : "Basin";
                yield heat + (type.equals("mixing") ? " + Mixer" : " + Mechanical Press");
            }
            case "crushing"->"Per batch, independent rolls";
            case "filling"->"Spout";default->"Mechanical Crafters";
        };
        String path=r.getId().getPath();
        if(path.startsWith("mixing/decay/")) {
            var d=Catalog.DATA.decay().get(path.substring(13));
            if(d!=null) note+=String.format(Locale.ROOT," | %.3g Rad",d.radiation());
        }
        var display=new Display(cat,"factory/"+path,note);
        if(r instanceof MechanicalCraftingRecipe shaped) {
            display.columns=shaped.getWidth();
            for(var ingredient:r.getIngredients()) display.in(EmiIngredient.of(ingredient));
            display.out(EmiStack.of(shaped.getResultItem(RegistryAccess.EMPTY)));
        } else if(r instanceof ProcessingRecipe<?> process) {
            for(var ingredient:r.getIngredients()) display.in(EmiIngredient.of(ingredient));
            for(var fluid:process.getFluidIngredients()) display.in(EmiIngredient.of(fluid.getMatchingFluidStacks().stream().map(f->EmiStack.of(f.getFluid(),fluid.getRequiredAmount())).toList(),fluid.getRequiredAmount()));
            for(var output:process.getRollableResults()) display.out(EmiStack.of(output.getStack()).setChance(output.getChance()));
            for(var output:process.getFluidResults()) display.out(EmiStack.of(output.getFluid(),output.getAmount()));
        }
        // Keep the real recipe ID available for other mods. Hide only duplicate displays of this mod's Create recipes.
        registry.removeRecipes(r.getId());registry.addRecipe(display);
    }
    private static final class Display extends BasicEmiRecipe {
        private final String[] text;
        private int columns=4;
        Display(EmiRecipeCategory category,String id,String... text) {
            super(category,Catalog.id("/"+id),160,0);this.text=text;
        }
        void in(EmiIngredient i) { inputs.add(i); }
        void out(EmiStack i) { outputs.add(i); }
        private int rows() { return Math.max((inputs.size()+columns-1)/columns,(outputs.size()+2)/3); }
        private int arrowX() { return columns * 18 + 4; }
        private int outputX() { return arrowX() + 28; }
        @Override public int getDisplayWidth() { return outputX() + 56; }
        @Override public int getDisplayHeight() { return rows()*18+text.length*11+4; }
        @Override public void addWidgets(WidgetHolder w) {
            for(int i=0;i<inputs.size();i++) w.addSlot(inputs.get(i),i%columns*18,i/columns*18);
            w.addFillingArrow(arrowX(),1,1500);
            for(int i=0;i<outputs.size();i++) w.addSlot(outputs.get(i),outputX()+i%3*18,i/3*18).recipeContext(this);
            for(int i=0;i<text.length;i++) w.addText(Component.literal(text[i]),1,rows()*18+3+i*11,0x404040,false);
        }
    }
}
