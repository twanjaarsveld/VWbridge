package nl.twanjaarsveld.vwbridge;
public final class TelemetrySmoke {
    static void eq(String metric,String input,Double expected){
        Double actual=VehicleTelemetry.parse(metric,input);
        if(!java.util.Objects.equals(actual,expected))throw new AssertionError(metric+" "+input+": expected "+expected+" got "+actual);
        System.out.println("PASS: "+metric+" / "+input+" -> "+actual);
    }
    public static void main(String[] args)throws Exception{
        eq("battery_percent","Accu 75 %",75.0);
        eq("battery_percent","100%",100.0);
        eq("battery_percent","Battery 80\u00a0%",80.0);
        eq("battery_percent","109%",null);
        eq("range_km","Actieradius 289 km",289.0);
        eq("range_km","123,4 km",123.4);
        eq("range_km","45 km/h",null);
        eq("range_km","52.340 km",null);
        eq("odometer_km","Kilometerstand 52.340 km",null);
        eq("odometer_km","52,340 km",null);
        eq("odometer_km","52\u202f340 km",null);
        eq("odometer_km","52 340,5 km",null);
        eq("odometer_km","52 km / 23 km",null);
        eq("odometer_km","12 kWh",null);
        eq("battery_percent","Battery 50% / 80%",null);
        eq("battery_percent","-1%",null);
        if(!VehicleTelemetry.shape("Kilometerstand 52.340 km").equals(VehicleTelemetry.shape("Kilometerstand 62.450 km")))throw new AssertionError("Dynamic matching shape");
        if(!VehicleTelemetry.reading(52340,0).getString("read_at").equals("1970-01-01T00:00:00Z"))throw new AssertionError("timestamp");
        System.out.println("PASS: dynamic value shape and original read timestamp");
        if(!"10".equals(VehicleTelemetry.displayWhole(10.0))||!"10".equals(VehicleTelemetry.displayWhole(10.25))||!"11".equals(VehicleTelemetry.displayWhole(10.75)))throw new AssertionError("whole-number display rounding");
        if(!"10.25".equals(VehicleTelemetry.format(10.25))||VehicleTelemetry.reading(10.25,0).getDouble("value")!=10.25)throw new AssertionError("raw stored precision");
        if(!"19.5".equals(VehicleTelemetry.format(19.5)))throw new AssertionError("half-degree climate target");
        for(String key:new String[]{"battery_percent","range_km","charging_power_kw","charging_speed_kmh","charging_remaining_min","charge_limit_percent"}){
            if(!"10".equals(VehicleTelemetry.mqttState(key,10.00))||!"10".equals(VehicleTelemetry.mqttState(key,10.25))||!"11".equals(VehicleTelemetry.mqttState(key,10.75)))throw new AssertionError("whole MQTT state for "+key);
        }
        if(!"19.5".equals(VehicleTelemetry.mqttState("climate_target_c",19.5)))throw new AssertionError("climate half degree state");
        if(!"None".equals(VehicleTelemetry.mqttState("charging_power_kw",org.json.JSONObject.NULL))||!"None".equals(VehicleTelemetry.mqttState("charging_power_kw",null))||!"None".equals(VehicleTelemetry.mqttState("charging_power_kw",Double.NaN)))throw new AssertionError("unknown charging remains unknown");
        if(!"ON".equals(VehicleTelemetry.mqttState("charging_active","ON"))||!"immediate charging".equals(VehicleTelemetry.mqttState("charging_mode","immediate charging")))throw new AssertionError("text states unchanged");
        System.out.println("PASS: whole display and whole MQTT state; exact metadata, unknown and half-degree climate preserved");
    }
}
