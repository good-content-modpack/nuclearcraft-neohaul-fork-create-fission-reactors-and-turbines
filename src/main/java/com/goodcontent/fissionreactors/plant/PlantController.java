package com.goodcontent.fissionreactors.plant;

import it.zerono.mods.zerocore.lib.multiblock.IMultiblockController;
import it.zerono.mods.zerocore.lib.multiblock.IMultiblockPart;
import it.zerono.mods.zerocore.lib.multiblock.cuboid.AbstractCuboidMultiblockController;
import it.zerono.mods.zerocore.lib.multiblock.validation.IMultiblockValidator;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import java.util.*;

public final class PlantController extends AbstractCuboidMultiblockController<PlantController> {
    final Map<BlockPos,PlantEntity> parts=new HashMap<>();
    private final Map<String,List<PlantEntity>> byRole=new HashMap<>();
    PlantEntity control;
    double capacity;
    private Reactor reactor;
    private Exchanger exchanger;
    private String problem;
    private double lastHeat=Double.NaN;
    private final List<PlantEntity> ports=new ArrayList<>();

    PlantController(Level level) { super(level); }
    List<PlantEntity> all(String role) { return byRole.getOrDefault(role,List.of()); }
    boolean powered(String role) { return all(role).stream().anyMatch(PlantEntity::powered); }
    boolean ready() { return control!=null && !control.isRemoved() && (reactor!=null || exchanger!=null); }
    boolean accepts(PlantEntity port,String key) { return exchanger!=null && exchanger.accepts(port,key); }
    Component status() {
        if(!ready() || !isAssembled()) return getLastError().map(e->e.getChatMessage()).orElse(Component.literal(problem==null?"Assembling":problem));
        return Component.literal(reactor!=null?reactor.status():exchanger.status());
    }
    boolean inside(BlockPos p) {
        BlockPos a=getBoundingBox().getMin(),b=getBoundingBox().getMax();
        return p.getX()>a.getX() && p.getX()<b.getX() && p.getY()>a.getY() && p.getY()<b.getY() && p.getZ()>a.getZ() && p.getZ()<b.getZ();
    }
    private boolean fail(String error) { problem=error; clear(); return false; }
    @Override protected boolean isMachineWhole(IMultiblockValidator validator) {
        problem=null;
        clear();
        if(!super.isMachineWhole(validator)) return false;
        for(var raw:getConnectedParts()) {
            PlantEntity p=(PlantEntity)raw;
            parts.put(p.getBlockPos(),p);
            if(p.tank!=null || p.items!=null) ports.add(p);
            byRole.computeIfAbsent(p.role,k->new ArrayList<>()).add(p);
        }
        if(all("control").size()!=1) return fail("Install exactly one controller");
        control=all("control").get(0);
        var family=control.part.family();
        for(var p:parts.values()) {
            if(p.part.exchanger()!=control.part.exchanger() || !p.part.exchanger() && !p.part.family().isEmpty() && !family.equals(p.part.family()))
                return fail("Incompatible component: "+p.name);
        }
        for(var list:byRole.values()) list.sort(Comparator.comparing(PlantEntity::getBlockPos));
        BlockPos span=getBoundingBox().getMax().subtract(getBoundingBox().getMin());
        capacity=32000.0*(span.getX()+1)*(span.getY()+1)*(span.getZ()+1);
        if(control.part.exchanger()) {
            var hx=new Exchanger(this,family.equals("cond"));
            if(!hx.assemble()) return fail("Connect tube inlet to outlet and provide a clear shell flow path");
            exchanger=hx;
        } else {
            if(all("fuel").isEmpty() || all("fuel_port").size()<2) return fail("Install fuel components and two fuel ports");
            if(!all("irradiator").isEmpty() && all("irradiator_port").size()<2) return fail("Install two irradiator ports");
            if(!family.equals("sfr") && !all("vent").isEmpty()) return fail("Use matching coolant ports for this reactor");
            reactor=new Reactor(this);
        }
        return true;
    }
    @Override protected boolean updateServer() {
        if(!ready()) return false;
        boolean stop=control.powered() || powered("scram");
        if(reactor!=null) reactor.tick(stop); else exchanger.tick(stop);
        // Only dirty I/O and the shared buffer are visible externally. Never synchronize a full core per tick.
        if(ready() && getWorld().getGameTime()%20==0) {
            for(var port:ports) port.sendChanges();
            if(lastHeat!=control.heat) { lastHeat=control.heat;control.notifyBlockUpdate(); }
        }
        return false; // physical components mark only their own chunks dirty
    }
    private void clear() {
        parts.clear();byRole.clear();ports.clear();lastHeat=Double.NaN;
        control=null;reactor=null;exchanger=null;
    }
    @Override protected int getMinimumNumberOfPartsForAssembledMachine() { return 26; }
    @Override protected int getMaximumXSize() { return 26; }
    @Override protected int getMaximumYSize() { return 26; }
    @Override protected int getMaximumZSize() { return 26; }
    @Override protected int getMinimumXSize() { return 3; }
    @Override protected int getMinimumYSize() { return 3; }
    @Override protected int getMinimumZSize() { return 3; }
    @Override protected boolean isBlockGoodForFrame(Level w,int x,int y,int z,IMultiblockValidator v) { return false; }
    @Override protected boolean isBlockGoodForTop(Level w,int x,int y,int z,IMultiblockValidator v) { return false; }
    @Override protected boolean isBlockGoodForBottom(Level w,int x,int y,int z,IMultiblockValidator v) { return false; }
    @Override protected boolean isBlockGoodForSides(Level w,int x,int y,int z,IMultiblockValidator v) { return false; }
    @Override protected boolean isBlockGoodForInterior(Level w,int x,int y,int z,IMultiblockValidator v) { return w.isEmptyBlock(new BlockPos(x,y,z)); }
    @Override protected void onPartAdded(IMultiblockPart<PlantController> part) {}
    @Override protected void onPartRemoved(IMultiblockPart<PlantController> part) { clear(); }
    @Override protected void onMachineRestored() {}
    @Override protected void onMachinePaused() { clear(); }
    @Override protected void onMachineDisassembled() { clear(); }
    @Override protected void onAssimilate(IMultiblockController<PlantController> other) { clear(); }
    @Override protected void onAssimilated(IMultiblockController<PlantController> other) { clear(); }
    @Override protected void updateClient() {}
}
