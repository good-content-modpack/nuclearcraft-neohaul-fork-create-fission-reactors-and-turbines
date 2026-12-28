package com.goodcontent.fissionreactors.plant;

import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ReactorHeatTest {
    private static final ReactorHeat EMPTY = new ReactorHeat(0, 0);

    @Test void delayedOutputPreservesDiscountOrBonusAcrossSavedSplit() {
        for(double useful:new double[]{0, 50, 180}) {
            var produced=new ReactorHeat(100,useful);
            var immediate=ReactorHeat.cool(produced,EMPTY,100);
            var first=ReactorHeat.cool(produced,EMPTY,60);
            assertEquals(40, first.remaining().physical());
            assertEquals(useful*.6, first.delivered(), 1e-9);
            // A cluster rebuild may split across either side of a previously shared buffer.
            var saved=new CompoundTag();
            ReactorHeat.saveUseful(saved,20,first.remaining().useful()/2);
            var half=new ReactorHeat(20,ReactorHeat.loadUseful(saved,20));
            var later=ReactorHeat.cool(EMPTY,half,20);
            assertEquals(EMPTY, later.remaining());
            assertEquals(immediate.delivered(), first.delivered()+2*later.delivered(), 1e-9);
        }
    }

    @Test void retiredStorageDoesNotSupplyOrdinaryOutputButCanStillUseEmergencyCooling() {
        var old=new ReactorHeat(200,50);
        var stopped=ReactorHeat.cool(EMPTY,old,0);
        assertEquals(0,stopped.delivered());
        assertEquals(old,stopped.remaining());
        assertEquals(new ReactorHeat(72,18),old.afterEmergency(72));
        assertEquals(EMPTY,old.afterEmergency(0));
    }

    @Test void absentLegacyShareAndExplicitZeroRemainDistinct() {
        var tag=new CompoundTag();
        assertEquals(100,ReactorHeat.loadUseful(tag,100));
        ReactorHeat.saveUseful(tag,100,0);
        assertEquals(0,ReactorHeat.loadUseful(tag,100));
        tag.putDouble("UsefulHeat",Double.NaN);
        assertEquals(0,ReactorHeat.loadUseful(tag,100));
        ReactorHeat.saveUseful(tag,0,0);
        assertFalse(tag.contains("UsefulHeat"));
    }
}
