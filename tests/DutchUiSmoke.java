package nl.twanjaarsveld.vwbridge;

import java.util.*;

/** OnePlus 6 OxygenOS 11.1.2.2: real reported Dutch dashboard tree. */
public final class DutchUiSmoke {
    static VwTapGeometry.Box b(int l,int t,int r,int d){return new VwTapGeometry.Box(l,t,r,d);}
    static VwBatteryReading.Token t(String label,int l,int top,int r,int bot){return new VwBatteryReading.Token(label,b(l,top,r,bot));}
    static void req(boolean value,String what){if(!value)throw new AssertionError(what);System.out.println("PASS: "+what);}
    public static void main(String[] args){
        VwTapGeometry.Box frame=b(0,0,1080,2123);
        List<VwBatteryReading.Token> actual=Arrays.asList(
            t("Overzicht actieradius. Wordt opgeladen. Accu-actieradius: 260 kilometer. Details inzien",57,834,506,1283),
            t("Voorklimatiseren. Uit. Details inzien",574,834,1023,1283),
            t("Klimatisering",630,1172,893,1227),
            t("Vertrektijden. Details inzien",56,1351,1024,1532),
            t("Digitale extra's. Details inzien",56,1532,1024,1713),
            t("Gebruikers",56,1713,1024,1894),
            t("Instellingen. Details inzien",56,1894,1024,1984),
            t("260 km",113,1023,380,1155),
            t("65% • 3:35 uur",113,1172,410,1227),
            t("Uit",630,1024,758,1155)
        );
        List<String> labels=new ArrayList<>();List<VwTapGeometry.Box> air=new ArrayList<>(),bat=new ArrayList<>(),below=new ArrayList<>();
        for(VwBatteryReading.Token item:actual){
            labels.add(item.text);
            if(VwPresetRules.airTile(item.text))air.add(item.box);
            if(VwPresetRules.batteryAnchor(item.text))bat.add(item.box);
            if(VwPresetRules.dashboardBelow(item.text))below.add(item.box);
        }
        VwPresetRules.Page page=VwPresetRules.page(labels);
        req(page==VwPresetRules.Page.DASHBOARD,"actual Dutch OnePlus dashboard recognized, not charging popup");
        VwBatteryReading.Result result=VwBatteryReading.read(actual,frame,page);
        req(result.dashboard&&Objects.equals(result.battery,65.0)&&Objects.equals(result.range,260.0),"actual OnePlus 65% and 260 km");
        req(VwTapGeometry.climateTile(frame,air,bat,below,true)!=null,"Dutch climate tile has safe anchor");
        req(VwPresetRules.dashboardNav("Instellingen. Details inzien","settings"),"Dutch Settings row");
        req(VwClimatePanel.same(VwTapGeometry.dashboardSettings(frame,Collections.singletonList(b(56,1894,1024,1984))),b(56,1894,1024,1984)),"actual clipped Dutch Settings row targets correct bounds");
        req(VwPresetRules.exact(labels,"off")&&!VwPresetRules.exact(labels,"on"),"Dutch climate state Off");
        // Actual OnePlus klimaatscherm, shorter than the Samsung variant.
        VwTapGeometry.Box cf=b(0,0,1080,2280);
        List<VwClimatePanel.Node> climate=Arrays.asList(
            new VwClimatePanel.Node("design_bottom_sheet","",b(0,770,1080,2280),true),
            new VwClimatePanel.Node("vwd_title","Klimatisering",b(384,829,696,892),true),
            new VwClimatePanel.Node("clima_compose_view","",b(0,1007,1080,1351),true),
            new VwClimatePanel.Node("clima_menu_card_compose_view","",b(0,1351,1080,1874),true),
            new VwClimatePanel.Node("cta_button_compose_view","",b(0,1874,1080,2055),true),
            new VwClimatePanel.Node("","Klimatiseren",b(236,1527,486,1582),true),
            new VwClimatePanel.Node("","Instellingen",b(236,1711,471,1766),true),
            new VwClimatePanel.Node("","Starten",b(468,1937,613,1992),true)
        );
        List<String> cl=new ArrayList<>();for(VwClimatePanel.Node node:climate)cl.add(node.text);
        VwClimatePanel.Result cp=VwClimatePanel.read(cf,climate,VwPresetRules.page(cl));
        req(cp.confirmed&&cp.action(true)!=null&&Boolean.FALSE.equals(cp.state()),"actual OnePlus Dutch shorter climate panel and Starten CTA");
        req(VwClimatePanel.same(cp.action(true),b(468,1937,613,1992)),"exact Starten bounds on OnePlus");
        VwTemperatureWheel.Reading tw=VwTemperatureWheel.read(cf,b(0,1007,1080,1351),Arrays.asList(
            new VwTemperatureWheel.Label("17.5",b(0,1035,194,1200)),
            new VwTemperatureWheel.Label("18",b(409,1007,621,1227)),
            new VwTemperatureWheel.Label("18.5",b(849,1035,1080,1200))
        ));
        req(tw!=null&&tw.value==18&&tw.ascending,"actual Dutch OnePlus wheel 18 degrees with safe drag direction");
        req(VwChargingReading.status("Wordt opgeladen").equals("charging"),"Dutch charging status");
        req(VwChargingReading.status("Wordt niet opgeladen").equals("not charging"),"Dutch not charging");
        req(VwChargingReading.action("Laden starten",true)&&VwChargingReading.action("Laden stoppen",false),"Dutch charge controls");
        req(VwPresetRules.climateAction("Starten",true)&&VwPresetRules.climateAction("Stoppen",false),"Dutch climate controls");
        req(!VwPresetRules.climateAction("Laden starten",true),"do not confuse charging and climate");
        req(VwPresetRules.chargeSave("Opslaan")&&VwPresetRules.limitHeading("Laden tot (50-100%)"),"Dutch charge limit editor");
        List<VwBatteryReading.Token> actualCharge=Arrays.asList(
            t("Sluiten",57,701,125,769),
            t("Stoppen met laden",113,1920,967,2055),
            t("Overzicht actieradius. Accu-actieradius: 263 kilometer",179,814,901,1175),
            t("65% • Laden",423,1217,658,1268),
            t("Laadstatus. Acculading: 65 procent. Wordt opgeladen",423,1217,658,1268),
            t("Laaddetails. 3 uren en. 25 minuten laadtijd resterend. Laadsnelheid: 44 kilometer per uur. Laadvermogen: 8 kilowatt",56,1355,1024,1535),
            new VwBatteryReading.Token("",b(112,1418,241,1473),"chargingStatsRemainingChargeTime"),
            new VwBatteryReading.Token("",b(431,1418,674,1473),"chargingStatsChargeRate"),
            new VwBatteryReading.Token("",b(863,1418,968,1473),"chargingStatsChargePower"),
            t("Laadmethode. Direct laden. Laadmethode wijzigen",56,1603,1024,1784)
        );
        List<String> chargeLabels=new ArrayList<>();for(VwBatteryReading.Token n:actualCharge)chargeLabels.add(n.text);
        VwPresetRules.Page chargePage=VwPresetRules.page(chargeLabels);
        req(chargePage==VwPresetRules.Page.CHARGING,"actual Dutch OnePlus charging sheet recognized");
        VwChargingReading.Result cr=VwChargingReading.read(actualCharge,cf,b(0,563,1080,2280),chargePage);
        req(cr.recognized&&Boolean.TRUE.equals(cr.active)&&Objects.equals(cr.battery,65.0)&&Objects.equals(cr.range,263.0),"actual charging sheet state, battery and range");
        req(Objects.equals(cr.power,8.0)&&Objects.equals(cr.speed,44.0)&&Objects.equals(cr.remaining,205.0),"actual Dutch charging sheet: 8 kW, 44 km/h, 205 minutes");
        req("immediate charging".equals(cr.mode),"actual Dutch direct charging method");
        req(VwChargingReading.action("Stoppen met laden",false)&&VwChargingReading.action("Starten met laden",true),"Dutch charging CTA");
        Set<Double> duration=new LinkedHashSet<>();VwChargingReading.duration(duration,"3:35 uur");
        req(duration.equals(Collections.singleton(215.0)),"Dutch displayed 3:35 uur equals 215 minutes");
    }
}
