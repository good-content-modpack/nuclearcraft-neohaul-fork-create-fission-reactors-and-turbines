package com.goodcontent.fissionreactors;

import com.goodcontent.fissionreactors.plant.PlantBlock;
import com.goodcontent.fissionreactors.plant.PlantEntity;
import com.goodcontent.fissionreactors.turbine.GeneratingBearingBlock;
import com.goodcontent.fissionreactors.turbine.GeneratingBearingEntity;
import com.goodcontent.fissionreactors.turbine.TurbineBlock;
import com.goodcontent.fissionreactors.turbine.TurbinePart;
import com.goodcontent.fissionreactors.turbine.TurbinePartEntity;
import com.simibubi.create.api.stress.BlockStressValues;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.material.Fluid;
import net.minecraftforge.client.extensions.common.IClientFluidTypeExtensions;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fluids.FluidType;
import net.minecraftforge.fluids.ForgeFlowingFluid;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import java.util.EnumMap;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.function.Consumer;
import java.util.function.Supplier;

import static com.goodcontent.fissionreactors.BetterNuclearEngineering.ID;

public final class NuclearContent {
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, ID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, ID);
    private static final DeferredRegister<BlockEntityType<?>> ENTITIES = DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, ID);
    private static final DeferredRegister<FluidType> TYPES = DeferredRegister.create(ForgeRegistries.Keys.FLUID_TYPES, ID);
    private static final DeferredRegister<Fluid> FLUIDS = DeferredRegister.create(ForgeRegistries.FLUIDS, ID);

    private static final Map<TurbinePart, RegistryObject<TurbineBlock>> TURBINE = new EnumMap<>(TurbinePart.class);
    static {
        for (TurbinePart part : TurbinePart.values()) {
            TURBINE.put(part, block(part.id, () -> new TurbineBlock(part)));
        }
    }

    public static final RegistryObject<BlockEntityType<TurbinePartEntity>> TURBINE_ENTITY = ENTITIES.register("turbine_part",
            () -> BlockEntityType.Builder.of(TurbinePartEntity::new,
                    TURBINE.values().stream().map(RegistryObject::get).toArray(Block[]::new)).build(null));
    public static final RegistryObject<GeneratingBearingBlock> COUPLING = block("create_turbine_rotor_bearing", GeneratingBearingBlock::new);
    public static final RegistryObject<BlockEntityType<GeneratingBearingEntity>> COUPLING_ENTITY = ENTITIES.register("create_turbine_rotor_bearing",
            () -> BlockEntityType.Builder.of(GeneratingBearingEntity::new, COUPLING.get()).build(null));

    public static final RegistryObject<ForgeFlowingFluid.Source> HIGH_PRESSURE_STEAM = processFluid("high_pressure_steam", 600, 0xFFDDEBFF);
    public static final RegistryObject<ForgeFlowingFluid.Source> EXHAUST_STEAM = processFluid("exhaust_steam", 500, 0xFFABB1BD);

    private static final Map<String, RegistryObject<PlantBlock>> PLANT = new LinkedHashMap<>();
    private static final Map<String, RegistryObject<Block>> STOCK = new LinkedHashMap<>();
    static {
        for (String metal : new String[]{"uranium", "thorium"}) {
            String name = metal + "_block";
            var stock = BLOCKS.register(name, () -> new Block(Block.Properties.copy(net.minecraft.world.level.block.Blocks.IRON_BLOCK)));
            STOCK.put(name, stock);
            ITEMS.register(name, () -> new BlockItem(stock.get(), new Item.Properties()) {
                @Override public boolean onEntityItemUpdate(ItemStack stack, ItemEntity drop) { return updateDroppedStock(stack, drop); }
            });
        }
        Catalog.DATA.blocks().forEach((name, part) -> PLANT.put(name, block(name, () -> new PlantBlock(name, part))));
        for (String name : Catalog.DATA.items()) ITEMS.register(name, () -> new Item(new Item.Properties()) {
            @Override public boolean onEntityItemUpdate(ItemStack stack, ItemEntity drop) { return updateDroppedStock(stack, drop); }
        });
        for (String name : Catalog.DATA.fluids()) {
            if (name.equals("high_pressure_steam") || name.equals("exhaust_steam")) continue;
            boolean hot = name.endsWith("_hot") || name.endsWith("_heated");
            processFluid(name, name.startsWith("molten_") ? 1223 : hot ? 800 : name.endsWith("steam") ? 450 : 300,
                    hot ? 0xFFFF9852 : 0xFF606060 | (name.hashCode() & 0x009F9F9F));
        }
    }
    public static final RegistryObject<BlockEntityType<PlantEntity>> PLANT_ENTITY = ENTITIES.register("plant_part",
            () -> BlockEntityType.Builder.of(PlantEntity::new, PLANT.values().stream().map(RegistryObject::get).toArray(Block[]::new)).build(null));
    public static PlantBlock plant(String name) { return PLANT.get(name).get(); }

    private static boolean updateDroppedStock(ItemStack stack, ItemEntity drop) {
        if (!drop.level().isClientSide && drop.tickCount % 20 == 0) {
            double activity = Radiation.activity(stack);
            if (activity > 0) Radiation.release(drop.level(), drop.blockPosition(), activity);
        }
        return false;
    }

    public static TurbineBlock turbine(TurbinePart part) {
        return TURBINE.get(part).get();
    }

    private static <T extends Block> RegistryObject<T> block(String name, Supplier<T> factory) {
        RegistryObject<T> block = BLOCKS.register(name, factory);
        ITEMS.register(name, () -> new BlockItem(block.get(), new Item.Properties()));
        return block;
    }

    // Closed-loop process fluids: tank and pipe only, no world source blocks or buckets.
    private static RegistryObject<ForgeFlowingFluid.Source> processFluid(String name, int temperature, int tint) {
        String base = name.replaceFirst("_(hot|exhaust)$", "");
        boolean gas = name.endsWith("steam") || Catalog.DATA.cooling().containsKey(base + "_fission_gas_cooler");
        var type = TYPES.register(name, () -> new FluidType(FluidType.Properties.create()
                .density(gas ? -1 : 1000).temperature(temperature).descriptionId("fluid." + ID + "." + name)) {
            @Override
            public void initializeClient(Consumer<IClientFluidTypeExtensions> consumer) {
                consumer.accept(new IClientFluidTypeExtensions() {
                    @Override public ResourceLocation getStillTexture() { return ResourceLocation.parse("minecraft:block/water_still"); }
                    @Override public ResourceLocation getFlowingTexture() { return ResourceLocation.parse("minecraft:block/water_flow"); }
                    @Override public int getTintColor() { return tint; }
                });
            }
        });
        RegistryObject<Fluid> source = RegistryObject.create(ResourceLocation.fromNamespaceAndPath(ID, name), ForgeRegistries.FLUIDS);
        RegistryObject<Fluid> flowing = RegistryObject.create(ResourceLocation.fromNamespaceAndPath(ID, "flowing_" + name), ForgeRegistries.FLUIDS);
        var properties = new ForgeFlowingFluid.Properties(type, source, flowing);
        FLUIDS.register("flowing_" + name, () -> new ForgeFlowingFluid.Flowing(properties));
        return FLUIDS.register(name, () -> new ForgeFlowingFluid.Source(properties));
    }

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        ENTITIES.register(bus);
        TYPES.register(bus);
        FLUIDS.register(bus);
        bus.addListener(NuclearContent::setup);
        bus.addListener(NuclearContent::creativeTab);
    }

    private static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            BlockStressValues.CAPACITIES.register(COUPLING.get(), () -> 1024.0);
            BlockStressValues.setGeneratorSpeed(256, true).accept(COUPLING.get());
        });
    }

    private static void creativeTab(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.REDSTONE_BLOCKS) {
            TURBINE.values().forEach(event::accept);
            event.accept(COUPLING.get());
            PLANT.values().forEach(event::accept);
        } else if (event.getTabKey() == CreativeModeTabs.INGREDIENTS) {
            STOCK.values().forEach(event::accept);
            Catalog.DATA.items().forEach(name -> event.accept(Catalog.item(name)));
        }
    }

    private NuclearContent() {}
}
