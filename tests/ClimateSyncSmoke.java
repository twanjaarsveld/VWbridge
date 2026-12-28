package nl.twanjaarsveld.vwbridge;
import java.util.*;
import static nl.twanjaarsveld.vwbridge.VwClimateSync.Action.*;
public final class ClimateSyncSmoke {
    static void req(boolean value,String what){if(!value)throw new AssertionError(what);System.out.println("PASS: "+what);}
    static List<String> labels(String... s){return Arrays.asList(s);}
    public static void main(String[] args){
        VwClimateSync on=new VwClimateSync(true,100);
        req(on.next(900,false,false,true)==WAIT,"old climate state is not falsely confirmed");
        req(on.next(1000,true,false,true)==CONFIRMED,"actual Start confirmation is immediate");
        VwClimateSync stop=new VwClimateSync(false,100);
        req(stop.next(1000,false,true,false)==CONFIRMED,"actual Stop confirmation from dashboard is immediate");
        VwClimateSync delayed=new VwClimateSync(true,0);
        req(delayed.next(2000,false,true,false)==WAIT,"wait briefly for VW to settle");
        req(delayed.next(5000,false,true,false)==REOPEN,"reopen known climate tile once if popup disappears");
        req(delayed.next(8000,false,true,false)==WAIT,"never tap the tile twice");
        req(delayed.next(14000,true,false,true)==CONFIRMED,"delayed popup state confirms without another Start");
        VwClimateSync stale=new VwClimateSync(false,0);
        req(stale.next(12000,null,false,true)==WAIT,"disabled or loading CTA is not a stale confirmed panel");
        req(stale.next(15000,true,false,true)==CLOSE_STALE,"close a positively recognized stale panel once");
        req(stale.next(17000,true,true,false)==REOPEN,"read-only refresh after closing stale panel");
        req(stale.next(18000,true,false,true)==WAIT,"do not repeat close/reopen cycle");
        req(stale.next(60000,true,false,true)==TIMEOUT,"timeout with old state cannot claim successful Stop");
        VwClimateSync unknown=new VwClimateSync(true,0);
        req(unknown.next(13000,null,false,false)==WAIT&&unknown.next(60000,null,false,false)==TIMEOUT,"unknown screens never trigger navigation");
        req(Boolean.TRUE.equals(VwClimateSync.tileState(labels("On"),labels("Climate control. Off. Open details"))),"actual visible On overrides stale spoken summary");
        req(Boolean.FALSE.equals(VwClimateSync.tileState(labels("Uit"),labels("Voorklimatiseren. Aan. Details inzien"))),"Dutch visible Off overrides stale summary");
        req(Boolean.TRUE.equals(VwClimateSync.tileState(labels("Air Conditioning"),labels("Climate control. On. Open details"))),"merged English tile description recognized");
        req(Boolean.FALSE.equals(VwClimateSync.tileState(labels("Klimatisering"),labels("Voorklimatiseren. Uit. Details inzien"))),"merged Dutch tile description recognized");
        req(VwClimateSync.tileState(labels("On","Off"),labels("Climate control. On. Open details"))==null,"contradictory visible states are not confirmed");
        req(VwClimateSync.tileState(labels("Window heating"),labels("Start charging"))==null,"unrelated states not interpreted as climate");
    }
}
