package nl.twanjaarsveld.vwbridge;
import java.util.*;
public final class VwPresetSmoke {
    static void req(boolean b,String label){if(!b)throw new AssertionError(label);System.out.println("PASS: "+label);}
    static List<String> a(String... s){return Arrays.asList(s);}
    public static void main(String[] args){
        List<String> dashboard=a("Example vehicle","Synchronised: 51 min ago","100 km","Battery 24%","On","Air Conditioning","Departure times","Digital extras","Users","Settings");
        List<String> climate=a("Air Conditioning","Example city: 9°C","19°","Air conditioning","Off","Window heating","Autom.","Settings","Start");
        List<String> charging=a("100 km","Battery 24 % · Connect charging cable","Start");
        List<String> settings=a("Settings","Vehicle name","Example vehicle","Charging","Charging up to (50-100%)","100%","For battery-friendly charging, we recommend the ideal target charge level of 80%.","Reduced AC charging current","Automatically release AC connector","Optimised battery use");
        req(VwPresetRules.page(dashboard)==VwPresetRules.Page.DASHBOARD,"screenshot dashboard matched");
        req(VwPresetRules.page(climate)==VwPresetRules.Page.CLIMATE,"screenshot climate sheet matched");
        req(VwPresetRules.page(charging)==VwPresetRules.Page.CHARGING,"screenshot charge sheet distinguished");
        req(VwPresetRules.page(settings)==VwPresetRules.Page.SETTINGS,"screenshot vehicle settings matched");
        req(VwPresetRules.page(a("Start","Battery 24%","100 km"))==VwPresetRules.Page.UNKNOWN,"generic Start never treated as climate");
        req(VwPresetRules.page(a("Air Conditioning","Window heating","Start","Connect charging cable"))==VwPresetRules.Page.CHARGING,"charging context excludes climate");
        req(VwPresetRules.page(a("Settings","Charging up to (50-100%)","100%"))==VwPresetRules.Page.UNKNOWN,"requires settings page anchors");
        req(VwPresetRules.battery(dashboard)==24.0&&VwPresetRules.range(dashboard)==100.0,"screenshot battery and range correctly parsed");
        req(VwPresetRules.currentLimit(settings)==100,"target not recommended 80%");
        req(VwPresetRules.currentLimit(a("80%","90%"))==null,"ambiguous percentage rejected");
        req(VwPresetRules.progress(50,100,100,100,80)==80f,"native 50..100 slider mapped");
        req(VwPresetRules.progress(0,5,5,100,80)==3f,"normalized 0..5 with corroborated current mapped");
        req(VwPresetRules.progress(0,1,1,100,80)==0.6f,"normalized 0..1 with corroborated current mapped");
        req(VwPresetRules.progress(0,100,80,80,90)==null&&VwPresetRules.progress(0,5,5,null,80)==null,"mismatched/unconfirmed ranges rejected");
        req(VwPresetRules.limit("80")==80&&VwPresetRules.limit("80.0")==80&&VwPresetRules.limit("81")==-1&&VwPresetRules.limit("110")==-1,"only visible discrete limit settings");
        req(VwPresetRules.temp("19.5")==19.5&&VwPresetRules.temp("19.25")==null&&VwPresetRules.temp("50")==null,"temperature step validation");
        req(VwPresetRules.tempRange(16,30,19.5f)&&!VwPresetRules.tempRange(0,100,19.5f),"actual Celsius range validation");
    }
}
