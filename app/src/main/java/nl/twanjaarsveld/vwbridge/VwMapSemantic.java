package nl.twanjaarsveld.vwbridge;

import java.util.Locale;

/** Exact map accessibility labels and live bounds; independent of screenshot pixels. */
final class VwMapSemantic {
    static String label(String raw){
        return raw==null?"":raw.toLowerCase(Locale.ROOT).replaceAll("[\\s\\u00a0\\u202f]+"," ").trim().replaceFirst("[.,: ]+(?:button|knop)[.]?$","").replaceFirst("[.]$","");
    }
    static boolean matches(VwMapVision.Action type,String raw){
        String s=label(raw);
        if(type==VwMapVision.Action.CAR)return s.matches("find (?:my |the )?(?:vehicle|car)|cent(?:er|re) on (?:my |the )?(?:vehicle|car)|(?:auto|voertuig) (?:zoeken|vinden)|zoek (?:mijn |de )?(?:auto|voertuig)");
        if(type==VwMapVision.Action.PIN)return s.matches("vehicle location|vehicle marker|car location|(?:auto|voertuig)locatie|locatie (?:van )?(?:de |mijn |uw )?(?:auto|voertuig)|parkeerlocatie");
        if(type==VwMapVision.Action.SHARE)return s.matches("share|share location|delen|locatie delen");
        return false;
    }
    static boolean cleanLabel(VwMapVision.Action action,String raw){
        return label(raw).isEmpty()||matches(action,raw);
    }
    static boolean parked(String raw){return label(raw).matches("(?:parked since|geparkeerd sinds|staat geparkeerd sinds)(?:[ :].+)?");}
    static boolean route(String raw){return label(raw).matches("route|route planner|route plannen");}
    static boolean compact(VwMapVision.Action action,VwTapGeometry.Box b,VwTapGeometry.Box frame,int navTop){
        if(!b.valid()||!frame.valid()||!frame.contains(b)||b.b>navTop||b.w()<frame.w()*.014||b.h()<frame.w()*.014)return false;
        if(action==VwMapVision.Action.SHARE)return b.w()<=frame.w()*.48&&b.h()<=frame.w()*.18&&b.y()>frame.t+(navTop-frame.t)*.57;
        if(action==VwMapVision.Action.CAR)return b.w()<=frame.w()*.20&&b.h()<=frame.w()*.20&&b.x()>frame.l+frame.w()*.72;
        return action==VwMapVision.Action.PIN&&b.w()<=frame.w()*.16&&b.h()<=frame.w()*.18;
    }
}
