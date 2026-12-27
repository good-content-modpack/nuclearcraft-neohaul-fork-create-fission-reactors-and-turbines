package com.goodcontent.fissionreactors.turbine;

import com.goodcontent.fissionreactors.Catalog;
import com.goodcontent.fissionreactors.ThermalRecipes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.templates.FluidTank;

import static net.minecraftforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE;

/** Neohaul steam and working-gas cycles. Blocked rotors coast without consuming fluid. */
final class SteamCycle {
    private int expansion = 4;
    private final TurbinePartEntity owner;
    final FluidTank input;
    final FluidTank output;
    private double rpm;
    private double tension;

    SteamCycle(TurbinePartEntity owner) {
        this.owner = owner;
        input = new FluidTank(0, stack -> ThermalRecipes.TURBINE.containsKey(Catalog.key(stack.getFluid()))) {
            @Override protected void onContentsChanged() { owner.setChanged(); }
        };
        output = new FluidTank(0) {
            @Override protected void onContentsChanged() { owner.setChanged(); }
        };
    }

    void resize(int exteriorVolume) {
        input.setCapacity(1000 * exteriorVolume);
        output.setCapacity(4000 * exteriorVolume);
    }

    boolean tick(Rotor steamRotor, Rotor gasRotor, boolean enabled) {
        var recipe = ThermalRecipes.TURBINE.get(Catalog.key(input.getFluid().getFluid()));
        if (recipe != null) expansion = recipe.give();
        Rotor rotor = expansion == 4 ? steamRotor : gasRotor;
        int flow = enabled && recipe != null ? rotor.acceptedFlow(input.getFluidAmount(), input.getCapacity(), output.getSpace(), expansion) : 0;
        if (flow > 0) {
            var product = Catalog.findFluid(recipe.out());
            FluidStack exhaust = product == null ? FluidStack.EMPTY : new FluidStack(product, flow * expansion);
            if (!exhaust.isEmpty() && (output.isEmpty() || output.getFluid().isFluidEqual(exhaust))) {
                input.drain(flow, EXECUTE);
                output.fill(exhaust, EXECUTE);
            } else {
                flow = 0;
            }
        }
        if (flow == 0 && rpm == 0 && tension == 0) return false;
        rpm = rotor.nextRpm(rpm, flow, 1);
        tension = rotor.nextTension(tension, flow);
        owner.setChanged();
        if (tension <= 1) return false;
        rpm = tension = 0;
        return true;
    }

    double rpm() { return rpm; }

    void disassemble() {
        // A broken shaft cannot preserve angular velocity for a later, different rotor.
        rpm = 0;
        owner.setChanged();
    }

    Component status() {
        return Component.translatable("fission_reactors.turbine.status", Math.round(rpm),
                input.getFluidAmount(), output.getFluidAmount(), Math.round(tension * 100));
    }

    void save(CompoundTag tag) {
        tag.put("Inlet", input.writeToNBT(new CompoundTag()));
        tag.put("Outlet", output.writeToNBT(new CompoundTag()));
        tag.putDouble("RotorRPM", rpm);
        tag.putDouble("BearingTension", tension);
    }

    void load(CompoundTag tag) {
        input.readFromNBT(tag.getCompound("Inlet"));
        output.readFromNBT(tag.getCompound("Outlet"));
        rpm = savedMechanicalValue(tag, "RotorRPM");
        tension = savedMechanicalValue(tag, "BearingTension");
    }

    static double savedMechanicalValue(CompoundTag tag, String key) {
        double value = tag.getDouble(key);
        return Double.isFinite(value) && value > 0 ? value : 0;
    }
}
