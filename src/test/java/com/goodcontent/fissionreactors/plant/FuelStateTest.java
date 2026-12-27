package com.goodcontent.fissionreactors.plant;

import com.goodcontent.fissionreactors.Catalog;
import com.goodcontent.fissionreactors.Radiation;
import net.minecraft.nbt.CompoundTag;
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
            state.elapsed-=fuel.time();state.running=false;state.charge("");
            double heat=state.afterheat(),poison=state.poison;
            assertTrue(heat>0);
            for(int i=0;i<10;i++) state.advance();
            assertTrue(state.poison>poison && state.afterheat()<heat,key);
            state.charge(key);assertFalse(state.spent(),key);assertTrue(state.threshold()>fresh);
            assertTrue(Radiation.activity(key)>0 && Radiation.activity(fuel.spent())>0,key);
        });
    }
    @Test void unknownSavedChargeIsNotARefillableEmptySlot() {
        var tag=new CompoundTag();
        tag.putString("Charge","removed_fuel");tag.putBoolean("Started",true);tag.putDouble("Elapsed",1e7);
        var state=new FuelState();state.load(tag);
        assertNull(state.fuel);assertFalse(state.running);assertFalse(state.canLoadFuel());
        assertEquals("removed_fuel",state.save().getString("Charge"));
        assertEquals(1e7,state.save().getDouble("Elapsed"));

        tag.putString("Charge","");tag.putDouble("Elapsed",.25);
        state.load(tag);
        assertTrue(state.canLoadFuel());assertEquals(.25,state.elapsed);
        state.charge(Catalog.DATA.fuels().keySet().iterator().next());
        assertFalse(state.spent());
    }

    @Test void malformedProgressAndDecayCannotLeaveInvalidActiveState() {
        var key=Catalog.DATA.fuels().keySet().iterator().next();
        var tag=new CompoundTag();tag.putString("Charge",key);tag.putBoolean("Started",true);
        tag.putDouble("Elapsed",Double.NaN);tag.putDouble("Decay",Double.NaN);
        tag.putDouble("Poison",Double.POSITIVE_INFINITY);tag.putDouble("Iodine",-3);
        tag.putDouble("Factor",Double.POSITIVE_INFINITY);tag.putDouble("BaseHeat",Double.NaN);
        var state=new FuelState();state.load(tag);
        assertFalse(state.running);assertTrue(state.spent());assertFalse(state.canLoadFuel());
        assertEquals(0,state.decay);assertEquals(0,state.poison);assertEquals(0,state.iodine);assertEquals(0,state.afterheat());
        state.advance();assertTrue(Double.isFinite(state.threshold()));
    }

    @Test void resistanceReducesDoseWithoutCreatingNegativeExposure() {
        assertEquals(2,Radiation.attenuate(2,0));assertEquals(1,Radiation.attenuate(2,2));assertEquals(0,Radiation.attenuate(0,2));
    }
}
