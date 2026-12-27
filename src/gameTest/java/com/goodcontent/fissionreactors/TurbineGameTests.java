package com.goodcontent.fissionreactors;

import com.goodcontent.fissionreactors.turbine.GeneratingBearingEntity;
import com.goodcontent.fissionreactors.turbine.TurbinePart;
import com.goodcontent.fissionreactors.turbine.TurbinePartEntity;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import org.patryk3211.powergrid.collections.ModdedBlocks;
import org.patryk3211.powergrid.collections.ModdedItems;
import org.patryk3211.powergrid.electricity.deviceconnector.DeviceConnectorBlock;
import org.patryk3211.powergrid.electricity.wire.BlockWireEndpoint;
import org.patryk3211.powergrid.electricity.wire.HangingWireEntity;
import org.patryk3211.powergrid.kinetics.generator.inductionrotor.CommutatorBlockEntity;
import org.patryk3211.powergrid.kinetics.generator.inductionrotor.InductionRotorBlockEntity;
import org.patryk3211.powergrid.kinetics.generator.rotor.RotorBehaviour;
import org.patryk3211.powergrid.kinetics.generator.winding.WindingBlock;

import static com.goodcontent.fissionreactors.turbine.TurbinePart.*;
import static net.minecraftforge.fluids.capability.IFluidHandler.FluidAction.*;

@GameTestHolder(BetterNuclearEngineering.ID)
@PrefixGameTestTemplate(false)
public final class TurbineGameTests {
    private static final BlockPos CONTROL = new BlockPos(3, 3, 1);
    private static final BlockPos POWER = CONTROL.north();
    private static final BlockPos INPUT = new BlockPos(1, 2, 2);
    private static final BlockPos OUTPUT = new BlockPos(5, 2, 2);
    private static final BlockPos COUPLING = new BlockPos(6, 3, 3);
    private static final BlockPos SHAFT_OUT = COUPLING.east();
    private static final BlockPos BLADE = new BlockPos(2, 3, 2);
    private static final int CHARGE = 80_000;
    // ZeroCore 2.1.47 batches multiblock changes on a world-wide 20-tick countdown.
    private static final int ASSEMBLY = 25;

    static void build(GameTestHelper test) {
        for (int x = 1; x <= 5; x++) {
            for (int y = 1; y <= 5; y++) {
                for (int z = 1; z <= 5; z++) {
                    BlockPos pos = new BlockPos(x, y, z);
                    TurbinePart part;
                    if (pos.equals(CONTROL)) part = CONTROLLER;
                    else if (pos.equals(INPUT)) part = INLET;
                    else if (pos.equals(OUTPUT)) part = OUTLET;
                    else if (y == 3 && z == 3) part = x == 1 || x == 5 ? BEARING : SHAFT;
                    else if (x == 1 || x == 5 || y == 1 || y == 5 || z == 1 || z == 5) part = CASING;
                    else if (y == 3 || z == 3) part = STEEL;
                    else continue;
                    test.setBlock(pos, NuclearContent.turbine(part));
                }
            }
        }
        test.setBlock(COUPLING, NuclearContent.COUPLING.get().defaultBlockState().setValue(BlockStateProperties.FACING, Direction.EAST));
        test.setBlock(SHAFT_OUT, AllBlocks.SHAFT.getDefaultState().setValue(BlockStateProperties.AXIS, Direction.Axis.X));
    }

    private static TurbinePartEntity control(GameTestHelper test) {
        return (TurbinePartEntity) test.getBlockEntity(CONTROL);
    }

    static IFluidHandler port(GameTestHelper test, BlockPos pos, Direction side) {
        return test.getBlockEntity(pos).getCapability(ForgeCapabilities.FLUID_HANDLER, side).orElseThrow(
                () -> new IllegalStateException("Missing fluid port at " + pos));
    }

    @GameTest(template = "turbine", timeoutTicks = 200)
    public static void steamToShaft(GameTestHelper test) {
        build(test);
        test.runAtTickTime(ASSEMBLY, () -> {
            test.assertTrue(control(test).isMachineAssembled(), "ZeroCore did not assemble the rotor");
            IFluidHandler in = port(test, INPUT, Direction.WEST);
            IFluidHandler out = port(test, OUTPUT, Direction.EAST);
            FluidStack steam = new FluidStack(NuclearContent.HIGH_PRESSURE_STEAM.get(), CHARGE);
            test.assertTrue(!test.getBlockEntity(INPUT).getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.EAST).isPresent(), "Port exposed inside");
            test.assertTrue(out.fill(steam, EXECUTE) == 0, "Outlet accepted input");
            test.assertTrue(in.fill(new FluidStack(Fluids.WATER, 100), EXECUTE) == 0, "Cold water accepted as steam");
            test.assertTrue(in.fill(steam, SIMULATE) == CHARGE && in.getFluidInTank(0).isEmpty(), "Simulation mutated inlet");
            test.assertTrue(in.fill(steam, EXECUTE) == CHARGE && in.drain(1, EXECUTE).isEmpty(), "Input port must be fill-only");
        });
        test.runAtTickTime(ASSEMBLY + 5, () -> {
            test.assertTrue(port(test, INPUT, Direction.WEST).getFluidInTank(0).getAmount() == CHARGE, "Unpowered rotor consumed steam");
            test.setBlock(POWER, Blocks.REDSTONE_BLOCK);
        });
        test.runAtTickTime(ASSEMBLY + 33, () -> {
            GeneratingBearingEntity generator = (GeneratingBearingEntity) test.getBlockEntity(COUPLING);
            KineticBlockEntity shaft = (KineticBlockEntity) test.getBlockEntity(SHAFT_OUT);
            test.assertTrue(generator.getGeneratedSpeed() > 0 && generator.calculateAddedStressCapacity() > 0, "No generated RPM or stress capacity");
            test.assertTrue(shaft.getSpeed() == generator.getGeneratedSpeed() && !shaft.isOverStressed(), "Shaft did not receive rotation");
            test.setBlock(POWER, Blocks.AIR);
        });
        test.runAtTickTime(ASSEMBLY + 36, () -> {
            IFluidHandler in = port(test, INPUT, Direction.WEST);
            int used = CHARGE - in.getFluidInTank(0).getAmount();
            test.assertTrue(used > 0 && used < CHARGE, "Expected partial charge consumed");
            FluidStack exhaust = port(test, OUTPUT, Direction.EAST).drain(Integer.MAX_VALUE, EXECUTE);
            test.assertTrue(exhaust.getFluid() == NuclearContent.EXHAUST_STEAM.get() && exhaust.getAmount() == 4 * used, "Exhaust not conserved");
            test.assertTrue(((KineticBlockEntity) test.getBlockEntity(SHAFT_OUT)).getSpeed() > 0, "Rotor did not coast");
        });
        test.runAtTickTime(ASSEMBLY + 160, () -> {
            test.assertTrue(port(test, OUTPUT, Direction.EAST).getFluidInTank(0).isEmpty(), "Stopped rotor produced exhaust");
            test.assertTrue(((KineticBlockEntity) test.getBlockEntity(SHAFT_OUT)).getSpeed() == 0, "Shaft kept spinning");
            test.succeed();
        });
    }

    @GameTest(template = "turbine", timeoutTicks = 120)
    public static void drivesPowerGridGenerator(GameTestHelper test) {
        generator(test, false);
    }

    @GameTest(template = "turbine", timeoutTicks = 150)
    public static void drivesExternalResistor(GameTestHelper test) {
        generator(test, true);
    }

    private static void generator(GameTestHelper test, boolean external) {
        build(test);
        BlockPos clutch = SHAFT_OUT.east();
        BlockPos rotor = clutch.east();
        BlockPos brushes = rotor.east();
        test.setBlock(clutch, ModdedBlocks.GENERATOR_CLUTCH.getDefaultState().setValue(BlockStateProperties.FACING, Direction.WEST));
        test.setBlock(rotor, ModdedBlocks.GENERATOR_INDUCTION_ROTOR.getDefaultState().setValue(BlockStateProperties.AXIS, Direction.Axis.X));
        test.setBlock(brushes, ModdedBlocks.GENERATOR_COMMUTATOR.getDefaultState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST));
        for (int part = 0; part < 3; part++) {
            test.setBlock(rotor.above().offset(0, 0, part - 1), ModdedBlocks.WINDING.getDefaultState()
                    .setValue(WindingBlock.AXIS, Direction.Axis.Z).setValue(WindingBlock.ALONG_FIRST_AXIS, true)
                    .setValue(WindingBlock.PART, part));
        }
        BlockPos resistor = brushes.south(2);
        if (external) {
            test.setBlock(resistor.below(), Blocks.STONE);
            test.setBlock(resistor, ModdedBlocks.RESISTOR.getDefaultState());
        }
        BlockPos connector = rotor.above(2).north();
        test.setBlock(connector, ModdedBlocks.DEVICE_CONNECTOR.getDefaultState()
                .setValue(DeviceConnectorBlock.FACING, Direction.DOWN).setValue(DeviceConnectorBlock.POLARIZED, true));
        test.runAtTickTime(ASSEMBLY, () -> {
            // Close the field circuit with ordinary Power Grid wires. No forced speed or field.
            for (int terminal = 0; terminal < 2; terminal++) {
                var wire = HangingWireEntity.create(test.getLevel(),
                        new BlockWireEndpoint(test.absolutePos(brushes), terminal),
                        new BlockWireEndpoint(test.absolutePos(connector), terminal), ModdedItems.WIRE.asStack(), null);
                test.assertTrue(test.getLevel().addFreshEntity(wire), "Failed to attach field wire");
                if (external) {
                    var branch = HangingWireEntity.create(test.getLevel(),
                            new BlockWireEndpoint(test.absolutePos(brushes), terminal),
                            new BlockWireEndpoint(test.absolutePos(resistor), terminal), ModdedItems.WIRE.asStack(), null);
                    test.assertTrue(test.getLevel().addFreshEntity(branch), "Failed to attach load wire");
                }
            }
            port(test, INPUT, Direction.WEST).fill(new FluidStack(NuclearContent.HIGH_PRESSURE_STEAM.get(), CHARGE), EXECUTE);
            test.setBlock(POWER, Blocks.REDSTONE_BLOCK);
        });
        test.runAtTickTime(ASSEMBLY + 44, () -> {
            var load = (KineticBlockEntity) test.getBlockEntity(clutch);
            test.assertTrue(load.getSpeed() > 0 && !load.isOverStressed(), "Power Grid clutch not driven");
            var source = ((CommutatorBlockEntity) test.getBlockEntity(brushes)).getAssemblySource();
            var induction = (InductionRotorBlockEntity) test.getBlockEntity(rotor);
            float velocity = induction.getBehaviour(RotorBehaviour.TYPE).getAngularVelocity();
            test.assertTrue(velocity > 0, "Induction rotor did not turn at clutch speed " + load.getSpeed());
            test.assertTrue(source != null && Math.abs(source.getVoltage()) > 0 && Math.abs(source.getCurrent()) > 0,
                    "No Power Grid field current; source=" + source + ", rotor=" + velocity + ", field=" + induction.totalField.get());
            if (!external) test.succeed();
        });
        if (external) for (int tick : new int[]{70, 90, 110}) {
            test.runAtTickTime(tick, () -> {
                var load = (org.patryk3211.powergrid.electricity.resistor.ResistorBlockEntity) test.getBlockEntity(resistor);
                var circuit = load.getElectricBehaviour();
                double voltage = circuit.getTerminal(0).getVoltage() - circuit.getTerminal(1).getVoltage();
                double watts = voltage * voltage / load.getValue();
                test.assertTrue(Double.isFinite(watts) && watts > 0, "No external dissipation at " + tick + ": " + watts);
                if (tick == 110) test.succeed();
            });
        }
    }

    @GameTest(template = "turbine", timeoutTicks = 210)
    public static void fullExhaustStopsConsumptionUntilDrained(GameTestHelper test) {
        build(test);
        test.runAtTickTime(ASSEMBLY, () -> {
            IFluidHandler inlet = port(test, INPUT, Direction.WEST);
            int capacity = inlet.getTankCapacity(0);
            test.assertTrue(capacity == 125_000, "Expected a 5x5x5 turbine");
            inlet.fill(new FluidStack(NuclearContent.HIGH_PRESSURE_STEAM.get(), capacity), EXECUTE);
            test.setBlock(POWER, Blocks.REDSTONE_BLOCK);
        });
        test.runAtTickTime(ASSEMBLY + 100, () -> {
            IFluidHandler outlet = port(test, OUTPUT, Direction.EAST);
            test.assertTrue(outlet.getFluidInTank(0).getAmount() == 500_000, "Exhaust never filled");
            port(test, INPUT, Direction.WEST).fill(new FluidStack(NuclearContent.HIGH_PRESSURE_STEAM.get(), 100), EXECUTE);
        });
        test.runAtTickTime(ASSEMBLY + 110, () -> {
            test.assertTrue(port(test, INPUT, Direction.WEST).getFluidInTank(0).getAmount() == 100, "Blocked exhaust wasted steam");
            port(test, OUTPUT, Direction.EAST).drain(7, EXECUTE);
        });
        test.runAtTickTime(ASSEMBLY + 120, () -> {
            test.assertTrue(port(test, INPUT, Direction.WEST).getFluidInTank(0).getAmount() == 99, "Partial exhaust overran a batch");
            test.assertTrue(port(test, OUTPUT, Direction.EAST).getFluidInTank(0).getAmount() == 499_997, "Lost fractional exhaust space");
            port(test, OUTPUT, Direction.EAST).drain(400, EXECUTE);
        });
        test.runAtTickTime(ASSEMBLY + 130, () -> {
            test.assertTrue(port(test, INPUT, Direction.WEST).getFluidInTank(0).isEmpty(), "Rotor did not resume");
            test.assertTrue(port(test, OUTPUT, Direction.EAST).getFluidInTank(0).getAmount() == 499_993, "Resume lost or duplicated steam");
            test.succeed();
        });
    }

    @GameTest(template = "turbine", timeoutTicks = 160)
    public static void mixedStageCannotAssembleAndBreakingStopsOutput(GameTestHelper test) {
        build(test);
        test.setBlock(BLADE, NuclearContent.turbine(STATOR));
        test.runAtTickTime(ASSEMBLY, () -> {
            test.assertTrue(!control(test).isMachineAssembled(), "Mixed blade and stator stage formed");
            test.setBlock(BLADE, NuclearContent.turbine(STEEL));
        });
        test.runAtTickTime(2 * ASSEMBLY, () -> {
            test.assertTrue(control(test).isMachineAssembled(), "Rotor did not assemble after repair");
            IFluidHandler cached = port(test, INPUT, Direction.WEST);
            cached.fill(new FluidStack(NuclearContent.HIGH_PRESSURE_STEAM.get(), CHARGE), EXECUTE);
            FluidStack[] beforeBreak = new FluidStack[2];
            test.setBlock(POWER, Blocks.REDSTONE_BLOCK);
            test.runAtTickTime(2 * ASSEMBLY + 28, () -> {
                test.assertTrue(((KineticBlockEntity) test.getBlockEntity(SHAFT_OUT)).getSpeed() > 0, "No shaft drive before break");
                beforeBreak[0] = cached.getFluidInTank(0).copy();
                beforeBreak[1] = port(test, OUTPUT, Direction.EAST).getFluidInTank(0).copy();
                test.setBlock(BLADE, Blocks.AIR);
            });
            test.runAtTickTime(2 * ASSEMBLY + 32, () -> {
                test.assertTrue(((KineticBlockEntity) test.getBlockEntity(SHAFT_OUT)).getSpeed() == 0, "Drive survived a broken rotor");
            });
            test.runAtTickTime(3 * ASSEMBLY + 28, () -> {
                test.assertTrue(!control(test).isMachineAssembled(), "Incomplete rotor still assembled");
                test.assertTrue(cached.fill(new FluidStack(NuclearContent.HIGH_PRESSURE_STEAM.get(), 10), EXECUTE) == 0, "Detached port still accepts fluid");
                test.assertTrue(((KineticBlockEntity) test.getBlockEntity(SHAFT_OUT)).getSpeed() == 0, "Disconnected shaft retained drive");
                test.setBlock(POWER, Blocks.AIR);
                test.setBlock(BLADE, NuclearContent.turbine(STEEL));
            });
            test.runAtTickTime(4 * ASSEMBLY + 28, () -> {
                test.assertTrue(control(test).isMachineAssembled(), "Repaired turbine not assembled");
                var fresh = port(test, INPUT, Direction.WEST);
                var steam = fresh.getFluidInTank(0);
                var exhaust = port(test, OUTPUT, Direction.EAST).getFluidInTank(0);
                test.assertTrue(steam.getAmount() > 0 && exhaust.getAmount() > 0 && 4 * steam.getAmount() + exhaust.getAmount() == 4 * CHARGE,
                    "Reassembly lost or duplicated fluid");
                test.assertTrue(steam.isFluidStackIdentical(beforeBreak[0]) && exhaust.isFluidStackIdentical(beforeBreak[1]),
                    "Breaking the rotor changed tank fluid identities or amounts");
                var probe = new FluidStack(NuclearContent.HIGH_PRESSURE_STEAM.get(), 10);
                test.assertTrue(cached.fill(probe, SIMULATE) == 0 && fresh.fill(probe, SIMULATE) == 10,
                    "A stale handler revived, or a freshly acquired handler could not use the repaired inlet");
            });
            test.runAtTickTime(4 * ASSEMBLY + 53, () -> {
                test.assertTrue(((KineticBlockEntity) test.getBlockEntity(SHAFT_OUT)).getSpeed() == 0, "New rotor inherited speed from broken shaft");
                test.succeed();
            });
        });
    }
}
