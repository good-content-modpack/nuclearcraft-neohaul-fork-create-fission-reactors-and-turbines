package com.goodcontent.fissionreactors.plant;

import com.goodcontent.fissionreactors.Catalog;
import com.goodcontent.fissionreactors.Radiation;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FuelStateTest {
    @Test void everyChargeDepletesAndPoisonsAfterShutdown() {
        assertEquals(135,Catalog.DATA.fuels().size());
        Catalog.DATA.fuels().forEach((key,fuel)->{
            var state=new FuelState();state.charge(key);state.running=true;
            double fresh=state.threshold();
            for(int i=0;i<Math.ceil(fuel.time());i++) {assertFalse(state.spent());state.advance();}
            assertTrue(state.spent());assertTrue(state.threshold()>fresh);
            state.running=false;state.charge("");
            double heat=state.afterheat(),poison=state.poison;
            assertTrue(heat>0);
            for(int i=0;i<10;i++) state.advance();
            assertTrue(state.poison>poison && state.afterheat()<heat,key);
            state.charge(key);assertTrue(state.threshold()>fresh);
            assertTrue(Radiation.activity(key)>0 && Radiation.activity(fuel.spent())>0,key);
        });
    }
    @Test void resistanceReducesDoseWithoutCreatingNegativeExposure() {
        assertEquals(2,Radiation.attenuate(2,0));assertEquals(1,Radiation.attenuate(2,2));assertEquals(0,Radiation.attenuate(0,2));
    }
}
