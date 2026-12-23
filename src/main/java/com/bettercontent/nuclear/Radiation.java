package com.bettercontent.nuclear;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.event.AnvilUpdateEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.*;

/** Sparse per-dimension contamination. Diffusion never loads or generates a chunk. */
@Mod.EventBusSubscriber(modid=BetterNuclearEngineering.ID)
public final class Radiation extends SavedData {
    private static final String DOSE="BneDose", SHIELD="BneShielding";
    private static final double FLOOR=1e-14;
    private final Map<Long,Double> fields=new HashMap<>();
    private static Radiation data(ServerLevel world) {
        return world.getDataStorage().computeIfAbsent(Radiation::load,Radiation::new,"better_nuclear_engineering_radiation");
    }
    private static Radiation load(CompoundTag tag) {
        var result=new Radiation();
        for(String key:tag.getAllKeys()) result.fields.put(Long.parseLong(key),tag.getDouble(key));
        return result;
    }
    @Override public CompoundTag save(CompoundTag tag) {
        fields.forEach((pos,value)->tag.putDouble(Long.toString(pos),value));return tag;
    }
    public static void release(Level world,BlockPos pos,double n) {
        if(world instanceof ServerLevel server && n>0 && Double.isFinite(n)) {
            Radiation field=data(server);field.fields.merge(ChunkPos.asLong(pos),n,Double::sum);field.setDirty();
        }
    }
    public static double ambient(ServerLevel world,BlockPos pos) { return data(world).fields.getOrDefault(ChunkPos.asLong(pos),0d); }
    @SubscribeEvent public static void diffuse(TickEvent.LevelTickEvent event) {
        if(event.phase!=TickEvent.Phase.END || !(event.level instanceof ServerLevel world) || world.getGameTime()%20!=0) return;
        var field=data(world);
        if(field.fields.isEmpty()) return;
        var next=new HashMap<Long,Double>();
        field.fields.forEach((key,n)->{
            var c=new ChunkPos(key);
            if(!world.hasChunk(c.x,c.z)) { next.put(key,n);return; }
            double left=n*Math.pow(.999,20);
            for(var dir:net.minecraft.core.Direction.Plane.HORIZONTAL) {
                int x=c.x+dir.getStepX(),z=c.z+dir.getStepZ();
                if(!world.hasChunk(x,z)) continue;
                long neighbor=ChunkPos.asLong(x,z);double gap=n-field.fields.getOrDefault(neighbor,0d);
                if(gap>n*.5 && gap*.025>FLOOR) { next.merge(neighbor,gap*.025,Double::sum);left-=gap*.025; }
            }
            if(left>FLOOR) next.merge(key,left,Double::sum);
        });
        field.fields.clear();field.fields.putAll(next);field.setDirty();
    }
    public static double activity(String name) {
        if(name.isEmpty()) return 0;
        double fraction=name.endsWith("_portion") || name.endsWith("_nugget")?1d/9:name.equals("uranium_block") || name.equals("thorium_block")?9:1;
        String key=name;
        if(key.endsWith("_recovery_batch")) { key="depleted_"+key.substring(0,key.length()-15);fraction=9; }
        while(!key.isEmpty()) {
            var value=Catalog.DATA.activity().get(key);
            if(value!=null) return fraction*value;
            int end=key.lastIndexOf('_');if(end<0) break;key=key.substring(0,end);
        }
        return 0;
    }
    public static double activity(ItemStack stack) { return stack.isEmpty()?0:stack.getCount()*activity(Catalog.key(stack.getItem())); }
    private static double protection(ItemStack armor) { return armor.hasTag()?armor.getTag().getDouble(SHIELD):0; }
    public static double attenuate(double raw,double resistance) { return raw<=0?0:raw*raw/(raw+resistance); }
    @SubscribeEvent public static void shield(AnvilUpdateEvent e) {
        if(!Catalog.key(e.getRight().getItem()).equals("radiation_lining") || protection(e.getLeft())>0) return;
        for(String slot:List.of("helmet","chestplate","leggings","boots")) if(e.getLeft().is(TagKey.create(Registries.ITEM,Catalog.id("shielding_"+slot)))) {
            var armor=e.getLeft().copy();armor.getOrCreateTag().putDouble(SHIELD,1);
            e.setCost(1);e.setMaterialCost(1);e.setOutput(armor);return;
        }
    }
    @SubscribeEvent public static void tooltip(ItemTooltipEvent e) {
        double n=activity(e.getItemStack());
        if(n>0) e.getToolTip().add(Component.literal(String.format(Locale.ROOT,"Radioactive: %.3g Rad/t",n)));
        if(protection(e.getItemStack())>0) e.getToolTip().add(Component.literal("Radiation shielding +1"));
        if(Catalog.key(e.getItemStack().getItem()).equals("radiation_lining")) e.getToolTip().add(Component.translatableWithFallback(
                "item.better_nuclear_engineering.radiation_lining.tooltip", "Apply to iron, diamond or netherite armor in an anvil"));
    }
    @SubscribeEvent public static void clone(PlayerEvent.Clone e) {
        if(!e.isWasDeath()) e.getEntity().getPersistentData().putDouble(DOSE,e.getOriginal().getPersistentData().getDouble(DOSE));
    }
    @SubscribeEvent public static void exposure(LivingEvent.LivingTickEvent e) {
        LivingEntity living=e.getEntity();
        if(!(living.level() instanceof ServerLevel world) || living.tickCount%20!=0 || living.isSpectator()) return;
        double carried=0,resistance=0;
        if(living instanceof Player player) {
            if(player.isCreative()) return;
            for(int i=0;i<player.getInventory().getContainerSize();i++) carried+=activity(player.getInventory().getItem(i));
            if(carried>0) release(world,living.blockPosition(),carried);
        }
        var tag=living.getPersistentData();double prior=tag.getDouble(DOSE);
        double field=ambient(world,living.blockPosition());
        if(field==0 && prior==0) return;
        for(var armor:living.getArmorSlots()) resistance+=protection(armor);
        double rate=attenuate(field,resistance);
        double dose=Math.max(0,prior*Math.pow(1-(living instanceof Player?5e-7:.001),20)+rate*20);
        tag.putDouble(DOSE,dose);
        // Neohaul's thresholds are percentages of the default player limit of 1,000 Rad.
        dose/=10;
        if(dose>=40) living.addEffect(new MobEffectInstance(MobEffects.WEAKNESS,60));
        if(dose>=55) living.addEffect(new MobEffectInstance(MobEffects.DIG_SLOWDOWN,60));
        if(dose>=70) living.addEffect(new MobEffectInstance(MobEffects.HUNGER,60));
        if(dose>=80) living.addEffect(new MobEffectInstance(MobEffects.POISON,60));
        if(dose>=90) living.addEffect(new MobEffectInstance(MobEffects.WITHER,60));
        if(dose>=100) living.hurt(world.damageSources().magic(),Float.MAX_VALUE);
        if(living instanceof Player player && (rate>=.001 || dose>=40) && living.tickCount%100==0)
            player.displayClientMessage(Component.literal(String.format(Locale.ROOT,"Exposure %.2f%% | %.3g Rad/t",dose,rate)),true);
    }
}
