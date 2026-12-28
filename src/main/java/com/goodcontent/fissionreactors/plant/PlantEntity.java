package com.goodcontent.fissionreactors.plant;

import com.goodcontent.heatpipes.api.IThermalBody;
import com.goodcontent.heatpipes.api.ThermalCapabilities;
import com.goodcontent.fissionreactors.Catalog;
import com.goodcontent.fissionreactors.NuclearContent;
import com.goodcontent.fissionreactors.ThermalRecipes;
import it.zerono.mods.zerocore.lib.multiblock.cuboid.AbstractCuboidMultiblockPart;
import it.zerono.mods.zerocore.lib.multiblock.cuboid.PartPosition;
import it.zerono.mods.zerocore.lib.multiblock.validation.IMultiblockValidator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.fluids.capability.templates.FluidTank;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemStackHandler;

/** Each port owns its own inventory. Splitting, merging and unloading never copy controller inventories. */
public final class PlantEntity extends AbstractCuboidMultiblockPart<PlantController> {
    final String name, role;
    final Catalog.Part part;
    final FluidTank tank;
    final ItemStackHandler items;
    final FuelState rod;
    boolean output;
    double heat, usefulHeat;
    ExchangerEscrow.Source exchangeSource;
    long irradiation;
    String target="";
    private boolean changed;
    private LazyOptional<IFluidHandler> fluidCap=LazyOptional.empty();
    private LazyOptional<IItemHandler> itemCap=LazyOptional.empty();
    private LazyOptional<IThermalBody> heatCap=LazyOptional.empty();

    public PlantEntity(BlockPos pos, BlockState state) {
        super(NuclearContent.PLANT_ENTITY.get(),pos,state);
        PlantBlock block=(PlantBlock)state.getBlock();
        name=block.name;
        part=block.part;
        role=part.role();
        output=role.equals("outlet");
        rod=role.equals("fuel") ? new FuelState() : null;
        boolean liquidFuel=role.equals("fuel_port") && part.family().equals("msr");
        tank=(liquidFuel || switch (role) {
            case "inlet","outlet","vent","coolant_port","emergency" -> true;
            default -> false;
        }) ? new FluidTank(64000) { @Override protected void onContentsChanged() { inventoryChanged(); } } : null;
        items=(role.equals("irradiator_port") || role.equals("fuel_port") && !liquidFuel) ? new ItemStackHandler(4) {
            @Override protected void onContentsChanged(int slot) { inventoryChanged(); }
        } : null;
    }

    @Override public Class<PlantController> getControllerType() { return PlantController.class; }
    @Override public PlantController createController() { return new PlantController(getPartWorldOrFail()); }
    @Override public void onMachineActivated() {}
    @Override public void onMachineDeactivated() {}
    @Override public boolean isGoodForPosition(PartPosition position, IMultiblockValidator v) {
        if (part.interior()) return position==PartPosition.Interior;
        return position.isFace() || position.isFrame() && role.equals("casing");
    }
    boolean powered() { return level.hasNeighborSignal(worldPosition); }
    private void inventoryChanged() { changed=true;setChanged(); }
    void sendChanges() {
        if(changed) { changed=false;notifyBlockUpdate(); }
    }
    boolean switchable() { return !part.exchanger() && (tank!=null || items!=null); }
    void toggle() {
        if (tank!=null && !tank.isEmpty()) return;
        if (items!=null) for (int i=0;i<items.getSlots();i++) if (!items.getStackInSlot(i).isEmpty()) return;
        output=!output;
        resetCaps();
        inventoryChanged();sendChanges();
        level.updateNeighborsAt(worldPosition,getBlockState().getBlock());
    }
    Component status() {
        if (tank!=null || items!=null) {
            var text=Component.literal(output?"Output":"Input");
            if(tank!=null && !tank.isEmpty()) PortInteraction.appendFluid(text,tank.getFluidAmount(),tank.getFluid().getDisplayName());
            if(items!=null) for(int i=0;i<items.getSlots();i++) {
                var stack=items.getStackInSlot(i);
                if(!stack.isEmpty()) PortInteraction.appendItem(text,stack.getCount(),stack.getHoverName());
            }
            return text;
        }
        if(role.equals("monitor") && level instanceof net.minecraft.server.level.ServerLevel world) {
            double ambient=com.goodcontent.fissionreactors.Radiation.ambient(world,worldPosition);
            return Component.literal(String.format(java.util.Locale.ROOT,"Local contamination %.4g Rad/t | ",ambient))
                    .append(getMultiblockController().map(PlantController::status).orElse(Component.literal("Offline")));
        }
        return getMultiblockController().map(PlantController::status).orElse(Component.literal("Waiting for assembly"));
    }
    @Override public CompoundTag syncDataTo(CompoundTag tag, SyncReason reason) {
        super.syncDataTo(tag,reason);
        if(tank!=null) tag.put("Tank",tank.writeToNBT(new CompoundTag()));
        if(items!=null) tag.put("Items",items.serializeNBT());
        if(rod!=null) tag.put("Fuel",rod.save());
        if(switchable()) tag.putBoolean("Output",output);
        if(heat>0) tag.putDouble("Heat",heat); else tag.remove("Heat");
        if(part.interior() && !part.exchanger()) ReactorHeat.saveUseful(tag,heat,usefulHeat);
        if(heat>0 && exchangeSource!=null) tag.put("ExchangeSource",exchangeSource.save()); else tag.remove("ExchangeSource");
        if(!target.isEmpty()) { tag.putString("Target",target);tag.putLong("Irradiation",irradiation); }
        return tag;
    }
    @Override public void syncDataFrom(CompoundTag tag, SyncReason reason) {
        super.syncDataFrom(tag,reason);
        if(tank!=null && tag.contains("Tank")) tank.readFromNBT(tag.getCompound("Tank"));
        if(items!=null && tag.contains("Items")) items.deserializeNBT(tag.getCompound("Items"));
        if(rod!=null && tag.contains("Fuel")) rod.load(tag.getCompound("Fuel"));
        if(switchable()) output=tag.getBoolean("Output");
        heat=tag.getDouble("Heat");
        if(part.interior() && !part.exchanger()) {
            if(!Double.isFinite(heat) || heat<0) heat=0;
            usefulHeat=ReactorHeat.loadUseful(tag,heat);
        }
        exchangeSource=part.exchanger() && role.equals("control") && heat>0
            ? ExchangerEscrow.Source.load(tag.getCompound("ExchangeSource")) : null;
        target=tag.getString("Target");irradiation=tag.getLong("Irradiation");
    }
    @Override public <T> LazyOptional<T> getCapability(Capability<T> cap, Direction side) {
        if(online() && (side==null || getOutwardDirection().orElse(null)==side)) {
            if(cap==ForgeCapabilities.FLUID_HANDLER && tank!=null) {
                if(!fluidCap.isPresent()) fluidCap=LazyOptional.of(FluidPort::new);
                return fluidCap.cast();
            }
            if(cap==ForgeCapabilities.ITEM_HANDLER && items!=null) {
                if(!itemCap.isPresent()) itemCap=LazyOptional.of(ItemPort::new);
                return itemCap.cast();
            }
            if(cap==ThermalCapabilities.BODY && role.equals("heat")) {
                if(!heatCap.isPresent()) heatCap=LazyOptional.of(()->new ThermalOutlet(this));
                return heatCap.cast();
            }
        }
        return super.getCapability(cap,side);
    }
    boolean online() { return !isRemoved() && isMachineAssembled() && testOnController(PlantController::ready); }
    private void resetCaps() {
        itemCap.invalidate(); fluidCap.invalidate(); heatCap.invalidate();
        itemCap=LazyOptional.empty(); fluidCap=LazyOptional.empty(); heatCap=LazyOptional.empty();
    }
    @Override public void onPostMachineBroken() { super.onPostMachineBroken(); resetCaps(); }
    @Override public void invalidateCaps() { super.invalidateCaps(); resetCaps(); }

    private final class FluidPort implements IFluidHandler {
        @Override public int getTanks() { return 1; }
        @Override public int getTankCapacity(int i) { return tank.getCapacity(); }
        @Override public FluidStack getFluidInTank(int i) { return online()?tank.getFluid().copy():FluidStack.EMPTY; }
        @Override public boolean isFluidValid(int i,FluidStack stack) {
            if(!online() || output || stack.isEmpty() || stack.hasTag() && !stack.getTag().isEmpty()) return false;
            String key=Catalog.key(stack.getFluid());
            return switch(role) {
                case "fuel_port" -> isFuel(key);
                case "coolant_port" -> part.material().equals(key);
                case "vent" -> key.equals("water") || key.equals("preheated_water");
                case "emergency" -> ThermalRecipes.EMERGENCY.in().equals(key);
                case "inlet" -> testOnController(c->c.accepts(PlantEntity.this,key));
                default -> false;
            };
        }
        @Override public int fill(FluidStack s, FluidAction a) { return isFluidValid(0,s)?tank.fill(s,a):0; }
        @Override public FluidStack drain(FluidStack s,FluidAction a) { return online() && output?tank.drain(s,a):FluidStack.EMPTY; }
        @Override public FluidStack drain(int n,FluidAction a) { return online() && output?tank.drain(n,a):FluidStack.EMPTY; }
    }
    private boolean isFuel(String key) {
        var fuel=Catalog.DATA.fuels().get(key);
        return fuel!=null && fuel.family().equals(part.family());
    }
    private final class ItemPort implements IItemHandler {
        @Override public int getSlots() { return items.getSlots(); }
        @Override public int getSlotLimit(int slot) { return items.getSlotLimit(slot); }
        @Override public ItemStack getStackInSlot(int slot) { return online()?items.getStackInSlot(slot).copy():ItemStack.EMPTY; }
        @Override public boolean isItemValid(int slot,ItemStack s) {
            if(!online() || output || s.isEmpty()) return false;
            String key=Catalog.key(s.getItem());
            return role.equals("fuel_port") ? isFuel(key) : Catalog.DATA.irradiation().containsKey(key);
        }
        @Override public ItemStack insertItem(int slot,ItemStack s,boolean simulate) { return isItemValid(slot,s)?items.insertItem(slot,s,simulate):s; }
        @Override public ItemStack extractItem(int slot,int n,boolean simulate) { return online() && output?items.extractItem(slot,n,simulate):ItemStack.EMPTY; }
    }
}
