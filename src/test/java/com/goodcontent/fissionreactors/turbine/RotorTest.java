package com.goodcontent.fissionreactors.turbine;

import org.junit.jupiter.api.Test;

import java.util.List;

import static com.goodcontent.fissionreactors.turbine.Rotor.Stage.*;
import static org.junit.jupiter.api.Assertions.*;

class RotorTest {
    @Test void statorsChangeExpansionAndInertiaButDoNotConsumeSteam() {
        var blades = new Rotor(2, 1, List.of(EXTREME, SIC), 4);
        var staged = new Rotor(2, 1, List.of(EXTREME, STATOR, SIC), 4);
        assertEquals(1600, blades.ratedFlow());
        assertEquals(blades.ratedFlow(), staged.ratedFlow());
        assertTrue(staged.nextRpm(0, 1600, 1) < blades.nextRpm(0, 1600, 1));
        assertThrows(IllegalArgumentException.class, () -> new Rotor(1, 1, List.of(STATOR), 4));
    }

    @Test void reservesExhaustBeforeAcceptingAnyInput() {
        Rotor rotor = new Rotor(1, 1, List.of(STEEL), 4);
        assertEquals(0, rotor.acceptedFlow(800, 1000, 3, 4));
        assertEquals(1, rotor.acceptedFlow(800, 1000, 7, 4));
        assertEquals(15, rotor.acceptedFlow(15, 1000, 1000, 4));
        assertEquals(600, rotor.acceptedFlow(1000, 2000, 4000, 4));
        assertEquals(800, rotor.acceptedFlow(1000, 1000, 4000, 4));
        assertEquals(800, rotor.acceptedFlow(2000, 1000, 8000, 4));
        assertEquals(0, rotor.acceptedFlow(1000, 0, 8000, 4));
    }

    @Test void zeroCoilInertiaSpinsUpAndCoastsToRest() {
        Rotor rotor = new Rotor(1, 1, List.of(STEEL, STEEL), 1.4 * 1.4);
        double rpm = rotor.nextRpm(0, rotor.ratedFlow(), 1);
        assertEquals(80 / (1 + 10 / Math.sqrt(2)), rpm, 1e-9);
        for (int i = 0; i < 200; i++) rpm = rotor.nextRpm(rpm, rotor.ratedFlow(), 1);
        assertEquals(80, rpm, 1e-8);
        assertTrue(rotor.nextRpm(rpm, 0, 1) > 0);
        for (int i = 0; i < 200; i++) rpm = rotor.nextRpm(rpm, 0, 1);
        assertEquals(0, rpm);
    }

    @Test void sustainedOverfeedCanBreakBearingsAndReducedFlowRelievesTension() {
        Rotor rotor = new Rotor(1, 1, List.of(STEEL), 4);
        assertEquals(0, rotor.nextTension(0, 420));
        double tension = 0;
        for (int i = 0; i < 2600; i++) tension = rotor.nextTension(tension, 800);
        assertTrue(tension > 1);
        assertTrue(rotor.nextTension(tension, 0) < tension);
    }
}
