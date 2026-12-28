package nl.twanjaarsveld.vwbridge;

import android.accessibilityservice.AccessibilityService;
import android.app.KeyguardManager;
import android.content.*;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.view.*;
import android.view.accessibility.*;
import android.widget.*;
import org.json.*;
import java.util.*;

public class BridgeService extends AccessibilityService {
    static volatile BridgeService instance;
    final Handler h=new Handler(Looper.getMainLooper());
    Store store; MqttLink mqtt; BridgeScreenMode screenMode; BridgeUpdater updater;
    long nextVoltageRead;
    final ArrayDeque<Job> queue=new ArrayDeque<>();
    boolean touchChecking;int touchCheckStatus;String touchCheckKey="";VwTouchCalibration touchCalibration,screenCalibration;
    boolean beginTouchCheck(){
        if(locked()||touchChecking)return false;
        cancelScheduledRefresh("Local touch check has priority");
        if(manualWorkPending()){store.log("Busy; wait before touch check");return false;}
        if(screenMode!=null)screenMode.end(false);
        if(teaching)endTeach(false);
        touchChecking=true;hideOverlay();store.log("Checking actual Android tap delivery on Bridge's own test screen");return true;
    }
    void finishTouchCheck(String key,VwTouchCalibration transform,VwTouchCalibration screenshotMap,String message){
        touchChecking=false;touchCheckKey=key;touchCalibration=transform;screenCalibration=screenshotMap;touchCheckStatus=transform==null?-1:1;
        store.log(message+(transform==null?"; using only verified accessible map controls":transform.identity()?"; coordinates correct":String.format(Locale.ROOT,"; correcting scale %.3f,%.3f and offset %.1f,%.1f",transform.sx,transform.sy,transform.tx,transform.ty)));
    }
    void abortTouchCheck(){if(touchChecking){touchChecking=false;store.log("Touch check cancelled");}}
    void mapHierarchy(boolean include){
        try{
            android.accessibilityservice.AccessibilityServiceInfo info=getServiceInfo();
            if(info==null)return;
            int flag=android.accessibilityservice.AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS;
            int next=include?info.flags|flag:info.flags&~flag;
            if(next!=info.flags){info.flags=next;setServiceInfo(info);}
        }catch(Exception e){if(include)store.log("Expanded map hierarchy unavailable");}
    }
    Job running; VwAutoControls autoRun; VwLocationAuto locationRun; long stepDeadline, nextStep; int stepIndex;
    JSONArray steps; String readValue;
    int metricsRead;
    final EnumMap<RefreshKind,ChargingRefreshSchedule> refreshSchedules=new EnumMap<>(RefreshKind.class);
    final EnumMap<RefreshKind,String> refreshWaiting=new EnumMap<>(RefreshKind.class);
    RefreshKind lastScheduledKind;
    { for(RefreshKind kind:RefreshKind.values()){refreshSchedules.put(kind,new ChargingRefreshSchedule());refreshWaiting.put(kind,"");} }

    String teachCommand; boolean teaching, inspect, picker; long teachExpiry; JSONArray teachingSteps;
    WindowManager wm; View overlay;
    TextView recordTitle, recordHint;
    Button undoButton, saveButton;
    boolean overlayBottom=false;
    long snapshotAt=0, suppressManualUntil=0, lastRecordedAt=0;
    List<Choice> currentChoices=new ArrayList<>(), previousChoices=new ArrayList<>();
    long previousAt=0;
    String lastManualKey="", recordingHint="Tap a button in Volkswagen to record it.";
    static final class Choice {
        final JSONObject selector; final String label, key;
        Choice(Candidate c){selector=c.selector(false);label=c.label;key=c.key;}
        String signature(){return selector.toString()+"|"+key;}
    }
    static final int MAX_STEPS=40, MAX_NODES=850, MAX_CHOICES=120;
    final Runnable ticker=new Runnable(){public void run(){try{tick();}catch(Exception e){if(running!=null)finish("failed","Unexpected UI error");else if(screenMode!=null&&screenMode.owned()){if(!queue.isEmpty())reply(queue.removeFirst(),"failed","Screen operation interrupted",null);screenMode.end(true);}if(teaching)endTeach(false);store.log("Bridge stopped an interrupted UI operation");}h.postDelayed(this,450);}};
    @Override protected void onServiceConnected(){
        super.onServiceConnected();instance=this;store=new Store(this);updater=BridgeUpdater.get(this);wm=(WindowManager)getSystemService(WINDOW_SERVICE);mqtt=new MqttLink(this);screenMode=new BridgeScreenMode(this);readPhoneVoltage(true);store.log("Accessibility enabled");configureMqtt();h.post(ticker);
    }
    @Override public void onAccessibilityEvent(AccessibilityEvent event){
        if(!teaching||inspect||picker||event==null||!Store.VW.equals(str(event.getPackageName()))||event.isPassword()||locked())return;
        if(event.getEventType()!=AccessibilityEvent.TYPE_VIEW_CLICKED){
            if(event.getEventType()==AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED||event.getEventType()==AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED){
                h.removeCallbacks(snapshotTask);h.postDelayed(snapshotTask,100);
            }
            return;
        }
        if(SystemClock.uptimeMillis()<suppressManualUntil)return;
        try{recordManualClick(event);}catch(Exception e){recordingHint="Tap not recognised. Use Pick if this happens again.";refreshRecordingBar();store.log("One tap could not be recorded");}
    }
    final Runnable snapshotTask=()->{if(teaching&&!inspect&&!picker&&!locked()){AccessibilityNodeInfo r=root();if(r!=null)try{captureChoices(r);}finally{r.recycle();}}};
    void captureChoices(AccessibilityNodeInfo root){
        long now=SystemClock.uptimeMillis();
        if(now-snapshotAt<100)return;
        if(authScreen(root)){clearChoices();recordingHint="Complete login manually; recording is paused.";refreshRecordingBar();return;}
        ArrayList<Candidate> all=collect(root,false);
        try{
            ArrayList<Choice> next=new ArrayList<>();Set<String> seen=new HashSet<>();
            for(Candidate c:all){Choice choice=new Choice(c);if(seen.add(choice.signature()))next.add(choice);}
            String a=choiceFingerprint(currentChoices),b=choiceFingerprint(next);
            if(!a.equals(b)){previousChoices=currentChoices;previousAt=snapshotAt;currentChoices=next;}
            snapshotAt=now;
        }finally{release(all);}
    }
    String choiceFingerprint(List<Choice> choices){StringBuilder b=new StringBuilder();for(Choice c:choices)b.append(c.signature()).append((char)10);return b.toString();}
    void clearChoices(){currentChoices=new ArrayList<>();previousChoices=new ArrayList<>();snapshotAt=0;previousAt=0;}
    Set<String> eventLabels(AccessibilityEvent event){
        Set<String> labels=new LinkedHashSet<>();
        for(CharSequence t:event.getText()){String value=str(t);if(!value.isEmpty()&&value.length()<=200)labels.add(value);}
        String description=str(event.getContentDescription());if(!description.isEmpty()&&description.length()<=200)labels.add(description);
        return labels;
    }
    Choice uniqueChoice(List<Choice> choices,Set<String> labels,String key){
        if(labels.isEmpty()&&key.isEmpty())return null;
        Map<String,Choice> byTarget=new LinkedHashMap<>();
        for(Choice c:choices){
            if(!key.isEmpty()&&!key.equals(c.key))continue;
            if(!labels.isEmpty()&&!labels.contains(c.label))continue;
            Choice old=byTarget.get(c.key);
            if(old==null||old.selector.optString("id").isEmpty()&&!c.selector.optString("id").isEmpty())byTarget.put(c.key,c);
        }
        // When an event has no label, a container with multiple different labels is ambiguous.
        if(labels.isEmpty()){
            Set<String> names=new HashSet<>();for(Choice c:choices)if(key.equals(c.key))names.add(c.label);
            if(names.size()!=1)return null;
        }
        return byTarget.size()==1?byTarget.values().iterator().next():null;
    }
    void recordManualClick(AccessibilityEvent event){
        if(teachingSteps==null||teachingSteps.length()>=MAX_STEPS){recordingHint="Recording full. Save or undo a step.";refreshRecordingBar();return;}
        if(teachingSteps.length()>0&&"read".equals(teachingSteps.optJSONObject(teachingSteps.length()-1).optString("type"))){recordingHint="Value selected. Save to finish.";refreshRecordingBar();return;}
        AccessibilityNodeInfo live=root();
        if(live!=null){try{if(authScreen(live)){clearChoices();recordingHint="Complete login manually; recording is paused.";refreshRecordingBar();return;}}finally{live.recycle();}}
        Set<String> labels=eventLabels(event);
        for(String label:labels)if(blockedLabel(label,""))return;
        long now=SystemClock.uptimeMillis();String key="";ArrayList<Choice> sourceChoices=new ArrayList<>();
        AccessibilityNodeInfo source=event.getSource();
        if(source!=null){
            try{
                if(!Store.VW.equals(str(source.getPackageName()))||source.isPassword()||source.isEditable()||blockedLabel(label(source),str(source.getViewIdResourceName())))return;
                AccessibilityNodeInfo target=clickTarget(source);
                if(target!=null){
                    try{Rect bounds=new Rect();target.getBoundsInScreen(bounds);key=bounds.flattenToString()+":"+str(target.getViewIdResourceName())+":"+str(target.getClassName());}
                    finally{target.recycle();}
                }
                // Validate event data on a current node where available. Never record blind coordinates.
                ArrayList<Candidate> all=collect(source,false);try{for(Candidate c:all)sourceChoices.add(new Choice(c));}finally{release(all);}
            }finally{source.recycle();}
        }
        // Prefer recent pre-click snapshots, so a Start/Stop toggle does not train its new state by mistake.
        Choice choice=null;
        long eventTime=event.getEventTime();
        boolean currentFresh=snapshotAt>0&&now-snapshotAt<4000&&snapshotAt<=eventTime;
        boolean previousFresh=previousAt>0&&now-previousAt<4000&&previousAt<=eventTime;
        List<Choice> before=currentFresh?currentChoices:previousFresh?previousChoices:Collections.emptyList();
        if(!before.isEmpty())choice=uniqueChoice(before,labels,key);
        // Where the source has moved, match the event text to exactly one candidate on the pre-tap screen.
        if(choice==null&&!labels.isEmpty()&&!before.isEmpty())choice=uniqueChoice(before,labels,"");
        // Source-only fallback is allowed only when no pre-tap snapshot exists.
        if(choice==null&&!labels.isEmpty()){
            Choice possible=uniqueChoice(sourceChoices,labels,key);
            if(possible!=null){
                boolean different=false;for(Choice c:before)if(c.key.equals(possible.key)&&!c.label.equals(possible.label))different=true;
                if(!different)choice=possible;
            }
        }
        if(choice!=null&&!before.isEmpty()){
            Set<String> identicalTargets=new HashSet<>();
            for(Choice c:before)if(c.selector.toString().equals(choice.selector.toString()))identicalTargets.add(c.key);
            if(identicalTargets.size()>1)choice=null;
        }
        if(choice==null){
            recordingHint="Tap not recognised. Use Pick on the next attempt.";refreshRecordingBar();store.log("A Volkswagen tap was not recordable; use Pick");return;
        }
        String signature=choice.selector.toString();
        if(signature.equals(lastManualKey)&&now-lastRecordedAt<500)return;
        lastManualKey=signature;lastRecordedAt=now;
        addRecordedStep(choice.selector,"Recorded: "+choice.label);
    }
    void addRecordedStep(JSONObject selector,String message){
        if(teachingSteps==null||teachingSteps.length()>=MAX_STEPS)return;
        if("vehicle_data".equals(teachCommand)&&"click".equals(selector.optString("type"))&&blockedDataControl(selector.optString("label"))){recordingHint="Action not recorded: data routines are for navigation only.";refreshRecordingBar();return;}
        teachingSteps.put(selector);
        teachExpiry=System.currentTimeMillis()+300000;
        recordingHint=message;
        store.log("Recorded step "+teachingSteps.length()+" for "+Store.label(teachCommand));
        refreshRecordingBar();
    }
    void undoStep(){
        if(teachingSteps==null||teachingSteps.length()==0)return;
        teachingSteps.remove(teachingSteps.length()-1);lastManualKey="";recordingHint="Last step removed (VW action itself is not undone).";refreshRecordingBar();
    }
    @Override public void onInterrupt(){stopAll("Accessibility interrupted");}
    @Override public void onDestroy(){h.removeCallbacksAndMessages(null);stopAll("Accessibility disabled");if(screenMode!=null)screenMode.destroy();if(mqtt!=null)mqtt.close();if(instance==this)instance=null;super.onDestroy();}
    void configureMqtt(){if(mqtt==null)return; {
        if(running!=null&&running.remote)finish("cancelled","MQTT settings changed");
        Iterator<Job> it=queue.iterator();while(it.hasNext()){Job j=it.next();if(j.remote){reply(j,"cancelled","MQTT settings changed",null);it.remove();}}
    }mqtt.configure();}
    String summary(){return (mqtt==null?"MQTT inactive":mqtt.status)+" · "+(teaching?"Teaching":running!=null?"Running "+Store.label(running.cmd):queue.isEmpty()?"Idle":queue.size()+" queued");}
    void local(String cmd){local(cmd,-1);}
    void local(String cmd,int limit){local(cmd,limit,Double.NaN);}
    void local(String cmd,int limit,double temperature){
        if("climate_temperature".equals(cmd)&&(!store.tempSupported()||VwPresetRules.temp(String.valueOf(temperature))==null||temperature<store.tempMin()||temperature>store.tempMax()))return;
        if(!store.available(cmd)||("charge_limit".equals(cmd)&&VwPresetRules.limit(String.valueOf(limit))<0))return;
        if(teaching)endTeach(false);
        cancelScheduledRefresh("Manual command has priority");
        if(running!=null){store.log("Busy; wait for current command");return;}
        if(screenMode!=null&&screenMode.owned()&&!locked())screenMode.end(false);
        Job j=new Job("local-"+UUID.randomUUID().toString(),cmd,System.currentTimeMillis()+240000,false,limit,temperature);
        queue.addFirst(j);store.log("Local test queued: "+Store.label(cmd));
        if(!locked()){j.launched=true;if(!launchVW()){queue.remove(j);store.log("Could not open Volkswagen for local test");Toast.makeText(this,"Could not open Volkswagen",Toast.LENGTH_LONG).show();}}
    }
    void receive(String payload,boolean retained){
        if(!store.bool("remote",false)||retained||payload.length()>2048)return;
        try{
            JSONObject o=new JSONObject(payload);
            String id=o.getString("id"),cmd=o.getString("command");long issued=o.getLong("issued_at"),expiry=o.getLong("expires_at"),now=System.currentTimeMillis();
            if(!id.matches("[A-Za-z0-9_.:-]{1,80}"))return;
            int limit="charge_limit".equals(cmd)?VwPresetRules.limit(o.optString("limit")):-1;
            Double temp="climate_temperature".equals(cmd)?VwPresetRules.temp(o.optString("temperature")):null;
            Job j=new Job(id,cmd,expiry,true,limit,temp==null?Double.NaN:temp);
            if("climate_temperature".equals(cmd)&&(temp==null||!store.tempSupported()||temp<store.tempMin()||temp>store.tempMax())){reply(j,"rejected","Temperature is outside the accessible climate range",null);return;}
            if("charge_limit".equals(cmd)&&limit<0){reply(j,"rejected","Limit must be 50, 60, 70, 80, 90 or 100",null);return;}
            if(!Store.validCommand(cmd)){reply(j,"rejected","Unknown command",null);return;}
            if(teaching){reply(j,"rejected","Local recording in progress",null);return;}
            if(issued>now+5000||issued<now-120000||expiry<=now||expiry<=issued||expiry-issued>120000){reply(j,"rejected","Expired or invalid timestamp",null);return;}
            if(seen(id)){reply(j,"rejected","Duplicate command ID",null);return;}
            if(!store.available(cmd)){reply(j,"rejected","Routine not available",null);return;}
            if(queue.size()>=10){reply(j,"rejected","Queue full",null);return;}
            cancelScheduledRefresh("Remote command has priority");
            queue.addLast(j);reply(j,"queued",locked()?(screenMode.allowed()?"Waking dedicated bridge":"Waiting for unlocked phone"):"Waiting for Volkswagen app",null);store.log("Remote request queued: "+Store.label(cmd));
        }catch(Exception e){store.log("Ignored invalid MQTT command");}
    }
    boolean seen(String id){
        try{
            JSONArray a=new JSONArray(store.get("seen","[]"));for(int i=0;i<a.length();i++)if(id.equals(a.optString(i)))return true;
            JSONArray b=new JSONArray();for(int i=Math.max(0,a.length()-127);i<a.length();i++)b.put(a.getString(i));b.put(id);
            store.p.edit().putString("seen",b.toString()).commit();return false;
        }catch(Exception e){return true;}
    }
    void reply(Job j,String status,String detail,String value){if(j.remote&&mqtt!=null)mqtt.result(j.id,j.cmd,status,detail,value);}
    boolean locked(){KeyguardManager k=(KeyguardManager)getSystemService(KEYGUARD_SERVICE);PowerManager p=(PowerManager)getSystemService(POWER_SERVICE);return k.isKeyguardLocked()||k.isDeviceLocked()||!p.isInteractive();}
    boolean canWakeScreen(){return screenMode!=null&&screenMode.allowed();}
    boolean remoteLaunch(){return store.bool("foreground",false)||canWakeScreen();}
    boolean refreshLaunch(RefreshKind kind){return store.refreshLaunch(kind)||(store.refreshEnabled(kind)&&canWakeScreen());}
    void readPhoneVoltage(boolean force){
        long elapsed=SystemClock.elapsedRealtime();if(!force&&elapsed<nextVoltageRead)return;nextVoltageRead=elapsed+30000;
        try{
            Intent battery=registerReceiver(null,new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            Double value=battery==null?null:PhoneBatteryVoltage.volts(battery.getIntExtra(BatteryManager.EXTRA_VOLTAGE,-1));
            JSONObject v=value!=null?VehicleTelemetry.reading(value,System.currentTimeMillis()):new JSONObject().put("value",JSONObject.NULL).put("timestamp",System.currentTimeMillis());
            store.reading(PhoneBatteryVoltage.KEY,v);if(mqtt!=null)mqtt.telemetry(PhoneBatteryVoltage.KEY,v);
        }catch(Exception ignored){}
    }
    boolean launchVW(){
        if(locked())return false;
        Intent i=getPackageManager().getLaunchIntentForPackage(Store.VW);
        if(i==null){store.log("Volkswagen app not installed");return false;}
        try{i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);startActivity(i);return true;}catch(Exception e){store.log("Android prevented opening Volkswagen");return false;}
    }
    AccessibilityNodeInfo root(){
        if(locked())return null;
        AccessibilityNodeInfo r=getRootInActiveWindow();
        if(r!=null&&Store.VW.equals(str(r.getPackageName())))return r;
        if(r!=null)r.recycle();
        List<AccessibilityWindowInfo> windows=getWindows();
        if(windows==null)return null;
        // PR #1 (privettoli): release every window, including on an early return.
        // The returned root node is independently owned by the caller.
        try{
            for(AccessibilityWindowInfo w:windows){
                if(w.getType()!=AccessibilityWindowInfo.TYPE_APPLICATION||!(w.isActive()||w.isFocused()))continue;
                AccessibilityNodeInfo node=w.getRoot();
                if(node!=null){if(Store.VW.equals(str(node.getPackageName())))return node;node.recycle();}
            }
        }finally{for(AccessibilityWindowInfo w:windows)w.recycle();}
        return null;
    }
    boolean scheduledRefreshRunning(){return running!=null&&running.scheduled;}
    boolean manualWorkPending(){
        if(running!=null&&!running.scheduled)return true;
        for(Job j:queue)if(!j.scheduled)return true;
        return false;
    }
    void cancelScheduledRefresh(String why){
        queue.removeIf(j->j.scheduled);
        if(scheduledRefreshRunning())finish("cancelled",why);
    }
    void configureRefreshSchedules(){
        long now=SystemClock.elapsedRealtime();
        for(RefreshKind k:RefreshKind.values()){
            if(refreshSchedules.get(k).configure(store.refreshEnabled(k),store.refreshMinutes(k),now))refreshWaiting.put(k,"");
            if(!store.refreshEnabled(k)){
                refreshWaiting.put(k,"");
                queue.removeIf(j->j.scheduled&&j.cmd.equals(k.command));
                if(scheduledRefreshRunning()&&running.cmd.equals(k.command))finish("cancelled",k.label+" automatic refresh disabled");
            }
        }
    }
    String refreshStatus(RefreshKind k){
        if(!store.refreshEnabled(k))return "Automatic refresh off";
        if((scheduledRefreshRunning()&&running.cmd.equals(k.command))||queue.stream().anyMatch(j->j.scheduled&&j.cmd.equals(k.command)))return "Refreshing "+k.label.toLowerCase(Locale.ROOT)+" data…";
        if(locked()&&!canWakeScreen())return "Paused until phone is unlocked";
        if(teaching||manualWorkPending()||scheduledRefreshRunning())return "Waiting for current operation";
        long sec=refreshSchedules.get(k).remainingSeconds(SystemClock.elapsedRealtime());
        if(sec<0)return "Scheduling…";
        String waiting=refreshWaiting.get(k);
        if(!waiting.isEmpty())return waiting+" · retry in "+sec+" s";
        return "Next check in "+(sec/60)+"m "+(sec%60)+"s";
    }
    // A single serialized read-only queue. Round-robin all due timers.
    void checkScheduledRefreshes(){
        if((locked()&&!canWakeScreen())||teaching||running!=null||!queue.isEmpty())return;
        RefreshKind[] kinds=RefreshKind.values();
        int start=lastScheduledKind==null?0:(lastScheduledKind.ordinal()+1)%kinds.length;
        for(int i=0;i<kinds.length;i++)if(trySchedule(kinds[(start+i)%kinds.length]))return;
    }
    boolean trySchedule(RefreshKind k){
        long elapsed=SystemClock.elapsedRealtime();ChargingRefreshSchedule schedule=refreshSchedules.get(k);
        if(!schedule.due(elapsed))return false;
        if(k==RefreshKind.LOCATION&&!VwLocationAuto.supported()){refreshWaiting.put(k,"Android 11+ required for automatic location");schedule.defer(elapsed);return false;}
        AccessibilityNodeInfo r=root();String waiting=null;
        if(r==null&&!refreshLaunch(k))waiting="Waiting for Volkswagen";
        if(r!=null)try{
            if(authScreen(r))waiting="Waiting for login to finish";
            else try(VwAutoControls.Screen s=new VwAutoControls.Screen(r)){
                if(!(k==RefreshKind.LOCATION?VwLocationAuto.safeScreen(s):k==RefreshKind.ODOMETER?VwOdometerFlow.safe(s):s.safeScheduledRefresh(k)))waiting="Waiting for vehicle dashboard";
            }
        }finally{r.recycle();}
        if(waiting!=null){refreshWaiting.put(k,waiting);schedule.defer(elapsed);return false;}
        refreshWaiting.put(k,"");schedule.attempted(elapsed);lastScheduledKind=k;
        queue.addLast(new Job("auto-"+UUID.randomUUID(),k.command,System.currentTimeMillis()+(k==RefreshKind.LOCATION?140000:canWakeScreen()?90000:45000),false,-1,Double.NaN,true));
        store.log("Automatic "+k.label.toLowerCase(Locale.ROOT)+" refresh due ("+store.refreshMinutes(k)+" min interval)");
        return true;
    }
    String jobLabel(Job j){RefreshKind k=RefreshKind.forCommand(j.cmd);return j.scheduled&&k!=null?"Automatic "+k.label.toLowerCase(Locale.ROOT)+" refresh":Store.label(j.cmd);}
    void tick(){
        if(updater!=null)updater.check(false);
        long now=System.currentTimeMillis();
        configureRefreshSchedules();
        screenMode.updateCpu();readPhoneVoltage(false);
        if(mqtt!=null)mqtt.tick();
        Iterator<Job> it=queue.iterator();while(it.hasNext()){Job j=it.next();if(now>=j.expiry){reply(j,"expired","Command expired while waiting",null);store.log("Expired: "+Store.label(j.cmd));it.remove();}}
        if(touchChecking)return;
        if(teaching){
            if(now>teachExpiry){endTeach(false);store.log("Recording timed out");return;}
            if(locked()){endTeach(false);store.log("Teaching stopped: phone locked");return;}
            AccessibilityNodeInfo r=root();if(r==null){hideOverlay();picker=false;clearChoices();}else{
                try{if(!inspect&&!picker)captureChoices(r);}finally{r.recycle();}
                if(overlay==null)showBar();
            }
            return;
        }
        if(running!=null){
            if(locked()){finish("interrupted","Phone locked; no further actions");if(screenMode.owned()){while(!queue.isEmpty())reply(queue.removeFirst(),"cancelled","Phone locked during bridge operation",null);screenMode.end(false);}return;}
            if(now>=running.expiry){finish("expired","Command expired during execution");return;}
            if(locationRun!=null){locationRun.tick(now);return;}
            AccessibilityNodeInfo r=root();
            if(r==null){finish("interrupted","Volkswagen left foreground");return;}
            try{
                if(now<nextStep)return;
                if(authScreen(r)){finish("failed","Login or security screen. Complete manually.");return;}
                if(autoRun!=null){autoRun.tick(r,now);return;}
                if(stepIndex>=steps.length()){
                    if("vehicle_data".equals(running.cmd))finish(metricsRead>0?"vehicle_data_read":"failed",metricsRead+" vehicle values read from Volkswagen");
                    else finish(readValue!=null?"status_read":"ui_actions_completed_unverified",readValue!=null?"Selected UI value read":"UI clicks completed; vehicle state not verified");
                    return;
                }
                JSONObject step=steps.optJSONObject(stepIndex);
                if(step==null){finish("failed","Invalid taught step");return;}
                String type=step.optString("type");
                if("wait".equals(type)){
                    int seconds=Math.max(1,Math.min(30,step.optInt("seconds",3)));stepIndex++;nextStep=now+seconds*1000L;stepDeadline=nextStep+20000;return;
                }
                if("back".equals(type)){
                    if(!performGlobalAction(GLOBAL_ACTION_BACK)){finish("failed","Android refused Back");return;}
                    stepIndex++;nextStep=now+900;stepDeadline=nextStep+20000;return;
                }
                if("scroll".equals(type)){
                    boolean ok=performScroll(r,step);
                    if(!ok){if(now>stepDeadline)finish("failed","Step "+(stepIndex+1)+": scroll container unavailable");return;}
                    stepIndex++;nextStep=now+1000;stepDeadline=nextStep+20000;return;
                }
                if("metric".equals(type)){
                    String metric=step.optString("metric");
                    if("odometer_km".equals(metric)){stepIndex++;nextStep=now+250;return;}
                    Double value=metricValue(r,step,false);
                    if(value==null){if(now>stepDeadline)finish("failed","Step "+(stepIndex+1)+": "+VehicleTelemetry.label(metric)+" not found or ambiguous. Earlier readings retained.");return;}
                    saveMetric(metric,value);metricsRead++;stepIndex++;nextStep=now+250;stepDeadline=nextStep+20000;return;
                }
                boolean read="read".equals(type);
                if("vehicle_data".equals(running.cmd)&&"click".equals(type)&&blockedDataControl(step.optString("label"))){finish("failed","Data routine contains an action; record navigation only");return;}
                ArrayList<Candidate> hits=matches(r,step,read);
                if(hits.size()!=1){
                    release(hits);
                    if(now>stepDeadline)finish("failed","Step "+(stepIndex+1)+"/"+steps.length()+": "+(hits.size()>1?"Control ambiguous; record again":"Control not found; return to starting screen or record again")+" ("+step.optString("label","read value")+")");
                    return;
                }
                Candidate c=hits.get(0);
                if(read){
                    readValue=c.label.substring(0,Math.min(c.label.length(),200));release(hits);stepIndex++;nextStep=now+400;stepDeadline=nextStep+20000;
                }else{
                    boolean clicked=c.target!=null&&c.target.performAction(AccessibilityNodeInfo.ACTION_CLICK);release(hits);
                    if(!clicked){finish("failed","Android refused taught control click");return;}
                    stepIndex++;nextStep=now+900;stepDeadline=nextStep+20000;
                    store.log("Accepted UI step "+stepIndex+" / "+steps.length()+" for "+Store.label(running.cmd));
                }
            }finally{r.recycle();}return;
        }
        if(screenMode.settling())return;
        if(screenMode.policy.awaiting&&(queue.isEmpty()||!screenMode.policy.token.equals(queue.peekFirst().id))){
            screenMode.end(true);return;
        }
        if(queue.isEmpty()){
            checkScheduledRefreshes();
            if(queue.isEmpty()){screenMode.end(true);return;}
        }
        Job j=queue.peekFirst();
        ScreenWakePolicy.Step wake=screenMode.prepare(j);
        if(wake==ScreenWakePolicy.Step.FAILED){
            queue.removeFirst();String msg="Screen wake failed or interrupted; no vehicle actions sent";
            reply(j,"failed",msg,null);store.log(jobLabel(j)+": "+msg);screenMode.end(true);return;
        }
        if(wake!=ScreenWakePolicy.Step.READY||locked())return;
        RefreshKind kind=RefreshKind.forCommand(j.cmd);
        AccessibilityNodeInfo r=root();
        if(r==null){
            if(j.scheduled&&!refreshLaunch(kind)){
                queue.remove(j);refreshWaiting.put(kind,"Waiting for Volkswagen");refreshSchedules.get(kind).defer(SystemClock.elapsedRealtime());return;
            }
            if(!j.launched&&(j.scheduled?refreshLaunch(kind):!j.remote||remoteLaunch())){
                j.launched=true;j.launchStarted=SystemClock.elapsedRealtime();
                if(!launchVW()&&(j.scheduled||screenMode.owned())){queue.remove(j);reply(j,"failed","Could not open Volkswagen",null);store.log(jobLabel(j)+": could not open Volkswagen");}
            }else if(screenMode.owned()&&j.launched&&j.launchStarted>0&&SystemClock.elapsedRealtime()-j.launchStarted>15000){
                queue.remove(j);reply(j,"failed","Volkswagen did not reach foreground",null);store.log(jobLabel(j)+": Volkswagen did not reach foreground");
            }
            return;
        }r.recycle();queue.removeFirst();
        steps=store.recipe(j.cmd);boolean automatic=store.automatic(j.cmd);
        if(!automatic&&steps.length()==0){reply(j,"failed","Routine was cleared",null);return;}
        running=j;locationRun="location_read".equals(j.cmd)?new VwLocationAuto(this,SystemClock.elapsedRealtime()):null;
        if(locationRun!=null)mapHierarchy(true);
        autoRun=automatic&&locationRun==null?new VwAutoControls(this,j.cmd,j.limit,j.temperature,now+600):null;
        stepIndex=0;readValue=null;metricsRead=0;nextStep=now+500;stepDeadline=nextStep+20000;reply(j,"running",automatic?"Executing VW layout preset":"Executing taught routine",null);store.log("Running: "+jobLabel(j));showStop();
    }
    void finish(String state,String message){
        Job j=running;if(locationRun!=null)mapHierarchy(false);running=null;autoRun=null;locationRun=null;hideOverlay();if(j==null)return;
        store.log(jobLabel(j)+": "+message+(!j.remote&&readValue!=null?" · "+readValue:""));
        reply(j,state,message,"status_read".equals(state)?readValue:null);
        if(!j.remote&&!j.scheduled)Toast.makeText(this,message+(readValue!=null?" · "+readValue:""),Toast.LENGTH_LONG).show();
        readValue=null;
    }
    void stopAll(String reason){
        if(running!=null)finish("interrupted",reason);
        if(teaching)endTeach(false);
        while(!queue.isEmpty())reply(queue.removeFirst(),"cancelled",reason,null);
        hideOverlay();if(screenMode!=null)screenMode.end(true);
    }
    void beginTeach(String cmd){
        cancelScheduledRefresh("Recording or inspection has priority");
        if(running!=null){store.log("Finish current run before teaching");Toast.makeText(this,"Bridge busy",Toast.LENGTH_SHORT).show();return;}
        if(screenMode!=null)screenMode.end(false);
        if(teaching)endTeach(false);
        if(locked())return;
        // Never allow previously queued remote actions to fire immediately after recording.
        while(!queue.isEmpty())reply(queue.removeFirst(),"cancelled","Local recording started",null);
        clearChoices();lastManualKey="";lastRecordedAt=0;suppressManualUntil=0;
        overlayBottom=false;recordingHint="vehicle_data".equals(cmd)?"Navigate through VW, then use Data to select values.":"Tap VW buttons. Check each recorded step.";
        teaching=true;inspect=cmd==null;teachCommand=cmd;teachingSteps=new JSONArray();teachExpiry=System.currentTimeMillis()+300000;
        if(inspect)mapHierarchy(true);
        store.log(inspect?"Opening local inspector":"Teaching "+Store.label(cmd));
        if(!launchVW())endTeach(false);
    }
    void endTeach(boolean save){
        if(save&&teachCommand!=null&&(teachingSteps==null||teachingSteps.length()==0)){Toast.makeText(this,"Tap at least one VW control or use Pick first.",Toast.LENGTH_LONG).show();return;}
        if(save&&teachCommand!=null&&teachingSteps!=null&&teachingSteps.length()>0){
            if("status_read".equals(teachCommand)&&!"read".equals(teachingSteps.optJSONObject(teachingSteps.length()-1).optString("type"))){Toast.makeText(this,"Select a readable value before saving a status routine.",Toast.LENGTH_LONG).show();return;}
            if("vehicle_data".equals(teachCommand)){
                boolean hasMetric=false;for(int i=0;i<teachingSteps.length();i++)if("metric".equals(teachingSteps.optJSONObject(i).optString("type")))hasMetric=true;
                if(!hasMetric){Toast.makeText(this,"Use Data to select at least one vehicle value.",Toast.LENGTH_LONG).show();return;}
            }
            if("vehicle_data".equals(teachCommand)){
                for(int i=0;i<teachingSteps.length();i++){
                    JSONObject step=teachingSteps.optJSONObject(i),sample=step.optJSONObject("sample");
                    if(sample!=null){String metric=step.optString("metric");store.reading(metric,sample);step.remove("sample");}
                }
                if(mqtt!=null)mqtt.republishTelemetry();
            }
            store.recipe(teachCommand,teachingSteps);store.log("Saved "+Store.label(teachCommand)+": "+teachingSteps.length()+" steps");Toast.makeText(this,"Routine saved",Toast.LENGTH_SHORT).show();
        }else store.log(inspect?"Inspector closed":"Teaching cancelled");
        if(inspect)mapHierarchy(false);inspect=false;
        teaching=false;picker=false;teachCommand=null;teachingSteps=null;clearChoices();hideOverlay();
        if(save){try{Intent i=new Intent(this,MainActivity.class);i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);startActivity(i);}catch(Exception ignored){}}
    }
    int dp(int x){return (int)(getResources().getDisplayMetrics().density*x+.5f);}
    LinearLayout panel(){LinearLayout l=new LinearLayout(this);l.setOrientation(1);l.setPadding(dp(10),dp(8),dp(10),dp(8));GradientDrawable d=new GradientDrawable();d.setColor(0xff143342);d.setCornerRadius(dp(14));l.setBackground(d);return l;}
    TextView title(String s){TextView t=new TextView(this);t.setTextColor(Color.WHITE);t.setTextSize(15);t.setText(s);t.setPadding(dp(6),dp(4),dp(6),dp(6));return t;}
    Button b(String s,Runnable task){Button b=new Button(this);b.setText(s);b.setAllCaps(false);b.setTextSize(13);b.setOnClickListener(v->task.run());return b;}
    void show(View v,int width,int height){
        hideOverlay();WindowManager.LayoutParams p=new WindowManager.LayoutParams(width,height,WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,android.graphics.PixelFormat.TRANSLUCENT);
        p.gravity=(overlayBottom?Gravity.BOTTOM:Gravity.TOP)|Gravity.CENTER_HORIZONTAL;p.y=dp(overlayBottom?24:38);
        try{wm.addView(v,p);overlay=v;}catch(Exception e){store.log("Cannot show teaching overlay");}
    }
    void hideOverlay(){if(overlay!=null){try{wm.removeViewImmediate(overlay);}catch(Exception ignored){}overlay=null;}recordTitle=null;recordHint=null;undoButton=null;saveButton=null;}
    void showStop(){overlayBottom=false;LinearLayout p=panel();p.addView(title("VW Bridge · running"));p.addView(b("Stop",()->finish("cancelled","Stopped by user")));show(p,-2,-2);}
    void moveOverlay(){overlayBottom=!overlayBottom;showBar();}
    void addBarButton(LinearLayout row,Button button){row.addView(button,new LinearLayout.LayoutParams(0,dp(43),1));}
    void refreshRecordingBar(){
        if(recordTitle==null||teachingSteps==null)return;
        recordTitle.setText("● REC  "+Store.label(teachCommand)+"  ·  "+teachingSteps.length()+" steps");
        recordHint.setText(recordingHint);
        if(undoButton!=null)undoButton.setEnabled(teachingSteps.length()>0);
        if(saveButton!=null)saveButton.setEnabled(teachingSteps.length()>0);
    }
    void showBar(){
        picker=false;LinearLayout p=panel();
        if(inspect){
            p.addView(title("VW Bridge · Inspector"));
            LinearLayout row=new LinearLayout(this);p.addView(row);
            addBarButton(row,b("Controls",()->showChoices(false)));
            addBarButton(row,b("Values",()->showChoices(true)));
            addBarButton(row,b("Move",()->moveOverlay()));
            addBarButton(row,b("Close",()->endTeach(false)));
            p.addView(b("Copy UI details",()->copyUiDetails()));
            show(p,Math.min(getResources().getDisplayMetrics().widthPixels-dp(18),dp(360)),-2);return;
        }
        TextView heading=title("");heading.setTextColor(0xff9bf3dc);p.addView(heading);
        TextView hint=title("");hint.setTextSize(13);hint.setMaxLines(2);p.addView(hint);
        LinearLayout row=new LinearLayout(this);p.addView(row);
        Button undo=b("Undo",()->undoStep());addBarButton(row,undo);
        addBarButton(row,b("Tap select",()->showTapSelect()));
        addBarButton(row,b("Pick list",()->showChoices(false)));
        Button save=b("Save",()->endTeach(true));addBarButton(row,save);
        LinearLayout options=new LinearLayout(this);p.addView(options);
        if("status_read".equals(teachCommand))addBarButton(options,b("Value",()->showChoices(true)));
        if("vehicle_data".equals(teachCommand))addBarButton(options,b("Data",()->showMetricMenu()));
        addBarButton(options,b("Steps",()->showStepMenu()));
        addBarButton(options,b("Move",()->moveOverlay()));addBarButton(options,b("Cancel",()->endTeach(false)));
        show(p,Math.min(getResources().getDisplayMetrics().widthPixels-dp(18),dp(350)),-2);
        recordTitle=heading;recordHint=hint;undoButton=undo;saveButton=save;refreshRecordingBar();
    }
    void showChoices(boolean read){
        AccessibilityNodeInfo r=root();if(r==null){Toast.makeText(this,"Open Volkswagen first",Toast.LENGTH_SHORT).show();return;}
        ArrayList<Candidate> candidates;
        try{if(authScreen(r)){Toast.makeText(this,"Finish login manually before inspecting.",Toast.LENGTH_LONG).show();return;}candidates=collect(r,read);}finally{r.recycle();}
        picker=true;LinearLayout p=panel();p.addView(title(inspect?"Visible accessible controls":read?"Choose a readable value":"Choose a visible control to tap"));
        if(candidates.isEmpty())p.addView(title("No matching accessible controls. Navigate to another VW screen and retry."));
        ScrollView scroll=new ScrollView(this);LinearLayout list=new LinearLayout(this);list.setOrientation(1);scroll.addView(list);
        int count=0;for(Candidate c:candidates){if(read&&!inspect&&c.id.isEmpty())continue;if(count++>=MAX_CHOICES)break;JSONObject selector=c.selector(read);String label=c.label;
            if(inspect){TextView t=title(label+(c.id.isEmpty()?"":"\n"+c.id));list.addView(t);}else{
                list.addView(b(label,()->teachSelect(selector,read)));
            }
        }
        release(candidates);p.addView(scroll,new LinearLayout.LayoutParams(-1,dp(Math.min(330,Math.max(80,count*50)))));
        p.addView(b("Back to VW",()->showBar()));show(p,Math.min(getResources().getDisplayMetrics().widthPixels-dp(24),dp(420)),-2);
    }
    void teachSelect(JSONObject selector,boolean read){
        if(!teaching||inspect||locked())return;
        if(teachingSteps.length()>=MAX_STEPS){Toast.makeText(this,"Maximum 40 steps. Save or undo.",Toast.LENGTH_LONG).show();return;}
        if(teachingSteps.length()>0&&"read".equals(teachingSteps.optJSONObject(teachingSteps.length()-1).optString("type"))){Toast.makeText(this,"Read is the final step. Save the routine.",Toast.LENGTH_LONG).show();return;}
        AccessibilityNodeInfo r=root();if(r==null){showBar();return;}
        try{
            if(authScreen(r)){Toast.makeText(this,"Login screens are excluded",Toast.LENGTH_SHORT).show();showBar();return;}
            ArrayList<Candidate> found=matches(r,selector,read);
            if(found.size()!=1){release(found);Toast.makeText(this,"Control is missing or ambiguous. Choose another.",Toast.LENGTH_LONG).show();showBar();return;}
            Candidate c=found.get(0);String chosen=c.label;
            if("vehicle_data".equals(teachCommand)&&!read&&blockedDataControl(chosen)){release(found);recordingHint="Data routine: choose navigation controls only.";showBar();return;}
            suppressManualUntil=SystemClock.uptimeMillis()+900;
            boolean ok=read||c.target!=null&&c.target.performAction(AccessibilityNodeInfo.ACTION_CLICK);
            release(found);
            if(ok){addRecordedStep(selector,read?"Read value selected. Save to finish.":"Recorded: "+chosen);}
            else Toast.makeText(this,"Android refused the click",Toast.LENGTH_LONG).show();
            showBar();
        }finally{r.recycle();}
    }
    boolean canAddStep(){
        if(!teaching||inspect||locked()||teachingSteps==null||teachingSteps.length()>=MAX_STEPS)return false;
        return teachingSteps.length()==0||!"read".equals(teachingSteps.optJSONObject(teachingSteps.length()-1).optString("type"));
    }
    void showStepMenu(){
        picker=true;LinearLayout p=panel();p.addView(title("Recorded steps ("+teachingSteps.length()+"/"+MAX_STEPS+")"));
        ScrollView scroll=new ScrollView(this);LinearLayout list=new LinearLayout(this);list.setOrientation(1);scroll.addView(list);
        for(int i=0;i<teachingSteps.length();i++)list.addView(title((i+1)+". "+VehicleTelemetry.stepName(teachingSteps.optJSONObject(i))));
        if(teachingSteps.length()==0)list.addView(title("No steps yet"));
        p.addView(scroll,new LinearLayout.LayoutParams(-1,dp(Math.min(240,Math.max(60,teachingSteps.length()*38)))));
        LinearLayout waits=new LinearLayout(this);p.addView(title("Add wait"));p.addView(waits);
        for(int sec:new int[]{2,5,10,20})addBarButton(waits,b(sec+" s",()->{
            if(canAddStep())try{addRecordedStep(new JSONObject().put("type","wait").put("seconds",sec),"Wait "+sec+" seconds recorded");}catch(Exception ignored){}
            showBar();
        }));
        LinearLayout scrolls=new LinearLayout(this);p.addView(scrolls);
        addBarButton(scrolls,b("Scroll down",()->teachScroll(true)));
        addBarButton(scrolls,b("Scroll up",()->teachScroll(false)));
        p.addView(b("Record & press Android Back",()->{
            AccessibilityNodeInfo r=root();if(r!=null)try{if(canAddStep()&&!authScreen(r)&&performGlobalAction(GLOBAL_ACTION_BACK))addRecordedStep(new JSONObject().put("type","back"),"Back recorded");}catch(Exception ignored){}finally{r.recycle();}
            showBar();
        }));
        p.addView(b("Undo last",()->{undoStep();showStepMenu();}));
        p.addView(b("Return to recording",()->showBar()));show(p,Math.min(getResources().getDisplayMetrics().widthPixels-dp(20),dp(400)),-2);
    }
    ArrayList<AccessibilityNodeInfo> scrollNodes(AccessibilityNodeInfo r,boolean forward){
        ArrayList<AccessibilityNodeInfo> hits=new ArrayList<>();ArrayDeque<AccessibilityNodeInfo> q=new ArrayDeque<>();q.add(AccessibilityNodeInfo.obtain(r));int n=0;
        int action=forward?AccessibilityNodeInfo.ACTION_SCROLL_FORWARD:AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD;
        while(!q.isEmpty()&&n++<MAX_NODES){AccessibilityNodeInfo x=q.removeFirst();
            if(x.isVisibleToUser()&&x.isEnabled()&&!x.isEditable()&&x.isScrollable()&&(x.getActions()&action)!=0)hits.add(AccessibilityNodeInfo.obtain(x));
            for(int i=0;i<x.getChildCount()&&i<MAX_NODES;i++){AccessibilityNodeInfo ch=x.getChild(i);if(ch!=null)q.add(ch);}x.recycle();
        }while(!q.isEmpty())q.removeFirst().recycle();return hits;
    }
    boolean performScroll(AccessibilityNodeInfo r,JSONObject spec){
        boolean forward=spec.optBoolean("forward",true);ArrayList<AccessibilityNodeInfo> all=scrollNodes(r,forward),matches=new ArrayList<>();
        try{for(AccessibilityNodeInfo x:all)if(str(x.getViewIdResourceName()).equals(spec.optString("id"))&&str(x.getClassName()).equals(spec.optString("class"))&&nodePath(x).equals(spec.optString("path")))matches.add(x);
            return matches.size()==1&&matches.get(0).performAction(forward?AccessibilityNodeInfo.ACTION_SCROLL_FORWARD:AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD);
        }finally{for(AccessibilityNodeInfo x:all)x.recycle();}
    }
    void teachScroll(boolean forward){
        if(!canAddStep()){showBar();return;}
        AccessibilityNodeInfo r=root();if(r==null){showBar();return;}
        try{
            if(authScreen(r)){showBar();return;}
            ArrayList<AccessibilityNodeInfo> all=scrollNodes(r,forward);
            try{
                if(all.size()!=1){recordingHint="No unique scrollable list on this screen.";showBar();return;}
                AccessibilityNodeInfo x=all.get(0);String path=nodePath(x);
                JSONObject step=new JSONObject().put("type","scroll").put("forward",forward).put("id",str(x.getViewIdResourceName())).put("class",str(x.getClassName())).put("path",path);
                if(!path.isEmpty()&&x.performAction(forward?AccessibilityNodeInfo.ACTION_SCROLL_FORWARD:AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD))addRecordedStep(step,forward?"Scroll down recorded":"Scroll up recorded");
                else recordingHint="VW refused scrolling on this screen.";
            }finally{for(AccessibilityNodeInfo x:all)x.recycle();}
        }catch(Exception e){recordingHint="Scroll could not be recorded";}finally{r.recycle();}
        showBar();
    }
    // A one-shot touch overlay selects a real accessible control, never stores or replays coordinates.
    void showTapSelect(){
        if(!canAddStep())return;
        picker=true;
        FrameLayout surface=new FrameLayout(this);surface.setBackgroundColor(0x1600bbbb);surface.setClickable(true);
        TextView hint=title("Tap the VW control to record and click it · Cancel");hint.setBackgroundColor(0xff143342);
        hint.setOnClickListener(v->showBar());FrameLayout.LayoutParams header=new FrameLayout.LayoutParams(-1,dp(45),overlayBottom?Gravity.BOTTOM:Gravity.TOP);surface.addView(hint,header);
        surface.setOnTouchListener((v,e)->{if(e.getAction()==MotionEvent.ACTION_UP){pickAt((int)e.getRawX(),(int)e.getRawY());}return true;});
        hideOverlay();WindowManager.LayoutParams w=new WindowManager.LayoutParams(-1,-1,WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,android.graphics.PixelFormat.TRANSLUCENT);
        try{wm.addView(surface,w);overlay=surface;}catch(Exception e){showBar();}
    }
    void pickAt(int x,int y){
        AccessibilityNodeInfo r=root();if(r==null){showBar();return;}
        ArrayList<Candidate> all;
        try{if(authScreen(r)){showBar();return;}all=collect(r,false);}finally{r.recycle();}
        Map<String,Candidate> targets=new LinkedHashMap<>();
        long smallest=Long.MAX_VALUE;
        for(Candidate c:all)if(c.bounds.contains(x,y)){
            long area=(long)c.bounds.width()*c.bounds.height();
            if(area<smallest){targets.clear();smallest=area;}
            if(area==smallest){Candidate old=targets.get(c.key);if(old==null||old.id.isEmpty()&&!c.id.isEmpty())targets.put(c.key,c);}
        }
        JSONObject select=targets.size()==1?targets.values().iterator().next().selector(false):null;release(all);
        if(select==null){recordingHint="No unique accessible button there. Try Pick list.";showBar();return;}
        teachSelect(select,false);
    }
    void showMetricMenu(){
        picker=true;LinearLayout p=panel();p.addView(title("Which vehicle value is visible?"));
        for(String key:VehicleTelemetry.KEYS)p.addView(b(VehicleTelemetry.label(key)+" ("+VehicleTelemetry.unit(key)+")",()->showMetricChoices(key)));
        p.addView(b("Return to recording",()->showBar()));show(p,Math.min(getResources().getDisplayMetrics().widthPixels-dp(20),dp(400)),-2);
    }
    void showMetricChoices(String metric){
        if(!canAddStep()){showBar();return;}
        AccessibilityNodeInfo r=root();if(r==null){showBar();return;}
        ArrayList<Candidate> all;
        try{if(authScreen(r)){showBar();return;}all=collect(r,true);}finally{r.recycle();}
        picker=true;LinearLayout p=panel();p.addView(title("Select the actual "+VehicleTelemetry.label(metric)+" value"));
        ScrollView scroll=new ScrollView(this);LinearLayout list=new LinearLayout(this);list.setOrientation(1);scroll.addView(list);
        int n=0;for(Candidate c:all){
            Double value=VehicleTelemetry.parse(metric,c.label);if(value==null)continue;
            JSONObject spec=new JSONObject();
            try{spec.put("type","metric").put("metric",metric).put("label",c.label).put("id",c.id).put("class",c.cls).put("shape",VehicleTelemetry.shape(c.label)).put("path",c.path).put("context",c.context);}catch(Exception e){continue;}
            if(n++>=MAX_CHOICES)break;
            list.addView(b(c.label+(c.context.isEmpty()?"":" · "+c.context),()->teachMetric(spec)));
        }
        release(all);if(n==0)list.addView(title("No accessible value with the right unit. Open the screen displaying that value first."));
        p.addView(scroll,new LinearLayout.LayoutParams(-1,dp(Math.min(330,Math.max(80,n*65)))));
        p.addView(b("Choose another value",()->showMetricMenu()));p.addView(b("Return to VW",()->showBar()));show(p,Math.min(getResources().getDisplayMetrics().widthPixels-dp(20),dp(420)),-2);
    }
    void teachMetric(JSONObject spec){
        if(!canAddStep()){showBar();return;}AccessibilityNodeInfo r=root();if(r==null){showBar();return;}
        Double value;try{value=authScreen(r)?null:metricValue(r,spec,false);}finally{r.recycle();}
        if(value==null){recordingHint="Value not uniquely available. Try another screen.";showBar();return;}
        String metric=spec.optString("metric");
        addRecordedStep(spec,VehicleTelemetry.label(metric)+": "+VehicleTelemetry.displayWhole(value)+" "+VehicleTelemetry.unit(metric)+" recorded. Continue or save.");
        // Keep the observed sample until Save; undo/cancel discards it.
        try{spec.put("sample",VehicleTelemetry.reading(value,System.currentTimeMillis()));}catch(Exception ignored){}
        showBar();
    }
    static String nodePath(AccessibilityNodeInfo source){
        ArrayList<Integer> path=new ArrayList<>();AccessibilityNodeInfo x=AccessibilityNodeInfo.obtain(source);
        for(int d=0;d<25;d++){
            AccessibilityNodeInfo parent=x.getParent();if(parent==null){x.recycle();Collections.reverse(path);return path.toString();}
            int at=-1;
            for(int i=0;i<parent.getChildCount()&&i<MAX_NODES;i++){AccessibilityNodeInfo ch=parent.getChild(i);if(ch!=null){boolean same=ch.equals(x);ch.recycle();if(same){at=i;break;}}}
            x.recycle();x=parent;if(at<0)break;path.add(at);
        }
        x.recycle();return "";
    }
    static String nodeContext(AccessibilityNodeInfo source){
        LinkedHashSet<String> anchors=new LinkedHashSet<>();AccessibilityNodeInfo x=AccessibilityNodeInfo.obtain(source);
        for(int d=0;d<3;d++){
            AccessibilityNodeInfo p=x.getParent();if(p==null)break;
            for(int i=0;i<p.getChildCount()&&i<24;i++){
                AccessibilityNodeInfo c=p.getChild(i);if(c==null)continue;
                String label=label(c);if(!c.equals(x)&&c.isVisibleToUser()&&!c.isPassword()&&!c.isEditable()&&label.length()>1&&label.length()<=60&&!VehicleTelemetry.NUM.matcher(label).find())anchors.add(label);
                c.recycle();if(anchors.size()>=4)break;
            }
            x.recycle();x=p;if(anchors.size()>=4)break;
        }
        x.recycle();return String.join(" · ",anchors);
    }
    Double metricValue(AccessibilityNodeInfo r,JSONObject spec,boolean passive){
        String metric=spec.optString("metric"),id=spec.optString("id"),context=spec.optString("context"),path=spec.optString("path");
        if(passive&&context.isEmpty())return null; // No blind background reads without a screen anchor.
        ArrayList<Candidate> all=collect(r,true);Map<String,Double> hits=new LinkedHashMap<>();
        try{for(Candidate c:all){
            if(!c.id.equals(id)||!c.cls.equals(spec.optString("class"))||!VehicleTelemetry.shape(c.label).equals(spec.optString("shape")))continue;
            if(!context.isEmpty()&&!context.equals(c.context))continue;
            if(id.isEmpty()&&(path.isEmpty()||!path.equals(c.path)))continue;
            Double value=VehicleTelemetry.parse(metric,c.label);if(value!=null)hits.put(c.key,value);
        }}finally{release(all);}
        return hits.size()==1?hits.values().iterator().next():null;
    }
    void saveOdometer(long distance,String sourceAge){
        try{
            JSONObject v=VehicleTelemetry.reading(distance,System.currentTimeMillis());
            if(!sourceAge.isEmpty())v.put("vw_report_sync",sourceAge);
            store.reading(VwOdometer.STORAGE,v);
            if(mqtt!=null)mqtt.chargingField(VwOdometer.KEY,v);
        }catch(Exception ignored){}
    }
    void saveMetric(String metric,double value){
        if("odometer_km".equals(metric))return;
        try{
            JSONObject v=VehicleTelemetry.reading(value,System.currentTimeMillis());store.reading(metric,v);
            if(mqtt!=null){mqtt.telemetry(metric,v);if(VehicleTelemetry.index(metric)>=0)mqtt.publish("telemetry/last_update",v.getString("read_at"),true);}
        }catch(Exception ignored){}
    }
    long lastChargingPublish=0;
    String lastChargingSignature="";
    void saveChargingReading(VwChargingReading.Result r){
        if(!r.recognized)return;
        long now=System.currentTimeMillis();
        String signature=Arrays.asList(r.status,r.mode,r.active,r.power,r.speed,r.remaining,r.battery,r.range).toString();
        if(signature.equals(lastChargingSignature)&&now-lastChargingPublish<5000)return;
        lastChargingSignature=signature;lastChargingPublish=now;
        if(r.battery!=null)saveMetric("battery_percent",r.battery);
        if(r.range!=null)saveMetric("range_km",r.range);
        Double[] values={r.power,r.speed,r.remaining};
        for(int i=0;i<values.length;i++)saveChargingField(VwChargingReading.KEYS[i],values[i],now);
        saveChargingField("charging_status",capitalize(r.status),now);
        saveChargingField("charging_mode",capitalize(r.mode),now);
        saveChargingField("charging_active",r.active==null?null:(r.active?"ON":"OFF"),now);
        if(mqtt!=null)mqtt.chargingLastUpdate(java.time.Instant.ofEpochMilli(now).toString());
    }
    void saveDashboardCharging(VwChargingReading.DashboardState r){
        if(!r.recognized)return;
        long now=System.currentTimeMillis();Boolean active=VwChargingReading.active(r.status);
        String old=store.reading("charging_active").optString("value","");
        saveChargingField("charging_status",capitalize(r.status),now);
        saveChargingField("charging_active",active==null?null:active?"ON":"OFF",now);
        if(Boolean.FALSE.equals(active)){
            saveChargingField("charging_power_kw",0,now);saveChargingField("charging_speed_kmh",0,now);
            saveChargingField("charging_remaining_min",VwChargingReading.targetReached(r.status)?0:null,now);
        }else if(active==null||!"ON".equals(old)){
            // Never reuse readings from a previous charging session.
            for(String key:VwChargingReading.KEYS)saveChargingField(key,null,now);
        }
        if(mqtt!=null)mqtt.chargingLastUpdate(java.time.Instant.ofEpochMilli(now).toString());
        lastChargingSignature="";
    }
    void chargingDetailsUnavailable(boolean dashboardStateKnown){
        long now=System.currentTimeMillis();
        if(!dashboardStateKnown){
            saveChargingField("charging_status",null,now);saveChargingField("charging_active",null,now);
        }
        if(!dashboardStateKnown||!"OFF".equals(store.reading("charging_active").optString("value")))
            for(String key:VwChargingReading.KEYS)saveChargingField(key,null,now);
        if(mqtt!=null)mqtt.chargingLastUpdate(java.time.Instant.ofEpochMilli(now).toString());
        lastChargingSignature="";
    }
    static String capitalize(String s){return s==null||s.isEmpty()?s:Character.toUpperCase(s.charAt(0))+s.substring(1);}
    void saveChargingField(String metric,Object value,long now){
        try{
            JSONObject v=new JSONObject().put("timestamp",now).put("read_at",java.time.Instant.ofEpochMilli(now).toString());
            if(value!=null)v.put("value",value);
            store.reading(metric,v);if(mqtt!=null)mqtt.chargingField(metric,v);
        }catch(Exception ignored){}
    }
    void saveClimate(boolean on){
        try{
            JSONObject v=VehicleTelemetry.reading(on?1:0,System.currentTimeMillis());store.reading("climate",v);
            if(mqtt!=null)mqtt.climate(v);
        }catch(Exception ignored){}
    }
    void copyUiDetails(){
        AccessibilityNodeInfo r=root();if(r==null)return;
        try{
            if(authScreen(r)){Toast.makeText(this,"Login screens are excluded",Toast.LENGTH_SHORT).show();return;}
            try(VwAutoControls.Screen s=new VwAutoControls.Screen(r)){
                StringBuilder out=new StringBuilder("VW Bridge UI diagnostic · "+s.page+"\n");
                for(AccessibilityNodeInfo x:s.nodes){
                    String label=BridgeService.label(x),id=str(x.getViewIdResourceName()),cls=str(x.getClassName());
                    AccessibilityNodeInfo.RangeInfo range=x.getRangeInfo();
                    if(label.isEmpty()&&id.isEmpty()&&range==null&&!VwLocationAuto.map(s))continue;
                    Rect bounds=new Rect();x.getBoundsInScreen(bounds);
                    out.append(cls).append(" | ").append(id).append(" | ").append(label).append(" | click=").append(x.isClickable()).append(" enabled=").append(x.isEnabled()).append(" bounds=").append(bounds.flattenToString());
                    if(!str(x.getContentDescription()).equals(label)&&!str(x.getContentDescription()).isEmpty())out.append(" | desc=").append(str(x.getContentDescription()));
                    if(range!=null)out.append(" | range ").append(range.getMin()).append("..").append(range.getMax()).append(" current=").append(range.getCurrent());
                    out.append("\n");if(out.length()>15000)break;
                }
                android.content.ClipboardManager cm=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
                cm.setPrimaryClip(ClipData.newPlainText("VW UI diagnostic",out.toString()));
                Toast.makeText(this,"Copied. Review and remove personal info before sharing.",Toast.LENGTH_LONG).show();
            }
        }finally{r.recycle();}
    }
    boolean authScreen(AccessibilityNodeInfo r){
        ArrayDeque<AccessibilityNodeInfo> q=new ArrayDeque<>();q.add(AccessibilityNodeInfo.obtain(r));int n=0;boolean auth=false;
        while(!q.isEmpty()&&n++<MAX_NODES){AccessibilityNodeInfo x=q.removeFirst();if(x.isPassword())auth=true;String id=str(x.getViewIdResourceName()).toLowerCase(Locale.ROOT);if(x.isEditable()&&(id.contains("password")||id.contains("pin")||id.contains("email")))auth=true;
            if(!auth)for(int i=0;i<x.getChildCount()&&i<MAX_NODES;i++){AccessibilityNodeInfo ch=x.getChild(i);if(ch!=null)q.add(ch);}x.recycle();if(auth)break;
        }while(!q.isEmpty())q.removeFirst().recycle();return auth;
    }
    static String str(CharSequence s){return s==null?"":s.toString().trim();}
    static String label(AccessibilityNodeInfo x){String a=str(x.getText());return a.isEmpty()?str(x.getContentDescription()):a;}
    ArrayList<Candidate> collect(AccessibilityNodeInfo r,boolean read){
        ArrayList<Candidate> out=new ArrayList<>();ArrayDeque<AccessibilityNodeInfo> q=new ArrayDeque<>();q.add(AccessibilityNodeInfo.obtain(r));int n=0;
        while(!q.isEmpty()&&n++<MAX_NODES){
            AccessibilityNodeInfo x=q.removeFirst();
            String label=label(x),id=str(x.getViewIdResourceName()),cls=str(x.getClassName());
            if(x.isVisibleToUser()&&!x.isPassword()&&!x.isEditable()&&!label.isEmpty()&&label.length()<=200){
                if(read)out.add(new Candidate(label,id,cls,null,x));
                else if(!read&&!blockedLabel(label,id)){AccessibilityNodeInfo target=clickTarget(x);if(target!=null){Candidate c=new Candidate(label,id,cls,target,x);out.add(c);}}
            }
            for(int i=0;i<x.getChildCount()&&i<MAX_NODES;i++){AccessibilityNodeInfo ch=x.getChild(i);if(ch!=null)q.add(ch);}x.recycle();
        }while(!q.isEmpty())q.removeFirst().recycle();return out;
    }
    boolean blockedDataControl(String label){
        return label.toLowerCase(Locale.ROOT).matches(".*\\b(start|stop|activate|deactivate|enable|disable|confirm|bevestig|activeren|deactiveren|inschakelen|uitschakelen|starten|stoppen|anhalten|aktivieren|deaktivieren)\\b.*");
    }
    boolean blockedLabel(String label,String id){String v=(label+" "+id).toLowerCase(Locale.ROOT);return v.matches(".*(\\b(?:unlock|lock|password|passcode|sign in|log in|login|pin code|ontgrendel|vergrendel|wachtwoord|inloggen|anmelden|entriegeln|verriegeln)\\b|unlock_|lock_|password_|login_).*");}
    AccessibilityNodeInfo clickTarget(AccessibilityNodeInfo x){
        AccessibilityNodeInfo parent=AccessibilityNodeInfo.obtain(x);
        for(int i=0;parent!=null&&i<6;i++){
            if(!Store.VW.equals(str(parent.getPackageName()))||parent.isPassword()||parent.isEditable()){parent.recycle();return null;}
            if(parent.isClickable()&&parent.isEnabled()&&parent.isVisibleToUser()){if(blockedLabel(label(parent),str(parent.getViewIdResourceName()))){parent.recycle();return null;}return parent;}
            AccessibilityNodeInfo next=parent.getParent();parent.recycle();parent=next;
        }if(parent!=null)parent.recycle();return null;
    }
    ArrayList<Candidate> matches(AccessibilityNodeInfo r,JSONObject s,boolean read){
        ArrayList<Candidate> all=collect(r,read),hits=new ArrayList<>();Set<String> targetKeys=new HashSet<>();
        for(Candidate c:all){
            boolean match=c.id.equals(s.optString("id"))&&c.cls.equals(s.optString("class"))&&(read? !c.id.isEmpty():c.label.equals(s.optString("label"))&&c.targetId.equals(s.optString("targetId"))&&c.targetClass.equals(s.optString("targetClass")));
            if(match&&targetKeys.add(c.key))hits.add(c);else c.close();
        }return hits;
    }
    void release(List<Candidate> list){for(Candidate c:list)c.close();}
    static final class Candidate{
        String label,id,cls,targetId,targetClass,key,path="",context="";Rect bounds;AccessibilityNodeInfo target;
        Candidate(String label,String id,String cls,AccessibilityNodeInfo target,AccessibilityNodeInfo source){this.label=label;this.id=id;this.cls=cls;this.target=target;
            targetId=target==null?"":str(target.getViewIdResourceName());targetClass=target==null?"":str(target.getClassName());
            bounds=new Rect();(target==null?source:target).getBoundsInScreen(bounds);key=bounds.flattenToString()+":"+targetId+":"+targetClass;
            if(target==null&&VehicleTelemetry.MEASURE.matcher(label.replace('\u00a0',' ').replace('\u202f',' ')).find()){path=nodePath(source);context=nodeContext(source);}
        }
        JSONObject selector(boolean read){JSONObject o=new JSONObject();try{o.put("type",read?"read":"click");o.put("id",id);o.put("class",cls);if(!read){o.put("label",label);o.put("targetId",targetId);o.put("targetClass",targetClass);}}catch(Exception ignored){}return o;}
        void close(){if(target!=null){target.recycle();target=null;}}
    }
    static final class Job{
        final String id,cmd;final long expiry;final boolean remote,scheduled;final int limit;final double temperature;boolean launched;long launchStarted;
        Job(String id,String cmd,long expiry,boolean remote,int limit,double temperature){this(id,cmd,expiry,remote,limit,temperature,false);}
        Job(String id,String cmd,long expiry,boolean remote,int limit,double temperature,boolean scheduled){
            if(scheduled&&(RefreshKind.forCommand(cmd)==null||remote))throw new IllegalArgumentException("Automatic jobs must be local read-only refreshes");
            this.id=id;this.cmd=cmd;this.expiry=expiry;this.remote=remote;this.limit=limit;this.temperature=temperature;this.scheduled=scheduled;
        }
    }
}
