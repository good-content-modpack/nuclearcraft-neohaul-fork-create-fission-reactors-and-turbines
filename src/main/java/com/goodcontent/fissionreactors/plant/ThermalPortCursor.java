package com.goodcontent.fissionreactors.plant;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;

/** One tick's ordered input/output cursors for a fixed thermal recipe. */
final class ThermalPortCursor<P> {
    @FunctionalInterface interface Transfer<P> { void move(P input, P output, int batches); }
    private final List<P> inputs = new ArrayList<>();
    private final Map<String, ArrayDeque<P>> outputs = new HashMap<>();
    private final Function<P, String> material;
    private int nextInput;

    ThermalPortCursor(List<P> ports, Predicate<P> isOutput, Function<P, String> material) {
        this.material = material;
        for (P port : ports) {
            if (isOutput.test(port)) outputs.computeIfAbsent(material.apply(port), ignored -> new ArrayDeque<>()).add(port);
            else inputs.add(port);
        }
    }

    int exchange(int wanted, ToIntFunction<P> available, ToIntFunction<P> room, Transfer<P> transfer) {
        int remaining = wanted;
        while (remaining > 0 && nextInput < inputs.size()) {
            P in = inputs.get(nextInput);
            var possible = outputs.get(material.apply(in));
            if (possible == null || possible.isEmpty()) { nextInput++; continue; }
            int stocked = available.applyAsInt(in);
            if (stocked <= 0) { nextInput++; continue; }
            P out = possible.getFirst();
            int space = room.applyAsInt(out);
            if (space <= 0) { possible.removeFirst(); continue; }
            int batch = Math.min(remaining, Math.min(stocked, space));
            transfer.move(in, out, batch);
            if (batch == stocked) nextInput++;
            if (batch == space) possible.removeFirst();
            remaining -= batch;
        }
        return wanted - remaining;
    }
}
