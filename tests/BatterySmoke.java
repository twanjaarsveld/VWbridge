package nl.twanjaarsveld.vwbridge;
import java.util.*;
public final class BatterySmoke {
    static VwTapGeometry.Box frame=new VwTapGeometry.Box(0,0,968,2355);
    static VwBatteryReading.Token t(String text,int l,int top,int r,int b){return new VwBatteryReading.Token(text,new VwTapGeometry.Box(l,top,r,b));}
    static void req(boolean b,String label){if(!b)throw new AssertionError(label);System.out.println("PASS: "+label);}
    static List<VwBatteryReading.Token> navigation(){
        return new ArrayList<>(Arrays.asList(
            t("Climate control. Off. Open details",516,769,915,1168),
            t("Air Conditioning",569,1070,832,1115),
            t("Departure times. Open details",53,1231,915,1400),
            t("Digital extras. Open details",53,1400,915,1569),
            t("Users",53,1569,915,1738),
            t("Settings. Open details",53,1738,915,1907)));
    }
    static VwPresetRules.Page page(List<VwBatteryReading.Token> n){
        List<String> labels=new ArrayList<>();for(VwBatteryReading.Token t:n)labels.add(t.text);return VwPresetRules.page(labels);
    }
    static VwBatteryReading.Result read(List<VwBatteryReading.Token> n){return VwBatteryReading.read(n,frame,page(n));}
    public static void main(String[] args){
        // Exact labels and bounds from the reported Android accessibility tree.
        List<VwBatteryReading.Token> actual=navigation();
        actual.add(t("Range overview. Battery range: 100 kilometres. Open details",53,769,452,1168));
        actual.add(t("100 km",106,951,327,1054));
        actual.add(t("Battery 24%",106,1070,303,1115));
        actual.add(t("On",569,951,674,1054));
        req(page(actual)==VwPresetRules.Page.DASHBOARD,"actual VW Compose dashboard recognized (Open details)");
        VwBatteryReading.Result r=read(actual);
        req(r.dashboard&&r.battery==24.0&&r.range==100.0,"reported VW tree yields exactly 24% and 100 km");
        req(r.anchor!=null,"battery tile linked to accessible left label");
        List<VwBatteryReading.Token> split=navigation();
        split.add(t("Battery",106,1070,202,1115));
        split.add(t("24",220,1070,266,1115));
        split.add(t("%",268,1070,303,1115));
        split.add(t("100",106,951,252,1054));
        split.add(t("km",260,996,327,1054));
        r=read(split);req(r.battery==24.0&&r.range==100.0,"split number and unit nodes read");
        split.add(t("999 km",569,951,832,1054));
        split.add(t("99999 km",80,1850,260,1900));
        r=read(split);req(r.range==100.0,"ignore right card and below-menu distances");
        split.add(t("800 km",110,890,300,940));
        req(read(split).range==null,"conflicting displayed ranges rejected");
        List<VwBatteryReading.Token> merged=navigation();
        merged.add(t("Battery range: 100 kilometres. Battery level: 24 percent.",53,769,452,1168));
        r=read(merged);req(r.battery==24.0&&r.range==100.0,"merged descriptions, spelled-out units");
        List<VwBatteryReading.Token> popup=new ArrayList<>(actual);
        popup.add(t("100 km",291,1650,700,1830));
        popup.add(t("Battery 24 % · Connect charging cable",175,1890,812,2000));
        popup.add(t("Start",105,2150,860,2280));
        r=read(popup);req(r.charging&&!r.dashboard&&r.battery==24.0&&r.range==100.0&&r.anchor==null,"read-only battery sheet excludes background, no action anchor");
        List<VwBatteryReading.Token> settings=Arrays.asList(t("Settings",400,80,560,130),t("Vehicle name",53,200,400,250),t("Charging up to (50-100%)",80,800,550,850),t("100%",650,900,800,960),t("Battery 24%",100,1080,330,1130));
        r=read(settings);req(!r.recognized()&&r.battery==null&&r.range==null,"charging target never treated as battery SOC");
        List<VwBatteryReading.Token> partial=new ArrayList<>(actual);
        partial.remove(5);r=read(partial);req(r.dashboard&&r.battery==24.0&&r.range==100.0,"partially exposed dashboard still recognized by neighboring geometry");
        List<VwBatteryReading.Token> generic=Arrays.asList(t("Battery 24%",53,1070,303,1115),t("100 km",106,951,327,1054));
        r=read(generic);req(!r.recognized()&&r.battery==null&&r.range==null,"unrecognized screen not used");
        req(VwPresetRules.dashboardNav("Settings. Open details","settings")&&!VwPresetRules.dashboardNav("Climate Settings. Open details","settings"),"navigation hint matched exactly");
    }
}
