package com.goodcontent.fissionreactors.plant;

import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PlantPortBoundariesTest {
    @Test void onlyAnEmptyMainHandCanToggle() {
        assertFalse(PortInteraction.canToggle(InteractionHand.MAIN_HAND,false));
        assertFalse(PortInteraction.canToggle(InteractionHand.OFF_HAND,true));
        assertTrue(PortInteraction.canToggle(InteractionHand.MAIN_HAND,true));
        assertFalse(PortInteraction.canToggle(InteractionHand.OFF_HAND,false));
    }

    @Test void namesReachTheClientAsComponentsInsteadOfFlattenedText() {
        var message=Component.literal("Input");
        var fluid=Component.translatable("fluid.example.salt");
        var item=Component.translatable("item.example.rod");
        PortInteraction.appendFluid(message,144,fluid);
        PortInteraction.appendItem(message,3,item);
        assertSame(fluid,message.getSiblings().get(1));
        assertSame(item,message.getSiblings().get(3));
        assertEquals(": 144 mB ",message.getSiblings().get(0).getString());
        assertEquals(" | 3 × ",message.getSiblings().get(2).getString());
    }

    @Test void overheatingAfterCapacityReductionIsClampedOnlyForDisplay() {
        var accounting=new ReactorHeat(3000,3000);
        assertEquals(1495.15,ThermalOutlet.reportedTemperature(accounting.physical(),1));
        assertEquals(3000,accounting.physical());
        assertEquals(400,ThermalOutlet.reportedTemperature(200,2));
        assertEquals(300,ThermalOutlet.reportedTemperature(0,1));
    }

    @Test void transferQuoteRejectsInvalidAmountsAndUsesBothBounds() {
        for (double bad:new double[]{-37,0,Double.NaN,Double.NEGATIVE_INFINITY,Double.POSITIVE_INFINITY})
            assertEquals(0,ThermalOutlet.boundedTransfer(bad,10,5));
        assertEquals(3,ThermalOutlet.boundedTransfer(3,10,5));
        assertEquals(5,ThermalOutlet.boundedTransfer(50,10,5));
        assertEquals(10,ThermalOutlet.boundedTransfer(50,10,Double.POSITIVE_INFINITY));
    }
}
