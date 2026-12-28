package nl.twanjaarsveld.vwbridge;

import java.util.Collection;

/** Read-only confirmation of a single climate command, independent of automatic refresh settings. */
final class VwClimateSync {
    enum Action { WAIT, CONFIRMED, REOPEN, CLOSE_STALE, TIMEOUT }
    final boolean desired;
    final long sentAt;
    boolean reopened,closed;
    VwClimateSync(boolean desired,long sentAt){this.desired=desired;this.sentAt=sentAt;}
    Action next(long now,Boolean actual,boolean dashboard,boolean climatePanel){
        if(actual!=null&&actual==desired)return Action.CONFIRMED;
        long age=now-sentAt;
        if(age>=60000)return Action.TIMEOUT;
        if(!reopened&&dashboard&&age>=5000){reopened=true;return Action.REOPEN;}
        // A stale but fully recognized climate panel may be closed once to re-read it.
        // Never close an unknown screen, disabled/loading CTA or a different dialog.
        if(!closed&&!reopened&&climatePanel&&actual!=null&&age>=12000){closed=true;return Action.CLOSE_STALE;}
        return Action.WAIT;
    }
    static int bits(Collection<String> labels,boolean standalone){
        int bits=0;
        for(String label:labels){
            String t=VwPresetRules.norm(label);
            if(standalone&&t.matches("on[.]?"))bits|=1;
            if(standalone&&t.matches("off[.]?"))bits|=2;
            if(t.matches("(?:air conditioning|climate control)[., :·]+on(?:[., :·]+open details)?[.]?")||t.matches("on[., :·]+air conditioning[.]?"))bits|=1;
            if(t.matches("(?:air conditioning|climate control)[., :·]+off(?:[., :·]+open details)?[.]?")||t.matches("off[., :·]+air conditioning[.]?"))bits|=2;
        }
        return bits;
    }
    static Boolean tileState(Collection<String> visible,Collection<String> semantic){
        int bits=bits(visible,true);
        if(bits==0)bits=bits(semantic,true);
        return bits==1?Boolean.TRUE:bits==2?Boolean.FALSE:null;
    }
}
