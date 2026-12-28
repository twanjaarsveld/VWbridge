package nl.twanjaarsveld.vwbridge;

import java.util.LinkedHashMap;
import java.util.Map;

/** Bounded coalescing queue for charging and priority climate telemetry. */
final class ChargingPublishQueue {
    private final LinkedHashMap<String,String> pending=new LinkedHashMap<>();
    static final class Item {
        final String topic,payload;
        Item(String topic,String payload){this.topic=topic;this.payload=payload;}
    }
    void put(String topic,String payload){pending.put(topic,payload);}
    Item next(){
        // Mode changes must not wait behind a batch of telemetry sensors.
        for(String topic:new String[]{"telemetry/charging_active","telemetry/charging_status","telemetry/climate","telemetry/climate_target_c","telemetry/climate/meta","telemetry/climate_target_c/meta"})
            if(pending.containsKey(topic))return new Item(topic,pending.get(topic));
        for(Map.Entry<String,String> e:pending.entrySet())return new Item(e.getKey(),e.getValue());
        return null;
    }
    void ack(Item sent){if(sent.payload.equals(pending.get(sent.topic)))pending.remove(sent.topic);}
    void clear(){pending.clear();}
}
