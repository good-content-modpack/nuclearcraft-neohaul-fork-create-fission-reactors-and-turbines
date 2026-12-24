package com.goodcontent.fissionreactors.plant;

import com.goodcontent.fissionreactors.Catalog;
import com.goodcontent.fissionreactors.ThermalRecipes;
import com.goodcontent.fissionreactors.ThermalRecipes.Step;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.templates.FluidTank;
import java.util.*;
import static net.minecraftforge.fluids.capability.IFluidHandler.FluidAction.*;

/** Tube/shell paths, including bends and baffles. Geometry is flood-filled only on formation. */
final class Exchanger {
    private final PlantController machine;
    private final boolean condenser;
    private final List<Path> paths=new ArrayList<>();
    private final Map<PlantEntity,Path> inlets=new HashMap<>();
    private final List<Contact> contacts=new ArrayList<>();
    private double transferred;
    private static final class Path {
        final boolean tube;
        final Set<BlockPos> cells=new HashSet<>();
        PlantEntity in,out;
        double surface;
        Path(boolean tube) { this.tube=tube; }
        Step recipe(Map<String,Step> recipes) { return recipes.get(Catalog.key(in.tank.getFluid().getFluid())); }
        int limit(Step step) {
            if(step==null || !out.tank.isEmpty() && !step.out().equals(Catalog.key(out.tank.getFluid().getFluid()))) return 0;
            return Math.min(in.tank.getFluidAmount()/step.take(),out.tank.getSpace()/step.give());
        }
        void convert(Step step,int n) {
            if(n==0) return;
            in.tank.drain(n*step.take(),EXECUTE);
            out.tank.fill(new FluidStack(Catalog.fluid(step.out()),n*step.give()),EXECUTE);
        }
        int rise() { return Integer.signum(out.getBlockPos().getY()-in.getBlockPos().getY()); }
    }
    private record Contact(Path hot,Path cold,double area) {}
    Exchanger(PlantController machine,boolean condenser) { this.machine=machine;this.condenser=condenser; }
    private boolean tube(BlockPos p) { var tile=machine.parts.get(p);return tile!=null && tile.role.equals("tube"); }
    private BlockPos start(PlantEntity p) { return p.getBlockPos().relative(p.getOutwardDirection().orElseThrow().getOpposite()); }
    boolean assemble() {
        Map<BlockPos,Path> owner=new HashMap<>();
        for(var inlet:machine.all("inlet")) {
            BlockPos entry=start(inlet);
            Path path=new Path(tube(entry));
            if(owner.containsKey(entry) || condenser && !path.tube) return false;
            path.in=inlet;
            var queue=new ArrayDeque<BlockPos>();queue.add(entry);
            while(!queue.isEmpty()) {
                var p=queue.remove();
                if(!machine.inside(p) || (path.tube?!tube(p):machine.parts.containsKey(p)) || !path.cells.add(p)) continue;
                owner.put(p,path);
                for(var direction:Direction.values()) queue.add(p.relative(direction));
            }
            if(path.cells.isEmpty()) return false;
            paths.add(path);inlets.put(inlet,path);
        }
        for(var out:machine.all("outlet")) {
            Path path=owner.get(start(out));
            if(path==null || path.out!=null) return false;
            path.out=out;
        }
        if(paths.isEmpty() || paths.stream().anyMatch(p->p.out==null)) return false;
        Map<Path,Map<Path,Double>> area=new LinkedHashMap<>();
        for(var tube:machine.all("tube")) {
            Path hot=owner.get(tube.getBlockPos());
            if(hot==null) return false;
            double conductance=switch(tube.part.material()) {case "copper" -> 1;case "hard_carbon" -> 1.25;default -> 1.5;};
            for(var dir:Direction.values()) {
                var pos=tube.getBlockPos().relative(dir);
                if(machine.parts.containsKey(pos)) continue;
                hot.surface+=conductance;
                if(owner.containsKey(pos)) area.computeIfAbsent(hot,k->new LinkedHashMap<>()).merge(owner.get(pos),conductance,Double::sum);
            }
        }
        area.forEach((hot,neighbors)->neighbors.forEach((cold,a)->contacts.add(new Contact(hot,cold,a))));
        if(condenser) return paths.stream().allMatch(p->p.surface>0);
        return paths.stream().allMatch(p->contacts.stream().anyMatch(c->c.hot==p || c.cold==p));
    }
    boolean accepts(PlantEntity inlet,String key) {
        Path p=inlets.get(inlet);
        return p!=null && (condenser?ThermalRecipes.CONDENSE:p.tube?ThermalRecipes.COOL:ThermalRecipes.HEAT).containsKey(key);
    }
    String status() { return (condenser?"Condenser":"Heat exchanger")+" | "+paths.size()+" flow paths | "+Math.round(transferred)+" H/t"; }
    void tick() {
        transferred=0;
        if(condenser) {
            for(Path p:paths) {
                Step s=p.recipe(ThermalRecipes.CONDENSE);
                if(s==null) continue;
                int n=Math.min(p.limit(s),(int)(p.surface*(s.fromK()-300)*(p.rise()<0?2:1)/s.heat()));
                p.convert(s,n);transferred+=n*s.heat();
            }
            return;
        }
        for(var contact:contacts) {
            Path tube=contact.hot,shell=contact.cold;
            Step hot=tube.recipe(ThermalRecipes.COOL),cold=shell.recipe(ThermalRecipes.HEAT);
            if(hot==null || cold==null || hot.fromK()<cold.toK() || hot.toK()<cold.fromK()) continue;
            double delta=(hot.fromK()-cold.toK()+hot.toK()-cold.fromK())/2.0;
            double conductance=contact.area*Math.max(1,delta)*(shell.rise()>0?1.5:1);
            // Store only paid heat in the controller. Fractional batches survive a blocked shell or restart.
            double available=machine.control.heat;
            int demand=shell.limit(cold);
            if(demand==0) continue;
            int n=(int)Math.min(tube.limit(hot),Math.ceil(Math.max(0,Math.min(conductance,demand*cold.heat())-available)/hot.heat()));
            int m=(int)Math.min(demand,Math.min(available+n*hot.heat(),Math.max(cold.heat(),conductance))/cold.heat());
            if(n+m==0) continue;
            tube.convert(hot,n);shell.convert(cold,m);
            machine.control.heat=available+n*hot.heat()-m*cold.heat();
            machine.control.setChanged();transferred+=m*cold.heat();
        }
    }
}
