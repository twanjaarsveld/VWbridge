package nl.twanjaarsveld.vwbridge;
import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import org.json.*;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import java.security.KeyStore;

final class Store {
    static final String VW = "com.volkswagen.weconnect";
    static final String[] COMMANDS = {"climate_start","climate_stop","charging_start","charging_stop","status_read","vehicle_data"};
    static final String[] LABELS = {"Start climate","Stop climate","Start charging","Stop charging","Read status","Refresh vehicle data"};
    final SharedPreferences p;
    Store(Context c){p=c.getSharedPreferences("bridge",Context.MODE_PRIVATE);}
    static boolean validCommand(String s){return Arrays.asList(COMMANDS).contains(s)||"charge_limit".equals(s)||"charge_limit_read".equals(s)||"climate_read".equals(s)||"climate_temperature".equals(s)||"battery_range_read".equals(s)||"charging_read".equals(s)||"location_read".equals(s)||"odometer_read".equals(s);}
    boolean automatic(String cmd){
        return "odometer_read".equals(cmd)||("location_read".equals(cmd)&&VwLocationAuto.supported())||"charging_read".equals(cmd)||"battery_range_read".equals(cmd)||"charge_limit".equals(cmd)||"charge_limit_read".equals(cmd)||"climate_read".equals(cmd)||("climate_temperature".equals(cmd)&&tempSupported())
            ||(("charging_start".equals(cmd)||"charging_stop".equals(cmd))&&bool("vw_charging_preset",true))
            ||(("climate_start".equals(cmd)||"climate_stop".equals(cmd))&&bool("vw_preset",true))
            ||("vehicle_data".equals(cmd)&&!hasActiveMetricRecipe());
    }
    boolean hasActiveMetricRecipe(){
        JSONArray a=recipe("vehicle_data");
        for(int i=0;i<a.length();i++){JSONObject step=a.optJSONObject(i);if(step!=null&&"metric".equals(step.optString("type"))&&VehicleTelemetry.index(step.optString("metric"))>=0)return true;}
        return false;
    }
    boolean available(String cmd){return validCommand(cmd)&&(automatic(cmd)||recipe(cmd).length()>0);}
    static String[] allCommands(){String[] a=Arrays.copyOf(COMMANDS,COMMANDS.length+8);a[COMMANDS.length]="charge_limit_read";a[COMMANDS.length+1]="charge_limit";a[COMMANDS.length+2]="climate_read";a[COMMANDS.length+3]="climate_temperature";a[COMMANDS.length+4]="battery_range_read";a[COMMANDS.length+5]="charging_read";a[COMMANDS.length+6]="location_read";a[COMMANDS.length+7]="odometer_read";return a;}
    boolean observedTempRange(){double min=p.getInt("temp_min_half",0)/2.0,max=p.getInt("temp_max_half",0)/2.0;return max>min&&min>=10&&max<=35;}
    boolean tempSupported(){return observedTempRange()||bool("vw_preset",true);}
    double tempMin(){return observedTempRange()?p.getInt("temp_min_half",0)/2.0:VwTemperatureWheel.DEFAULT_MIN;}
    double tempMax(){return observedTempRange()?p.getInt("temp_max_half",0)/2.0:VwTemperatureWheel.DEFAULT_MAX;}
    void tempRange(float min,float max){p.edit().putInt("temp_min_half",Math.round(min*2)).putInt("temp_max_half",Math.round(max*2)).apply();}
    boolean refreshEnabled(RefreshKind k){return bool(k.enabledPref(),false);}
    int refreshMinutes(RefreshKind k){return ChargingRefreshSchedule.limit(p.getInt(k.minutesPref(),k==RefreshKind.ODOMETER?60:ChargingRefreshSchedule.DEFAULT_MINUTES));}
    boolean refreshLaunch(RefreshKind k){return refreshEnabled(k)&&bool(k.launchPref(),false);}
    void setRefresh(RefreshKind.Change c){
        SharedPreferences.Editor e=p.edit();
        if(c.enabled!=null)e.putBoolean(c.kind.enabledPref(),c.enabled);
        if(c.minutes!=null)e.putInt(c.kind.minutesPref(),c.minutes);
        e.apply();
    }
    static String label(String s){if("odometer_read".equals(s))return "Refresh odometer";if("location_read".equals(s))return "Refresh vehicle location";if("charging_read".equals(s))return "Refresh charging data";if("battery_range_read".equals(s))return "Refresh battery / range";if("climate_read".equals(s))return "Refresh climate";if("climate_temperature".equals(s))return "Climate target temperature";if("charge_limit".equals(s))return "Charging limit";if("charge_limit_read".equals(s))return "Read charging limit";int i=Arrays.asList(COMMANDS).indexOf(s);return i<0?s:LABELS[i];}
    String get(String key,String def){return p.getString(key,def);}
    boolean bool(String key,boolean def){return p.getBoolean(key,def);}
    JSONArray recipe(String id){try{return new JSONArray(get("recipe_"+id,"[]"));}catch(Exception e){return new JSONArray();}}
    void recipe(String id,JSONArray a){p.edit().putString("recipe_"+id,a.toString()).apply();}
    void remove(String id){p.edit().remove("recipe_"+id).apply();}
    JSONObject reading(String metric){try{return new JSONObject(get("telemetry_"+metric,"{}"));}catch(Exception e){return new JSONObject();}}
    void reading(String metric,JSONObject value){p.edit().putString("telemetry_"+metric,value.toString()).apply();}
    void log(String s){String line=new java.text.SimpleDateFormat("HH:mm:ss",Locale.ROOT).format(new Date())+"  "+s; synchronized(Store.class){String old=get("log","");String log=line+"\n"+old;if(log.length()>9000)log=log.substring(0,9000);p.edit().putString("log",log).apply();}}
    private javax.crypto.SecretKey key() throws Exception{
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);
        if(!ks.containsAlias("vwbridge_mqtt")){
            KeyGenerator gen=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
            gen.init(new KeyGenParameterSpec.Builder("vwbridge_mqtt",KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());gen.generateKey();
        }
        return (javax.crypto.SecretKey)ks.getKey("vwbridge_mqtt",null);
    }
    void savePassword(String password) throws Exception{
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,key());
        String iv=Base64.encodeToString(cipher.getIV(),Base64.NO_WRAP);
        String enc=Base64.encodeToString(cipher.doFinal(password.getBytes("UTF-8")),Base64.NO_WRAP);
        p.edit().putString("secret",iv+":"+enc).apply();
    }
    String password() throws Exception{
        String raw=get("secret","");if(raw.isEmpty())return "";
        String[] parts=raw.split(":");Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,Base64.decode(parts[0],Base64.NO_WRAP)));
        return new String(cipher.doFinal(Base64.decode(parts[1],Base64.NO_WRAP)),"UTF-8");
    }
}
