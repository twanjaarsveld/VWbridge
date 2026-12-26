package nl.twanjaarsveld.vwbridge;

import android.accessibilityservice.*;
import android.graphics.*;
import android.hardware.HardwareBuffer;
import android.hardware.display.DisplayManager;
import android.util.DisplayMetrics;
import android.os.*;
import android.view.Display;
import android.view.accessibility.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.JSONObject;

/** Serialized, opt-in read-only navigation of VW Map and the Android share chooser. */
final class VwLocationAuto {
    static final String COMMAND="location_read", MAP="cat_nav_map_tab_navigation", VEHICLE="vehicle_tab_navigation";
    static final String[] TABS={VEHICLE,"service_tab_navigation","discover_tab_navigation",MAP,"profile_tab_navigation"};
    static final Set<String> CHOOSER_PACKAGES=new HashSet<>(Arrays.asList("android","com.android.intentresolver","com.google.android.intentresolver","com.samsung.android.app.sharelive","com.samsung.android.app.share","com.samsung.android.app.sharesheet","com.samsung.android.app.shareui","com.android.systemui"));
    static final Executor SCREEN_EXECUTOR=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"VW-location-vision");t.setDaemon(true);return t;});
    enum Phase { NAVIGATE, MAP, CHOOSER, IMPORT, RETURN }
    final BridgeService s;
    Phase phase=Phase.NAVIGATE;
    long deadline,next,shareGateUntil;
    boolean screenshotPending,tabClicked,closedSheet,carTapped,pinTapped,returnClicked;
    boolean gesturePending,preferWindow,loggedGeometry,shareRetryOnly;
    long lastMarkerAt;
    int scrolls,chooserId=-1,chooserTargetAttempts,frames,misses,tapFailures,captureFailures,pinAttempts,postTapMisses,otherPanelsClosed,shareAttempts;
    long shareTappedAt,importStartedAt;
    long lastDiagnostic;
    String lastChooserRoot="";
    boolean chooserSeen;
    VwMapVision.Hit prior;
    final EnumSet<VwMapVision.Action> semanticTried=EnumSet.noneOf(VwMapVision.Action.class);
    final EnumSet<VwMapVision.Action> hierarchyTried=EnumSet.noneOf(VwMapVision.Action.class);
    boolean loggedTransform;
    VwLocationAuto(BridgeService s,long now){this.s=s;deadline=now+18000;next=now+500;}
    static boolean supported(){return Build.VERSION.SDK_INT>=30;}
    boolean active(){return s.locationRun==this&&s.running!=null&&!s.locked()&&(!s.running.scheduled||s.store.refreshEnabled(RefreshKind.LOCATION));}
    void log(String message){s.store.log("VW location: "+message);}
    void diag(String message){long now=SystemClock.elapsedRealtime();if(now-lastDiagnostic>=1800){lastDiagnostic=now;log(message);}}
    void fail(String why){if(s.locationRun==this)s.finish("failed",why);}
    static AccessibilityNodeInfo tab(VwAutoControls.Screen screen,String id){
        AccessibilityNodeInfo match=null;
        for(AccessibilityNodeInfo n:screen.nodes)if(n.isEnabled()&&(Store.VW+":id/"+id).equals(BridgeService.str(n.getViewIdResourceName()))){
            if(match!=null)return null;match=n;
        }
        return match;
    }
    static boolean tabs(VwAutoControls.Screen screen){for(String id:TABS)if(tab(screen,id)==null)return false;return true;}
    static boolean map(VwAutoControls.Screen screen){
        if(!tabs(screen))return false;
        AccessibilityNodeInfo m=tab(screen,MAP),v=tab(screen,VEHICLE);
        return (m.isSelected()||!m.isClickable())&&v.isClickable()&&screen.page==VwPresetRules.Page.UNKNOWN;
    }
    static boolean sheet(VwAutoControls.Screen screen){
        return screen.climatePanel.confirmed||screen.chargingReading().recognized;
    }
    static boolean safeScreen(VwAutoControls.Screen screen){
        if(!supported()||screen.page==VwPresetRules.Page.SETTINGS||screen.chargeSaveVisible())return false;
        return map(screen)||sheet(screen)||(tabs(screen)&&(screen.page==VwPresetRules.Page.DASHBOARD||screen.batteryReading().dashboard||screen.airTileBox()!=null));
    }
    void tick(long ignored){
        long now=SystemClock.elapsedRealtime();
        if(!active())return;
        if(!supported()){fail("Automatic location requires Android 11 or later");return;}
        if(now<next)return;
        if(now>deadline){
            switch(phase){
                case RETURN:s.finish("vehicle_data_read","Vehicle GPS location read from Volkswagen");break;
                case CHOOSER:fail("Android share sheet did not expose a complete GPS link or VW Bridge target. See share-window diagnostics.");break;
                case IMPORT:fail("VW Bridge did not receive a valid location share");break;
                case MAP:fail(shareRetryOnly?"Vehicle Share could not be verified again; GPS not updated":"Map controls not confirmed (frames="+frames+", misses="+misses+", tap retries="+tapFailures+"). See Activity log.");break;
                default:fail("Vehicle dashboard or map not recognized");
            }
            return;
        }
        if(phase==Phase.CHOOSER){chooser(now);return;}
        if(phase==Phase.IMPORT){
            // An accessibility CLICK may be acknowledged without actually opening
            // the target. Retry the explicitly named local app once, only while
            // the same Android chooser is still foreground.
            if(chooserTargetAttempts<2&&now-importStartedAt>=4000){
                AccessibilityNodeInfo still=chooserRoot();
                if(still!=null){boolean same=still.getWindowId()==chooserId;still.recycle();
                    if(same){phase=Phase.CHOOSER;next=now;log("Share target did not open; retrying exact VW Bridge app cell");}
                }
            }
            return;
        }
        if(gesturePending)return;
        // A chooser may open while the retry capture is being prepared; do
        // not dispatch another underlying VW touch in that case.
        if(shareRetryOnly&&phase==Phase.MAP){
            AccessibilityNodeInfo candidate=chooserRoot();
            if(candidate!=null){candidate.recycle();s.hideOverlay();phase=Phase.CHOOSER;next=now;deadline=now+25000;return;}
        }
        AccessibilityNodeInfo root=s.root();
        if(root==null){
            if(phase!=Phase.RETURN)fail("Volkswagen left foreground before location was read");
            return;
        }
        try(VwAutoControls.Screen screen=new VwAutoControls.Screen(root)){
            if(s.authScreen(root)){fail("Complete Volkswagen login manually");return;}
            if(phase==Phase.RETURN){
                if(!map(screen)){s.finish("vehicle_data_read","Vehicle GPS location read from Volkswagen");return;}
                AccessibilityNodeInfo v=tab(screen,VEHICLE);
                if(!returnClicked&&v!=null&&v.isClickable()){
                    returnClicked=v.performAction(AccessibilityNodeInfo.ACTION_CLICK);next=now+600;
                }
                return;
            }
            if(phase==Phase.NAVIGATE){
                if(map(screen)){phase=Phase.MAP;deadline=now+65000;next=now+1000;log("Map tab selected; expanded accessibility hierarchy: "+screen.nodes.size()+" visible nodes; looking for vehicle");return;}
                if(!safeScreen(screen)){next=now+700;return;}
                if(sheet(screen)&&!closedSheet){
                    closedSheet=true;
                    if(!s.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)){fail("Could not close recognized vehicle popup");return;}
                    next=now+1000;return;
                }
                if(!tabClicked&&tabs(screen)){
                    AccessibilityNodeInfo m=tab(screen,MAP);
                    if(m!=null&&m.isClickable()){
                        tabClicked=m.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                        if(!tabClicked){VwTapGeometry.Box b=VwAutoControls.Screen.bounds(m);tabClicked=tap(screen.windowId,(float)b.x(),(float)b.y());}
                        if(tabClicked){log("Opened map tab");next=now+1100;return;}
                    }
                }
                next=now+500;return;
            }
            if(!map(screen)){fail("Map left foreground; location read cancelled");return;}
            if(!screenshotPending&&!gesturePending){
                if(hierarchyNavigate(screen,now))return;
                AccessibilityServiceInfo info=s.getServiceInfo();
                if(info==null||(info.getCapabilities()&AccessibilityServiceInfo.CAPABILITY_CAN_TAKE_SCREENSHOT)==0){
                    fail("Map labels unavailable; enable screenshot fallback by toggling VW Bridge Accessibility off and on.");return;
                }
                capture(root,screen,now);
            }
        }finally{root.recycle();}
    }
    static boolean nodeMatches(AccessibilityNodeInfo node,VwMapVision.Action action){
        return VwMapSemantic.matches(action,BridgeService.str(node.getText()))||VwMapSemantic.matches(action,BridgeService.str(node.getContentDescription()));
    }
    static boolean clickable(AccessibilityNodeInfo node){
        if(node.isClickable())return true;
        for(AccessibilityNodeInfo.AccessibilityAction a:node.getActionList())if(a.getId()==AccessibilityNodeInfo.ACTION_CLICK)return true;
        return false;
    }
    /** The smallest clickable parent must contain the exact label and no competing labels. */
    static boolean cleanSubtree(AccessibilityNodeInfo root,VwMapVision.Action action){
        ArrayDeque<AccessibilityNodeInfo> q=new ArrayDeque<>();q.add(AccessibilityNodeInfo.obtain(root));int count=0;boolean clean=true,matched=false;
        while(!q.isEmpty()&&count++<48){
            AccessibilityNodeInfo n=q.removeFirst();
            try{
                if(!Store.VW.equals(BridgeService.str(n.getPackageName()))||!VwMapSemantic.cleanLabel(action,BridgeService.str(n.getText()))||!VwMapSemantic.cleanLabel(action,BridgeService.str(n.getContentDescription()))){clean=false;break;}
                matched|=nodeMatches(n,action);
                for(int i=0;i<n.getChildCount()&&i<48;i++){AccessibilityNodeInfo child=n.getChild(i);if(child!=null)q.add(child);}
            }finally{n.recycle();}
        }
        if(!q.isEmpty())clean=false;
        while(!q.isEmpty())q.removeFirst().recycle();
        return clean&&matched;
    }
    static boolean verifiedPanel(VwAutoControls.Screen screen){
        boolean parked=false,route=false;
        int nav=VwAutoControls.Screen.bounds(tab(screen,MAP)).t;
        for(AccessibilityNodeInfo n:screen.nodes){
            VwTapGeometry.Box b=VwAutoControls.Screen.bounds(n);
            if(!b.valid()||b.b>nav||b.y()<screen.frame.t+screen.frame.h()*.52)continue;
            String text=BridgeService.str(n.getText()),desc=BridgeService.str(n.getContentDescription());
            parked|=VwMapSemantic.parked(text)||VwMapSemantic.parked(desc);
            route|=VwMapSemantic.route(text)||VwMapSemantic.route(desc);
        }
        return parked&&route;
    }
    boolean hierarchyNavigate(VwAutoControls.Screen screen,long now){
        if(activeWindow(screen.windowId)==null)return false;
        // Recenter before choosing the map marker. A verified open vehicle panel takes priority.
        if(verifiedPanel(screen)){
            if(hierarchyAction(screen,VwMapVision.Action.SHARE,now))return true;
            if(shareAttempts<VwMapTapPlan.SHARE_TOTAL&&semanticShareTouch(screen,now))return true;
            return false;
        }
        if(shareRetryOnly)return false;
        if(!carTapped&&hierarchyAction(screen,VwMapVision.Action.CAR,now))return true;
        if(!pinTapped&&hierarchyAction(screen,VwMapVision.Action.PIN,now))return true;
        return false;
    }
    boolean semanticShareTouch(VwAutoControls.Screen screen,long now){
        int nav=VwAutoControls.Screen.bounds(tab(screen,MAP)).t;
        VwTapGeometry.Box chosen=null;
        for(AccessibilityNodeInfo n:screen.nodes){
            if(!n.isEnabled()||!nodeMatches(n,VwMapVision.Action.SHARE))continue;
            VwTapGeometry.Box b=VwAutoControls.Screen.bounds(n);
            if(!VwMapSemantic.compact(VwMapVision.Action.SHARE,b,screen.frame,nav))continue;
            if(chosen!=null&&!chosen.overlaps(b))return false;
            if(chosen==null||b.area()<chosen.area())chosen=b;
        }
        if(chosen==null)return false;
        final VwTapGeometry.Box target=chosen;final int id=screen.windowId;gesturePending=true;s.hideOverlay();
        s.h.postDelayed(()->{
            if(!active()||phase!=Phase.MAP)return;
            AccessibilityNodeInfo live=s.root();boolean valid=false;
            if(live!=null)try(VwAutoControls.Screen current=new VwAutoControls.Screen(live)){
                if(current.windowId==id&&map(current)&&!s.authScreen(live)&&verifiedPanel(current)){
                    for(AccessibilityNodeInfo n:current.nodes)if(n.isEnabled()&&nodeMatches(n,VwMapVision.Action.SHARE)&&VwAutoControls.Screen.bounds(n).containsPoint(target.x(),target.y()))valid=true;
                }
            }finally{live.recycle();}
            if(valid&&dispatchTap(id,(float)target.x(),(float)target.y(),85,false,new AccessibilityService.GestureResultCallback(){
                @Override public void onCompleted(GestureDescription g){mapTouchCompleted(new VwMapVision.Hit(VwMapVision.Action.SHARE,(int)target.x(),(int)target.y(),1,1),"verified Share label touch");}
                @Override public void onCancelled(GestureDescription g){gesturePending=false;next=SystemClock.elapsedRealtime()+800;restoreStop();}
            }))return;
            gesturePending=false;next=SystemClock.elapsedRealtime()+800;restoreStop();
        },VwMapTapPlan.OVERLAY_SETTLE_MS);
        log("Vehicle panel verified; touching exact Share label");return true;
    }
    boolean hierarchyAction(VwAutoControls.Screen screen,VwMapVision.Action action,long now){
        if(hierarchyTried.contains(action))return false;
        int nav=VwAutoControls.Screen.bounds(tab(screen,MAP)).t;
        Map<String,AccessibilityNodeInfo> candidates=new LinkedHashMap<>();
        try{
            for(AccessibilityNodeInfo label:screen.nodes){
                if(!nodeMatches(label,action))continue;
                VwTapGeometry.Box labelBounds=VwAutoControls.Screen.bounds(label);
                if(!labelBounds.valid())continue;
                AccessibilityNodeInfo parent=AccessibilityNodeInfo.obtain(label);
                for(int depth=0;parent!=null&&depth<6;depth++){
                    VwTapGeometry.Box b=VwAutoControls.Screen.bounds(parent);
                    if(parent.getWindowId()!=screen.windowId||!Store.VW.equals(BridgeService.str(parent.getPackageName()))||!b.contains(labelBounds)||!VwMapSemantic.compact(action,b,screen.frame,nav)){parent.recycle();parent=null;break;}
                    if(parent.isVisibleToUser()&&parent.isEnabled()&&clickable(parent)&&cleanSubtree(parent,action)){
                        String key=b.l+":"+b.t+":"+b.r+":"+b.b;
                        if(candidates.containsKey(key))parent.recycle();else candidates.put(key,parent);
                        parent=null;break;
                    }
                    AccessibilityNodeInfo next=parent.getParent();parent.recycle();parent=next;
                }
                if(parent!=null)parent.recycle();
            }
            if(candidates.size()!=1){if(candidates.size()>1)diag("Ambiguous mapped "+action+" controls; using verified visual fallback");return false;}
            hierarchyTried.add(action);AccessibilityNodeInfo selected=candidates.values().iterator().next();
            if(!active()||!selected.refresh()||!selected.isEnabled()||!cleanSubtree(selected,action))return false;
            VwTapGeometry.Box b=VwAutoControls.Screen.bounds(selected);
            if(!VwMapSemantic.compact(action,b,screen.frame,nav))return false;
            s.hideOverlay();
            boolean clicked=selected.performAction(AccessibilityNodeInfo.ACTION_CLICK);
            if(!clicked){restoreStop();log("Labeled "+action+" parent refused click; trying verified visual fallback");return false;}
            log("Selected exact "+action+" accessibility label and smallest clickable parent");
            // The common completion logic still requires the visual/semantic vehicle panel or system share response.
            mapTouchCompleted(new VwMapVision.Hit(action,(int)b.x(),(int)b.y(),1,1),"labeled Android control");
            return true;
        }finally{for(AccessibilityNodeInfo node:candidates.values())node.recycle();}
    }
    Rect activeWindow(int id){
        List<AccessibilityWindowInfo> windows=s.getWindows();Rect bounds=null;
        if(windows==null)return null;
        try{
            for(AccessibilityWindowInfo w:windows)if(w.getId()==id&&w.getType()==AccessibilityWindowInfo.TYPE_APPLICATION&&(w.isActive()||w.isFocused())){
                bounds=new Rect();w.getBoundsInScreen(bounds);break;
            }
        }finally{for(AccessibilityWindowInfo w:windows)w.recycle();}
        return bounds;
    }
    boolean contains(AccessibilityWindowInfo window,int x,int y){
        if(Build.VERSION.SDK_INT>=33){
            Region region=new Region();window.getRegionInScreen(region);return region.contains(x,y);
        }
        Rect bounds=new Rect();window.getBoundsInScreen(bounds);return bounds.contains(x,y);
    }
    boolean tap(int windowId,float x,float y){return dispatchTap(windowId,x,y,85,false,null);}
    boolean dispatchTap(int windowId,float x,float y,int duration,boolean gentleMove,AccessibilityService.GestureResultCallback callback){
        if(!active())return false;
        List<AccessibilityWindowInfo> windows=s.getWindows();int layer=Integer.MIN_VALUE,display=Display.DEFAULT_DISPLAY;
        if(windows==null)return false;
        try{
            for(AccessibilityWindowInfo w:windows)if(w.getId()==windowId&&(w.isActive()||w.isFocused())){
                if(contains(w,(int)x,(int)y)){layer=w.getLayer();if(Build.VERSION.SDK_INT>=30)display=w.getDisplayId();}
            }
            if(layer==Integer.MIN_VALUE){diag("Tap blocked: target outside active VW window");return false;}
            for(AccessibilityWindowInfo w:windows)if(w.getId()!=windowId&&w.getLayer()>layer&&(Build.VERSION.SDK_INT<30||w.getDisplayId()==display)){
                if(contains(w,(int)x,(int)y)){diag("Tap blocked: another window overlays the control (type "+w.getType()+")");return false;}
            }
        }finally{for(AccessibilityWindowInfo w:windows)w.recycle();}
        if(!active())return false;
        DisplayManager manager=(DisplayManager)s.getSystemService(android.content.Context.DISPLAY_SERVICE);
        Display targetDisplay=manager==null?null:manager.getDisplay(display);
        String key=TouchCalibrationActivity.key(targetDisplay);
        boolean matched=!key.isEmpty()&&key.equals(s.touchCheckKey);
        if(matched&&s.touchCheckStatus<0){diag("Touch delivery check failed; not sending an unverified tap");return false;}
        if(matched&&s.touchCalibration!=null){
            x=s.touchCalibration.x(x);y=s.touchCalibration.y(y);
            if(!loggedTransform){loggedTransform=true;log("Using measured touch coordinates on display "+display);}
        }else if(!loggedTransform){loggedTransform=true;log("No current touch calibration for display "+display+"; using screen coordinates");}
        DisplayMetrics dm=new DisplayMetrics();if(targetDisplay!=null)targetDisplay.getRealMetrics(dm);
        if(x<0||y<0||x>=dm.widthPixels||y>=dm.heightPixels)return false;
        Path p=new Path();p.moveTo(x,y);
        // A tiny but real MOVE event on alternate attempts; stays within the
        // icon and below the normal Android touch slop, unlike a map pan.
        if(gentleMove){p.lineTo(x+3,y+1);p.lineTo(x,y);}
        GestureDescription.Builder builder=new GestureDescription.Builder().addStroke(new GestureDescription.StrokeDescription(p,0,duration));
        if(Build.VERSION.SDK_INT>=30&&display!=Display.DEFAULT_DISPLAY)builder.setDisplayId(display);
        return s.dispatchGesture(builder.build(),callback,s.h);
    }
    int displayId(int windowId){
        List<AccessibilityWindowInfo> windows=s.getWindows();int result=Display.DEFAULT_DISPLAY;
        if(windows!=null)try{
            for(AccessibilityWindowInfo w:windows)if(w.getId()==windowId&&Build.VERSION.SDK_INT>=30){result=w.getDisplayId();break;}
        }finally{for(AccessibilityWindowInfo w:windows)w.recycle();}
        return result;
    }
    void capture(AccessibilityNodeInfo root,VwAutoControls.Screen screen,long now){
        final int id=screen.windowId;final Rect window=activeWindow(id);
        if(window==null){next=now+800;diag("Waiting for active Volkswagen map window");return;}
        final int navTop=VwAutoControls.Screen.bounds(tab(screen,MAP)).t;
        if(window.width()<300||window.height()<400||navTop<=window.top){next=now+800;diag("Map or navigation bounds unavailable");return;}
        final int displayId=displayId(id);
        DisplayManager manager=(DisplayManager)s.getSystemService(android.content.Context.DISPLAY_SERVICE);
        Display display=manager==null?null:manager.getDisplay(displayId);
        DisplayMetrics dm=new DisplayMetrics();
        if(display!=null)display.getRealMetrics(dm);
        final Rect displayFrame=new Rect(0,0,dm.widthPixels,dm.heightPixels);
        final boolean fullScreen=VwMapCaptureGeometry.fullScreen(window.left,window.top,window.right,window.bottom,dm.widthPixels,dm.heightPixels);
        // Prefer the same full-display geometry as the user's reference screenshots,
        // only when the verified VW map fills virtually the entire display.
        final boolean windowOnly=Build.VERSION.SDK_INT>=34&&(!fullScreen||preferWindow);
        if(!windowOnly&&!fullScreen){fail("Open Volkswagen full screen for location refresh");return;}
        screenshotPending=true;next=now+1000;
        final boolean allowCar=!shareRetryOnly&&!carTapped,allowPin=!shareRetryOnly&&!pinTapped,afterMarker=pinAttempts>0||shareAttempts>0;
        if(!loggedGeometry){loggedGeometry=true;log("Map capture "+(windowOnly?"window":"display")+" size "+window.width()+"x"+window.height()+", display "+dm.widthPixels+"x"+dm.heightPixels);}
        AccessibilityService.TakeScreenshotCallback callback=new AccessibilityService.TakeScreenshotCallback(){
            @Override public void onSuccess(AccessibilityService.ScreenshotResult result){
                HardwareBuffer buffer=result.getHardwareBuffer();Bitmap hardware=null,scaled=null,software=null;
                VwMapVision.Hit hit=null;Rect coordinateFrame=new Rect(windowOnly?window:displayFrame);
                String problem=null;int height=0,rawW=0,rawH=0,nav=0;
                long began=SystemClock.elapsedRealtime();
                try{
                    hardware=Bitmap.wrapHardwareBuffer(buffer,result.getColorSpace());
                    if(hardware==null)throw new IllegalStateException("bitmap unavailable");
                    rawW=hardware.getWidth();rawH=hardware.getHeight();
                    // Some OEMs return a display-sized image even for a window request.
                    if(!VwMapCaptureGeometry.sameAspect(rawW,rawH,coordinateFrame.width(),coordinateFrame.height())){
                        if(windowOnly&&fullScreen&&VwMapCaptureGeometry.sameAspect(rawW,rawH,displayFrame.width(),displayFrame.height()))coordinateFrame.set(displayFrame);
                        else throw new IllegalStateException("capture aspect ratio does not match window or display");
                    }
                    height=VwMapCaptureGeometry.normalizedHeight(rawW,rawH);
                    if(height<300||height>2200)throw new IllegalStateException("unsupported map aspect ratio");
                    software=hardware.copy(Bitmap.Config.ARGB_8888,false);
                    if(software==null)throw new IllegalStateException("software bitmap unavailable");
                    scaled=Bitmap.createScaledBitmap(software,626,height,true);
                    int[] pixels=new int[626*height];scaled.getPixels(pixels,0,626,0,0,626,height);
                    nav=VwMapCaptureGeometry.navY(navTop,coordinateFrame.top,coordinateFrame.height(),height);
                    if(nav<height*.45||nav>height+4)throw new IllegalStateException("navigation bounds outside screenshot");
                    hit=VwMapVision.detectRecenterFirst(new VwMapVision.Frame(626,height,pixels),Math.min(height,nav),allowCar,allowPin,afterMarker);
                    Arrays.fill(pixels,0);
                }catch(Exception e){problem=e.getMessage()==null?e.getClass().getSimpleName():e.getMessage();}
                finally{if(scaled!=null&&scaled!=software)scaled.recycle();if(software!=null)software.recycle();if(hardware!=null)hardware.recycle();buffer.close();}
                final VwMapVision.Hit detected=hit;final Rect frame=coordinateFrame;
                final int normalizedHeight=height,sw=rawW,sh=rawH,nv=nav;
                final String error=problem;final long processing=SystemClock.elapsedRealtime()-began;
                s.h.post(()->{
                    if(!active()||phase!=Phase.MAP)return;
                    if(error!=null){
                        screenshotPending=false;next=SystemClock.elapsedRealtime()+800;captureFailures++;
                        diag("Capture "+sw+"x"+sh+": "+error);
                        if(!windowOnly&&Build.VERSION.SDK_INT>=34&&captureFailures>=1){preferWindow=true;loggedGeometry=false;prior=null;}
                        return;
                    }
                    onFrame(id,window,frame,normalizedHeight,detected,now,sw,sh,nv,processing);
                });
            }
            @Override public void onFailure(int code){s.h.post(()->{
                if(!active())return;screenshotPending=false;next=SystemClock.elapsedRealtime()+1200;captureFailures++;
                diag("Screenshot unavailable (code "+code+")");
                if(!windowOnly&&Build.VERSION.SDK_INT>=34&&captureFailures>=2){preferWindow=true;loggedGeometry=false;prior=null;}
            });}
        };
        try{
            if(windowOnly)s.takeScreenshotOfWindow(id,SCREEN_EXECUTOR,callback);
            else s.takeScreenshot(displayId,SCREEN_EXECUTOR,callback);
        }catch(Exception e){
            screenshotPending=false;next=now+1000;captureFailures++;diag("Android refused map capture: "+e.getClass().getSimpleName());
            if(!windowOnly&&Build.VERSION.SDK_INT>=34){preferWindow=true;loggedGeometry=false;}
        }
    }
    void onFrame(int id,Rect original,Rect frame,int normalizedHeight,VwMapVision.Hit hit,long capturedAt,int sw,int sh,int nav,long processing){
        if(!active()||phase!=Phase.MAP)return;
        screenshotPending=false;long now=SystemClock.elapsedRealtime();next=now+450;frames++;
        if(frames==1)log("First map frame "+sw+"x"+sh+", navigation Y="+nav+", vision "+processing+" ms");
        if(hit==null){prior=null;misses++;postTapMisses++;
            if(pinTapped&&carTapped&&pinAttempts<VwMapTapPlan.TOTAL&&postTapMisses>=2){
                pinTapped=false;postTapMisses=0;log("No vehicle panel after previous tap; checking vehicle marker again");
            }
            diag("Map frame "+frames+": "+(pinAttempts>0?"vehicle panel Share not confirmed":"no matching car or Share")+" ("+processing+" ms)");return;}
        postTapMisses=0;
        if(now>deadline||now-capturedAt>7000){prior=null;diag("Map frame too old; retrying");return;}
        if(!hit.close(prior)){prior=hit;diag("Recognized "+hit.action+" ("+String.format(Locale.ROOT,"%.2f",hit.score)+"), checking again");return;}
        prior=null;
        AccessibilityNodeInfo root=s.root();if(root==null)return;
        try(VwAutoControls.Screen screen=new VwAutoControls.Screen(root)){
            if(screen.windowId!=id||!map(screen)||s.authScreen(root)||!original.equals(activeWindow(id))){diag("Map window changed before tap; retrying");return;}
            if(shareRetryOnly&&hit.action!=VwMapVision.Action.SHARE){diag("Waiting for verified vehicle Share after previous touch");return;}
            if(hit.action==VwMapVision.Action.OTHER_PANEL){
                if(lastMarkerAt>0&&now-lastMarkerAt<7000){diag("Map detail panel settling; checking vehicle-specific Share evidence");next=now+800;return;}
                if(otherPanelsClosed>=2){fail("Map shows another location, not the verified vehicle panel; GPS not imported");return;}
                otherPanelsClosed++;
                log("Other map location panel detected; closing without sharing");
                if(s.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)){
                    pinTapped=VwMapTapPlan.exhausted(pinAttempts,carTapped);next=now+1200;
                }else{fail("Could not close the other map location panel");}
                return;
            }
            int px=hit.x,py=hit.y;
            if(hit.action==VwMapVision.Action.SHARE)px+=(int)Math.round((hit.iconOnly?new int[]{0,6,-6}[Math.min(2,shareAttempts)]:VwMapTapPlan.shareOffset(shareAttempts))*hit.scale);
            if(hit.action==VwMapVision.Action.PIN){
                int[] offset=VwMapTapPlan.point(pinAttempts);px+=(int)Math.round(offset[0]*hit.scale);py+=(int)Math.round(offset[1]*hit.scale);
            }
            float rawX=VwMapCaptureGeometry.screenX(px,frame.left,frame.width()),rawY=VwMapCaptureGeometry.screenY(py,frame.top,frame.height(),normalizedHeight);
            float rawCenterX=VwMapCaptureGeometry.screenX(hit.x,frame.left,frame.width()),rawCenterY=VwMapCaptureGeometry.screenY(hit.y,frame.top,frame.height(),normalizedHeight);
            DisplayManager dm=(DisplayManager)s.getSystemService(android.content.Context.DISPLAY_SERVICE);
            Display display=dm==null?null:dm.getDisplay(displayId(id));
            DisplayMetrics metrics=new DisplayMetrics();if(display!=null)display.getRealMetrics(metrics);
            VwTouchCalibration imageMap=frame.left==0&&frame.top==0&&frame.width()==metrics.widthPixels&&frame.height()==metrics.heightPixels&&s.touchCheckKey.equals(TouchCalibrationActivity.key(display))?s.screenCalibration:null;
            final float x=imageMap==null?rawX:imageMap.forwardX(rawX),y=imageMap==null?rawY:imageMap.forwardY(rawY);
            final float centerX=imageMap==null?rawCenterX:imageMap.forwardX(rawCenterX),centerY=imageMap==null?rawCenterY:imageMap.forwardY(rawCenterY);
            if(y>=VwAutoControls.Screen.bounds(tab(screen,MAP)).t){diag("Recognized control overlaps bottom navigation; skipped");return;}
            if(hit.iconOnly)log("Vehicle Share verified by selected car, battery and localized button icons");
            if(hit.action==VwMapVision.Action.SHARE||(hit.action==VwMapVision.Action.CAR&&!carTapped)||(hit.action==VwMapVision.Action.PIN&&!pinTapped)){
                // Some map surfaces reject touches while an overlay is present.
                // Remove only our own stop overlay, wait for the window manager,
                // revalidate the foreground, then use a normal stationary tap.
                gesturePending=true;s.hideOverlay();
                float unit=(float)(frame.width()/626.0*hit.scale);
                s.h.postDelayed(()->mapTap(id,original,hit,x,y,centerX,centerY,unit),VwMapTapPlan.OVERLAY_SETTLE_MS);
            }
        }finally{root.recycle();}
    }
    void restoreStop(){if(active()&&phase==Phase.MAP&&s.overlay==null)s.showStop();}
    boolean semanticClick(VwAutoControls.Screen screen,VwMapVision.Action action,float x,float y,float unit){
        if(!semanticTried.add(action))return false;
        Map<String,AccessibilityNodeInfo> labeled=new LinkedHashMap<>(),unlabeled=new LinkedHashMap<>();
        for(AccessibilityNodeInfo n:screen.nodes){
            if(!n.isEnabled()||n.getWindowId()!=screen.windowId)continue;
            boolean click=n.isClickable();
            if(!click)for(AccessibilityNodeInfo.AccessibilityAction a:n.getActionList())if(a.getId()==AccessibilityNodeInfo.ACTION_CLICK){click=true;break;}
            if(!click)continue;
            Rect b=new Rect();n.getBoundsInScreen(b);String label=BridgeService.label(n);
            if(!VwMapTarget.match(action,label,x,y,b.left,b.top,b.right,b.bottom,unit))continue;
            (label.isEmpty()?unlabeled:labeled).putIfAbsent(b.flattenToString(),n);
        }
        // Prefer the actual label when present, then compact unnamed views.
        // Never pick a large map surface or a competing charger.
        Map<String,AccessibilityNodeInfo> choices=labeled.isEmpty()?unlabeled:labeled;
        log("Expanded hierarchy "+action+": "+labeled.size()+" named, "+unlabeled.size()+" compact unnamed click candidates");
        if(choices.size()!=1)return false;
        boolean accepted=choices.values().iterator().next().performAction(AccessibilityNodeInfo.ACTION_CLICK);
        if(accepted)log("Sent "+action+" directly to the matched Android view (not a coordinate gesture)");
        return accepted;
    }
    void mapTap(int id,Rect original,VwMapVision.Hit hit,float x,float y,float centerX,float centerY,float unit){
        if(!active()||phase!=Phase.MAP)return;
        AccessibilityNodeInfo root=s.root();boolean valid=false,accepted=false;
        if(root!=null)try(VwAutoControls.Screen screen=new VwAutoControls.Screen(root)){
            valid=screen.windowId==id&&map(screen)&&!s.authScreen(root)&&original.equals(activeWindow(id));
            if(valid)accepted=semanticClick(screen,hit.action,centerX,centerY,unit);
        }finally{root.recycle();}
        if(!valid){gesturePending=false;prior=null;next=SystemClock.elapsedRealtime()+500;restoreStop();diag("Map changed after hiding overlay; no touch sent");return;}
        if(accepted){mapTouchCompleted(hit,"Android view action");return;}
        int attempt=hit.action==VwMapVision.Action.PIN?pinAttempts:hit.action==VwMapVision.Action.SHARE?shareAttempts:0;
        int duration=VwMapTapPlan.duration(attempt);
        boolean move=attempt%2==1;
        DisplayManager manager=(DisplayManager)s.getSystemService(android.content.Context.DISPLAY_SERVICE);
        Display targetDisplay=manager==null?null:manager.getDisplay(displayId(id));
        if(s.touchCheckStatus<0&&!s.touchCheckKey.isEmpty()&&s.touchCheckKey.equals(TouchCalibrationActivity.key(targetDisplay))){
            gesturePending=false;fail("Touch self-test did not verify delivery and no matching map view accepted the click");return;
        }
        log("Tapping "+hit.action+" at "+Math.round(x)+","+Math.round(y)+" ("+(move?"small natural movement":"stationary")+"; Bridge overlay hidden)");
        boolean ok=dispatchTap(id,x,y,duration,move,new AccessibilityService.GestureResultCallback(){
            @Override public void onCompleted(GestureDescription ignored){if(active()&&phase==Phase.MAP)mapTouchCompleted(hit,"gesture callback");}
            @Override public void onCancelled(GestureDescription ignored){
                if(!active()||phase!=Phase.MAP)return;
                gesturePending=false;tapFailures++;next=SystemClock.elapsedRealtime()+900;restoreStop();log("Android cancelled "+hit.action+" touch; rechecking map");
            }
        });
        if(!ok){gesturePending=false;tapFailures++;next=SystemClock.elapsedRealtime()+800;restoreStop();diag("Android refused "+hit.action+" gesture; will retry");}
    }
    void mapTouchCompleted(VwMapVision.Hit hit,String method){
        if(!active()||phase!=Phase.MAP)return;
        gesturePending=false;long t=SystemClock.elapsedRealtime();tapFailures=0;
        if(hit.action==VwMapVision.Action.SHARE){
            shareAttempts++;shareTappedAt=t;phase=Phase.CHOOSER;next=t+500;deadline=t+25000;
            log("Vehicle Share "+method+" completed (attempt "+shareAttempts+"); checking for real Android share window");
        }else if(hit.action==VwMapVision.Action.CAR){
            carTapped=true;pinTapped=false;next=t+1600;restoreStop();log("Vehicle map button "+method+" completed; awaiting visual response");
        }else{
            lastMarkerAt=t;pinAttempts++;pinTapped=VwMapTapPlan.exhausted(pinAttempts,carTapped);
            next=t+1800;restoreStop();log("Vehicle marker "+method+" completed (attempt "+pinAttempts+"); checking for vehicle panel");
        }
    }
    static boolean name(AccessibilityNodeInfo n){
        String text=BridgeService.str(n.getText()),desc=BridgeService.str(n.getContentDescription());
        return shareName(text)||shareName(desc);
    }
    static boolean shareName(String value){
        String name=value.trim().replaceAll("\\s+"," ").toLowerCase(Locale.ROOT);
        return name.equals("vw bridge")||name.equals("vw bridge, app")||name.equals("vw bridge, application")||name.equals("vw bridge, pinned")||name.equals("vw bridge, vastgemaakt");
    }
    static boolean chooserPackage(AccessibilityNodeInfo n){return n!=null&&CHOOSER_PACKAGES.contains(BridgeService.str(n.getPackageName()));}
    AccessibilityNodeInfo chooserRoot(){
        AccessibilityNodeInfo active=s.getRootInActiveWindow();
        String rootName=active==null?"none":BridgeService.str(active.getPackageName());
        if(!rootName.equals(lastChooserRoot)){lastChooserRoot=rootName;log("Share foreground package: "+rootName);}
        if(chooserPackage(active))return active;
        if(active!=null)active.recycle();
        List<AccessibilityWindowInfo> windows=s.getWindows();
        AccessibilityNodeInfo best=null;int layer=Integer.MIN_VALUE;
        if(windows!=null)try{
            for(AccessibilityWindowInfo w:windows){
                if(!(w.isActive()||w.isFocused())||w.getLayer()<layer)continue;
                AccessibilityNodeInfo root=w.getRoot();
                if(chooserPackage(root)){if(best!=null)best.recycle();best=root;layer=w.getLayer();}
                else if(root!=null)root.recycle();
            }
        }finally{for(AccessibilityWindowInfo w:windows)w.recycle();}
        return best;
    }
    static boolean appChooserRoot(String pkg){return pkg.equals("com.android.intentresolver")||pkg.equals("com.google.android.intentresolver")||pkg.equals("com.samsung.android.app.sharesheet")||pkg.equals("com.samsung.android.app.shareui");}
    static boolean chooserHeading(String text){
        return text.equals("share")||text.equals("sharing link")||text.equals("share with")||text.equals("share link")||text.equals("send to")||text.equals("delen")||text.equals("link delen")||text.equals("delen via")||text.equals("delen met");
    }
    static boolean chooserId(String id){return id.contains("chooser")||id.contains("resolver")||id.contains("share_sheet")||id.contains("sharesheet")||id.contains("sharing_preview")||id.contains("content_preview");}
    static boolean moreApps(String label){
        return label.equals("more apps")||label.equals("all apps")||label.equals("meer apps")||label.equals("alle apps")||label.equals("show more apps")||label.equals("see all apps");
    }
    void chooser(long now){
        AccessibilityNodeInfo root=chooserRoot();
        if(root==null){
            boolean liveVw=Store.VW.equals(lastChooserRoot);
            if(VwMapTapPlan.retryShare(shareAttempts,chooserSeen,liveVw,now-shareTappedAt)){
                // Android delivered the touch, but VW is still foreground.
                // Re-read the picture; retry only if the confirmed car panel
                // with Route + Share + Parked + battery is still in view.
                shareRetryOnly=true;phase=Phase.MAP;prior=null;next=now+300;deadline=now+12000;restoreStop();
                log("No Android chooser after Share touch; checking whether vehicle Share is still visible");
                return;
            }
            if(chooserSeen&&!liveVw){diag("Waiting for location share target");}
            next=now+500;return;
        }
        List<AccessibilityNodeInfo> list=new ArrayList<>();ArrayDeque<AccessibilityNodeInfo> q=new ArrayDeque<>();
        try{
            String pkg=BridgeService.str(root.getPackageName());
            boolean recognized=appChooserRoot(pkg);
            q.add(AccessibilityNodeInfo.obtain(root));int count=0,targetLabels=0;
            LocationShare preview=null;boolean conflicting=false;
            while(!q.isEmpty()&&count++<850){
                AccessibilityNodeInfo n=q.removeFirst();list.add(n);
                if(n.getWindowId()!=root.getWindowId())continue;
                // Some OEM chooser containers are not themselves marked visible;
                // continue through them so that visible descendants are reachable.
                if(n.isVisibleToUser()){
                    String id=BridgeService.str(n.getViewIdResourceName()).toLowerCase(Locale.ROOT);
                    String text=BridgeService.str(n.getText()).toLowerCase(Locale.ROOT),desc=BridgeService.str(n.getContentDescription()).toLowerCase(Locale.ROOT);
                    if(chooserId(id)||chooserHeading(text)||chooserHeading(desc))recognized=true;
                    if(n.isEnabled()&&name(n))targetLabels++;
                    // Only read an exact coordinate URL in the visible sharesheet
                    // preview. Do not copy contacts, other text or clipboard data.
                    // OEM share sheets may expose the preview without a resource ID.
                    // The parser still requires the complete literal six-decimal VW pin.
                    {
                        LocationShare candidate=LocationShare.preview(BridgeService.str(n.getText()));
                        if(candidate==null)candidate=LocationShare.preview(BridgeService.str(n.getContentDescription()));
                        if(candidate!=null){
                            if(preview!=null&&(preview.latitude!=candidate.latitude||preview.longitude!=candidate.longitude))conflicting=true;
                            else preview=candidate;
                        }
                    }
                }
                for(int i=0;i<n.getChildCount()&&i<850;i++){AccessibilityNodeInfo c=n.getChild(i);if(c!=null)q.add(c);}
            }
            if(!recognized){diag("Share window "+pkg+" not yet recognized (nodes "+count+", bridge labels "+targetLabels+")");next=now+600;return;}
            if(chooserId!=root.getWindowId()){
                chooserId=root.getWindowId();chooserSeen=true;log("Recognized Android share window "+pkg+"; bridge labels: "+targetLabels);
            }
            // If Android provides the full VW link as the accessibility preview,
            // read it directly. The map stage has already verified the VEHICLE
            // panel. No external link is opened and nobody receives a share.
            if(preview!=null&&!conflicting){
                if(saveLocation(preview,"Vehicle GPS link read from Android share preview")){
                    s.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);return;
                }
            }
            Map<String,AccessibilityNodeInfo> choices=new LinkedHashMap<>();
            try{
                Rect full=new Rect();root.getBoundsInScreen(full);
                for(AccessibilityNodeInfo n:list)if(n.getWindowId()==root.getWindowId()&&n.isVisibleToUser()&&n.isEnabled()&&name(n)){
                    boolean hasTarget=false;
                    AccessibilityNodeInfo a=AccessibilityNodeInfo.obtain(n);
                    for(int i=0;a!=null&&i<6;i++){
                        if(a.getWindowId()!=root.getWindowId()||!a.isVisibleToUser()||!a.isEnabled()){a.recycle();a=null;break;}
                        if(a.isClickable()){
                            Rect b=new Rect();a.getBoundsInScreen(b);
                            if(b.width()>0&&b.height()>0&&b.width()<=full.width()*.6&&b.height()<=full.height()*.40){
                                String key=b.flattenToString();AccessibilityNodeInfo old=choices.putIfAbsent(key,a);if(old!=null)a.recycle();a=null;hasTarget=true;break;
                            }
                        }
                        AccessibilityNodeInfo parent=a.getParent();a.recycle();a=parent;
                    }
                    if(a!=null)a.recycle();
                    if(!hasTarget){
                        Rect b=new Rect();n.getBoundsInScreen(b);
                        // Exact app label in verified Android chooser; even if
                        // the OEM supplies no resource ID or click action.
                        if(b.width()>0&&b.height()>0&&b.width()<=full.width()*.60&&b.height()<=full.height()*.25){
                            AccessibilityNodeInfo copy=AccessibilityNodeInfo.obtain(n);AccessibilityNodeInfo old=choices.putIfAbsent(b.flattenToString(),copy);if(old!=null)copy.recycle();
                        }
                    }
                }
                if(choices.size()>1){
                    // Text and content-description often identify the same cell.
                    // Deduplicate overlapping rectangles, never choose unrelated targets.
                    List<String> keys=new ArrayList<>(choices.keySet());
                    for(int i=0;i<keys.size();i++){
                        AccessibilityNodeInfo a=choices.get(keys.get(i));if(a==null)continue;Rect ar=new Rect();a.getBoundsInScreen(ar);
                        for(int j=i+1;j<keys.size();j++){
                            AccessibilityNodeInfo b=choices.get(keys.get(j));if(b==null)continue;Rect br=new Rect();b.getBoundsInScreen(br);
                            if(Rect.intersects(ar,br)){if(ar.width()*ar.height()>=br.width()*br.height()){choices.remove(keys.get(j)).recycle();}else{choices.remove(keys.get(i)).recycle();break;}}
                        }
                    }
                }
                if(choices.size()>1){diag("Multiple distinct VW Bridge share targets; no ambiguous target selected");next=now+650;return;}
                if(choices.size()==1){
                    AccessibilityNodeInfo target=choices.values().iterator().next();
                    if(target!=null){
                        if(chooserTargetAttempts>=2){diag("VW Bridge share target retry limit reached");next=now+700;return;}
                        phase=Phase.IMPORT;shareGateUntil=now+15000;deadline=shareGateUntil;next=now+500;importStartedAt=now;
                        boolean ok=chooserTargetAttempts++==0&&target.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                        if(!ok){Rect r=new Rect();target.getBoundsInScreen(r);ok=tap(target.getWindowId(),r.exactCenterX(),r.exactCenterY());}
                        if(ok){log("Selected explicitly named VW Bridge share target");return;}
                        phase=Phase.CHOOSER;shareGateUntil=0;deadline=now+10000;diag("Android refused VW Bridge share target click");
                    }
                }
                if(scrolls<4){
                    // Exact "all apps" expander, or a real scrollable share list.
                    for(AccessibilityNodeInfo n:list){
                        if(n.getWindowId()!=root.getWindowId()||!n.isVisibleToUser()||!n.isEnabled())continue;
                        String id=BridgeService.str(n.getViewIdResourceName()).toLowerCase(Locale.ROOT);
                        String text=BridgeService.label(n).toLowerCase(Locale.ROOT);
                        String cls=BridgeService.str(n.getClassName()).toLowerCase(Locale.ROOT);
                        if(moreApps(text)&&n.isClickable()&&n.performAction(AccessibilityNodeInfo.ACTION_CLICK)){
                            scrolls++;next=now+900;log("Expanded Android share app list");return;
                        }
                        if(n.isScrollable()&&(chooserId(id)||id.contains("recycler")||id.contains("share")||cls.contains("recyclerview")||cls.contains("listview"))&&n.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)){
                            scrolls++;next=now+900;log("Scrolled Android share app list");return;
                        }
                    }
                }
                diag("Share window visible; VW Bridge target labels="+targetLabels+", full GPS preview="+(preview!=null&&!conflicting));
                next=now+650;
            }finally{for(AccessibilityNodeInfo n:choices.values())n.recycle();}
        }finally{root.recycle();for(AccessibilityNodeInfo n:list)n.recycle();while(!q.isEmpty())q.removeFirst().recycle();}
    }
    boolean acceptShare(LocationShare location){
        long now=SystemClock.elapsedRealtime();
        if(!active()||phase!=Phase.IMPORT||shareGateUntil<now||location==null)return false;
        return saveLocation(location,"Vehicle GPS link received and saved");
    }
    boolean saveLocation(LocationShare location,String message){
        long now=SystemClock.elapsedRealtime();
        if(!active()||location==null)return false;
        shareGateUntil=0;
        try{
            JSONObject old=s.store.reading(LocationShare.KEY);String address="";
            if(old.optDouble("latitude")==location.latitude&&old.optDouble("longitude")==location.longitude)address=old.optString("address","");
            s.store.reading(LocationShare.KEY,location.reading(System.currentTimeMillis(),address));
            if(s.mqtt!=null)s.mqtt.publishLocation();
            phase=Phase.RETURN;deadline=now+8000;next=now+800;log(message);
            return true;
        }catch(Exception e){fail("Location link could not be saved");return false;}
    }
}
