package com.goodcontent.fissionreactors.plant;

import com.goodcontent.fissionreactors.Catalog;
import com.goodcontent.fissionreactors.Radiation;
import com.goodcontent.fissionreactors.ThermalRecipes;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.items.ItemHandlerHelper;
import java.util.*;
import static net.minecraftforge.fluids.capability.IFluidHandler.FluidAction.*;

/** Server-only fuel escrow, cluster heat balance and shared output. No tick-time world scans. */
final class Reactor {
    private final PlantController machine;
    private final CoreGeometry geometry;
    private final List<Cluster> clusters=new ArrayList<>();
    private final Map<String,Integer> rates=new LinkedHashMap<>();
    private int running;
    private double heating,decay,cooling,sparsity;
    private static final class Cluster {
        final List<PlantEntity> parts=new ArrayList<>();
        final Map<String,Integer> sinks=new LinkedHashMap<>();
        final List<FuelState> burning=new ArrayList<>();
        boolean connected;
    }
    Reactor(PlantController machine) {
        this.machine=machine;geometry=new CoreGeometry(machine);
    }
    String status() {
        return String.format(Locale.ROOT,"%d/%d active | %.1f H/t (%.2f decay) | %.0f cooling | %.0f / %.0f HU",
                running,machine.all("fuel").size(),heating,decay,cooling,machine.control.heat,machine.capacity);
    }
    private void rebuild() {
        clusters.clear();
        var pool=new LinkedHashSet<PlantEntity>();
        for(String role:List.of("fuel","conductor","shield","irradiator")) pool.addAll(machine.all(role));
        pool.addAll(geometry.cooling);
        for(var start:new ArrayList<>(pool)) if(pool.remove(start)) {
            var c=new Cluster();clusters.add(c);c.parts.add(start);
            for(int i=0;i<c.parts.size();i++) {
                var p=c.parts.get(i);
                if(p.rod!=null && p.rod.running) c.burning.add(p.rod);
                if(p.role.equals("cooling")) {
                    var rule=Catalog.DATA.cooling().get(p.name);
                    c.sinks.merge(rule.coolant(),rule.rate(),Integer::sum);
                }
                for(var d:Direction.values()) {
                    var near=machine.parts.get(p.getBlockPos().relative(d));
                    if(near==null) continue;
                    if(!near.part.interior()) c.connected=true;
                    if(pool.remove(near)) c.parts.add(near);
                }
            }
        }
        sparsity=geometry.sparsity(clusters.stream().filter(c->c.connected).mapToInt(c->c.parts.size()).sum());
    }
    private void feed(PlantEntity p,boolean stop) {
        var rod=p.rod;
        if(rod.spent()) {
            if(!export("fuel_port",rod.fuel.spent())) return;
            rod.elapsed-=rod.fuel.time();rod.charge("");p.setChanged();geometry.invalidate();
        }
        if(rod.fuel==null && !stop) {
            String fuel=take("fuel_port");
            if(!fuel.isEmpty()) { rod.charge(fuel);p.setChanged();geometry.invalidate(); }
        }
    }
    private String take(String role) {
        for(var port:machine.all(role)) if(!port.output) {
            if(port.tank!=null) {
                if(!port.tank.isEmpty()) return Catalog.key(port.tank.drain(1,EXECUTE).getFluid());
            } else for(int i=0;i<port.items.getSlots();i++) if(!port.items.getStackInSlot(i).isEmpty())
                return Catalog.key(port.items.extractItem(i,1,false).getItem());
        }
        return "";
    }
    private boolean export(String role,String key) {
        for(var port:machine.all(role)) if(port.output) {
            if(port.tank!=null) {
                if(port.tank.fill(new FluidStack(Catalog.fluid(key),1),EXECUTE)==1) return true;
            } else if(ItemHandlerHelper.insertItemStacked(port.items,new ItemStack(Catalog.item(key)),false).isEmpty()) return true;
        }
        return false;
    }
    private double irradiate(PlantEntity p) {
        int flux=geometry.irradiation.getOrDefault(p,0);
        if(p.target.isEmpty() && flux>0) p.target=take("irradiator_port");
        var process=Catalog.DATA.irradiation().get(p.target);
        if(process==null) return 0;
        double emission=0;
        if(p.irradiation<process.flux() && flux>0) {
            p.irradiation+=flux;emission=process.radiation()*flux/process.flux();p.setChanged();
        }
        if(p.irradiation>=process.flux() && export("irradiator_port",process.result())) {
            p.target="";p.irradiation=0;p.setChanged();
        }
        return emission;
    }
    void tick(boolean stop) {
        for(var p:machine.all("fuel")) feed(p,stop);
        if(geometry.update(stop)) rebuild();
        running=0;heating=decay=cooling=0;rates.clear();
        double emission=0;
        var core=machine.control;
        double before=core.heat;
        for(var c:clusters) {
            double raw=0,effective=0,stored=0,residualHeat=0;
            for(var p:c.parts) {
                stored+=p.heat;
                if(p.rod!=null) {
                    var rod=p.rod;
                    if(rod.running) {
                        running++;
                        double heat=rod.fuel.heat()*geometry.multipliers.getOrDefault(p,0);
                        raw+=heat;effective+=heat*rod.fuel.efficiency()*geometry.effectiveness(p);
                        emission+=rod.fuel.radiation();
                    }
                    if(rod.running || rod.decay+rod.iodine+rod.poison>0) {
                        long old=Math.round(rod.threshold());boolean hadHeat=rod.decay>0;
                        rod.advance();p.setChanged();
                        if(old!=Math.round(rod.threshold()) || hadHeat && rod.decay==0 || rod.running && rod.spent()) geometry.invalidate();
                        residualHeat+=rod.afterheat();
                    }
                } else if(p.role.equals("shield")) {
                    boolean boron=p.name.startsWith("boron");
                    double heat=geometry.shieldFlux.getOrDefault(p,0)*(boron?5:10);
                    raw+=heat;effective+=heat*(boron?.5:.75);
                } else if(p.role.equals("irradiator")) emission+=irradiate(p);
            }
            decay+=residualHeat;
            heating+=raw+residualHeat;
            int rate=0;
            if(c.connected) for(var e:c.sinks.entrySet()) {
                rate+=e.getValue();rates.merge(e.getKey(),e.getValue(),Integer::sum);
            }
            cooling+=rate;
            // Neohaul penalizes excess cooling in useful output and inadequate cooling in fuel life.
            // Decay heat must still be removed in full, independent of those operating penalties.
            if(rate>0) effective*=Math.min(1,(raw+10)/rate);
            effective=effective*sparsity+residualHeat;
            if(raw>rate+10) for(var rod:c.burning) {
                rod.elapsed=Math.min(rod.fuel.time(),rod.elapsed+raw/(rate+10)-1);
                if(rod.spent()) geometry.invalidate();
            }
            raw+=residualHeat;
            // Cluster-local excess cannot be siphoned by a thermal port. Only useful heat transported
            // through a valid, casing-connected cooling path reaches the common coolant buffer.
            double carried=Math.min(raw+stored,rate);
            double useful=raw==0?carried:Math.min(raw,carried)*effective/raw+Math.max(0,carried-raw);
            core.heat+=useful;
            double excess=stored+raw-carried;
            if(excess>0 || stored>0) {
                excess=emergency(excess);
                if(excess>=32000.0*c.parts.size()) { melt(c.parts);return; }
                for(var p:c.parts) { p.heat=excess/c.parts.size();p.setChanged(); }
            }
        }
        if(emission>0) Radiation.release(core.getLevel(),core.getBlockPos(),emission);
        if(core.heat>0) {
            for(var e:rates.entrySet()) {
                String key=e.getKey();
                if(key.isEmpty()) {
                    for(String water:List.of("water","preheated_water")) core.heat-=exchange("vent",ThermalRecipes.FISSION.get(water),core.heat);
                } else {
                    var step=ThermalRecipes.FISSION.get(key);
                    core.heat-=exchange("coolant_port",step,Math.min(core.heat,Math.max(step.heat(),e.getValue()*2.0)));
                }
            }
            if(stop || core.heat>machine.capacity*.8) core.heat=emergency(core.heat);
        }
        if(core.heat>=machine.capacity) { melt(machine.all("fuel"));return; }
        if(core.heat!=before) core.setChanged();
    }
    private double emergency(double heat) { return heat-exchange("emergency",ThermalRecipes.EMERGENCY,heat); }
    private double exchange(String role,ThermalRecipes.Step s,double heat) {
        int wanted=(int)(heat/s.heat());if(wanted==0) return 0;
        int remaining=wanted;
        for(var in:machine.all(role)) if(!in.output && !in.tank.isEmpty() && Catalog.key(in.tank.getFluid().getFluid()).equals(s.in())) {
            for(var out:machine.all(role)) if(out.output && out.part.material().equals(in.part.material())) {
                int batch=Math.min(remaining,Math.min(in.tank.getFluidAmount()/s.take(),out.tank.getSpace()/s.give()));
                if(batch<=0) continue;
                var product=new FluidStack(Catalog.fluid(s.out()),batch*s.give());
                if(out.tank.fill(product,SIMULATE)!=product.getAmount()) continue;
                in.tank.drain(batch*s.take(),EXECUTE);out.tank.fill(product,EXECUTE);remaining-=batch;
                if(remaining==0) return wanted*s.heat();
            }
        }
        return (wanted-remaining)*s.heat();
    }
    private void melt(List<PlantEntity> affected) {
        var world=machine.control.getLevel();var pos=machine.control.getBlockPos();
        var victims=new ArrayList<>(affected);
        Radiation.release(world,pos,1000.0*victims.size());
        for(var p:victims) world.setBlockAndUpdate(p.getBlockPos(),Blocks.LAVA.defaultBlockState());
        world.destroyBlock(pos,false);
    }
}
