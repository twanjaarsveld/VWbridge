package nl.twanjaarsveld.vwbridge;

import java.util.*;
import java.util.regex.*;

/** Screen and value rules based on the English and Dutch Volkswagen UI. No screen coordinates. */
final class VwPresetRules {
    enum Page { DASHBOARD, CLIMATE, CHARGING, SETTINGS, UNKNOWN }
    static String norm(String text){
        return VwLabels.canonical(text);
    }
    static boolean has(Collection<String> labels,String phrase){
        String p=norm(phrase);for(String label:labels)if(norm(label).contains(p))return true;return false;
    }
    static boolean exact(Collection<String> labels,String... options){
        for(String l:labels)for(String o:options)if(norm(l).equals(norm(o)))return true;return false;
    }
    static boolean air(String s){return norm(s).matches("(?:air conditioning|air conditioning[, :·]+(?:on|off)|(?:on|off)[, :·]+air conditioning)");}
    // Compose can merge the tile title, status and accessibility hints into one label.
    // The screen and node geometry are checked separately before using it.
    static boolean airTile(String s){
        String t=norm(s);
        if(t.isEmpty()||t.length()>180||!t.matches(".*\\b(?:air[ -]conditioning|climate control)\\b.*"))return false;
        return !t.matches(".*\\b(?:start|stop|settings|battery|charging|departure times|digital extras|users|unlock|lock|password|login|sign in)\\b.*");
    }
    static boolean batteryAnchor(String s){
        String t=norm(s);return t.length()<=180&&!t.contains("air conditioning")&&!t.contains("charging up to")&&t.matches(".*\\bbattery\\b.*");
    }
    static boolean climateDashboardLike(Collection<String> labels){
        boolean air=false,battery=false,below=false;
        for(String s:labels){
            if(climateAction(s,true)||climateAction(s,false)||limitHeading(s)||norm(s).contains("connect charging cable"))return false;
            air|=airTile(s);battery|=batteryAnchor(s);below|=dashboardBelow(s);
        }
        return air&&battery&&below;
    }
    static boolean dashboardBelow(String s){
        return dashboardNav(s,"settings")||dashboardNav(s,"departure times")||dashboardNav(s,"digital extras")||dashboardNav(s,"users");
    }
    // Compose adds an accessibility action hint to the visible navigation label.
    static boolean dashboardNav(String s,String title){
        String t=norm(s);
        return t.equals(title)||t.matches(Pattern.quote(title)+"[.,: ]+open details[.]?");
    }
    static boolean nav(Collection<String> labels,String title){for(String s:labels)if(dashboardNav(s,title))return true;return false;}
    static boolean climateAction(String s,boolean start){
        String t=norm(s),action=start?"start":"stop";
        return t.matches(action+"(?: air[ -]conditioning| climate(?: control)?)?(?:[.,: ]+button)?[.]?");
    }
    static boolean chargeSave(String s){
        return norm(s).matches("(?:save|save changes)(?:[.,: ]+button)?[.]?");
    }
    static boolean pendingChargeSave(Collection<String> labels){
        for(String s:labels)if(chargeSave(s))return true;
        return false;
    }
    static boolean limitHeading(String s){
        return norm(s).matches("(?:charging up to|charge limit)(?:\\s*\\(\\s*50\\s*[-–—]\\s*100\\s*%\\s*\\))?(?:\\s*[:·]?\\s*(?:50|60|70|80|90|100)\\s*%)?");
    }
    static Page page(Collection<String> labels){
        boolean heading=false;for(String s:labels)if(limitHeading(s))heading=true;
        boolean action=false;for(String s:labels)if(climateAction(s,true)||climateAction(s,false))action=true;
        boolean climate=has(labels,"air conditioning")&&has(labels,"window heating")&&action;
        boolean cable=has(labels,"connect charging cable");
        // Mixed active dialogs are ambiguous, not an invitation to click Start.
        if(cable)return Page.CHARGING;
        if(climate&&heading)return Page.UNKNOWN;
        if(climate)return Page.CLIMATE;
        if(heading&&(has(labels,"vehicle name")||has(labels,"reduced ac charging current")||has(labels,"optimised battery use")))return Page.SETTINGS;
        if(nav(labels,"departure times")&&nav(labels,"digital extras")&&(has(labels,"air conditioning")||has(labels,"climate control"))&&nav(labels,"settings")
                &&!action&&!exact(labels,"start","stop","start charging","stop charging"))return Page.DASHBOARD;
        if(VwChargingReading.likelyPage(labels))return Page.CHARGING;
        return Page.UNKNOWN;
    }
    static int limit(String raw){
        if(raw==null||!raw.matches("(?:50|60|70|80|90|100)(?:\\.0+)?"))return -1;
        return (int)Double.parseDouble(raw);
    }
    static Double temp(String raw){
        if(raw==null||!raw.matches("(?:1[0-9]|2[0-9]|3[0-5])(?:\\.(?:0+|5(?:0+)?))?"))return null;
        double v=Double.parseDouble(raw);return v<=35?v:null;
    }
    static boolean tempRange(float min,float max,float current){
        return Float.isFinite(min)&&Float.isFinite(max)&&Float.isFinite(current)&&min>=10&&max<=35&&max-min>=5&&current>=min&&current<=max
            &&Math.abs(min*2-Math.round(min*2))<.01&&Math.abs(max*2-Math.round(max*2))<.01&&Math.abs(current*2-Math.round(current*2))<.01;
    }
    static final Pattern LIMIT_VALUE=Pattern.compile("^(?:(?:charging up to|charge limit|target charge level)[: ]+)?(50|60|70|80|90|100)\\s*%$");
    static Integer currentLimit(Collection<String> labels){
        Set<Integer> values=new HashSet<>();
        for(String s:labels){Matcher m=LIMIT_VALUE.matcher(norm(s));if(m.matches())values.add(Integer.parseInt(m.group(1)));}
        return values.size()==1?values.iterator().next():null;
    }
    static Float progress(float min,float max,float current,Integer visible,int desired){
        if(limit(String.valueOf(desired))<0||!Float.isFinite(min)||!Float.isFinite(max)||!Float.isFinite(current)||max<=min||current<min||current>max)return null;
        if(Math.abs(min-50f)<0.001f&&Math.abs(max-100f)<0.001f){
            if(visible!=null&&Math.abs(current-visible)>0.51f)return null;
            return (float)desired;
        }
        // Only a familiar normalized scale with visible percentage corroboration.
        if(visible==null||Math.abs(min)>0.001f||!(max==1f||max==5f||max==50f||max==100f))return null;
        float actual=50f+50f*(current-min)/(max-min);
        if(Math.abs(actual-visible)>0.51f)return null;
        return min+(max-min)*(desired-50f)/50f;
    }
    static Double battery(Collection<String> labels){
        Set<Double> values=new HashSet<>();
        Pattern p=Pattern.compile("\\bbattery\\s*[: ]?\\s*(100|[0-9]{1,2})\\s*%");
        for(String l:labels){Matcher m=p.matcher(norm(l));while(m.find())values.add(Double.parseDouble(m.group(1)));}
        return values.size()==1?values.iterator().next():null;
    }
    static Double range(Collection<String> labels){
        Set<Double> values=new HashSet<>();
        Pattern p=Pattern.compile("(?<![\\d.])(?:[0-9]{1,4})\\s*km(?![a-z/])");
        for(String l:labels){String s=norm(l);if(s.contains("odometer")||s.contains("mileage")||s.contains("kilometerstand"))continue;
            Matcher m=p.matcher(s);while(m.find()){Double n=VehicleTelemetry.parse("range_km",m.group());if(n!=null)values.add(n);}
        }
        return values.size()==1?values.iterator().next():null;
    }
}
