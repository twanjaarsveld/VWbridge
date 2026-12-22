package nl.twanjaarsveld.vwbridge;

import org.json.JSONObject;
import java.util.*;

public final class ScreenWakeSmoke {
    static void req(boolean b,String title){if(!b)throw new AssertionError(title);System.out.println("PASS: "+title);}
    public static void main(String[] args)throws Exception{
        ScreenWakePolicy p=new ScreenWakePolicy();
        req(p.prepare("a",false,true,0)==ScreenWakePolicy.Step.WAIT&&!p.owned(),"off or secure lock never wakes");
        req(p.prepare("a",true,false,0)==ScreenWakePolicy.Step.READY&&!p.relock(true,true),"already awake screen not owned/relocked");
        req(p.prepare("b",true,true,10)==ScreenWakePolicy.Step.WAKE&&p.owned(),"wake request owns initially locked phone");
        req(p.prepare("b",true,true,11)==ScreenWakePolicy.Step.WAIT,"no repeated wake attempt");
        req(!p.callback("old",true),"stale activity callback ignored");
        req(p.prepare("b",true,false,12)==ScreenWakePolicy.Step.WAIT,"interactive alone insufficient during dismissal");
        req(p.callback("b",true),"authorized dismissal callback");
        req(p.prepare("b",true,true,13)==ScreenWakePolicy.Step.WAIT,"callback alone not enough without unlocked state");
        req(p.prepare("b",true,false,14)==ScreenWakePolicy.Step.READY,"unlock confirmed before running");
        req(p.prepare("c",true,false,15)==ScreenWakePolicy.Step.READY,"next queued command uses same awake session");
        req(p.relock(true,true)&&!p.relock(false,true)&&!p.relock(true,false),"only restore owned awake screen while opt-in still valid");
        p.clear();
        req(p.prepare("d",true,true,200)==ScreenWakePolicy.Step.WAKE,"new wake session");
        req(p.prepare("d",true,true,15200)==ScreenWakePolicy.Step.FAILED,"bounded timeout");
        p.clear();p.prepare("e",true,true,0);
        req(p.callback("e",false)&&p.prepare("e",true,true,1)==ScreenWakePolicy.Step.FAILED,"dismissal failure prevents vehicle action");
        p.clear();p.prepare("f",true,true,0);
        req(p.prepare("f",false,false,1)==ScreenWakePolicy.Step.FAILED,"secure lock or consent changed rejects wake");
        req(!p.callback("old",true),"late alternate callback rejected");
        req(Objects.equals(PhoneBatteryVoltage.volts(4123),4.123),"precise millivolts -> volts");
        req(PhoneBatteryVoltage.volts(0)==null&&PhoneBatteryVoltage.volts(-1)==null,"missing voltage never reported as zero");
        req("4.123".equals(VehicleTelemetry.mqttState(PhoneBatteryVoltage.KEY,4.123)),"phone voltage remains precise despite car integer formatting");
        HomeAssistantDiscovery h=new HomeAssistantDiscovery("test","homeassistant","vwbridge/id4","nonce");
        JSONObject cfg=new JSONObject(h.messages(Collections.emptyMap(),Collections.emptySet(),true,false).get(h.configTopic("sensor",PhoneBatteryVoltage.KEY)));
        req("voltage".equals(cfg.getString("device_class"))&&"V".equals(cfg.getString("unit_of_measurement"))&&cfg.getInt("expire_after")==120,"separate voltage diagnostic with freshness expiry");
    }
}
