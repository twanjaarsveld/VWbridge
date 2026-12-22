package nl.twanjaarsveld.vwbridge;

import android.app.Activity;
import android.app.KeyguardManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.TextView;

/** Ordinary visible Activity using Android's supported non-secure dismissal API.
 * No swipe coordinates, credentials, device-admin permissions or PIN bypass. */
public final class BridgeWakeActivity extends Activity {
    static BridgeWakeActivity current;
    final Handler timer=new Handler(Looper.getMainLooper());
    String token="";
    boolean requested,reported;
    @Override public void onCreate(Bundle state){
        super.onCreate(state);token=getIntent().getStringExtra("wake_token");
        if(token==null||!authorized()){finish();return;}
        current=this;
        setShowWhenLocked(true);setTurnScreenOn(true);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        TextView view=new TextView(this);view.setText("VW Bridge\nPreparing vehicle sync…");view.setTextSize(20);view.setGravity(Gravity.CENTER);setContentView(view);
        timer.postDelayed(()->complete(false),12000);
    }
    boolean authorized(){BridgeService s=BridgeService.instance;return s!=null&&s.screenMode!=null&&s.screenMode.pending(token)&&BridgeScreenMode.supported(this);}
    @Override public void onWindowFocusChanged(boolean focused){
        super.onWindowFocusChanged(focused);
        if(focused)timer.post(this::dismissIfReady);
    }
    @Override protected void onResume(){super.onResume();timer.post(this::dismissIfReady);}
    void dismissIfReady(){
        if(requested||reported||isFinishing()||!hasWindowFocus())return;
        if(!authorized()){complete(false);return;}
        requested=true;
        KeyguardManager k=(KeyguardManager)getSystemService(KEYGUARD_SERVICE);
        if(k==null||k.isDeviceSecure()||k.isKeyguardSecure()){complete(false);return;}
        if(!k.isKeyguardLocked()){complete(true);return;}
        try{k.requestDismissKeyguard(this,new KeyguardManager.KeyguardDismissCallback(){
            @Override public void onDismissSucceeded(){complete(true);}
            @Override public void onDismissCancelled(){complete(false);}
            @Override public void onDismissError(){complete(false);}
        });}catch(Exception e){complete(false);}
    }
    void complete(boolean ok){
        if(reported)return;reported=true;
        BridgeService s=BridgeService.instance;
        if(s!=null&&s.screenMode!=null)s.screenMode.callback(token,ok&&authorized());
        finish();
    }
    static void close(String token){if(current!=null&&token.equals(current.token)){current.reported=true;current.finish();}}
    @Override protected void onDestroy(){timer.removeCallbacksAndMessages(null);if(current==this)current=null;if(!reported&&token!=null){BridgeService s=BridgeService.instance;if(s!=null&&s.screenMode!=null)s.screenMode.callback(token,false);}super.onDestroy();}
}
