package nl.twanjaarsveld.vwbridge;
public final class MapSemanticSmoke {
    static void req(boolean value,String what){if(!value)throw new AssertionError(what);System.out.println("PASS: "+what);}
    public static void main(String[] args){
        VwMapVision.Action car=VwMapVision.Action.CAR,pin=VwMapVision.Action.PIN,share=VwMapVision.Action.SHARE;
        VwTapGeometry.Box frame=new VwTapGeometry.Box(0,0,968,2376);
        VwTapGeometry.Box marker=new VwTapGeometry.Box(455,806,513,878);
        req(VwMapSemantic.matches(pin,"Vehicle location, button"),"exact vehicle marker label");
        req(VwMapSemantic.matches(pin,"Locatie van de auto"),"Dutch vehicle label");
        req(VwMapSemantic.matches(car,"Find vehicle"),"recenter label distinct from marker");
        req(!VwMapSemantic.matches(pin,"Find vehicle"),"recenter not treated as pin");
        req(!VwMapSemantic.matches(pin,"Vehicle location charging station")&&!VwMapSemantic.matches(pin,"11 kW"),"charger labels never accepted");
        req(VwMapSemantic.cleanLabel(pin,"")&&!VwMapSemantic.cleanLabel(pin,"Charging station"),"parent with other marker label refused");
        req(VwMapSemantic.compact(pin,marker,frame,2250),"compact vehicle marker accepted");
        req(!VwMapSemantic.compact(pin,new VwTapGeometry.Box(0,0,968,2250),frame,2250),"full map parent refused");
        req(!VwMapSemantic.compact(pin,new VwTapGeometry.Box(350,806,620,890),frame,2250),"charger pill too wide");
        req(!VwMapSemantic.compact(car,marker,frame,2250),"central pin cannot be floating recenter button");
        req(!VwMapSemantic.compact(pin,new VwTapGeometry.Box(458,2240,512,2300),frame,2250),"navigation overlap refused");
        req(VwMapSemantic.parked("Parked since 2 hours ago")&&VwMapSemantic.parked("Geparkeerd sinds 2 dagen"),"localized vehicle-only panel evidence");
        req(!VwMapSemantic.parked("Charging station")&&VwMapSemantic.route("Route")&&VwMapSemantic.matches(share,"Delen"),"route and share alone not parking evidence");
    }
}
