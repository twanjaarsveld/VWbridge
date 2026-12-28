package nl.twanjaarsveld.vwbridge;

import org.json.*;
import java.util.*;

/** Home Assistant single-component discovery, compatible with older and current HA versions. */
final class HomeAssistantDiscovery {
    final String id, root, base, nonce;
    HomeAssistantDiscovery(String id,String root,String base,String nonce){
        this.id=id;this.root=root;this.base=base;this.nonce=nonce;
    }
    static boolean validRoot(String root){return root!=null&&root.length()<=100&&root.matches("[A-Za-z0-9_-]+(/[A-Za-z0-9_-]+)*");}
    String pressTopic(){return base+"/ha/"+id+"/press";}
    String readyTopic(){return base+"/ha/"+id+"/ready";}
    String busyTopic(){return base+"/ha/"+id+"/busy";}
    String resultTopic(){return base+"/ha/"+id+"/last_result";}
    String settingTopic(String key){return base+"/ha/"+id+"/settings/"+key;}
    String availability(){return base+"/availability";}
    String configTopic(String type,String object){return root+"/"+type+"/"+id+"/"+object+"/config";}
    JSONObject common(String object,String name)throws JSONException{
        JSONObject device=new JSONObject();device.put("identifiers",new JSONArray().put(id));
        device.put("name","VW Bridge");device.put("manufacturer","Twan Jaarsveld");device.put("model","VW Bridge");device.put("sw_version","0.6.30");
        JSONObject cfg=new JSONObject();cfg.put("unique_id",id+"_"+object);cfg.put("name",name);cfg.put("device",device);return cfg;
    }
    // HA entity availability represents the MQTT transport, NOT execution readiness.
    // Readiness and activity have their own diagnostic state topics.
    JSONArray transportAvailability()throws JSONException{
        return new JSONArray().put(new JSONObject().put("topic",availability()).put("payload_available","online").put("payload_not_available","offline"));
    }
    Map<String,String> messages(Map<String,String> commands,Set<String> taught,boolean enabled,boolean controls)throws JSONException{
        return messages(commands,taught,enabled,controls,0,0);
    }
    Map<String,String> messages(Map<String,String> commands,Set<String> taught,boolean enabled,boolean controls,double tempMin,double tempMax)throws JSONException{
        Map<String,String> out=new LinkedHashMap<>();
        JSONObject connection=common("connection","Connection");connection.put("state_topic",availability());
        connection.put("payload_on","online");connection.put("payload_off","offline");connection.put("device_class","connectivity");connection.put("entity_category","diagnostic");
        out.put(configTopic("binary_sensor","connection"),enabled?connection.toString():"");
        JSONObject busy=common("busy","Bridge busy");busy.put("state_topic",busyTopic());busy.put("payload_on","ON");busy.put("payload_off","OFF");busy.put("availability_topic",availability());busy.put("entity_category","diagnostic");
        out.put(configTopic("binary_sensor","busy"),enabled?busy.toString():"");
        JSONObject readiness=common("ready","Ready for commands");readiness.put("state_topic",readyTopic());readiness.put("payload_on","online");readiness.put("payload_off","offline");readiness.put("availability_topic",availability());readiness.put("entity_category","diagnostic");
        out.put(configTopic("binary_sensor","ready"),enabled?readiness.toString():"");
        JSONObject result=common("last_result","Last command result");result.put("state_topic",resultTopic());result.put("availability_topic",availability());result.put("entity_category","diagnostic");
        out.put(configTopic("sensor","last_result"),enabled?result.toString():"");
        for(int i=0;i<VehicleTelemetry.KEYS.length;i++){
            String key=VehicleTelemetry.KEYS[i];JSONObject sensor=common(key,VehicleTelemetry.LABELS[i]);
            sensor.put("state_topic",base+"/telemetry/"+key);
            sensor.put("json_attributes_topic",base+"/telemetry/"+key+"/meta");
            sensor.put("unit_of_measurement",VehicleTelemetry.UNITS[i]);
            sensor.put("device_class",i==0?"battery":"distance");
            sensor.put("state_class","measurement");
            sensor.put("suggested_display_precision",0);
            out.put(configTopic("sensor",key),enabled?sensor.toString():"");
        }
        JSONObject phoneVoltage=common(PhoneBatteryVoltage.KEY,"Bridge phone battery voltage");
        phoneVoltage.put("state_topic",base+"/telemetry/"+PhoneBatteryVoltage.KEY);
        phoneVoltage.put("json_attributes_topic",base+"/telemetry/"+PhoneBatteryVoltage.KEY+"/meta");
        phoneVoltage.put("unit_of_measurement","V");phoneVoltage.put("device_class","voltage");phoneVoltage.put("state_class","measurement");
        phoneVoltage.put("suggested_display_precision",3);phoneVoltage.put("entity_category","diagnostic");
        phoneVoltage.put("availability_topic",availability());phoneVoltage.put("expire_after",120);
        out.put(configTopic("sensor",PhoneBatteryVoltage.KEY),enabled?phoneVoltage.toString():"");
        JSONObject odo=common(VwOdometer.KEY,"Odometer");
        odo.put("state_topic",base+"/telemetry/"+VwOdometer.KEY);
        odo.put("json_attributes_topic",base+"/telemetry/"+VwOdometer.KEY+"/meta");
        odo.put("unit_of_measurement","km");odo.put("device_class","distance");
        odo.put("state_class","total_increasing");odo.put("suggested_display_precision",0);
        out.put(configTopic("sensor",VwOdometer.KEY),enabled?odo.toString():"");
        for(RefreshKind k:RefreshKind.values()){
            JSONObject sw=common(k.enabledKey(),k.label+" automatic refresh");
            sw.put("command_topic",pressTopic());sw.put("state_topic",settingTopic(k.enabledKey()));
            sw.put("payload_on",nonce+":"+k.enabledKey()+":ON");sw.put("payload_off",nonce+":"+k.enabledKey()+":OFF");
            sw.put("state_on","ON");sw.put("state_off","OFF");
            sw.put("optimistic",false);sw.put("retain",false);sw.put("qos",0);
            sw.put("entity_category","config");sw.put("availability_topic",availability());
            out.put(configTopic("switch",k.enabledKey()),enabled&&controls?sw.toString():"");
            JSONObject number=common(k.minutesKey(),k.label+" refresh interval");
            number.put("command_topic",pressTopic());number.put("state_topic",settingTopic(k.minutesKey()));
            number.put("command_template",nonce+":"+k.minutesKey()+":{{ value }}");
            number.put("unit_of_measurement","min");number.put("min",1);number.put("max",60);number.put("step",1);number.put("mode","slider");
            number.put("optimistic",false);number.put("retain",false);number.put("qos",0);
            number.put("entity_category","config");number.put("availability_topic",availability());
            out.put(configTopic("number",k.minutesKey()),enabled&&controls?number.toString():"");
        }
        for(int i=0;i<VwChargingReading.KEYS.length;i++){
            String key=VwChargingReading.KEYS[i];JSONObject sensor=common(key,VwChargingReading.LABELS[i]);
            sensor.put("state_topic",base+"/telemetry/"+key);
            sensor.put("json_attributes_topic",base+"/telemetry/"+key+"/meta");
            sensor.put("unit_of_measurement",VwChargingReading.UNITS[i]);sensor.put("device_class",VwChargingReading.CLASSES[i]);
            sensor.put("state_class","measurement");
            sensor.put("suggested_display_precision",0);
            out.put(configTopic("sensor",key),enabled?sensor.toString():"");
        }
        for(String key:new String[]{"charging_status","charging_mode"}){
            JSONObject sensor=common(key,key.equals("charging_status")?"Charging status":"Charging mode");
            sensor.put("state_topic",base+"/telemetry/"+key);sensor.put("json_attributes_topic",base+"/telemetry/"+key+"/meta");
            out.put(configTopic("sensor",key),enabled?sensor.toString():"");
        }
        JSONObject charging=common("charging_active","Charging");
        charging.put("state_topic",base+"/telemetry/charging_active");charging.put("device_class","battery_charging");
        charging.put("payload_on","ON");charging.put("payload_off","OFF");charging.put("json_attributes_topic",base+"/telemetry/charging_active/meta");
        out.put(configTopic("binary_sensor","charging_active"),enabled?charging.toString():"");
        JSONObject chargeLast=common("charging_last_update","Charging data last read");
        chargeLast.put("state_topic",base+"/telemetry/charging_last_update");chargeLast.put("device_class","timestamp");chargeLast.put("entity_category","diagnostic");
        out.put(configTopic("sensor","charging_last_update"),enabled?chargeLast.toString():"");
        // A GPS tracker gets its position exclusively from the retained coordinate attributes.
        // No state_topic: Home Assistant determines zones from actual GPS, not an invented home state.
        JSONObject tracker=common(LocationShare.KEY,"Vehicle location");
        tracker.put("source_type","gps");tracker.put("json_attributes_topic",base+"/telemetry/"+LocationShare.KEY);
        out.put(configTopic("device_tracker",LocationShare.KEY),enabled?tracker.toString():"");
        JSONObject locationLast=common("location_last_update","Vehicle location last read");
        locationLast.put("state_topic",base+"/telemetry/"+LocationShare.KEY);locationLast.put("value_template","{{ value_json.read_at }}");
        locationLast.put("device_class","timestamp");locationLast.put("entity_category","diagnostic");
        out.put(configTopic("sensor","location_last_update"),enabled?locationLast.toString():"");
        JSONObject last=common("telemetry_last_update","Vehicle data last read");
        last.put("state_topic",base+"/telemetry/last_update");last.put("device_class","timestamp");
        last.put("entity_category","diagnostic");
        out.put(configTopic("sensor","telemetry_last_update"),enabled?last.toString():"");
        boolean climateEnabled=enabled&&controls&&taught.contains("climate_start")&&taught.contains("climate_stop");
        JSONObject climate=common("climate","Air Conditioning");
        climate.put("modes",new JSONArray().put("off").put("heat_cool"));
        climate.put("mode_command_topic",pressTopic());climate.put("mode_command_template",nonce+":climate_mode:{{ value }}");
        climate.put("mode_state_topic",base+"/telemetry/climate");
        climate.put("power_command_topic",pressTopic());climate.put("power_command_template",nonce+":climate_power:{{ value }}");
        climate.put("payload_on","ON");climate.put("payload_off","OFF");climate.put("optimistic",false);climate.put("qos",0);climate.put("retain",false);
        climate.put("availability",transportAvailability());climate.put("availability_mode","all");
        if(taught.contains("climate_temperature")&&tempMax>tempMin){
            climate.put("temperature_state_topic",base+"/telemetry/climate_target_c");
            climate.put("temperature_command_topic",pressTopic());climate.put("temperature_command_template",nonce+":climate_temperature:{{ value }}");
            climate.put("temperature_unit","C");climate.put("min_temp",tempMin);climate.put("max_temp",tempMax);climate.put("temp_step",0.5);climate.put("precision",0.5);
        }
        out.put(configTopic("climate","climate"),climateEnabled?climate.toString():"");
        JSONObject limit=common("charge_limit","Charging limit");
        limit.put("command_topic",pressTopic());limit.put("command_template",nonce+":charge_limit:{{ value }}");
        limit.put("state_topic",base+"/telemetry/charge_limit_percent");limit.put("json_attributes_topic",base+"/telemetry/charge_limit_percent/meta");
        limit.put("min",50);limit.put("max",100);limit.put("step",10);limit.put("mode","slider");limit.put("unit_of_measurement","%");
        limit.put("optimistic",false);limit.put("qos",0);limit.put("retain",false);limit.put("availability",transportAvailability());limit.put("availability_mode","all");
        out.put(configTopic("number","charge_limit"),enabled&&controls&&taught.contains("charge_limit")?limit.toString():"");
        for(Map.Entry<String,String> cmd:commands.entrySet()){
            String key=cmd.getKey();if("charge_limit".equals(key)||"climate_temperature".equals(key))continue;
            JSONObject button=common(key,cmd.getValue());
            button.put("command_topic",pressTopic());button.put("payload_press",nonce+":"+key);
            button.put("qos",0);button.put("retain",false);
            button.put("availability",transportAvailability());button.put("availability_mode","all");
            out.put(configTopic("button",key),enabled&&controls&&taught.contains(key)&&!(climateEnabled&&("climate_start".equals(key)||"climate_stop".equals(key)))?button.toString():"");
        }
        return out;
    }
    String command(String payload,boolean retained,boolean duplicate,Set<String> trained){
        if(retained||duplicate||payload==null||!payload.startsWith(nonce+":"))return null;
        String cmd=payload.substring(nonce.length()+1);
        if("climate_mode:off".equals(cmd)||"climate_power:OFF".equals(cmd))cmd="climate_stop";
        else if("climate_mode:auto".equals(cmd)||"climate_mode:heat_cool".equals(cmd)||"climate_power:ON".equals(cmd))cmd="climate_start";
        else if(cmd.startsWith("charge_limit:"))return trained.contains("charge_limit")&&VwPresetRules.limit(cmd.substring("charge_limit:".length()))>0?"charge_limit":null;
        else if(cmd.startsWith("climate_temperature:"))return trained.contains("climate_temperature")&&VwPresetRules.temp(cmd.substring("climate_temperature:".length()))!=null?"climate_temperature":null;
        return trained.contains(cmd)&&!cmd.equals("charge_limit")&&!cmd.equals("climate_temperature")?cmd:null;
    }
}
