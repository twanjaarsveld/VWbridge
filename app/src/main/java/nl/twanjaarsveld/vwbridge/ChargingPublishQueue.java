package nl.twanjaarsveld.vwbridge;

import java.util.LinkedHashMap;
import java.util.Map;

/** Bounded coalescing queue (only fixed charging telemetry topics are enqueued). */
final class ChargingPublishQueue {
    private final LinkedHashMap<String,String> pending=new LinkedHashMap<>();
    static final class Item {
        final String topic,payload;
        Item(String topic,String payload){this.topic=topic;this.payload=payload;}
    }
    void put(String topic,String payload){pending.put(topic,payload);}
    Item next(){
        for(Map.Entry<String,String> e:pending.entrySet())return new Item(e.getKey(),e.getValue());
        return null;
    }
    void ack(Item sent){if(sent.payload.equals(pending.get(sent.topic)))pending.remove(sent.topic);}
    void clear(){pending.clear();}
}
