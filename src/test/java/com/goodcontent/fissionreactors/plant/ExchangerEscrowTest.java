package com.goodcontent.fissionreactors.plant;

import com.goodcontent.fissionreactors.ThermalRecipes.Step;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ExchangerEscrowTest {
    private static final Step HOT = new Step("salt_hot", 1, "salt", 1, 256, 800, 400);
    private static final Step WATER = new Step("water", 1, "steam", 4, 64, 300, 600);
    private static final ExchangerEscrow.Source TUBE = new ExchangerEscrow.Source(12L, HOT.in());

    @Test void alreadyPaidHeatDischargesAfterReloadWithoutAnotherHotBatch() {
        var first = ExchangerEscrow.plan(0, null, TUBE, HOT, WATER, 1, 1, 64);
        assertNotNull(first);
        assertEquals(1, first.hotBatches());
        assertEquals(1, first.coldBatches());
        assertEquals(192, first.remaining());
        var source = ExchangerEscrow.Source.load(first.source().save());
        var afterReload = ExchangerEscrow.plan(first.remaining(), source, TUBE, HOT, WATER, 0, 3, 192);
        assertNotNull(afterReload);
        assertEquals(0, afterReload.hotBatches());
        assertEquals(3, afterReload.coldBatches());
        assertEquals(0, afterReload.remaining());
        assertNull(afterReload.source());
    }

    @Test void cannotDischargeThroughTheWrongTubeOrTemperatures() {
        var wrongTube = new ExchangerEscrow.Source(13L, HOT.in());
        var wrongRecipe = new ExchangerEscrow.Source(12L, "different_coolant");
        var tooWarm = new Step("warm", 1, "warmer", 1, 32, 450, 610);
        assertNull(ExchangerEscrow.plan(192, TUBE, wrongTube, HOT, WATER, 0, 4, 256));
        assertNull(ExchangerEscrow.plan(192, TUBE, wrongRecipe, HOT, WATER, 0, 4, 256));
        assertNull(ExchangerEscrow.plan(192, TUBE, TUBE, HOT, tooWarm, 0, 4, 256));
        assertNull(ExchangerEscrow.plan(192, TUBE, TUBE, HOT, WATER, 0, 0, 256));
    }

    @Test void anUnidentifiedLegacyRemainderCannotInventAHeatSource() {
        assertNull(ExchangerEscrow.Source.load(new CompoundTag()));
        assertNull(ExchangerEscrow.plan(192, null, TUBE, null, WATER, 0, 4, 256));
        var legacy = ExchangerEscrow.plan(192, null, TUBE, HOT, WATER, 1, 1, 64);
        assertNotNull(legacy);
        assertEquals(128, legacy.remaining());
        assertEquals(0, legacy.hotBatches());
        assertNull(legacy.source());
    }
}
