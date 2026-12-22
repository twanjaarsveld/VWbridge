package nl.twanjaarsveld.vwbridge;

import android.app.Activity;
import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.*;
import android.os.*;
import android.util.DisplayMetrics;
import android.view.*;
import android.widget.Toast;
import java.util.Locale;

/** Local-only check: verify actual DOWN/UP delivery to a regular Bridge activity, not just Android's gesture callback. */
public final class TouchCalibrationActivity extends Activity {
    static final float[][] FRACTIONS={{.25f,.28f},{.50f,.40f},{.86f,.68f},{.47f,.88f}};
    static final int[] COLORS={0xfff300a8,0xff00c8e8,0xff76de00,0xffff8c00};
    VwTouchCalibration screenshotMap;
    boolean screenshotDone;
    final float[][] sent=new float[FRACTIONS.length][2],received=new float[FRACTIONS.length][2];
    final Handler handler=new Handler(Looper.getMainLooper());
    BridgeService service; Pad pad; int index=0,displayId=0,width,height;
    String key="";boolean started,done,awaiting,delivered,callback,down;
    float downX,downY;
    static String key(Display display){
        if(display==null)return "";DisplayMetrics dm=new DisplayMetrics();display.getRealMetrics(dm);
        return display.getDisplayId()+":"+dm.widthPixels+"x"+dm.heightPixels+":"+display.getRotation();
    }
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        service=BridgeService.instance;
        if(service==null||!service.beginTouchCheck()){finish();return;}
        pad=new Pad();setContentView(pad);
    }
    @Override public void onWindowFocusChanged(boolean focused){
        super.onWindowFocusChanged(focused);
        if(focused&&!started&&!done&&pad!=null){
            started=true;pad.postDelayed(this::prepare,300);
        }
    }
    boolean live(){return !done&&hasWindowFocus()&&service!=null&&service.touchChecking&&!service.locked()&&!isFinishing();}
    void prepare(){
        if(!live()){cancel();return;}
        Display display=getWindowManager().getDefaultDisplay();DisplayMetrics dm=new DisplayMetrics();display.getRealMetrics(dm);
        key=key(display);displayId=display.getDisplayId();width=dm.widthPixels;height=dm.heightPixels;
        int[] location=new int[2];pad.getLocationOnScreen(location);
        if(pad.getWidth()<300||pad.getHeight()<400){complete(null,"Touch check screen unavailable");return;}
        for(int i=0;i<sent.length;i++){sent[i][0]=location[0]+pad.getWidth()*FRACTIONS[i][0];sent[i][1]=location[1]+pad.getHeight()*FRACTIONS[i][1];}
        // Match our own coloured screen markers in a real screenshot, using
        // the SAME normalization and pixel-to-screen mapping as VW location.
        // This independently verifies screenshot coordinates, before testing
        // touch delivery. Never include screenshot pixels in logs or files.
        try{
            service.takeScreenshot(displayId,VwLocationAuto.SCREEN_EXECUTOR,new AccessibilityService.TakeScreenshotCallback(){
                @Override public void onSuccess(AccessibilityService.ScreenshotResult result){
                    android.hardware.HardwareBuffer buffer=result.getHardwareBuffer();Bitmap hardware=null,copy=null,scaled=null;
                    VwTouchCalibration map=null;
                    try{
                        hardware=Bitmap.wrapHardwareBuffer(buffer,result.getColorSpace());
                        if(hardware!=null&&VwMapCaptureGeometry.sameAspect(hardware.getWidth(),hardware.getHeight(),width,height)){
                            int h=VwMapCaptureGeometry.normalizedHeight(hardware.getWidth(),hardware.getHeight());
                            if(h>=300&&h<=2200){
                                copy=hardware.copy(Bitmap.Config.ARGB_8888,false);
                                scaled=Bitmap.createScaledBitmap(copy,626,h,true);
                                int[] pixels=new int[626*h];scaled.getPixels(pixels,0,626,0,0,626,h);
                                long[] sx=new long[4],sy=new long[4];int[] count=new int[4];
                                for(int j=0;j<pixels.length;j++){
                                    int rgb=pixels[j]&0xffffff;
                                    for(int n=0;n<4;n++)if(rgb==(COLORS[n]&0xffffff)){sx[n]+=j%626;sy[n]+=j/626;count[n]++;}
                                }
                                float[][] seen=new float[4][2];boolean all=true;
                                for(int n=0;n<4;n++){
                                    if(count[n]<30){all=false;break;}
                                    seen[n][0]=(float)(sx[n]/(double)count[n]*width/626);
                                    seen[n][1]=(float)(sy[n]/(double)count[n]*height/h);
                                }
                                java.util.Arrays.fill(pixels,0);
                                if(all)map=VwTouchCalibration.fit(seen,sent,width,height);
                            }
                        }
                    }catch(Exception ignored){}
                    finally{if(scaled!=null&&scaled!=copy)scaled.recycle();if(copy!=null)copy.recycle();if(hardware!=null)hardware.recycle();buffer.close();}
                    final VwTouchCalibration measured=map;handler.post(()->afterScreenshot(measured));
                }
                @Override public void onFailure(int code){handler.post(()->afterScreenshot(null));}
            });
            handler.postDelayed(()->afterScreenshot(null),2200);
        }catch(Exception e){afterScreenshot(null);}
    }
    void afterScreenshot(VwTouchCalibration map){
        if(!live()||screenshotDone)return;
        screenshotDone=true;screenshotMap=map;
        service.store.log(map==null?"Screenshot coordinate check unavailable; verifying actual touch delivery anyway":map.identity()?"Screenshot coordinate check: four markers match Android screen coordinates":"Screenshot coordinate check: applying measured picture-to-screen correction");
        check();
    }
    void check(){
        if(!live()){cancel();return;}
        if(index==sent.length){
            VwTouchCalibration transform=VwTouchCalibration.fit(sent,received,width,height);
            complete(transform,transform==null?"Actual touch coordinates were inconsistent":"Actual Android touches verified at all four points");
            return;
        }
        awaiting=true;delivered=false;callback=false;down=false;pad.invalidate();
        int expected=index;
        Path path=new Path();path.moveTo(sent[index][0],sent[index][1]);
        GestureDescription.Builder builder=new GestureDescription.Builder().addStroke(new GestureDescription.StrokeDescription(path,0,85));
        if(Build.VERSION.SDK_INT>=30&&displayId!=Display.DEFAULT_DISPLAY)builder.setDisplayId(displayId);
        boolean ok=service.dispatchGesture(builder.build(),new AccessibilityService.GestureResultCallback(){
            @Override public void onCompleted(GestureDescription ignored){if(live()&&awaiting&&index==expected){callback=true;advance();}}
            @Override public void onCancelled(GestureDescription ignored){if(live()&&awaiting&&index==expected)complete(null,"Android cancelled touch self-test");}
        },handler);
        if(!ok){complete(null,"Android refused touch self-test");return;}
        handler.postDelayed(()->{if(live()&&awaiting&&index==expected)complete(null,"Android reported a gesture but no matching touch arrived on the test screen");},1800);
    }
    void advance(){
        if(!awaiting||!callback||!delivered)return;
        awaiting=false;
        service.store.log(String.format(Locale.ROOT,"Touch check %d/4: sent %.0f,%.0f; received %.0f,%.0f",index+1,sent[index][0],sent[index][1],received[index][0],received[index][1]));
        index++;pad.invalidate();handler.postDelayed(this::check,130);
    }
    void complete(VwTouchCalibration transform,String message){
        if(done)return;done=true;awaiting=false;handler.removeCallbacksAndMessages(null);
        service.finishTouchCheck(key,transform,screenshotMap,message);
        finish();
        // User explicitly requested the local VW location refresh; no remote job launches calibration.
        service.h.postDelayed(()->{if(BridgeService.instance==service&&!service.locked())service.local("location_read",-1);},250);
    }
    void cancel(){
        if(done)return;done=true;awaiting=false;handler.removeCallbacksAndMessages(null);
        if(service!=null)service.abortTouchCheck();finish();
    }
    @Override public void onPause(){super.onPause();if(started&&!done)cancel();}
    @Override public void onDestroy(){handler.removeCallbacksAndMessages(null);if(!done&&service!=null)service.abortTouchCheck();super.onDestroy();}
    final class Pad extends View {
        final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        Pad(){super(TouchCalibrationActivity.this);setClickable(true);setBackgroundColor(0xfff4f4f1);}
        @Override public void onDraw(Canvas c){
            super.onDraw(c);float density=getResources().getDisplayMetrics().density;
            paint.setColor(0xff143342);paint.setTextSize(20*density);paint.setTextAlign(Paint.Align.CENTER);
            c.drawText("VW Bridge · checking actual touches",getWidth()/2f,60*density,paint);
            paint.setTextSize(14*density);c.drawText("Please don't touch the screen for a few seconds",getWidth()/2f,86*density,paint);
            c.drawText(Math.min(index+1,4)+" / 4",getWidth()/2f,112*density,paint);
            for(int i=0;i<FRACTIONS.length;i++){paint.setColor(COLORS[i]);c.drawCircle(getWidth()*FRACTIONS[i][0],getHeight()*FRACTIONS[i][1],12*density,paint);}
        }
        @Override public boolean onTouchEvent(android.view.MotionEvent e){
            if(!live()||!awaiting)return true;
            if(e.getPointerCount()!=1)return true;
            if(e.getActionMasked()==MotionEvent.ACTION_DOWN){down=true;downX=e.getRawX();downY=e.getRawY();}
            else if(e.getActionMasked()==MotionEvent.ACTION_UP&&down&&!delivered){
                if(Math.hypot(e.getRawX()-downX,e.getRawY()-downY)>20){complete(null,"Touch check received a moving or interrupted touch");return true;}
                received[index][0]=e.getRawX();received[index][1]=e.getRawY();delivered=true;advance();
            }
            return true;
        }
        @Override public boolean performClick(){return super.performClick();}
    }
}
