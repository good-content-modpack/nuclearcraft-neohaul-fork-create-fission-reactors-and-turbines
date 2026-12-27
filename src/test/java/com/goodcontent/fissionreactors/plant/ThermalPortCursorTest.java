package com.goodcontent.fissionreactors.plant;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ThermalPortCursorTest {
    private static final class Port {
        final String name, material;
        final boolean output;
        int units;
        Port(String name, String material, boolean output, int units) {
            this.name=name;this.material=material;this.output=output;this.units=units;
        }
    }

    @Test void repeatedRequestsPreserveNativeOrderAndWholeBatchAccounting() {
        var first = new Port("first", "steel", false, 7);
        var second = new Port("second", "steel", false, 8);
        var wrong = new Port("wrong", "copper", true, 20);
        var near = new Port("near", "steel", true, 6);
        var far = new Port("far", "steel", true, 16);
        var cursor = new ThermalPortCursor<>(List.of(first, wrong, near, second, far), p->p.output, p->p.material);
        List<String> commitments = new ArrayList<>();
        ThermalPortCursor.Transfer<Port> commit = (in, out, batches) -> {
            commitments.add(in.name + "->" + out.name + ":" + batches);
            in.units -= 2*batches; out.units -= 3*batches;
        };
        assertEquals(1, cursor.exchange(1, p->p.units/2, p->p.units/3, commit));
        assertEquals(4, cursor.exchange(4, p->p.units/2, p->p.units/3, commit));
        assertEquals(2, cursor.exchange(20, p->p.units/2, p->p.units/3, commit));
        assertEquals(0, cursor.exchange(20, p->p.units/2, p->p.units/3, commit));
        assertEquals(List.of("first->near:1", "first->near:1", "first->far:1", "second->far:2", "second->far:2"), commitments);
        assertEquals(1, first.units); assertEquals(0, second.units);
        assertEquals(0, near.units); assertEquals(1, far.units); assertEquals(20, wrong.units);
    }

    @Test void blockedMaterialOutputsAreQuotedOnceAcrossManyClusters() {
        List<Port> ports = new ArrayList<>();
        for (int i = 0; i < 26 * 26; i++) {
            ports.add(new Port("in-" + i, "steel", false, 64));
            ports.add(new Port("out-" + i, "steel", true, 0));
            ports.add(new Port("wrong-" + i, "copper", true, 64));
        }
        var cursor = new ThermalPortCursor<>(ports, p->p.output, p->p.material);
        var reads = new AtomicInteger();
        for (int cluster=0; cluster<26*26; cluster++) {
            int moved=cursor.exchange(32, p->p.units, p->{ reads.incrementAndGet(); return p.units; },
                (in,out,batches)->fail("Blocked or wrong-material output must not commit"));
            assertEquals(0, moved);
        }
        assertEquals(26*26, reads.get());
    }
}
