package nl.twanjaarsveld.vwbridge;

import java.util.*;
import java.util.regex.*;

/** Typed data from the verified VW battery/charging sheet; no inferred power or rate. */
final class VwChargingReading {
    static final String[] KEYS={"charging_power_kw","charging_speed_kmh","charging_remaining_min"};
    static final String[] LABELS={"Charging power","Charging speed","Remaining charging time"};
    static final String[] UNITS={"kW","km/h","min"};
    static final String[] CLASSES={"power","speed","duration"};
    static final String[] TEXT_KEYS={"charging_status","charging_mode","charging_active"};
    static final String[] MODES={"immediate charging","charging at departure time","charging at preferred times","preferred charging times","scheduled charging","charging and air conditioning","charging at departure times"};
    static final String[] ON={"charging","charging in progress","battery is charging"};
    static final String[] OFF={"connect charging cable","not charging","charging paused","charging complete","charging completed","charging stopped","charging finished","charging ended","ready to charge","waiting to charge","waiting for charging","charging interrupted","charging error","charging scheduled","charging cable connected","charging not active","charging not started","target charge level reached","charge target reached","charging target reached","not connected","charging cable not connected","conservation charging"};
    static final String[] TRANSITION={"starting charging","stopping charging","charging starting","charging stopping","charging is starting","charging is stopping"};
    static final String NUMBER="(?<![\\d.,+\\-])([0-9]{1,4}(?:[.,][0-9]+)?)(?![\\d.,])";
    static final String POWER_UNIT="(?:kw|kilowatts?)";
    static final String RATE_UNIT="(?:km|kilomet(?:er|re)s?)\\s*(?:/\\s*h(?:our)?|per\\s+(?:h|hours?))(?![a-z])";
    static final Pattern POWER=Pattern.compile(NUMBER+"\\s*"+POWER_UNIT+"(?![a-z])");
    static final Pattern RATE=Pattern.compile(NUMBER+"\\s*"+RATE_UNIT);
    static final String CLOCK_NUM="(?<![\\d.,:+-])([0-9]{1,3})\\s*:\\s*([0-5][0-9])(?![\\d:])";
    static final String HOUR="(?:h|hours?|hrs?)", MINUTE="(?:m|min|minutes?)";
    static final String SEPARATOR="\\s*[.,;]?\\s*(?:(?:and|en)\\s*[.,;]?\\s*)?";
    static final Pattern CLOCK=Pattern.compile(CLOCK_NUM+"\\s*"+HOUR+"(?![a-z])");
    static final Pattern BARE_CLOCK=Pattern.compile("^"+CLOCK_NUM+"$");
    static final Pattern CLOCK_VALUE=Pattern.compile(CLOCK_NUM);
    static final Pattern HOURS_MIN=Pattern.compile("(?<![\\d.,:+-])([0-9]{1,3})\\s*"+HOUR+"(?![a-z])"+SEPARATOR+"([0-5]?[0-9])\\s*"+MINUTE+"(?![a-z])");
    static final String DURATION_NUM="(?<![\\d.,:+-])([0-9]{1,4}(?:[.,][0-9]+)?)(?![\\d.,:])";
    static final Pattern HOURS=Pattern.compile(DURATION_NUM+"\\s*"+HOUR+"(?![a-z])");
    static final Pattern MINS=Pattern.compile(DURATION_NUM+"\\s*"+MINUTE+"(?![a-z])");
    static final Pattern SPOKEN_STATUS=Pattern.compile("^charging status[. :]+battery charge level[ :]+[0-9]{1,3}\\s*"+VwBatteryReading.UNIT_P+"[. ;·•]+(.+)$");
    static final Pattern SPOKEN_MODE=Pattern.compile("^charging method[. :]+(.+?)[. ,:]+change charging method[.]?$");
    static final Pattern SPOKEN_HOURS=Pattern.compile(DURATION_NUM+"\\s*"+HOUR+"\\s+(?:of )?charging time left");
    static final Pattern SPOKEN_MINUTES=Pattern.compile(DURATION_NUM+"\\s*"+MINUTE+"\\s+(?:of )?charging time left");
    static boolean action(String label,boolean start){
        String t=VwPresetRules.norm(label);
        return t.matches((start?"start":"stop")+"(?: charging)?(?:[.,: ]+button)?[.]?");
    }
    static String status(String label){
        String t=VwPresetRules.norm(label);
        Matcher spoken=SPOKEN_STATUS.matcher(t);
        if(spoken.matches())t=spoken.group(1).trim();
        else t=t.replaceFirst("^(?:battery\\s*)?[0-9]{1,3}\\s*"+VwBatteryReading.UNIT_P+"\\s*[·•,.:;–-]*\\s*","").replaceFirst("^charging status[ :]+","");
        t=t.replaceFirst("[.]$","").trim();
        // Text and contentDescription describe the same current charging state.
        if(t.equals("currently charging")||Arrays.asList(ON).contains(t))return "charging";
        if(t.equals("currently not charging"))return "not charging";
        if(t.matches("(?:charging|charge|charging process) (?:is )?(?:complete|completed|finished|ended|done|successful)|(?:battery (?:is )?)?fully charged|charged|(?:target charge level|target charging level|charge target|charging target|charge limit|charging limit|target charge|target) (?:has been |is )?reached"))return "charging completed";
        for(String[] states:new String[][]{OFF,TRANSITION})for(String state:states)if(t.equals(state))return state;
        return null;
    }
    // Issue #2: VW uses conservation charging once the requested target is reached.
    // It is a non-active, target-reached state, not the "charging" mode or a transition.
    static boolean targetReached(String status){return "charging completed".equals(status)||"conservation charging".equals(status);}
    static Boolean active(String status){
        if(status==null)return null;
        if(Arrays.asList(ON).contains(status))return true;
        if(Arrays.asList(OFF).contains(status))return false;
        return null;
    }
    static String mode(String label){
        String t=VwPresetRules.norm(label);
        Matcher spoken=SPOKEN_MODE.matcher(t);
        if(spoken.matches()){
            String method=spoken.group(1).trim();
            // The accessibility row explicitly identifies a single current method;
            // it is a read-only string, never a selector or command.
            if(method.length()<=80&&method.matches("[a-z0-9][a-z0-9 /&–-]*"))return method;
        }
        for(String s:MODES)if(t.equals(s)||t.equals(s+".")||t.equals(s+". open details")||t.equals(s+", open details")||t.equals(s+". button"))return s;
        return null;
    }
    static boolean likelyPage(Collection<String> labels){
        boolean state=false,pct=false,action=false,metric=false,mode=false,explicitAction=false,range=false;
        for(String s:labels){
            String t=VwPresetRules.norm(s);
            state|=status(t)!=null; pct|=VwBatteryReading.P.matcher(t).find();
            action|=action(t,true)||action(t,false);
            explicitAction|=explicitAction(t,true)||explicitAction(t,false);range|=t.startsWith("range overview")||t.startsWith("battery range");
            mode|=mode(t)!=null;metric|=POWER.matcher(t).find()||RATE.matcher(t).find()||CLOCK.matcher(t).find();
        }
        // Generic "Start", "Stop", or "Charging" by themselves are not enough.
        return pct&&((state&&(action||mode||metric))||(explicitAction&&(range||mode)));
    }
    static boolean explicitAction(String label,boolean start){
        return VwPresetRules.norm(label).matches((start?"start":"stop")+" charging(?:[.,: ]+button)?[.]?");
    }
    static boolean plainSoc(String label){
        return VwPresetRules.norm(label).matches("(?:battery(?: charge level)?\\s*[: ]?\\s*)?[0-9]{1,3}\\s*"+VwBatteryReading.UNIT_P+"[.]?");
    }
    static boolean id(String actual,String name){return actual.equals(name)||actual.equals("com.volkswagen.weconnect:id/"+name);}
    static boolean containsSocField(List<VwBatteryReading.Token> all,VwTapGeometry.Box sheet){
        for(VwBatteryReading.Token t:all)if(id(t.id,"rangeArcBatterySoc")&&t.box.valid()&&sheet.contains(t.box))return true;
        return false;
    }
    static String resolveState(Set<String> states){
        if(states.size()==1)return states.iterator().next();
        if(states.isEmpty())return null;
        boolean on=false,off=false,transition=false;
        for(String state:states){Boolean a=active(state);on|=Boolean.TRUE.equals(a);off|=Boolean.FALSE.equals(a);transition|=a==null;}
        if(transition||on==off)return null;
        if(on)return "charging";
        // Multiple representations can disagree on the reason but agree that no charge is flowing.
        for(String state:new String[]{"connect charging cable","conservation charging","charging completed","charging paused","charging stopped","charging interrupted","charging scheduled"})if(states.contains(state))return state;
        return "not charging";
    }
    /** A dashboard tile is a separate, read-only source; explicit evidence wins over bare battery text. */
    static final class DashboardState {
        final boolean recognized;final String status;
        DashboardState(boolean recognized,String status){this.recognized=recognized;this.status=status;}
    }
    static DashboardState dashboard(List<VwBatteryReading.Token> all,VwTapGeometry.Box frame,VwTapGeometry.Box tile){
        if(tile==null||!VwBatteryReading.leftBox(tile,frame))return new DashboardState(false,null);
        Set<String> states=new LinkedHashSet<>();boolean plain=false,time=false;List<VwTapGeometry.Box> soc=new ArrayList<>();
        for(VwBatteryReading.Token t:all)if(id(t.id,"electricSocText")&&tile.contains(t.box)&&t.box.valid())soc.add(t.box);
        for(VwBatteryReading.Token t:all)if(t.box.valid()&&tile.contains(t.box)){
            boolean socField=false;for(VwTapGeometry.Box b:soc)if(b.contains(t.box))socField=true;
            if(socField){
                String status=status(t.text);if(status!=null)states.add(status);
                plain|=plainSoc(t.text)&&t.text.startsWith("battery");
                time|=t.text.matches("[0-9]{1,3}\\s*%\\s*[·•]\\s*[0-9]{1,3}:[0-5][0-9]\\s*(?:h|hours?)");
            }
            // Recognize the range tile's own narrated state, not charging settings or a nearby card.
            if(t.text.startsWith("range overview"))for(String segment:t.text.split("[.;]")){
                String state=status(segment.trim());if(state!=null)states.add(state);
            }
        }
        if(!states.isEmpty())return new DashboardState(true,resolveState(states));
        if(time)return new DashboardState(true,"charging");
        if(plain)return new DashboardState(true,"not charging");
        return new DashboardState(false,null);
    }
    static final class Result{
        final boolean recognized,stateEvidence;final String status,mode;final Boolean active;
        final Double power,speed,remaining,battery,range;
        final VwTapGeometry.Box sheet;
        Result(boolean recognized,String status,String mode,Double power,Double speed,Double remaining,Double battery,Double range,VwTapGeometry.Box sheet){this(recognized,status,mode,power,speed,remaining,battery,range,sheet,status!=null);}
        Result(boolean recognized,String status,String mode,Double power,Double speed,Double remaining,Double battery,Double range,VwTapGeometry.Box sheet,boolean stateEvidence){
            this.recognized=recognized;this.stateEvidence=stateEvidence;this.status=status;this.mode=mode;this.active=active(status);this.power=Boolean.FALSE.equals(active)?Double.valueOf(0):power;this.speed=Boolean.FALSE.equals(active)?Double.valueOf(0):speed;this.remaining=Boolean.FALSE.equals(active)?(targetReached(status)?Double.valueOf(0):null):remaining;this.battery=battery;this.range=range;this.sheet=sheet;
        }
        Result withDashboardFallback(DashboardState dashboard){
            if(status!=null||stateEvidence||dashboard==null||active(dashboard.status)==null)return this;
            return new Result(recognized,dashboard.status,mode,power,speed,remaining,battery,range,sheet,true);
        }
        String summary(){return (status==null?"Charging details":status)+(power==null?"":" · "+VehicleTelemetry.displayWhole(power)+" kW")+(speed==null?"":" · "+VehicleTelemetry.displayWhole(speed)+" km/h")+(remaining==null?"":" · "+VehicleTelemetry.displayWhole(remaining)+" min");}
    }
    static Result empty(){return new Result(false,null,null,null,null,null,null,null,null);}
    static String uniqueText(Set<String> values){return values.size()==1?values.iterator().next():null;}
    // VW spells out singular units ("One hour") in its grouped accessibility
    // description, while plural durations may be numeric. Normalize only words
    // directly attached to a duration unit, not other spoken text or addresses.
    static final String[] SMALL_WORDS={"zero","one","two","three","four","five","six","seven","eight","nine","ten","eleven","twelve","thirteen","fourteen","fifteen","sixteen","seventeen","eighteen","nineteen"};
    static final String[] TENS_WORDS={"","","twenty","thirty","forty","fifty","sixty","seventy","eighty","ninety"};
    static final Map<String,Integer> DURATION_WORDS=new LinkedHashMap<>();
    static final Pattern WORD_DURATION;
    static {
        for(int i=0;i<SMALL_WORDS.length;i++)DURATION_WORDS.put(SMALL_WORDS[i],i);
        for(int n=2;n<TENS_WORDS.length;n++){
            DURATION_WORDS.put(TENS_WORDS[n],10*n);
            for(int j=1;j<=9;j++)DURATION_WORDS.put(TENS_WORDS[n]+" "+SMALL_WORDS[j],10*n+j);
        }
        DURATION_WORDS.put("an",1);DURATION_WORDS.put("a",1);
        List<String> words=new ArrayList<>(DURATION_WORDS.keySet());
        words.sort(Comparator.comparingInt(String::length).reversed());
        List<String> patterns=new ArrayList<>();
        for(String word:words)patterns.add(word.replace(" ","[ -]"));
        WORD_DURATION=Pattern.compile("(?<![\\p{L}\\d-])("+String.join("|",patterns)+")(?=\\s+(?:"+HOUR+"|"+MINUTE+")(?![a-z]))");
    }
    static String normalizeDurationWords(String label){
        Matcher m=WORD_DURATION.matcher(label);StringBuffer out=new StringBuffer();
        while(m.find()){
            Integer n=DURATION_WORDS.get(m.group(1).replace('-',' '));
            m.appendReplacement(out,Matcher.quoteReplacement(n==null?m.group():String.valueOf(n)));
        }
        m.appendTail(out);return out.toString();
    }
    /** Complete HH:mm / hour+minute evidence beats only its own partial components.
     * Conflicting complete times are never resolved by guessing the largest number. */
    static final class DurationEvidence {
        final Set<Double> full=new LinkedHashSet<>(),hours=new LinkedHashSet<>(),minutes=new LinkedHashSet<>();
        static double number(String text){return Double.parseDouble(text.replace(',','.'));}
        void read(String text,boolean timeField){
            String label=normalizeDurationWords(VwPresetRules.norm(text));
            if(label.isEmpty()||label.matches(".*\\b(?:departure(?: time)?|arriv(?:al|e)|time of day|scheduled start|start time|finish at|ends at)\\b.*"))return;
            boolean found=false;
            Matcher m=CLOCK.matcher(label);
            while(m.find()){full.add(number(m.group(1))*60+number(m.group(2)));found=true;}
            if(!found){
                m=BARE_CLOCK.matcher(label);
                if(timeField&&m.matches()){full.add(number(m.group(1))*60+number(m.group(2)));found=true;}
                // Explicitly identified remaining duration, not a generic clock on a different row.
                else if(timeField||label.startsWith("charging details")||label.matches(".*(?:remaining(?: charging)? time|charging time left|time left to charge).*")){
                    m=CLOCK_VALUE.matcher(label);
                    while(m.find()){full.add(number(m.group(1))*60+number(m.group(2)));found=true;}
                }
            }
            m=HOURS_MIN.matcher(label);
            while(m.find()){full.add(number(m.group(1))*60+number(m.group(2)));found=true;}
            if(found)return;
            m=SPOKEN_HOURS.matcher(label);
            while(m.find()){hours.add(number(m.group(1))*60);found=true;}
            m=SPOKEN_MINUTES.matcher(label);
            while(m.find()){minutes.add(number(m.group(1)));found=true;}
            if(found)return;
            if(label.matches("^(?:remaining(?: charging)? time[: ]+|charging time[: ]+)?[0-9]+(?:[.,][0-9]+)?\\s*"+HOUR+"[.]?$")){
                m=HOURS.matcher(label);if(m.find())hours.add(number(m.group(1))*60);
            }
            if(label.matches("^(?:remaining(?: charging)? time[: ]+|charging time[: ]+)?[0-9]+\\s*"+MINUTE+"[.]?$")){
                m=MINS.matcher(label);if(m.find())minutes.add(number(m.group(1)));
            }
        }
        // Combine separately exposed hours/minutes only when they were found in the
        // same verified duration field (or the same merged charging-detail label).
        void combineComponents(){
            if(!full.isEmpty()||hours.size()!=1||minutes.size()!=1)return;
            double h=hours.iterator().next(),m=minutes.iterator().next();
            if(h%60==0&&m>=0&&m<60)full.add(h+m);
        }
        void merge(DurationEvidence other){full.addAll(other.full);hours.addAll(other.hours);minutes.addAll(other.minutes);}
        Double resolve(){
            if(full.size()>1)return null;
            if(full.size()==1){
                double n=full.iterator().next();
                double h=Math.floor(n/60)*60,m=n-h;
                for(double part:hours)if(part!=n&&part!=h)return null;
                for(double part:minutes)if(part!=n&&part!=m)return null;
                return valid(n)?n:null;
            }
            Set<Double> singles=new LinkedHashSet<>(hours);singles.addAll(minutes);
            Double n=VwBatteryReading.unique(singles);return n!=null&&valid(n)?n:null;
        }
        static boolean valid(double n){return Double.isFinite(n)&&n>=0&&n<=7*24*60;}
    }
    static void duration(Set<Double> out,String label){
        DurationEvidence evidence=new DurationEvidence();evidence.read(label,true);evidence.combineComponents();
        Double n=evidence.resolve();if(n!=null)out.add(n);
    }
    static boolean durationId(String id){return id.equals("chargingStatsRemainingChargeTime")||id.equals("com.volkswagen.weconnect:id/chargingStatsRemainingChargeTime");}
    static VwTapGeometry.Box durationField(List<VwBatteryReading.Token> all,VwTapGeometry.Box sheet){
        VwTapGeometry.Box field=null;
        for(VwBatteryReading.Token token:all)if(durationId(token.id)&&token.box.valid()&&sheet.contains(token.box)&&token.box.w()<sheet.w()*.55){
            VwTapGeometry.Box b=token.box;
            if(field!=null&&(field.l!=b.l||field.t!=b.t||field.r!=b.r||field.b!=b.b))return null;
            field=b;
        }
        return field;
    }
    static boolean statsRow(VwBatteryReading.Token time,List<VwBatteryReading.Token> scope,VwTapGeometry.Box frame){
        // Screenshot layout: remaining time, km/h, kW. All occupy a single
        // horizontal row; a bare clock elsewhere is not charging duration.
        boolean rate=false,power=false;
        for(VwBatteryReading.Token other:scope){
            if(other.box.x()<=time.box.x()||other.box.w()>frame.w()*.55)continue;
            if(Math.abs(other.box.y()-time.box.y())>Math.max(other.box.h(),time.box.h())*.6+frame.h()*.005)continue;
            rate|=RATE.matcher(other.text).find()||other.text.matches(RATE_UNIT);
            power|=POWER.matcher(other.text).find()||other.text.matches(POWER_UNIT);
        }
        return rate&&power;
    }
    static boolean durationToken(VwBatteryReading.Token token,VwTapGeometry.Box field,List<VwBatteryReading.Token> scope,VwTapGeometry.Box frame){
        return (field!=null&&field.contains(token.box))||(BARE_CLOCK.matcher(token.text).matches()&&statsRow(token,scope,frame));
    }
    static Result read(List<VwBatteryReading.Token> all,VwTapGeometry.Box frame,VwTapGeometry.Box sheet,VwPresetRules.Page page){
        if((page!=VwPresetRules.Page.CHARGING&&page!=VwPresetRules.Page.UNKNOWN)||!frame.valid())return empty();
        // Prefer Android's actual sheet bounds if exposed. Otherwise use lower area verified by the page.
        boolean actualSheet=sheet!=null&&sheet.valid()&&frame.contains(sheet)&&sheet.w()>=frame.w()*.65&&sheet.y()>=frame.y();
        if(!actualSheet)
            sheet=new VwTapGeometry.Box(frame.l,frame.t+(int)(frame.h()*.45),frame.r,frame.b);
        List<VwBatteryReading.Token> scope=new ArrayList<>();List<String> labels=new ArrayList<>();
        for(VwBatteryReading.Token t:all)if(!t.text.isEmpty()&&t.text.length()<=300&&t.box.valid()&&sheet.contains(t.box)){
            scope.add(t);labels.add(t.text);
        }
        boolean knownSoc=containsSocField(all,sheet),knownRange=false;
        boolean explicitStart=false,explicitStop=false,genericStart=false,genericStop=false,hasPlainSoc=false,explicitState=false,statsFields=false,plainKnownSoc=false,unknownSocState=false;
        List<VwTapGeometry.Box> socFields=new ArrayList<>();
        for(VwBatteryReading.Token t:all)if(t.box.valid()&&sheet.contains(t.box)){
            if(id(t.id,"rangeArcBatterySoc"))socFields.add(t.box);
            knownRange|=id(t.id,"rangeArcRangeAndUnit");
            statsFields|=id(t.id,"chargingStatsRemainingChargeTime")||id(t.id,"chargingStatsChargeRate")||id(t.id,"chargingStatsChargePower");
        }
        for(VwBatteryReading.Token t:scope){
            knownRange|=t.text.startsWith("range overview")||t.text.startsWith("battery range")||id(t.id,"rangeArcRangeAndUnit");
            if(plainSoc(t.text))hasPlainSoc=true;
            explicitState|=status(t.text)!=null;
            for(VwTapGeometry.Box b:socFields)if(b.contains(t.box)){
                if(plainSoc(t.text))plainKnownSoc=true;
                else if(status(t.text)==null)unknownSocState=true;
            }
            if(t.box.y()>sheet.t+sheet.h()*.80){
                explicitStart|=explicitAction(t.text,true);explicitStop|=explicitAction(t.text,false);
                genericStart|=action(t.text,true);genericStop|=action(t.text,false);
            }
        }
        // A genuine VW battery sheet may omit the spoken status after unplugging.
        // Only accept the otherwise-unknown layout with its actual SOC field and independent range/CTA anchors.
        // A target-reached sheet may omit the CTA and charging stats entirely.
        // Require the real bottom sheet and actual SOC/range anchors for that variant.
        boolean statusSheet=actualSheet&&knownSoc&&knownRange&&explicitState;
        // A completed/unplugged sheet can lose both its CTA and status narration.
        // Only infer idle from the actual SOC field, independent range anchor,
        // and absence of charging statistics/action evidence.
        boolean idleSheet=actualSheet&&knownSoc&&knownRange&&plainKnownSoc&&!unknownSocState&&!statsFields&&!genericStop&&!explicitStop;
        boolean structural=(knownSoc&&knownRange&&(genericStart||genericStop)&&hasPlainSoc)||statusSheet||idleSheet;
        if(!likelyPage(labels)&&!structural)return empty();
        if(page==VwPresetRules.Page.UNKNOWN&&!structural)return empty();
        Set<String> statuses=new LinkedHashSet<>(),modes=new LinkedHashSet<>();
        Set<Double> p=new LinkedHashSet<>(),v=new LinkedHashSet<>(),soc=new LinkedHashSet<>(),range=new LinkedHashSet<>();
        DurationEvidence d=new DurationEvidence(),fieldEvidence=new DurationEvidence();
        VwTapGeometry.Box timeField=durationField(all,sheet);
        for(VwBatteryReading.Token t:scope){
            String status=status(t.text),mode=mode(t.text);if(status!=null)statuses.add(status);if(mode!=null)modes.add(mode);
            VwBatteryReading.collect(p,POWER,t.text,1000);VwBatteryReading.collect(v,RATE,t.text,3000);
            DurationEvidence local=new DurationEvidence();
            boolean inField=durationToken(t,timeField,scope,frame);
            local.read(t.text,inField);
            if(t.text.startsWith("charging details")||t.text.contains("charging time left"))local.combineComponents();
            d.merge(local);
            if(inField)fieldEvidence.merge(local);
            if(!VwBatteryReading.bad(t.text)){
                VwBatteryReading.collect(soc,VwBatteryReading.P,t.text,100);
                VwBatteryReading.collect(range,VwBatteryReading.K,t.text,2000);
            }
        }
        // Separate amount and unit nodes. Pick the nearest unit/number pair in the same row.
        for(VwBatteryReading.Token unit:scope){
            String u=unit.text;
            if(!u.matches(POWER_UNIT+"|"+RATE_UNIT+"|h|hours?|hrs?|min|minutes?|%|km|kilomet(?:er|re)s?"))continue;
            VwBatteryReading.Token best=null;double score=Double.POSITIVE_INFINITY;boolean ambiguous=false;
            for(VwBatteryReading.Token n:scope){
                if(!n.text.matches("[0-9]{1,4}(?:[.,][0-9]+)?|[0-9]{1,3}:[0-5][0-9]")||!VwBatteryReading.sameRow(n.box,unit.box,frame))continue;
                double gap=Math.max(0,Math.max(n.box.l,unit.box.l)-Math.min(n.box.r,unit.box.r));
                double s=gap+Math.abs(n.box.y()-unit.box.y())*2;
                if(s<score-1){best=n;score=s;ambiguous=false;}else if(Math.abs(s-score)<=1&&best!=null&&!best.text.equals(n.text))ambiguous=true;
            }
            if(best==null||ambiguous)continue;
            String combined=best.text+" "+u;
            VwBatteryReading.collect(p,POWER,combined,1000);VwBatteryReading.collect(v,RATE,combined,3000);
            if(u.matches(HOUR+"|"+MINUTE)){
                DurationEvidence local=new DurationEvidence();
                boolean inField=durationToken(best,timeField,scope,frame);
                local.read(combined,inField);d.merge(local);
                if(inField)fieldEvidence.merge(local);
            }
            VwBatteryReading.collect(soc,VwBatteryReading.P,combined,100);VwBatteryReading.collect(range,VwBatteryReading.K,combined,2000);
        }
        fieldEvidence.combineComponents();d.merge(fieldEvidence);
        String state=resolveState(statuses);
        // A plain SOC plus a verified Start charging CTA (not generic climate Start) is inactive.
        if(statuses.isEmpty()&&hasPlainSoc&&knownRange&&(explicitStart||structural&&genericStart||idleSheet)&&!genericStop&&!explicitStop&&p.isEmpty()&&v.isEmpty()&&d.resolve()==null)state="not charging";
        if(state==null){p.clear();v.clear();d=new DurationEvidence();}

        return new Result(true,state,uniqueText(modes),VwBatteryReading.unique(p),VwBatteryReading.unique(v),d.resolve(),VwBatteryReading.unique(soc),VwBatteryReading.unique(range),sheet,!statuses.isEmpty()||state!=null);
    }
    static VwTapGeometry.Box actionBox(Result result,VwTapGeometry.Box frame,List<VwTapGeometry.Box> buttons){
        if(!result.recognized||result.sheet==null)return null;
        List<VwTapGeometry.Box> good=new ArrayList<>();
        for(VwTapGeometry.Box b:buttons)if(result.sheet.contains(b)&&b.y()>result.sheet.t+result.sheet.h()*.80)good.add(b);
        return VwTapGeometry.climateAction(frame,good);
    }
}
