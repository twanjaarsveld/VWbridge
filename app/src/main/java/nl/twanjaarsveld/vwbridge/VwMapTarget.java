package nl.twanjaarsveld.vwbridge;

import java.util.Locale;

/** Only permit an accessible click when its compact bounds corroborate a confirmed visual icon. */
final class VwMapTarget {
    static boolean match(VwMapVision.Action action,String rawLabel,float cx,float cy,float l,float t,float r,float b,float unit){
        if(unit<=0||r<=l||b<=t||cx<l||cx>r||cy<t||cy>b)return false;
        String label=rawLabel==null?"":rawLabel.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+"," ");
        float w=(r-l)/unit,h=(b-t)/unit,dx=Math.abs((l+r)/2-cx)/unit,dy=Math.abs((t+b)/2-cy)/unit;
        if(action==VwMapVision.Action.SHARE){
            if(!label.isEmpty()&&!label.equals("share")&&!label.equals("delen")&&!label.equals("share location"))return false;
            return w>=18&&w<=190&&h>=15&&h<=70&&dx<=28&&dy<=15;
        }
        if(action==VwMapVision.Action.PIN||action==VwMapVision.Action.CAR){
            if(!label.isEmpty()&&!(label.equals("car")||label.equals("vehicle")||label.equals("my vehicle")||label.equals("your vehicle")||label.equals("vehicle location")||label.equals("vehicle marker")||label.equals("car location")||label.equals("center on vehicle")||label.equals("centre on vehicle")||label.equals("auto")||label.equals("voertuig")))return false;
            // A charger pill spanning the car can't qualify; it is wider than the icon.
            float size=action==VwMapVision.Action.PIN?60:92;
            return w>=14&&h>=14&&w<=size&&h<=size&&dx<=11&&dy<=11;
        }
        return false;
    }
}
