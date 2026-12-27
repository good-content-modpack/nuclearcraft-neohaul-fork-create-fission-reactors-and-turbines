package com.goodcontent.fissionreactors.turbine;

import java.util.List;

/** Mechanical adaptation of Neohaul TurbineLogic. All flow rates are mB/t, speed is RPM. */
public final class Rotor {
    public enum Stage {
        STEEL(1.4, 1), EXTREME(1.6, 1.1), SIC(1.8, 1.2), STATOR(0.75, 0);

        final double expansion;
        final double efficiency;

        Stage(double expansion, double efficiency) {
            this.expansion = expansion;
            this.efficiency = efficiency;
        }
    }

    private static final int FLOW_PER_BLADE = 100;
    private static final double RPM_PER_ANGULAR_SPEED = 80;
    private final int ratedFlow;
    private final int bearings;
    private final double spinUpInertia;
    private final double coastFactor;
    private final double ratedRpm;

    public Rotor(int shaftWidth, int bladeLength, List<Stage> stages, double idealExpansion) {
        if (shaftWidth < 1 || bladeLength < 1 || idealExpansion <= 0) {
            throw new IllegalArgumentException("Invalid rotor geometry or expansion");
        }
        int blades = 0;
        double expansion = 1;
        double efficiency = 0;
        for (int depth = 0; depth < stages.size(); depth++) {
            Stage stage = stages.get(depth);
            if (stage != Stage.STATOR) {
                double ideal = Math.pow(idealExpansion, (depth + 0.5) / stages.size());
                efficiency += stage.efficiency * ideality(ideal, expansion * Math.sqrt(stage.expansion));
                blades++;
            }
            expansion *= stage.expansion;
        }
        if (blades == 0) throw new IllegalArgumentException("At least one blade stage is required");
        ratedFlow = 4 * shaftWidth * bladeLength * blades * FLOW_PER_BLADE;
        bearings = 2 * shaftWidth * shaftWidth;
        int inertia = shaftWidth * (shaftWidth + 4 * bladeLength) * stages.size();
        // Neohaul's zero-coil case has different effective inertia during acceleration and decay.
        spinUpInertia = inertia / Math.sqrt(bearings);
        double coastInertia = inertia * Math.sqrt(bearings);
        coastFactor = coastInertia / (coastInertia + Math.log1p(coastInertia) + 1);
        // Route expansion losses to the mechanical output instead of a separate electrical branch.
        ratedRpm = RPM_PER_ANGULAR_SPEED * efficiency / blades * ideality(idealExpansion, expansion);
    }

    private static double ideality(double ideal, double actual) {
        return Math.min(ideal, actual) / Math.max(ideal, actual);
    }

    public int ratedFlow() {
        return ratedFlow;
    }

    public int acceptedFlow(int available, int capacity, int outputSpace, int expansion) {
        // Tank pressure permits up to double throughput. Reserve the full exhaust volume first.
        if (available <= 0 || capacity <= 0) return 0;
        double pressure = Math.min(1.0, (double) available / capacity);
        int limit = (int) (ratedFlow * (1.0 + pressure));
        return Math.min(Math.min(available, limit), Math.max(0, outputSpace) / expansion);
    }

    public double nextRpm(double rpm, int flow, double spinUp) {
        if (flow == 0) {
            double coasting = rpm * coastFactor;
            return coasting < 0.001 ? 0 : coasting;
        }
        double target = ratedRpm * flow / ratedFlow;
        return (spinUpInertia * rpm + spinUp * target) / (spinUpInertia + spinUp);
    }

    public double nextTension(double tension, int flow) {
        double excess = (double) flow / ratedFlow - 1.05;
        double change = excess > 0 ? Math.min(1, excess) : -Math.sqrt(-excess);
        return Math.max(0, tension + change / (1200 * bearings));
    }
}
