package nl.twanjaarsveld.vwbridge;
public final class ChargingPublishSmoke {
    static void req(boolean value,String what){if(!value)throw new AssertionError(what);System.out.println("PASS: "+what);}
    public static void main(String[] args){
        ChargingPublishQueue q=new ChargingPublishQueue();
        q.put("power","8");q.put("speed","44");
        ChargingPublishQueue.Item old=q.next();req(old.payload.equals("8"),"active charge queued");
        q.put("power","0");q.put("speed","0");q.put("remaining","None");
        q.ack(old);
        ChargingPublishQueue.Item stopped=q.next();
        req(stopped.topic.equals("power")&&stopped.payload.equals("0"),"late ACK for active value cannot discard queued stop value");
        req(q.next().payload.equals("0"),"failed publication retains latest value for retry");
        q.ack(stopped);req(q.next().topic.equals("speed")&&q.next().payload.equals("0"),"latest rate sent next");
        q.ack(q.next());req(q.next().payload.equals("None"),"old remaining time is explicitly cleared");
        q.ack(q.next());req(q.next()==null,"queue empty after all ACKs");
        q.put("power","8");q.put("speed","44");
        ChargingPublishQueue.Item inFlight=q.next();
        q.put("telemetry/climate_target_c","19.5");q.put("telemetry/climate","heat_cool");
        q.ack(inFlight);
        ChargingPublishQueue.Item first=q.next();req(first.topic.equals("telemetry/climate"),"climate mode prioritized ahead of charging and target");
        q.put("telemetry/climate","off");q.ack(first);
        req(q.next().payload.equals("off"),"older climate ACK cannot discard newer Off");
        q.ack(q.next());req(q.next().topic.equals("telemetry/climate_target_c"),"climate target follows before charging backlog");
        q.clear();
        q.put("power","8");q.put("speed","44");
        q.put("telemetry/charging_active","ON");
        ChargingPublishQueue.Item active=q.next();
        req(active.topic.equals("telemetry/charging_active"),"charging active status is prioritized");
        q.put("telemetry/charging_active","OFF");q.put("telemetry/charging_status","Charging completed");
        q.ack(active);req(q.next().payload.equals("OFF"),"old ON ACK cannot erase completion OFF");
        q.ack(q.next());req(q.next().payload.equals("Charging completed"),"completion status precedes remaining metric backlog");
        q.clear();
        q.put("power","7");q.clear();req(q.next()==null,"reconnect discards old session queue; persisted snapshot is republished separately");
    }
}
