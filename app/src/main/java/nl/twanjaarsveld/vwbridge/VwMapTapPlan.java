package nl.twanjaarsveld.vwbridge;

/** Retry a verified map marker at distinct points within its icon, not map coordinates. */
final class VwMapTapPlan {
    static final int BEFORE_RECENTER=3, TOTAL=5, SHARE_TOTAL=3;
    static final int OVERLAY_SETTLE_MS=220, SHARE_RESPONSE_MS=3500;
    // Use the same stationary centre tap as the working charging actions first.
    // Retry within the actual marker head, never in the adjacent charger label.
    static final int[][] OFFSET={{0,0},{0,6},{0,-6},{-6,0},{6,0}};
    static int[] point(int attempt){return OFFSET[Math.max(0,Math.min(OFFSET.length-1,attempt))].clone();}
    static int duration(int attempt){return new int[]{85,120,165,65,195}[Math.max(0,Math.min(4,attempt))];}
    static boolean exhausted(int attempts,boolean recentered){return attempts>=(recentered?TOTAL:BEFORE_RECENTER);}
    // The verified Share pill spans approximately 160 normalized pixels.
    static int shareOffset(int attempt){return new int[]{0,-34,30}[Math.max(0,Math.min(2,attempt))];}
    static boolean retryShare(int attempts,boolean chooserSeen,boolean liveVw,long elapsed){
        return attempts>0&&attempts<SHARE_TOTAL&&!chooserSeen&&liveVw&&elapsed>=SHARE_RESPONSE_MS;
    }
}
