package nl.twanjaarsveld.vwbridge;
import java.util.*;

public final class ChargingSmoke {
    static VwTapGeometry.Box b(int l,int t,int r,int d){return new VwTapGeometry.Box(l,t,r,d);}
    static VwBatteryReading.Token t(String s,int l,int top,int r,int d){return new VwBatteryReading.Token(s,b(l,top,r,d));}
    static void req(boolean b,String label){if(!b)throw new AssertionError(label);System.out.println("PASS: "+label);}
    static VwTapGeometry.Box frame=b(0,0,626,1536),sheet=b(0,609,626,1536);
    static VwPresetRules.Page page(List<VwBatteryReading.Token> n){List<String> labels=new ArrayList<>();for(VwBatteryReading.Token t:n)labels.add(t.text);return VwPresetRules.page(labels);}
    static VwChargingReading.Result read(List<VwBatteryReading.Token> n){return VwChargingReading.read(n,frame,sheet,page(n));}
    public static void main(String[] args){
        // Exact accessibility labels and bounds supplied by the user after v0.6.6.
        VwTapGeometry.Box realFrame=b(0,0,968,2376),realSheet=b(0,847,968,2376);
        VwTapGeometry.Box realStop=b(105,2166,863,2292);
        VwBatteryReading.Token realSoc=t("31%\u00a0•\u00a0Charging",340,1505,628,1556);
        VwBatteryReading.Token realDesc=t("Charging status. Battery charge level: 31 per cent. Currently charging",340,1505,628,1556);
        List<VwBatteryReading.Token> actual=Arrays.asList(
            t("Close",54,996,117,1059),
            t("Stop charging",105,2166,863,2292),
            t("Range overview. Battery range: 124 kilometres",123,1102,845,1463),
            realSoc,realDesc,
            t("Charging details. 5 hours and. 35 minutes of charging time left. Charging speed: 43 kilometres per hour. Charging capacity: 8 kilowatt",53,1640,915,1808),
            t("Charging method. Immediate charging. Change charging method",53,1871,915,2040));
        req(page(actual)==VwPresetRules.Page.CHARGING,"actual VW accessibility tree page recognized");
        VwChargingReading.Result real=VwChargingReading.read(actual,realFrame,realSheet,page(actual));
        req(real.recognized&&Boolean.TRUE.equals(real.active)&&"charging".equals(real.status),"spoken and displayed charging status agree");
        req(real.battery==31&&real.range==124,"actual battery and range: 31%, 124 km");
        req(real.power==8&&real.speed==43&&real.remaining==335,"merged descriptions: 8 kW, 43 km/h, 5h35=335 minutes");
        req("immediate charging".equals(real.mode),"actual charging method row recognized");
        req(VwChargingReading.action("Stop charging",false)&&VwChargingReading.actionBox(real,realFrame,Collections.singletonList(realStop))==realStop,"real Stop charging button bounds accepted");
        req(VwChargingReading.actionBox(real,realFrame,Collections.singletonList(b(53,1871,915,2040)))==null,"charging method row cannot be selected as Stop");
        List<VwBatteryReading.Token> descOnly=new ArrayList<>(actual);descOnly.remove(realSoc);
        real=VwChargingReading.read(descOnly,realFrame,realSheet,page(descOnly));
        req(real.recognized&&real.battery==31&&Boolean.TRUE.equals(real.active),"content description alone suffices when visible text omitted");
        List<VwBatteryReading.Token> inconsistent=new ArrayList<>(actual);
        inconsistent.add(t("Charging status. Battery charge level: 31 per cent. Currently not charging",340,1505,628,1556));
        real=VwChargingReading.read(inconsistent,realFrame,realSheet,page(inconsistent));
        req(real.active==null,"contradictory status blocks action");
        // User's exact v0.6.14 diagnostic: VW exposes "One hour and. 45 minutes",
        // but the visual stats node has no accessible label at all.
        List<VwBatteryReading.Token> oneHour=Arrays.asList(
            t("Close",54,996,117,1059), t("Stop charging",105,2166,863,2292),
            t("Range overview. Battery range: 335 kilometres",123,1102,845,1463),
            t("90% · Charging",340,1505,628,1556),
            t("Charging status. Battery charge level: 90 per cent. Currently charging",340,1505,628,1556),
            t("Charging details. One hour and. 45 minutes of charging time left. Charging speed: 27 kilometres per hour. Charging capacity: 10 kilowatt",53,1640,915,1808),
            new VwBatteryReading.Token("",b(106,1699,227,1750),"chargingStatsRemainingChargeTime"),
            t("Charging method. Immediate charging. Change charging method",53,1871,915,2040));
        VwChargingReading.Result corrected=VwChargingReading.read(oneHour,realFrame,realSheet,page(oneHour));
        req(corrected.recognized&&corrected.remaining!=null&&corrected.remaining==105&&corrected.power==10&&corrected.speed==27,"actual user's One hour and. 45 minutes is 105 min");
        req("105".equals(VehicleTelemetry.mqttState("charging_remaining_min",corrected.remaining)),"actual diagnostic publishes 105");
        // User's exact v0.6.7 stopped charging screen.
        VwTapGeometry.Box stoppedSheet=b(0,1057,968,2376),start=b(105,2166,863,2292);
        List<VwBatteryReading.Token> stopped=Arrays.asList(
            t("Close",54,1206,117,1269),
            t("Start charging",105,2166,863,2292),
            t("Range overview. Battery range: 130 kilometres",123,1312,845,1673),
            t("Battery 33 %",363,1715,605,1766),
            t("Charging status. Battery charge level: 33 per cent. Charging stopped",363,1715,605,1766),
            t("Charging method. Immediate charging. Change charging method",53,1871,915,2040));
        VwChargingReading.Result stoppedReading=VwChargingReading.read(stopped,realFrame,stoppedSheet,page(stopped));
        req(stoppedReading.recognized&&Boolean.FALSE.equals(stoppedReading.active)&&"charging stopped".equals(stoppedReading.status),"actual stopped charging tree recognized as inactive");
        req(stoppedReading.battery==33&&stoppedReading.range==130,"actual stopped battery and range");
        req(VwChargingReading.action("Start charging",true)&&VwChargingReading.actionBox(stoppedReading,realFrame,Collections.singletonList(start))==start,"actual Start charging button bounds accepted");
        req(stoppedReading.power==0&&stoppedReading.speed==0&&stoppedReading.remaining==null,"confirmed stopped sends zero power/speed and clears old duration");
        List<VwBatteryReading.Token> bareIdle=new ArrayList<>(stopped);
        bareIdle.remove(4);
        VwChargingReading.Result noDesc=VwChargingReading.read(bareIdle,realFrame,stoppedSheet,page(bareIdle));
        req(noDesc.recognized&&Boolean.FALSE.equals(noDesc.active)&&noDesc.power==0&&noDesc.speed==0&&noDesc.remaining==null,"Start charging plus known range and plain SOC reads idle even without status description");
        List<VwBatteryReading.Token> stale=new ArrayList<>(stopped);
        stale.add(t("Charging details. 45 minutes of charging time left. Charging speed: 43 kilometres per hour. Charging capacity: 8 kilowatt",100,1800,800,1850));
        VwChargingReading.Result staleRead=VwChargingReading.read(stale,realFrame,stoppedSheet,page(stale));
        req(staleRead.power==0&&staleRead.speed==0&&staleRead.remaining==null,"confirmed stopped overrides stale stats while screen updates");
        req("0".equals(VehicleTelemetry.mqttState("charging_power_kw",staleRead.power))&&"0".equals(VehicleTelemetry.mqttState("charging_speed_kmh",staleRead.speed))&&"None".equals(VehicleTelemetry.mqttState("charging_remaining_min",staleRead.remaining)),"retained MQTT replaces old numeric state after stop");
        List<VwBatteryReading.Token> complete=new ArrayList<>(stopped);
        complete.set(4,t("Charging status. Battery charge level: 33 per cent. Target charge level reached",363,1715,605,1766));
        VwChargingReading.Result finished=VwChargingReading.read(complete,realFrame,stoppedSheet,page(complete));
        req(finished.recognized&&Boolean.FALSE.equals(finished.active)&&finished.remaining==0&&finished.power==0,"target reached clears charging and remaining time");
        // GitHub issue #2: 80% limit reached, shown as "Conservation charging".
        // Build a fixture from the reported status and existing verified sheet layout.
        List<VwBatteryReading.Token> conservation=Arrays.asList(
            t("Close",54,1206,117,1269),
            t("Range overview. Battery range: 300 kilometres",123,1312,845,1673),
            new VwBatteryReading.Token("80% • Conservation charging",b(300,1715,668,1766),"rangeArcBatterySoc"),
            t("Charging status. Battery charge level: 80 per cent. Conservation charging",300,1715,668,1766),
            t("Charging method. Immediate charging. Change charging method",53,1871,915,2040));
        VwChargingReading.Result maintained=VwChargingReading.read(conservation,realFrame,stoppedSheet,page(conservation));
        req(page(conservation)==VwPresetRules.Page.CHARGING,"issue #2: conservation sheet recognized without Start/Stop");
        req(maintained.recognized&&"conservation charging".equals(maintained.status)&&Boolean.FALSE.equals(maintained.active),"issue #2: conservation charging is inactive");
        req(maintained.battery==80&&maintained.range==300&&maintained.power==0&&maintained.speed==0&&maintained.remaining==0,"issue #2: actual battery and range, target reached, no stale charging metrics");
        req(RefreshKind.CLIMATE.route(false,maintained.recognized,false,false)==RefreshKind.Route.CLOSE_OTHER,"issue #2: climate refresh can close the conservation sheet");
        List<VwBatteryReading.Token> bareConservation=new ArrayList<>(conservation);
        bareConservation.remove(bareConservation.size()-1);
        VwChargingReading.Result minimal=VwChargingReading.read(bareConservation,realFrame,stoppedSheet,page(bareConservation));
        req(minimal.recognized&&Boolean.FALSE.equals(minimal.active),"conservation sheet with actual SOC and range anchors but no CTA/mode recognized");
        req(!VwChargingReading.read(bareConservation,realFrame,null,page(bareConservation)).recognized,"no structurally verified sheet: do not infer conservation popup");
        List<VwBatteryReading.Token> conflictingConservation=new ArrayList<>(conservation);
        conflictingConservation.add(t("Charging status. Battery charge level: 80 per cent. Currently charging",300,1715,668,1766));
        req(VwChargingReading.read(conflictingConservation,realFrame,stoppedSheet,page(conflictingConservation)).active==null,"conservation versus active conflict stays unknown");
        req("conservation charging".equals(VwChargingReading.status("80% • Instandhoudingsladen"))&&"conservation charging".equals(VwChargingReading.status("Laadstatus. Acculading: 80 procent. Onderhoudsladen")),"Dutch conservation charging aliases");
        req(VwChargingReading.status("Conservation charging recommended")==null,"unrelated recommendation is not a charging state");
        // An automatic refresh must recognize the end of charging even when the
        // new sheet has no Start/Stop, charging stats or method selector.
        for(String label:Arrays.asList("Charging completed","Charging is complete","Fully charged","Charge limit reached","Charging process finished","Laden is voltooid","Laadlimiet is bereikt","Accu is opgeladen")){
            List<VwBatteryReading.Token> completed=Arrays.asList(
                t("Close",54,1206,117,1269),
                t("Range overview. Battery range: 300 kilometres",123,1312,845,1673),
                new VwBatteryReading.Token("90% • "+label,b(300,1715,668,1766),"rangeArcBatterySoc"));
            VwChargingReading.Result done=VwChargingReading.read(completed,realFrame,stoppedSheet,page(completed));
            req(done.recognized&&Boolean.FALSE.equals(done.active)&&done.power==0&&done.speed==0&&done.remaining==0,
                "completed popup without action becomes OFF and clears charging metrics: "+label);
            req(RefreshKind.BATTERY.route(false,done.recognized,false,false)==RefreshKind.Route.READ,"scheduled battery refresh can read completed popup");
        }
        List<VwBatteryReading.Token> noStatus=Arrays.asList(
            t("Range overview. Battery range: 300 kilometres",123,1312,845,1673),
            new VwBatteryReading.Token("Battery 90%",b(300,1715,668,1766),"rangeArcBatterySoc"));
        VwChargingReading.Result idleNoCTA=VwChargingReading.read(noStatus,realFrame,stoppedSheet,page(noStatus));
        req(idleNoCTA.recognized&&Boolean.FALSE.equals(idleNoCTA.active)&&idleNoCTA.power==0&&idleNoCTA.speed==0,"actual idle SOC/range sheet without CTA clears charging");
        List<VwBatteryReading.Token> partialActive=new ArrayList<>(noStatus);
        partialActive.add(new VwBatteryReading.Token("",b(106,1699,227,1750),"chargingStatsRemainingChargeTime"));
        req(!VwChargingReading.read(partialActive,realFrame,stoppedSheet,page(partialActive)).recognized,"partial active sheet is not mistaken for idle");
        List<VwBatteryReading.Token> unknownState=new ArrayList<>(noStatus);
        unknownState.add(t("Charging status. Battery charge level: 90 per cent. Updating",300,1715,668,1766));
        req(!VwChargingReading.read(unknownState,realFrame,stoppedSheet,page(unknownState)).recognized,"unknown SOC narration is not assumed to be idle");
        VwChargingReading.DashboardState verifiedIdle=new VwChargingReading.DashboardState(true,"not charging");
        VwChargingReading.Result partial=new VwChargingReading.Result(true,null,null,null,null,null,90.0,300.0,stoppedSheet);
        req(Boolean.FALSE.equals(partial.withDashboardFallback(verifiedIdle).active),"partial popup cannot erase confirmed dashboard OFF");
        req(VwChargingReading.read(conflictingConservation,realFrame,stoppedSheet,page(conflictingConservation)).withDashboardFallback(verifiedIdle).active==null,"contradictory charging states remain unknown");
        VwTapGeometry.Box tile=b(53,769,452,1168);
        List<VwBatteryReading.Token> dash=Arrays.asList(
            new VwBatteryReading.Token("Range overview. Battery range: 100 kilometres. Open details",tile,"rangeTile"),
            new VwBatteryReading.Token("Battery 24%",b(106,1070,303,1115),"electricSocText"));
        VwChargingReading.DashboardState idleDash=VwChargingReading.dashboard(dash,realFrame,tile);
        req(idleDash.recognized&&"not charging".equals(idleDash.status),"verified actual dashboard idle battery card clears charge state");
        VwTapGeometry.Box nlTile=b(57,834,506,1283),nlFrame=b(0,0,1080,1984);
        List<VwBatteryReading.Token> nlDash=Arrays.asList(
            new VwBatteryReading.Token("Overzicht actieradius. Wordt opgeladen. Accu-actieradius: 260 kilometer. Details inzien",nlTile,"rangeTile"),
            new VwBatteryReading.Token("",b(113,1172,450,1227),"electricSocText"),
            t("65% • 3:35 uur",113,1172,410,1227));
        req("charging".equals(VwChargingReading.dashboard(nlDash,nlFrame,nlTile).status),"actual OnePlus Dutch charging dashboard state");
        List<VwBatteryReading.Token> conservationDash=Arrays.asList(
            new VwBatteryReading.Token("Range overview. Conservation charging. Battery range: 300 kilometres. Open details",tile,"rangeTile"),
            new VwBatteryReading.Token("80% • Conservation charging",b(106,1070,303,1115),"electricSocText"));
        VwChargingReading.DashboardState conserved=VwChargingReading.dashboard(conservationDash,realFrame,tile);
        req(conserved.recognized&&Boolean.FALSE.equals(VwChargingReading.active(conserved.status))&&VwChargingReading.targetReached(conserved.status),"dashboard conservation clears stale charging values and sets remaining duration zero");
        List<VwBatteryReading.Token> dashActive=new ArrayList<>(dash);
        dashActive.add(t("Range overview. Currently charging. Battery range: 100 kilometres. Open details",53,769,452,1168));
        req("charging".equals(VwChargingReading.dashboard(dashActive,realFrame,tile).status),"explicit active narration takes precedence over plain SOC");
        dashActive.add(t("Range overview. Charging stopped. Battery range: 100 kilometres. Open details",53,769,452,1168));
        req(VwChargingReading.dashboard(dashActive,realFrame,tile).recognized&&VwChargingReading.dashboard(dashActive,realFrame,tile).status==null,"conflicting tile status is unknown");
        req(!VwChargingReading.dashboard(dash,realFrame,null).recognized,"no idle inference from unrelated percentage without actual range tile");
        req("charging completed".equals(VwChargingReading.status("Laadstatus. Acculading: 90 procent. Laaddoel bereikt")),"Dutch target reached status");
        Set<Double> time=new LinkedHashSet<>();
        VwChargingReading.duration(time,"charging details. 35 minutes of charging time left. charging speed: 43 kilometres per hour. charging capacity: 8 kilowatt");
        req(time.equals(Collections.singleton(35.0)),"spoken remaining minutes with other metrics");
        time.clear();VwChargingReading.duration(time,"charging details. 2 hours of charging time left. charging speed: 43 kilometres per hour");
        req(time.equals(Collections.singleton(120.0)),"spoken remaining whole hours");
        // Screenshot fixture: user showed 102 km, 25% charging, 6:05 h, 44 km per h, 8 kW.
        List<VwBatteryReading.Token> active=Arrays.asList(t("Battery 24%",70,553,245,580),
            t("102 km",210,838,452,918),t("25% · Charging",218,974,410,1006),
            t("6:05 h",67,1101,160,1131),t("44 km per h",244,1101,391,1131),t("8 kW",493,1101,560,1131),
            t("Immediate charging",141,1248,537,1283),t("Stop",285,1431,341,1453));
        VwChargingReading.Result r=read(active);
        req(r.recognized&&Boolean.TRUE.equals(r.active)&&"charging".equals(r.status),"active charging popup recognized");
        req(r.battery==25&&r.range==102,"actual popup SOC and range, dimmed dashboard ignored");
        req(r.power==8&&r.speed==44&&r.remaining==365,"8 kW, 44 km/h and 6 h 05 min parsed correctly");
        req("immediate charging".equals(r.mode),"charging mode read as status only");
        req(!VwBatteryReading.K.matcher("44 km per h").find()&&!VwBatteryReading.K.matcher("44 km/h").find(),"charging rate not mistaken for remaining distance");
        VwTapGeometry.Box stop=b(285,1431,341,1453);
        req(VwChargingReading.actionBox(r,frame,Arrays.asList(stop,b(69,1400,560,1482)))==stop,"only lower charging CTA selected");
        req(VwChargingReading.actionBox(r,frame,Arrays.asList(b(140,1248,537,1283)))==null,"charging mode row not a CTA");
        List<VwBatteryReading.Token> off=Arrays.asList(t("100 km",210,1080,452,1150),t("Battery 24 % · Connect charging cable",110,1230,510,1270),t("Start",282,1431,344,1454));
        r=read(off);req(r.recognized&&Boolean.FALSE.equals(r.active)&&r.power==0&&r.speed==0&&r.remaining==null,"disconnected cable clears live charging metrics");
        List<VwBatteryReading.Token> paused=Arrays.asList(t("102 km",210,838,452,918),t("25% · Charging paused",218,974,410,1006),t("Immediate charging",141,1248,537,1283),t("Start",285,1431,341,1453));
        r=read(paused);req(r.recognized&&Boolean.FALSE.equals(r.active),"paused state recognized");
        List<VwBatteryReading.Token> split=Arrays.asList(t("102",200,838,350,918),t("km",354,865,430,918),
            t("25%",218,974,274,1006),t("Charging",278,974,410,1006),t("6:05",67,1101,133,1131),t("h",135,1101,160,1131),
            t("44",244,1101,275,1131),t("km per h",278,1101,391,1131),t("8",493,1101,510,1131),t("kW",512,1101,560,1131),t("Stop",285,1431,341,1453));
        r=read(split);req(r.recognized&&r.power==8&&r.speed==44&&r.remaining==365&&r.range==102&&r.battery==25,"split numeric/unit nodes, no mixed columns");
        // A visible HH:mm value without a unit plus an incomplete spoken minutes label.
        List<VwBatteryReading.Token> reported=new ArrayList<>(active);
        reported.set(3,t("1:45",67,1101,160,1131));
        reported.add(t("Charging details. 45 minutes of charging time left. Charging speed: 44 kilometres per hour. Charging capacity: 8 kilowatt",45,1085,580,1150));
        req(read(reported).remaining!=null&&read(reported).remaining==105,"reported 1:45 must override its minute component, not become 45");
        for(String text:new String[]{"1:45 h","1:45","1 h 45 min","1 hour, and 45 minutes","1 hour and. 45 minutes of charging time left","1 hr. and 45 minutes of charging time left","charging details. 1 hour of charging time left. 45 minutes of charging time left."}){
            time.clear();VwChargingReading.duration(time,text);req(time.equals(Collections.singleton(105.0)),"1h45 parsed from "+text);
        }
        for(String text:new String[]{"One hour and. 45 minutes of charging time left","one hour and forty-five minutes","an hour and forty five minutes","1 hour and forty-five minutes"}){
            time.clear();VwChargingReading.duration(time,text);req(time.equals(Collections.singleton(105.0)),"spoken numbers: "+text);
        }
        time.clear();VwChargingReading.duration(time,"one minute of charging time left");req(time.equals(Collections.singleton(1.0)),"singular minute");
        time.clear();VwChargingReading.duration(time,"one hour of charging time left");req(time.equals(Collections.singleton(60.0)),"singular hour");
        time.clear();VwChargingReading.duration(time,"0:45");req(time.equals(Collections.singleton(45.0)),"45 minutes remains 45");
        time.clear();VwChargingReading.duration(time,"10:05 h");req(time.equals(Collections.singleton(605.0)),"multi-digit hours");
        time.clear();VwChargingReading.duration(time,"1:99 h");req(time.isEmpty(),"invalid minute component not misread as 99 hours");
        List<VwBatteryReading.Token> anchorOnly=new ArrayList<>(active);
        anchorOnly.set(3,new VwBatteryReading.Token("1:45",b(67,1101,160,1131),"chargingStatsRemainingChargeTime"));
        anchorOnly.remove(5);anchorOnly.remove(4);
        anchorOnly.add(t("45 minutes of charging time left",45,1085,580,1150));
        req(read(anchorOnly).remaining==105,"identified stats field permits bare clock without rate and power text");
        List<VwBatteryReading.Token> splitTime=new ArrayList<>(anchorOnly);
        splitTime.set(3,new VwBatteryReading.Token("",b(55,1095,165,1139),"chargingStatsRemainingChargeTime"));
        splitTime.add(t("1 h",57,1101,97,1131));splitTime.add(t("45 min",98,1101,164,1131));
        req(read(splitTime).remaining==105,"hours and minutes split inside the verified duration field");
        List<VwBatteryReading.Token> departure=new ArrayList<>(active);departure.remove(3);
        departure.add(t("1:45",300,1255,360,1285));departure.add(t("Departure time 2:30 h",160,1290,430,1320));
        req(read(departure).remaining==null,"unrelated departure clock ignored");
        List<VwBatteryReading.Token> conflictDuration=new ArrayList<>(reported);
        conflictDuration.add(t("2:45 h",68,1102,161,1132));
        req(read(conflictDuration).remaining==null,"conflicting full times remain unknown");
        req("105".equals(VehicleTelemetry.mqttState("charging_remaining_min",read(reported).remaining)),"MQTT duration sends integer 105 minutes");
        List<VwBatteryReading.Token> climate=Arrays.asList(t("Air Conditioning",210,650,452,690),t("Window heating",130,1145,340,1180),t("Start",280,1431,345,1454),t("19°",260,840,360,925));
        req(!read(climate).recognized,"climate panel never treated as charging");
        List<VwBatteryReading.Token> settings=Arrays.asList(t("Vehicle name",50,200,250,250),t("Charging up to (50-100%)",70,510,510,550),t("90%",500,610,560,650));
        req(!read(settings).recognized,"charging limit Settings never treated as charging popup");
        List<VwBatteryReading.Token> conflict=new ArrayList<>(active);conflict.add(t("22 kW",490,1150,560,1180));
        req(read(conflict).power==null,"ambiguous power not published");
        req(VwChargingReading.status("Immediate charging")==null&&VwChargingReading.active("starting charging")==null,"mode and transitional status never treated as active");
    }
}
