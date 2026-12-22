package nl.twanjaarsveld.vwbridge;

import android.app.KeyguardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.PowerManager;
import android.os.SystemClock;

/** Main-thread lifecycle of the opt-in dedicated phone mode. */
final class BridgeScreenMode {
    static final String PREF="dedicated_screen_mode";
    final BridgeService s;
    final ScreenWakePolicy policy=new ScreenWakePolicy();
    PowerManager.WakeLock cpu,display;
    long settleUntil;
    BridgeScreenMode(BridgeService s){this.s=s;}
    static boolean supported(Context c){
        if(Build.VERSION.SDK_INT<28)return false;
        KeyguardManager keyguard=(KeyguardManager)c.getSystemService(Context.KEYGUARD_SERVICE);
        return keyguard!=null&&!keyguard.isDeviceSecure()&&!keyguard.isKeyguardSecure();
    }
    boolean allowed(){return s.store.bool(PREF,false)&&supported(s);}
    boolean owned(){return policy.owned();}
    boolean settling(){return SystemClock.elapsedRealtime()<settleUntil;}
    boolean pending(String token){
        BridgeService.Job head=s.queue.peekFirst();
        return policy.awaiting&&policy.owned()&&policy.token.equals(token)&&!policy.failed
            &&head!=null&&head.id.equals(token)&&head.expiry>System.currentTimeMillis()&&allowed()
            &&!s.teaching&&!s.touchChecking&&s.running==null&&SystemClock.elapsedRealtime()<policy.deadline;
    }
    void callback(String token,boolean success){if(policy.callback(token,success))s.store.log(success?"Android accepted non-secure screen dismissal; confirming unlocked":"Android did not dismiss the screen");}
    ScreenWakePolicy.Step prepare(BridgeService.Job j){
        if(settling())return ScreenWakePolicy.Step.WAIT;
        ScreenWakePolicy.Step step=policy.prepare(j.id,allowed(),s.locked(),SystemClock.elapsedRealtime());
        if(step==ScreenWakePolicy.Step.WAKE){
            try{
                Intent i=new Intent(s,BridgeWakeActivity.class).putExtra("wake_token",j.id);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_NO_ANIMATION|Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS);
                s.startActivity(i);
                s.store.log("Dedicated bridge: waking screen for "+s.jobLabel(j));
            }catch(Exception e){callback(j.id,false);}
            return ScreenWakePolicy.Step.WAIT;
        }
        if(step==ScreenWakePolicy.Step.READY&&owned()&&(display==null||!display.isHeld())){
            try{
                PowerManager p=(PowerManager)s.getSystemService(Context.POWER_SERVICE);
                // Only keep an already awakened display on during this bounded batch.
                display=p.newWakeLock(PowerManager.SCREEN_DIM_WAKE_LOCK,"VWBridge:active-screen");
                display.setReferenceCounted(false);display.acquire(300000);
                s.store.log("Dedicated bridge: screen awake and unlocked");
            }catch(Exception e){display=null;s.store.log("Could not keep bridge screen awake");}
        }
        return step;
    }
    void updateCpu(){
        boolean needed=allowed()&&(s.store.bool("remote",false)||owned());
        if(allowed())for(RefreshKind k:RefreshKind.values())needed|=s.store.refreshEnabled(k);
        if(needed&&cpu==null){
            try{
                PowerManager p=(PowerManager)s.getSystemService(Context.POWER_SERVICE);
                cpu=p.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"VWBridge:dedicated-poll");
                cpu.setReferenceCounted(false);cpu.acquire();
            }catch(Exception e){cpu=null;}
        }else if(!needed)releaseCpu();
    }
    void releaseCpu(){if(cpu!=null){try{if(cpu.isHeld())cpu.release();}catch(Exception ignored){}cpu=null;}}
    void releaseDisplay(){if(display!=null){try{if(display.isHeld())display.release();}catch(Exception ignored){}display=null;}}
    void end(boolean restore){
        if(!owned()){releaseDisplay();return;}
        String token=policy.token;
        PowerManager p=(PowerManager)s.getSystemService(Context.POWER_SERVICE);
        boolean relock=restore&&policy.relock(p!=null&&p.isInteractive(),allowed());
        policy.clear();BridgeWakeActivity.close(token);releaseDisplay();
        if(relock){
            boolean accepted=false;
            try{accepted=s.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN);}catch(Exception ignored){}
            s.store.log(accepted?"Dedicated bridge: screen lock requested":"Dedicated bridge: screen lock refused by Android");
            settleUntil=SystemClock.elapsedRealtime()+1800;
            if(accepted)s.h.postDelayed(()->{
                PowerManager pm=(PowerManager)s.getSystemService(Context.POWER_SERVICE);
                if(!owned()&&s.running==null&&pm!=null)s.store.log(pm.isInteractive()?"Dedicated bridge: Android still reports screen on; check lock settings":"Dedicated bridge: screen off confirmed");
            },1500);
        }
    }
    void destroy(){end(true);releaseCpu();}
    String status(){
        if(!s.store.bool(PREF,false))return "Off";
        if(!supported(s))return "Paused: a secure lock or unsupported Android version was detected";
        if(owned())return policy.awaiting?"Waking screen…":"Screen awake for bridge operation";
        return s.locked()?"Ready to wake on next command or sync":"Ready · screen already on";
    }
}
