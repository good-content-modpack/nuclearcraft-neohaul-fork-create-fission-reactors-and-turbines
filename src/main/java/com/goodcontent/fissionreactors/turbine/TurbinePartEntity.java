package com.goodcontent.fissionreactors.turbine;

import com.goodcontent.fissionreactors.NuclearContent;
import it.zerono.mods.zerocore.lib.multiblock.cuboid.AbstractCuboidMultiblockPart;
import it.zerono.mods.zerocore.lib.multiblock.cuboid.PartPosition;
import it.zerono.mods.zerocore.lib.multiblock.validation.IMultiblockValidator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.fluids.capability.templates.FluidTank;

public final class TurbinePartEntity extends AbstractCuboidMultiblockPart<TurbineController> {
    final TurbinePart part;
    final SteamCycle cycle;
    private LazyOptional<IFluidHandler> capability = LazyOptional.empty();

    public TurbinePartEntity(BlockPos pos, BlockState state) {
        super(NuclearContent.TURBINE_ENTITY.get(), pos, state);
        part = ((TurbineBlock) state.getBlock()).part;
        // The physical controller owns the inventory, not ZeroCore's movable save delegate.
        cycle = part == TurbinePart.CONTROLLER ? new SteamCycle(this) : null;
    }

    @Override public Class<TurbineController> getControllerType() { return TurbineController.class; }
    @Override public TurbineController createController() { return new TurbineController(getPartWorldOrFail()); }
    @Override public void onMachineActivated() {}
    @Override public void onMachineDeactivated() {}

    @Override
    public boolean isGoodForPosition(PartPosition position, IMultiblockValidator validator) {
        return switch (part) {
            case CASING -> position.isFace() || position.isFrame();
            case CONTROLLER, BEARING, INLET, OUTLET -> position.isFace();
            default -> position == PartPosition.Interior;
        };
    }

    @Override
    public CompoundTag syncDataTo(CompoundTag tag, SyncReason reason) {
        super.syncDataTo(tag, reason);
        if (cycle != null) cycle.save(tag);
        return tag;
    }

    @Override
    public void syncDataFrom(CompoundTag tag, SyncReason reason) {
        super.syncDataFrom(tag, reason);
        if (cycle != null && tag.contains("Inlet")) cycle.load(tag);
    }

    @Override
    public <T> LazyOptional<T> getCapability(Capability<T> cap, Direction side) {
        if (cap == ForgeCapabilities.FLUID_HANDLER && (part == TurbinePart.INLET || part == TurbinePart.OUTLET)) {
            if (!isMachineAssembled() || isRemoved() || (side != null && getOutwardDirection().orElse(null) != side)) {
                return LazyOptional.empty();
            }
            if (!capability.isPresent()) capability = LazyOptional.of(Port::new);
            return capability.cast();
        }
        return super.getCapability(cap, side);
    }

    @Override
    public void onPostMachineBroken() {
        super.onPostMachineBroken();
        if (cycle != null && level != null && !level.isClientSide) cycle.disassemble();
        capability.invalidate();
        capability = LazyOptional.empty();
    }

    @Override
    public void invalidateCaps() {
        super.invalidateCaps();
        capability.invalidate();
        capability = LazyOptional.empty();
    }

    /** Cached pipes must not retain access to a former controller after a split or chunk unload. */
    private final class Port implements IFluidHandler {
        private final boolean inlet = part == TurbinePart.INLET;

        private FluidTank tank() {
            if (isRemoved() || !isMachineAssembled()) return null;
            return getMultiblockController().map(c -> c.tank(inlet)).orElse(null);
        }

        @Override public int getTanks() { return 1; }

        @Override public int getTankCapacity(int index) {
            FluidTank tank = tank();
            return tank == null ? 0 : tank.getCapacity();
        }

        @Override public FluidStack getFluidInTank(int index) {
            FluidTank tank = tank();
            return tank == null ? FluidStack.EMPTY : tank.getFluid().copy();
        }

        @Override public boolean isFluidValid(int index, FluidStack stack) {
            FluidTank tank = tank();
            return inlet && tank != null && tank.isFluidValid(stack);
        }

        @Override public int fill(FluidStack stack, FluidAction action) {
            FluidTank tank = tank();
            return inlet && tank != null && tank.getSpace() > 0 ? tank.fill(stack, action) : 0;
        }

        @Override public FluidStack drain(FluidStack stack, FluidAction action) {
            FluidTank tank = tank();
            return inlet || tank == null ? FluidStack.EMPTY : tank.drain(stack, action);
        }

        @Override public FluidStack drain(int amount, FluidAction action) {
            FluidTank tank = tank();
            return inlet || tank == null ? FluidStack.EMPTY : tank.drain(amount, action);
        }
    }
}
