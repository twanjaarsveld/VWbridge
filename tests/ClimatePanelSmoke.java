package nl.twanjaarsveld.vwbridge;
import java.util.*;

public final class ClimatePanelSmoke {
    static VwTapGeometry.Box b(int l,int t,int r,int d){return new VwTapGeometry.Box(l,t,r,d);}
    static VwClimatePanel.Node n(String id,String t,int l,int top,int r,int d,boolean enabled){return new VwClimatePanel.Node(id,t,b(l,top,r,d),enabled);}
    static void req(boolean value,String what){if(!value)throw new AssertionError(what);System.out.println("PASS: "+what);}
    static final VwTapGeometry.Box frame=b(0,0,968,2376);
    static List<VwClimatePanel.Node> fixture(String action,boolean enabled){
        return new ArrayList<>(Arrays.asList(
            n("com.volkswagen.weconnect:id/design_bottom_sheet","",0,922,968,2376,true),
            n("com.volkswagen.weconnect:id/vwd_title","Air Conditioning",310,977,657,1035,true),
            n("com.volkswagen.weconnect:id/clima_compose_view","",0,1143,968,1464,true),
            n("com.volkswagen.weconnect:id/clima_menu_card_compose_view","",0,1464,968,2124,true),
            n("com.volkswagen.weconnect:id/cta_button_compose_view","",0,2124,968,2292,true),
            n("","Air conditioning",222,1628,518,1679,true),
            n("","Window heating",222,1800,532,1851,true),
            n("","Settings",222,1972,375,2023,true),
            n("",action,439,2183,529,2234,enabled)
        ));
    }
    static VwClimatePanel.Result read(List<VwClimatePanel.Node> nodes){
        List<String> labels=new ArrayList<>();for(VwClimatePanel.Node n:nodes)labels.add(n.text);
        return VwClimatePanel.read(frame,nodes,VwPresetRules.page(labels));
    }
    public static void main(String[] args){
        // Exact 0.6.9 live diagnostic: VW omitted the optional window-heating row.
        List<VwClimatePanel.Node> withoutWindowHeating=new ArrayList<>(Arrays.asList(
            n("com.volkswagen.weconnect:id/coordinator","",0,0,968,2376,true),
            n("com.volkswagen.weconnect:id/design_bottom_sheet","",0,1094,968,2376,true),
            n("com.volkswagen.weconnect:id/vwd_navigation_button","",21,1115,147,1241,true),
            n("com.volkswagen.weconnect:id/vwd_title","Air Conditioning",310,1149,657,1207,true),
            n("com.volkswagen.weconnect:id/outside_temperature_layout","",0,1210,968,1255,true),
            n("com.volkswagen.weconnect:id/clima_compose_view","",0,1315,968,1636,true),
            n("com.volkswagen.weconnect:id/clima_menu_card_compose_view","",0,1636,968,2124,true),
            n("com.volkswagen.weconnect:id/cta_button_compose_view","",0,2124,968,2292,true),
            n("","Start",439,2183,529,2234,true),
            n("","Air conditioning",222,1800,518,1851,true),
            n("","Settings",222,1972,375,2023,true),
            n("","18.5",0,1341,179,1494,true),
            n("","19",362,1315,560,1520,true),
            n("","19.5",755,1341,968,1494,true)
        ));
        req(read(withoutWindowHeating).confirmed&&VwClimatePanel.same(read(withoutWindowHeating).action(true),b(439,2183,529,2234)),"actual shorter climate sheet without optional Window heating is recognized and exposes Start");
        List<VwClimatePanel.Node> missingWheel=new ArrayList<>(withoutWindowHeating);missingWheel.remove(5);
        req(!read(missingWheel).confirmed&&read(missingWheel).action(true)==null,"no window heating and no verified climate wheel cannot authorize a generic Start");
        List<VwClimatePanel.Node> actual=fixture("Start",true);
        VwClimatePanel.Result p=read(actual);
        req(p.confirmed&&Boolean.FALSE.equals(p.state())&&VwClimatePanel.same(p.action(true),b(439,2183,529,2234)),"user's exact Compose climate CTA and Start label, even without clickable node");
        req(p.action(false)==null,"never press Stop when Start displayed");
        p=read(fixture("Start",false));
        req(p.confirmed&&p.visible(true)&&p.action(true)==null&&p.state()==null,"disabled Start is treated as not ready, not success");
        p=read(fixture("Stop air conditioning. Button",true));
        req(p.confirmed&&Boolean.TRUE.equals(p.state())&&p.action(false)!=null,"verified Stop and spoken button label");
        actual.add(n("","Connect charging cable",53,900,450,920,true));
        actual.add(n("","Stop",420,790,550,850,true));
        p=read(actual);
        req(p.confirmed&&p.action(true)!=null&&!p.visible(false),"known climate sheet ignores dimmed background charging and Stop labels");
        actual.add(n("","Stop",445,2183,529,2234,false));
        req(read(actual).action(true)==null&&read(actual).state()==null,"conflicting CTA even disabled prevents click and verification");
        actual=fixture("Start charging",true);
        p=read(actual);
        req(p.action(true)==null&&p.state()==null,"charging Start not confused with climate");
        actual=fixture("Start",true);actual.set(4,n("com.volkswagen.weconnect:id/cta_button_compose_view","",0,2124,968,2292,false));
        req(read(actual).action(true)==null,"disabled CTA container blocks action");
        List<VwClimatePanel.Node> charge=Arrays.asList(n("design_bottom_sheet","",0,1057,968,2376,true),n("","Start charging",105,2166,863,2292,true),n("","Charging status. Battery charge level: 33 per cent. Charging stopped",363,1715,605,1766,true));
        req(read(charge).action(true)==null,"actual charging popup cannot trigger climate");
        List<VwClimatePanel.Node> fallback=Arrays.asList(n("","Air Conditioning",310,977,657,1035,true),n("","Window heating",222,1800,532,1851,true),n("","Start",439,2183,529,2234,true));
        req(read(fallback).action(true)!=null,"safe old-label fallback remains");
    }
}
