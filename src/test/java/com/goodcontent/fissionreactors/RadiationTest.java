package com.goodcontent.fissionreactors;

import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RadiationTest {
    @Test void eachRecoveryFormHasItsSourceActivity() {
        double saltResidue=Radiation.activity("depleted_leu_235_residue");
        double solidRod=Radiation.activity("depleted_leu_235_ox");
        assertTrue(saltResidue>0 && solidRod>0);
        assertEquals(saltResidue,Radiation.activity("leu_235_fluoride_flibe_recovery_batch"));
        assertEquals(9*solidRod,Radiation.activity("leu_235_ox_recovery_batch"));
    }

    @Test void radioactiveStockBlocksHaveSameActivityAsTheirNineIngots() {
        for (String metal : new String[]{"uranium", "thorium"}) {
            double ingot = Radiation.activity(metal + "_ingot");
            assertTrue(ingot > 0);
            assertEquals(ingot * 9, Radiation.activity(metal + "_block"));
        }
        assertEquals(0, Radiation.activity("cobblestone"));
    }

    @Test void unloadedFieldsStayUntouchedAndCarriedDeltasFlushOnce() {
        var saved=new CompoundTag();saved.putDouble("3",1);
        var radiation=Radiation.load(saved);
        radiation.spread(key->false);
        assertFalse(radiation.isDirty());
        assertEquals(saved,radiation.save(new CompoundTag()));
        radiation.stageCarried(3,2);radiation.stageCarried(3,4);
        assertEquals(saved,radiation.save(new CompoundTag()));
        radiation.flushCarried();
        assertTrue(radiation.isDirty());
        radiation.flushCarried();
        assertEquals(7,radiation.save(new CompoundTag()).getDouble("3"));
    }

    @Test void badSaveEntriesCannotEraseHealthyContamination() {
        var healthy=new CompoundTag();
        healthy.putDouble("14",.125);
        healthy.putDouble("-7",8);
        var mixed=healthy.copy();
        mixed.putDouble("+14",9);
        mixed.putDouble("not-a-chunk",2);
        mixed.putDouble("15",Double.NaN);
        mixed.putDouble("16",Double.POSITIVE_INFINITY);
        mixed.putDouble("17",-1);
        mixed.putString("18","not-double");
        var before=mixed.copy();
        var cleaned=Radiation.load(mixed).save(new CompoundTag());
        assertEquals(healthy,cleaned);
        assertEquals(before,mixed);
        assertEquals(healthy,Radiation.load(cleaned).save(new CompoundTag()));
    }
}
