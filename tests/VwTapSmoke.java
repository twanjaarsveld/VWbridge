package nl.twanjaarsveld.vwbridge;
import java.util.*;
public final class VwTapSmoke {
    static VwTapGeometry.Box b(int l,int t,int r,int d){return new VwTapGeometry.Box(l,t,r,d);}
    static List<VwTapGeometry.Box> a(VwTapGeometry.Box... xs){return Arrays.asList(xs);}
    static void req(boolean t,String what){if(!t)throw new AssertionError(what);System.out.println("PASS: "+what);}
    public static void main(String[] args){
        // Illustrative screenshot geometry, never shipped as tap coordinates.
        VwTapGeometry.Box frame=b(0,0,626,1536);
        VwTapGeometry.Box card=b(334,529,592,788),label=b(368,726,550,755),battery=b(69,730,202,755);
        VwTapGeometry.Box departure=b(143,862,400,893),settings=b(143,1190,280,1220);
        req(VwPresetRules.airTile("Air Conditioning")&&VwPresetRules.airTile("Air Conditioning, Off, Window heating automatic, double tap to open")&&VwPresetRules.airTile("On\nAir Conditioning"),"merged accessibility labels matched");
        req(!VwPresetRules.airTile("Air conditioning settings")&&!VwPresetRules.airTile("Start air conditioning")&&!VwPresetRules.airTile("Battery 24% Air Conditioning"),"unrelated or broad labels excluded");
        req(VwPresetRules.climateDashboardLike(Arrays.asList("Air Conditioning, Off","Battery 24%","Settings")),"partially exposed dashboard accepted with geometry corroboration");
        req(!VwPresetRules.climateDashboardLike(Arrays.asList("Air Conditioning","Battery 24%","Settings","Start"))&&!VwPresetRules.climateDashboardLike(Arrays.asList("Air Conditioning","Battery 24%","Settings","Connect charging cable")),"partial dashboard cannot be a charging or action sheet");
        req(VwTapGeometry.climateTile(frame,a(card,label),a(battery),a(departure,settings))==label,"nested card/label resolved to exact label");
        req(VwTapGeometry.climateTile(frame,a(card),a(battery),a(departure),true)==card,"strict partial dashboard needs both anchors");
        req(VwTapGeometry.climateTile(frame,a(card),a(),a(departure),true)==null,"strict mode rejects no battery anchor");
        req(VwTapGeometry.climateTile(frame,a(card),a(battery),a(),true)==null,"strict mode rejects no dashboard row");
        req(VwTapGeometry.climateTile(frame,a(b(35,530,292,788)),a(battery),a(settings))==null,"left battery tile never selected");
        req(VwTapGeometry.climateTile(frame,a(frame),a(battery),a(settings))==null,"whole dashboard bounds rejected");
        req(VwTapGeometry.climateTile(frame,a(label,b(350,830,550,860)),a(battery),a(settings))==null,"ambiguous disjoint air labels rejected");
        req(VwTapGeometry.safeTileTarget(card,label,frame)&&!VwTapGeometry.safeTileTarget(frame,label,frame),"only right-card clickable ancestor allowed");
        VwTapGeometry.Box modal=b(0,596,626,1536),button=b(68,1386,558,1466),start=b(280,1418,344,1444);
        req(VwTapGeometry.climateAction(modal,a(button,start))==start,"actual climate Start/Stop label within lower panel");
        req(VwTapGeometry.climateAction(modal,a(b(50,630,550,690)))==null,"upper unrelated action refused");
        req(VwTapGeometry.climateAction(modal,a(start,b(400,1350,470,1380)))==null,"multiple separated action targets refused");
    }
}
