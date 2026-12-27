package com.goodcontent.fissionreactors.plant;

import com.goodcontent.fissionreactors.ThermalRecipes.Step;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

/** Preserve the contact and temperature profile that paid for buffered exchanger heat. */
final class ExchangerEscrow {
    record Source(long inlet, String recipe) {
        CompoundTag save() {
            var tag = new CompoundTag(); tag.putLong("Inlet", inlet); tag.putString("Recipe", recipe); return tag;
        }
        static Source load(CompoundTag tag) {
            if (!tag.contains("Inlet", Tag.TAG_LONG) || !tag.contains("Recipe", Tag.TAG_STRING)) return null;
            var key = tag.getString("Recipe");
            return key.isBlank() || key.length() > 256 ? null : new Source(tag.getLong("Inlet"), key);
        }
    }
    record Exchange(int hotBatches, int coldBatches, double remaining, Source source) {}

    private ExchangerEscrow() {}

    static Exchange plan(double available, Source paidBy, Source contact, Step hot, Step cold,
                         int hotLimit, int coldLimit, double conductance) {
        if (!Double.isFinite(available) || available < 0 || hot == null || cold == null || coldLimit <= 0
                || !Double.isFinite(conductance) || conductance <= 0 || hot.heat() <= 0 || cold.heat() <= 0
                || !Double.isFinite(hot.heat()) || !Double.isFinite(cold.heat())
                || hot.fromK() < cold.toK() || hot.toK() < cold.fromK()) return null;
        if (paidBy != null && !paidBy.equals(contact)) return null;

        int hotBatches = (int) Math.min(hotLimit, Math.ceil(Math.max(0,
                Math.min(conductance, coldLimit * cold.heat()) - available) / hot.heat()));
        double funded = available + hotBatches * hot.heat();
        int coldBatches = (int) Math.min(coldLimit, Math.min(funded, Math.max(cold.heat(), conductance)) / cold.heat());
        if (hotBatches == 0 && coldBatches == 0) return null;
        double spent = coldBatches * cold.heat();
        double remaining = funded - spent;
        // Unlabelled legacy heat can follow only a live compatible recipe. Do not mislabel a shared old remainder.
        Source source = remaining <= 0 ? null : paidBy != null ? paidBy : spent >= available ? contact : null;
        return new Exchange(hotBatches, coldBatches, remaining, source);
    }
}
