package com.goodcontent.fissionreactors.turbine;

import java.util.HashSet;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RotorClearanceTest {
    @Test void anObstructionStopsTheRotorUntilAnEntireCleanSweep() {
        var blocked = new HashSet<>(List.of(2, 4));
        var clearance = new RotorClearance<>(List.of(0, 1, 2, 3, 4));
        assertTrue(clearance.check(2, cell -> !blocked.contains(cell)));
        assertFalse(clearance.check(2, cell -> !blocked.contains(cell)));
        blocked.remove(2);
        assertFalse(clearance.check(2, cell -> !blocked.contains(cell)));
        blocked.remove(4);
        assertFalse(clearance.check(2, cell -> !blocked.contains(cell)));
        assertTrue(clearance.check(2, cell -> !blocked.contains(cell)));
    }

    @Test void aSparseBudgetAlwaysMakesProgressWithoutReadingOutsideTheClearance() {
        var probes = new AtomicInteger();
        var clearance = new RotorClearance<>(List.of(0, 1, 2, 3, 4));
        for (int i = 0; i < 100; i++)
            assertTrue(clearance.check(2, cell -> cell == probes.getAndIncrement() % 5));
        assertEquals(200, probes.get());
    }
}
