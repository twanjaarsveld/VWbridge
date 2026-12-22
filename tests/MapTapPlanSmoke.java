package nl.twanjaarsveld.vwbridge;
public final class MapTapPlanSmoke{
    static void req(boolean value,String what){if(!value)throw new AssertionError(what);System.out.println("PASS: "+what);}
    public static void main(String[] args){
        for(int i=0;i<VwMapTapPlan.TOTAL;i++){
            int[] o=VwMapTapPlan.point(i);
            req(Math.hypot(o[0],o[1])<=12,"tap "+i+" stays inside the recognized vehicle marker");
        }
        req(VwMapTapPlan.point(0)[0]==0&&VwMapTapPlan.point(0)[1]==0&&VwMapTapPlan.duration(0)==85,"first click uses normal stationary centre tap");
        req(VwMapTapPlan.OVERLAY_SETTLE_MS>=200,"overlay removal has time to settle");
        req(VwMapTapPlan.retryShare(1,false,true,3500),"first Share retries only when VW is still foreground");
        req(!VwMapTapPlan.retryShare(1,false,true,3499),"no premature Share retry");
        req(!VwMapTapPlan.retryShare(1,true,true,5000),"recognized chooser prevents Share retry");
        req(!VwMapTapPlan.retryShare(1,false,false,5000),"other app prevents Share retry");
        req(!VwMapTapPlan.retryShare(3,false,true,5000),"Share retries capped at three");
        for(int i=0;i<VwMapTapPlan.SHARE_TOTAL;i++)req(Math.abs(VwMapTapPlan.shareOffset(i))<=34,"Share retry stays in confirmed button");
        req(!VwMapTapPlan.exhausted(2,false)&&VwMapTapPlan.exhausted(3,false),"three marker tries then recenter");
        req(!VwMapTapPlan.exhausted(4,true)&&VwMapTapPlan.exhausted(5,true),"two further attempts after recenter, bounded");
    }
}
