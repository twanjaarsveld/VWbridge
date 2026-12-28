package nl.twanjaarsveld.vwbridge;

import org.eclipse.paho.client.mqttv3.*;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.json.JSONObject;
import java.nio.charset.StandardCharsets;
import java.net.URI;
import java.util.*;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;

final class MqttLink {
    final BridgeService owner;
    volatile MqttAsyncClient client;
    volatile String status="MQTT off";
    volatile String prefix="";
    long retryAt=0, connectionDeadline=0, retryDelay=MqttSettings.INITIAL_RETRY_MS, readySince=0;
    boolean connecting=false, ready=false;
    int generation=0;
    HomeAssistantDiscovery ha;
    String haStatus="Waiting for MQTT connection";
    boolean haControls=false,haPublishing=false,haInitialized=false;
    int lastMask=-1;
    long nextHaCheck=0,lastHaPress=0,nextDiscoveryAttempt=0,discoveryRetryDelay=10000;
    String lastHaReady="",lastHaBusy="";
    String discoveryTopic="";
    final Map<String,String> refreshStates=new HashMap<>();
    String lastLocation="";
    boolean locationPublishing=false;
    long nextLocationAttempt=0;
    final ChargingPublishQueue chargingQueue=new ChargingPublishQueue();
    boolean chargingPublishing=false;
    long nextChargingAttempt=0,chargingAckDeadline=0;
    MqttLink(BridgeService owner){this.owner=owner;}
    void configure(){
        boolean enabled=owner.store.bool("remote",false);
        disconnect(!enabled);retryDelay=MqttSettings.INITIAL_RETRY_MS;
        if(enabled)connect();else status="MQTT off";
    }
    void tick(){
        if(connecting&&System.currentTimeMillis()>=connectionDeadline){fail(client,"MQTT setup timed out. Check broker port, TLS and topic permissions.");return;}
        if(owner.store.bool("remote",false)&&client==null&&!connecting&&System.currentTimeMillis()>=retryAt)connect();
        long now=SystemClock.uptimeMillis();
        if(ready&&now>=nextLocationAttempt)publishLocation();
        if(ready&&chargingPublishing&&now>=chargingAckDeadline){fail(client,"Telemetry acknowledgement timed out");return;}
        if(ready&&now>=nextChargingAttempt)pumpCharging();
        if(ready&&readySince>0&&now-readySince>=MqttSettings.HEALTHY_MS)retryDelay=MqttSettings.INITIAL_RETRY_MS;
        if(ready&&ha!=null&&haInitialized&&now>=nextHaCheck){
            nextHaCheck=now+1200;updateHaAvailability();publishRefreshSettings();
            int mask=trainedMask();if(haEnabled()&&mask!=lastMask&&!haPublishing&&now>=nextDiscoveryAttempt)publishDiscovery(false);
        }
    }
    static MqttSettings fromStore(Store s)throws Exception{
        URI u=new URI(s.get("broker",""));
        if(!"ssl".equals(u.getScheme())&&!"tcp".equals(u.getScheme()))throw new IllegalArgumentException("Invalid protocol");
        return new MqttSettings(u.getHost()==null?"":u.getHost(),String.valueOf(u.getPort()),"ssl".equals(u.getScheme()),s.get("username",""),s.password(),s.get("topic","vwbridge/id4"));
    }
    void connect(){
        if(!owner.store.bool("remote",false)||connecting||client!=null)return;
        final int g=++generation;connecting=true;connectionDeadline=System.currentTimeMillis()+25000;ready=false;status="Connecting to MQTT broker…";
        // Construct the client and access the keystore away from the accessibility/UI thread.
        new Thread(()->{
            MqttAsyncClient created=null;
            try{
                final MqttSettings settings=fromStore(owner.store);
                created=new MqttAsyncClient(settings.uri,MqttSettings.clientId("bridge"),new MemoryPersistence());
                final MqttAsyncClient c=created;
                owner.h.post(()->start(g,c,settings));
            }catch(Exception|LinkageError e){
                if(created!=null)closeClient(created,"",false);
                String why=MqttSettings.failure(e);boolean permanent=MqttSettings.permanentFailure(e);owner.h.post(()->{if(g==generation)fail(null,why,permanent);});
            }
        },"VW-MQTT-setup").start();
    }
    void start(int g,MqttAsyncClient c,MqttSettings settings){
        if(g!=generation||!owner.store.bool("remote",false)){closeClient(c,settings.topic,false);return;}
        client=c;prefix=settings.topic;
        String id=owner.store.get("ha_id","");
        if(id.isEmpty()){id="vwbridge_"+UUID.randomUUID().toString().replace("-","").substring(0,12);owner.store.p.edit().putString("ha_id",id).apply();}
        String root=owner.store.get("ha_root","homeassistant");
        if(!HomeAssistantDiscovery.validRoot(root))root="homeassistant";
        final HomeAssistantDiscovery discovery=new HomeAssistantDiscovery(id,root,prefix,UUID.randomUUID().toString().replace("-",""));
        refreshStates.clear();ha=discovery;haStatus="Waiting for MQTT connection";haControls=false;haPublishing=false;haInitialized=false;lastMask=-1;lastHaReady="";lastHaBusy="";nextHaCheck=0;lastHaPress=0;nextDiscoveryAttempt=0;discoveryRetryDelay=10000;discoveryTopic="";
        try{
            c.setCallback(new MqttCallback(){
                @Override public void connectionLost(Throwable e){owner.h.post(()->{if(client==c)fail(c,MqttSettings.failure(e)+(discoveryTopic.isEmpty()?"":" (during discovery publish "+discoveryTopic+")"),MqttSettings.permanentFailure(e));});}
                @Override public void messageArrived(String topic,MqttMessage message){
                    if(message.getPayload().length>2048)return;
                    String payload=new String(message.getPayload(),StandardCharsets.UTF_8);boolean retained=message.isRetained(),duplicate=message.isDuplicate();
                    owner.h.post(()->{
                        if(client!=c||!ready)return;
                        if(topic.equals(settings.topic+"/command"))owner.receive(payload,retained);
                        else if(topic.equals(discovery.pressTopic()))receiveHa(payload,retained,duplicate);
                        else if(topic.equals(discovery.root+"/status")&&"online".equals(payload)&&!retained)publishDiscovery(true);
                    });
                }
                @Override public void deliveryComplete(IMqttDeliveryToken token){}
            });
            c.connect(settings.options(true),null,new IMqttActionListener(){
                public void onSuccess(IMqttToken token){owner.h.post(()->subscribe(c,settings));}
                public void onFailure(IMqttToken token,Throwable t){owner.h.post(()->{if(client==c)fail(c,MqttSettings.failure(t),MqttSettings.permanentFailure(t));});}
            });
        }catch(Exception|LinkageError e){fail(c,MqttSettings.failure(e),MqttSettings.permanentFailure(e));}
    }
    void subscribe(MqttAsyncClient c,MqttSettings settings){
        if(client!=c)return;
        status="MQTT login accepted; subscribing…";
        try{c.subscribe(settings.topic+"/command",1,null,new IMqttActionListener(){
            public void onSuccess(IMqttToken token){
                final int[] granted=token.getGrantedQos();
                owner.h.post(()->{
                    if(client!=c)return;
                    if(granted!=null&&granted.length>0&&granted[0]==128){fail(c,"Login accepted, but broker denied the command topic. Check MQTT ACL.",true);return;}
                    try{
                        c.publish(settings.topic+"/availability","online".getBytes(StandardCharsets.UTF_8),1,true,null,new IMqttActionListener(){
                            public void onSuccess(IMqttToken t){owner.h.post(()->{if(client==c){connecting=false;ready=true;readySince=SystemClock.uptimeMillis();status="MQTT connected • ready";owner.store.log("MQTT connected; command subscription and availability acknowledged");setupHomeAssistant(c);republishTelemetry();}});}
                            public void onFailure(IMqttToken t,Throwable e){owner.h.post(()->{if(client==c)fail(c,"Login accepted but availability publish failed. "+MqttSettings.failure(e),MqttSettings.permanentFailure(e));});}
                        });
                    }catch(Exception e){fail(c,"Login accepted but availability publish failed. "+MqttSettings.failure(e),MqttSettings.permanentFailure(e));}
                });
            }
            public void onFailure(IMqttToken t,Throwable e){owner.h.post(()->{if(client==c)fail(c,"Login accepted but command subscription failed. "+MqttSettings.failure(e),MqttSettings.permanentFailure(e));});}
        });}catch(Exception e){fail(c,"Login accepted but command subscription failed. "+MqttSettings.failure(e),MqttSettings.permanentFailure(e));}
    }
    Map<String,String> commandNames(){
        Map<String,String> names=new LinkedHashMap<>();for(String cmd:Store.allCommands())names.put(cmd,Store.label(cmd));return names;
    }
    Set<String> trained(){
        Set<String> trained=new HashSet<>();for(String cmd:Store.allCommands())if(owner.store.available(cmd))trained.add(cmd);return trained;
    }
    int trainedMask(){int mask=0;String[] commands=Store.allCommands();for(int i=0;i<commands.length;i++)if(owner.store.available(commands[i]))mask|=(1<<i);
        if(owner.store.tempSupported())mask|=(((int)Math.round(owner.store.tempMin()*2))<<14)|(((int)Math.round(owner.store.tempMax()*2))<<21);return mask;}
    boolean haEnabled(){return owner.store.bool("ha_discovery",true);}
    boolean uiReady(){
        if(owner.teaching||owner.touchChecking||owner.manualWorkPending())return false;
        if(owner.locked())return owner.canWakeScreen();
        if(owner.remoteLaunch())return true;
        AccessibilityNodeInfo r=owner.root();if(r==null)return false;r.recycle();return true;
    }
    void setupHomeAssistant(MqttAsyncClient c){
        if(ha==null||client!=c)return;
        if(!haEnabled()){
            haControls=false;haInitialized=true;haStatus="Discovery disabled";if(!owner.store.get("ha_registered_root","").isEmpty())publishDiscovery(true);else lastMask=trainedMask();return;
        }
        haStatus="Registering Home Assistant device…";final HomeAssistantDiscovery h=ha;
        try{
            c.subscribe(h.pressTopic(),0,null,new IMqttActionListener(){
                public void onSuccess(IMqttToken token){int[] q=token.getGrantedQos();owner.h.post(()->{
                    if(client!=c)return;haInitialized=true;haControls=q==null||q.length==0||q[0]!=128;
                    if(!haControls)owner.store.log("Home Assistant button topic not authorized; diagnostic entities only");
                    updateHaAvailability();publishDiscovery(true);
                });}
                public void onFailure(IMqttToken t,Throwable e){owner.h.post(()->{if(client==c){haInitialized=true;haControls=false;owner.store.log("Home Assistant button subscription failed; check broker permissions");publishDiscovery(true);}});}
            });
        }catch(Exception e){haInitialized=true;haControls=false;publishDiscovery(true);}
        // A retained config also handles HA restarts. Birth subscription is optional.
        try{c.subscribe(h.root+"/status",0,null,new IMqttActionListener(){
                public void onSuccess(IMqttToken t){}
                public void onFailure(IMqttToken t,Throwable e){owner.h.post(()->{if(client==c)owner.store.log("HA birth topic unavailable; retained discovery still active");});}
            });
        }catch(Exception e){owner.store.log("HA birth topic unavailable; retained discovery still active");}
    }
    void updateHaAvailability(){
        if(!ready||ha==null||!haEnabled())return;
        final HomeAssistantDiscovery h=ha;final MqttAsyncClient c=client;
        if(c==null)return;
        String readiness=haControls&&uiReady()?"online":"offline";
        String busy=owner.running!=null||owner.teaching||!owner.queue.isEmpty()?"ON":"OFF";
        if(!readiness.equals(lastHaReady)){
            lastHaReady=readiness;
            publishDiagnostic(c,h,h.readyTopic(),readiness,()->lastHaReady="");
        }
        if(!busy.equals(lastHaBusy)){
            lastHaBusy=busy;
            publishDiagnostic(c,h,h.busyTopic(),busy,()->lastHaBusy="");
        }
    }
    void publishDiagnostic(MqttAsyncClient c,HomeAssistantDiscovery h,String topic,String value,Runnable retry){
        try{
            c.publish(topic,value.getBytes(StandardCharsets.UTF_8),1,true,null,new IMqttActionListener(){
                public void onSuccess(IMqttToken t){}
                public void onFailure(IMqttToken t,Throwable e){owner.h.post(()->{if(c==client&&h==ha){retry.run();owner.store.log("Diagnostic state publish failed: "+MqttSettings.failure(e));}});}
            });
        }catch(Exception e){retry.run();}
    }
    void publishDiscovery(boolean force){
        final MqttAsyncClient c=client;final HomeAssistantDiscovery h=ha;
        if(!ready||c==null||h==null){haStatus="Connect MQTT first";return;}
        if(!haInitialized){haStatus="Waiting for Home Assistant subscription";return;}
        if(haPublishing)return;
        int mask=trainedMask();
        if(!force&&(mask==lastMask||SystemClock.uptimeMillis()<nextDiscoveryAttempt))return;
        try{
            boolean enabled=haEnabled();
            Map<String,String> messages=h.messages(commandNames(),trained(),enabled,haControls,owner.store.tempMin(),owner.store.tempMax());
            String previousRoot=owner.store.get("ha_registered_root","");
            String previousBroker=owner.store.get("ha_registered_broker","");
            String broker=owner.store.get("broker","");
            if(HomeAssistantDiscovery.validRoot(previousRoot)&&!previousRoot.equals(h.root)&&previousBroker.equals(broker)){
                HomeAssistantDiscovery old=new HomeAssistantDiscovery(h.id,previousRoot,h.base,h.nonce);
                messages.putAll(old.messages(commandNames(),Collections.emptySet(),false,false));
            }
            haPublishing=true;
            haStatus=enabled?"Publishing Home Assistant discovery…":"Removing Home Assistant discovery…";
            String sentLabel=enabled?"Home Assistant discovery published"+(haControls?"":" (controls blocked by broker ACL)"):"Home Assistant discovery disabled";
            DiscoveryBatch batch=new DiscoveryBatch(c,h,new ArrayList<>(messages.entrySet()),mask,broker,sentLabel);
            batch.next();
        }catch(Exception e){discoveryFailed("Could not prepare discovery messages",e);}
    }
    void discoveryFailed(String context,Throwable error){
        haPublishing=false;discoveryTopic="";lastMask=-1;
        nextDiscoveryAttempt=SystemClock.uptimeMillis()+discoveryRetryDelay;
        discoveryRetryDelay=Math.min(60000,discoveryRetryDelay*2);
        haStatus=context+(error==null?"":" · "+MqttSettings.failure(error));owner.store.log(haStatus);
    }
    final class DiscoveryBatch{
        final MqttAsyncClient c;final HomeAssistantDiscovery h;
        final List<Map.Entry<String,String>> messages;final int mask;
        final String broker,sentLabel;int index=0;
        DiscoveryBatch(MqttAsyncClient c,HomeAssistantDiscovery h,List<Map.Entry<String,String>> messages,int mask,String broker,String sentLabel){
            this.c=c;this.h=h;this.messages=messages;this.mask=mask;this.broker=broker;this.sentLabel=sentLabel;
        }
        boolean active(){return client==c&&ha==h&&haPublishing&&ready;}
        void next(){
            if(!active())return;
            if(index>=messages.size()){
                haPublishing=false;discoveryTopic="";lastMask=mask;nextDiscoveryAttempt=0;discoveryRetryDelay=10000;haStatus=sentLabel;
                publishRefreshSettings();
                owner.store.p.edit().putString("ha_registered_root",h.root).putString("ha_registered_broker",broker).apply();owner.store.log(haStatus);
                return;
            }
            Map.Entry<String,String> m=messages.get(index);discoveryTopic=m.getKey();
            try{
                c.publish(m.getKey(),m.getValue().getBytes(StandardCharsets.UTF_8),1,true,null,new IMqttActionListener(){
                    public void onSuccess(IMqttToken token){owner.h.post(()->{if(active()){index++;owner.h.postDelayed(()->{if(active())next();},50);}});}
                    public void onFailure(IMqttToken token,Throwable e){owner.h.post(()->{if(active())discoveryFailed("Discovery publish failed at "+m.getKey(),e);});}
                });
            }catch(Exception e){if(active())discoveryFailed("Discovery publish failed at "+m.getKey(),e);}
        }
    }
    void publishRefreshSettings(){
        if(!ready||ha==null||!haEnabled()||!haControls||client==null)return;
        MqttAsyncClient c=client;HomeAssistantDiscovery h=ha;
        for(RefreshKind k:RefreshKind.values()){
            publishRefreshSetting(c,h,k.enabledKey(),owner.store.refreshEnabled(k)?"ON":"OFF");
            publishRefreshSetting(c,h,k.minutesKey(),String.valueOf(owner.store.refreshMinutes(k)));
        }
    }
    void publishRefreshSetting(MqttAsyncClient c,HomeAssistantDiscovery h,String key,String value){
        if(value.equals(refreshStates.get(key)))return;
        refreshStates.put(key,value);
        publishDiagnostic(c,h,h.settingTopic(key),value,()->{if(value.equals(refreshStates.get(key)))refreshStates.remove(key);});
    }
    void receiveHa(String payload,boolean retained,boolean duplicate){
        HomeAssistantDiscovery h=ha;
        if(h==null||!haControls||!haEnabled())return;
        // Changing a local schedule does not interact with the Volkswagen UI.
        // Accept current-session settings even when locked, teaching or busy, without
        // applying the vehicle-command cooldown. Reject retained/old/invalid commands.
        RefreshKind.Change change=RefreshKind.parse(h.nonce,payload,retained,duplicate);
        if(change!=null){
            owner.store.setRefresh(change);
            owner.configureRefreshSchedules();
            refreshStates.remove(change.kind.enabledKey());refreshStates.remove(change.kind.minutesKey());
            publishRefreshSettings();
            return;
        }
        String cmd=h.command(payload,retained,duplicate,trained());
        if(cmd==null)return; // old session, retained, duplicate, or untrained.
        long now=System.currentTimeMillis(),elapsed=SystemClock.uptimeMillis();
        boolean tempQueue="climate_temperature".equals(cmd)&&(!owner.locked()||owner.canWakeScreen())&&!owner.teaching&&!owner.touchChecking
            &&(owner.running==null||"climate_start".equals(owner.running.cmd)||"climate_read".equals(owner.running.cmd)||"climate_temperature".equals(owner.running.cmd))
            &&owner.queue.stream().allMatch(j->"climate_start".equals(j.cmd)||"climate_temperature".equals(j.cmd)||"climate_read".equals(j.cmd))
            &&(owner.running!=null||!owner.queue.isEmpty());
        if(!uiReady()&&!tempQueue){
            String reason=owner.running!=null||!owner.queue.isEmpty()||owner.teaching?"Busy: wait until the current operation finishes":owner.locked()?"Not ready: unlock phone":"Not ready: open Volkswagen or enable foreground launch";
            haResult(cmd,reason);return;
        }
        if(!"climate_temperature".equals(cmd)&&lastHaPress!=0&&elapsed-lastHaPress<2500){haResult(cmd,"Wait briefly before sending another command");return;}
        lastHaPress=elapsed;
        try{
            JSONObject request=new JSONObject().put("id","ha-"+UUID.randomUUID()).put("command",cmd).put("issued_at",now).put("expires_at",now+120000);
            if("charge_limit".equals(cmd))request.put("limit",VwPresetRules.limit(payload.substring((h.nonce+":charge_limit:").length())));
            if("climate_temperature".equals(cmd)){
                Double target=VwPresetRules.temp(payload.substring((h.nonce+":climate_temperature:").length()));
                if(target==null||target<owner.store.tempMin()||target>owner.store.tempMax()){haResult(cmd,"Temperature outside configured range");return;}
                request.put("temperature",target);
            }
            if(tempQueue){
                Iterator<BridgeService.Job> it=owner.queue.iterator();
                while(it.hasNext()){BridgeService.Job j=it.next();if(j.remote&&"climate_temperature".equals(j.cmd)){it.remove();owner.reply(j,"cancelled","Replaced by newer temperature request",null);}}
            }
            owner.receive(request.toString(),false);
        }catch(Exception ignored){}
    }
    void haResult(String cmd,String message){
        if(!haEnabled()||ha==null||!ready||client==null)return;
        try{
            String safe=Store.label(cmd)+": "+message;
            client.publish(ha.resultTopic(),safe.substring(0,Math.min(safe.length(),200)).getBytes(StandardCharsets.UTF_8),1,true);
        }catch(Exception ignored){}
    }
    void fail(MqttAsyncClient c,String why){fail(c,why,false);}
    void fail(MqttAsyncClient c,String why,boolean permanent){
        if(c!=null&&client!=c)return;
        disconnect(false);status=why;
        retryAt=permanent?Long.MAX_VALUE:System.currentTimeMillis()+retryDelay;
        if(!permanent){
            owner.store.log(why+" Retrying in "+retryDelay/1000+" s.");
            retryDelay=MqttSettings.nextRetryDelay(retryDelay);
        }else owner.store.log(why+" Correct settings and reconnect.");
    }
    void result(String id,String command,String state,String detail,String value){
        try{JSONObject o=new JSONObject();o.put("id",id);o.put("command",command);o.put("status",state);o.put("detail",detail);if(value!=null)o.put("value",value);o.put("timestamp",System.currentTimeMillis());publish("result",o.toString(),false);haResult(command,state.replace('_',' ')+": "+detail);}catch(Exception ignored){}
    }
    void telemetry(String metric,JSONObject value){
        if(!value.has("value"))return;
        if("climate_target_c".equals(metric)){
            queueCharging("telemetry/"+metric,VehicleTelemetry.mqttState(metric,value.opt("value")));
            queueCharging("telemetry/"+metric+"/meta",value.toString());pumpCharging();return;
        }
        publish("telemetry/"+metric,VehicleTelemetry.mqttState(metric,value.opt("value")),true);
        publish("telemetry/"+metric+"/meta",value.toString(),true);
    }
    void climate(JSONObject value){
        if(!value.has("value"))return;
        queueCharging("telemetry/climate",value.optDouble("value")==1?"heat_cool":"off");
        queueCharging("telemetry/climate/meta",value.toString());pumpCharging();
    }
    void chargingField(String metric,JSONObject value){
        if(value.optLong("timestamp")<=0)return;
        Object actual=value.opt("value");
        String payload=VehicleTelemetry.mqttState(metric,actual);
        queueCharging("telemetry/"+metric,payload);
        queueCharging("telemetry/"+metric+"/meta",value.toString());
    }
    void chargingLastUpdate(String readAt){queueCharging("telemetry/charging_last_update",readAt);pumpCharging();}
    void queueCharging(String topic,String value){if(ready)chargingQueue.put(topic,value);}
    void pumpCharging(){
        final MqttAsyncClient c=client;
        if(!ready||c==null||!c.isConnected()||chargingPublishing||SystemClock.uptimeMillis()<nextChargingAttempt)return;
        final ChargingPublishQueue.Item sent=chargingQueue.next();
        if(sent==null)return;
        chargingPublishing=true;chargingAckDeadline=SystemClock.uptimeMillis()+15000;
        try{
            c.publish(prefix+"/"+sent.topic,sent.payload.getBytes(StandardCharsets.UTF_8),1,true,null,new IMqttActionListener(){
                public void onSuccess(IMqttToken token){owner.h.post(()->{
                    if(c!=client)return;
                    chargingQueue.ack(sent);chargingPublishing=false;nextChargingAttempt=0;
                    if("telemetry/climate".equals(sent.topic))owner.store.log("Climate state synced to MQTT: "+sent.payload);
                    pumpCharging();
                });}
                public void onFailure(IMqttToken token,Throwable e){owner.h.post(()->chargingRetry(c));}
            });
        }catch(Exception e){chargingRetry(c);}
    }
    void chargingRetry(MqttAsyncClient c){
        if(c!=client)return;
        chargingPublishing=false;nextChargingAttempt=SystemClock.uptimeMillis()+3000;
        owner.store.log("Telemetry publish failed; retrying latest values");
    }
    void publishLocation(){
        final MqttAsyncClient c=client;
        if(!ready||c==null||!c.isConnected()||locationPublishing)return;
        JSONObject data=owner.store.reading(LocationShare.KEY);
        if(!data.has("latitude")||!data.has("longitude")||data.optLong("timestamp")<=0)return;
        final String payload=data.toString();
        if(payload.equals(lastLocation))return;
        locationPublishing=true;nextLocationAttempt=SystemClock.uptimeMillis()+3000;
        try{
            c.publish(prefix+"/telemetry/"+LocationShare.KEY,payload.getBytes(StandardCharsets.UTF_8),1,true,null,new IMqttActionListener(){
                public void onSuccess(IMqttToken token){owner.h.post(()->{if(c==client){lastLocation=payload;locationPublishing=false;owner.store.log("Vehicle GPS location synced to MQTT");}});}
                public void onFailure(IMqttToken token,Throwable e){owner.h.post(()->{if(c==client){locationPublishing=false;owner.store.log("Vehicle location MQTT publish failed; will retry");}});}
            });
        }catch(Exception e){locationPublishing=false;owner.store.log("Vehicle location MQTT publish failed; will retry");}
    }
    void republishTelemetry(){
        owner.readPhoneVoltage(true);publishLocation();
        JSONObject odo=owner.store.reading(VwOdometer.STORAGE);
        if(odo.has("value"))chargingField(VwOdometer.KEY,odo);
        else{queueCharging("telemetry/"+VwOdometer.KEY,"None");queueCharging("telemetry/"+VwOdometer.KEY+"/meta","{}");}
        for(String key:VwChargingReading.KEYS)chargingField(key,owner.store.reading(key));
        for(String key:VwChargingReading.TEXT_KEYS)chargingField(key,owner.store.reading(key));
        String lastCharge=owner.store.reading("charging_status").optString("read_at");
        if(!lastCharge.isEmpty())chargingLastUpdate(lastCharge);
        JSONObject climate=owner.store.reading("climate");climate(climate);
        for(String key:new String[]{"charge_limit_percent","climate_target_c"}){JSONObject v=owner.store.reading(key);if(v.has("value"))telemetry(key,v);}
        long newest=0;String last="";
        for(String key:VehicleTelemetry.KEYS){JSONObject v=owner.store.reading(key);if(v.has("value")){telemetry(key,v);if(v.optLong("timestamp")>newest){newest=v.optLong("timestamp");last=v.optString("read_at");}}}
        if(!last.isEmpty())publish("telemetry/last_update",last,true);
    }
    void publish(String suffix,String payload,boolean retained){
        MqttAsyncClient c=client;if(c==null||!ready||!c.isConnected())return;
        try{c.publish(prefix+"/"+suffix,payload.getBytes(StandardCharsets.UTF_8),1,retained);}catch(Exception e){owner.store.log("MQTT publish failed: check broker connectivity");}
    }
    void close(){disconnect(true);}
    void disconnect(boolean announceOffline){
        lastLocation="";locationPublishing=false;nextLocationAttempt=0;chargingQueue.clear();chargingPublishing=false;nextChargingAttempt=0;chargingAckDeadline=0;
        generation++;final MqttAsyncClient c=client; final String p=prefix;client=null;connecting=false;ready=false;readySince=0;status="MQTT off";retryAt=0;ha=null;refreshStates.clear();haControls=false;haPublishing=false;haInitialized=false;haStatus="Waiting for MQTT connection";lastHaReady="";lastHaBusy="";discoveryTopic="";
        if(c!=null)closeClient(c,p,announceOffline);
    }
    static void closeClient(MqttAsyncClient c,String topic,boolean offline){
        new Thread(()->{
            try{
                if(c.isConnected()){
                    if(offline&&!topic.isEmpty())try{c.publish(topic+"/availability","offline".getBytes(StandardCharsets.UTF_8),1,true).waitForCompletion(1000);}catch(Exception ignored){}
                    try{c.disconnect().waitForCompletion(1500);}catch(Exception e){try{c.disconnectForcibly(1000,1000);}catch(Exception ignored){}}
                }else{try{c.disconnectForcibly(500,500,false);}catch(Exception ignored){}}
            }finally{try{c.close(true);}catch(Exception ignored){}}
        },"VW-MQTT-close").start();
    }
}
