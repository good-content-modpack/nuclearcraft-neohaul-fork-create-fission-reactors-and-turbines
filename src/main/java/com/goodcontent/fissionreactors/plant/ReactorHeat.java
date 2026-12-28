package com.goodcontent.fissionreactors.plant;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

/** Physical heat drives safety; only the useful share reaches normal coolant output. */
record ReactorHeat(double physical, double useful) {
    private static final String USEFUL_KEY = "UsefulHeat";

    record Cooling(double delivered, ReactorHeat remaining) {}

    static Cooling cool(ReactorHeat produced, ReactorHeat stored, double rate) {
        double newHeat = Math.min(produced.physical, rate);
        double oldHeat = Math.min(stored.physical, rate - newHeat);
        double newOutput = produced.usefulShare(newHeat);
        double oldOutput = stored.usefulShare(oldHeat);
        return new Cooling(newOutput + oldOutput, new ReactorHeat(
            (produced.physical - newHeat) + (stored.physical - oldHeat),
            (produced.useful - newOutput) + (stored.useful - oldOutput)));
    }

    /** Emergency cooling vents physical heat; remove its corresponding stored useful share once. */
    ReactorHeat afterEmergency(double remainingPhysical) {
        if (remainingPhysical == physical) return this;
        return new ReactorHeat(remainingPhysical, usefulShare(remainingPhysical));
    }

    private double usefulShare(double amount) {
        if (amount == 0) return 0;
        if (amount == physical) return useful;
        return useful * (amount / physical);
    }

    static double loadUseful(CompoundTag tag, double physical) {
        if (physical <= 0) return 0;
        // Legacy saves did not distinguish the shares; preserve their established output.
        if (!tag.contains(USEFUL_KEY)) return physical;
        if (!tag.contains(USEFUL_KEY, Tag.TAG_DOUBLE)) return 0;
        double value = tag.getDouble(USEFUL_KEY);
        return Double.isFinite(value) && value >= 0 ? value : 0;
    }

    static void saveUseful(CompoundTag tag, double physical, double useful) {
        if (physical > 0) tag.putDouble(USEFUL_KEY, useful);
        else tag.remove(USEFUL_KEY);
    }
}
