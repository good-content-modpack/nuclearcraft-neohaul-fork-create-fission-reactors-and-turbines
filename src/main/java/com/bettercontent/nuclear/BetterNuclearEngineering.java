package com.bettercontent.nuclear;

import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

@Mod(BetterNuclearEngineering.ID)
public final class BetterNuclearEngineering {
    public static final String ID = "better_nuclear_engineering";

    public BetterNuclearEngineering(FMLJavaModLoadingContext context) {
        NuclearContent.register(context.getModEventBus());
    }
}
