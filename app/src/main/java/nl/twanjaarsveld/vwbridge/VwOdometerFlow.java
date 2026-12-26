package nl.twanjaarsveld.vwbridge;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.graphics.Rect;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import java.util.*;

/** Read-only navigation, using fresh VW accessibility nodes and bounded touches. */
final class VwOdometerFlow {
    static final String SERVICE="service_tab_navigation", VEHICLE="vehicle_tab_navigation";
    final VwAutoControls owner;
    final BridgeService service;
    long next,deadline,stageAt;
    String lastAction="";
    int attempts=0;
    boolean closedPopup,returnedBack,returning;
    Long value;
    VwOdometerFlow(VwAutoControls owner,long now){this.owner=owner;service=owner.service;deadline=now+28000;next=now;}
    static boolean heading(VwAutoControls.Screen s,java.util.function.Predicate<String> label){
        for(AccessibilityNodeInfo n:s.nodes)if(VwAutoControls.Screen.matches(n,label)&&VwAutoControls.Screen.bounds(n).y()<s.frame.t+s.frame.h()*.20)return true;
        return false;
    }
    static boolean report(VwAutoControls.Screen s){return heading(s,VwOdometer::title)&&!heading(s,VwOdometer::service);}
    static boolean servicePage(VwAutoControls.Screen s){return heading(s,VwOdometer::service);}
    static boolean safe(VwAutoControls.Screen s){
        if(s.page==VwPresetRules.Page.SETTINGS||s.chargeSaveVisible())return false;
        return report(s)||servicePage(s)||VwLocationAuto.sheet(s)||VwLocationAuto.map(s)
            ||(VwLocationAuto.tabs(s)&&(s.page==VwPresetRules.Page.DASHBOARD||s.batteryReading().dashboard));
    }
    void tick(AccessibilityNodeInfo root,long now){
        if(now<next)return;
        try(VwAutoControls.Screen s=new VwAutoControls.Screen(root)){
            if(service.authScreen(root)||service.locked()){finish("Volkswagen login or screen lock");return;}
            if(returning){
                if(s.batteryReading().dashboard||s.page==VwPresetRules.Page.DASHBOARD){finish("");return;}
                if(now>=deadline){finish("Could not return to vehicle dashboard");return;}
                if(report(s)||servicePage(s)){
                    AccessibilityNodeInfo v=VwLocationAuto.tab(s,VEHICLE);
                    if(v!=null){act(s,"return",Collections.singletonList(v),now);return;}
                    if(report(s)&&!returnedBack){returnedBack=true;service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);next=now+1200;}
                }
                return;
            }
            if(now>=deadline){
                if(report(s)||servicePage(s)){returning=true;deadline=now+7000;next=now;return;}
                finish("Total distance not found on Vehicle Health Report");return;
            }
            if(!safe(s)){next=now+600;return;}
            if(report(s)){
                List<VwOdometer.Token> tokens=new ArrayList<>();
                for(AccessibilityNodeInfo n:s.nodes){
                    VwTapGeometry.Box b=VwAutoControls.Screen.bounds(n);
                    tokens.add(new VwOdometer.Token(BridgeService.str(n.getText()),b));
                    tokens.add(new VwOdometer.Token(BridgeService.str(n.getContentDescription()),b));
                }
                value=VwOdometer.read(tokens,s.frame);
                if(value!=null){
                    service.saveOdometer(value,VwOdometer.sourceAge(s.labels));
                    returning=true;deadline=now+8000;next=now+500;
                    service.store.log("VW health report: total distance read "+value+" km");
                }else next=now+600;
                return;
            }
            if(VwLocationAuto.sheet(s)){
                if(!closedPopup){closedPopup=true;service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);}
                next=now+1200;return;
            }
            if(servicePage(s)){
                List<AccessibilityNodeInfo> rows=new ArrayList<>();
                for(AccessibilityNodeInfo n:s.nodes)if(n.isEnabled()&&VwAutoControls.Screen.matches(n,VwOdometer::entry))rows.add(n);
                act(s,"health report",rows,now);return;
            }
            AccessibilityNodeInfo tab=VwLocationAuto.tab(s,SERVICE);
            if(tab!=null)act(s,"service tab",Collections.singletonList(tab),now);
            else next=now+650;
        }
    }
    void finish(String detail){
        service.finish(value!=null?"vehicle_data_read":"failed",value!=null?"Odometer "+value+" km read from Volkswagen"+(detail.isEmpty()?"":" · "+detail):"No odometer reading; "+(detail.isEmpty()?"total distance not recognized":detail));
    }
    void act(VwAutoControls.Screen s,String action,List<AccessibilityNodeInfo> candidates,long now){
        if(!lastAction.equals(action)){lastAction=action;attempts=0;stageAt=now;}
        if(attempts>=2){next=now+700;return;}
        if(now-stageAt<2000&&attempts>0){next=now+500;return;}
        List<AccessibilityNodeInfo> valid=new ArrayList<>();
        for(AccessibilityNodeInfo n:candidates){VwTapGeometry.Box b=VwAutoControls.Screen.bounds(n);if(b.valid()&&s.frame.contains(b)&&b.h()<=s.frame.h()*.23)valid.add(n);}
        valid.sort(Comparator.comparingLong(n->VwAutoControls.Screen.bounds(n).area()));
        if(valid.isEmpty()){next=now+650;return;}
        AccessibilityNodeInfo anchor=valid.get(0);VwTapGeometry.Box box=VwAutoControls.Screen.bounds(anchor);
        for(AccessibilityNodeInfo n:valid)if(!VwAutoControls.Screen.bounds(n).overlaps(box)){next=now+650;return;}
        if(service.autoRun!=owner||service.locked())return;
        if(attempts++==0){
            AccessibilityNodeInfo target=service.clickTarget(anchor);
            if(target!=null)try{
                VwTapGeometry.Box b=VwAutoControls.Screen.bounds(target);
                if(b.contains(box)&&s.frame.contains(b)&&b.h()<=s.frame.h()*.23&&target.performAction(AccessibilityNodeInfo.ACTION_CLICK)){
                    stageAt=now;next=now+1200;service.store.log("VW odometer: opened "+action+"; verifying");return;
                }
            }finally{target.recycle();}
            // No accessible click: use the exact labelled node's current bounds.
        }
        float x=(float)box.x(),y=(float)box.y();
        List<AccessibilityWindowInfo> windows=service.getWindows();
        if(windows!=null)try{
            int layer=Integer.MIN_VALUE;for(AccessibilityWindowInfo w:windows)if(w.getId()==s.windowId)layer=w.getLayer();
            if(layer!=Integer.MIN_VALUE)for(AccessibilityWindowInfo w:windows){
                if(w.getId()==s.windowId||w.getLayer()<=layer)continue;
                Rect b=new Rect();w.getBoundsInScreen(b);if(b.contains((int)x,(int)y)){next=now+900;return;}
            }
        }finally{for(AccessibilityWindowInfo w:windows)w.recycle();}
        Path p=new Path();p.moveTo(x,y);
        if(service.autoRun==owner&&!service.locked())try{
            service.dispatchGesture(new GestureDescription.Builder().addStroke(new GestureDescription.StrokeDescription(p,0,85)).build(),null,service.h);
            service.store.log("VW odometer: guarded touch on "+action+"; verifying");
        }catch(Exception ignored){}
        stageAt=now;next=now+1300;
    }
}
