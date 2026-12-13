package com.bettercontent.nuclear.plant;

import com.bettercontent.betterindustrialheat.api.IThermalBody;
import net.minecraft.core.Direction;

/** Only the shared reactor buffer is extractable; stranded cluster heat cannot be exported. */
final class ThermalOutlet implements IThermalBody {
    private final PlantEntity port;
    ThermalOutlet(PlantEntity port) { this.port=port; }
    private PlantEntity core() { return port.online()?port.getMultiblockController().map(c->c.control).orElse(null):null; }
    @Override public double minTemperatureKelvin() { return 300; }
    @Override public double maxTemperatureKelvin() { return 1495.15; }
    @Override public double temperatureKelvin() { return minTemperatureKelvin()+availableHeatHU()/heatCapacityHUPerK(); }
    @Override public double heatCapacityHUPerK() {
        return port.evalOnController(c->c.capacity/(maxTemperatureKelvin()-minTemperatureKelvin()),1.0);
    }
    @Override public double conductanceHUPerKTick(Direction side) { return 0.0625; }
    @Override public boolean canConnect(Direction side) { return core()!=null && (side==null || port.getOutwardDirection().orElse(null)==side); }
    @Override public double insertHeatHU(double n,boolean simulate) { return 0; }
    @Override public double availableHeatHU() { var c=core(); return c==null?0:c.heat; }
    @Override public double remainingHeatCapacityHU() { return 0; }
    @Override public double transferLimit(double n,IThermalBody target) { return Math.min(n,Math.min(availableHeatHU(),target.remainingHeatCapacityHU())); }
    @Override public double extractHeatHU(double n,boolean simulate) {
        var c=core();
        if(c==null || !Double.isFinite(n) || n<=0 || c.getLevel().isClientSide) return 0;
        double amount=Math.min(n,c.heat);
        if(!simulate && amount>0) { c.heat-=amount; c.setChanged(); }
        return amount;
    }
    @Override public void setTemperatureKelvin(double temperature) { /* Not an externally writable heat store. */ }
}
