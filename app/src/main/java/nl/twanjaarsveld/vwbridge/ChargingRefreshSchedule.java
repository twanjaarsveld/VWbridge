package nl.twanjaarsveld.vwbridge;

/** Monotonic, opt-in and non-accumulating poll schedule. No wake lock or alarm. */
final class ChargingRefreshSchedule {
    static final int MIN_MINUTES=1, MAX_MINUTES=60, DEFAULT_MINUTES=5;
    static final long DEFER_MS=15000;
    private boolean enabled;
    private int minutes=DEFAULT_MINUTES;
    private long next=Long.MAX_VALUE;
    static int limit(int requested){return Math.max(MIN_MINUTES,Math.min(MAX_MINUTES,requested));}
    static long intervalMs(int minutes){return limit(minutes)*60000L;}
    static String label(int minutes){return minutes==1?"Every minute":"Every "+minutes+" minutes";}
    boolean configure(boolean enable,int requested,long now){
        int value=limit(requested);
        if(enabled==enable&&minutes==value)return false;
        enabled=enable;minutes=value;next=enabled?now+intervalMs(minutes):Long.MAX_VALUE;return true;
    }
    boolean due(long now){return enabled&&now>=next;}
    void attempted(long now){if(enabled)next=now+intervalMs(minutes);}
    void defer(long now){if(enabled)next=now+Math.min(DEFER_MS,intervalMs(minutes));}
    long remainingSeconds(long now){return enabled?Math.max(0,(next-now+999)/1000):-1;}
}
