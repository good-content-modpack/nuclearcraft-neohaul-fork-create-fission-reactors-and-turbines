package com.goodcontent.fissionreactors.plant;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PortCursorTest {
    @Test void anExhaustedRoleScansEachInputSlotOncePerTick() {
        var ports = new ArrayList<String[]>();
        for (int i = 0; i < 250; i++) ports.add(new String[16]);
        var cursor = new PortCursor();
        var examined = new AtomicInteger();
        for (int i = 0; i < 14000; i++) assertEquals("", cursor.take(ports, port -> port.length,
            (port, slot) -> { examined.incrementAndGet(); return ""; }));
        assertEquals(250 * 16, examined.get());
    }

    @Test void suppliesMultiplePaidItemsPerSlotInNativeOrderAndCanResetNextTick() {
        var ports = Arrays.asList(new int[]{0, 2, 0}, new int[]{1, 3});
        PortCursor.Take<int[]> fuel = (port, slot) -> port[slot] > 0 ? "fuel-" + port[slot]-- : "";
        var cursor = new PortCursor();
        for (String next : new String[]{"fuel-2", "fuel-1", "fuel-1", "fuel-3", "fuel-2", "fuel-1", "", ""})
            assertEquals(next, cursor.take(ports, port -> port.length, fuel));
        ports.get(0)[0] = 1;
        assertEquals("", cursor.take(ports, port -> port.length, fuel));
        assertEquals("fuel-1", new PortCursor().take(ports, port -> port.length, fuel));
    }
}
