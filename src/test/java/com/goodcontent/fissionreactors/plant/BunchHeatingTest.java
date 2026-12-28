package com.goodcontent.fissionreactors.plant;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BunchHeatingTest {
    @Test void criticalIntrinsicBunchDoesNotBurnWithoutHeat() {
        int rods=27, surface=9;
        var rod=new FuelState();
        rod.charge("hecf_249_tr");
        assertTrue(rod.fuel.selfPriming());
        assertTrue(rods*rod.fuel.intrinsic() >= surface*Math.round(rod.threshold()));
        var heat=BunchHeating.forBurningRods(rods,3,0,0);
        rod.running=true;
        rod.advance();
        assertEquals(1,rod.elapsed);
        assertEquals(rod.fuel.heat(),rod.fuel.heat()*heat.multiplier());
        assertTrue(heat.moderatorEfficiency()*rod.fluxEfficiency((double)rods*rod.fuel.intrinsic()/surface)>0);
    }

    @Test void sharingOutgoingLineHeatPreservesItsTotalForIdenticalRods() {
        var heat=BunchHeating.forBurningRods(27,3,2,2.15);
        assertTrue(heat.multiplier()>0); // The interior rod gets its share even without a line.
        assertEquals(6,heat.multiplier()*27,1e-9);
        assertEquals(3*2.15,heat.multiplier()*27*heat.moderatorEfficiency(),1e-9);
        assertEquals(new BunchHeating(2,1.075),BunchHeating.forBurningRods(1,1,2,2.15));
    }
}
