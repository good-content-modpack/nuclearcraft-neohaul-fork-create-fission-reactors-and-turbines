package com.goodcontent.fissionreactors.plant;

/** Distributes qualified outgoing-line heat across all burning rods, not just line origins. */
record BunchHeating(double multiplier, double moderatorEfficiency) {
    static BunchHeating forBurningRods(int rods, int lineMultiplier, int lines, double weightedEfficiency) {
        if (lines == 0) {
            // An intrinsically critical or sustained bunch can burn without an outgoing moderator.
            return new BunchHeating(1, 1);
        }
        return new BunchHeating((double)lineMultiplier * lines / rods, weightedEfficiency / lines);
    }
}
