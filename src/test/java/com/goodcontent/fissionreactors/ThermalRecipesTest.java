package com.goodcontent.fissionreactors;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ThermalRecipesTest {
    @Test void everyExchangerTubeRecipeHasACompatibleShell() {
        for (var tube : ThermalRecipes.COOL.values()) {
            assertTrue(ThermalRecipes.HEAT.values().stream().anyMatch(shell ->
                tube.fromK() >= shell.toK() && tube.toK() >= shell.fromK()), tube.in());
        }
        assertFalse(ThermalRecipes.COOL.containsKey("low_quality_steam"));
        assertTrue(ThermalRecipes.CONDENSE.containsKey("low_quality_steam"));
    }
}
