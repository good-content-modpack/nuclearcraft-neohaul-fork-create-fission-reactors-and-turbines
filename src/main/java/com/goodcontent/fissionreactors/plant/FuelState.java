package com.goodcontent.fissionreactors.plant;

import com.goodcontent.fissionreactors.Catalog;
import net.minecraft.nbt.CompoundTag;

/** One real item or mB in escrow. Decay and poison belong to the component, not the next charge. */
final class FuelState {
    String key="";
    Catalog.Fuel fuel;
    boolean running;
    double elapsed, decay, iodine, poison;
    private double factor, heat;

    void charge(String name) {
        key=name;
        fuel=Catalog.DATA.fuels().get(name);
    }
    // A nonempty unknown key is quarantined escrow, not a slot available for new fuel.
    boolean canLoadFuel() { return key.isEmpty(); }
    boolean spent() { return fuel!=null && elapsed>=fuel.time(); }
    double threshold() { return fuel==null ? Double.POSITIVE_INFINITY : fuel.criticality()*(1-fuel.decayFactor()+poison); }
    double fluxEfficiency(double flux) {
        double c=threshold();
        return (1+Math.exp(-2*c))/(1+Math.exp(2*(flux-2*c)));
    }
    double afterheat() { return running ? 0 : heat*decay; }
    private static double grow(double n,double target) { return Math.min(target,n+(.95*(target-n)+.05*target)/24000); }
    private static double loss(double n,double target,double lifetime) { return Math.min(n,(.95*n+.05*target)/lifetime); }

    // Neohaul SolidFissionCellEntity.updateDecayFractions, shared by all three families. Always enabled.
    void advance() {
        if(running) {
            factor=fuel.decayFactor();heat=fuel.heat();elapsed++;
        }
        boolean buildHeat=running && decay<=factor;
        boolean buildIodine=running && iodine<=5*factor;
        boolean buildPoison=running && poison<=factor;
        double lostHeat=buildHeat?0:loss(decay,factor,6000);
        double lostIodine=buildIodine?0:loss(iodine,5*factor,8000);
        decay=buildHeat?grow(decay,factor):decay-lostHeat;
        iodine=buildIodine?grow(iodine,5*factor):iodine-lostIodine+5*lostHeat;
        poison=buildPoison?grow(poison,factor):poison-loss(poison,factor,12000)+5*lostIodine;
    }
    CompoundTag save() {
        var tag=new CompoundTag();
        tag.putString("Charge",key);tag.putBoolean("Started",running);tag.putDouble("Elapsed",elapsed);
        tag.putDouble("Decay",decay);tag.putDouble("Iodine",iodine);tag.putDouble("Poison",poison);
        tag.putDouble("Factor",factor);tag.putDouble("BaseHeat",heat);
        return tag;
    }
    void load(CompoundTag tag) {
        charge(tag.getString("Charge"));running=tag.getBoolean("Started") && fuel!=null;
        double progress=tag.getDouble("Elapsed");
        if (fuel!=null && (!Double.isFinite(progress) || progress-fuel.time()>1)) {
            // Do not grant another burn for unrecoverable progress or spend this debt on the next charge.
            elapsed=fuel.time();
            running=false;
        } else if (canLoadFuel() && progress>1) {
            elapsed=0; // A normally emptied charge carries only the fractional overshoot of its last tick.
        } else {
            elapsed=nonNegativeFinite(progress);
        }
        decay=nonNegativeFinite(tag.getDouble("Decay"));iodine=nonNegativeFinite(tag.getDouble("Iodine"));
        poison=nonNegativeFinite(tag.getDouble("Poison"));factor=nonNegativeFinite(tag.getDouble("Factor"));
        heat=nonNegativeFinite(tag.getDouble("BaseHeat"));
    }
    private static double nonNegativeFinite(double value) { return Double.isFinite(value) && value>0 ? value : 0; }
}
