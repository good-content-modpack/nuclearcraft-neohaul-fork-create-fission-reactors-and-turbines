package com.goodcontent.fissionreactors.turbine;

import java.util.List;
import java.util.function.Predicate;

/** Roll over the rotor's known air cells without rescanning its whole structure every tick. */
final class RotorClearance<T> {
    private final List<T> air;
    private int next;
    private int clearNeeded;

    RotorClearance(List<T> air) { this.air = List.copyOf(air); }

    boolean check(int budget, Predicate<T> clear) {
        for (int i = 0; i < Math.min(budget, air.size()); i++) {
            if (!clear.test(air.get(next))) clearNeeded = air.size();
            else if (clearNeeded > 0) clearNeeded--;
            if (++next == air.size()) next = 0;
        }
        return clearNeeded == 0;
    }
}
