package com.goodcontent.fissionreactors.mixin;

import com.goodcontent.fissionreactors.BetterNuclearEngineering;
import com.goodcontent.fissionreactors.Catalog;
import com.goodcontent.fissionreactors.Radiation;
import com.simibubi.create.content.processing.basin.BasinBlockEntity;
import com.simibubi.create.content.processing.basin.BasinRecipe;
import net.minecraft.world.item.crafting.Recipe;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Observe completed decay batches only; never alter Create's recipe selection, costs or outputs. */
@Mixin(value=BasinRecipe.class,remap=false)
abstract class BasinRadiationMixin {
    @Inject(method="apply(Lcom/simibubi/create/content/processing/basin/BasinBlockEntity;Lnet/minecraft/world/item/crafting/Recipe;Z)Z",at=@At("RETURN"))
    private static void bne$afterBatch(BasinBlockEntity basin, Recipe<?> recipe, boolean test, CallbackInfoReturnable<Boolean> result) {
        if(test || !result.getReturnValueZ() || !recipe.getId().getNamespace().equals(BetterNuclearEngineering.ID)) return;
        String path=recipe.getId().getPath();
        if(!path.startsWith("mixing/decay/")) return;
        var decay=Catalog.DATA.decay().get(path.substring("mixing/decay/".length()));
        if(decay!=null) Radiation.release(basin.getLevel(),basin.getBlockPos(),decay.radiation());
    }
}
