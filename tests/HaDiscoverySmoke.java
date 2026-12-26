package nl.twanjaarsveld.vwbridge;

import org.json.*;
import java.util.*;

public final class HaDiscoverySmoke {
    static void require(boolean value,String what){if(!value)throw new AssertionError(what);System.out.println("PASS: "+what);}
    static boolean available(JSONObject config,Map<String,String> states){
        JSONArray a=config.getJSONArray("availability");
        for(int i=0;i<a.length();i++){JSONObject source=a.getJSONObject(i);if(!source.getString("payload_available").equals(states.get(source.getString("topic"))))return false;}
        return true;
    }
    public static void main(String[] args)throws Exception{
        HomeAssistantDiscovery h=new HomeAssistantDiscovery("vwbridge_test","homeassistant","vwbridge/id4","session123");
        Map<String,String> commands=new LinkedHashMap<>();
        commands.put("climate_start","Start climate");commands.put("climate_stop","Stop climate");commands.put("charging_start","Start charging");commands.put("charging_stop","Stop charging");commands.put("status_read","Read status");commands.put("vehicle_data","Refresh vehicle data");commands.put("odometer_read","Refresh odometer");
        Set<String> trained=new HashSet<>(Arrays.asList("climate_start","charging_stop","vehicle_data","odometer_read"));
        Map<String,String> data=h.messages(commands,trained,true,true);
        require(data.size()==35,"existing discovery topics, GPS tracker, location schedule controls and phone voltage");
        for(int i=0;i<VwChargingReading.KEYS.length;i++){
            JSONObject sensor=new JSONObject(data.get("homeassistant/sensor/vwbridge_test/"+VwChargingReading.KEYS[i]+"/config"));
            require(sensor.getString("unit_of_measurement").equals(VwChargingReading.UNITS[i])&&sensor.getString("device_class").equals(VwChargingReading.CLASSES[i]),"typed charging metric "+VwChargingReading.KEYS[i]);
            require(sensor.getInt("suggested_display_precision")==0,"whole display: "+VwChargingReading.KEYS[i]);
        }
        JSONObject odo=new JSONObject(data.get(h.configTopic("sensor","odometer_km")));
        require("total_increasing".equals(odo.getString("state_class"))&&"km".equals(odo.getString("unit_of_measurement")),"odometer is a cumulative kilometre sensor");
        for(RefreshKind k:RefreshKind.values()){
            JSONObject sw=new JSONObject(data.get(h.configTopic("switch",k.enabledKey())));
            JSONObject number=new JSONObject(data.get(h.configTopic("number",k.minutesKey())));
            require(sw.getString("state_on").equals("ON")&&sw.getString("state_off").equals("OFF")&&!sw.getBoolean("optimistic"),"confirmed switch state "+k);
            require(sw.getString("state_topic").equals(h.settingTopic(k.enabledKey()))&&sw.getString("command_topic").equals(h.pressTopic()),"switch state and command topics "+k);
            require(RefreshKind.parse(h.nonce,sw.getString("payload_on"),false,false).enabled&& !RefreshKind.parse(h.nonce,sw.getString("payload_off"),false,false).enabled,"switch payload routes correctly "+k);
            require(number.getInt("min")==1&&number.getInt("max")==60&&number.getInt("step")==1&&number.getString("mode").equals("slider")&&number.getString("unit_of_measurement").equals("min"),"interval slider "+k);
            require(number.getString("command_template").equals(h.nonce+":"+k.minutesKey()+":{{ value }}")&&number.getString("state_topic").equals(h.settingTopic(k.minutesKey()))&&!number.getBoolean("optimistic"),"independent confirmed interval "+k);
            require(number.getString("entity_category").equals("config")&&sw.getString("availability_topic").equals(h.availability()),"configuration control available on transport "+k);
            require(sw.getJSONObject("device").getString("model").equals("VW Bridge")&&sw.getJSONObject("device").getString("manufacturer").equals("Twan Jaarsveld")&&sw.getJSONObject("device").getString("name").equals("VW Bridge"),"device model, name and manufacturer "+k);
        }
        require(data.get(h.configTopic("number",RefreshKind.BATTERY.minutesKey())).contains("battery_refresh_interval")&&h.messages(commands,trained,true,false).get(h.configTopic("switch",RefreshKind.CLIMATE.enabledKey())).isEmpty(),"controls removed if subscribe denied");
        JSONObject tracker=new JSONObject(data.get(h.configTopic("device_tracker",LocationShare.KEY)));
        require(tracker.getString("source_type").equals("gps")&&tracker.getString("json_attributes_topic").equals(h.base+"/telemetry/"+LocationShare.KEY)&&!tracker.has("state_topic"),"GPS tracker uses coordinates, no state override");
        JSONObject locationLast=new JSONObject(data.get(h.configTopic("sensor","location_last_update")));
        require(locationLast.getString("device_class").equals("timestamp")&&locationLast.getString("state_topic").equals(tracker.getString("json_attributes_topic")),"Location last shared from same retained GPS payload");
        JSONObject chargingState=new JSONObject(data.get("homeassistant/binary_sensor/vwbridge_test/charging_active/config"));
        require(chargingState.getString("device_class").equals("battery_charging")&&chargingState.getString("payload_off").equals("OFF"),"charging active status sensor");
        JSONObject conn=new JSONObject(data.get("homeassistant/binary_sensor/vwbridge_test/connection/config"));
        JSONObject result=new JSONObject(data.get("homeassistant/sensor/vwbridge_test/last_result/config"));
        require(conn.getString("state_topic").equals("vwbridge/id4/availability"),"connection binary sensor uses bridge availability");
        require(conn.getJSONObject("device").getJSONArray("identifiers").getString(0).equals("vwbridge_test"),"stable device identifier");
        require(result.getJSONObject("device").getJSONArray("identifiers").getString(0).equals("vwbridge_test"),"diagnostic sensor belongs to same device");
        JSONObject button=new JSONObject(data.get("homeassistant/button/vwbridge_test/climate_start/config"));
        require(button.getString("command_topic").equals(h.pressTopic())&&button.getString("payload_press").equals("session123:climate_start"),"recorded action exposed as HA MQTT button");
        require(button.getInt("qos")==0&&!button.getBoolean("retain")&&button.getString("availability_mode").equals("all")&&button.getJSONArray("availability").length()==1,"non-retained controls expose actual MQTT availability only");
        require(data.get("homeassistant/button/vwbridge_test/climate_stop/config").isEmpty(),"unrecorded action has no button");
        require(!data.get("homeassistant/binary_sensor/vwbridge_test/connection/config").isEmpty(),"device remains discoverable without a taught action");
        for(String key:VehicleTelemetry.KEYS){
            JSONObject sensor=new JSONObject(data.get("homeassistant/sensor/vwbridge_test/"+key+"/config"));
            require(sensor.getString("state_topic").equals("vwbridge/id4/telemetry/"+key),"typed sensor topic: "+key);
            require(sensor.getString("unit_of_measurement").equals(VehicleTelemetry.unit(key)),"correct unit: "+key);
            require(sensor.getInt("suggested_display_precision")==0,"whole display: "+key);
            require(sensor.getJSONObject("device").getJSONArray("identifiers").getString(0).equals("vwbridge_test"),"same device: "+key);
        }
        require(new JSONObject(data.get("homeassistant/sensor/vwbridge_test/telemetry_last_update/config")).getString("device_class").equals("timestamp"),"last read time sensor");
        require(!data.get("homeassistant/button/vwbridge_test/vehicle_data/config").isEmpty(),"vehicle data refresh button");
        require(h.command("session123:climate_start",false,false,trained).equals("climate_start"),"current trained button accepted");
        require(h.command("oldsession:climate_start",false,false,trained)==null,"old connection's button token rejected");
        require(h.command("session123:climate_start",true,false,trained)==null,"retained commands rejected");
        require(h.command("session123:climate_start",false,true,trained)==null,"duplicate commands rejected");
        require(h.command("session123:climate_stop",false,false,trained)==null,"untrained command rejected");
        require(h.messages(commands,trained,false,false).values().stream().allMatch(String::isEmpty),"disabling discovery clears only this installation's configs");
        Set<String> ready=new HashSet<>(trained);ready.addAll(Arrays.asList("climate_stop","charge_limit","climate_temperature","climate_read","charge_limit_read"));
        commands.put("charging_read","Refresh charging data");ready.addAll(Arrays.asList("charging_start","charging_read"));
        commands.put("charge_limit","Charging limit");commands.put("climate_temperature","Temperature");commands.put("climate_read","Refresh climate");commands.put("charge_limit_read","Read charging limit");
        commands.put("location_read","Refresh vehicle location");ready.add("location_read");
        Map<String,String> actual=h.messages(commands,ready,true,true,16,30);
        require(!actual.get(h.configTopic("button","location_read")).isEmpty()&&h.command("session123:location_read",false,false,ready).equals("location_read"),"Home Assistant location refresh button");
        require(h.command("session123:location_read",true,false,ready)==null,"no retained location refresh command");
        JSONObject c=new JSONObject(actual.get("homeassistant/climate/vwbridge_test/climate/config"));
        require(!actual.get("homeassistant/button/vwbridge_test/charging_start/config").isEmpty()&&!actual.get("homeassistant/button/vwbridge_test/charging_stop/config").isEmpty()&&!actual.get("homeassistant/button/vwbridge_test/charging_read/config").isEmpty(),"charging Start/Stop and refresh entities");
        require(h.command("session123:charging_read",false,false,ready).equals("charging_read"),"read-only charging command accepted");
        require(c.getString("mode_state_topic").equals("vwbridge/id4/telemetry/climate")&&c.getString("mode_command_template").equals("session123:climate_mode:{{ value }}"),"native MQTT climate entity with real state");
        require(c.getJSONArray("modes").toString().equals("[\"off\",\"heat_cool\"]")&&!c.getBoolean("optimistic"),"on/off preconditioning using off/heat_cool, no optimistic state");
        require(c.getString("power_command_topic").equals(h.pressTopic())&&c.getString("power_command_template").equals("session123:climate_power:{{ value }}")&&c.getString("payload_on").equals("ON")&&c.getString("payload_off").equals("OFF"),"explicit climate turn_on/turn_off commands");
        require(c.getString("temperature_command_topic").equals(h.pressTopic())&&c.getDouble("temp_step")==0.5&&c.getDouble("min_temp")==16&&c.getDouble("max_temp")==30,"single adjustable target temperature, half-degree steps");
        require(actual.get("homeassistant/button/vwbridge_test/climate_start/config").isEmpty()&&actual.get("homeassistant/button/vwbridge_test/climate_stop/config").isEmpty(),"old climate buttons removed when climate entity active");
        JSONObject limit=new JSONObject(actual.get("homeassistant/number/vwbridge_test/charge_limit/config"));
        require(limit.getInt("min")==50&&limit.getInt("max")==100&&limit.getInt("step")==10&&limit.getString("mode").equals("slider")&&!limit.getBoolean("optimistic"),"charge limit number, 50 to 100 in steps of ten");
        JSONObject busy=new JSONObject(actual.get("homeassistant/binary_sensor/vwbridge_test/busy/config"));
        JSONObject readiness=new JSONObject(actual.get("homeassistant/binary_sensor/vwbridge_test/ready/config"));
        require(busy.getString("state_topic").equals(h.busyTopic())&&busy.getString("availability_topic").equals(h.availability()),"busy diagnostic is separate from connectivity");
        require(readiness.getString("state_topic").equals(h.readyTopic())&&readiness.getString("availability_topic").equals(h.availability()),"readiness diagnostic is separate from connectivity");
        Map<String,String> states=new HashMap<>();
        states.put(h.availability(),"online");states.put(h.readyTopic(),"online");states.put(h.busyTopic(),"OFF");
        for(JSONObject entity:Arrays.asList(c,limit,button)){
            require(available(entity,states),"entity available before command");
            states.put(h.readyTopic(),"offline");states.put(h.busyTopic(),"ON");
            require(available(entity,states),"entity remains available during running command");
            states.put(h.busyTopic(),"OFF");
            require(available(entity,states),"entity remains available while phone is locked or waiting");
            states.put(h.availability(),"offline");
            require(!available(entity,states),"actual MQTT disconnection marks entity unavailable");
            states.put(h.availability(),"online");states.put(h.readyTopic(),"online");
        }
        require(limit.getString("command_template").equals("session123:charge_limit:{{ value }}"),"charge limit command template");
        require(h.command("session123:climate_mode:auto",false,false,ready).equals("climate_start")&&h.command("session123:climate_mode:off",false,false,ready).equals("climate_stop"),"climate mode translated into actions");
        require(h.command("session123:climate_mode:heat_cool",false,false,ready).equals("climate_start")&&h.command("session123:climate_power:ON",false,false,ready).equals("climate_start")&&h.command("session123:climate_power:OFF",false,false,ready).equals("climate_stop"),"thermostat mode and explicit power commands");
        require(h.command("session123:climate_power:ON",true,false,ready)==null&&h.command("session123:climate_power:OFF",false,true,ready)==null,"no retained or duplicate power requests");
        require(h.command("session123:charge_limit:80.0",false,false,ready).equals("charge_limit")&&h.command("session123:charge_limit:85",false,false,ready)==null,"charge limit validation");
        require(h.command("session123:charge_limit:90",true,false,ready)==null&&h.command("oldsession:charge_limit:90",false,false,ready)==null,"retained and old-session setpoints rejected");
        require(h.command("session123:climate_temperature:19.5",false,false,ready).equals("climate_temperature")&&h.command("session123:climate_temperature:90",false,false,ready)==null,"temperature validation");
        ready.remove("climate_temperature");
        require(!new JSONObject(h.messages(commands,ready,true,true,0,0).get("homeassistant/climate/vwbridge_test/climate/config")).has("temperature_command_topic"),"no unverified temperature control");
        require(HomeAssistantDiscovery.validRoot("homeassistant")&&!HomeAssistantDiscovery.validRoot("homeassistant/#"),"discovery prefix validation");
    }
}
