package nl.twanjaarsveld.vwbridge;

/** Closed-loop bounded swipes, with visual readback after every gesture. */
final class VwTemperatureFlow {
    enum Action { WAIT, SWIPE, VERIFIED, FAILED }
    static final class Plan {
        final Action action;final int direction;final double fraction,yFraction;
        Plan(Action a,int direction,double fraction,double y){action=a;this.direction=direction;this.fraction=fraction;yFraction=y;}
    }
    final double desired;
    int attempts=0,stalls=0;
    double prior=Double.NaN,fractionPerStep=.24,lastFraction;
    int lastDirection;
    long sentAt;
    boolean pending=false;
    VwTemperatureFlow(double desired){this.desired=desired;}
    Plan simple(Action action){return new Plan(action,0,0,0);}
    Plan next(double current,long now){
        if(!Double.isFinite(current))return simple(Action.WAIT);
        if(pending){
            if(now-sentAt<1400)return simple(Action.WAIT);
            double diff=current-prior;
            if(Math.abs(diff)<.01){
                if(now-sentAt<2700)return simple(Action.WAIT);
                stalls++;pending=false;
                if(stalls>=2)return simple(Action.FAILED);
            }else{
                pending=false;stalls=0;
                // Don't keep dragging in an unexpectedly reversed direction.
                if(Math.signum(diff)!=lastDirection)return simple(Action.FAILED);
                fractionPerStep=Math.max(.035,Math.min(.6,lastFraction/(Math.abs(diff)*2)));
            }
        }
        if(Math.abs(current-desired)<.01)return simple(Action.VERIFIED);
        if(attempts>=36)return simple(Action.FAILED);
        double steps=Math.abs(current-desired)*2;
        double fraction=Math.max(.06,Math.min(.48,fractionPerStep*Math.min(steps,3)));
        if(stalls>0)fraction=Math.min(.60,Math.max(fraction,.30));
        return new Plan(Action.SWIPE,current<desired?1:-1,fraction,stalls>0?.43:.77);
    }
    void sent(double current,Plan p,long now){prior=current;lastDirection=p.direction;lastFraction=p.fraction;sentAt=now;pending=true;attempts++;}
}
