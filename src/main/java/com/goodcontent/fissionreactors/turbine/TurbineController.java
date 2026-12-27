package com.goodcontent.fissionreactors.turbine;

import it.zerono.mods.zerocore.lib.multiblock.IMultiblockController;
import it.zerono.mods.zerocore.lib.multiblock.IMultiblockPart;
import it.zerono.mods.zerocore.lib.multiblock.cuboid.AbstractCuboidMultiblockController;
import it.zerono.mods.zerocore.lib.multiblock.validation.IMultiblockValidator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraftforge.fluids.capability.templates.FluidTank;

import java.util.ArrayList;
import java.util.List;

/** ZeroCore owns attachment and shell validation. The rotor is scanned only on structural changes. */
public final class TurbineController extends AbstractCuboidMultiblockController<TurbineController> {
    private static final int CLEARANCE_CHECKS_PER_TICK = 256;
    private final List<TurbinePartEntity> bearings = new ArrayList<>();
    private final List<GeneratingBearingEntity> couplings = new ArrayList<>();
    private TurbinePartEntity control;
    private Rotor rotor, lowExpansionRotor;
    private RotorClearance<BlockPos> clearance;

    public TurbineController(Level level) { super(level); }

    @Override
    protected boolean isMachineWhole(IMultiblockValidator validator) {
        clearGeometry();
        if (!super.isMachineWhole(validator)) return false;

        Direction flow = null;
        Direction outlet = null;
        for (var connected : getConnectedParts()) {
            TurbinePartEntity tile = (TurbinePartEntity) connected;
            switch (tile.part) {
                case CONTROLLER -> {
                    if (control != null) return invalid(validator, "controller");
                    control = tile;
                }
                case INLET -> {
                    Direction direction = tile.getOutwardDirection().orElseThrow().getOpposite();
                    if (flow != null && flow != direction) return invalid(validator, "valves");
                    flow = direction;
                }
                case OUTLET -> {
                    Direction direction = tile.getOutwardDirection().orElseThrow();
                    if (outlet != null && outlet != direction) return invalid(validator, "valves");
                    outlet = direction;
                }
                case BEARING -> bearings.add(tile);
            }
        }
        if (control == null) return invalid(validator, "controller");
        if (flow == null || outlet != flow) return invalid(validator, "valves");
        return scanRotor(flow, validator);
    }

    private boolean scanRotor(Direction flow, IMultiblockValidator validator) {
        BlockPos min = getBoundingBox().getMin();
        BlockPos max = getBoundingBox().getMax();
        Direction u = flow.getAxis() == Direction.Axis.X ? Direction.UP : Direction.EAST;
        Direction v = flow.getAxis() == Direction.Axis.Z ? Direction.UP : Direction.SOUTH;
        BlockPos span = max.subtract(min);
        int diameter = span.get(u.getAxis()) - 1;
        int length = span.get(flow.getAxis()) - 1;
        int width = (int) Math.sqrt(bearings.size() / 2.0);
        int radius = (diameter - width) / 2;
        if (diameter != span.get(v.getAxis()) - 1 || width == 0 || radius < 1 || width + 2 * radius != diameter
                || bearings.size() != 2 * width * width) return invalid(validator, "bearings");

        BlockPos origin = min.relative(u).relative(v);
        if (flow.getAxisDirection() == Direction.AxisDirection.NEGATIVE) origin = origin.relative(flow.getOpposite(), length + 1);
        List<Rotor.Stage> stages = new ArrayList<>();
        List<BlockPos> air = new ArrayList<>();
        for (int depth = 0; depth <= length + 1; depth++) {
            BlockPos plane = origin.relative(flow, depth);
            boolean end = depth == 0 || depth == length + 1;
            Rotor.Stage stage = null;
            for (int x = 0; x < diameter; x++) {
                for (int y = 0; y < diameter; y++) {
                    boolean centerX = x >= radius && x < radius + width;
                    boolean centerY = y >= radius && y < radius + width;
                    if (end && !(centerX && centerY)) continue;
                    BlockPos pos = plane.relative(u, x).relative(v, y);
                    if (!getWorld().hasChunkAt(pos)) return invalid(validator, "incomplete");
                    if (!centerX && !centerY) {
                        if (!getWorld().isEmptyBlock(pos)) return invalid(validator, "clearance");
                        air.add(pos);
                        continue;
                    }
                    if (!(getWorld().getBlockEntity(pos) instanceof TurbinePartEntity tile) || !containsPart(tile)) {
                        return invalid(validator, "incomplete");
                    }
                    if (centerX && centerY) {
                        if (tile.part != (end ? TurbinePart.BEARING : TurbinePart.SHAFT)) return invalid(validator, "shaft");
                    } else {
                        if (tile.part.stage == null || (stage != null && stage != tile.part.stage)) return invalid(validator, "stage");
                        stage = tile.part.stage;
                    }
                }
            }
            if (!end) stages.add(stage);
        }
        if (stages.stream().allMatch(s -> s == Rotor.Stage.STATOR)) return invalid(validator, "blades");
        rotor = new Rotor(width, radius, stages, 4);
        lowExpansionRotor = new Rotor(width, radius, stages, 2);
        clearance = new RotorClearance<>(air);
        control.cycle.resize((diameter + 2) * (diameter + 2) * (length + 2));
        return true;
    }

    private static boolean invalid(IMultiblockValidator validator, String issue) {
        validator.setLastError("fission_reactors.turbine." + issue);
        return false;
    }

    FluidTank tank(boolean inlet) {
        if (control == null || control.isRemoved() || rotor == null) return null;
        return inlet ? control.cycle.input : control.cycle.output;
    }

    @Override
    protected boolean updateServer() {
        if (rotor == null || clearance == null || control == null || control.isRemoved()) return false;
        Level level = getWorld();
        if (!clearance.check(CLEARANCE_CHECKS_PER_TICK, pos -> level.hasChunkAt(pos) && level.isEmptyBlock(pos))) {
            // Jammed or unavailable clearance cannot consume fluid or publish shaft rotation. Keep the tanks intact.
            if (control.cycle.rpm() != 0) control.cycle.disassemble();
            return false;
        }
        if (control.cycle.tick(rotor, lowExpansionRotor, level.hasNeighborSignal(control.getBlockPos()))) {
            // Destroy the stressed end bearings. ZeroCore schedules normal disassembly on removal.
            for (var bearing : List.copyOf(bearings)) level.destroyBlock(bearing.getBlockPos(), false);
            return false;
        }
        double rpm = control.cycle.rpm();
        if (rpm == 0) return false;
        for (var bearing : bearings) {
            Direction outward = bearing.getOutwardDirection().orElseThrow();
            BlockPos pos = bearing.getBlockPos().relative(outward);
            if (level.hasChunkAt(pos) && level.getBlockEntity(pos) instanceof GeneratingBearingEntity coupling && coupling.faces(outward)) {
                couplings.add(coupling);
            }
        }
        for (var coupling : couplings) coupling.sample(rpm / couplings.size());
        couplings.clear();
        // Only the physical controller stores mutable state; SteamCycle marks its own chunk dirty.
        return false;
    }

    private void clearGeometry() {
        control = null;
        rotor = lowExpansionRotor = null;
        clearance = null;
        bearings.clear();
        couplings.clear();
    }

    @Override protected int getMinimumNumberOfPartsForAssembledMachine() { return 66; } // 5x5x3 shell
    @Override protected int getMaximumXSize() { return 26; }
    @Override protected int getMaximumYSize() { return 26; }
    @Override protected int getMaximumZSize() { return 26; }
    @Override protected int getMinimumXSize() { return 3; }
    @Override protected int getMinimumYSize() { return 3; }
    @Override protected int getMinimumZSize() { return 3; }
    @Override protected boolean isBlockGoodForFrame(Level w, int x, int y, int z, IMultiblockValidator v) { return false; }
    @Override protected boolean isBlockGoodForTop(Level w, int x, int y, int z, IMultiblockValidator v) { return false; }
    @Override protected boolean isBlockGoodForBottom(Level w, int x, int y, int z, IMultiblockValidator v) { return false; }
    @Override protected boolean isBlockGoodForSides(Level w, int x, int y, int z, IMultiblockValidator v) { return false; }
    @Override protected boolean isBlockGoodForInterior(Level w, int x, int y, int z, IMultiblockValidator v) {
        return w.isEmptyBlock(new BlockPos(x, y, z));
    }
    @Override protected void onPartAdded(IMultiblockPart<TurbineController> part) {}
    @Override protected void onPartRemoved(IMultiblockPart<TurbineController> part) { clearGeometry(); }
    @Override protected void onMachineRestored() {}
    @Override protected void onMachinePaused() { clearGeometry(); }
    @Override protected void onMachineDisassembled() { clearGeometry(); }
    @Override protected void onAssimilate(IMultiblockController<TurbineController> other) { clearGeometry(); }
    @Override protected void onAssimilated(IMultiblockController<TurbineController> other) { clearGeometry(); }
    @Override protected void updateClient() {}
}
