package com.goodcontent.fissionreactors.turbine;

import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SteamCycleTest {
    @Test void savedMechanicalStateIgnoresInvalidValuesAndKeepsValidState() {
        for (String key : new String[] {"RotorRPM", "BearingTension"}) {
            var tag = new CompoundTag();
            assertEquals(0, SteamCycle.savedMechanicalValue(tag, key));
            for (double malformed : new double[] {-3, Double.NaN, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY}) {
                tag.putDouble(key, malformed);
                assertEquals(0, SteamCycle.savedMechanicalValue(tag, key));
            }
            tag.putDouble(key, .375);
            assertEquals(.375, SteamCycle.savedMechanicalValue(tag, key));
        }
    }
}
