package com.goodcontent.fissionreactors.plant;

import com.goodcontent.heatpipes.api.IThermalBody;
import net.minecraft.core.Direction;

/** Only the shared reactor buffer is extractable; stranded cluster heat cannot be exported. */
final class ThermalOutlet implements IThermalBody {
    private static final double MIN_TEMP=300, MAX_TEMP=1495.15;
    private final PlantEntity port;
    ThermalOutlet(PlantEntity port) { this.port=port; }
    private PlantEntity core() { return port.online()?port.getMultiblockController().map(c->c.control).orElse(null):null; }
    @Override public double minTemperatureKelvin() { return MIN_TEMP; }
    @Override public double maxTemperatureKelvin() { return MAX_TEMP; }
    @Override public double temperatureKelvin() { return reportedTemperature(availableHeatHU(),heatCapacityHUPerK()); }
    static double reportedTemperature(double heat,double huPerKelvin) {
        if (!(heat>0) || !(huPerKelvin>0) || !Double.isFinite(huPerKelvin)) return MIN_TEMP;
        return Math.min(MAX_TEMP,MIN_TEMP+heat/huPerKelvin);
    }
    @Override public double heatCapacityHUPerK() {
        return port.evalOnController(c->c.capacity/(maxTemperatureKelvin()-minTemperatureKelvin()),1.0);
    }
    @Override public double conductanceHUPerKTick(Direction side) { return 0.0625; }
    @Override public boolean canConnect(Direction side) { return core()!=null && (side==null || port.getOutwardDirection().orElse(null)==side); }
    @Override public double insertHeatHU(double n,boolean simulate) { return 0; }
    @Override public double availableHeatHU() { var c=core(); return c==null?0:c.heat; }
    @Override public double remainingHeatCapacityHU() { return 0; }
    static double boundedTransfer(double requested,double available,double capacity) {
        if (!validRequest(requested)) return 0;
        double limit=Math.min(requested,Math.min(available,capacity));
        return limit>0?limit:0;
    }
    private static boolean validRequest(double requested) { return Double.isFinite(requested) && requested>0; }
    @Override public double transferLimit(double n,IThermalBody target) {
        if (!validRequest(n)) return 0;
        var c=core();
        return c==null || c.getLevel().isClientSide?0:boundedTransfer(n,c.heat,target.remainingHeatCapacityHU());
    }
    @Override public double extractHeatHU(double n,boolean simulate) {
        if (!validRequest(n)) return 0;
        var c=core();
        if(c==null || c.getLevel().isClientSide) return 0;
        double amount=boundedTransfer(n,c.heat,Double.POSITIVE_INFINITY);
        if(!simulate && amount>0) { c.heat-=amount; c.setChanged(); }
        return amount;
    }
    @Override public void setTemperatureKelvin(double temperature) { /* Not an externally writable heat store. */ }
}
