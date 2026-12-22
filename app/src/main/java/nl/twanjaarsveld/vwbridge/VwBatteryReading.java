package nl.twanjaarsveld.vwbridge;

import java.util.*;
import java.util.regex.*;

/** Extract the current battery/range, never a charging target or an odometer.
 * Values on the VW card may be one merged label or several visual text nodes. */
final class VwBatteryReading {
    static final class Token {
        final String text,id;
        final VwTapGeometry.Box box;
        Token(String text,VwTapGeometry.Box box){this(text,box,"");}
        Token(String text,VwTapGeometry.Box box,String id){this.text=VwPresetRules.norm(text);this.box=box;this.id=id==null?"":id;}
    }
    static final class Result {
        final Double battery,range;
        final boolean dashboard,charging;
        final VwTapGeometry.Box anchor;
        final int tokens;
        Result(Double battery,Double range,boolean dashboard,boolean charging,VwTapGeometry.Box anchor,int tokens){
            this.battery=battery;this.range=range;this.dashboard=dashboard;this.charging=charging;this.anchor=anchor;this.tokens=tokens;
        }
        boolean recognized(){return dashboard||charging;}
        String summary(){return "page="+(dashboard?"dashboard":charging?"battery popup":"unrecognized")+"; battery="+(battery==null?"not exposed":VehicleTelemetry.displayWhole(battery))+"; range="+(range==null?"not exposed":VehicleTelemetry.displayWhole(range))+"; relevant labels="+tokens;}
    }
    static final String BAT="(?:battery(?:\\s+(?:level|charge|percentage|status))?|state of charge|accu(?:niveau)?|batterij(?:niveau)?|ladestand)";
    static final String UNIT_P="(?:%|percent(?:age)?|per\\s+cent|procent)";
    static final String UNIT_K="(?:km|kilomet(?:er|re)s?)";
    static final String NUM="(?<![\\d.,])([0-9]{1,4}(?:[.,][0-9]+)?)(?![\\d.,])";
    static final Pattern BAT_WORD=Pattern.compile("\\b"+BAT+"\\b");
    static final Pattern BAT_VALUE=Pattern.compile("\\b"+BAT+"\\s*[:=,·-]?\\s*"+NUM+"\\s*"+UNIT_P+"(?![a-z])");
    static final Pattern BAT_REVERSE=Pattern.compile(NUM+"\\s*"+UNIT_P+"\\s*[,·:-]?\\s*"+BAT+"\\b");
    static final Pattern P=Pattern.compile(NUM+"\\s*"+UNIT_P+"(?![a-z])");
    static final Pattern K=Pattern.compile(NUM+"\\s*"+UNIT_K+"(?![a-z/]|\\s*(?:/|per\\s+))");
    static final Pattern NUM_ONLY=Pattern.compile("^"+NUM+"$");
    static final Pattern BAT_NUM=Pattern.compile("^"+BAT+"\\s*[:=,·-]?\\s*"+NUM+"$");
    static boolean bad(String t){
        return t.matches(".*\\b(?:odometer|mileage|kilometerstand|trip|charging up to|charge limit|target charge|target battery|battery health|state of health|optimised battery|optimized battery|recommended|recommendation|maximum charge|reduced ac|automatically release|km/h|kwh)\\b.*");
    }
    static boolean batteryAnchor(String t){return !bad(t)&&BAT_WORD.matcher(t).find()&&!t.contains("air conditioning")&&t.length()<=180;}
    static boolean leftBox(VwTapGeometry.Box b,VwTapGeometry.Box f){
        return b.valid()&&f.valid()&&f.contains(b)&&b.w()<=f.w()*.55&&b.h()<=f.h()*.40&&b.x()<f.l+f.w()*.49;
    }
    static boolean sameRow(VwTapGeometry.Box a,VwTapGeometry.Box b,VwTapGeometry.Box f){
        if(!a.valid()||!b.valid())return false;
        int gap=Math.max(0,Math.max(a.l,b.l)-Math.min(a.r,b.r));
        return gap<=f.w()*.075&&Math.abs(a.y()-b.y())<=Math.max(a.h(),b.h())*.60+f.h()*.005;
    }
    static void collect(Set<Double> out,Pattern p,String t,double max){
        Matcher m=p.matcher(t);
        while(m.find()){
            double v=Double.parseDouble(m.group(1).replace(',','.'));
            if(v>=0&&v<=max)out.add(v);
        }
    }
    static Double unique(Set<Double> s){return s.size()==1?s.iterator().next():null;}
    static boolean action(Collection<String> labels){
        for(String t:labels)if(VwPresetRules.climateAction(t,true)||VwPresetRules.climateAction(t,false))return true;
        return false;
    }
    static Result read(List<Token> all,VwTapGeometry.Box frame,VwPresetRules.Page page){
        List<String> labels=new ArrayList<>();
        List<VwTapGeometry.Box> air=new ArrayList<>(),below=new ArrayList<>(),bats=new ArrayList<>();
        boolean forbidden=false,chargingHint=false;
        for(Token t:all){
            labels.add(t.text);
            if(VwPresetRules.airTile(t.text))air.add(t.box);
            if(VwPresetRules.dashboardBelow(t.text))below.add(t.box);
            if(batteryAnchor(t.text)&&leftBox(t.box,frame))bats.add(t.box);
            forbidden|=VwPresetRules.limitHeading(t.text)||t.text.contains("vehicle name")||t.text.contains("reduced ac charging");
            chargingHint|=t.text.contains("connect charging cable")||t.text.contains("charging cable")||t.text.equals("charging")||t.text.contains("charging completed")||t.text.contains("charging paused")||t.text.contains("battery is charging");
        }
        if(page==VwPresetRules.Page.CLIMATE||page==VwPresetRules.Page.SETTINGS||forbidden)return new Result(null,null,false,false,null,0);
        boolean charging=page==VwPresetRules.Page.CHARGING||(page==VwPresetRules.Page.UNKNOWN&&chargingHint&&action(labels));
        List<VwTapGeometry.Box> right=new ArrayList<>();
        for(VwTapGeometry.Box a:air)if(VwTapGeometry.rightTile(a,frame)&&VwTapGeometry.belowAnchor(a,frame,below))right.add(a);
        boolean dashboard=!charging&&(page==VwPresetRules.Page.DASHBOARD||(page==VwPresetRules.Page.UNKNOWN&&!action(labels)&&!right.isEmpty()&&!bats.isEmpty()));
        if(!dashboard&&!charging)return new Result(null,null,false,false,null,0);
        // Charging sheet: ignore the dimmed dashboard, and keep the lower sheet only.
        // On the dashboard: the physical battery tile is left of the climate tile and above navigation rows.
        double top=frame.t+frame.h()*(charging?.53:.10),bottom=frame.b;
        if(dashboard){
            for(VwTapGeometry.Box b:below)if(b.valid()&&frame.contains(b))bottom=Math.min(bottom,b.t);
        }
        ArrayList<Token> scope=new ArrayList<>();
        for(Token t:all){
            if(t.text.isEmpty()||t.text.length()>250||bad(t.text)||!t.box.valid()||!frame.contains(t.box))continue;
            if(t.box.y()<top||t.box.y()>=bottom)continue;
            if(dashboard&&!leftBox(t.box,frame))continue;
            if(dashboard&&!right.isEmpty()){
                boolean near=false;for(VwTapGeometry.Box a:right)if(Math.abs(a.y()-t.box.y())<Math.max(a.h(),t.box.h())*.65+frame.h()*.13)near=true;
                if(!near)continue;
            }
            scope.add(t);
        }
        Set<Double> explicitB=new LinkedHashSet<>(),plainB=new LinkedHashSet<>(),ranges=new LinkedHashSet<>();
        List<Token> batteryLabels=new ArrayList<>();
        for(Token t:scope){
            if(batteryAnchor(t.text))batteryLabels.add(t);
            collect(explicitB,BAT_VALUE,t.text,100);
            collect(explicitB,BAT_REVERSE,t.text,100);
            collect(plainB,P,t.text,100);
            collect(ranges,K,t.text,2000);
        }
        // Split accessibility nodes: e.g. "100" + "km"; "Battery" + "24" + "%".
        for(Token unit:scope){
            boolean percent=unit.text.matches(UNIT_P),km=unit.text.matches(UNIT_K);
            if(!percent&&!km)continue;
            Set<Double> nearest=new LinkedHashSet<>();double best=Double.POSITIVE_INFINITY;
            for(Token number:scope){
                Matcher m=NUM_ONLY.matcher(number.text);
                if(!m.matches()){m=BAT_NUM.matcher(number.text);if(!percent||!m.matches())continue;}
                if(!sameRow(number.box,unit.box,frame))continue;
                double n=Double.parseDouble(m.group(1).replace(',','.'));
                if(n<0||n>(percent?100:2000))continue;
                // Prefer the nearest numeric label, not a second row or a distant card.
                double gap=Math.max(0,Math.max(number.box.l,unit.box.l)-Math.min(number.box.r,unit.box.r));
                double score=gap+Math.abs(number.box.y()-unit.box.y())*2;
                if(score<best-1){nearest.clear();best=score;}
                if(score<=best+1)nearest.add(n);
            }
            if(nearest.size()==1){if(percent)plainB.addAll(nearest);else ranges.addAll(nearest);}
        }
        // A bare percentage is battery only inside the recognized battery card/sheet.
        // Cross-check independently exposed representations; never pick a conflicting value.
        Set<Double> battery=new LinkedHashSet<>(explicitB);
        if(dashboard||charging||!batteryLabels.isEmpty())battery.addAll(plainB);
        VwTapGeometry.Box anchor=null;
        if(dashboard&&!right.isEmpty()){
            ArrayList<VwTapGeometry.Box> candidates=new ArrayList<>();
            for(Token t:batteryLabels)if(leftBox(t.box,frame))candidates.add(t.box);
            candidates.sort(Comparator.comparingLong(VwTapGeometry.Box::area));
            if(!candidates.isEmpty()){
                VwTapGeometry.Box best=candidates.get(0);boolean unique=true;
                for(VwTapGeometry.Box b:candidates)if(!b.overlaps(best)&&!b.contains(best)&&!best.contains(b))unique=false;
                if(unique)anchor=best;
            }
        }
        return new Result(unique(battery),unique(ranges),dashboard,charging,anchor,scope.size());
    }
}
