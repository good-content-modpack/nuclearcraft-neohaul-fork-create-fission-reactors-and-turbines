package com.goodcontent.fissionreactors.turbine;

public enum TurbinePart {
    CASING("turbine_casing"),
    CONTROLLER("turbine_controller"),
    INLET("turbine_inlet"),
    OUTLET("turbine_outlet"),
    BEARING("turbine_rotor_bearing"),
    SHAFT("turbine_rotor_shaft"),
    STEEL("steel_turbine_rotor_blade", Rotor.Stage.STEEL),
    EXTREME("extreme_alloy_turbine_rotor_blade", Rotor.Stage.EXTREME),
    SIC("sic_turbine_rotor_blade", Rotor.Stage.SIC),
    STATOR("standard_turbine_rotor_stator", Rotor.Stage.STATOR);

    public final String id;
    final Rotor.Stage stage;

    TurbinePart(String id) {
        this(id, null);
    }

    TurbinePart(String id, Rotor.Stage stage) {
        this.id = id;
        this.stage = stage;
    }
}
