package com.goodcontent.fissionreactors;

import com.google.gson.Gson;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.registries.ForgeRegistries;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** The same pinned Neohaul records drive registration, processing, the simulation and EMI. */
public final class Catalog {
    public record Part(String role, String family, String material) {
        public boolean exchanger() { return family.equals("hx") || family.equals("cond"); }
        public boolean interior() {
            return switch (role) {
                case "cooling", "shield", "conductor", "irradiator", "fuel", "moderator", "reflector", "tube", "baffle" -> true;
                default -> false;
            };
        }
    }
    public record Fuel(String family, String spent, int intrinsic, int criticality, double time, int heat,
                       double efficiency, double radiation, double decayFactor, boolean selfPriming) {}
    public record Cooling(String kind, String material, String coolant, String rule, int rate) {}
    public record Moderator(int fluxFactor, double efficiency) {}
    public record Reflector(double reflectivity, double efficiency) {}
    public record Irradiation(String result, long flux, double radiation) {}
    public record Decay(List<String> inputs, String result, double radiation) {}
    public record Data(Map<String, Part> blocks, List<String> items, List<String> fluids,
                       Map<String,Fuel> fuels, Map<String,Cooling> cooling, Map<String,Moderator> moderator,
                       Map<String,Reflector> reflector, Map<String,Irradiation> irradiation,
                       Map<String,Decay> decay, Map<String,Double> activity) {}
    public static final Data DATA = load();

    private static Data load() {
        try (var stream = Objects.requireNonNull(Catalog.class.getResourceAsStream("/nuclear_catalog.json"));
             var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            Data data = new Gson().fromJson(reader, Data.class);
            if (data.fuels.size()!=135 || data.cooling.size()!=80) throw new IllegalStateException("Incomplete nuclear catalog");
            return data;
        } catch (IOException e) { throw new ExceptionInInitializerError(e); }
    }

    public static ResourceLocation id(String name) { return ResourceLocation.fromNamespaceAndPath(BetterNuclearEngineering.ID, name); }
    public static Item item(String name) { return Objects.requireNonNull(findItem(name), name); }
    public static Fluid fluid(String name) { return Objects.requireNonNull(findFluid(name), name); }
    /** Default registry entries are not successful lookups for missing products. */
    public static Item findItem(String name) {
        var key=id(name);
        return ForgeRegistries.ITEMS.containsKey(key)?ForgeRegistries.ITEMS.getValue(key):null;
    }
    public static Fluid findFluid(String name) {
        if(name.equals("water")) return Fluids.WATER;
        var key=id(name);
        return ForgeRegistries.FLUIDS.containsKey(key)?ForgeRegistries.FLUIDS.getValue(key):null;
    }
    private static String key(ResourceLocation id) {
        return id != null && id.getNamespace().equals(BetterNuclearEngineering.ID) ? id.getPath() : "";
    }
    public static String key(Item item) { return key(ForgeRegistries.ITEMS.getKey(item)); }
    public static String key(Fluid fluid) { return fluid==Fluids.WATER ? "water" : key(ForgeRegistries.FLUIDS.getKey(fluid)); }
    private Catalog() {}
}
