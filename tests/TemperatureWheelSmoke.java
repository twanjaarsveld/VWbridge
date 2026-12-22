package nl.twanjaarsveld.vwbridge;

import java.util.*;

public final class TemperatureWheelSmoke {
    static VwTapGeometry.Box b(int l,int t,int r,int d){return new VwTapGeometry.Box(l,t,r,d);}
    static VwTemperatureWheel.Label t(String s,int l,int top,int r,int bottom){return new VwTemperatureWheel.Label(s,b(l,top,r,bottom));}
    static void req(boolean b,String label){if(!b)throw new AssertionError(label);System.out.println("PASS: "+label);}
    static VwTemperatureFlow.Action wait=VwTemperatureFlow.Action.WAIT,swipe=VwTemperatureFlow.Action.SWIPE,verified=VwTemperatureFlow.Action.VERIFIED,failed=VwTemperatureFlow.Action.FAILED;
    public static void main(String[] args){
        // Exact climate wheel view bounds and text from Twan's accessibility diagnostic.
        VwTapGeometry.Box frame=b(0,0,968,2376),wheel=b(0,1143,968,1464);
        List<VwTemperatureWheel.Label> actual=Arrays.asList(
            t("Example city: 9°C",402,1038,567,1083),t("18.5",0,1169,179,1322),t("°",179,1169,214,1274),
            t("19",362,1143,560,1348),t("°",560,1143,607,1284),t("19.5",755,1169,968,1322),
            t("Start",439,2183,529,2234));
        VwTemperatureWheel.Reading r=VwTemperatureWheel.read(frame,wheel,actual);
        req(r!=null&&r.value==19&&r.ascending,"actual VW Compose diagnostic gives centered 19 °C, increasing to the right");
        req(VwTemperatureWheel.read(frame,frame,actual)==null&&VwTemperatureWheel.read(frame,null,actual)==null,"unverified full-screen or missing wheel refused");
        List<VwTemperatureWheel.Label> summer=new ArrayList<>(actual);summer.add(t("28",425,1038,550,1083));
        req(VwTemperatureWheel.read(frame,wheel,summer).value==19,"outside temperature never used as target");
        List<VwTemperatureWheel.Label> conflict=new ArrayList<>(actual);conflict.add(t("20",390,1169,570,1322));
        req(VwTemperatureWheel.read(frame,wheel,conflict)==null,"ambiguous central temperature rejected");
        List<VwTemperatureWheel.Label> endpoint=Arrays.asList(t("16",362,1143,560,1348),t("16,5°",755,1169,968,1322));
        req(VwTemperatureWheel.read(frame,wheel,endpoint).value==16,"endpoint with one corroborating neighbor and locale decimal");
        VwTemperatureFlow f=new VwTemperatureFlow(21);
        VwTemperatureFlow.Plan p=f.next(19,1000);req(p.action==swipe&&p.direction==1&&p.fraction<=.48,"higher target requests bounded leftward drag");
        f.sent(19,p,1000);
        req(f.next(19,2100).action==wait,"wait for wheel animation");
        p=f.next(20,2500);req(p.action==swipe&&p.direction==1,"readback before next increase");
        f.sent(20,p,2500);
        p=f.next(21.5,4000);req(p.action==swipe&&p.direction==-1,"overshoot gets corrective drag");
        f.sent(21.5,p,4000);
        req(f.next(21,5500).action==verified,"only exact observed target confirms");
        VwTemperatureFlow g=new VwTemperatureFlow(22);
        p=g.next(19,0);g.sent(19,p,0);
        req(g.next(19,1700).action==wait,"unchanged temperature cannot confirm");
        p=g.next(19,2900);req(p.action==swipe&&p.yFraction<.6,"one guarded retry at alternative wheel height");
        g.sent(19,p,2900);
        req(g.next(19,5700).action==failed,"no endless swipes on unavailable/disabled wheel");
        VwTemperatureFlow h=new VwTemperatureFlow(22);p=h.next(19,0);h.sent(19,p,0);
        req(h.next(18.5,1500).action==failed,"unexpected opposite movement stops safely");
    }
}
