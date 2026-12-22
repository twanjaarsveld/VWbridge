package nl.twanjaarsveld.vwbridge;

/** One authorized wake session per batch. Do not retry dismissal, guess a PIN, or
 * relock a screen that was already interactive when work began. */
final class ScreenWakePolicy {
    enum Step { READY, WAIT, WAKE, FAILED }
    static final long TIMEOUT_MS=15000;
    String token;
    boolean awaiting,acknowledged,failed;
    long deadline;
    boolean owned(){return token!=null;}
    Step prepare(String job,boolean permitted,boolean locked,long now){
        if(!owned()){
            if(!locked)return Step.READY;
            if(!permitted)return Step.WAIT;
            token=job;awaiting=true;acknowledged=false;failed=false;deadline=now+TIMEOUT_MS;
            return Step.WAKE;
        }
        if(!permitted||failed)return Step.FAILED;
        if(!awaiting)return locked?Step.FAILED:Step.READY;
        if(!token.equals(job)||now>=deadline)return Step.FAILED;
        if(acknowledged&&!locked){awaiting=false;return Step.READY;}
        return Step.WAIT;
    }
    boolean callback(String job,boolean success){
        if(!awaiting||!owned()||!token.equals(job)||acknowledged||failed)return false;
        acknowledged=success;failed=!success;return true;
    }
    boolean relock(boolean interactive,boolean permitted){return owned()&&interactive&&permitted;}
    void clear(){token=null;awaiting=false;acknowledged=false;failed=false;deadline=0;}
}
