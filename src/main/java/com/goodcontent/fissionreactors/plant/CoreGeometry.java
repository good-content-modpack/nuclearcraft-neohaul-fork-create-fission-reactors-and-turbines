package com.goodcontent.fissionreactors.plant;

import com.goodcontent.fissionreactors.Catalog;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import java.util.*;

/** Moderator lines and fuel bunches are geometric. Only changes in priming, fuel or criticality
 * require a fresh propagation. A source starts a search; it cannot sustain a subcritical line. */
final class CoreGeometry {
    private static final Direction[] SIDES=Direction.values();
    private record Line(PlantEntity origin,PlantEntity target,int flux,double efficiency,List<PlantEntity> path) {}
    private record Source(PlantEntity tile,Bunch target,double efficiency) {}
    private static final class Bunch {
        final List<PlantEntity> rods=new ArrayList<>();
        final List<Line> lines=new ArrayList<>();
        int surface,multiplier,flux,primes;
        double quality;
        boolean emitting, fueled, selfPrimed;
        long requiredFlux;
        boolean critical() { return fueled && flux>=requiredFlux; }
    }
    private final PlantController machine;
    private final List<Bunch> bunches=new ArrayList<>();
    private final Map<PlantEntity,Bunch> owner=new HashMap<>();
    private final List<Source> sources=new ArrayList<>();
    private final Set<PlantEntity> activeParts=new HashSet<>();
    private final Map<PlantEntity,Double> efficiency=new HashMap<>();
    final Map<PlantEntity,Integer> multipliers=new HashMap<>(),irradiation=new HashMap<>(),shieldFlux=new HashMap<>();
    final Set<PlantEntity> cooling=new LinkedHashSet<>();
    private boolean stopped,shielded,dirty=true;
    private final Set<PlantEntity> powered=new HashSet<>();

    CoreGeometry(PlantController machine) {
        this.machine=machine;
        for(var p:machine.all("fuel")) if(!owner.containsKey(p)) group(p);
        for(var p:machine.all("fuel")) for(var side:SIDES) trace(p,side);
        for(var p:machine.all("source")) {
            Direction dir=p.getOutwardDirection().orElseThrow().getOpposite();
            for(BlockPos at=p.getBlockPos().relative(dir);machine.inside(at);at=at.relative(dir)) {
                var hit=machine.parts.get(at);
                if(hit==null) continue;
                if(hit.rod!=null) {
                    sources.add(new Source(p,owner.get(hit),p.name.startsWith("radium")?.9:p.name.startsWith("polonium")?.95:1));
                    break;
                }
                if(hit.role.equals("reflector") || hit.role.equals("irradiator") || hit.role.equals("shield")) break;
            }
        }
    }
    private void group(PlantEntity start) {
        Bunch group=new Bunch();bunches.add(group);
        var queue=new ArrayDeque<PlantEntity>();queue.add(start);owner.put(start,group);
        int faces=0;
        while(!queue.isEmpty()) {
            var p=queue.remove();group.rods.add(p);
            for(var dir:SIDES) {
                var near=machine.parts.get(p.getBlockPos().relative(dir));
                if(p.part.family().equals("sfr") || near==null || near.rod==null) faces++;
                else if(owner.putIfAbsent(near,group)==null) queue.add(near);
            }
        }
        group.surface=faces/6;group.multiplier=6*group.rods.size()/faces;
    }
    private void trace(PlantEntity start,Direction dir) {
        var path=new ArrayList<PlantEntity>();int flux=0;double quality=0;
        for(int i=1;i<=5;i++) {
            var p=machine.parts.get(start.getBlockPos().relative(dir,i));
            if(p==null) return;
            var mod=Catalog.DATA.moderator().get(p.name);
            if(mod!=null || p.role.equals("shield")) {
                if(mod!=null) { flux+=mod.fluxFactor();quality+=mod.efficiency(); }
                else quality+=p.name.startsWith("boron")?.5:.75;
                path.add(p);continue;
            }
            if(flux==0) return;
            var ref=Catalog.DATA.reflector().get(p.name);
            if(ref!=null && path.size()<=2) {
                flux=(int)Math.floor(2*flux*ref.reflectivity());quality*=ref.efficiency();
            } else if(p.rod==null && !p.role.equals("irradiator")) return;
            owner.get(start).lines.add(new Line(start,p,flux,quality/path.size(),path));return;
        }
    }
    double effectiveness(PlantEntity p) {
        var b=owner.get(p);
        return efficiency.getOrDefault(p,0d)*p.rod.fluxEfficiency((double)b.flux/b.surface);
    }
    double sparsity(int connectedParts) {
        var span=machine.getBoundingBox().getMax().subtract(machine.getBoundingBox().getMin());
        int volume=(span.getX()-1)*(span.getY()-1)*(span.getZ()-1);
        long passive=activeParts.stream().filter(p->p.role.equals("moderator") || p.role.equals("reflector")).count();
        double ratio=(connectedParts+passive)/(double)volume;
        return ratio>=.75?1:.5+.5*Math.sin(ratio*Math.PI/1.5);
    }
    void invalidate() { dirty=true; }
    private boolean open(Line line) { return !shielded || line.path.stream().noneMatch(p->p.role.equals("shield")); }
    private Bunch receives(Line line) { return line.target.rod!=null?owner.get(line.target):owner.get(line.origin); }
    private void resetFlux(Bunch b) {
        b.flux=0;b.requiredFlux=0;b.fueled=true;b.selfPrimed=false;
        for(var p:b.rods) {
            var rod=p.rod;
            if(rod.fuel!=null) b.flux+=rod.fuel.intrinsic();
            if(rod.fuel==null || rod.spent()) { b.fueled=false;continue; }
            long threshold=Math.round(rod.threshold());
            long required=threshold>Long.MAX_VALUE/b.surface?Long.MAX_VALUE:threshold*b.surface;
            b.requiredFlux=Math.max(b.requiredFlux,required);
            b.selfPrimed|=rod.running || rod.fuel.selfPriming();
        }
    }
    boolean update(boolean trip) {
        boolean shields=machine.powered("shield_manager"),manager=machine.powered("source_manager");
        if(stopped!=trip || shielded!=shields) dirty=true;
        stopped=trip;shielded=shields;
        for(var s:sources) dirty|=(manager || s.tile.powered())?powered.add(s.tile):powered.remove(s.tile);
        if(!dirty) return false;
        dirty=false;activeParts.clear();efficiency.clear();multipliers.clear();irradiation.clear();shieldFlux.clear();
        for(var b:bunches) { b.primes=0;b.quality=0;resetFlux(b);b.emitting=false; }
        for(var s:sources) if(powered.contains(s.tile)) { s.target.primes++;s.target.quality=Math.max(s.target.quality,s.efficiency); }
        var queue=new ArrayDeque<Bunch>();
        if(!stopped) for(var b:bunches) {
            if(b.fueled && (b.primes>=b.surface || b.selfPrimed)) {
                b.emitting=true;queue.add(b);
            }
        }
        while(!queue.isEmpty()) {
            var b=queue.remove();
            for(var l:b.lines) if(open(l) && !l.target.role.equals("irradiator")) {
                Bunch dest=receives(l);dest.flux+=l.flux;
                if(!dest.emitting && dest.critical()) { dest.emitting=true;queue.add(dest); }
            }
        }
        // Remove unsupported sources and cascade the lost flux until every remaining line is stable.
        for(var b:bunches) if(b.emitting && !b.critical()) { b.emitting=false;queue.add(b); }
        while(!queue.isEmpty()) for(var l:queue.remove().lines) if(open(l) && !l.target.role.equals("irradiator")) {
            Bunch dest=receives(l);dest.flux-=l.flux;
            if(dest.emitting && !dest.critical()) { dest.emitting=false;queue.add(dest); }
        }
        for(var b:bunches) {
            for(var p:b.rods) {
                if(p.rod.running!=b.emitting) { p.rod.running=b.emitting;p.setChanged(); }
                if(b.emitting || p.rod.decay>0) activeParts.add(p);
            }
            if(!b.emitting) continue;
            for(var l:b.lines) if(open(l) && (l.target.rod==null || owner.get(l.target).emitting)) {
                activeParts.addAll(l.path);activeParts.add(l.target);
                for(var p:l.path) if(p.role.equals("shield")) shieldFlux.merge(p,l.flux,Integer::sum);
                if(l.target.role.equals("irradiator")) irradiation.merge(l.target,l.flux,Integer::sum);
                multipliers.merge(l.origin,b.multiplier,Integer::sum);
                efficiency.merge(l.origin,l.efficiency*(b.quality==0?1:b.quality),Double::sum);
            }
            for(var p:b.rods) if(multipliers.containsKey(p)) efficiency.put(p,efficiency.get(p)*b.multiplier/multipliers.get(p));
        }
        validateCooling();return true;
    }
    private void validateCooling() {
        cooling.clear();
        // Neohaul's supplied rules form a bounded dependency graph. Re-evaluate exact counts too.
        for(int i=0;i<=Catalog.DATA.cooling().size();i++) {
            boolean changed=false;
            for(var p:machine.all("cooling")) {
                boolean valid=true;
                for(String rule:Catalog.DATA.cooling().get(p.name).rule().split(" && ")) if(!matches(p,rule)) {valid=false;break;}
                changed|=valid?cooling.add(p):cooling.remove(p);
            }
            if(!changed) return;
        }
        throw new IllegalStateException("Cyclic cooling placement rules");
    }
    private boolean matches(PlantEntity p,String rule) {
        boolean exact=rule.startsWith("exactly ");
        int need=rule.contains("two ")?2:rule.contains("three ")?3:1;
        int count=0,mask=0;
        for(var d:SIDES) {
            var n=machine.parts.get(p.getBlockPos().relative(d));
            if(n==null) continue;
            boolean ok;
            if(rule.endsWith("casing")) ok=!n.part.interior();
            else if(n.role.equals("cooling")) ok=cooling.contains(n) && rule.contains(" "+Catalog.DATA.cooling().get(n.name).material()+" ");
            else ok=activeParts.contains(n) && switch(n.role) {
                case "fuel" -> rule.contains("cell") || rule.contains("vessel") || rule.contains("chamber");
                case "moderator","reflector" -> rule.contains(n.role);
                default -> false;
            };
            if(ok) {count++;mask|=1<<d.ordinal();}
        }
        if(rule.contains("axial") && (mask & (mask>>1) & 0x15)==0) return false;
        return exact?count==need:count>=need;
    }
}
