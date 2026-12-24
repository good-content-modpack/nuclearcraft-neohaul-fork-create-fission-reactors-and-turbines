package com.goodcontent.fissionreactors;

import java.util.LinkedHashMap;
import java.util.Map;

/** Fluid ratios and heat costs from Neohaul. All amounts are integer mB per operation. */
public final class ThermalRecipes {
    public record Step(String in, int take, String out, int give, double heat, int fromK, int toK) {}
    public static final Map<String, Step> FISSION = new LinkedHashMap<>();
    public static final Map<String, Step> TURBINE = new LinkedHashMap<>();
    public static final Map<String, Step> COOL = new LinkedHashMap<>();
    public static final Map<String, Step> HEAT = new LinkedHashMap<>();
    public static final Map<String, Step> CONDENSE = new LinkedHashMap<>();
    public static final Step EMERGENCY = new Step("emergency_coolant",1,"emergency_coolant_heated",1,128,300,800);

    static {
        add(HEAT,"water",1,"high_pressure_steam",4,64,300,600);
        add(HEAT,"preheated_water",1,"high_pressure_steam",4,32,400,600);
        FISSION.putAll(HEAT);
        add(HEAT,"condensate_water",1,"preheated_water",1,8,350,400);
        add(HEAT,"exhaust_steam",1,"low_pressure_steam",1,1,400,550);
        add(COOL,"high_pressure_steam",1,"low_pressure_steam",4,4,600,550);
        add(COOL,"low_quality_steam",32,"condensate_water",1,2,350,350);
        add(CONDENSE,"exhaust_steam",16,"condensate_water",1,32,550,350);
        add(CONDENSE,"low_quality_steam",32,"condensate_water",1,2,350,350);
        add(TURBINE,"high_pressure_steam",1,"exhaust_steam",4,0,600,550);
        add(TURBINE,"low_pressure_steam",1,"low_quality_steam",2,0,550,350);
        add(TURBINE,"steam",1,"low_quality_steam",2,0,500,350);
        for (var component : Catalog.DATA.cooling().values()) {
            String fluid=component.coolant();
            if (fluid.isEmpty()) continue;
            boolean gas=component.kind().equals("cooler");
            add(FISSION,fluid,1,fluid+"_hot",gas?2:1,gas?48:256,gas?300:400,gas?1000:800);
            add(COOL,fluid+"_hot",gas?2:1,fluid,1,gas?48:256,gas?1000:800,gas?300:400);
            if (gas) {
                add(TURBINE,fluid+"_hot",1,fluid+"_exhaust",2,0,1000,800);
                add(COOL,fluid+"_exhaust",4,fluid,1,24,800,300);
            }
        }
    }
    private static void add(Map<String,Step> recipes,String in,int take,String out,int give,double heat,int from,int to) {
        recipes.put(in,new Step(in,take,out,give,heat,from,to));
    }
    private ThermalRecipes() {}
}
