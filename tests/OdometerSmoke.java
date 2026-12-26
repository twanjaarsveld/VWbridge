package nl.twanjaarsveld.vwbridge;
import java.util.*;
final class OdometerSmoke {
    static VwOdometer.Token t(String text,int l,int top,int r,int b){return new VwOdometer.Token(text,new VwTapGeometry.Box(l,top,r,b));}
    static VwTapGeometry.Box frame=new VwTapGeometry.Box(0,0,1080,2280);
    static void req(boolean b,String why){if(!b)throw new AssertionError(why);}
    static Long read(VwOdometer.Token... tokens){return VwOdometer.read(Arrays.asList(tokens),frame);}
    public static void main(String[] args){
        VwOdometer.Token title=t("Vehicle Health Report",300,75,780,140),label=t("Total distance",45,210,270,265);
        req(Objects.equals(read(title,label,t("105,268 km",45,280,300,330),t("407 days",45,480,250,540)),105268L),"English separate nodes");
        req(Objects.equals(read(t("Voertuigstatusrapport",240,75,800,140),t("Kilometerstand: 105.268 kilometer",45,210,510,330)),105268L),"Dutch combined");
        req(Objects.equals(read(title,label,t("105\u202f268 km",45,280,300,330)),105268L),"narrow-space grouping");
        req(read(label,t("105,268 km",45,280,300,330))==null,"not on report");
        req(read(title,t("Battery range: 189 km",45,280,300,330))==null,"not range");
        req(read(title,label,t("105,268 km",45,280,300,330),t("105,269 km",45,280,300,330))==null,"ambiguous values");
        req(read(title,t("Total distance: 105.2 km",45,210,500,330))==null,"reject fraction");
        req(VwOdometer.entry("Vehicle Health Report. Open details")&&VwOdometer.service("Service and repair"),"navigation labels");
        req(RefreshKind.parse("nonce","nonce:odometer_refresh_interval:60",false,false).kind==RefreshKind.ODOMETER,"HA interval");
        System.out.println("Odometer parser / HA refresh fixtures passed");
    }
}
