package com.goodcontent.fissionreactors.plant;

import java.util.List;
import java.util.function.ToIntFunction;

/** Ordered scan of one tick's input ports; a successful slot can continue supplying until empty. */
final class PortCursor {
    @FunctionalInterface interface Take<P> { String take(P port, int slot); }
    private int portIndex, slot;

    <P> String take(List<P> ports, ToIntFunction<P> slots, Take<P> take) {
        while (portIndex < ports.size()) {
            P port = ports.get(portIndex);
            int count = slots.applyAsInt(port);
            while (slot < count) {
                String found = take.take(port, slot);
                if (!found.isEmpty()) return found;
                slot++;
            }
            portIndex++;
            slot = 0;
        }
        return "";
    }
}
