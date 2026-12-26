package nl.twanjaarsveld.vwbridge;

import java.util.*;
import java.util.regex.*;
import org.json.*;

/** Typed, unit-checked numbers from user-selected accessibility text, never guessed. */
final class VehicleTelemetry {
    static final String[] KEYS={"battery_percent","range_km"};
    static final String[] LABELS={"Battery","Range"};
    static final String[] UNITS={"%","km"};
    static int index(String key){return Arrays.asList(KEYS).indexOf(key);}
    static String label(String key){int i=index(key);return i<0?key:LABELS[i];}
    static String unit(String key){int i=index(key);return i<0?"":UNITS[i];}
    // Groups of three digits may use spaces, dots or commas. A final 1-2 digit fraction is decimal.
    static final Pattern NUM=Pattern.compile("(?<![\\p{L}\\d.,])([0-9]+(?:[., \\u00a0\\u202f][0-9]+)*)(?![\\d.,])");
    static final Pattern MEASURE=Pattern.compile("(?<![\\p{L}\\d.,+-])([0-9]+(?:[., \\u00a0\\u202f][0-9]+)*)\\s*(%|km)(?![\\p{L}/])",Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE);
    static Double parse(String key,String text){
        int i=index(key);if(i<0||text==null||text.length()>200)return null;
        Matcher m=MEASURE.matcher(text.replace('\u00a0',' ').replace('\u202f',' '));
        if(!m.find()||!UNITS[i].equalsIgnoreCase(m.group(2)))return null;
        String raw=m.group(1).trim();if(m.find())return null;
        Matcher nums=NUM.matcher(text);int count=0;while(nums.find())count++;if(count!=1)return null;
        try{
            String normalized;
            if(raw.matches("[0-9]{1,3}([., ][0-9]{3})+([.,][0-9]{1,2})?")){
                if(raw.matches(".*[.,][0-9]{1,2}$")){int cut=Math.max(raw.lastIndexOf('.'),raw.lastIndexOf(','));normalized=raw.substring(0,cut).replaceAll("[., ]","")+"."+raw.substring(cut+1);}
                else normalized=raw.replaceAll("[., ]","");
            }else if(raw.matches("[0-9]+([.,][0-9]{1,2})?"))normalized=raw.replace(',','.');
            else return null;
            double v=Double.parseDouble(normalized);if(v<0||v>(i==0?100:2000))return null;
            return v;
        }catch(Exception e){return null;}
    }
    static String shape(String text){return NUM.matcher(text.toLowerCase(Locale.ROOT)).replaceAll("#").replaceAll("[\\s\\u00a0\\u202f]+"," ").trim();}
    static String format(double v){return java.math.BigDecimal.valueOf(v).stripTrailingZeros().toPlainString();}
    // Round visible telemetry; preserve original readings in metadata and exact climate targets.
    static String displayWhole(double v){return Double.isFinite(v)?java.math.BigDecimal.valueOf(v).setScale(0,java.math.RoundingMode.HALF_UP).toPlainString():"Not shown";}
    // Numeric MQTT state topics use whole values except climate temperature. The /meta topic
    // retains the original numeric reading and timestamp; unknown stays unknown, not zero.
    static String mqttState(String metric,Object value){
        if(value==null||value==JSONObject.NULL)return "None";
        if(!(value instanceof Number))return String.valueOf(value);
        double v=((Number)value).doubleValue();
        if(!Double.isFinite(v))return "None";
        if(index(metric)>=0||Arrays.asList(VwChargingReading.KEYS).contains(metric)||"charge_limit_percent".equals(metric)||VwOdometer.KEY.equals(metric))return displayWhole(v);
        return format(v);
    }
    static JSONObject reading(double value,long when)throws JSONException{return new JSONObject().put("value",value).put("read_at",java.time.Instant.ofEpochMilli(when).toString()).put("timestamp",when);}
    static String stepName(JSONObject step){
        String type=step.optString("type");
        if("metric".equals(type))return "Read "+label(step.optString("metric"));
        if("wait".equals(type))return "Wait "+step.optInt("seconds")+" s";
        if("scroll".equals(type))return step.optBoolean("forward",true)?"Scroll down":"Scroll up";
        if("back".equals(type))return "Android back";
        if("read".equals(type))return "Read selected value";
        return step.optString("label","Control");
    }
}
