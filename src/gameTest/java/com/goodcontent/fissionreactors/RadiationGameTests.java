package com.goodcontent.fissionreactors;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.AnvilUpdateEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(BetterNuclearEngineering.ID)
@PrefixGameTestTemplate(false)
public final class RadiationGameTests {
    @GameTest(template="turbine")
    public static void liningAndExposure(GameTestHelper t) {
        var player=t.makeMockSurvivalPlayer();
        var pos=t.absolutePos(new BlockPos(2,2,2));
        player.setPos(pos.getCenter());
        var lining=new ItemStack(Catalog.item("radiation_lining"));
        var helmet=new ItemStack(Items.IRON_HELMET);
        helmet.setDamageValue(12);
        var event=new AnvilUpdateEvent(helmet,lining,"",0,player);
        MinecraftForge.EVENT_BUS.post(event);
        var result=event.getOutput();
        t.assertTrue(result.is(Items.IRON_HELMET) && result.getDamageValue()==12 && event.getMaterialCost()==1 && event.getCost()==1,"Invalid lining application");
        for(var invalid:new ItemStack[]{result,new ItemStack(Items.STICK)}) {
            var rejected=new AnvilUpdateEvent(invalid,lining,"",0,player);
            MinecraftForge.EVENT_BUS.post(rejected);
            t.assertTrue(rejected.getOutput().isEmpty(),"Lined invalid item or stacked protection");
        }
        Radiation.release(t.getLevel(),pos,1);
        double field=Radiation.ambient(t.getLevel(),pos);
        player.tickCount=20;
        Radiation.exposure(new LivingEvent.LivingTickEvent(player));
        double first=player.getPersistentData().getDouble("BneDose");
        t.assertTrue(first>0 && Math.abs(first-field*20)<1e-8,"Incorrect initial exposure");
        player.setItemSlot(EquipmentSlot.HEAD,ItemStack.of(result.save(new CompoundTag())));
        player.tickCount=40;
        Radiation.exposure(new LivingEvent.LivingTickEvent(player));
        double second=player.getPersistentData().getDouble("BneDose");
        t.assertTrue(Math.abs(second-first*Math.pow(1-5e-7,20)-20*field*field/(field+1))<1e-8,"Shield or cumulative dose lost");
        var clone=t.makeMockPlayer();
        Radiation.clone(new PlayerEvent.Clone(clone,player,false));
        t.assertTrue(clone.getPersistentData().getDouble("BneDose")==second,"Dimension transfer erased exposure");
        t.succeed();
    }

    @GameTest(template="turbine")
    public static void carriedStackContaminatesOncePerSecond(GameTestHelper t) {
        var player=t.makeMockSurvivalPlayer();
        var pos=t.absolutePos(new BlockPos(2,2,2));
        player.setPos(pos.getCenter());
        var fuel=new ItemStack(Catalog.item("leu_233_ni"),3);
        player.getInventory().setItem(0,fuel);
        double initial=Radiation.ambient(t.getLevel(),pos);
        for(int i=1;i<=39;i++) {
            player.tickCount=i;
            Radiation.exposure(new LivingEvent.LivingTickEvent(player));
        }
        double delta=Radiation.ambient(t.getLevel(),pos)-initial;
        t.assertTrue(delta>0 && Math.abs(delta-3*Radiation.activity("leu_233_ni"))<1e-10,"Wrong stack emission: "+delta);
        t.succeed();
    }
}
