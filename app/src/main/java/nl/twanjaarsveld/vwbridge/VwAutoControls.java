package nl.twanjaarsveld.vwbridge;

import android.os.Bundle;
import android.graphics.Rect;
import android.graphics.Path;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.accessibilityservice.GestureDescription;
import android.view.accessibility.AccessibilityWindowInfo;
import android.view.accessibility.AccessibilityNodeInfo;
import android.accessibilityservice.AccessibilityService;
import java.util.*;
import java.util.function.Predicate;

/** Guarded control of the screenshot-matched VW layout. Fails closed on ambiguous screens. */
final class VwAutoControls {
    final BridgeService service;
    final String command;
    final int limit;
    final double temperature;
    int phase=0, backs=0;
    VwOdometerFlow odometer;
    boolean clicked=false,tempAttempted=false;
    VwClimateSync climateSync;
    VwChargeLimitFlow chargeFlow=null;
    VwTemperatureFlow tempFlow=null;
    boolean tileClickTried=false,tileGestureTried=false;
    long climateReadyAt=0,climateAttemptAt=0;
    String climateReadyKey="",lastClimateDiagnostic="",lastClimatePage="";
    long tileClickAt=0,deadline,next;
    Double dataBattery=null,dataRange=null;
    boolean batteryClickTried=false,batteryTapTried=false,chargingClicked=false;
    boolean dashboardDataSaved,dashboardStateSaved,settingsClickTried,settingsTapTried;
    boolean reopeningChargingSheet;
    VwChargingReading.DashboardState dashboardChargingState;
    long settingsClickAt;
    long batteryClickAt=0;
    VwAutoControls(BridgeService service,String command,int limit,double temperature,long now){
        this.service=service;this.command=command;this.limit=limit;this.temperature=temperature;deadline=now+20000;next=now;
    }
    static final class Screen implements AutoCloseable{
        final List<AccessibilityNodeInfo> nodes=new ArrayList<>();
        final Set<String> labels=new LinkedHashSet<>();
        final VwPresetRules.Page page;
        final VwClimatePanel.Result climatePanel;
        final VwTapGeometry.Box frame;
        final int windowId;
        Screen(AccessibilityNodeInfo root){
            frame=bounds(root);windowId=root.getWindowId();
            ArrayDeque<AccessibilityNodeInfo> q=new ArrayDeque<>();q.add(AccessibilityNodeInfo.obtain(root));int count=0;
            while(!q.isEmpty()&&count++<BridgeService.MAX_NODES){
                AccessibilityNodeInfo n=q.removeFirst();
                for(int i=0;i<n.getChildCount()&&i<BridgeService.MAX_NODES;i++){AccessibilityNodeInfo c=n.getChild(i);if(c!=null)q.add(c);}
                if(n.isVisibleToUser()&&!n.isEditable()&&!n.isPassword()&&Store.VW.equals(BridgeService.str(n.getPackageName()))){
                    nodes.add(n);
                    label(labels,n.getText());label(labels,n.getContentDescription());
                    if(android.os.Build.VERSION.SDK_INT>=30)label(labels,n.getStateDescription());
                }else{n.recycle();}
            }
            while(!q.isEmpty())q.removeFirst().recycle();
            List<VwClimatePanel.Node> climateNodes=new ArrayList<>();
            for(AccessibilityNodeInfo n:nodes){
                String id=BridgeService.str(n.getViewIdResourceName());VwTapGeometry.Box b=bounds(n);
                climateNodes.add(new VwClimatePanel.Node(id,BridgeService.str(n.getText()),b,n.isEnabled()));
                climateNodes.add(new VwClimatePanel.Node(id,BridgeService.str(n.getContentDescription()),b,n.isEnabled()));
            }
            VwPresetRules.Page labelPage=VwPresetRules.page(labels);
            climatePanel=VwClimatePanel.read(frame,climateNodes,labelPage);
            // A conservation charging sheet can have no Start/Stop button. The
            // structural reader verifies its real sheet and SOC/range IDs in that case.
            page=climatePanel.confirmed?VwPresetRules.Page.CLIMATE:
                labelPage==VwPresetRules.Page.UNKNOWN&&chargingReading(labelPage).recognized?VwPresetRules.Page.CHARGING:labelPage;
        }
        static void label(Set<String> out,CharSequence value){String s=BridgeService.str(value);if(!s.isEmpty()&&s.length()<=300)out.add(s);}
        static boolean matches(AccessibilityNodeInfo n,Predicate<String> predicate){
            return predicate.test(BridgeService.str(n.getText()))||predicate.test(BridgeService.str(n.getContentDescription()));
        }
        static VwTapGeometry.Box bounds(AccessibilityNodeInfo node){
            Rect r=new Rect();node.getBoundsInScreen(r);return new VwTapGeometry.Box(r.left,r.top,r.right,r.bottom);
        }
        VwBatteryReading.Result batteryReading(){
            List<VwBatteryReading.Token> tokens=new ArrayList<>();
            for(AccessibilityNodeInfo n:nodes){
                VwTapGeometry.Box b=bounds(n);
                tokens.add(new VwBatteryReading.Token(BridgeService.str(n.getText()),b));
                tokens.add(new VwBatteryReading.Token(BridgeService.str(n.getContentDescription()),b));
                if(android.os.Build.VERSION.SDK_INT>=30)tokens.add(new VwBatteryReading.Token(BridgeService.str(n.getStateDescription()),b));
            }
            return VwBatteryReading.read(tokens,frame,page);
        }
        VwTapGeometry.Box batteryTileBox(){
            VwBatteryReading.Result r=batteryReading();
            if(!r.dashboard)return null;
            // This resource ID was reported by the real VW dashboard diagnostic.
            List<VwTapGeometry.Box> tiles=new ArrayList<>();
            for(AccessibilityNodeInfo n:nodes)if(BridgeService.str(n.getViewIdResourceName()).matches("(?:com\\.volkswagen\\.weconnect:id/)?rangeTile")){
                VwTapGeometry.Box b=bounds(n);if(VwBatteryReading.leftBox(b,frame))tiles.add(b);
            }
            if(tiles.size()==1)return tiles.get(0);
            return r.anchor;
        }
        VwChargingReading.Result chargingReading(){return chargingReading(page);}
        VwChargingReading.Result chargingReading(VwPresetRules.Page candidatePage){
            List<VwBatteryReading.Token> tokens=new ArrayList<>();
            VwTapGeometry.Box sheet=null;
            for(AccessibilityNodeInfo n:nodes){
                VwTapGeometry.Box b=bounds(n);
                String id=BridgeService.str(n.getViewIdResourceName());
                if("com.volkswagen.weconnect:id/design_bottom_sheet".equals(id))sheet=b;
                tokens.add(new VwBatteryReading.Token(BridgeService.str(n.getText()),b,id));
                tokens.add(new VwBatteryReading.Token(BridgeService.str(n.getContentDescription()),b,id));
                if(android.os.Build.VERSION.SDK_INT>=30)tokens.add(new VwBatteryReading.Token(BridgeService.str(n.getStateDescription()),b,id));
            }
            return VwChargingReading.read(tokens,frame,sheet,candidatePage);
        }
        VwChargingReading.DashboardState dashboardCharging(){
            if(!batteryReading().dashboard)return new VwChargingReading.DashboardState(false,null);
            // Only a unique rangeTile ID, not loosely inferred geometry, is accepted for state inference.
            VwTapGeometry.Box tile=null;
            List<VwBatteryReading.Token> tokens=new ArrayList<>();
            for(AccessibilityNodeInfo n:nodes){
                String id=BridgeService.str(n.getViewIdResourceName());VwTapGeometry.Box b=bounds(n);
                if(VwChargingReading.id(id,"rangeTile")){if(tile!=null)return new VwChargingReading.DashboardState(false,null);tile=b;}
                tokens.add(new VwBatteryReading.Token(BridgeService.str(n.getText()),b,id));
                tokens.add(new VwBatteryReading.Token(BridgeService.str(n.getContentDescription()),b,id));
                if(android.os.Build.VERSION.SDK_INT>=30)tokens.add(new VwBatteryReading.Token(BridgeService.str(n.getStateDescription()),b,id));
            }
            return VwChargingReading.dashboard(tokens,frame,tile);
        }
        RefreshKind.Route scheduledRoute(RefreshKind kind){
            boolean editor=page==VwPresetRules.Page.SETTINGS||chargeSaveVisible();
            boolean battery=chargingReading().recognized,climate=climatePanel.confirmed;
            boolean tile=kind==RefreshKind.BATTERY?batteryTileBox()!=null:airTileBox()!=null;
            return kind.route(editor,battery,climate,tile);
        }
        boolean safeScheduledRefresh(RefreshKind kind){return scheduledRoute(kind)!=RefreshKind.Route.WAIT;}
        VwTapGeometry.Box chargingActionBox(boolean start){
            VwChargingReading.Result r=chargingReading();
            if(!r.recognized||r.active==null||r.active==start)return null;
            List<VwTapGeometry.Box> matching=new ArrayList<>(),opposite=new ArrayList<>();
            for(AccessibilityNodeInfo n:nodes)if(n.isEnabled()){
                if(matches(n,t->VwChargingReading.action(t,start)))matching.add(bounds(n));
                if(matches(n,t->VwChargingReading.action(t,!start)))opposite.add(bounds(n));
            }
            if(VwChargingReading.actionBox(r,frame,opposite)!=null)return null;
            return VwChargingReading.actionBox(r,frame,matching);
        }
        boolean clickChargingAction(BridgeService service,boolean start){
            VwTapGeometry.Box anchor=chargingActionBox(start);if(anchor==null)return false;
            VwChargingReading.Result r=chargingReading();
            Map<String,AccessibilityNodeInfo> targets=new LinkedHashMap<>();
            try{
                for(AccessibilityNodeInfo n:nodes)if(n.isEnabled()&&matches(n,t->VwChargingReading.action(t,start))&&bounds(n).overlaps(anchor)){
                    AccessibilityNodeInfo target=service.clickTarget(n);if(target==null)continue;
                    VwTapGeometry.Box b=bounds(target);
                    if(!b.contains(anchor)||VwChargingReading.actionBox(r,frame,Collections.singletonList(b))==null){target.recycle();continue;}
                    String key=b.l+":"+b.t+":"+b.r+":"+b.b;
                    if(targets.containsKey(key))target.recycle();else targets.put(key,target);
                }
                return targets.size()==1&&targets.values().iterator().next().performAction(AccessibilityNodeInfo.ACTION_CLICK);
            }finally{for(AccessibilityNodeInfo n:targets.values())n.recycle();}
        }
        boolean clickBatteryTile(BridgeService service,VwTapGeometry.Box anchor){
            if(anchor==null||!batteryReading().dashboard)return false;
            Map<String,AccessibilityNodeInfo> targets=new LinkedHashMap<>();
            try{
                for(AccessibilityNodeInfo x:nodes)if(matches(x,t->VwBatteryReading.batteryAnchor(VwPresetRules.norm(t)))&&bounds(x).overlaps(anchor)){
                    AccessibilityNodeInfo target=service.clickTarget(x);if(target==null)continue;
                    VwTapGeometry.Box b=bounds(target);
                    if(!VwBatteryReading.leftBox(b,frame)||!b.contains(anchor)){target.recycle();continue;}
                    String key=b.l+":"+b.t+":"+b.r+":"+b.b;
                    if(targets.containsKey(key))target.recycle();else targets.put(key,target);
                }
                return targets.size()==1&&targets.values().iterator().next().performAction(AccessibilityNodeInfo.ACTION_CLICK);
            }finally{for(AccessibilityNodeInfo n:targets.values())n.recycle();}
        }
        VwTapGeometry.Box airTileBox(){
            boolean strict=page!=VwPresetRules.Page.DASHBOARD;
            if(strict&&(page!=VwPresetRules.Page.UNKNOWN||!VwPresetRules.climateDashboardLike(labels)))return null;
            List<VwTapGeometry.Box> air=new ArrayList<>(),battery=new ArrayList<>(),below=new ArrayList<>();
            for(AccessibilityNodeInfo x:nodes){
                VwTapGeometry.Box b=bounds(x);
                if(matches(x,VwPresetRules::airTile))air.add(b);
                if(matches(x,VwPresetRules::batteryAnchor))battery.add(b);
                if(matches(x,VwPresetRules::dashboardBelow))below.add(b);
            }
            VwTapGeometry.Box anchor=VwTapGeometry.climateTile(frame,air,battery,below,strict);
            if(anchor==null)return null;
            List<VwTapGeometry.Box> verified=new ArrayList<>();
            for(AccessibilityNodeInfo x:nodes){
                String id=BridgeService.str(x.getViewIdResourceName());
                if(!id.equals("climateTile")&&!id.equals(Store.VW+":id/climateTile"))continue;
                VwTapGeometry.Box b=bounds(x);
                if(VwTapGeometry.safeTileTarget(b,anchor,frame))verified.add(b);
            }
            return verified.size()==1?verified.get(0):anchor;
        }
        boolean clickClimateTile(BridgeService service,VwTapGeometry.Box anchor){
            if(anchor==null||(page!=VwPresetRules.Page.DASHBOARD&&page!=VwPresetRules.Page.UNKNOWN))return false;
            Map<String,AccessibilityNodeInfo> targets=new LinkedHashMap<>();
            try{
                for(AccessibilityNodeInfo x:nodes)if(matches(x,VwPresetRules::airTile)&&bounds(x).overlaps(anchor)){
                    AccessibilityNodeInfo target=service.clickTarget(x);if(target==null)continue;
                    VwTapGeometry.Box targetBox=bounds(target);
                    if(!VwTapGeometry.safeTileTarget(targetBox,anchor,frame)){target.recycle();continue;}
                    String key=targetBox.l+":"+targetBox.t+":"+targetBox.r+":"+targetBox.b;
                    if(targets.containsKey(key))target.recycle();else targets.put(key,target);
                }
                return targets.size()==1&&targets.values().iterator().next().performAction(AccessibilityNodeInfo.ACTION_CLICK);
            }finally{for(AccessibilityNodeInfo node:targets.values())node.recycle();}
        }
        String climateGeometrySummary(){
            StringBuilder details=new StringBuilder("Climate diagnostic: page=").append(page).append(" frame=").append(frame.w()).append("x").append(frame.h());
            int count=0;for(AccessibilityNodeInfo x:nodes)if(matches(x,VwPresetRules::airTile)){
                VwTapGeometry.Box b=bounds(x);details.append(" | tile ").append(b.l).append(",").append(b.t).append("-").append(b.r).append(",").append(b.b).append(" clickable=").append(x.isClickable());
                if(++count>=6)break;
            }
            return details.append(" | matching labels=").append(count).toString();
        }
        VwTapGeometry.Box climateActionBox(boolean start){
            return page==VwPresetRules.Page.CLIMATE?climatePanel.action(start):null;
        }
        boolean clickClimateAction(BridgeService service,boolean start){
            VwTapGeometry.Box anchor=climateActionBox(start);if(anchor==null||climatePanel.scope==null)return false;
            Map<String,AccessibilityNodeInfo> targets=new LinkedHashMap<>();
            try{
                for(AccessibilityNodeInfo x:nodes)if(x.isEnabled()&&matches(x,t->VwPresetRules.climateAction(t,start))&&bounds(x).overlaps(anchor)){
                    AccessibilityNodeInfo target=service.clickTarget(x);if(target==null)continue;
                    VwTapGeometry.Box b=bounds(target);
                    if(!climatePanel.scope.contains(b)||!b.contains(anchor)||VwTapGeometry.climateAction(frame,Collections.singletonList(b))==null){target.recycle();continue;}
                    String key=b.l+":"+b.t+":"+b.r+":"+b.b;
                    if(targets.containsKey(key))target.recycle();else targets.put(key,target);
                }
                return targets.size()==1&&targets.values().iterator().next().performAction(AccessibilityNodeInfo.ACTION_CLICK);
            }finally{for(AccessibilityNodeInfo n:targets.values())n.recycle();}
        }
        @Override public void close(){for(AccessibilityNodeInfo x:nodes)x.recycle();}
        boolean click(BridgeService service,Predicate<String> predicate){
            LinkedHashMap<String,AccessibilityNodeInfo> targets=new LinkedHashMap<>();
            try{
                for(AccessibilityNodeInfo x:nodes)if(matches(x,predicate)){
                    AccessibilityNodeInfo target=service.clickTarget(x);if(target==null)continue;
                    Rect b=new Rect();target.getBoundsInScreen(b);String key=b.flattenToString()+":"+BridgeService.str(target.getViewIdResourceName())+":"+BridgeService.str(target.getClassName());
                    if(targets.containsKey(key))target.recycle();else targets.put(key,target);
                }
                return targets.size()==1&&targets.values().iterator().next().performAction(AccessibilityNodeInfo.ACTION_CLICK);
            }finally{for(AccessibilityNodeInfo n:targets.values())n.recycle();}
        }
        boolean actionVisible(boolean start){return page==VwPresetRules.Page.CLIMATE&&climatePanel.visible(start);}
        VwTapGeometry.Box dashboardSettingsBox(){
            if(page!=VwPresetRules.Page.DASHBOARD||chargeSaveVisible())return null;
            List<VwTapGeometry.Box> candidates=new ArrayList<>();
            for(AccessibilityNodeInfo n:nodes)if(n.isEnabled()&&matches(n,t->VwPresetRules.dashboardNav(t,"settings")))candidates.add(bounds(n));
            return VwTapGeometry.dashboardSettings(frame,candidates);
        }
        boolean chargeSaveVisible(){return VwPresetRules.pendingChargeSave(labels);}
        VwTapGeometry.Box chargeSaveBox(){
            if(page!=VwPresetRules.Page.SETTINGS)return null;
            List<VwTapGeometry.Box> boxes=new ArrayList<>();
            for(AccessibilityNodeInfo x:nodes)if(x.isEnabled()&&matches(x,VwPresetRules::chargeSave))boxes.add(bounds(x));
            return VwTapGeometry.chargeSave(frame,boxes);
        }
        boolean clickChargeSave(BridgeService service, int desired){
            if(page!=VwPresetRules.Page.SETTINGS||!Objects.equals(readLimit(),desired))return false;
            VwTapGeometry.Box anchor=chargeSaveBox();if(anchor==null)return false;
            Map<String,AccessibilityNodeInfo> targets=new LinkedHashMap<>();
            try{
                for(AccessibilityNodeInfo x:nodes)if(x.isEnabled()&&matches(x,VwPresetRules::chargeSave)&&bounds(x).overlaps(anchor)){
                    AccessibilityNodeInfo target=service.clickTarget(x);if(target==null)continue;
                    VwTapGeometry.Box b=bounds(target);
                    if(!VwTapGeometry.chargeSaveBox(b,frame)||!b.contains(anchor)){target.recycle();continue;}
                    String key=b.l+":"+b.t+":"+b.r+":"+b.b;
                    if(targets.containsKey(key))target.recycle();else targets.put(key,target);
                }
                return targets.size()==1&&targets.values().iterator().next().performAction(AccessibilityNodeInfo.ACTION_CLICK);
            }finally{for(AccessibilityNodeInfo n:targets.values())n.recycle();}
        }
        AccessibilityNodeInfo slider(){
            if(page!=VwPresetRules.Page.SETTINGS)return null;
            List<AccessibilityNodeInfo> ranges=new ArrayList<>();
            for(AccessibilityNodeInfo x:nodes){
                AccessibilityNodeInfo.RangeInfo r=x.getRangeInfo();if(r==null||!x.isEnabled())continue;
                boolean action=false;for(AccessibilityNodeInfo.AccessibilityAction a:x.getActionList())if(a.getId()==AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.getId())action=true;
                if(action)ranges.add(x);
            }
            return ranges.size()==1?ranges.get(0):null;
        }
        Integer readLimit(){
            if(page!=VwPresetRules.Page.SETTINGS)return null;
            Integer value=VwPresetRules.currentLimit(labels);
            AccessibilityNodeInfo slider=slider();
            if(slider!=null){
                AccessibilityNodeInfo.RangeInfo range=slider.getRangeInfo();
                if(Math.abs(range.getMin()-50)<0.01&&Math.abs(range.getMax()-100)<0.01){
                    int n=Math.round(range.getCurrent());
                    if(VwPresetRules.limit(String.valueOf(n))>0&&Math.abs(range.getCurrent()-n)<0.51){
                        if(value!=null&&value!=n)return null;
                        return n;
                    }
                }
            }
            return value;
        }
        AccessibilityNodeInfo tempPicker(){
            if(page!=VwPresetRules.Page.CLIMATE)return null;
            List<AccessibilityNodeInfo> results=new ArrayList<>();
            for(AccessibilityNodeInfo x:nodes){
                AccessibilityNodeInfo.RangeInfo r=x.getRangeInfo();
                if(r==null||!x.isEnabled()||!VwPresetRules.tempRange(r.getMin(),r.getMax(),r.getCurrent()))continue;
                for(AccessibilityNodeInfo.AccessibilityAction a:x.getActionList())if(a.getId()==AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.getId()){results.add(x);break;}
            }
            return results.size()==1?results.get(0):null;
        }
        VwTemperatureWheel.Reading tempWheel(){
            if(page!=VwPresetRules.Page.CLIMATE)return null;
            List<VwTemperatureWheel.Label> labels=new ArrayList<>();
            VwTapGeometry.Box wheel=null;
            for(AccessibilityNodeInfo n:nodes){
                VwTapGeometry.Box b=bounds(n);
                if(VwTemperatureWheel.VIEW_ID.equals(BridgeService.str(n.getViewIdResourceName()))){
                    if(!n.isEnabled()||!b.valid())return null;
                    if(wheel!=null&&(wheel.l!=b.l||wheel.t!=b.t||wheel.r!=b.r||wheel.b!=b.b))return null;
                    wheel=b;
                }
                labels.add(new VwTemperatureWheel.Label(BridgeService.str(n.getText()),b));
                labels.add(new VwTemperatureWheel.Label(BridgeService.str(n.getContentDescription()),b));
            }
            return VwTemperatureWheel.read(frame,wheel,labels);
        }
        Double tempValue(){
            AccessibilityNodeInfo x=tempPicker();
            if(x!=null)return (double)x.getRangeInfo().getCurrent();
            VwTemperatureWheel.Reading wheel=tempWheel();
            return wheel==null?null:wheel.value;
        }
        void tempCapability(BridgeService service){
            AccessibilityNodeInfo x=tempPicker();
            if(x!=null){
                AccessibilityNodeInfo.RangeInfo r=x.getRangeInfo();
                if(!service.store.observedTempRange()||service.store.tempMin()!=r.getMin()||service.store.tempMax()!=r.getMax())service.store.tempRange(r.getMin(),r.getMax());
            }
            Double value=tempValue();if(value==null)return;
            org.json.JSONObject prior=service.store.reading("climate_target_c");
            if(prior.optDouble("value",Double.NaN)!=value||System.currentTimeMillis()-prior.optLong("timestamp")>15000)service.saveMetric("climate_target_c",value);
        }
        Boolean climateState(){
            if(page==VwPresetRules.Page.CLIMATE)return climatePanel.state();
            // Match state only within the actual climate tile (including Dutch).
            // The visible status text is preferred over a potentially stale spoken summary.
            VwTapGeometry.Box tile=airTileBox();
            if(tile!=null){
                List<String> visible=new ArrayList<>(),semantic=new ArrayList<>();
                for(AccessibilityNodeInfo n:nodes)if(tile.contains(bounds(n))){
                    visible.add(BridgeService.str(n.getText()));
                    semantic.add(BridgeService.str(n.getContentDescription()));
                    if(android.os.Build.VERSION.SDK_INT>=30)semantic.add(BridgeService.str(n.getStateDescription()));
                }
                return VwClimateSync.tileState(visible,semantic);
            }
            return null;
        }
    }
    // A real tap derived from a current accessible widget, not a hard-coded screen coordinate.
    // Re-check the active VW screen and reject any window covering the point.
    boolean dispatchValidatedTap(boolean tile,boolean desired){return dispatchValidatedTap(tile,desired,false);}
    boolean dispatchValidatedTap(boolean tile,boolean desired,boolean battery){return dispatchValidatedTap(tile,desired,battery,false);}
    boolean dispatchValidatedTap(boolean tile,boolean desired,boolean battery,boolean save){return dispatchValidatedTap(tile,desired,battery,save,false);}
    boolean dispatchValidatedTap(boolean tile,boolean desired,boolean battery,boolean save,boolean charging){return dispatchValidatedTap(tile,desired,battery,save,charging,false);}
    boolean dispatchValidatedTap(boolean tile,boolean desired,boolean battery,boolean save,boolean charging,boolean settings){
        if(service.locked()||service.running==null||service.autoRun!=this)return false;
        AccessibilityServiceInfo info=service.getServiceInfo();
        if(info==null||(info.getCapabilities()&AccessibilityServiceInfo.CAPABILITY_CAN_PERFORM_GESTURES)==0){
            service.store.log("Tap capability unavailable: turn VW Bridge Accessibility off and on");return false;
        }
        AccessibilityNodeInfo root=service.root();if(root==null)return false;
        try(Screen live=new Screen(root)){
            if(service.authScreen(root))return false;
            VwTapGeometry.Box b=settings?live.dashboardSettingsBox():charging?live.chargingActionBox(desired):save?live.chargeSaveBox():battery?live.batteryTileBox():tile?live.airTileBox():live.climateActionBox(desired);
            if(b==null)return false;
            if(save&&(!"charge_limit".equals(command)||chargeFlow==null||chargeFlow.stage!=VwChargeLimitFlow.Stage.DRAFT||!Objects.equals(live.readLimit(),limit)))return false;
            if(charging&&(!command.equals(desired?"charging_start":"charging_stop")||chargingClicked))return false;
            if(settings&&!(command.equals("charge_limit")||command.equals("charge_limit_read")))return false;
            if(!settings&&!charging&&!save&&!battery&&!tile&&(!command.equals(desired?"climate_start":"climate_stop")||clicked||live.actionVisible(true)==live.actionVisible(false)))return false;
            float x=(float)b.x(),y=(float)b.y();
            List<AccessibilityWindowInfo> windows=service.getWindows();
            if(windows!=null&&!windows.isEmpty()){
                int layer=Integer.MIN_VALUE;
                try{
                    for(AccessibilityWindowInfo w:windows)if(w.getId()==live.windowId)layer=w.getLayer();
                    if(layer!=Integer.MIN_VALUE)for(AccessibilityWindowInfo w:windows){
                        if(w.getId()==live.windowId||w.getLayer()<=layer)continue;
                        Rect cover=new Rect();w.getBoundsInScreen(cover);
                        if(cover.contains((int)x,(int)y)){service.store.log("VW tap blocked by another window");return false;}
                    }
                }finally{for(AccessibilityWindowInfo w:windows)w.recycle();}
            }
            if(service.locked()||service.autoRun!=this)return false;
            Path path=new Path();path.moveTo(x,y);
            GestureDescription gesture=new GestureDescription.Builder().addStroke(new GestureDescription.StrokeDescription(path,0,85)).build();
            return service.dispatchGesture(gesture,new AccessibilityService.GestureResultCallback(){
                @Override public void onCompleted(GestureDescription ignored){if(service.autoRun==VwAutoControls.this)service.store.log(settings?"Settings row touch completed":charging?"Charging action touch completed":save?"Charging limit Save touch completed":battery?"Battery tile touch completed":tile?"Climate tile touch completed":"Climate action touch completed");}
                @Override public void onCancelled(GestureDescription ignored){
                    if(service.autoRun==VwAutoControls.this)service.finish("failed","Android cancelled the VW touch; no retry");
                }
            },service.h);
        }catch(Exception e){service.store.log("VW touch unavailable: "+e.getClass().getSimpleName());return false;}
        finally{root.recycle();}
    }
    boolean swipeTemperature(double expected,VwTemperatureFlow.Plan plan){
        if(service.locked()||service.running==null||service.autoRun!=this||!"climate_temperature".equals(command)||plan.action!=VwTemperatureFlow.Action.SWIPE)return false;
        AccessibilityServiceInfo info=service.getServiceInfo();
        if(info==null||(info.getCapabilities()&AccessibilityServiceInfo.CAPABILITY_CAN_PERFORM_GESTURES)==0)return false;
        AccessibilityNodeInfo root=service.root();if(root==null)return false;
        try(Screen live=new Screen(root)){
            if(service.authScreen(root))return false;
            VwTemperatureWheel.Reading reading=live.tempWheel();
            if(reading==null||Math.abs(reading.value-expected)>.01)return false;
            VwTapGeometry.Box b=reading.wheel;
            // Increasing numbers are on the right, so drag the ruler to the left.
            int drag=(reading.ascending?-1:1)*plan.direction;
            float distance=(float)(b.w()*plan.fraction);
            float x1=(float)b.x()-drag*distance/2,x2=(float)b.x()+drag*distance/2;
            float y=(float)(b.t+b.h()*plan.yFraction);
            if(!b.containsPoint(x1,y)||!b.containsPoint(x2,y))return false;
            List<AccessibilityWindowInfo> windows=service.getWindows();
            if(windows!=null&&!windows.isEmpty()){
                int layer=Integer.MIN_VALUE;
                try{
                    for(AccessibilityWindowInfo w:windows)if(w.getId()==live.windowId)layer=w.getLayer();
                    if(layer!=Integer.MIN_VALUE)for(AccessibilityWindowInfo w:windows){
                        if(w.getId()==live.windowId||w.getLayer()<=layer)continue;
                        Rect cover=new Rect();w.getBoundsInScreen(cover);
                        if(cover.top<=y&&cover.bottom>y&&cover.left<=Math.max(x1,x2)&&cover.right>=Math.min(x1,x2))return false;
                    }
                }finally{for(AccessibilityWindowInfo w:windows)w.recycle();}
            }
            if(service.locked()||service.autoRun!=this)return false;
            Path path=new Path();path.moveTo(x1,y);path.lineTo(x2,y);
            GestureDescription gesture=new GestureDescription.Builder().addStroke(new GestureDescription.StrokeDescription(path,0,420)).build();
            return service.dispatchGesture(gesture,new AccessibilityService.GestureResultCallback(){
                @Override public void onCancelled(GestureDescription ignored){if(service.autoRun==VwAutoControls.this)service.finish("failed","Android cancelled temperature swipe");}
            },service.h);
        }catch(Exception e){service.store.log("Temperature swipe unavailable: "+e.getClass().getSimpleName());return false;}
        finally{root.recycle();}
    }
    boolean clickCurrentClimateAction(boolean start){
        if(service.locked()||service.running==null||service.autoRun!=this||clicked||!command.equals(start?"climate_start":"climate_stop"))return false;
        AccessibilityNodeInfo root=service.root();if(root==null)return false;
        try(Screen live=new Screen(root)){return !service.authScreen(root)&&live.clickClimateAction(service,start);}
        finally{root.recycle();}
    }
    boolean clickCurrentChargingAction(boolean start){
        if(service.locked()||service.running==null||service.autoRun!=this||chargingClicked||!command.equals(start?"charging_start":"charging_stop"))return false;
        AccessibilityNodeInfo root=service.root();if(root==null)return false;
        try(Screen live=new Screen(root)){return !service.authScreen(root)&&live.clickChargingAction(service,start);}
        finally{root.recycle();}
    }
    boolean clickCurrentChargeSave(){
        if(service.locked()||service.running==null||service.autoRun!=this||chargeFlow==null||chargeFlow.stage!=VwChargeLimitFlow.Stage.DRAFT)return false;
        AccessibilityNodeInfo root=service.root();if(root==null)return false;
        try(Screen live=new Screen(root)){
            return !service.authScreen(root)&&live.clickChargeSave(service,limit);
        }finally{root.recycle();}
    }
    boolean openSettings(Screen s,long now){
        if(!settingsClickTried){
            settingsClickTried=true;
            if(s.click(service,t->VwPresetRules.dashboardNav(t,"settings"))){settingsClickAt=now;advance(now);service.store.log("Opened vehicle Settings; checking screen");return true;}
        }
        if(!settingsTapTried&&(settingsClickAt==0||now-settingsClickAt>=2500)&&s.dashboardSettingsBox()!=null){
            settingsTapTried=true;
            if(dispatchValidatedTap(false,false,false,false,false,true)){advance(now);service.store.log("Opened Settings with guarded row touch; checking screen");return true;}
        }
        return false;
    }
    void advance(long now){next=now+1000;deadline=now+20000;}
    void fail(String why){service.finish("failed",why+" · Open VW dashboard / inspect controls if needed");}
    void back(long now){
        if(backs++>=2||!service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)){fail("Could not return from known Volkswagen screen");return;}
        phase=1;advance(now);
    }
    void tick(AccessibilityNodeInfo root,long now){
        if(now<next)return;
        if(command.equals("odometer_read")){
            if(odometer==null)odometer=new VwOdometerFlow(this,now);
            odometer.tick(root,now);return;
        }
        try(Screen s=new Screen(root)){
            boolean temp=command.equals("climate_temperature"), climateRead=command.equals("climate_read");
            boolean scheduled=service.running!=null&&service.running.scheduled;
            if(scheduled){
                // Only close a positively recognized opposite read-only popup, and at most once.
                // Never navigate out of Settings, login or unknown screens.
                if(s.page==VwPresetRules.Page.SETTINGS||s.chargeSaveVisible()){
                    service.finish("cancelled","Automatic refresh skipped: Volkswagen Settings open");return;
                }
                RefreshKind.Route route=s.scheduledRoute(RefreshKind.forCommand(command));
                if(route==RefreshKind.Route.CLOSE_OTHER){
                    if(backs==0){back(now);return;}
                    if(now>=deadline)fail("Automatic refresh: popup did not close");
                    return;
                }
                if(route==RefreshKind.Route.WAIT){
                    if(now>=deadline)fail("Automatic refresh: recognized popup or dashboard unavailable");return;
                }
            }
            boolean climate=command.equals("climate_start")||command.equals("climate_stop")||temp||climateRead;
            if(s.page==VwPresetRules.Page.CLIMATE&&!temp)s.tempCapability(service);
            boolean desired=command.equals("climate_start");
            if(climate&&phase==2&&!clicked){
                String current=s.page+" / "+s.climatePanel.summary();
                if(!current.equals(lastClimatePage)){lastClimatePage=current;service.store.log("VW climate navigation: "+current);}
            }
            boolean data=command.equals("vehicle_data")||command.equals("battery_range_read");
            boolean read=command.equals("charge_limit_read");
            if(clicked){
                Boolean state=s.climateState();
                VwTapGeometry.Box tile=s.airTileBox();
                VwClimateSync.Action action=climateSync.next(now,state,tile!=null,s.climatePanel.confirmed);
                if(action==VwClimateSync.Action.CONFIRMED){
                    service.saveClimate(state);service.finish("ui_state_verified","Volkswagen displays climate "+(state?"On":"Off")+"; MQTT state updated");return;
                }
                if(action==VwClimateSync.Action.REOPEN){
                    // Read-only navigation, never repeat the Start/Stop command.
                    if(dispatchValidatedTap(true,desired)){
                        service.store.log("Climate confirmation: reopened Volkswagen climate popup for a fresh read");
                    }else service.store.log("Climate confirmation: dashboard tile touch unavailable; continuing to observe");
                    next=now+1200;return;
                }
                if(action==VwClimateSync.Action.CLOSE_STALE){
                    if(service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK))
                        service.store.log("Climate confirmation: closing stale climate popup before a fresh read");
                    next=now+1200;return;
                }
                if(action==VwClimateSync.Action.TIMEOUT){
                    if(state!=null)service.saveClimate(state);
                    service.finish("ui_actions_completed_unverified",state==null?"Climate command sent; Volkswagen state not readable":"Climate command sent; Volkswagen still displays "+(state?"On":"Off")+"; actual state synced");return;
                }
                next=now+700;return;
            }
            if(tempAttempted){
                Double value=s.tempValue();if(value!=null&&Math.abs(value-temperature)<0.01){
                    service.saveMetric("climate_target_c",temperature);service.finish("ui_state_verified","Volkswagen climate target "+temperature+" °C");return;
                }
                if(now>=deadline)service.finish("failed","Climate target not confirmed; no second attempt");return;
            }
            if(chargeFlow!=null){
                Integer actual=s.readLimit();
                VwChargeLimitFlow.Action action=chargeFlow.next(s.page,actual,s.chargeSaveVisible(),s.chargeSaveBox()!=null,now);
                if(action==VwChargeLimitFlow.Action.SAVE){
                    // Confirm requested draft and current header button before tapping.
                    // If gesture dispatch is not accepted, try a bounded accessibility click.
                    // Once either accepts the action, never submit Save a second time.
                    if(dispatchValidatedTap(false,false,false,true)||clickCurrentChargeSave()){
                        chargeFlow.submitted(now);settingsClickTried=false;settingsTapTried=false;settingsClickAt=0;advance(now);deadline=now+35000;
                        service.store.log("VW charging limit "+limit+"%: Save pressed; verifying stored value");return;
                    }
                    service.finish("failed","Save button could not be activated; limit not confirmed");return;
                }
                if(action==VwChargeLimitFlow.Action.REOPEN){
                    if(openSettings(s,now)){
                        chargeFlow.reopening();advance(now);
                        service.store.log("Reopened Settings to verify saved charging limit");return;
                    }
                }
                if(chargeFlow.stage==VwChargeLimitFlow.Stage.REOPENING&&s.page==VwPresetRules.Page.DASHBOARD&&!settingsTapTried){
                    if(openSettings(s,now))return;
                }
                if(action==VwChargeLimitFlow.Action.VERIFIED){
                    service.saveMetric("charge_limit_percent",actual.doubleValue());
                    service.finish("ui_state_verified","Saved charging limit verified in VW: "+actual+"%");return;
                }
                if(action==VwChargeLimitFlow.Action.FAILED){
                    service.finish("failed","Volkswagen displays "+actual+"% after Save, not requested "+limit+"%");return;
                }
                if(now>=deadline){service.finish("failed",chargeFlow.timeout()+"; no second Save");}
                return;
            }
            if(climate&&s.page==VwPresetRules.Page.CLIMATE){
                if(climateRead){
                    Boolean state=s.climateState();if(state!=null){service.saveClimate(state);service.finish("status_read","Climate "+(state?"On":"Off")+(s.tempValue()!=null?"; target "+s.tempValue()+" °C":"; temperature not readable"));return;}
                    if(now>=deadline)fail("Climate state not readable");return;
                }
                if(temp){
                    AccessibilityNodeInfo picker=s.tempPicker();
                    if(picker!=null&&tempFlow==null){
                        AccessibilityNodeInfo.RangeInfo range=picker.getRangeInfo();
                        if(temperature<range.getMin()||temperature>range.getMax()){fail("Temperature outside VW picker range");return;}
                        if(Math.abs(range.getCurrent()-temperature)<0.01){service.saveMetric("climate_target_c",temperature);service.finish("ui_state_verified","Climate target already "+temperature+" °C");return;}
                        Bundle args=new Bundle();args.putFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE,(float)temperature);
                        if(picker.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.getId(),args)){tempAttempted=true;advance(now);return;}
                        // If VW refuses the range action, try the verified wheel if exposed.
                    }
                    VwTemperatureWheel.Reading wheel=s.tempWheel();
                    if(wheel!=null){
                        if(tempFlow==null)tempFlow=new VwTemperatureFlow(temperature);
                        VwTemperatureFlow.Plan plan=tempFlow.next(wheel.value,now);
                        if(plan.action==VwTemperatureFlow.Action.VERIFIED){
                            service.saveMetric("climate_target_c",wheel.value);service.finish("ui_state_verified","Volkswagen climate target "+wheel.value+" °C");return;
                        }
                        if(plan.action==VwTemperatureFlow.Action.FAILED){
                            service.saveMetric("climate_target_c",wheel.value);service.finish("failed","Temperature wheel stopped at "+wheel.value+" °C; "+temperature+" °C not confirmed");return;
                        }
                        if(plan.action==VwTemperatureFlow.Action.SWIPE){
                            if(swipeTemperature(wheel.value,plan)){
                                tempFlow.sent(wheel.value,plan,now);next=now+1200;deadline=now+12000;
                                service.store.log("VW temperature wheel: "+wheel.value+" °C → requested "+temperature+" °C; checking readback");return;
                            }
                            if(now>=deadline)fail("VW temperature swipe blocked or unavailable");return;
                        }
                    }
                    if(now>=deadline)fail("Climate temperature wheel or its current value not accessible");return;
                }
                // Wait for the specific climate CTA to be enabled and stable, then
                // submit one actual touch; a refused dispatch can be tried again.
                String diagnostic=s.climatePanel.summary();
                if(!diagnostic.equals(lastClimateDiagnostic)){lastClimateDiagnostic=diagnostic;service.store.log("VW climate popup: "+diagnostic);}
                Boolean state=s.climatePanel.state();
                if(state!=null&&state==desired){
                    service.saveClimate(desired);service.finish("ui_state_verified","Volkswagen already displays climate "+(desired?"On":"Off"));return;
                }
                if(now>=deadline){fail("Climate popup open but "+(desired?"Start":"Stop")+" not activated ("+diagnostic+")");return;}
                VwTapGeometry.Box button=s.climateActionBox(desired);
                if(button!=null){
                    String key=button.l+":"+button.t+":"+button.r+":"+button.b;
                    if(!key.equals(climateReadyKey)){climateReadyKey=key;climateReadyAt=now;return;}
                    if(now-climateReadyAt>=850&&now-climateAttemptAt>=1500){
                        climateAttemptAt=now;
                        if(dispatchValidatedTap(false,desired)){
                            clicked=true;climateSync=new VwClimateSync(desired,now);advance(now);deadline=now+60000;
                            service.store.log("VW climate "+(desired?"Start":"Stop")+" touch sent at "+(int)button.x()+","+(int)button.y()+"; waiting for VW confirmation");return;
                        }
                        if(clickCurrentClimateAction(desired)){
                            clicked=true;climateSync=new VwClimateSync(desired,now);advance(now);deadline=now+60000;
                            service.store.log("VW climate "+(desired?"Start":"Stop")+" accessibility click accepted; waiting for VW confirmation");return;
                        }
                        service.store.log("VW climate "+(desired?"Start":"Stop")+" dispatch refused; will recheck enabled CTA");
                    }
                }else{climateReadyKey="";climateReadyAt=0;}
                return;
            }
            boolean charging=command.equals("charging_start")||command.equals("charging_stop")||command.equals("charging_read");
            if(charging){
                boolean chargingRead=command.equals("charging_read"),startCharging=command.equals("charging_start");
                VwChargingReading.Result r=s.chargingReading();
                // Reopen a popup left over from a previous scheduled read so that
                // VW gets a new opportunity to render the current charging state.
                if(chargingRead&&scheduled&&r.recognized&&!batteryClickTried&&!batteryTapTried&&backs==0){
                    reopeningChargingSheet=true;
                    service.store.log("Automatic charging refresh: reopening previous battery popup");
                    back(now);return;
                }
                if(reopeningChargingSheet){
                    if(r.recognized){if(now>=deadline)fail("Previous charging popup did not close");return;}
                    reopeningChargingSheet=false;
                }
                if(r.recognized){
                    if(chargingRead)r=r.withDashboardFallback(dashboardChargingState);
                    service.saveChargingReading(r);
                    if(chargingRead){
                        service.finish("status_read",r.summary());return;
                    }
                    if(r.active!=null&&r.active==startCharging){
                        service.finish("ui_state_verified","Volkswagen displays "+r.status);return;
                    }
                    if(chargingClicked){
                        if(now>=deadline)service.finish("ui_actions_completed_unverified","Charging action pressed once; requested state not yet confirmed");return;
                    }
                    if(startCharging&&"connect charging cable".equals(r.status)){fail("Connect charging cable first");return;}
                    if(r.active!=null&&s.chargingActionBox(startCharging)!=null){
                        if(dispatchValidatedTap(false,startCharging,false,false,true)||clickCurrentChargingAction(startCharging)){
                            chargingClicked=true;batteryClickTried=false;batteryTapTried=false;batteryClickAt=0;
                            advance(now);deadline=now+45000;
                            service.store.log("VW charging "+(startCharging?"Start":"Stop")+" pressed once; checking actual state");return;
                        }
                        fail("Charging action could not be activated");return;
                    }
                    if(now>=deadline)fail("Charging status or enabled Start/Stop not uniquely readable");return;
                }
                if(chargingRead&&!dashboardDataSaved){
                    VwBatteryReading.Result dashboard=s.batteryReading();
                    if(dashboard.dashboard){
                        VwChargingReading.DashboardState dashboardState=s.dashboardCharging();
                        dashboardChargingState=dashboardState;dashboardStateSaved=dashboardState.status!=null;service.saveDashboardCharging(dashboardState);
                        if(dashboard.battery!=null){service.saveMetric("battery_percent",dashboard.battery);dataBattery=dashboard.battery;}
                        if(dashboard.range!=null){service.saveMetric("range_km",dashboard.range);dataRange=dashboard.range;}
                        Boolean climateState=s.climateState();if(climateState!=null)service.saveClimate(climateState);
                        dashboardDataSaved=dashboard.battery!=null||dashboard.range!=null;
                        if(dashboardDataSaved)service.store.log("Published dashboard battery/range before checking charging details");
                    }
                }
                VwTapGeometry.Box anchor=s.batteryTileBox();
                if(anchor!=null&&!batteryClickTried){
                    batteryClickTried=true;
                    if(s.clickBatteryTile(service,anchor)){
                        batteryClickAt=now;advance(now);service.store.log("Opened charging popup; checking state");return;
                    }
                }
                if(anchor!=null&&!batteryTapTried&&(batteryClickAt==0||now-batteryClickAt>=2500)){
                    batteryTapTried=true;
                    if(dispatchValidatedTap(true,false,true)){
                        advance(now);service.store.log("Opened charging popup with guarded battery tile touch");return;
                    }
                }
                // A scheduled read may only inspect the dashboard / open the battery
                // sheet. It must not navigate away from another VW screen or any editor.
                if(chargingRead&&service.running!=null&&service.running.scheduled){
                    if(s.page==VwPresetRules.Page.CLIMATE||s.page==VwPresetRules.Page.SETTINGS){
                        service.finish("cancelled","Automatic refresh skipped: another Volkswagen screen is open");return;
                    }
                    if(now>=deadline){if(dashboardDataSaved){service.chargingDetailsUnavailable(dashboardStateSaved);service.finish("vehicle_data_read","Dashboard battery/range synced; charging details not recognized");}else fail("Automatic refresh: charging popup not recognized");}
                    return;
                }
                // Back only from normal known pages, not an unsaved Settings editor.
                if(!chargingClicked&&phase!=1&&(s.page==VwPresetRules.Page.CLIMATE||(s.page==VwPresetRules.Page.SETTINGS&&!s.chargeSaveVisible()))){back(now);return;}
                if(now>=deadline){if(chargingRead&&dashboardDataSaved){service.chargingDetailsUnavailable(dashboardStateSaved);service.finish("vehicle_data_read","Dashboard battery/range synced; charging details not recognized");}else fail(chargingClicked?"Charging action pressed, but the new state could not be read":"Charging popup not recognized; inspect VW controls");}return;
            }
            if(!climate&&!data&&s.page==VwPresetRules.Page.SETTINGS){
                // Do not save unrelated edits already pending when the command starts.
                if(s.chargeSaveVisible()){
                    service.finish("failed","Volkswagen Settings has unsaved changes; save or cancel them manually first");return;
                }
                Integer current=s.readLimit();
                if(read){
                    if(current!=null){service.saveMetric("charge_limit_percent",current.doubleValue());service.finish("status_read","Volkswagen displays charging limit "+current+"%");return;}
                    if(now>=deadline)fail("Charging limit value unavailable");return;
                }
                if(current!=null&&current==limit){service.saveMetric("charge_limit_percent",current.doubleValue());service.finish("ui_state_verified","Charging limit already "+limit+"%");return;}
                AccessibilityNodeInfo slider=s.slider();
                if(slider!=null){
                    AccessibilityNodeInfo.RangeInfo r=slider.getRangeInfo();
                    Float p=VwPresetRules.progress(r.getMin(),r.getMax(),r.getCurrent(),current,limit);
                    if(p!=null){
                        Bundle args=new Bundle();args.putFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE,p);
                        if(slider.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.getId(),args)){
                            chargeFlow=new VwChargeLimitFlow(limit);advance(now);service.store.log("VW charging limit slider set; waiting for requested value and Save button");return;
                        }
                        fail("VW refused the accessible slider action");return;
                    }
                }
                if(now>=deadline)fail("Charging limit slider not uniquely accessible or scale unverified; use UI details");return;
            }
            if(data){
                VwChargingReading.Result c=s.chargingReading();
                if(c.recognized)service.saveChargingReading(c);
                VwBatteryReading.Result r=s.batteryReading();
                if(r.recognized()){
                    if(r.dashboard)service.saveDashboardCharging(s.dashboardCharging());
                    if(r.battery!=null){dataBattery=r.battery;service.saveMetric("battery_percent",r.battery);}
                    if(r.range!=null){dataRange=r.range;service.saveMetric("range_km",r.range);}
                    Boolean state=s.climateState();if(state!=null)service.saveClimate(state);
                    if(dataBattery!=null&&dataRange!=null){
                        service.finish("vehicle_data_read","Battery "+VehicleTelemetry.displayWhole(dataBattery)+"% · Range "+VehicleTelemetry.displayWhole(dataRange)+" km read from Volkswagen");return;
                    }
                    // If the dashboard omits a value, open ONLY the verified battery card.
                    // Never press any Start/Stop or charging control in the details sheet.
                    if(r.dashboard&&r.anchor!=null&&!batteryClickTried){
                        batteryClickTried=true;
                        if(s.clickBatteryTile(service,r.anchor)){batteryClickAt=now;advance(now);service.store.log("Opened battery details (read only); checking values");return;}
                    }
                    if(r.dashboard&&r.anchor!=null&&!batteryTapTried&&(batteryClickAt==0||now-batteryClickAt>=2500)){
                        batteryTapTried=true;
                        if(dispatchValidatedTap(true,false,true)){advance(now);service.store.log("Opened battery tile with guarded touch (read only)");return;}
                    }
                    if(now>=deadline){service.store.log("Battery diagnostic: "+r.summary());service.finish(dataBattery!=null||dataRange!=null?"vehicle_data_read":"failed","Battery/range incomplete: "+r.summary());}
                    return;
                }
                if(now>=deadline){service.store.log("Battery diagnostic: "+r.summary());fail("VW battery dashboard not recognized");return;}
            }
            if(s.page==VwPresetRules.Page.DASHBOARD||(climate&&s.page==VwPresetRules.Page.UNKNOWN&&s.airTileBox()!=null)){
                if(data)return;
                if(climate){
                    VwTapGeometry.Box anchor=s.airTileBox();
                    if(anchor!=null&&!tileClickTried){
                        tileClickTried=true;
                        if(s.clickClimateTile(service,anchor)){
                            tileClickAt=now;phase=2;advance(now);
                            service.store.log("Air Conditioning tile accessibility click; checking popup");return;
                        }
                        service.store.log("Climate tile has no effective accessible click; using touch fallback");
                    }
                    // A click can report success without navigating. Only retry as a touch if
                    // the very same recognized dashboard is STILL visible after a short wait.
                    if(anchor!=null&&!tileGestureTried&&(tileClickAt==0||now-tileClickAt>=2500)){
                        tileGestureTried=true;
                        if(dispatchValidatedTap(true,desired)){
                            phase=2;advance(now);service.store.log("Air Conditioning tile: guarded touch at current widget bounds; checking popup");return;
                        }
                        fail("Climate tile touch unavailable; re-enable Accessibility if needed");return;
                    }
                    if(now>=deadline){service.store.log(s.climateGeometrySummary());fail(anchor==null?"Air Conditioning tile could not be located uniquely on dashboard":"Air Conditioning popup did not open after touch");}
                    return;
                }
                if(openSettings(s,now)){phase=2;return;}
                if(now>=deadline)fail(phase==2?"Expected destination did not open":"Dashboard control not uniquely accessible");return;
            }
            // Only navigate back from a recognized screen, never a login or unexpected dialog.
            if(!scheduled&&phase!=2&&(s.page==VwPresetRules.Page.CLIMATE||s.page==VwPresetRules.Page.CHARGING||s.page==VwPresetRules.Page.SETTINGS)){
                if(phase!=1){back(now);return;}
            }
            if(now>=deadline){if(climate)service.store.log(s.climateGeometrySummary());fail("Expected VW screen not recognized; no further actions");}
        }
    }
}
