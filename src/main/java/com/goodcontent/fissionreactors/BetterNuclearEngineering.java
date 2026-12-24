package com.goodcontent.fissionreactors;

import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

@Mod(BetterNuclearEngineering.ID)
public final class BetterNuclearEngineering {
    public static final String ID = "fission_reactors";

    public BetterNuclearEngineering(FMLJavaModLoadingContext context) {
        NuclearContent.register(context.getModEventBus());
    }
}
