package nl.twanjaarsveld.vwbridge;

public final class ChargingRefreshSmoke {
    static void req(boolean value,String what){if(!value)throw new AssertionError(what);System.out.println("PASS: "+what);}
    public static void main(String[] args){
        ChargingRefreshSchedule s=new ChargingRefreshSchedule();
        req(!s.due(1000000000L)&&s.remainingSeconds(0)==-1,"off by default; no scheduled read");
        req(s.configure(true,1,1000)&&!s.due(60999)&&s.due(61000),"one-minute interval");
        req(!s.configure(true,1,61500)&&s.due(61500),"same settings do not reset timer");
        s.attempted(61500);
        req(!s.due(121499)&&s.due(121500),"one refresh per interval");
        s.defer(121500);
        req(!s.due(136499)&&s.due(136500),"unavailable safe screen is rechecked after 15 seconds");
        s.attempted(9999999);
        req(!s.due(10000000)&&s.remainingSeconds(9999999)==60,"missed intervals never generate catch-up bursts");
        req(s.configure(true,60,1000)&&!s.due(3600999)&&s.due(3601000),"hour interval");
        req(s.configure(false,60,3601001)&&!s.due(Long.MAX_VALUE-1)&&s.remainingSeconds(0)==-1,"off cancels due timer");
        s.attempted(0);s.defer(0);
        req(!s.due(1000000000),"disabled remains disabled even after delayed callbacks");
        s.configure(true,60,5000);
        req(s.remainingSeconds(5000)==3600,"re-enable uses retained selected interval");
        req(ChargingRefreshSchedule.limit(0)==1&&ChargingRefreshSchedule.limit(1000)==60,"safe slider range");
        ChargingRefreshSchedule climate=new ChargingRefreshSchedule();
        ChargingRefreshSchedule battery=new ChargingRefreshSchedule();
        battery.configure(true,1,1000);climate.configure(true,60,1000);
        req(battery.due(61000)&&!climate.due(61000),"separate timers");
        battery.configure(false,1,61000);
        req(!battery.due(3601000)&&climate.due(3601000),"disabling battery leaves climate independent");
        req(RefreshKind.forCommand("charging_read")==RefreshKind.BATTERY&&RefreshKind.forCommand("climate_read")==RefreshKind.CLIMATE&&RefreshKind.forCommand("charging_start")==null&&RefreshKind.forCommand("climate_start")==null,"automatic jobs read only");
        ChargingRefreshSchedule location=new ChargingRefreshSchedule();location.configure(true,15,1000);
        req(!location.due(900999)&&location.due(901000)&&climate.due(3601000),"independent location interval");
        location.configure(false,15,901001);req(!location.due(Long.MAX_VALUE-1)&&climate.due(3601000),"disabling GPS leaves climate schedule intact");
        req(RefreshKind.forCommand("location_read")==RefreshKind.LOCATION,"location job mapped to read-only refresh");
        for(RefreshKind k:RefreshKind.values()){
            req(k.route(true,true,false,true)==RefreshKind.Route.WAIT&&k.route(false,true,true,true)==RefreshKind.Route.WAIT&&k.route(false,false,false,false)==RefreshKind.Route.WAIT,"no navigation from editor, ambiguous or unknown screen "+k);
            req(k.route(false,false,false,true)==RefreshKind.Route.OPEN_TILE,"open only target dashboard tile "+k);
            req(k.route(false,true,false,false)==(k==RefreshKind.BATTERY?RefreshKind.Route.READ:RefreshKind.Route.CLOSE_OTHER),"battery sheet navigation "+k);
            req(k.route(false,false,true,false)==(k==RefreshKind.CLIMATE?RefreshKind.Route.READ:RefreshKind.Route.CLOSE_OTHER),"climate sheet navigation "+k);
            String nonce="session",base=nonce+":"+k.minutesKey()+":",sw=nonce+":"+k.enabledKey()+":";
            req(RefreshKind.parse(nonce,base+"1",false,false).minutes==1&&RefreshKind.parse(nonce,base+"60.0",false,false).minutes==60,"valid whole intervals "+k);
            req(RefreshKind.parse(nonce,sw+"ON",false,false).kind==k&&RefreshKind.parse(nonce,sw+"OFF",false,false).enabled==false,"independent switch "+k);
            for(String invalid:new String[]{"0","61","2.5","NaN","-1","1e1",""," 5"})req(RefreshKind.parse(nonce,base+invalid,false,false)==null,"reject invalid interval "+invalid);
            req(RefreshKind.parse(nonce,base+"5",true,false)==null&&RefreshKind.parse(nonce,base+"5",false,true)==null&&RefreshKind.parse("old",base+"5",false,false)==null,"ignore retained duplicate stale settings");
        }
    }
}
